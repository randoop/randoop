package randoop.generation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.util.Collections;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.plumelib.util.SIList;
import randoop.main.GenInputsAbstract;
import randoop.sequence.Sequence;
import randoop.sequence.SequenceCollection;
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
      assertEquals(1, ifaceSequences.size());
      assertEquals(IMPL_TYPE, ifaceSequences.get(0).getLastVariable().getType());

      SIList<Sequence> implSequences = sc.getSequencesForType(IMPL_TYPE, true, false);
      assertEquals(1, implSequences.size());
      assertEquals(ifaceSequences.get(0), implSequences.get(0));
    }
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
    assertFalse(sequences.isEmpty());
    assertEquals(hiddenIfaceType, sequences.get(0).getLastVariable().getType());
  }
}
