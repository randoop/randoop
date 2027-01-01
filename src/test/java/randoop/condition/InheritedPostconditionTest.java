package randoop.condition;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.DummyVisitor;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.test.DummyCheckGenerator;

/** Tests the assertion for a postcondition that a method inherits from an overridden method. */
public class InheritedPostconditionTest {

  /** Holds the specification file that a test creates. */
  @Rule public TemporaryFolder tempFolder = new TemporaryFolder();

  /** A class whose methods have postconditions. */
  public static class Parent {
    /** A field that {@link Child} hides. */
    public int limit = 1;

    /** Creates a Parent. */
    public Parent() {}

    /**
     * Returns the limit.
     *
     * @return the limit
     */
    public int m() {
      return limit;
    }

    /**
     * Returns a number.
     *
     * @return a number
     */
    public Number number() {
      return 1;
    }

    /**
     * Returns this.
     *
     * @return this
     */
    public Parent self() {
      return this;
    }

    /**
     * Returns a list.
     *
     * @return a list
     */
    public List<?> list() {
      return Collections.singletonList("a");
    }

    /**
     * Returns an array of lists.
     *
     * @return an array of lists
     */
    public List<?>[] lists() {
      return new List<?>[] {list()};
    }

    /**
     * Returns false. Is overloaded.
     *
     * @param o ignored
     * @return false
     */
    public boolean check(Object o) {
      return false;
    }

    /**
     * Returns true. Is overloaded.
     *
     * @param s ignored
     * @return true
     */
    public boolean check(String s) {
      return true;
    }
  }

  /** A class that hides a field and overrides the methods of its superclass. */
  public static class Child extends Parent {
    /** Hides {@link Parent#limit}. */
    @SuppressWarnings("HidingField") // The purpose of this class is to hide a field.
    public int limit = 2;

    /** Creates a Child. */
    public Child() {}

    @Override
    public int m() {
      return limit;
    }

    @Override
    public Integer number() {
      return 2;
    }

    @Override
    public Child self() {
      return this;
    }

    @Override
    public List<String> list() {
      return Collections.singletonList("b");
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"}) // generic array creation
    public List<String>[] lists() {
      return new List[] {list()};
    }
  }

  /** A class, which a generated test cannot name, whose method has a postcondition. */
  static class HiddenParent {
    /** A field that each subclass inherits. */
    public int limit = 1;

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

  /**
   * An accessible class that does not override the method of its inaccessible superclass. The
   * compiler creates a bridge method in this class.
   */
  public static class BridgeToHidden extends HiddenParent {
    /** Creates a BridgeToHidden. */
    public BridgeToHidden() {}
  }

  /**
   * Returns false. Is overloaded.
   *
   * @param o ignored
   * @return false
   */
  public static boolean isChildOfHidden(Object o) {
    return false;
  }

  /**
   * Returns true. Is overloaded.
   *
   * @param c ignored
   * @return true
   */
  public static boolean isChildOfHidden(ChildOfHidden c) {
    return true;
  }

  /** A class whose name is the same as that of a dummy variable. */
  @SuppressWarnings("IdentifierName") // the purpose of this class
  public static class x1 {
    /** Do not instantiate. */
    private x1() {
      throw new Error("Do not instantiate");
    }

    /** A class whose method has a specification. */
    public static class Base {
      /** A field that {@link Derived} hides. */
      public int limit = 1;

      /** Creates a Base. */
      public Base() {}

      /**
       * Returns the limit.
       *
       * @return the limit
       */
      public int m() {
        return limit;
      }
    }

    /** A class that hides a field and overrides the method of its superclass. */
    public static class Derived extends Base {
      /** Hides {@link Base#limit}. */
      @SuppressWarnings("HidingField") // the purpose of this class
      public int limit = 2;

      /** Creates a Derived. */
      public Derived() {}

      @Override
      public int m() {
        return limit;
      }
    }
  }

  /** The assertion casts each variable to the type with which the postcondition was evaluated. */
  @Test
  public void inheritedPostconditionCastsVariables() throws Exception {
    String property = "result.intValue() == target.limit";
    ExecutableSequence es = execute(Parent.class, Child.class, "number", property);
    assertTrue(es.hasFailure());
    String receiver = "((" + Parent.class.getCanonicalName() + ") " + name(es, 0) + ")";
    String result = "((java.lang.Number) " + name(es, 1) + ")";
    assertAssertion(es, result + ".intValue() == " + receiver + ".limit");
  }

  /** The assertion accesses the field of the receiver that the inherited postcondition denotes. */
  @Test
  public void receiverHidesField() throws Exception {
    ExecutableSequence es = execute(Parent.class, Child.class, "m", "result == target.limit");
    assertTrue(es.hasFailure());
    assertAssertion(es, "int1 == ((" + Parent.class.getCanonicalName() + ") child0).limit");
  }

  /** The assertion accesses the field of the result that the inherited postcondition denotes. */
  @Test
  public void resultHidesField() throws Exception {
    ExecutableSequence es = execute(Parent.class, Child.class, "self", "result.limit == 2");
    assertTrue(es.hasFailure());
    assertAssertion(es, "((" + Parent.class.getCanonicalName() + ") child1).limit == 2");
  }

  /**
   * The assertion casts a result that has type arguments, so that it calls the same overload of
   * {@code check} that Randoop called.
   */
  @Test
  public void parameterizedResultIsCast() throws Exception {
    String property = "target.check(result.get(0))";
    ExecutableSequence es = execute(Parent.class, Child.class, "list", property);
    assertTrue(es.hasFailure());
    String receiver = "((" + Parent.class.getCanonicalName() + ") " + name(es, 0) + ")";
    String result = "((java.util.List) " + name(es, 1) + ")";
    assertAssertion(es, receiver + ".check(" + result + ".get(0))");
  }

  /** The assertion casts a result that is an array whose element type has type arguments. */
  @Test
  public void parameterizedArrayResultIsCast() throws Exception {
    String property = "target.check(result[0].get(0))";
    ExecutableSequence es = execute(Parent.class, Child.class, "lists", property);
    assertTrue(es.hasFailure());
    String receiver = "((" + Parent.class.getCanonicalName() + ") " + name(es, 0) + ")";
    String result = "((java.util.List[]) " + name(es, 1) + ")";
    assertAssertion(es, receiver + ".check(" + result + "[0].get(0))");
  }

  /** The type name in a cast is unchanged, even if it contains the name of a dummy variable. */
  @Test
  public void typeNameContainsDummyName() throws Exception {
    ExecutableSequence es = execute(x1.Base.class, x1.Derived.class, "m", "result == target.limit");
    assertTrue(es.hasFailure());
    assertAssertion(es, "int1 == ((" + x1.Base.class.getCanonicalName() + ") derived0).limit");
  }

  /** The assertion contains no cast if the postcondition is not inherited. */
  @Test
  public void noUnnecessaryCast() throws Exception {
    ExecutableSequence es = execute(Parent.class, Parent.class, "m", "result != target.limit");
    assertTrue(es.hasFailure());
    assertAssertion(es, "int1 != parent0.limit");
  }

  /** The assertion contains no cast if the overriding method declares the postcondition. */
  @Test
  public void localPostconditionHasNoCast() throws Exception {
    String property = "result.intValue() == target.limit";
    ExecutableSequence es = execute(Child.class, Child.class, "number", property);
    assertFalse(es.hasFailure());
    assertAssertion(es, name(es, 1) + ".intValue() == " + name(es, 0) + ".limit");
  }

  /** The assertion does not cast a variable to a type that the test cannot name. */
  @Test
  public void inaccessibleTypeHasNoCast() throws Exception {
    String property = "target.equals(target)";
    ExecutableSequence es = execute(HiddenParent.class, ChildOfHidden.class, "m", property);
    assertFalse(es.hasFailure());
    String receiver = name(es, 0);
    assertAssertion(es, receiver + ".equals(" + receiver + ")");
  }

  /** A postcondition can use a member of an inaccessible class that declares the method. */
  @Test
  public void memberOfInaccessibleClass() throws Exception {
    for (Class<?> calledClass : Arrays.asList(ChildOfHidden.class, BridgeToHidden.class)) {
      ExecutableSequence es = execute(HiddenParent.class, calledClass, "m", "target.limit == 1");
      assertFalse(es.hasFailure());
      assertAssertion(es, name(es, 0) + ".limit == 1");
    }
  }

  /**
   * If the declaring class is inaccessible, the evaluation of a postcondition calls the same
   * overload as the assertion does.
   */
  @Test
  public void overloadForInaccessibleClass() throws Exception {
    String method = InheritedPostconditionTest.class.getName() + ".isChildOfHidden";
    ExecutableSequence es =
        execute(HiddenParent.class, ChildOfHidden.class, "m", method + "(target)");
    assertFalse(es.hasFailure());
    assertAssertion(es, method + "(" + name(es, 0) + ")");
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
   * Asserts that the code for {@code es} asserts {@code condition}.
   *
   * @param es an executed sequence
   * @param condition the expected source code of the postcondition
   */
  private static void assertAssertion(ExecutableSequence es, String condition) {
    String code = es.toCodeString();
    assertTrue(code, code.contains("(\"Post-condition: d\", " + condition + ");"));
  }

  /**
   * Executes a call to a method of {@code calledClass}, given a postcondition of the method of
   * {@code specifiedClass}.
   *
   * @param specifiedClass the class whose method has the postcondition
   * @param calledClass the class whose method to call, which it declares; is {@code specifiedClass}
   *     or a subclass
   * @param methodName the name of a method that has no formal parameters
   * @param property the postcondition of the method of {@code specifiedClass}
   * @return the result of executing a sequence whose last statement calls the method
   */
  private ExecutableSequence execute(
      Class<?> specifiedClass, Class<?> calledClass, String methodName, String property)
      throws Exception {
    String json =
        String.format(
            "[{\"operation\": {\"classname\": \"%s\", \"name\": \"%s\","
                + " \"parameterTypes\": []},"
                + " \"identifiers\": {\"parameters\": [],"
                + " \"receiverName\": \"target\", \"returnName\": \"result\"},"
                + " \"pre\": [], \"throws\": [], \"post\": [{\"description\": \"d\","
                + " \"guard\": {\"condition\": \"true\", \"description\": \"always\"},"
                + " \"property\": {\"condition\": \"%s\", \"description\": \"d\"}}]}]",
            specifiedClass.getName(), methodName, property);
    Path file = tempFolder.getRoot().toPath().resolve("spec.json");
    Files.write(file, json.getBytes(UTF_8));

    // If there is a bridge method, getDeclaredMethod returns the method with the more specific
    // return type.
    Method method = calledClass.getDeclaredMethod(methodName);
    TypedClassOperation operation = TypedOperation.forMethod(method);
    try (SpecificationCollection collection =
        SpecificationCollection.create(Collections.singletonList(file))) {
      operation.setExecutableSpecification(collection.getExecutableSpecification(method));
      Sequence sequence =
          new Sequence().extend(TypedOperation.forConstructor(calledClass.getConstructor()));
      assertEquals(1, operation.getInputTypes().size());
      sequence = sequence.extend(operation, sequence.getLastVariable());
      ExecutableSequence es = new ExecutableSequence(sequence);
      es.execute(new DummyVisitor(), new DummyCheckGenerator());
      return es;
    }
  }
}
