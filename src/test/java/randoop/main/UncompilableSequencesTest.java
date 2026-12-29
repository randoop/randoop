package randoop.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.junit.Test;
import randoop.compile.CompilationError;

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
    return Arrays.asList(sequences.report(false).split("\\R"));
  }

  @Test
  public void noReportIfEmpty() {
    assertEquals("", new UncompilableSequences().report(true));
  }

  /** The report has one line per code, with the first example, in a deterministic order. */
  @Test
  public void oneLinePerCode() {
    UncompilableSequences sequences = new UncompilableSequences();
    sequences.add(new CompilationError("code.c", "message c", "source c"));
    sequences.add(new CompilationError("code.b", "message b1", "source b1"));
    sequences.add(new CompilationError("code.a", "message a", null));
    sequences.add(new CompilationError("code.b", "message b2", "source b2"));

    List<String> lines = reportLines(sequences);
    assertEquals("", lines.get(0));
    assertEquals("Uncompilable sequences generated (count: 4).", lines.get(1));
    assertEquals(
        Arrays.asList(
            "  count: 2, code: code.b, first message: message b1, source line: source b1",
            "  count: 1, code: code.a, first message: message a, source line: (unknown)",
            "  count: 1, code: code.c, first message: message c, source line: source c"),
        lines.subList(2, 5));
  }

  /** Without fixture code, each uncompilable sequence is due to a bug in Randoop. */
  @Test
  public void adviceWithoutFixtureCode() {
    String report = reportOfOneSequence(false);
    assertTrue(report, report.contains("This is a bug in Randoop."));
    assertTrue(report, report.contains("https://github.com/randoop/randoop/issues"));
    assertTrue(report, report.contains("--log=FILE"));
    assertFalse(report, report.contains("--junit-"));
  }

  /** With fixture code, an uncompilable sequence might be due to an error in that code. */
  @Test
  public void adviceWithFixtureCode() {
    String report = reportOfOneSequence(true);
    assertFalse(report, report.contains("This is a bug in Randoop."));
    assertTrue(report, report.contains("--junit-before-each"));
    assertTrue(report, report.contains("correct that file"));
    assertTrue(report, report.contains("https://github.com/randoop/randoop/issues"));
    assertTrue(report, report.contains("--log=FILE"));
  }

  /**
   * Returns the report of one uncompilable sequence.
   *
   * @param hasFixtureCode true if the user supplied fixture code
   * @return the report of one uncompilable sequence
   */
  private static String reportOfOneSequence(boolean hasFixtureCode) {
    UncompilableSequences sequences = new UncompilableSequences();
    sequences.add(new CompilationError("code", "message", "source"));
    return sequences.report(hasFixtureCode);
  }

  /** A message with multiple lines occupies one line of the report. */
  @Test
  public void multiLineMessage() {
    UncompilableSequences sequences = new UncompilableSequences();
    sequences.add(new CompilationError("code", "first\r\n  second\n  third", "    f(\"a  b\");"));
    assertEquals(
        "  count: 1, code: code, first message: first second third, source line: f(\"a  b\");",
        reportLines(sequences).get(2));
  }

  /** The report uses ASCII digits in every locale, because a program might parse the report. */
  @Test
  public void localeWithOtherDigits() {
    Locale defaultLocale = Locale.getDefault();
    Locale formatLocale = Locale.getDefault(Locale.Category.FORMAT);
    Locale displayLocale = Locale.getDefault(Locale.Category.DISPLAY);
    // The digits of this locale are Arabic-Indic digits.
    Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"));
    try {
      UncompilableSequences sequences = new UncompilableSequences();
      sequences.add(new CompilationError("code", "message", "source"));
      List<String> lines = reportLines(sequences);
      assertEquals("Uncompilable sequences generated (count: 1).", lines.get(1));
      assertEquals(
          "  count: 1, code: code, first message: message, source line: source", lines.get(2));
    } finally {
      // This call also sets the category-specific locales, so it must come first.
      Locale.setDefault(defaultLocale);
      Locale.setDefault(Locale.Category.FORMAT, formatLocale);
      Locale.setDefault(Locale.Category.DISPLAY, displayLocale);
    }
  }

  /** The time to abbreviate text is not quadratic in the length of a run of spaces. */
  @Test(timeout = 10000)
  public void longRunOfSpaces() {
    String spaces = String.join("", Collections.nCopies(200000, " "));
    UncompilableSequences sequences = new UncompilableSequences();
    sequences.add(new CompilationError("code", "message", "\"" + spaces + "\""));
    assertEquals(
        "  count: 1, code: code, first message: message, source line: \""
            + spaces.substring(0, MAX_LENGTH - 1)
            + "...",
        reportLines(sequences).get(2));
  }

  /** The report truncates a long message and a long source line. */
  @Test
  public void longText() {
    String maximal = String.join("", Collections.nCopies(MAX_LENGTH, "x"));
    UncompilableSequences sequences = new UncompilableSequences();
    sequences.add(new CompilationError("code", maximal, maximal + "y"));
    assertEquals(
        "  count: 1, code: code, first message: " + maximal + ", source line: " + maximal + "...",
        reportLines(sequences).get(2));
  }
}
