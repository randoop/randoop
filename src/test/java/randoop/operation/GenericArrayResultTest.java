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
 * Tests that executing a method that returns an array of a type variable performs the cast that a
 * call in source code performs.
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
