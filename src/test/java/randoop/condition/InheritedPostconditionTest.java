package randoop.condition;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.DummyVisitor;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.test.DummyCheckGenerator;

/** Tests the assertion that Randoop generates for an inherited postcondition. */
public class InheritedPostconditionTest {

  /** Holds the specification file that a test creates. */
  @Rule public TemporaryFolder tempFolder = new TemporaryFolder();

  /** A class whose method has a postcondition. */
  public static class Parent {
    /** A field that {@link Child} hides. */
    public int limit = 1;

    /** Creates a Parent. */
    public Parent() {}

    /**
     * Returns a number.
     *
     * @return a number
     */
    public Number m() {
      return 1;
    }
  }

  /** A class that inherits a postcondition. */
  public static class Child extends Parent {
    /** Hides {@link Parent#limit}. */
    @SuppressWarnings("HidingField") // The purpose of this class is to hide a field.
    public int limit = 2;

    /** Creates a Child. */
    public Child() {}

    @Override
    public Integer m() {
      return 2;
    }
  }

  /** A class, which a generated test cannot name, whose method has a postcondition. */
  static class HiddenParent {
    /**
     * Returns a number.
     *
     * @return a number
     */
    public Integer m() {
      return 1;
    }
  }

  /** An accessible class that inherits a postcondition from an inaccessible one. */
  public static class ChildOfHidden extends HiddenParent {
    /** Creates a ChildOfHidden. */
    public ChildOfHidden() {}

    @Override
    public Integer m() {
      return 2;
    }
  }

  /** The assertion casts each variable to the type with which the postcondition was evaluated. */
  @Test
  public void inheritedPostconditionCastsVariables() throws Exception {
    String property = "result.intValue() == target.limit";
    ExecutableSequence es = execute(Parent.class, Child.class, property);
    assertTrue(es.hasFailure());
    String code = es.toCodeString();
    String receiver = "((" + Parent.class.getCanonicalName() + ") " + name(es, 0) + ")";
    String result = "((java.lang.Number) " + name(es, 1) + ")";
    assertTrue(code, code.contains(result + ".intValue() == " + receiver + ".limit);"));
  }

  /** The assertion contains no cast if the method that is called declares the postcondition. */
  @Test
  public void localPostconditionHasNoCast() throws Exception {
    String property = "result.intValue() == target.limit";
    ExecutableSequence es = execute(Child.class, Child.class, property);
    assertFalse(es.hasFailure());
    String code = es.toCodeString();
    String expected = " " + name(es, 1) + ".intValue() == " + name(es, 0) + ".limit);";
    assertTrue(code, code.contains(expected));
  }

  /** The assertion does not cast a variable to a type that the test cannot name. */
  @Test
  public void inaccessibleTypeHasNoCast() throws Exception {
    String property = "target.equals(target)";
    ExecutableSequence es = execute(HiddenParent.class, ChildOfHidden.class, property);
    assertFalse(es.hasFailure());
    String code = es.toCodeString();
    String receiver = name(es, 0);
    assertTrue(code, code.contains(" " + receiver + ".equals(" + receiver + "));"));
  }

  /**
   * Returns the name of a variable.
   *
   * @param es a sequence
   * @param index the index of the statement that declares the variable
   * @return the name of the variable
   */
  private static String name(ExecutableSequence es, int index) {
    return es.sequence.getVariable(index).getName();
  }

  /**
   * Executes a call to method {@code m} of {@code calledClass}.
   *
   * @param specifiedClass the class whose method {@code m} has a postcondition
   * @param calledClass {@code specifiedClass} or a subclass of it; declares {@code m}
   * @param property the postcondition of {@code specifiedClass.m}
   * @return the result of executing a sequence whose last statement calls {@code m}
   */
  private ExecutableSequence execute(Class<?> specifiedClass, Class<?> calledClass, String property)
      throws Exception {
    String json =
        String.format(
            "[{\"operation\": {\"classname\": \"%s\", \"name\": \"m\", \"parameterTypes\": []},"
                + " \"identifiers\": {\"parameters\": [],"
                + " \"receiverName\": \"target\", \"returnName\": \"result\"},"
                + " \"pre\": [], \"throws\": [], \"post\": [{\"description\": \"d\","
                + " \"guard\": {\"condition\": \"true\", \"description\": \"always\"},"
                + " \"property\": {\"condition\": \"%s\", \"description\": \"d\"}}]}]",
            specifiedClass.getName(), property);
    Path file = tempFolder.getRoot().toPath().resolve("spec.json");
    Files.write(file, json.getBytes(UTF_8));

    // If there is a bridge method, getDeclaredMethod returns the method with the more specific
    // return type.
    Method method = calledClass.getDeclaredMethod("m");
    TypedClassOperation operation = TypedOperation.forMethod(method);
    try (SpecificationCollection collection =
        SpecificationCollection.create(Collections.singletonList(file))) {
      operation.setExecutableSpecification(collection.getExecutableSpecification(method));
      Sequence sequence =
          new Sequence().extend(TypedOperation.forConstructor(calledClass.getConstructor()));
      sequence = sequence.extend(operation, sequence.getLastVariable());
      ExecutableSequence es = new ExecutableSequence(sequence);
      es.execute(new DummyVisitor(), new DummyCheckGenerator());
      return es;
    }
  }
}
