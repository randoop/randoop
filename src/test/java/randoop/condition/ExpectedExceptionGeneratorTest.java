package randoop.condition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.main.GenInputsAbstract;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.test.ExpectedExceptionGenerator;
import randoop.types.ClassOrInterfaceType;

/** Tests the {@code catch} clause for an exception that a specification requires. */
public class ExpectedExceptionGeneratorTest {

  /** Throws a {@link PackagePrivateException}. */
  public static void throwsPackagePrivate() {
    throw new PackagePrivateException();
  }

  /** Throws a {@link PackagePrivateCheckedException}. */
  public static void throwsPackagePrivateChecked() throws IOException {
    throw new PackagePrivateCheckedException();
  }

  /**
   * Tests that the {@code catch} clause names an exception that the generated test can access. The
   * {@code catch} block does not need to test the class of the exception.
   */
  @Test
  public void testAccessibleException() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(
        "throwsPackagePrivate",
        PackagePrivateException.class,
        "randoop.condition",
        PackagePrivateException.class.getName(),
        false);
  }

  /**
   * Tests that the {@code catch} clause does not name an inaccessible exception. The {@code catch}
   * block tests the class of the exception, because the {@code catch} clause also catches
   * exceptions that do not satisfy the specification.
   */
  @Test
  public void testInaccessibleException() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(
        "throwsPackagePrivate",
        PackagePrivateException.class,
        "other",
        "java.lang.RuntimeException",
        true);
  }

  /**
   * Tests that the {@code catch} clause does not name the checked superclass of an inaccessible
   * exception. If the call is flaky, Randoop comments out the call. The compiler would then reject
   * a {@code catch} clause that names {@code IOException}, and Randoop would comment out that
   * clause but not the {@code catch} block, which uses the variable that the clause declares.
   */
  @Test
  public void testInaccessibleCheckedException()
      throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(
        "throwsPackagePrivateChecked",
        PackagePrivateCheckedException.class,
        "other",
        "java.lang.Exception",
        true);
  }

  /**
   * Checks the {@code catch} clause for a call to a method of this class.
   *
   * @param methodName the name of a method that has no formal parameters and throws an exception
   * @param exceptionClass the class of the exception that the method throws, which a specification
   *     requires
   * @param packageName the package of the generated test
   * @param catchClass the expected class in the {@code catch} clause
   * @param checksClass true if the {@code catch} block should test the class of the exception
   */
  private static void checkCatch(
      String methodName,
      Class<? extends Exception> exceptionClass,
      String packageName,
      String catchClass,
      boolean checksClass)
      throws NoSuchMethodException, RandoopSpecificationError {
    ThrowsClause clause = new ThrowsClause(ClassOrInterfaceType.forClass(exceptionClass), "always");
    Sequence sequence =
        new Sequence()
            .extend(
                TypedOperation.forMethod(
                    ExpectedExceptionGeneratorTest.class.getMethod(methodName)),
                new ArrayList<>());
    ExecutableSequence eseq = new ExecutableSequence(sequence);
    @Nullable String originalPackageName = GenInputsAbstract.junit_package_name;
    try {
      GenInputsAbstract.junit_package_name = packageName;
      eseq.execute(
          new DummyVisitor(),
          new ExpectedExceptionGenerator(
              Collections.singletonList(Collections.singletonList(clause))));
    } finally {
      GenInputsAbstract.junit_package_name = originalPackageName;
    }
    String code = eseq.toCodeString();
    assertTrue(code, code.contains("} catch (" + catchClass + " e) {"));
    assertEquals(
        code,
        checksClass,
        code.contains("e.getClass().getName().equals(\"" + exceptionClass.getName() + "\")"));
  }
}

/** An exception that only a test in this package can name. */
class PackagePrivateException extends RuntimeException {
  private static final long serialVersionUID = 20261222;
}

/** A checked exception that only a test in this package can name. */
class PackagePrivateCheckedException extends IOException {
  private static final long serialVersionUID = 20261225;
}
