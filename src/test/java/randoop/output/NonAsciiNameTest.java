package randoop.output;

import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.test.DummyCheckGenerator;

/**
 * Tests that {@link JUnitCreator} writes each non-ASCII character of an identifier as a Unicode
 * escape, so that a user can compile the test no matter what the default charset is.
 */
public class NonAsciiNameTest {

  /**
   * Input class whose methods have non-ASCII names. The names are not written as Unicode escapes
   * because google-java-format cannot format an identifier that contains a Unicode escape.
   */
  public static class Input {
    public static int été() {
      return 1;
    }

    /** The name contains U+0560. JavaParser cannot parse the name unless U+0560 is escaped. */
    public static int xՠ() {
      return 2;
    }

    /** The name contains the supplementary character U+10428. */
    public static int y𐐨() {
      return 3;
    }
  }

  @Test
  public void testLatin1Name() throws Exception {
    checkTestClass("\u00e9t\u00e9", "\\u00e9t\\u00e9");
  }

  @Test
  public void testNameUnknownToJavaParser() throws Exception {
    checkTestClass("x\u0560", "x\\u0560");
  }

  @Test
  public void testSupplementaryCharacter() throws Exception {
    checkTestClass("y\ud801\udc28", "y\\ud801\\udc28");
  }

  /**
   * Fails unless the test class for a call to a method is ASCII and contains the escaped name of
   * the method.
   *
   * @param methodName the name of a method of {@link Input}
   * @param escapedName {@code methodName}, with each non-ASCII character as a Unicode escape
   */
  private static void checkTestClass(String methodName, String escapedName) throws Exception {
    Method method = Input.class.getMethod(methodName);
    ExecutableSequence eseq =
        new ExecutableSequence(
            new Sequence().extend(TypedOperation.forMethod(method), new ArrayList<>()));
    eseq.execute(new DummyVisitor(), new DummyCheckGenerator());

    String code =
        JUnitCreator.getTestCreator(null, null, null, null, null)
            .createTestClass(
                "RegressionTest0", new NameGenerator("test"), Collections.singletonList(eseq))
            .toString();

    assertTrue(code, code.contains("." + escapedName + "()"));
    assertTrue(code, code.chars().allMatch(c -> c < 128));
  }
}
