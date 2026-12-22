package randoop.generation;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;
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
import randoop.sequence.Sequence;
import randoop.test.ContractSet;
import randoop.types.ClassOrInterfaceType;
import randoop.util.MultiMap;
import randoop.util.Randomness;

/** Tests that {@link ForwardGenerator} recognizes a side-effect-free method of a generic class. */
public class GenericSideEffectFreeMethodTest {

  /**
   * A generic class with a side-effect-free method.
   *
   * @param <T> an unused type parameter, which makes the class generic
   */
  public static class Box<T> {
    /** Creates a Box. */
    public Box() {}

    /**
     * Returns 0, without side effects.
     *
     * @return 0
     */
    public int size() {
      return 0;
    }
  }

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
   * A sequence that ends with a call to a side-effect-free method that returns a primitive value
   * has no active values, so {@link ForwardGenerator} does not extend it.
   *
   * @throws RandoopSpecificationError if a specification is invalid; never happens
   * @throws NoSuchMethodException if {@link Box} lacks a method; never happens
   */
  @Test
  public void genericSideEffectFreeMethod()
      throws RandoopSpecificationError, NoSuchMethodException {
    Randomness.setSeed(0);
    GenInputsAbstract.require_classname_in_test = null;

    // The operations of Box are the constructor and the side-effect-free method.
    List<TypedOperation> operations =
        OperationExtractor.operations(Box.class, new DefaultReflectionPredicate(), IS_PUBLIC)
            .stream()
            .filter(op -> op.isConstructorCall() || op.getOperation().getName().equals("size"))
            .collect(Collectors.toList());
    // As in GenTests, the side-effect-free operation is not instantiated.
    TypedOperation sideEffectFreeMethod = TypedOperation.forMethod(Box.class.getMethod("size"));
    ForwardGenerator gen =
        new ForwardGenerator(
            operations,
            Collections.singleton(sideEffectFreeMethod),
            new GenInputsAbstract.Limits(0, 100, 100, 100),
            new ComponentManager(SeedSequences.defaultSeeds(), IS_PUBLIC),
            /* stopper= */ null,
            Collections.singleton(ClassOrInterfaceType.forClass(Box.class)));
    gen.setTestPredicate(
        new GenTests().createTestOutputPredicate(new HashSet<>(), new HashSet<>(), null));
    gen.setTestCheckGenerator(
        GenTests.createTestCheckGenerator(
            IS_PUBLIC, new ContractSet(), new MultiMap<>(), OmitMethodsPredicate.NO_OMISSION));
    gen.setExecutionVisitor(new DummyVisitor());
    gen.createAndClassifySequences();

    boolean calledSize = false;
    for (Sequence sequence : gen.getAllSequences()) {
      String lastOperation =
          sequence.getStatement(sequence.size() - 1).getOperation().getOperation().getName();
      if (lastOperation.equals("size")) {
        calledSize = true;
        assertFalse(sequence.toCodeString(), sequence.hasActiveFlags());
      }
    }
    assertTrue(calledSize);
  }
}
