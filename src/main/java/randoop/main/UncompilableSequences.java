package randoop.main;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;
import randoop.Globals;
import randoop.compile.CompilationError;

/**
 * Records the sequences that Randoop discards because they do not compile. Randoop should generate
 * only compilable code, so each such sequence reveals a bug in Randoop, unless the error is in
 * fixture code that the user supplied.
 */
class UncompilableSequences {

  /** The maximum number of characters of a message or of a source line that a report contains. */
  private static final int MAX_LENGTH = 1000;

  /** The number of sequences recorded. */
  private int count = 0;

  /** Maps a compiler's diagnostic code to the sequences with that code. */
  private final Map<String, Failures> failuresByCode = new TreeMap<>();

  /**
   * The sequences for which the compiler issues one diagnostic code. This class retains only one
   * error, because a long run can discard many sequences.
   */
  private static class Failures {

    /** The number of sequences. */
    int count = 0;

    /** The error for the first sequence. */
    final CompilationError firstError;

    /**
     * Creates a {@link Failures} that counts no sequences.
     *
     * @param firstError the error for the first sequence
     */
    Failures(CompilationError firstError) {
      this.firstError = firstError;
    }
  }

  /** Creates an {@link UncompilableSequences} that contains no sequences. */
  UncompilableSequences() {}

  /**
   * Records one sequence that does not compile.
   *
   * @param error the reason that the sequence does not compile
   */
  void add(CompilationError error) {
    count++;
    failuresByCode.computeIfAbsent(error.code, k -> new Failures(error)).count++;
  }

  /**
   * Returns a report that asks the user to correct the fixture code, if any, or to report a bug in
   * Randoop. For each diagnostic code, the report has one line, which contains the number of
   * sequences and the first example. The most frequent code comes first.
   *
   * @param hasFixtureCode true if the user supplied code that each test contains, as with the
   *     command-line option {@code --junit-before-each}
   * @return a multi-line report about the recorded sequences, or the empty string if there are none
   */
  String report(boolean hasFixtureCode) {
    if (count == 0) {
      return "";
    }
    List<Map.Entry<String, Failures>> entries = new ArrayList<>(failuresByCode.entrySet());
    // The sort is stable, so entries with equal counts remain in alphabetical order.
    entries.sort((e1, e2) -> Integer.compare(e2.getValue().count, e1.getValue().count));

    StringJoiner sj = new StringJoiner(Globals.lineSep, Globals.lineSep, Globals.lineSep);
    // A script might depend on the format of this line; RandoopRunStatus does.
    sj.add(String.format(Locale.ROOT, "Uncompilable sequences generated (count: %d).", count));
    for (Map.Entry<String, Failures> entry : entries) {
      Failures failures = entry.getValue();
      String sourceLine = failures.firstError.sourceLine;
      sj.add(
          String.format(
              Locale.ROOT,
              "  count: %d, code: %s, first message: %s, source line: %s",
              failures.count,
              entry.getKey(),
              abbreviate(failures.firstError.message),
              sourceLine == null ? "(unknown)" : abbreviate(sourceLine)));
    }
    if (hasFixtureCode) {
      sj.add(
          "Randoop discarded each of these sequences.  If a source line above comes from a file");
      sj.add("that you supplied with an option such as --junit-before-each, correct that file.");
      sj.add("Otherwise, this is a bug in Randoop.");
    } else {
      sj.add("Randoop discarded each of these sequences.  This is a bug in Randoop.");
    }
    sj.add("Please report it at https://github.com/randoop/randoop/issues ,");
    sj.add("providing the above lines and the information requested at");
    sj.add("https://randoop.github.io/randoop/manual/index.html#bug-reporting .");
    sj.add("To log the complete source code of each discarded test, run Randoop with --log=FILE .");
    return sj.toString();
  }

  /**
   * Returns {@code text} as a single line of limited length.
   *
   * @param text text that can contain line separators
   * @return {@code text}, without leading and trailing whitespace, with a space in place of each
   *     line separator and the whitespace around it, and truncated if it is long
   */
  private static String abbreviate(String text) {
    StringJoiner sj = new StringJoiner(" ");
    for (String piece : text.split("\\R")) {
      String trimmed = piece.trim();
      if (!trimmed.isEmpty()) {
        sj.add(trimmed);
      }
    }
    String line = sj.toString();
    return line.length() <= MAX_LENGTH ? line : line.substring(0, MAX_LENGTH) + "...";
  }
}
