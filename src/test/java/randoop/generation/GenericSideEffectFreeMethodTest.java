package randoop.generation;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
   * A generic class with side-effect-free methods.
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

    /**
     * Returns a mutable object, without side effects. The object could be a view of this, as the
     * result of {@code Map.keySet()} is.
     *
     * @return a mutable object
     */
    public Object view() {
      return new ArrayList<String>();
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
  public void primitiveResult() throws RandoopSpecificationError, NoSuchMethodException {
    boolean calledSize = false;
    for (Sequence sequence : generateSequences("size")) {
      if (operationName(sequence, sequence.size() - 1).equals("size")) {
        calledSize = true;
        assertFalse(sequence.toCodeString(), sequence.hasActiveFlags());
      }
    }
    assertTrue(calledSize);
  }

  /**
   * {@link ForwardGenerator} continues to use the receiver of a side-effect-free method that
   * returns a mutable object, because a change to that object can change the receiver.
   *
   * @throws RandoopSpecificationError if a specification is invalid; never happens
   * @throws NoSuchMethodException if {@link Box} lacks a method; never happens
   */
  @Test
  public void mutableResult() throws RandoopSpecificationError, NoSuchMethodException {
    boolean usedReceiverAfterView = false;
    for (Sequence sequence : generateSequences("size", "view")) {
      // The indices of the statements whose values are receivers of an earlier call to view().
      Set<Integer> viewed = new HashSet<>();
      for (int i = 0; i < sequence.size(); i++) {
        List<Integer> inputs = sequence.getInputsAsAbsoluteIndices(i);
        if (operationName(sequence, i).equals("view")) {
          viewed.addAll(inputs);
        } else if (!Collections.disjoint(viewed, inputs)) {
          usedReceiverAfterView = true;
        }
      }
    }
    assertTrue(usedReceiverAfterView);
  }

  /**
   * Returns the name of the operation of a statement.
   *
   * @param sequence a sequence
   * @param index the index of a statement in {@code sequence}
   * @return the name of the operation of the statement at {@code index}
   */
  private static String operationName(Sequence sequence, int index) {
    return sequence.getStatement(index).getOperation().getOperation().getName();
  }

  /**
   * Returns the sequences that a {@link ForwardGenerator} creates from the constructor and some
   * side-effect-free methods of {@link Box}.
   *
   * @param methodNames the names of methods of {@link Box} that have no parameters and no side
   *     effects
   * @return the sequences that the generator creates
   * @throws RandoopSpecificationError if a specification is invalid; never happens
   * @throws NoSuchMethodException if {@link Box} lacks one of the methods
   */
  private static Set<Sequence> generateSequences(String... methodNames)
      throws RandoopSpecificationError, NoSuchMethodException {
    Randomness.setSeed(0);
    GenInputsAbstract.require_classname_in_test = null;

    List<String> methodNameList = Arrays.asList(methodNames);
    List<TypedOperation> operations =
        OperationExtractor.operations(Box.class, new DefaultReflectionPredicate(), IS_PUBLIC)
            .stream()
            .filter(
                op ->
                    op.isConstructorCall() || methodNameList.contains(op.getOperation().getName()))
            .collect(Collectors.toList());
    // As in GenTests, the side-effect-free operations are not instantiated.
    Set<TypedOperation> sideEffectFreeMethods = new HashSet<>();
    for (String methodName : methodNames) {
      sideEffectFreeMethods.add(TypedOperation.forMethod(Box.class.getMethod(methodName)));
    }
    ForwardGenerator gen =
        new ForwardGenerator(
            operations,
            sideEffectFreeMethods,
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
    return gen.getAllSequences();
  }
}
