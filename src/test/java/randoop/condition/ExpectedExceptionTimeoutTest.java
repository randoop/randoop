package randoop.condition;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.TimeoutException;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.test.ExpectedExceptionGenerator;
import randoop.types.ClassOrInterfaceType;
import randoop.util.CallTimeoutException;

/**
 * Tests that a call that exceeds the timeout is invalid even if a specification requires the call
 * to throw an exception.
 */
public class ExpectedExceptionTimeoutTest {

  /**
   * Has the same outcome as a call that exceeds the timeout. Unlike a call that does not terminate,
   * it works in a JDK where Randoop cannot stop a call.
   *
   * @throws TimeoutException always
   */
  public static void simulateTimeout() throws TimeoutException {
    throw new CallTimeoutException();
  }

  /**
   * Throws a TimeoutException, as {@code Future.get(long, TimeUnit)} does.
   *
   * @throws TimeoutException always
   */
  public static void throwTimeoutException() throws TimeoutException {
    throw new TimeoutException("thrown by the method under test");
  }

  /** A timeout does not satisfy a specification that requires a TimeoutException. */
  @Test
  public void timeoutDoesNotSatisfySpecification() throws Exception {
    assertTrue(execute("simulateTimeout", TimeoutException.class).hasInvalidBehavior());
  }

  /** A timeout does not show that a call fails to throw the exception that it is required to. */
  @Test
  public void timeoutDoesNotViolateSpecification() throws Exception {
    assertTrue(execute("simulateTimeout", IllegalArgumentException.class).hasInvalidBehavior());
  }

  /** A TimeoutException that the called method throws satisfies a specification. */
  @Test
  public void thrownTimeoutExceptionSatisfiesSpecification() throws Exception {
    ExecutableSequence eseq = execute("throwTimeoutException", TimeoutException.class);
    assertFalse(eseq.hasInvalidBehavior());
    assertFalse(eseq.getChecks().hasErrorBehavior());
    assertTrue(eseq.getChecks().hasChecks());
  }

  /**
   * Executes a sequence that consists of a call to a method whose specification requires it to
   * throw an exception.
   *
   * @param methodName the name of a static method of this class that has no formal parameters
   * @param exceptionClass the exception that the specification requires
   * @return the executed sequence
   * @throws Exception if there is trouble
   */
  private static ExecutableSequence execute(
      String methodName, Class<? extends Throwable> exceptionClass) throws Exception {
    TypedOperation operation =
        TypedOperation.forMethod(ExpectedExceptionTimeoutTest.class.getMethod(methodName));
    ExecutableSequence eseq =
        new ExecutableSequence(new Sequence().extend(operation, new ArrayList<>()));
    ThrowsClause clause = new ThrowsClause(ClassOrInterfaceType.forClass(exceptionClass), "always");
    eseq.execute(
        new DummyVisitor(),
        new ExpectedExceptionGenerator(
            Collections.singletonList(Collections.singletonList(clause))));
    return eseq;
  }
}
