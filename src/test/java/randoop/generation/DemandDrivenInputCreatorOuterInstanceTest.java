package randoop.generation;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import compileerr.OuterGeneric;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import randoop.main.GenInputsAbstract;
import randoop.sequence.SequenceCollection;
import randoop.types.GenericClassType;
import randoop.types.JavaTypes;
import randoop.types.Type;

/**
 * Tests that demand-driven input creation creates an instantiation of a raw SUT-parameter-only
 * type, such as that of the outer instance of an inner class.
 */
public class DemandDrivenInputCreatorOuterInstanceTest {

  /** The value of {@link GenInputsAbstract#call_non_sut_methods} before the test. */
  private boolean savedCallNonSutMethods;

  /**
   * A generic class with a constructor whose parameter type is a larger instantiation of the class.
   *
   * @param <T> the type parameter
   */
  public static class Expanding<T> {
    /** Creates an Expanding. */
    public Expanding() {}

    /**
     * Creates an Expanding.
     *
     * @param other an Expanding, which is ignored
     */
    public Expanding(Expanding<List<T>> other) {}
  }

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

  /** A raw SUT-parameter-only type stands for each of its instantiations. */
  @Test
  public void instantiationOfRawType() {
    GenericClassType outer = GenericClassType.forClass(OuterGeneric.class);
    Type outerOfString = outer.instantiate(JavaTypes.STRING_TYPE);

    SequenceCollection sc = new SequenceCollection();
    sc.setDemandDrivenInputCreator(new DemandDrivenInputCreator(sc, IS_PUBLIC));
    assertTrue(sc.getSequencesForType(outerOfString, false, false).isEmpty());

    sc.addSutParameterOnlyTypes(Collections.singleton(outer.getRawtype()));
    assertFalse(sc.getSequencesForType(outerOfString, false, false).isEmpty());
  }

  /** Producer discovery terminates even if each producer needs a larger type. */
  @Test(timeout = 60000)
  public void expandingParameterType() {
    GenericClassType expanding = GenericClassType.forClass(Expanding.class);
    Type expandingOfString = expanding.instantiate(JavaTypes.STRING_TYPE);

    SequenceCollection sc = new SequenceCollection();
    sc.setDemandDrivenInputCreator(new DemandDrivenInputCreator(sc, IS_PUBLIC));
    sc.addSutParameterOnlyTypes(Collections.singleton(expanding.getRawtype()));
    // One sequence calls the nullary constructor, and another calls the other constructor.
    assertTrue(sc.getSequencesForType(expandingOfString, false, false).size() >= 2);
  }
}
