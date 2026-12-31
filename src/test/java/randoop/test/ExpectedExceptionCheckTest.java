package randoop.test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.Collections;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.Test;
import randoop.compile.SequenceCompiler;
import randoop.reflection.AccessibilityPredicate;
import randoop.sequence.Sequence;

/** Tests the code that {@link ExpectedExceptionCheck} puts in generated tests. */
public class ExpectedExceptionCheckTest {

  /**
   * Returns the code that a generated test contains after a statement that throws the given
   * exception.
   *
   * @param exception the exception that the statement throws
   * @return the code after the statement
   */
  private static String postStatementCode(Throwable exception) {
    return new ExpectedExceptionCheck(exception, 0, exception.getClass().getCanonicalName())
        .toCodeStringPostStatement();
  }

  /** The message of an exception that the JVM may throw implicitly is omitted. */
  @Test
  public void testImplicitExceptionMessageOmitted() {
    String code = postStatementCode(new NullPointerException("detailed message"));
    assertTrue(
        code,
        code.contains(
            "org.junit.Assert.fail(\"Expected exception of type java.lang.NullPointerException\");"));
    assertFalse(code, code.contains("detailed message"));
  }

  /** The message of any other exception is included. */
  @Test
  public void testOtherExceptionMessageIncluded() {
    String code = postStatementCode(new IllegalArgumentException("detailed message"));
    assertTrue(
        code,
        code.contains(
            "org.junit.Assert.fail(\"Expected exception of type"
                + " java.lang.IllegalArgumentException; message: detailed message\");"));
  }

  /** An error that a generated test cannot name. */
  private static class PrivateError extends Error {
    static final long serialVersionUID = 20261225;
  }

  /** Throws an error that a generated test cannot name. */
  public static void throwsPrivateError() {
    throw new PrivateError();
  }

  /**
   * Creates a check for an unchecked exception that a specification requires, then compiles and
   * runs the check's code around the given statement.
   *
   * @param exception the unchecked exception that the check expects
   * @param statement the source code of a statement that, according to the compiler, can complete
   *     normally
   * @return the exception that the code throws, or null if the code completes normally
   */
  private static @Nullable Throwable replay(Throwable exception, String statement)
      throws IOException, ReflectiveOperationException {
    ExceptionCheck check =
        ExpectedExceptionCheckGen.createExceptionCheck(
            exception,
            new Sequence(),
            0,
            AccessibilityPredicate.forGeneratedTests(),
            Collections.singletonList(exception.getClass()),
            true);
    String source =
        "public class Replay { public static void run() { "
            + check.toCodeStringPreStatement()
            + statement
            + check.toCodeStringPostStatement()
            + "} }";
    try (SequenceCompiler compiler = new SequenceCompiler()) {
      Class<?> c = compiler.compileAndLoad(null, "Replay", source);
      c.getMethod("run").invoke(null);
      return null;
    } catch (InvocationTargetException e) {
      return e.getCause();
    }
  }

  /**
   * Checks that a generated test fails if a statement completes normally.
   *
   * @param exception the unchecked exception that the generated test expects
   * @param failureClass the expected class of the failure
   * @param failureMessage the expected message of the failure
   */
  private static void checkNoException(
      Throwable exception, Class<? extends Error> failureClass, String failureMessage)
      throws IOException, ReflectiveOperationException {
    Throwable thrown = replay(exception, ";");
    assertNotNull(thrown);
    assertEquals(failureClass, thrown.getClass());
    assertEquals(failureMessage, thrown.getMessage());
  }

  /**
   * Tests that a generated test fails if a statement completes normally, even if the {@code catch}
   * clause catches {@code AssertionError}.
   */
  @Test
  public void testReplayNoException() throws IOException, ReflectiveOperationException {
    String prefix = "Expected exception of type ";
    String privateName = PrivateError.class.getCanonicalName();
    checkNoException(
        new PrivateError(), AssertionError.class, prefix + privateName + "; message: null");
    prefix += "java.lang.AssertionError; message: ";
    checkNoException(new AssertionError(), Error.class, prefix + "null");
    checkNoException(
        new AssertionError("a \"quoted\" word"), Error.class, prefix + "a \"quoted\" word");
  }

  /** Tests that a generated test passes if a statement throws the expected exception. */
  @Test
  public void testReplayExpectedException() throws IOException, ReflectiveOperationException {
    assertNull(
        replay(
            new PrivateError(),
            ExpectedExceptionCheckTest.class.getName() + ".throwsPrivateError();"));
    assertNull(replay(new AssertionError(), "if (true) throw new AssertionError();"));
    assertNull(replay(new AssertionError("a"), "if (true) throw new AssertionError(\"a\");"));
    // The code under test can throw an exception that has the message of the generated failure.
    String failureMessage = "Expected exception of type java.lang.AssertionError; message: null";
    assertNull(
        replay(
            new AssertionError(),
            "if (true) throw new AssertionError(\"" + failureMessage + "\");"));
  }

  /** Tests that a generated test fails if a statement throws an exception of another class. */
  @Test
  public void testReplayOtherException() throws IOException, ReflectiveOperationException {
    Throwable thrown = replay(new PrivateError(), "if (true) throw new StackOverflowError();");
    assertNotNull(thrown);
    assertEquals(StackOverflowError.class, thrown.getClass());
  }
}
