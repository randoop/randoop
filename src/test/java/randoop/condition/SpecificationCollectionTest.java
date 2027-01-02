package randoop.condition;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.condition.inherited.PackagePrivateMethod;
import randoop.condition.inherited.PublicOverride;
import randoop.condition.specification.Guard;
import randoop.condition.specification.Identifiers;
import randoop.condition.specification.OperationSignature;
import randoop.condition.specification.OperationSpecification;
import randoop.condition.specification.Postcondition;
import randoop.condition.specification.Precondition;
import randoop.condition.specification.Property;
import randoop.condition.specification.ThrowsCondition;
import randoop.test.DummyCheckGenerator;
import randoop.test.ExpectedExceptionGenerator;
import randoop.test.ExtendGenerator;

/** Tests how {@link SpecificationCollection} treats user-supplied and built-in specifications. */
public class SpecificationCollectionTest {

  /** Holds the specification files that a test creates. */
  @Rule public TemporaryFolder tempFolder = new TemporaryFolder();

  /** A class whose method the specifications in this test describe. */
  public static class Target {
    /**
     * Returns its argument.
     *
     * @param x a number
     * @return {@code x}
     */
    public int m(int x) {
      return x;
    }
  }

  /** An interface whose method {@link Overriding} implements. */
  public interface Interface {
    /**
     * Returns its argument.
     *
     * @param x a number
     * @return {@code x}
     */
    int m(int x);
  }

  /** A subclass of {@link Target} that does not override {@code m}. */
  public static class Middle extends Target {}

  /** A class that overrides {@code m}. */
  public static class Overriding extends Middle implements Interface {
    @Override
    public int m(int x) {
      return x;
    }
  }

  /** A class with a static method. */
  public static class StaticTarget {
    /**
     * Does nothing.
     *
     * @param x ignored
     */
    public static void m(int x) {}
  }

  /** A class whose static method hides, but does not override, a method of its superclass. */
  public static class Hiding extends StaticTarget {
    /**
     * Does nothing.
     *
     * @param x ignored
     */
    public static void m(int x) {}
  }

  /** A method without a specification inherits the precondition of a method that it overrides. */
  @Test
  public void inheritedPrecondition() throws Exception {
    for (Class<?> supertype : Arrays.asList(Target.class, Interface.class)) {
      List<Path> files = specificationFile("inherited.json", supertype.getName(), "m", "x > 0", "");
      try (SpecificationCollection collection = SpecificationCollection.create(files)) {
        assertTrue(isInvalidCall(collection, Overriding.class, 0));
        assertFalse(isInvalidCall(collection, Overriding.class, 1));
      }
    }
  }

  /** A non-public class whose method has a precondition. */
  static class HiddenTarget {
    /** A field that {@link HidingTarget} hides. */
    public int limit = 1;

    /**
     * Returns its argument.
     *
     * @param x a number
     * @return {@code x}
     */
    public int m(int x) {
      return x;
    }
  }

  /** A public class that hides a field of its non-public superclass. */
  public static class HidingTarget extends HiddenTarget {
    /** Hides {@link HiddenTarget#limit}. */
    @SuppressWarnings("HidingField") // The purpose of this class is to hide a field.
    public int limit = 2;

    /** Creates a HidingTarget. */
    public HidingTarget() {}

    @Override
    public int m(int x) {
      return x;
    }
  }

  /** A precondition inherited from a non-public class uses the field of that class. */
  @Test
  public void inheritedPreconditionUsesHiddenField() throws Exception {
    String hidden = HiddenTarget.class.getName();
    List<Path> files = specificationFile("hidden.json", hidden, "m", "x == target.limit", "");
    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      assertFalse(isInvalidCall(collection, HidingTarget.class, 1));
      assertTrue(isInvalidCall(collection, HidingTarget.class, 2));
    }
  }

  /** A call is valid if it satisfies either the local precondition or an inherited one. */
  @Test
  public void localAndInheritedPreconditions() throws Exception {
    List<Path> inherited = specificationFile("inherited.json", "m", "x > 5", "");
    List<Path> local =
        specificationFile("local.json", Overriding.class.getName(), "m", "x < 0", "");
    try (SpecificationCollection collection = SpecificationCollection.create(local, inherited)) {
      assertFalse(isInvalidCall(collection, Overriding.class, -1));
      assertTrue(isInvalidCall(collection, Overriding.class, 0));
      assertFalse(isInvalidCall(collection, Overriding.class, 6));
    }
  }

  /** A specification that contains no precondition does not make every call valid. */
  @Test
  public void specificationWithoutPrecondition() throws Exception {
    String overriding = Overriding.class.getName();

    List<Path> inheritedPre = specificationFile("inherited-pre.json", "m", "x > 0", "");
    List<Path> localThrows = specificationFile("local-throws.json", overriding, "m", "", "x > 5");
    try (SpecificationCollection collection =
        SpecificationCollection.create(localThrows, inheritedPre)) {
      assertTrue(isInvalidCall(collection, Overriding.class, 0));
      assertFalse(isInvalidCall(collection, Overriding.class, 1));
    }

    List<Path> inheritedThrows = specificationFile("inherited-throws.json", "m", "", "x > 5");
    List<Path> localPre = specificationFile("local-pre.json", overriding, "m", "x > 0", "");
    try (SpecificationCollection collection =
        SpecificationCollection.create(localPre, inheritedThrows)) {
      assertTrue(isInvalidCall(collection, Overriding.class, 0));
      assertFalse(isInvalidCall(collection, Overriding.class, 1));
    }
  }

  /** An overriding method must throw the exception that an inherited specification requires. */
  @Test
  public void inheritedThrowsCondition() throws Exception {
    List<Path> files = specificationFile("inherited.json", "m", "", "x > 5");
    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      assertTrue(expectsException(collection, Overriding.class, 6));
      assertFalse(expectsException(collection, Overriding.class, 5));
    }
  }

  /** A class whose method indirectly overrides a package-private method in another package. */
  public static class IndirectOverride extends PublicOverride {
    /** Creates an IndirectOverride. */
    public IndirectOverride() {}

    @Override
    public int m(int x) {
      return x;
    }
  }

  /** A class whose method does not override the package-private method of its superclass. */
  public static class NonOverride extends PackagePrivateMethod {
    /** Creates a NonOverride. */
    public NonOverride() {}

    /**
     * Returns its argument.
     *
     * @param x a number
     * @return {@code x}
     */
    @SuppressWarnings("MissingOverride") // This method does not override the superclass's method.
    public int m(int x) {
      return x;
    }
  }

  /**
   * A method inherits the specification of a package-private method in another package only if it
   * overrides that method indirectly, via a method in that package.
   */
  @Test
  public void packagePrivateMethodSpecification() throws Exception {
    List<Path> files =
        specificationFile(
            "package-private.json", PackagePrivateMethod.class.getName(), "m", "x > 0", "");
    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      for (Class<?> overrider : Arrays.asList(PublicOverride.class, IndirectOverride.class)) {
        assertTrue(overrider.toString(), isInvalidCall(collection, overrider, 0));
        assertFalse(overrider.toString(), isInvalidCall(collection, overrider, 1));
      }
      assertFalse(isInvalidCall(collection, NonOverride.class, 0));
    }
  }

  /** A static method does not inherit the specification of a method that it hides. */
  @Test
  public void hiddenMethodSpecificationIsNotInherited() throws Exception {
    List<Path> files =
        specificationFile("static.json", StaticTarget.class.getName(), "m", "x > 0", "");
    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      assertTrue(isInvalidCall(collection, StaticTarget.class, 0));
      assertFalse(isInvalidCall(collection, Hiding.class, 0));
    }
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
   * the call satisfies an inherited precondition.
   */
  @Test
  public void mergedSpecificationWithInheritedPrecondition() throws Exception {
    List<Path> requiredFiles = specificationFile("required.json", "m", "x > 0", "");
    List<Path> inheritedFiles = specificationFile("inherited.json", "m", "x > -1", "");
    Executable m = Target.class.getDeclaredMethod("m", int.class);

    try (SpecificationCollection required = SpecificationCollection.create(requiredFiles);
        SpecificationCollection inherited = SpecificationCollection.create(inheritedFiles)) {
      ExecutableSpecification inheriting = new ExecutableSpecification();
      inheriting.addParent(inherited.getExecutableSpecification(m));
      ExecutableSpecification merged =
          ExecutableSpecification.merge(required.getExecutableSpecification(m), inheriting);
      assertTrue(merged.checkPrestate(new Object[] {new Target(), 0}).isInvalidCall());
      assertFalse(merged.checkPrestate(new Object[] {new Target(), 1}).isInvalidCall());
    }
  }

  /**
   * In a merged specification, a valid call must satisfy the required postcondition even if the
   * call violates the precondition of the other specification.
   */
  @Test
  public void mergedSpecificationWithRequiredPostcondition() throws Exception {
    String overriding = Overriding.class.getName();
    List<Path> requiredFiles = specificationFile("required.json", overriding, "m", "", "", "true");
    List<Path> localFiles = specificationFile("local.json", overriding, "m", "x > 0", "");
    List<Path> inheritedFiles = specificationFile("inherited.json", "m", "x < 0", "");
    Executable m = Overriding.class.getDeclaredMethod("m", int.class);

    try (SpecificationCollection required = SpecificationCollection.create(requiredFiles);
        SpecificationCollection other =
            SpecificationCollection.create(localFiles, inheritedFiles)) {
      ExecutableSpecification merged =
          ExecutableSpecification.merge(
              required.getExecutableSpecification(m), other.getExecutableSpecification(m));
      ExpectedOutcomeTable table = merged.checkPrestate(new Object[] {new Overriding(), -1});
      assertFalse(table.isInvalidCall());
      assertTrue(table.addPostCheckGenerator(new DummyCheckGenerator()) instanceof ExtendGenerator);
    }
  }

  /**
   * The string representation of a specification contains each inherited specification once, even
   * if the specification inherits it via multiple supertypes. Otherwise, the length of the string
   * would be exponential in the depth of the type hierarchy.
   */
  @Test
  public void toStringContainsInheritedSpecificationOnce() throws Exception {
    List<Path> files = specificationFile("inherited.json", "m", "x > 0", "");
    Executable m = Target.class.getDeclaredMethod("m", int.class);
    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      ExecutableSpecification grandparent = collection.getExecutableSpecification(m);
      ExecutableSpecification parent = new ExecutableSpecification();
      parent.addParent(grandparent);
      ExecutableSpecification child = new ExecutableSpecification();
      child.addParent(parent);
      child.addParent(grandparent);

      String childString = child.toString();
      String preconditionString = "contractSource=";
      int index = childString.indexOf(preconditionString);
      assertTrue(childString, index != -1);
      assertEquals(childString, index, childString.lastIndexOf(preconditionString));
    }
  }

  /**
   * The running time of {@code isEmpty} is not exponential in the depth of the type hierarchy, and
   * {@code isEmpty} accounts for inherited specifications.
   */
  @Test(timeout = 10000)
  public void isEmptyForDeepHierarchy() throws Exception {
    // Each specification inherits from all the previous ones.
    List<ExecutableSpecification> specs = new ArrayList<>();
    for (int i = 0; i < 50; i++) {
      ExecutableSpecification spec = new ExecutableSpecification();
      for (ExecutableSpecification ancestor : specs) {
        spec.addParent(ancestor);
      }
      specs.add(spec);
    }
    ExecutableSpecification leaf = specs.get(specs.size() - 1);
    assertTrue(leaf.isEmpty());

    List<Path> files = specificationFile("inherited.json", "m", "x > 0", "");
    Executable m = Target.class.getDeclaredMethod("m", int.class);
    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      leaf.addParent(collection.getExecutableSpecification(m));
      assertFalse(leaf.isEmpty());
    }
  }

  /** The guard of a postcondition is not evaluated for a call that violates the precondition. */
  @Test
  public void postconditionGuardDependsOnPrecondition() throws Exception {
    List<Path> files =
        specificationFile("guard.json", Target.class.getName(), "m", "x != 0", "", "1 / x > 0");
    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      assertTrue(isInvalidCall(collection, 0));
      assertFalse(isInvalidCall(collection, 1));
    }
  }

  /**
   * An overriding method that weakens a precondition need not throw the exception that the
   * overridden method throws for a call that violates the overridden method's precondition.
   */
  @Test
  public void weakenedPreconditionPermitsNormalReturn() throws Exception {
    List<Path> inherited = specificationFile("inherited.json", "m", "x > 0", "x <= 0");
    try (SpecificationCollection collection = SpecificationCollection.create(inherited)) {
      // `Overriding.m` has no specification of its own, so it does not weaken the precondition.
      assertTrue(expectsException(collection, Overriding.class, 0));
    }

    List<Path> local =
        specificationFile("local.json", Overriding.class.getName(), "m", "x >= 0", "");
    try (SpecificationCollection collection = SpecificationCollection.create(local, inherited)) {
      assertFalse(expectsException(collection, Overriding.class, 0));
      assertFalse(isInvalidCall(collection, Overriding.class, 0));
      // This call violates both preconditions.
      assertTrue(expectsException(collection, Overriding.class, -1));
    }
  }

  /** The guard of a throws clause can depend on the precondition of the same specification. */
  @Test
  public void throwsGuardDependsOnPrecondition() throws Exception {
    List<Path> files = specificationFile("guard.json", "m", "x != 0", "1 / x > 0");
    try (SpecificationCollection collection = SpecificationCollection.create(files)) {
      for (Class<?> declaringClass : Arrays.asList(Target.class, Overriding.class)) {
        assertTrue(isInvalidCall(collection, declaringClass, 0));
        assertTrue(expectsException(collection, declaringClass, 1));
      }
    }

    List<Path> local = specificationFile("local.json", Overriding.class.getName(), "m", "true", "");
    try (SpecificationCollection collection = SpecificationCollection.create(local, files)) {
      assertFalse(isInvalidCall(collection, Overriding.class, 0));
      assertFalse(expectsException(collection, Overriding.class, 0));
    }

    // If the precondition is satisfied, then a guard that throws an exception is an error.
    List<Path> badGuard = specificationFile("bad-guard.json", "m", "x >= 0", "1 / x > 0");
    try (SpecificationCollection collection = SpecificationCollection.create(badGuard)) {
      assertThrows(RandoopSpecificationError.class, () -> isInvalidCall(collection, 0));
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
    return isInvalidCall(collection, Target.class, x);
  }

  /**
   * Returns true if {@code collection} classifies a call to {@code declaringClass.m(x)} as invalid.
   *
   * @param collection a collection of specifications
   * @param declaringClass a class that declares {@code m}
   * @param x an argument to {@code m}
   * @return true if {@code collection} classifies the call as invalid
   * @throws RandoopSpecificationError if a specification does not compile or cannot be evaluated
   */
  private static boolean isInvalidCall(
      SpecificationCollection collection, Class<?> declaringClass, int x)
      throws RandoopSpecificationError {
    return checkPrestate(collection, declaringClass, x).isInvalidCall();
  }

  /**
   * Returns true if {@code collection} requires a call to {@code declaringClass.m(x)} to throw an
   * exception.
   *
   * @param collection a collection of specifications
   * @param declaringClass a class that declares {@code m}
   * @param x an argument to {@code m}
   * @return true if {@code collection} requires the call to throw an exception
   * @throws RandoopSpecificationError if a specification does not compile or cannot be evaluated
   */
  private static boolean expectsException(
      SpecificationCollection collection, Class<?> declaringClass, int x)
      throws RandoopSpecificationError {
    return checkPrestate(collection, declaringClass, x)
            .addPostCheckGenerator(new DummyCheckGenerator())
        instanceof ExpectedExceptionGenerator;
  }

  /**
   * Returns the expected outcomes of a call to {@code declaringClass.m(x)}.
   *
   * @param collection a collection of specifications
   * @param declaringClass a class that declares {@code m} and has a no-argument constructor
   * @param x an argument to {@code m}
   * @return the outcomes that {@code collection} permits for the call
   * @throws RandoopSpecificationError if a specification does not compile or cannot be evaluated
   */
  private static ExpectedOutcomeTable checkPrestate(
      SpecificationCollection collection, Class<?> declaringClass, int x)
      throws RandoopSpecificationError {
    Executable method;
    Object receiver;
    try {
      method = declaringClass.getDeclaredMethod("m", int.class);
      receiver = declaringClass.getConstructor().newInstance();
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
    Object[] args = {receiver, x};
    return collection.getExecutableSpecification(method).checkPrestate(args);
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
    return specificationFile(fileName, className, methodName, precondition, throwsGuard, "");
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
   * @param postconditionGuard the guard of a postcondition whose property is {@code true}, or ""
   *     for no postcondition
   * @return a list that contains only the file
   * @throws IOException if the file cannot be written
   */
  private List<Path> specificationFile(
      String fileName,
      String className,
      String methodName,
      String precondition,
      String throwsGuard,
      String postconditionGuard)
      throws IOException {
    String pre = precondition.isEmpty() ? "" : "{" + guard(precondition) + "}";
    String throwsClause =
        throwsGuard.isEmpty()
            ? ""
            : "{\"exception\": \"java.lang.IllegalArgumentException\", " + guard(throwsGuard) + "}";
    String postcondition =
        postconditionGuard.isEmpty()
            ? ""
            : "{\"property\": {\"condition\": \"true\", \"description\": \"d\"}, "
                + guard(postconditionGuard)
                + "}";
    String json =
        String.format(
            "[{\"operation\": {\"classname\": \"%s\", \"name\": \"%s\","
                + " \"parameterTypes\": [\"int\"]},"
                + " \"identifiers\": {\"parameters\": [\"x\"],"
                + " \"receiverName\": \"target\", \"returnName\": \"result\"},"
                + " \"pre\": [%s], \"post\": [%s], \"throws\": [%s]}]",
            className, methodName, pre, postcondition, throwsClause);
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
