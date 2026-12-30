package randoop.generation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.util.Collections;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import randoop.main.GenInputsAbstract;
import randoop.sequence.SequenceCollection;
import randoop.types.ClassOrInterfaceType;
import randoop.types.Type;

/**
 * Tests that demand-driven input creation adds each distinct sequence to the main sequence
 * collection, and counts it in {@link SequenceCollection#numSequencesAdded}, only once.
 */
public class DemandDrivenInputCreatorCountTest {

  /** A SUT-parameter-only class whose only producer returns a subclass. */
  public static class Base {
    /** Creates a Base; not accessible to Randoop. */
    Base() {}

    /**
     * Returns a new Sub.
     *
     * @return a new Sub
     */
    public static Sub makeSub() {
      return new Sub();
    }
  }

  /** A subclass of {@link Base}. */
  public static class Sub extends Base {
    /** Creates a Sub; not accessible to Randoop. */
    Sub() {}
  }

  /** The value of {@link GenInputsAbstract#call_non_sut_methods} before the test. */
  private boolean savedCallNonSutMethods;

  /** Enables demand-driven input creation. */
  @Before
  public void enableDemandDriven() {
    savedCallNonSutMethods = GenInputsAbstract.call_non_sut_methods;
    GenInputsAbstract.call_non_sut_methods = true;
  }

  /** Restores {@link GenInputsAbstract#call_non_sut_methods}. */
  @After
  public void restore() {
    GenInputsAbstract.call_non_sut_methods = savedCallNonSutMethods;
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

  /**
   * Asserts that the main collection counted each of its distinct sequences once.
   *
   * @param sc a sequence collection
   */
  private static void assertCountedOnce(SequenceCollection sc) {
    assertEquals(sc.getAllSequences().size(), sc.numSequencesAdded());
  }

  @Test
  public void inexactThenExact() {
    Type baseType = ClassOrInterfaceType.forClass(Base.class);
    SequenceCollection sc = collectionFor(baseType);
    assertFalse(sc.getSequencesForType(baseType, false, false).isEmpty());
    assertCountedOnce(sc);
    sc.getSequencesForType(baseType, true, false);
    assertCountedOnce(sc);
    sc.getSequencesForType(baseType, false, false);
    assertCountedOnce(sc);
  }

  @Test
  public void exactThenInexact() {
    Type baseType = ClassOrInterfaceType.forClass(Base.class);
    SequenceCollection sc = collectionFor(baseType);
    sc.getSequencesForType(baseType, true, false);
    assertCountedOnce(sc);
    sc.getSequencesForType(baseType, false, false);
    assertCountedOnce(sc);
    sc.getSequencesForType(baseType, true, false);
    assertCountedOnce(sc);
  }

  @Test
  public void repeatedInexact() {
    Type baseType = ClassOrInterfaceType.forClass(Base.class);
    SequenceCollection sc = collectionFor(baseType);
    for (int i = 0; i < 3; i++) {
      sc.getSequencesForType(baseType, false, false);
      sc.getSequencesForType(baseType, true, false);
      sc.getSequencesForType(baseType, false, true);
      sc.getSequencesForType(baseType, true, true);
      assertCountedOnce(sc);
    }
  }
}
