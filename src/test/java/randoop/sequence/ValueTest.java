package randoop.sequence;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import randoop.main.GenInputsAbstract;

/** Tests for {@link Value}. */
public class ValueTest {

  /**
   * Tests that the cache used by {@link Value#escapedStringLengthOk} is invalidated when {@link
   * GenInputsAbstract#string_maxlen} changes.
   */
  @Test
  public void testEscapedStringLengthOkCacheInvalidation() {
    int originalMaxlen = GenInputsAbstract.string_maxlen;
    try {
      // "\n" has length 1, but its escaped form "\\n" has length 2.
      GenInputsAbstract.string_maxlen = 1;
      assertFalse(Value.escapedStringLengthOk("\n"));
      GenInputsAbstract.string_maxlen = 2;
      assertTrue(Value.escapedStringLengthOk("\n"));
    } finally {
      GenInputsAbstract.string_maxlen = originalMaxlen;
    }
  }

  /**
   * Tests that a backslash does not follow a high surrogate in a string literal. {@code javac}
   * version 17 misreads such a literal.
   */
  @Test
  public void testLoneSurrogate() {
    assertEquals("(\"\\ud800\" + \"\\\\u000a\")", Value.toCodeString("\ud800" + "\\u000a"));
    assertEquals(
        "(\"x\\ud800\" + \"\\\\\\udbff\" + \"\\\\\")",
        Value.toCodeString("x\ud800" + "\\\udbff" + "\\"));

    // These literals need no change.
    assertEquals("\"\\ud800\"", Value.toCodeString("\ud800"));
    assertEquals("\"\\ud800\\n\"", Value.toCodeString("\ud800\n"));
    assertEquals("\"\\udc00\\\\u000a\"", Value.toCodeString("\udc00\\u000a"));
    assertEquals("\"\\ud83d\\ude00\\\\u000a\"", Value.toCodeString("\ud83d\ude00\\u000a"));
    assertEquals("\"\\\\ud800\\\\\"", Value.toCodeString("\\ud800\\"));
    assertEquals("'\\ud800'", Value.toCodeString('\ud800'));
  }
}
