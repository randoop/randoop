package randoop.condition;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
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

/** Tests the assertion for a postcondition that a method inherits from an overridden method. */
public class InheritedPostconditionTest {

  /** Holds the specification file that a test creates. */
  @Rule public TemporaryFolder tempFolder = new TemporaryFolder();

  /** A class whose methods have specifications. */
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
     * Returns this.
     *
     * @return this
     */
    public Parent self() {
      return this;
    }
  }

  /** A class that hides a field and overrides the methods of its superclass. */
  public static class Child extends Parent {
    /** Hides {@link Parent#limit}. */
    @SuppressWarnings("HidingField") // the purpose of this class
    public int limit = 2;

    /** Creates a Child. */
    public Child() {}

    @Override
    public int m() {
      return limit;
    }

    @Override
    public Child self() {
      return this;
    }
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
   * Executes a call to a method, given a postcondition of the method of {@code specifiedClass}.
   *
   * @param specifiedClass the class whose method has the postcondition
   * @param receiverClass the class whose method to call; is {@code specifiedClass} or a subclass
   * @param methodName the name of a method that has no formal parameters
   * @param property a postcondition of the method of {@code specifiedClass}
   * @return the result of executing a sequence whose last statement calls the method
   */
  private ExecutableSequence execute(
      Class<?> specifiedClass, Class<?> receiverClass, String methodName, String property)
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

    Method method = receiverClass.getDeclaredMethod(methodName);
    TypedClassOperation operation = TypedOperation.forMethod(method);
    try (SpecificationCollection collection =
        SpecificationCollection.create(Collections.singletonList(file))) {
      operation.setExecutableSpecification(collection.getExecutableSpecification(method));
      Sequence sequence =
          new Sequence().extend(TypedOperation.forConstructor(receiverClass.getConstructor()));
      assertEquals(1, operation.getInputTypes().size());
      ExecutableSequence es =
          new ExecutableSequence(
              sequence.extend(operation, Collections.singletonList(sequence.getVariable(0))));
      es.execute(new DummyVisitor(), new DummyCheckGenerator());
      return es;
    }
  }
}
