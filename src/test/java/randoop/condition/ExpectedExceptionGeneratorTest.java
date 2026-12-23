package randoop.condition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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

  /**
   * Tests that the {@code catch} clause names an exception that the generated test can access. The
   * {@code catch} block does not need to test the class of the exception.
   */
  @Test
  public void testAccessibleException() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch("randoop.condition", PackagePrivateException.class.getName(), false);
  }

  /**
   * Tests that the {@code catch} clause does not name an inaccessible exception. The {@code catch}
   * block tests the class of the exception, because the {@code catch} clause also catches
   * exceptions that do not satisfy the specification.
   */
  @Test
  public void testInaccessibleException() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch("other", "java.lang.RuntimeException", true);
  }

  /**
   * Checks the {@code catch} clause for a call to {@link #throwsPackagePrivate}.
   *
   * @param packageName the package of the generated test
   * @param catchClass the expected class in the {@code catch} clause
   * @param checksClass true if the {@code catch} block should test the class of the exception
   */
  private static void checkCatch(String packageName, String catchClass, boolean checksClass)
      throws NoSuchMethodException, RandoopSpecificationError {
    ThrowsClause clause =
        new ThrowsClause(ClassOrInterfaceType.forClass(PackagePrivateException.class), "always");
    Sequence sequence =
        new Sequence()
            .extend(
                TypedOperation.forMethod(
                    ExpectedExceptionGeneratorTest.class.getMethod("throwsPackagePrivate")),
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
        code.contains(
            "e.getClass().getName().equals(\"" + PackagePrivateException.class.getName() + "\")"));
  }
}

/** An exception that only a test in this package can name. */
class PackagePrivateException extends RuntimeException {
  private static final long serialVersionUID = 20261222;
}
