package randoop.test;

import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.PackageDeclaration;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.checkerframework.checker.calledmethods.qual.EnsuresCalledMethods;
import org.checkerframework.checker.mustcall.qual.MustCall;
import org.checkerframework.checker.mustcall.qual.Owning;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.compile.CompilationError;
import randoop.compile.SequenceCompiler;
import randoop.main.GenTests;
import randoop.output.JUnitCreator;
import randoop.output.NameGenerator;
import randoop.sequence.ExecutableSequence;
import randoop.util.Log;

/**
 * {@code TestPredicate} that returns true if the given {@link ExecutableSequence} is compilable.
 */
@MustCall("close") public class CompilableTestPredicate implements Closeable, Predicate<ExecutableSequence> {
  /** The compiler for sequence code. */
  @Owning private final SequenceCompiler compiler;

  /**
   * The {@link randoop.output.JUnitCreator} to generate a class from a {@link
   * randoop.sequence.ExecutableSequence}
   */
  private final JUnitCreator junitCreator;

  /** The name generator for temporary class names. */
  private final NameGenerator classNameGenerator;

  /** The name generator for test method names. */
  private final NameGenerator methodNameGenerator;

  /** The {@link GenTests} instance that created this predicate. */
  private final GenTests genTests;

  /**
   * Creates a predicate using the given {@link JUnitCreator} to construct the test class for each
   * sequence.
   *
   * @param junitCreator the {@link JUnitCreator} for this Randoop run
   * @param genTests the {@link GenTests} instance to report compilation failures
   */
  public CompilableTestPredicate(JUnitCreator junitCreator, GenTests genTests) {
    List<String> compilerOptions = new ArrayList<>(6);
    // only need to know an error exists:
    compilerOptions.add("-Xmaxerrs");
    compilerOptions.add("1");
    // no class generation:
    compilerOptions.add("-implicit:none");
    // no annotation processing: (note that -proc:only does not produce correct results)
    compilerOptions.add("-proc:none");
    // no debugging information:
    compilerOptions.add("-g:none");
    // no warnings:
    compilerOptions.add("-Xlint:none");
    this.compiler = new SequenceCompiler(compilerOptions);
    this.junitCreator = junitCreator;
    this.classNameGenerator = new NameGenerator("RandoopTemporarySeqTest");
    this.methodNameGenerator = new NameGenerator("theSequence");
    this.genTests = genTests;
  }

  /** Releases resources held by this. */
  @Override
  @EnsuresCalledMethods(value = "compiler", methods = "close")
  public void close() throws IOException {
    compiler.close();
  }

  /**
   * {@inheritDoc}
   *
   * <p>Indicate whether the given sequence is compilable.
   *
   * @return true if the sequence can be compiled, false otherwise
   */
  @Override
  public boolean test(ExecutableSequence eseq) {
    String testClassName = classNameGenerator.next();
    List<ExecutableSequence> sequences = Collections.singletonList(eseq);
    CompilationUnit source =
        junitCreator.createTestClass(testClassName, methodNameGenerator, sequences);
    Optional<PackageDeclaration> oPkg = source.getPackageDeclaration();
    String packageName = oPkg.isPresent() ? oPkg.get().getName().toString() : null;
    boolean result = testSource(testClassName, source, packageName);
    if (!result) {
      Log.logPrintf(
          "%nCompilableTestPredicate => false for%n%nsequence =%n%s%nsource =%n%s%n", eseq, source);
      if (SequenceCompiler.debugCompilationFailure != null
          && eseq.toCodeString().contains(SequenceCompiler.debugCompilationFailure)) {
        System.out.println("Compilation failure for:");
        System.out.println("package: " + packageName);
        System.out.println("test class: " + testClassName);
        System.out.println(source);
        System.out.println("sequence =");
        System.out.println(eseq);
        // For debugging.
        // System.exit(1);
      }
    }
    return result;
  }

  /**
   * Returns true if the given source code compiles without error. If it does not, records the first
   * compilation error in the {@link GenTests} instance. This is here to allow the mechanics of the
   * predicate to be tested directly. Otherwise, we have to create a broken {@link
   * ExecutableSequence}, which may not always be possible.
   *
   * @param testClassName the name of the test class
   * @param source the source text for the class
   * @param packageName the package name for the test, null if no package
   * @return true if the code compiles (without error), false otherwise
   */
  /*package*/ boolean testSource(
      String testClassName, CompilationUnit source, @Nullable String packageName) {
    String sourceText = source.toString();
    CompilationError error = compiler.getCompilationError(packageName, testClassName, sourceText);
    if (error == null) {
      return true;
    }
    genTests.recordSequenceCompileFailure(error.code, error.message, error.sourceLine);
    return false;
  }
}
