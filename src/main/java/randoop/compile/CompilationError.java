package randoop.compile;

import java.io.IOException;
import java.util.List;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import org.checkerframework.checker.nullness.qual.Nullable;

/** Describes why the Java compiler rejected a class. */
public class CompilationError {

  /** The value of {@link #code} if the compiler does not provide a code. */
  private static final String UNKNOWN_CODE = "unknown";

  /**
   * The compiler's identifier for the kind of error, such as "compiler.err.cant.apply.symbol". The
   * code for a given problem can differ among versions of Java.
   */
  public final String code;

  /** The compiler's explanation of the error. It can contain multiple lines. */
  public final String message;

  /** The line of source code that contains the error, or null if the compiler does not give one. */
  public final @Nullable String sourceLine;

  /**
   * Creates a {@link CompilationError}.
   *
   * @param code the compiler's identifier for the kind of error
   * @param message the compiler's explanation of the error
   * @param sourceLine the line of source code that contains the error, or null if the compiler does
   *     not give one
   */
  public CompilationError(String code, String message, @Nullable String sourceLine) {
    this.code = code;
    this.message = message;
    this.sourceLine = sourceLine;
  }

  /**
   * Returns the first error among {@code diagnostics}, ignoring each warning and each note. A later
   * error is often a consequence of the first one.
   *
   * @param diagnostics the output of a failed compilation, in the order that the compiler issued it
   * @return the first error among {@code diagnostics}, or a {@link CompilationError} whose code is
   *     "unknown" if there is none
   */
  /*package*/ static CompilationError firstError(
      List<Diagnostic<? extends JavaFileObject>> diagnostics) {
    for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics) {
      if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
        String code = diagnostic.getCode();
        return new CompilationError(
            code == null ? UNKNOWN_CODE : code,
            SequenceCompiler.getMessage(diagnostic),
            getSourceLine(diagnostic));
      }
    }
    return new CompilationError(
        UNKNOWN_CODE, "Compilation failed, but the compiler issued no error.", null);
  }

  /**
   * Returns the line of source code that {@code diagnostic} refers to.
   *
   * @param diagnostic a message from the compiler
   * @return the line of source code that {@code diagnostic} refers to, or null if {@code
   *     diagnostic} has no line number or its source code is not readable
   */
  private static @Nullable String getSourceLine(Diagnostic<? extends JavaFileObject> diagnostic) {
    JavaFileObject source = diagnostic.getSource();
    long lineNumber = diagnostic.getLineNumber();
    if (source == null || lineNumber == Diagnostic.NOPOS) {
      return null;
    }
    String[] lines;
    try {
      // Unlike "\\R", this regex matches only the line terminators of Java (JLS section 3.4).
      lines = source.getCharContent(true).toString().split("\r\n|\r|\n", -1);
    } catch (IOException e) {
      return null;
    }
    return (1 <= lineNumber && lineNumber <= lines.length) ? lines[(int) lineNumber - 1] : null;
  }
}
