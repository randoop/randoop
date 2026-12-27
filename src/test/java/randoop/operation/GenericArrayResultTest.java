package randoop.operation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import randoop.ExceptionalExecution;
import randoop.ExecutionOutcome;
import randoop.NormalExecution;
import randoop.condition.RandoopSpecificationError;
import randoop.reflection.OperationExtractor;

/**
 * Tests that executing a method that returns an array of a type variable, or reading a field whose
 * type is an array of a type variable, performs the cast that source code performs.
 */
public class GenericArrayResultTest {

  /**
   * A generic class with methods that return arrays.
   *
   * @param <T> the element type of the arrays
   */
  @SuppressWarnings("unchecked")
  public static class Base<T> {
    /** Returns an array that is not a {@code T[]} unless {@code T} is {@code Object}. */
    public T[] objects() {
      return (T[]) new Object[0];
    }

    /** Returns an array that is not a {@code T[][]} unless {@code T} is {@code Object}. */
    public T[][] nested() {
      return (T[][]) new Object[0][];
    }

    /** Returns an array that is a {@code T[]} if {@code T} is {@code String}. */
    public T[] strings() {
      return (T[]) new String[0];
    }
  }

  /** Assigning the result of {@code objects()} or {@code nested()} to its type throws. */
  public static class Child extends Base<String> {}

  @Test
  public void castsResult() throws RandoopSpecificationError {
    Map<String, ExecutionOutcome> outcomes = new HashMap<>();
    for (TypedOperation op : OperationExtractor.operations(Child.class)) {
      if (op.isMethodCall() && !op.getOperation().getName().equals("getClass")) {
        outcomes.put(op.getOperation().getName(), op.execute(new Object[] {new Child()}));
      }
    }
    assertEquals(3, outcomes.size());
    assertThrowsClassCastException(outcomes.get("objects"));
    assertThrowsClassCastException(outcomes.get("nested"));
    ExecutionOutcome strings = outcomes.get("strings");
    assertTrue(String.valueOf(strings), strings instanceof NormalExecution);
  }

  /**
   * A generic class with fields that are arrays.
   *
   * @param <T> the element type of the arrays
   */
  @SuppressWarnings("unchecked")
  public static class FieldBase<T> {
    /** An array that is not a {@code T[]} unless {@code T} is {@code Object}. */
    public T[] objects = (T[]) new Object[0];

    /** An array that is not a {@code T[][]} unless {@code T} is {@code Object}. */
    public T[][] nested = (T[][]) new Object[0][];

    /** An array that is a {@code T[]} if {@code T} is {@code String}. */
    public T[] strings = (T[]) new String[0];
  }

  /** Assigning the value of {@code objects} or {@code nested} to a variable of its type throws. */
  public static class FieldChild extends FieldBase<String> {}

  /** Inherits the fields with erased types, so assigning their values does not throw. */
  @SuppressWarnings("rawtypes")
  public static class RawFieldChild extends FieldBase {}

  @Test
  public void castsFieldValue() throws RandoopSpecificationError {
    Map<String, ExecutionOutcome> outcomes = readFields(new FieldChild());
    assertEquals(3, outcomes.size());
    assertThrowsClassCastException(outcomes.get("objects"));
    assertThrowsClassCastException(outcomes.get("nested"));
    ExecutionOutcome strings = outcomes.get("strings");
    assertTrue(String.valueOf(strings), strings instanceof NormalExecution);
  }

  @Test
  public void readsFieldInheritedFromRawType() throws RandoopSpecificationError {
    Map<String, ExecutionOutcome> outcomes = readFields(new RawFieldChild());
    assertEquals(3, outcomes.size());
    for (ExecutionOutcome outcome : outcomes.values()) {
      assertTrue(String.valueOf(outcome), outcome instanceof NormalExecution);
    }
  }

  /**
   * Executes each getter that Randoop extracts from the class of {@code receiver}.
   *
   * @param receiver the object whose fields to read
   * @return a map from the name of each field to the outcome of reading it
   */
  private static Map<String, ExecutionOutcome> readFields(Object receiver)
      throws RandoopSpecificationError {
    Map<String, ExecutionOutcome> outcomes = new HashMap<>();
    for (TypedOperation op : OperationExtractor.operations(receiver.getClass())) {
      if (op.getOperation() instanceof FieldGet) {
        String fieldName = ((FieldGet) op.getOperation()).getField().getRawField().getName();
        outcomes.put(fieldName, op.execute(new Object[] {receiver}));
      }
    }
    return outcomes;
  }

  /**
   * Fails unless {@code outcome} is a {@link ClassCastException}.
   *
   * @param outcome the outcome of executing an operation
   */
  private static void assertThrowsClassCastException(ExecutionOutcome outcome) {
    assertTrue(String.valueOf(outcome), outcome instanceof ExceptionalExecution);
    Throwable exception = ((ExceptionalExecution) outcome).getException();
    assertTrue(exception.toString(), exception instanceof ClassCastException);
  }
}
