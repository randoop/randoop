package randoop.condition;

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

  /** Tests that the {@code catch} clause names an exception that the generated test can access. */
  @Test
  public void testAccessibleException() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch("randoop.condition", PackagePrivateException.class.getName());
  }

  /** Tests that the {@code catch} clause does not name an inaccessible exception. */
  @Test
  public void testInaccessibleException() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch("other", "java.lang.RuntimeException");
  }

  /**
   * Checks the {@code catch} clause for a call to {@link #throwsPackagePrivate}.
   *
   * @param packageName the package of the generated test
   * @param catchClass the expected class in the {@code catch} clause
   */
  private static void checkCatch(String packageName, String catchClass)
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
  }
}

/** An exception that only a test in this package can name. */
class PackagePrivateException extends RuntimeException {
  private static final long serialVersionUID = 20261222;
}
