package randoop.generation;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.condition.RandoopSpecificationError;
import randoop.main.GenInputsAbstract;
import randoop.main.GenTests;
import randoop.main.OptionsCache;
import randoop.operation.TypedOperation;
import randoop.reflection.DefaultReflectionPredicate;
import randoop.reflection.OmitMethodsPredicate;
import randoop.reflection.OperationExtractor;
import randoop.reflection.accessibilitytest.InaccessibleTypesInput;
import randoop.sequence.Sequence;
import randoop.test.ContractSet;
import randoop.types.ClassOrInterfaceType;
import randoop.util.MultiMap;
import randoop.util.Randomness;

/**
 * Tests that {@link ForwardGenerator} recognizes a side-effect-free method that an accessible class
 * inherits from an inaccessible class.
 */
public class InheritedSideEffectFreeMethodTest {

  /** The saved values of Randoop's options. */
  private static OptionsCache optionsCache;

  /** Saves the values of Randoop's options. */
  @BeforeClass
  public static void setup() {
    optionsCache = new OptionsCache();
    optionsCache.saveState();
  }

  /** Restores the values of Randoop's options. */
  @AfterClass
  public static void restore() {
    optionsCache.restoreState();
  }

  /**
   * {@link ForwardGenerator} does not extend a sequence that ends with a call to a side-effect-free
   * method that returns a primitive value, because a shorter sequence produces the same values.
   *
   * @throws RandoopSpecificationError if a specification is invalid; never happens
   * @throws NoSuchMethodException if the test input lacks a method; never happens
   */
  @Test
  public void inheritedSideEffectFreeMethod()
      throws RandoopSpecificationError, NoSuchMethodException {
    Randomness.setSeed(0);
    GenInputsAbstract.require_classname_in_test = null;

    ClassOrInterfaceType classType =
        ClassOrInterfaceType.forClass(InaccessibleTypesInput.Sub.class);
    // Use only the constructor and the side-effect-free method, so that the receiver is the only
    // value that a longer sequence could use.
    List<TypedOperation> operations = new ArrayList<>();
    for (TypedOperation operation :
        OperationExtractor.operations(
            InaccessibleTypesInput.Sub.class, new DefaultReflectionPredicate(), IS_PUBLIC)) {
      if (operation.isConstructorCall()
          || operation.getOperation().getName().equals("finalMethod")) {
        operations.add(operation);
      }
    }
    // GenTests and OperationModel also use forMethod to represent a side-effect-free method.
    TypedOperation sideEffectFreeMethod =
        TypedOperation.forMethod(InaccessibleTypesInput.Sub.class.getMethod("finalMethod"));
    ForwardGenerator gen =
        new ForwardGenerator(
            operations,
            Collections.singleton(sideEffectFreeMethod),
            new GenInputsAbstract.Limits(0, 100, 100, 100),
            new ComponentManager(SeedSequences.defaultSeeds(), IS_PUBLIC),
            /* stopper= */ null,
            Collections.singleton(classType));
    gen.setTestPredicate(
        new GenTests().createTestOutputPredicate(new HashSet<>(), new HashSet<>(), null));
    gen.setTestCheckGenerator(
        GenTests.createTestCheckGenerator(
            IS_PUBLIC, new ContractSet(), new MultiMap<>(), OmitMethodsPredicate.NO_OMISSION));
    gen.setExecutionVisitor(new DummyVisitor());
    gen.createAndClassifySequences();

    boolean calledFinalMethod = false;
    for (Sequence sequence : gen.getAllSequences()) {
      String lastOperation =
          sequence.getStatement(sequence.size() - 1).getOperation().getOperation().getName();
      if (lastOperation.equals("finalMethod")) {
        calledFinalMethod = true;
        assertFalse(sequence.toCodeString(), sequence.hasActiveFlags());
      }
    }
    assertTrue(calledFinalMethod);
  }
}
