package randoop.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/** Tests of {@link UncompilableSequences}. */
public class UncompilableSequencesTest {

  /** The longest message or source line that a report contains, not counting a final "...". */
  private static final int MAX_LENGTH = 1000;

  /**
   * Returns the lines of the report of {@code sequences}.
   *
   * @param sequences sequences that do not compile
   * @return the lines of the report
   */
  private static List<String> reportLines(UncompilableSequences sequences) {
    return Arrays.asList(sequences.report().split("\\R"));
  }

  @Test
  public void noReportIfEmpty() {
    assertEquals("", new UncompilableSequences().report());
  }

  /** The report has one line per code, with the first example, in a deterministic order. */
  @Test
  public void oneLinePerCode() {
    UncompilableSequences sequences = new UncompilableSequences();
    sequences.add("code.c", "message c", "source c");
    sequences.add("code.b", "message b1", "source b1");
    sequences.add("code.a", "message a", null);
    sequences.add("code.b", "message b2", "source b2");

    List<String> lines = reportLines(sequences);
    assertEquals("", lines.get(0));
    assertEquals("Uncompilable sequences generated (count: 4).", lines.get(1));
    assertEquals(
        Arrays.asList(
            "  count: 2, code: code.b, first message: message b1, source line: source b1",
            "  count: 1, code: code.a, first message: message a, source line: (unknown)",
            "  count: 1, code: code.c, first message: message c, source line: source c"),
        lines.subList(2, 5));
    assertTrue(lines.get(5).contains("bug in Randoop"));
    assertTrue(lines.get(6).contains("https://github.com/randoop/randoop/issues"));
  }

  /** A message with multiple lines occupies one line of the report. */
  @Test
  public void multiLineMessage() {
    UncompilableSequences sequences = new UncompilableSequences();
    sequences.add("code", "first\r\n  second\n  third", "    f(\"a  b\");");
    assertEquals(
        "  count: 1, code: code, first message: first second third, source line: f(\"a  b\");",
        reportLines(sequences).get(2));
  }

  /** The report truncates a long message and a long source line. */
  @Test
  public void longText() {
    String maximal = String.join("", Collections.nCopies(MAX_LENGTH, "x"));
    UncompilableSequences sequences = new UncompilableSequences();
    sequences.add("code", maximal, maximal + "y");
    assertEquals(
        "  count: 1, code: code, first message: " + maximal + ", source line: " + maximal + "...",
        reportLines(sequences).get(2));
  }
}
