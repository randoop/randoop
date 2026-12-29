package randoop.condition;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
import randoop.sequence.Variable;
import randoop.test.DummyCheckGenerator;
import randoop.types.JavaTypes;

/** Tests a postcondition of a method that returns no value. */
public class VoidPostconditionTest {

  /** Holds the specification file that a test creates. */
  @Rule public TemporaryFolder tempFolder = new TemporaryFolder();

  /** A class that has void methods. */
  public static class Counter {
    /** The most recent argument to {@link #set}. */
    private int value = 0;

    /** The most recent argument to {@link #setStatic}. */
    private static int staticValue = 0;

    /** Creates a Counter. */
    public Counter() {}

    /**
     * Returns the value.
     *
     * @return the value
     */
    public int get() {
      return value;
    }

    /**
     * Returns the static value.
     *
     * @return the static value
     */
    public static int getStatic() {
      return staticValue;
    }

    /**
     * Sets the value.
     *
     * @param x the new value
     */
    public void set(int x) {
      value = x;
    }

    /**
     * Sets the static value.
     *
     * @param x the new value
     */
    public static void setStatic(int x) {
      staticValue = x;
    }
  }

  /** The call satisfies the postcondition of an instance method. */
  @Test
  public void satisfiedPostcondition() throws Exception {
    ExecutableSequence es = execute("set", "target.get() == x");
    assertFalse(es.hasFailure());
    String code = es.toCodeString();
    assertTrue(code, code.contains("(\"Post-condition: d\", counter0.get() == int1);"));
  }

  /** The call violates the postcondition of an instance method. */
  @Test
  public void violatedPostcondition() throws Exception {
    assertTrue(execute("set", "target.get() != x").hasFailure());
  }

  /** The call satisfies the postcondition of a static method. */
  @Test
  public void satisfiedStaticPostcondition() throws Exception {
    String getter = Counter.class.getCanonicalName() + ".getStatic()";
    ExecutableSequence es = execute("setStatic", getter + " == x");
    assertFalse(es.hasFailure());
    String code = es.toCodeString();
    assertTrue(code, code.contains("(\"Post-condition: d\", " + getter + " == int0);"));
  }

  /**
   * Executes a call to a method of {@link Counter} that has a postcondition.
   *
   * @param methodName the name of a void method of {@link Counter} that takes an int
   * @param property a postcondition of the method
   * @return the result of executing a sequence whose last statement calls the method
   */
  private ExecutableSequence execute(String methodName, String property) throws Exception {
    String json =
        String.format(
            "[{\"operation\": {\"classname\": \"%s\", \"name\": \"%s\","
                + " \"parameterTypes\": [\"int\"]},"
                + " \"identifiers\": {\"parameters\": [\"x\"],"
                + " \"receiverName\": \"target\", \"returnName\": \"result\"},"
                + " \"pre\": [], \"throws\": [], \"post\": [{\"description\": \"d\","
                + " \"guard\": {\"condition\": \"true\", \"description\": \"always\"},"
                + " \"property\": {\"condition\": \"%s\", \"description\": \"d\"}}]}]",
            Counter.class.getName(), methodName, property);
    Path file = tempFolder.getRoot().toPath().resolve("spec.json");
    Files.write(file, json.getBytes(UTF_8));

    Method method = Counter.class.getMethod(methodName, int.class);
    TypedClassOperation operation = TypedOperation.forMethod(method);
    try (SpecificationCollection collection =
        SpecificationCollection.create(Collections.singletonList(file))) {
      operation.setExecutableSpecification(collection.getExecutableSpecification(method));

      Sequence sequence = new Sequence();
      if (!operation.isStatic()) {
        sequence = sequence.extend(TypedOperation.forConstructor(Counter.class.getConstructor()));
      }
      sequence =
          sequence.extend(TypedOperation.createPrimitiveInitialization(JavaTypes.INT_TYPE, 7));
      List<Variable> inputs = new ArrayList<>();
      for (int i = 0; i < sequence.size(); i++) {
        inputs.add(sequence.getVariable(i));
      }
      assertEquals(operation.getInputTypes().size(), inputs.size());
      ExecutableSequence es = new ExecutableSequence(sequence.extend(operation, inputs));
      es.execute(new DummyVisitor(), new DummyCheckGenerator());
      return es;
    }
  }
}
