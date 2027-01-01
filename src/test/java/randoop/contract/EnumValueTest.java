package randoop.contract;

import static org.junit.Assert.assertThrows;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import org.junit.Test;
import randoop.compile.SequenceCompiler;
import randoop.operation.TypedOperation;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;

/** Tests the source code of the assertion that {@link EnumValue} creates. */
public class EnumValueTest {

  /** An interface that overloads {@code equals}. */
  public interface Shape {

    /**
     * An overload of {@code equals}.
     *
     * @param other a shape
     * @return true if this shape equals {@code other}
     */
    boolean equals(Shape other);
  }

  /** An enum whose overload of {@code equals} always returns false. */
  public enum Kind implements Shape {
    /** A constant. */
    ROUND,
    /** Another constant. */
    SQUARE;

    @Override
    public boolean equals(Shape other) {
      return false;
    }
  }

  /** An enum that has a constant with the same name as a dummy variable in contract code. */
  public enum Register {
    /** A constant whose name is the name of a dummy variable. */
    x0,
    /** Another constant. */
    x1
  }

  /** An enum whose {@code toString} method always throws an exception. */
  public enum Unprintable {
    /** A constant. */
    CONSTANT;

    @Override
    public String toString() {
      throw new UnsupportedOperationException();
    }
  }

  /**
   * Returns a constant, as an interface that overloads {@code equals}.
   *
   * @return {@link Kind#ROUND}
   */
  public static Shape makeShape() {
    return Kind.ROUND;
  }

  /**
   * Returns a constant whose name is the name of a dummy variable.
   *
   * @return {@link Register#x0}
   */
  public static Register makeRegister() {
    return Register.x0;
  }

  /**
   * Returns a constant whose {@code toString} method throws an exception.
   *
   * @return {@link Unprintable#CONSTANT}
   */
  public static Unprintable makeUnprintable() {
    return Unprintable.CONSTANT;
  }

  /**
   * Tests a variable whose declared type overloads {@code equals}. The assertion must not call the
   * overload.
   */
  @Test
  public void testOverloadedEquals() throws Throwable {
    runAssertion("makeShape", Kind.ROUND);
    assertThrows(AssertionError.class, () -> runAssertion("makeShape", Kind.SQUARE));
  }

  /** Tests a constant whose name is the name of a dummy variable in contract code. */
  @Test
  public void testConstantNamedLikeDummyVariable() throws Throwable {
    runAssertion("makeRegister", Register.x0);
    assertThrows(AssertionError.class, () -> runAssertion("makeRegister", Register.x1));
  }

  /**
   * Tests a constant whose {@code toString} method throws an exception. An assertion that holds
   * must not call {@code toString}.
   */
  @Test
  public void testToStringThrows() throws Throwable {
    runAssertion("makeUnprintable", Unprintable.CONSTANT);
  }

  /**
   * Compiles and runs a test that assigns the result of a method to a variable, then asserts which
   * enum constant the variable holds.
   *
   * @param methodName the name of a method of this class that has no formal parameters
   * @param expected the constant that the test asserts that the variable holds
   * @throws Throwable if the test does not compile, or if the assertion fails
   */
  private static void runAssertion(String methodName, Enum<?> expected) throws Throwable {
    TypedOperation operation = TypedOperation.forMethod(EnumValueTest.class.getMethod(methodName));
    Variable variable = new Sequence().extend(operation, new ArrayList<>()).getVariable(0);
    String source =
        String.format(
            "public class EnumAssertion { public static void test() { %s %s = %s.%s(); %s } }",
            variable.getType().getFqName(),
            variable.getName(),
            EnumValueTest.class.getCanonicalName(),
            methodName,
            new EnumValue(expected).toCodeString(variable));
    try (SequenceCompiler compiler = new SequenceCompiler()) {
      compiler.compileAndLoad(null, "EnumAssertion", source).getMethod("test").invoke(null);
    } catch (InvocationTargetException e) {
      throw e.getCause();
    }
  }
}
