package randoop.main;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.Globals;

/**
 * Records the sequences that Randoop discards because they do not compile. Randoop should generate
 * only compilable code, so each such sequence reveals a bug in Randoop.
 */
class UncompilableSequences {

  /** The maximum number of characters of a message or of a source line that a report contains. */
  private static final int MAX_LENGTH = 1000;

  /** The number of sequences recorded. */
  private int count = 0;

  /** Maps a compiler's diagnostic code to the sequences with that code. */
  private final Map<String, Failures> failuresByCode = new TreeMap<>();

  /** The sequences for which the compiler issues one diagnostic code. */
  private static class Failures {

    /** The number of sequences. */
    int count = 0;

    /** The compiler's message for the first sequence. */
    final String message;

    /** The source line that the compiler rejected in the first sequence, or null if none. */
    final @Nullable String sourceLine;

    /**
     * Creates a {@link Failures} that counts no sequences.
     *
     * @param message the compiler's message for the first sequence
     * @param sourceLine the source line that the compiler rejected in the first sequence, or null
     *     if the compiler does not give one
     */
    Failures(String message, @Nullable String sourceLine) {
      this.message = message;
      this.sourceLine = sourceLine;
    }
  }

  /** Creates an {@link UncompilableSequences} that contains no sequences. */
  UncompilableSequences() {}

  /**
   * Records one sequence that does not compile.
   *
   * @param diagnosticCode the compiler's code for the error, such as
   *     "compiler.err.cant.apply.symbol"
   * @param message the compiler's message
   * @param sourceLine the source line that the compiler rejected, or null if the compiler does not
   *     give one
   */
  void add(String diagnosticCode, String message, @Nullable String sourceLine) {
    count++;
    failuresByCode.computeIfAbsent(diagnosticCode, k -> new Failures(message, sourceLine)).count++;
  }

  /**
   * Returns a report that asks the user to report a bug in Randoop. For each diagnostic code, the
   * report has one line, which contains the number of sequences and the first example. The most
   * frequent code comes first.
   *
   * @return a multi-line report about the recorded sequences, or the empty string if there are none
   */
  String report() {
    if (count == 0) {
      return "";
    }
    List<Map.Entry<String, Failures>> entries = new ArrayList<>(failuresByCode.entrySet());
    // The sort is stable, so entries with equal counts remain in alphabetical order.
    entries.sort((e1, e2) -> Integer.compare(e2.getValue().count, e1.getValue().count));

    StringJoiner sj = new StringJoiner(Globals.lineSep, Globals.lineSep, Globals.lineSep);
    // A script might depend on the format of this line; RandoopRunStatus does.
    sj.add(String.format("Uncompilable sequences generated (count: %d).", count));
    for (Map.Entry<String, Failures> entry : entries) {
      Failures failures = entry.getValue();
      String sourceLine = failures.sourceLine;
      sj.add(
          String.format(
              "  count: %d, code: %s, first message: %s, source line: %s",
              failures.count,
              entry.getKey(),
              abbreviate(failures.message),
              sourceLine == null ? "(unknown)" : abbreviate(sourceLine)));
    }
    sj.add("Randoop discarded each of these sequences.  This is a bug in Randoop.");
    sj.add("Please report it at https://github.com/randoop/randoop/issues ,");
    sj.add("providing the above lines and the information requested at");
    sj.add("https://randoop.github.io/randoop/manual/index.html#bug-reporting .");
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
    String line = text.trim().replaceAll("\\s*\\R\\s*", " ");
    return line.length() <= MAX_LENGTH ? line : line.substring(0, MAX_LENGTH) + "...";
  }
}
