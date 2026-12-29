package randoop.test;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.PolyNull;
import org.plumelib.util.StringsPlume;
import randoop.Globals;

/**
 * An {@code ExceptionCheck} that enforces the expectation of an exception being thrown. In
 * particular,
 *
 * <ul>
 *   <li>fails if exception is not thrown, and
 *   <li>succeeds only when expected exception is thrown.
 * </ul>
 */
public class ExpectedExceptionCheck extends ExceptionCheck {

  /**
   * Exception classes whose message is omitted from generated tests. The JVM throws these
   * exceptions implicitly, such as when code dereferences null. The HotSpot JVM's just-in-time
   * compiler may replace a frequently thrown one by a preallocated exception that has no message.
   * Whether that happens depends on timing, so the message could differ from one run of Randoop to
   * another.
   */
  private static final Set<Class<?>> omitMessageClasses =
      Collections.unmodifiableSet(
          new HashSet<>(
              Arrays.asList(
                  ArithmeticException.class,
                  ArrayIndexOutOfBoundsException.class,
                  ArrayStoreException.class,
                  ClassCastException.class,
                  NullPointerException.class)));

  /**
   * True if the {@code catch} block tests the class of the exception that it catches. This is
   * necessary if the {@code catch} clause names a class that is too general.
   */
  private final boolean checkClass;

  /**
   * Creates check that enforces expectation that an exception is thrown by the statement at the
   * statement index.
   *
   * <p>These are created before the test is classified as normal, exceptional, or invalid behavior.
   * For example, this could be created with a TimeoutException, but the sequence would later be
   * classified as invalid.
   *
   * @param exception the expected exception
   * @param statementIndex the index of the statement in the sequence where exception is thrown
   * @param catchClassName the name of exception to be caught
   */
  public ExpectedExceptionCheck(Throwable exception, int statementIndex, String catchClassName) {
    this(exception, statementIndex, catchClassName, false);
  }

  /**
   * Creates a check that enforces the expectation that a statement throws an exception.
   *
   * @param exception the expected exception
   * @param statementIndex the index of the statement in the sequence where exception is thrown
   * @param catchClassName the name of exception to be caught
   * @param checkClass true if the {@code catch} block should test that the class of the exception
   *     that it catches is the class of {@code exception}
   */
  public ExpectedExceptionCheck(
      Throwable exception, int statementIndex, String catchClassName, boolean checkClass) {
    super(exception, statementIndex, catchClassName);
    this.checkClass = checkClass;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Appends, after the statement in the try block, code that makes the test fail.
   */
  @Override
  protected void appendTryBehavior(StringBuilder b) {
    // If the expected exception is an AssertionError, then the `catch` clause would catch the
    // AssertionError that `Assert.fail` throws, and could not reliably distinguish the two.  The
    // `catch` clause names AssertionError, so it does not catch an Error.
    String failStart =
        exception.getClass() == AssertionError.class
            ? "throw new java.lang.Error"
            : "org.junit.Assert.fail";
    b.append(Globals.lineSep)
        .append("  ")
        .append(failStart)
        .append("(\"")
        .append(failureMessage())
        .append("\");")
        .append(Globals.lineSep);
  }

  /**
   * Returns the message of the error that the generated test throws if the statement does not throw
   * an exception.
   *
   * @return the message, escaped for use in a Java string literal
   */
  private String failureMessage() {
    String message;
    if (exception.getClass().isAnonymousClass()) {
      message = "Expected anonymous exception";
    } else {
      String exceptionMessage;
      if (omitMessageClasses.contains(exception.getClass())) {
        exceptionMessage = "";
      } else {
        try {
          exceptionMessage = "; message: " + toAscii(exception.getMessage());
        } catch (Throwable t) {
          exceptionMessage = " whose getMessage() throws an exception";
        }
      }
      message = "Expected exception of type " + getExceptionName() + exceptionMessage;
    }
    return StringsPlume.escapeJava(message);
  }

  /**
   * Converts the given string to ASCII. Replaces non-ASCII characters by an ASCII equivalent or by
   * "?".
   *
   * @param str the string to convert to ASCII
   * @return the string converted to ASCII
   */
  private @PolyNull String toAscii(@PolyNull String str) {
    if (str == null) {
      return null;
    }
    String normalized = Normalizer.normalize(str, Normalizer.Form.NFD);
    String ascii = normalized.replaceAll("[^ -~]", "?");
    return ascii;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Appends code to confirm expected exception caught.
   */
  @Override
  protected void appendCatchBehavior(StringBuilder b) {
    if (checkClass) {
      // Rethrowing preserves the message and the stack trace.  The exception might be the
      // AssertionError that indicates that the statement did not throw an exception.
      b.append("  if (!e.getClass().getName().equals(\"")
          .append(StringsPlume.escapeJava(exception.getClass().getName()))
          .append("\")) {")
          .append(Globals.lineSep);
      b.append("    throw e;").append(Globals.lineSep);
      b.append("  }").append(Globals.lineSep);
    } else if (exception.getClass().isAnonymousClass()) {
      String condition = "e.getClass().isAnonymousClass()";
      String message = "Expected anonymous exception, got \" + e.getClass().getCanonicalName()";
      String assertion = "org.junit.Assert.fail(\"" + message + ")";
      b.append("  if (! ").append(condition).append(") {").append(Globals.lineSep);
      b.append("    ").append(assertion).append(';').append(Globals.lineSep);
      b.append("  }").append(Globals.lineSep);
    }
  }
}
