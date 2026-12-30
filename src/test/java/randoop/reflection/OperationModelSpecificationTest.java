package randoop.reflection;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.DummyVisitor;
import randoop.condition.ExecutableSpecification;
import randoop.condition.SpecificationCollection;
import randoop.main.GenInputsAbstract;
import randoop.main.ThrowClassNameError;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.test.DummyCheckGenerator;
import randoop.types.JavaTypes;

/**
 * Tests the specification of each operation in an {@link OperationModel}, which combines the
 * specification that a {@code --specifications} file contains with the one that Randoop derives
 * from {@code @NonNull} annotations.
 */
public class OperationModelSpecificationTest {

  /** Randoop derives a specification from any annotation with this simple name. */
  @Target(ElementType.TYPE_USE)
  @Retention(RetentionPolicy.RUNTIME)
  public @interface NonNull {}

  /** A class whose members the specification file describes. */
  public static class Specified {
    /**
     * Creates a Specified. The specification file requires {@code x > 0}.
     *
     * @param x a positive number
     */
    public Specified(int x) {}

    /**
     * Returns "b" if {@code x} is 2, and null otherwise. The specification file requires {@code x >
     * 0} and ensures {@code x == 1}. The annotations require {@code s != null} and ensure {@code
     * result != null}.
     *
     * @param s a non-null string
     * @param x a positive number
     * @return "b" or null; null violates the postcondition that Randoop derives from the annotation
     */
    public static @NonNull String m(@NonNull String s, int x) {
      return x == 2 ? "b" : null;
    }

    /**
     * Returns null. The specification file ensures {@code result.length() > 0}, which cannot be
     * evaluated if the result is null.
     *
     * @param s a string
     * @param x a number
     * @return null, which violates the postcondition that Randoop derives from the annotation
     */
    public static @NonNull String dereferencedResult(String s, int x) {
      return null;
    }

    /**
     * Returns {@code x}. The specification file ensures {@code x > 0} if {@code s.length() > 5},
     * which cannot be evaluated if {@code s} is null.
     *
     * @param s a non-null string
     * @param x a number
     * @return {@code x}
     */
    public static int dereferencedParameter(@NonNull String s, int x) {
      return x;
    }

    /**
     * Throws an exception if {@code x} is negative, as the specification file requires.
     *
     * @param s a non-null string
     * @param x a non-negative number
     */
    public static void throwing(@NonNull String s, int x) {
      if (s.length() + x < s.length()) {
        throw new IllegalArgumentException();
      }
    }
  }

  /** Holds the files that a test creates. */
  @Rule public TemporaryFolder tempFolder = new TemporaryFolder();

  /** The specifications in the specification file. */
  private SpecificationCollection specifications;

  /** Creates the specification file. */
  @Before
  public void setUp() throws Exception {
    String className = Specified.class.getName();
    String xIsPositive = "{\"description\": \"d\", " + condition("guard", "x > 0") + "}";
    String json =
        "["
            + String.join(
                ",",
                specification(className, className, "\"int\"", "\"x\"", xIsPositive, "", ""),
                methodSpecification(
                    className, "m", xIsPositive, postcondition("true", "x == 1"), ""),
                methodSpecification(
                    className,
                    "dereferencedResult",
                    "",
                    postcondition("true", "result.length() > 0"),
                    ""),
                methodSpecification(
                    className,
                    "dereferencedParameter",
                    "",
                    postcondition("s.length() > 5", "x > 0"),
                    ""),
                methodSpecification(
                    className,
                    "throwing",
                    "",
                    "",
                    "{\"exception\": \"java.lang.IllegalArgumentException\","
                        + " \"description\": \"d\", "
                        + condition("guard", "x < 0")
                        + "}"))
            + "]";
    Path file = tempFolder.getRoot().toPath().resolve("specifications.json");
    Files.write(file, json.getBytes(UTF_8));
    specifications = SpecificationCollection.create(Collections.singletonList(file));
  }

  /** Releases the specifications, and restores the state that the test changed. */
  @After
  public void tearDown() {
    GenInputsAbstract.methodlist = null;
    specifications.close();
  }

  /** Tests the operations that Randoop reads from a class. */
  @Test
  public void operationsFromClass() throws Exception {
    checkSpecifications(createModel(Collections.singleton(Specified.class.getName())));
  }

  /** Tests the operations that Randoop reads from a {@code --methodlist} file. */
  @Test
  public void operationsFromMethodlist() throws Exception {
    Path file = tempFolder.getRoot().toPath().resolve("methodlist.txt");
    String className = Specified.class.getName();
    Files.write(
        file, Arrays.asList(className + "(int)", className + ".m(java.lang.String, int)"), UTF_8);
    GenInputsAbstract.methodlist = file;
    checkSpecifications(createModel(Collections.emptySet()));
  }

  /**
   * Checks the specifications of the constructor and method of {@link Specified}.
   *
   * @param model a model that contains the constructor and the method
   */
  private static void checkSpecifications(OperationModel model) throws Exception {
    ExecutableSpecification constructorSpec =
        findOperation(model, "Specified.<init>").getExecutableSpecification();
    assertTrue(constructorSpec.checkPrestate(new Object[] {0}).isInvalidCall());
    assertTrue(!constructorSpec.checkPrestate(new Object[] {1}).isInvalidCall());

    TypedOperation m = findOperation(model, "Specified.m");
    ExecutableSpecification methodSpec = m.getExecutableSpecification();
    // The call violates the specification file's precondition.
    assertTrue(methodSpec.checkPrestate(new Object[] {null, "a", 0}).isInvalidCall());
    // The call violates the annotation's precondition.
    assertTrue(methodSpec.checkPrestate(new Object[] {null, null, 1}).isInvalidCall());
    // The call satisfies both preconditions.
    assertTrue(!methodSpec.checkPrestate(new Object[] {null, "a", 1}).isInvalidCall());

    // The call violates only the annotation's postcondition.
    assertEquals(Arrays.asList("result != null"), failedPostconditions(m, 1));
    // The call violates only the specification file's postcondition.
    assertEquals(Arrays.asList("x == 1"), failedPostconditions(m, 2));
    // The call violates both postconditions; Randoop reports only the first one.
    assertEquals(Arrays.asList("result != null"), failedPostconditions(m, 3));
  }

  /** A call that violates an annotation is invalid even if the call is expected to throw. */
  @Test
  public void annotationAndExpectedException() throws Exception {
    ExecutableSpecification spec = findSpecification("throwing");
    assertTrue(spec.checkPrestate(new Object[] {null, null, -1}).isInvalidCall());
    assertFalse(spec.checkPrestate(new Object[] {null, "a", -1}).isInvalidCall());
  }

  /** A guard is not evaluated for a call that violates an annotation. */
  @Test
  public void annotationAndGuardThatDereferencesParameter() throws Exception {
    ExecutableSpecification spec = findSpecification("dereferencedParameter");
    assertTrue(spec.checkPrestate(new Object[] {null, null, 1}).isInvalidCall());
    assertFalse(spec.checkPrestate(new Object[] {null, "a", 1}).isInvalidCall());
  }

  /** A postcondition is not evaluated for a call whose result violates an annotation. */
  @Test
  public void annotationAndPostconditionThatDereferencesResult() throws Exception {
    OperationModel model = createModel(Collections.singleton(Specified.class.getName()));
    TypedOperation operation = findOperation(model, "Specified.dereferencedResult");
    assertEquals(Arrays.asList("result != null"), failedPostconditions(operation, 1));
  }

  /**
   * Returns the specification of a method of {@link Specified}.
   *
   * @param methodName the name of a method of {@link Specified}
   * @return the specification of the method
   */
  private ExecutableSpecification findSpecification(String methodName) throws Exception {
    OperationModel model = createModel(Collections.singleton(Specified.class.getName()));
    return findOperation(model, "Specified." + methodName).getExecutableSpecification();
  }

  /**
   * Returns the postconditions that Randoop reports that a call {@code method("a", x)} violates.
   *
   * @param method the operation for a static method that takes a string and an int
   * @param x the second argument
   * @return the reported postconditions, sorted
   */
  private static List<String> failedPostconditions(TypedOperation method, int x) throws Exception {
    Sequence sequence =
        new Sequence()
            .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.STRING_TYPE, "a"))
            .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.INT_TYPE, x));
    sequence = sequence.extend(method, sequence.getVariable(0), sequence.getVariable(1));
    ExecutableSequence es = new ExecutableSequence(sequence);
    es.execute(new DummyVisitor(), new DummyCheckGenerator());
    assertTrue(es.toCodeString(), es.hasFailure());
    List<String> result = new ArrayList<>();
    String code = es.toCodeString();
    if (code.contains("string2 != null") || code.contains("str2 != null")) {
      result.add("result != null");
    }
    if (code.contains("int1 == 1")) {
      result.add("x == 1");
    }
    return result;
  }

  /**
   * Returns the operation with the given name.
   *
   * @param model the model that contains the operation
   * @param nameSuffix the end of the operation's name
   * @return the operation in {@code model} whose name ends with {@code nameSuffix}
   */
  private static TypedOperation findOperation(OperationModel model, String nameSuffix) {
    for (TypedOperation operation : model.getOperations()) {
      if (operation.getName().endsWith(nameSuffix)) {
        return operation;
      }
    }
    throw new AssertionError("no " + nameSuffix + " in " + model.getOperations());
  }

  /**
   * Creates a model that uses {@link #specifications}.
   *
   * @param classnames the names of the classes under test
   * @return a model of the operations in {@code classnames} and {@code --methodlist}
   */
  private OperationModel createModel(Set<@ClassGetName String> classnames) throws Exception {
    return OperationModel.createModel(
        IS_PUBLIC,
        new DefaultReflectionPredicate(),
        Collections.emptyList(),
        classnames,
        new LinkedHashSet<>(),
        new ThrowClassNameError(),
        new ArrayList<>(),
        specifications);
  }

  /**
   * Returns the JSON for the specification of a method that takes a String named s and an int named
   * x.
   *
   * @param className the name of the class that declares the method
   * @param name the name of the method
   * @param precondition the JSON for the precondition, or "" for none
   * @param postcondition the JSON for the postcondition, or "" for none
   * @param throwsCondition the JSON for the throws-condition, or "" for none
   * @return the JSON for the specification
   */
  private static String methodSpecification(
      String className,
      String name,
      String precondition,
      String postcondition,
      String throwsCondition) {
    return specification(
        className,
        name,
        "\"java.lang.String\", \"int\"",
        "\"s\", \"x\"",
        precondition,
        postcondition,
        throwsCondition);
  }

  /**
   * Returns the JSON for a specification.
   *
   * @param className the name of the class that declares the operation
   * @param name the name of the operation
   * @param parameterTypes the JSON for the elements of the list of parameter types
   * @param parameterNames the JSON for the elements of the list of parameter names
   * @param precondition the JSON for the precondition, or "" for none
   * @param postcondition the JSON for the postcondition, or "" for none
   * @param throwsCondition the JSON for the throws-condition, or "" for none
   * @return the JSON for the specification
   */
  private static String specification(
      String className,
      String name,
      String parameterTypes,
      String parameterNames,
      String precondition,
      String postcondition,
      String throwsCondition) {
    return String.format(
        "{\"operation\": {\"classname\": \"%s\", \"name\": \"%s\", \"parameterTypes\": [%s]},"
            + " \"identifiers\": {\"parameters\": [%s],"
            + " \"receiverName\": \"receiver\", \"returnName\": \"result\"},"
            + " \"pre\": [%s], \"post\": [%s], \"throws\": [%s]}",
        className,
        name,
        parameterTypes,
        parameterNames,
        precondition,
        postcondition,
        throwsCondition);
  }

  /**
   * Returns the JSON for a postcondition.
   *
   * @param guard a Java boolean expression
   * @param property a Java boolean expression that is true after a call that satisfies {@code
   *     guard}
   * @return the JSON for the postcondition
   */
  private static String postcondition(String guard, String property) {
    return "{\"description\": \"d\", "
        + condition("guard", guard)
        + ", "
        + condition("property", property)
        + "}";
  }

  /**
   * Returns the JSON field for a guard or property.
   *
   * @param fieldName "guard" or "property"
   * @param condition a Java boolean expression
   * @return the JSON field
   */
  private static String condition(String fieldName, String condition) {
    return String.format(
        "\"%s\": {\"condition\": \"%s\", \"description\": \"%s\"}",
        fieldName, condition, condition);
  }
}
