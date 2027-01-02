package randoop.compile;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import randoop.main.RandoopBug;

/**
 * Compiler for Java source code files, each of which must be encoded in UTF-8. Ignores each other
 * source file on the classpath.
 */
public class FileCompiler {

  /**
   * The command-line options that prevent the compiler from compiling a source file that it finds
   * on the classpath. Without these options, if the classpath contains both a class file and a
   * newer source file for a class, then the compiler compiles the source file, which might contain
   * an error. Randoop tests the class file.
   */
  /*package*/ static final List<String> EMPTY_SOURCE_PATH =
      Collections.unmodifiableList(Arrays.asList("-sourcepath", ""));

  /** The command-line options for running this compiler. */
  private final List<String> options;

  /** The compiler object. */
  private final JavaCompiler compiler;

  /** Creates a {@link FileCompiler} with no command-line options. */
  public FileCompiler() {
    this(new ArrayList<>(0));
  }

  /**
   * Creates a {@link FileCompiler} with the given command-line options.
   *
   * @param options the <a
   *     href="https://docs.oracle.com/javase/7/docs/api/javax/tools/JavaCompiler.html">command-line</a>
   *     arguments for the {@code JavaCompiler}
   */
  public FileCompiler(List<String> options) {
    this.options = options;
    this.compiler = ToolProvider.getSystemJavaCompiler();
  }

  /**
   * Compile the given source files, writing resulting class files to the destination directory.
   *
   * @param sourceFiles the Java source files
   * @param destinationDir the destination directory for class files
   * @throws FileCompilerException if the compilation fails
   */
  public void compile(List<File> sourceFiles, Path destinationDir) {
    // Set the destination directory for the compiler
    List<String> compilerOptions = new ArrayList<>(options);
    compilerOptions.add("-d");
    compilerOptions.add(destinationDir.toString());
    compilerOptions.add("-XDuseUnsharedTable");
    compilerOptions.addAll(EMPTY_SOURCE_PATH);

    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    try (StandardJavaFileManager fileManager =
        compiler.getStandardFileManager(diagnostics, null, UTF_8)) {
      Iterable<? extends JavaFileObject> filesToCompile =
          fileManager.getJavaFileObjectsFromFiles(sourceFiles);

      JavaCompiler.CompilationTask task =
          compiler.getTask(null, fileManager, diagnostics, compilerOptions, null, filesToCompile);

      Boolean succeeded = task.call();
      if (succeeded == null || !succeeded) {
        throw new FileCompilerException(
            "Compilation failed", sourceFiles, compilerOptions, diagnostics);
      }
    } catch (IOException e) {
      throw new RandoopBug(e);
    }
  }

  /**
   * Compile the given source file, writing resulting class files to the destination directory.
   *
   * @param sourceFile the Java source file
   * @param destinationDir the destination directory for class files
   * @throws FileCompilerException if the compilation fails
   */
  public void compile(Path sourceFile, Path destinationDir) {
    compile(Collections.singletonList(sourceFile.toFile()), destinationDir);
  }

  /** Exception for errors during compilation using {@link FileCompiler}. */
  public static class FileCompilerException extends RuntimeException {

    /** ID for serializing this class. */
    private static final long serialVersionUID = 8362158619216912395L;

    /** The list of source files for the compilation. */
    @SuppressWarnings("serial") // TODO: use a serializable type.
    private final List<File> sourceFiles;

    /** The compiler options. */
    @SuppressWarnings("serial") // TODO: use a serializable type.
    private final List<String> options;

    /** The compiler diagnostics. */
    @SuppressWarnings("serial")
    private final DiagnosticCollector<JavaFileObject> diagnostics;

    /**
     * Creates a {@link FileCompilerException} with the error message, the list of source classes,
     * and compiler diagnostics from the compilation.
     *
     * @param message the exception message
     * @param sourceFiles the list of source files
     * @param options the list of compiler options
     * @param diagnostics the compiler diagnostics
     */
    /*package*/ FileCompilerException(
        String message,
        List<File> sourceFiles,
        List<String> options,
        DiagnosticCollector<JavaFileObject> diagnostics) {
      super(message);
      this.sourceFiles = sourceFiles;
      this.options = options;
      this.diagnostics = diagnostics;
    }

    /**
     * Returns the list of source files used in the compilation that generated this error.
     *
     * @return the list of source files for which compilation generated this exception
     */
    public List<File> getSourceFiles() {
      return sourceFiles;
    }

    /**
     * Returns the list of compiler options used in the compilation that generated this error.
     *
     * @return the list of compiler options for which compilation generated this exception
     */
    public List<String> getOptions() {
      return options;
    }

    /**
     * Returns the compiler diagnostics for the compilation that generated this exception.
     *
     * @return the compiler diagnostics for the compilation that generated this exception
     */
    public DiagnosticCollector<JavaFileObject> getDiagnostics() {
      return diagnostics;
    }
  }
}
