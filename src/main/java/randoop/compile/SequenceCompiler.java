package randoop.compile;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import org.checkerframework.checker.calledmethods.qual.EnsuresCalledMethods;
import org.checkerframework.checker.mustcall.qual.MustCall;
import org.checkerframework.checker.mustcall.qual.Owning;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.BinaryName;
import org.checkerframework.checker.signature.qual.DotSeparatedIdentifiers;
import org.checkerframework.checker.signature.qual.Identifier;
import org.plumelib.reflection.ReflectionPlume;
import randoop.Globals;
import randoop.main.RandoopBug;
import randoop.main.RandoopUsageError;
import randoop.util.Log;

/**
 * Compiles a Java class given as a {@code String}. Does not write any files. Ignores each source
 * file on the classpath.
 *
 * <p>A simplified version of the {@code javaxtools.compiler.CharSequenceCompiler} from <a
 * href="http://web.archive.org/web/20170202133304/https://www.ibm.com/developerworks/library/j-jcomp/index.html">Create
 * dynamic applications with javax.tools</a>.
 */
@MustCall("close") public class SequenceCompiler implements Closeable {

  /**
   * If non-null, do verbose output for compilation failures where the Java source code contains the
   * string.
   */
  public static final @Nullable String debugCompilationFailure = null;

  /** The options to the compiler. */
  private final List<String> compilerOptions;

  /** The Java compiler. */
  private final JavaCompiler compiler;

  /** The {@code FileManager} for this compiler. */
  @SuppressWarnings("PMD.ModifierOrder") // `@Owning` isn't a type annotation, but should be.
  private final @Owning InMemoryFileManager fileManager;

  /** Creates a {@link SequenceCompiler}. */
  public SequenceCompiler() {
    this(new ArrayList<>(0));
  }

  /**
   * Creates a {@link SequenceCompiler}.
   *
   * @param compilerOptions the compiler options
   */
  public SequenceCompiler(List<String> compilerOptions) {
    this.compilerOptions = new ArrayList<>(compilerOptions.size() + 3);
    this.compilerOptions.addAll(compilerOptions);
    this.compilerOptions.add("-XDuseUnsharedTable");
    this.compilerOptions.addAll(FileCompiler.EMPTY_SOURCE_PATH);
    this.compiler = ToolProvider.getSystemJavaCompiler();

    if (this.compiler == null) {
      throw new RandoopUsageError(
          "Cannot find the Java compiler. Check that classpath includes tools.jar."
              + Globals.lineSep
              + "Classpath:"
              + Globals.lineSep
              + ReflectionPlume.classpathToString());
    }

    this.fileManager = new InMemoryFileManager(compiler.getStandardFileManager(null, null, null));
  }

  /** Releases any system resources associated with this. */
  @EnsuresCalledMethods(value = "fileManager", methods = "close")
  @Override
  public void close() throws IOException {
    fileManager.close();
  }

  /**
   * Returns the reason that the given class does not compile.
   *
   * @param classname the simple name of the class
   * @param javaSource the source text of the class
   * @return the first error that the compiler issued, or null if the class compiles
   */
  public @Nullable CompilationError getCompilationError(
      final String classname, final String javaSource) {
    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    boolean result = compile(classname, javaSource, diagnostics);

    if (!result
        && debugCompilationFailure != null
        && javaSource.contains(debugCompilationFailure)) {
      StringJoiner sj = new StringJoiner(Globals.lineSep);
      sj.add("Compilation failed");
      for (Diagnostic<?> d : diagnostics.getDiagnostics()) {
        sj.add(d.toString());
      }
      sj.add(javaSource);
      System.out.println(sj.toString());
    }
    return result ? null : CompilationError.firstError(diagnostics.getDiagnostics());
  }

  /**
   * Compiles the given class, and returns its class file.
   *
   * @param classname the simple name of the class
   * @param javaSource the source text of the class, which declares no other class
   * @return the contents of the class file, or null if the source text does not compile
   */
  public byte @Nullable [] compileToByteCode(String classname, String javaSource) {
    boolean success = compile(classname, javaSource, new DiagnosticCollector<>());
    return success ? fileManager.getByteCode() : null;
  }

  /**
   * Compiles the given class. If this method returns normally, compilation was successful.
   *
   * @param classname the simple name of the class
   * @param javaSource the source text of the class
   * @throws SequenceCompilerException if the compilation fails
   */
  private void compile(final String classname, final String javaSource) {

    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();

    boolean success = compile(classname, javaSource, diagnostics);
    if (!success) {
      throw new SequenceCompilerException("Compilation failed", javaSource, diagnostics);
    }
  }

  /**
   * A helper method for the {@link #compile(String, String)} and {@link
   * #getCompilationError(String, String)} methods: compiles the given class using the given
   * diagnostics collector. Afterward, {@link #fileManager} contains only the class files that this
   * compilation created.
   *
   * @param classname the simple name of the class
   * @param javaSource the source text of the class
   * @param diagnostics the {@code DiagnosticsCollector} object to use for the compilation. Always
   *     use a new diagnostics collector each compilation to avoid accumulating errors.
   * @return true if the class source is successfully compiled, false otherwise
   */
  private boolean compile(
      final String classname,
      final String javaSource,
      DiagnosticCollector<JavaFileObject> diagnostics) {
    fileManager.clear();
    String classFileName = classname + ".java";
    List<JavaFileObject> sources = new ArrayList<>(1);
    JavaFileObject source = new SequenceJavaFileObject(classFileName, javaSource);
    sources.add(source);
    JavaCompiler.CompilationTask task =
        compiler.getTask(
            null, fileManager, diagnostics, new ArrayList<>(compilerOptions), null, sources);
    Boolean succeededBoxed = task.call();
    boolean succeeded = (succeededBoxed != null && succeededBoxed);

    // Write the diagnostics to the log if compilation failed.
    if (!succeeded) {
      boolean headerPrinted = false;
      String sourceUri = source.toUri().toString();
      for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
        int lineNumber = (int) diagnostic.getLineNumber();
        if (!headerPrinted) {
          Log.logPrintf("%nCompilation failed, see below for details:%n");
          headerPrinted = true;
        }

        String message = getMessage(diagnostic);
        if (lineNumber == Diagnostic.NOPOS) {
          Log.logPrintf("Error in %s: %s%n", sourceUri, message);
        } else {
          Log.logPrintf("Error on line %d in %s: %s%n", lineNumber, sourceUri, message);
        }
      }
    }

    return succeeded;
  }

  /**
   * Returns the text of {@code diagnostic}, in the default locale.
   *
   * @param diagnostic a message from the compiler
   * @return the text of {@code diagnostic}
   */
  /*package*/ static String getMessage(Diagnostic<?> diagnostic) {
    try {
      @SuppressWarnings("nullness:argument") // needed in CF 3.49.4 and earlier
      String message = diagnostic.getMessage(null);
      return message;
    } catch (Throwable t) {
      return diagnostic.toString();
    }
  }

  /**
   * Compiles the given class, loads it, and returns the Class object. If this method returns
   * normally, compilation was successful.
   *
   * @param packageName the package of the class, null if default package
   * @param classname the simple name of the class
   * @param javaSource the source text of the class
   * @throws SequenceCompilerException if the compilation fails
   * @return the loaded Class object
   */
  public Class<?> compileAndLoad(
      final @DotSeparatedIdentifiers String packageName,
      final @Identifier String classname,
      final String javaSource) {
    return compileAndLoad(packageName, classname, javaSource, null);
  }

  /**
   * Compiles the given class, loads it, and returns the Class object. If this method returns
   * normally, compilation was successful.
   *
   * @param packageName the package of the class, null if default package
   * @param classname the simple name of the class. If {@code neighbor} is non-null, no class of
   *     this name exists in the package.
   * @param javaSource the source text of the class
   * @param neighbor a class in package {@code packageName}, or null. If non-null, the new class can
   *     access package-private elements of the package, unless the JVM does not permit Randoop to
   *     define a class there.
   * @throws SequenceCompilerException if the compilation fails
   * @return the loaded Class object
   */
  public Class<?> compileAndLoad(
      final @DotSeparatedIdentifiers String packageName,
      final @Identifier String classname,
      final String javaSource,
      final @Nullable Class<?> neighbor) {
    compile(classname, javaSource);
    String fqName = fullyQualifiedName(packageName, classname);
    if (neighbor != null) {
      Class<?> result = PackageClassDefiner.define(neighbor, fileManager.getByteCodes(), fqName);
      if (result != null) {
        return result;
      }
    }
    try {
      return fileManager.createClassLoader().loadClass(fqName);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      throw new RandoopBug(e);
    }
  }

  /**
   * Constructs a fully-qualified class name from the given package and unqualified class name.
   *
   * @param packageName the package of the class, null if default package
   * @param classname the name of the class, without the package
   * @return the fully-qualified class name constructed from the arguments
   */
  /*package*/ @BinaryName String fullyQualifiedName(
      @DotSeparatedIdentifiers String packageName, @Identifier String classname) {
    @SuppressWarnings("signature:assignment") // string concatenation
    @BinaryName String result = (packageName == null ? "" : (packageName + ".")) + classname;
    return result;
  }
}
