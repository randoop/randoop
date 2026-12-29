package randoop.reflection;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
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
     * Returns null. The specification file requires {@code x > 0} and ensures {@code x == 1}. The
     * annotations require {@code s != null} and ensure {@code result != null}.
     *
     * @param s a non-null string
     * @param x a positive number
     * @return null, which violates the postcondition that Randoop derives from the annotation
     */
    public static @NonNull String m(@NonNull String s, int x) {
      return null;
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
    String json =
        "["
            + specification(className, className, "\"int\"", "\"x\"", "")
            + ","
            + specification(
                className,
                "m",
                "\"java.lang.String\", \"int\"",
                "\"s\", \"x\"",
                "{\"description\": \"d\", "
                    + condition("guard", "true")
                    + ", "
                    + condition("property", "x == 1")
                    + "}")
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
    // The call violates both postconditions.
    assertEquals(Arrays.asList("result != null", "x == 1"), failedPostconditions(m, 2));
  }

  /**
   * Returns the postconditions that a call {@code Specified.m("a", x)} violates.
   *
   * @param m the operation for {@code Specified.m}
   * @param x the second argument
   * @return the violated postconditions, sorted
   */
  private static List<String> failedPostconditions(TypedOperation m, int x) throws Exception {
    Sequence sequence =
        new Sequence()
            .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.STRING_TYPE, "a"))
            .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.INT_TYPE, x));
    sequence = sequence.extend(m, sequence.getVariable(0), sequence.getVariable(1));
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
   * Returns the JSON for a specification whose precondition is {@code x > 0}.
   *
   * @param className the name of the class that declares the operation
   * @param name the name of the operation
   * @param parameterTypes the JSON for the elements of the list of parameter types
   * @param parameterNames the JSON for the elements of the list of parameter names
   * @param postcondition the JSON for the postcondition, or "" for none
   * @return the JSON for the specification
   */
  private static String specification(
      String className,
      String name,
      String parameterTypes,
      String parameterNames,
      String postcondition) {
    return String.format(
        "{\"operation\": {\"classname\": \"%s\", \"name\": \"%s\", \"parameterTypes\": [%s]},"
            + " \"identifiers\": {\"parameters\": [%s],"
            + " \"receiverName\": \"receiver\", \"returnName\": \"result\"},"
            + " \"pre\": [{\"description\": \"d\", %s}], \"post\": [%s], \"throws\": []}",
        className,
        name,
        parameterTypes,
        parameterNames,
        condition("guard", "x > 0"),
        postcondition);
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
