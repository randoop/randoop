package randoop.generation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.plumelib.util.SIList;
import randoop.DummyVisitor;
import randoop.condition.RandoopSpecificationError;
import randoop.main.GenInputsAbstract;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.sequence.SequenceCollection;
import randoop.test.DummyCheckGenerator;
import randoop.types.ClassOrInterfaceType;
import randoop.types.Type;

/**
 * Tests that demand-driven input creation casts each value that it creates to the value's run-time
 * type, if {@link GenInputsAbstract#cast_to_run_time_type} is true.
 */
public class DemandDrivenInputCreatorCastTest {

  /** A SUT-parameter-only interface whose only producer returns an {@link Impl}. */
  public interface Iface {
    /**
     * Returns a new Impl.
     *
     * @return a new Impl
     */
    static Iface make() {
      return new Impl();
    }
  }

  /** An implementation of {@link Iface} that Randoop can obtain only from {@link Iface#make}. */
  public static class Impl implements Iface {
    /** Creates an Impl; not accessible to Randoop. */
    Impl() {}
  }

  /** A SUT-parameter-only interface whose only producer returns a {@link HiddenImpl}. */
  public interface HiddenIface {
    /**
     * Returns a new HiddenImpl.
     *
     * @return a new HiddenImpl
     */
    static HiddenIface make() {
      return new HiddenImpl();
    }
  }

  /** An implementation of {@link HiddenIface} that a generated test cannot name. */
  private static class HiddenImpl implements HiddenIface {}

  /** A SUT-parameter-only interface whose only producer returns values of varying classes. */
  public interface VaryingIface {
    /**
     * Returns a new FirstImpl on the first call, and a new LaterImpl on each later call.
     *
     * @return a new FirstImpl or a new LaterImpl
     */
    static VaryingIface make() {
      if (varyingIfaceMade) {
        return new LaterImpl();
      }
      varyingIfaceMade = true;
      return new FirstImpl();
    }
  }

  /** The class of the first value that {@link VaryingIface#make} returns. */
  public static class FirstImpl implements VaryingIface {
    /** Creates a FirstImpl; not accessible to Randoop. */
    FirstImpl() {}
  }

  /** The class of each value but the first that {@link VaryingIface#make} returns. */
  public static class LaterImpl implements VaryingIface {
    /** Creates a LaterImpl; not accessible to Randoop. */
    LaterImpl() {}
  }

  /** True if {@link VaryingIface#make} has been called since the start of the current test. */
  private static boolean varyingIfaceMade;

  /** The type {@link Iface}. */
  private static final Type IFACE_TYPE = ClassOrInterfaceType.forClass(Iface.class);

  /** The type {@link Impl}. */
  private static final Type IMPL_TYPE = ClassOrInterfaceType.forClass(Impl.class);

  /** The value of {@link GenInputsAbstract#call_non_sut_methods} before the test. */
  private boolean savedCallNonSutMethods;

  /** The value of {@link GenInputsAbstract#cast_to_run_time_type} before the test. */
  private boolean savedCastToRunTimeType;

  /** Enables demand-driven input creation and casts to the run-time type. */
  @Before
  public void setOptions() {
    savedCallNonSutMethods = GenInputsAbstract.call_non_sut_methods;
    savedCastToRunTimeType = GenInputsAbstract.cast_to_run_time_type;
    GenInputsAbstract.call_non_sut_methods = true;
    GenInputsAbstract.cast_to_run_time_type = true;
    varyingIfaceMade = false;
  }

  /** Restores the options that {@link #setOptions} sets. */
  @After
  public void restoreOptions() {
    GenInputsAbstract.call_non_sut_methods = savedCallNonSutMethods;
    GenInputsAbstract.cast_to_run_time_type = savedCastToRunTimeType;
  }

  /**
   * Returns a sequence collection that uses demand-driven input creation for {@code type}.
   *
   * @param type a SUT-parameter-only type
   * @return a sequence collection that uses demand-driven input creation for {@code type}
   */
  private static SequenceCollection collectionFor(Type type) {
    SequenceCollection sc = new SequenceCollection();
    sc.setDemandDrivenInputCreator(new DemandDrivenInputCreator(sc, IS_PUBLIC));
    sc.addSutParameterOnlyTypes(Collections.singleton(type));
    return sc;
  }

  /** The value is available both as its declared type and as its run-time type. */
  @Test
  public void castsToRunTimeType() {
    for (boolean exactMatch : new boolean[] {false, true}) {
      SequenceCollection sc = collectionFor(IFACE_TYPE);
      SIList<Sequence> ifaceSequences = sc.getSequencesForType(IFACE_TYPE, exactMatch, false);
      Set<Type> lastTypes = new HashSet<>();
      for (Sequence sequence : ifaceSequences) {
        lastTypes.add(sequence.getLastVariable().getType());
      }
      assertEquals(new HashSet<>(Arrays.asList(IFACE_TYPE, IMPL_TYPE)), lastTypes);

      SIList<Sequence> implSequences = sc.getSequencesForType(IMPL_TYPE, true, false);
      assertEquals(1, implSequences.size());
      assertEquals(IMPL_TYPE, implSequences.get(0).getLastVariable().getType());
    }
  }

  /**
   * If the run-time type of a producer's result varies, each sequence for the declared type still
   * executes normally when it is executed again. In particular, no sequence casts the result to
   * {@link FirstImpl}.
   */
  @Test
  public void usableIfRunTimeTypeVaries() throws RandoopSpecificationError {
    Type varyingIfaceType = ClassOrInterfaceType.forClass(VaryingIface.class);
    SequenceCollection sc = collectionFor(varyingIfaceType);
    SIList<Sequence> sequences = sc.getSequencesForType(varyingIfaceType, false, false);
    assertFalse(sequences.isEmpty());
    for (Sequence sequence : sequences) {
      ExecutableSequence es = new ExecutableSequence(sequence);
      es.execute(new DummyVisitor(), new DummyCheckGenerator());
      assertTrue(sequence.toString(), es.isNormalExecution());
    }
  }

  /** The run-time type that a cast names is a visited type, so Randoop reports it to the user. */
  @Test
  public void castTypeIsVisited() {
    SequenceCollection sc = new SequenceCollection();
    DemandDrivenInputCreator creator = new DemandDrivenInputCreator(sc, IS_PUBLIC);
    sc.setDemandDrivenInputCreator(creator);
    sc.addSutParameterOnlyTypes(Collections.singleton(IFACE_TYPE));
    assertFalse(sc.getSequencesForType(IFACE_TYPE, false, false).isEmpty());
    assertEquals(new HashSet<>(Arrays.asList(IFACE_TYPE, IMPL_TYPE)), creator.getVisitedTypes());
  }

  /** There is no cast if {@code --cast-to-run-time-type} is false. */
  @Test
  public void noCastIfOptionIsFalse() {
    GenInputsAbstract.cast_to_run_time_type = false;
    SequenceCollection sc = collectionFor(IFACE_TYPE);
    SIList<Sequence> ifaceSequences = sc.getSequencesForType(IFACE_TYPE, false, false);
    assertEquals(1, ifaceSequences.size());
    assertEquals(IFACE_TYPE, ifaceSequences.get(0).getLastVariable().getType());
    assertTrue(sc.getSequencesForType(IMPL_TYPE, true, false).isEmpty());
  }

  /** The value is available as its declared type if source code cannot name its run-time type. */
  @Test
  public void noCastToInaccessibleType() {
    Type hiddenIfaceType = ClassOrInterfaceType.forClass(HiddenIface.class);
    SequenceCollection sc = collectionFor(hiddenIfaceType);
    SIList<Sequence> sequences = sc.getSequencesForType(hiddenIfaceType, false, false);
    assertEquals(1, sequences.size());
    assertEquals(hiddenIfaceType, sequences.get(0).getLastVariable().getType());
  }
}
