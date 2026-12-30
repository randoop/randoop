package randoop.condition;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.condition.specification.Guard;
import randoop.condition.specification.Identifiers;
import randoop.condition.specification.OperationSignature;
import randoop.condition.specification.OperationSpecification;
import randoop.condition.specification.Postcondition;
import randoop.condition.specification.Precondition;
import randoop.condition.specification.Property;
import randoop.condition.specification.ThrowsCondition;

/** Tests how {@link SpecificationCollection} treats user-supplied and built-in specifications. */
public class SpecificationCollectionTest {

  /** Holds the specification files that a test creates. */
  @Rule public TemporaryFolder tempFolder = new TemporaryFolder();

  /** A class whose method the specifications in this test describe. */
  public static class Target {
    /**
     * Does nothing.
     *
     * @param x ignored
     */
    public void m(int x) {}
  }

  /** A built-in specification for a method that the running JDK lacks does not cause an error. */
  @Test
  public void builtInSpecificationForMissingMethodIsSkipped() throws Exception {
    List<Path> missing = specificationFile("missing.json", "noSuchMethod", "", "");
    List<Path> present = specificationFile("present.json", "m", "x > 0", "");

    assertThrows(RandoopSpecificationError.class, () -> SpecificationCollection.create(missing));
    try (SpecificationCollection collection = SpecificationCollection.create(present, missing)) {
      assertTrue(isInvalidCall(collection, 0));
    }
  }

  /** An uncompilable expression is an error in a user specification but not in a built-in one. */
  @Test
  public void uncompilableBuiltInExpressionIsSkipped() throws Exception {
    List<Path> files = specificationFile("uncompilable.json", "m", "x.noSuchMethod()", "");

    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      assertThrows(RandoopSpecificationError.class, () -> isInvalidCall(collection, 0));
    }
    try (SpecificationCollection collection = SpecificationCollection.create(null, files)) {
      assertFalse(isInvalidCall(collection, 0));
    }
  }

  /** If evaluating a built-in precondition throws an exception, the precondition has no effect. */
  @Test
  public void builtInPreconditionThatThrowsIsIgnored() throws Exception {
    List<Path> files = specificationFile("pre-throws.json", "m", "1 / x > 0", "");

    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      assertThrows(RandoopSpecificationError.class, () -> isInvalidCall(collection, 0));
    }
    try (SpecificationCollection collection = SpecificationCollection.create(null, files)) {
      assertFalse(isInvalidCall(collection, 0));
      assertTrue(isInvalidCall(collection, -1));
    }
  }

  /** If evaluating a built-in throws guard throws an exception, no exception is expected. */
  @Test
  public void builtInThrowsGuardThatThrowsIsIgnored() throws Exception {
    // A call that violates the precondition is invalid only if no exception is expected.
    List<Path> files = specificationFile("guard-throws.json", "m", "x > 5", "1 / x > 0");

    try (SpecificationCollection collection = SpecificationCollection.create(null, files)) {
      assertTrue(isInvalidCall(collection, 0));
      assertFalse(isInvalidCall(collection, 1));
    }
  }

  /** A specification must name each formal parameter of the operation that it describes. */
  @Test
  public void wrongNumberOfParameterNames() throws Exception {
    List<Path> files = specificationFile("parameter-count.json", "m", "x > 0", "");
    Path file = files.get(0);
    String json = new String(Files.readAllBytes(file), UTF_8);
    Files.write(
        file,
        json.replace("\"parameters\": [\"x\"]", "\"parameters\": [\"x\", \"y\"]").getBytes(UTF_8));

    RandoopSpecificationError e =
        assertThrows(RandoopSpecificationError.class, () -> SpecificationCollection.create(files));
    assertTrue(e.getMessage(), e.getMessage().contains(file.toString()));
    assertTrue(e.getMessage(), e.getMessage().contains("2 parameter names"));
  }

  /** A merged specification retains the specifications that its second argument inherits. */
  @Test
  public void mergeRetainsInheritedSpecification() throws Exception {
    List<Path> localFiles = specificationFile("merge-local.json", "m", "x > 5", "");
    List<Path> inheritedFiles = specificationFile("merge-inherited.json", "m", "x > 0", "");
    Executable m = Target.class.getDeclaredMethod("m", int.class);

    try (SpecificationCollection local = SpecificationCollection.create(localFiles);
        SpecificationCollection inherited = SpecificationCollection.create(inheritedFiles)) {
      ExecutableSpecification inheriting = local.getExecutableSpecification(m);
      inheriting.addParent(inherited.getExecutableSpecification(m));
      ExecutableSpecification merged =
          ExecutableSpecification.merge(new ExecutableSpecification(), inheriting);
      assertTrue(merged.checkPrestate(new Object[] {new Target(), 0}).isInvalidCall());
      // This call violates the local precondition, so only the inherited one makes it valid.
      assertFalse(merged.checkPrestate(new Object[] {new Target(), 1}).isInvalidCall());
    }
  }

  /** A user specification replaces the built-in specification of the same method. */
  @Test
  public void userSpecificationOverridesBuiltIn() throws Exception {
    List<Path> user = specificationFile("user.json", "m", "x > 0", "");
    List<Path> builtIn = specificationFile("built-in.json", "m", "x < 0", "");

    try (SpecificationCollection collection = SpecificationCollection.create(user, builtIn)) {
      assertFalse(isInvalidCall(collection, 1));
      assertTrue(isInvalidCall(collection, -1));
    }
  }

  /**
   * In a merged specification, a call that violates the required precondition is invalid even if
   * the call satisfies an inherited specification.
   */
  @Test
  public void mergedSpecificationWithInheritedSpecification() throws Exception {
    List<Path> files = specificationFile("required.json", "m", "x > 0", "");
    ExecutableSpecification inheriting = new ExecutableSpecification();
    inheriting.addParent(new ExecutableSpecification());

    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      ExecutableSpecification required =
          collection.getExecutableSpecification(Target.class.getDeclaredMethod("m", int.class));
      ExecutableSpecification merged = ExecutableSpecification.merge(required, inheriting);
      assertTrue(merged.checkPrestate(new Object[] {new Target(), 0}).isInvalidCall());
      assertFalse(merged.checkPrestate(new Object[] {new Target(), 1}).isInvalidCall());
    }
  }

  /** An expression about a class in a {@code javax} package of the JDK compiles. */
  @Test
  public void specificationOfJavaxClassCompiles() throws Exception {
    List<Path> files =
        specificationFile("javax.json", "javax.swing.undo.UndoManager", "setLimit", "x >= 0", "");

    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      Executable setLimit =
          javax.swing.undo.UndoManager.class.getDeclaredMethod("setLimit", int.class);
      ExecutableSpecification specification = collection.getExecutableSpecification(setLimit);
      Object[] args = {new javax.swing.undo.UndoManager(), -1};
      assertTrue(specification.checkPrestate(args).isInvalidCall());
    }
  }

  /**
   * Returns true if {@code collection} classifies the call {@code new Target().m(x)} as invalid.
   *
   * @param collection a collection of specifications
   * @param x an argument to {@code m}
   * @return true if {@code collection} classifies the call as invalid
   * @throws RandoopSpecificationError if a specification does not compile or cannot be evaluated
   */
  private static boolean isInvalidCall(SpecificationCollection collection, int x)
      throws RandoopSpecificationError {
    Executable method;
    try {
      method = Target.class.getDeclaredMethod("m", int.class);
    } catch (NoSuchMethodException e) {
      throw new AssertionError(e);
    }
    Object[] args = {new Target(), x};
    return collection.getExecutableSpecification(method).checkPrestate(args).isInvalidCall();
  }

  /**
   * Creates a file that specifies a method of {@link Target}.
   *
   * @param fileName a name for the file
   * @param methodName the name of a method that takes an int named x
   * @param precondition the method's precondition, or "" for none
   * @param throwsGuard a condition under which the method throws {@code IllegalArgumentException},
   *     or "" for none
   * @return a list that contains only the file
   * @throws IOException if the file cannot be written
   */
  private List<Path> specificationFile(
      String fileName, String methodName, String precondition, String throwsGuard)
      throws IOException {
    return specificationFile(
        fileName, Target.class.getName(), methodName, precondition, throwsGuard);
  }

  /**
   * Creates a file that specifies a method.
   *
   * @param fileName a name for the file
   * @param className the fully-qualified name of the class that declares the method
   * @param methodName the name of a method that takes an int named x
   * @param precondition the method's precondition, or "" for none
   * @param throwsGuard a condition under which the method throws {@code IllegalArgumentException},
   *     or "" for none
   * @return a list that contains only the file
   * @throws IOException if the file cannot be written
   */
  private List<Path> specificationFile(
      String fileName, String className, String methodName, String precondition, String throwsGuard)
      throws IOException {
    String pre = precondition.isEmpty() ? "" : "{" + guard(precondition) + "}";
    String throwsClause =
        throwsGuard.isEmpty()
            ? ""
            : "{\"exception\": \"java.lang.IllegalArgumentException\", " + guard(throwsGuard) + "}";
    String json =
        String.format(
            "[{\"operation\": {\"classname\": \"%s\", \"name\": \"%s\","
                + " \"parameterTypes\": [\"int\"]},"
                + " \"identifiers\": {\"parameters\": [\"x\"],"
                + " \"receiverName\": \"target\", \"returnName\": \"result\"},"
                + " \"pre\": [%s], \"post\": [], \"throws\": [%s]}]",
            className, methodName, pre, throwsClause);
    Path file = tempFolder.getRoot().toPath().resolve(fileName);
    Files.write(file, json.getBytes(UTF_8));
    return Collections.singletonList(file);
  }

  /**
   * Returns the JSON fields that give a guard and a description.
   *
   * @param condition a Java boolean expression
   * @return the JSON fields for {@code condition}
   */
  private static String guard(String condition) {
    return String.format(
        "\"description\": \"d\", \"guard\": {\"condition\": \"%s\", \"description\": \"d\"}",
        condition);
  }

  /**
   * No field that Gson sets is final. Java 26 and later issue a warning when Gson sets a final
   * field.
   */
  @Test
  public void noFinalFields() {
    for (Class<?> specificationClass :
        Arrays.asList(
            Guard.class,
            Identifiers.class,
            OperationSignature.class,
            OperationSpecification.class,
            Postcondition.class,
            Precondition.class,
            Property.class,
            ThrowsCondition.class)) {
      for (Class<?> c = specificationClass; c != Object.class; c = c.getSuperclass()) {
        for (Field field : c.getDeclaredFields()) {
          int modifiers = field.getModifiers();
          if (!Modifier.isStatic(modifiers) && !Modifier.isTransient(modifiers)) {
            assertFalse(field.toString(), Modifier.isFinal(modifiers));
          }
        }
      }
    }
  }
}
