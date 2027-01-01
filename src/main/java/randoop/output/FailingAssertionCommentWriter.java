package randoop.output;

import static randoop.execution.RunCommand.CommandException;
import static randoop.execution.RunCommand.Status;
import static randoop.main.GenInputsAbstract.FlakyTestAction;
import static randoop.reflection.SignatureParser.DOT_DELIMITED_IDS;
import static randoop.reflection.SignatureParser.ID_STRING;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.regex.qual.Regex;
import org.plumelib.util.FilesPlume;
import org.plumelib.util.StringsPlume;
import randoop.Globals;
import randoop.compile.FileCompiler;
import randoop.execution.TestEnvironment;
import randoop.generation.AbstractGenerator;
import randoop.main.GenInputsAbstract;
import randoop.main.GenTests;
import randoop.main.RandoopBug;
import randoop.main.RandoopUsageError;

/**
 * A {@link CodeWriter} that comments out failing assertions when outputting JUnit tests. This
 * disables flaky tests that pass when run reflectively within Randoop, but fail when run from the
 * command line. The whole test is not commented or removed (unless the failing line is unknown),
 * because the test might have side effects that later tests depend upon.
 *
 * <p>Iteratively does the following:
 *
 * <ul>
 *   <li>Writes the class.
 *   <li>Compiles and runs the tests in a new JVM to determine whether there are failing assertions.
 *   <li>Replaces each failing assertion by a comment containing the code for the failing assertion.
 *       If the stack trace of a failure does not mention the test method, then the failing line is
 *       unknown, so replaces each line in the body of the test method by a comment.
 * </ul>
 *
 * Creates a clean temporary directory for each compilation/run of a test class to avoid state
 * effects due to files in the working directory.
 */
public class FailingAssertionCommentWriter implements CodeWriter {

  /**
   * A pattern matching the JUnit4 message indicating the total count of failures. Capturing group 1
   * is the number of failures.
   */
  private static final Pattern FAILURE_MESSAGE_PATTERN =
      Pattern.compile("There\\s+(?:was|were)\\s+(\\d+)\\s+failure(?:s|):");

  /**
   * A pattern matching the JUnit4 header line for a single failure, such as "1) test5(pkg.MyTest)".
   * Capturing group 1 is the 1-based number of the failure, and capturing group 2 is the name of
   * the failing test method. A line of a multi-line exception message can also match.
   */
  private static final Pattern FAILURE_HEADER_PATTERN =
      Pattern.compile("([1-9]\\d{0,8})\\)\\s+(" + ID_STRING + ")\\(" + DOT_DELIMITED_IDS + "\\)");

  /** Matches the start of a {@code catch} clause in a generated test. */
  private static final Pattern CATCH_CLAUSE = Pattern.compile("catch \\([^ ()]+ e\\)");

  /**
   * Matches a type: a class name, optional generics, optional array brackets. The generics can be
   * followed by the name of an inner class, as in {@code Outer<String>.Inner}. The part from the
   * first {@code <} through the last {@code >} matches loosely, so it can contain an inner class
   * that is itself generic, as in {@code Outer<String>.Generic<Integer>.Inner}.
   */
  private static final String TYPE_REGEX =
      randoop.instrument.ReplacementFileReader.DOT_DELIMITED_IDS
          + ("(?:<[^=;]*>(?:\\."
              + randoop.instrument.ReplacementFileReader.DOT_DELIMITED_IDS
              + ")?)?")
          + "(?:\\[\\])*";

  /**
   * Matches a variable declaration. Capturing group 1 is through the "=", 2 is the type, 3 is the
   * initializer.
   */
  @SuppressWarnings({"regex:argument", "regex:assignment"}) // string concatenation
  private static final @Regex(3) Pattern VARIABLE_DECLARATION_LINE =
      Pattern.compile(
          "^([ \t]*"
              + ("(" + TYPE_REGEX + ")")
              + "[ \t]+"
              + randoop.instrument.ReplacementFileReader.ID_STRING
              + "[ \t]*=[ \t]*)(.*)$");

  /** The {@link randoop.execution.TestEnvironment} for running the test classes. */
  private final TestEnvironment testEnvironment;

  /** The underlying {@link randoop.output.JavaFileWriter} for writing a test class. */
  private final JavaFileWriter javaFileWriter;

  /** Method names for flaky tests (e.g., "test005"). */
  private final Set<String> flakyTestNames = new HashSet<>();

  /**
   * Create a {@link FailingAssertionCommentWriter}.
   *
   * @param testEnvironment the {@link TestEnvironment} for executing tests during filtering
   * @param javaFileWriter the {@link JavaFileWriter} to write {@code .java} files for the classes
   */
  public FailingAssertionCommentWriter(
      TestEnvironment testEnvironment, JavaFileWriter javaFileWriter) {
    this.testEnvironment = testEnvironment;
    this.javaFileWriter = javaFileWriter;
  }

  /**
   * Returns the set of flaky test names. Each element has the form testNNN where N are digits; for
   * example, "test002".
   *
   * @return the flaky test names
   */
  public Set<String> getFlakyTestNames() {
    return new TreeSet<>(flakyTestNames);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Replaces failing assertions by comments.
   *
   * <p>Throws a {@link RandoopBug}, and writes no file to the output directory, if {@code
   * classSource} does not compile.
   *
   * <p>If compiling, running, or editing the test class throws an exception, this method retains
   * the temporary directory that contains the source code of the test class, and prints the name of
   * the directory. It does not do so if writing the final file to the output directory fails.
   *
   * <p>Assumes output from JUnit4 {@code org.junit.runner.JUnitCore} runner used in {@link
   * TestEnvironment}.
   */
  @Override
  public Path writeClassCode(String packageName, String classname, String classSource) {
    assert !Objects.equals(packageName, "");

    String qualifiedClassname = packageName == null ? classname : packageName + "." + classname;

    int iteration = 0; // Used to create unique working directory name.
    boolean passing = false; // true if all tests pass

    while (!passing) {
      Path workingDirectory = createWorkingDirectory(classname, iteration);
      boolean completed = false; // true if this iteration throws no exception
      try {

        // Compile

        try {
          compileTestClass(packageName, classname, classSource, workingDirectory);
        } catch (FileCompiler.FileCompilerException e) {
          if (iteration == 0) {
            // The class has not been edited, so Randoop generated a class that does not compile.
            compilationError(workingDirectory, classSource, e.getDiagnostics().getDiagnostics(), e);
          }
          classSource =
              generalizeCatchClauses(
                  packageName,
                  classSource,
                  e.getDiagnostics().getDiagnostics(),
                  workingDirectory,
                  e);
          completed = true;
          continue;
        }

        // Run tests

        Status status;
        try {
          status = testEnvironment.runTest(qualifiedClassname, workingDirectory);
        } catch (CommandException e) {
          throw new RandoopBug("Error filtering regression tests", e);
        }

        if (status.exitStatus == 0) {
          passing = true;
        } else if (status.timedOut) {
          throw new Error("runTest timed out for class " + qualifiedClassname + ": " + status);
        } else if (status.exitStatus == 137) {
          System.out.printf(
              "runTest exit status 137 in FailingAssertionCommentWriter.writeClassCode(%s, %s)%n",
              packageName, classname);
          System.out.printf("classSource:%n");
          System.out.println(classSource);
          throw new Error(
              "runTest exit status 137 for class "
                  + qualifiedClassname
                  + ": "
                  + status
                  + "classSource: "
                  + classSource);
        } else {
          classSource =
              commentFailingAssertions(packageName, classname, classSource, status, flakyTestNames);
        }
        completed = true;
      } finally {
        if (completed) {
          FilesPlume.deleteDir(workingDirectory.toFile());
        } else {
          // The working directory contains the only copy of the test class.
          System.out.printf(
              "Files for debugging test class %s are in directory %s%n",
              qualifiedClassname, workingDirectory);
        }
        iteration++;
      }
    }
    return javaFileWriter.writeClassCode(packageName, classname, classSource);
  }

  @Override
  public Path writeUnmodifiedClassCode(String packageName, String classname, String javaCode) {
    return javaFileWriter.writeClassCode(packageName, classname, javaCode);
  }

  /**
   * Makes each illegal {@code catch} clause catch {@code Exception}. A {@code catch} clause for a
   * checked exception becomes illegal when this class comments out the call that throws the
   * exception. The {@code catch} clause must remain, because the {@code catch} block might use the
   * exception. Fails if any other compilation errors exist. Ignores compilation warnings.
   *
   * <p>The new {@code catch} clause does not name {@code Throwable}, because it would catch the
   * {@code AssertionError} that indicates that the call did not throw an exception. This class
   * would then not comment out the assertion.
   *
   * @param packageName the package name of the test class
   * @param javaCode the source code for the test class; each {@code catch} clause must be on its
   *     own line
   * @param diagnostics the errors and warnings from compiling the class
   * @param destinationDir the directory that contains the source code, used only for debugging
   * @param e the exception that was raised when compiling the source code, used only for debugging
   * @return the class source edited so that each illegal {@code catch} clause catches {@code
   *     Exception}
   * @throws RandoopBug if there is an unhandled compilation error (i.e., not about a {@code catch}
   *     clause for an exception that is never thrown)
   */
  private String generalizeCatchClauses(
      String packageName,
      String javaCode,
      List<Diagnostic<? extends JavaFileObject>> diagnostics,
      Path destinationDir,
      FileCompiler.FileCompilerException e) {
    assert !Objects.equals(packageName, "");

    String[] javaCodeLines = javaCode.split(Globals.lineSep);

    for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics) {
      if (diagnostic.getKind() != Diagnostic.Kind.ERROR) {
        continue;
      }

      @SuppressWarnings("nullness:argument") // needed in CF 3.49.4 and earlier
      String msg = diagnostic.getMessage(null);
      int lineNumber = (int) diagnostic.getLineNumber();

      if (msg.contains("is never thrown in body of corresponding try statement")
          && CATCH_CLAUSE.matcher(javaCodeLines[lineNumber - 1]).find()) {
        String line = javaCodeLines[lineNumber - 1];
        javaCodeLines[lineNumber - 1] =
            CATCH_CLAUSE.matcher(line).replaceFirst("catch (java.lang.Exception e)")
                + " // flaky (is never thrown in body of corresponding try statement): "
                + line.trim();
      } else {
        System.out.println("unhandled diagnostic: " + msg);
        compilationError( // sourceFile,
            destinationDir, javaCode, diagnostics, e);
      }
    }

    // TODO: For efficiency, have this method return the array and redo writeClass so that it writes
    // from array (?).
    return StringsPlume.joinLines(javaCodeLines);
  }

  /**
   * Issue an exception because of a non-recoverable compilation error.
   *
   * @param destinationDir the directory that contains the source code, used only for debugging
   * @param classSource the text of the test class
   * @param diagnostics the errors and warnings from compiling the class
   * @param e the exception that was raised when compiling the source code, used only for debugging
   */
  private void compilationError(
      // String sourceFile,
      Path destinationDir,
      String classSource,
      List<Diagnostic<? extends JavaFileObject>> diagnostics,
      FileCompiler.FileCompilerException e) {

    String sourceMessage =
        GenInputsAbstract.print_non_compiling_file
            ? String.format("Source file:%n%s%n", classSource)
            : String.format(
                "Use --print-non-compiling-file to print the file with the compilation error.%n");
    String message =
        String.format(
            "Compilation error during flaky-test filtering: fileCompiler.compile(%s, %s)%n"
                + "%sDiagnostics:%n%s%n",
            "sourceFile", destinationDir, sourceMessage, diagnostics);
    throw new RandoopBug(message, e);
  }

  /**
   * Comments out lines with failing assertions. Uses the failures in the {@code status} from
   * running JUnit with {@code javaCode} to identify lines with failing assertions. If the stack
   * trace of a failure does not mention the test method, comments out the body of the test method.
   *
   * @param packageName the package name of the test class
   * @param classname the simple (unqualified) name of the test class
   * @param javaCode the source code for the test class; each assertion must be on its own line
   * @param status the result of running the test with JUnit
   * @param flakyTests names of flaky tests, e.g. "test005". This is an output parameter that is
   *     augmented by this method.
   * @return the class source edited so that failing assertions are replaced by comments
   * @throws RandoopBug if {@code status} contains output for a failure not involving a
   *     Randoop-generated test method
   */
  private String commentFailingAssertions(
      String packageName,
      String classname,
      String javaCode,
      Status status,
      Set<String> flakyTests) {
    assert !Objects.equals(packageName, "");
    String qualifiedClassname = packageName == null ? classname : packageName + "." + classname;

    // Iterator to move through JUnit output. (JUnit only writes to standard output.)
    ListIterator<String> lineIterator = status.standardOutputLines.listIterator();

    // numJunitFailures returns a non-negative integer.
    int totalFailures = numJunitFailures(lineIterator, status, qualifiedClassname, javaCode);

    // Then, read the rest of the file to find each failure.

    // Split Java code text so that we can match the line number for the assertion with the code.
    // Use same line break as used to write test class file.
    String[] javaCodeLines = javaCode.split(Globals.lineSep);

    // TODO: These diagnostics are ugly.  Sometimes they are redundant, but sometimes they are
    // essential for understanding why a test that succeeded reflectively failed after being written
    // to a file.  Figure out how to produce output only when needed.
    if (totalFailures > 0) {
      for (String line : status.standardOutputLines) {
        System.out.println(line);
      }
    }

    // Matches a stack trace entry for a test method.  Capturing group 1 is the name of the method.
    @SuppressWarnings({"regex:argument", "regex:assignment"}) // string construction
    @Regex(1) Pattern testFramePattern =
        Pattern.compile(
            String.format(
                "\\s+at\\s+\\Q%s\\E\\.(%s\\d+)\\(\\Q%s\\E\\.java:\\d+\\)",
                qualifiedClassname, GenTests.TEST_METHOD_NAME_PREFIX, classname));

    List<FailureHeader> failureHeaders =
        findFailureHeaders(
            status.standardOutputLines, lineIterator.nextIndex(), totalFailures, testFramePattern);
    for (FailureHeader failureHeader : failureHeaders) {
      String failureLine = failureHeader.line;
      String methodName = failureHeader.methodName;

      // Check that the method name in the failure message is a test method.
      if (!methodName.matches(GenTests.TEST_METHOD_NAME_PREFIX + "\\d+")) {
        System.out.println();
        System.out.printf("Failure in commentFailingAssertions(%s, %s)%n", packageName, classname);
        System.out.printf("javaCode =%n%s%n", javaCode);
        System.out.printf("status =%n%s%n", status);
        System.out.println();
        if (failureLine.contains("initializationError")) {
          throw new RandoopBug(
              "Check configuration of test environment: "
                  + "initialization error of test in flaky-test filter: "
                  + failureLine);
        } else {
          throw new RandoopBug(
              "Bad method name " + methodName + " in flaky-test filter: " + failureLine);
        }
      }

      flakyTests.add(methodName);

      // The stack trace entry corresponding to the test method.
      String testFrame = failureHeader.testFrame;

      // lineNumber is 1-based, not 0-based.  If the stack trace does not mention the test method,
      // then lineNumber is the line that declares the test method.
      int lineNumber =
          testFrame == null
              ? testMethodLine(javaCodeLines, methodName)
              : stackFrameLineNumber(testFrame);
      if (lineNumber < 1 || lineNumber > javaCodeLines.length) {
        throw new RandoopBug(
            String.format(
                "Line number %d read from JUnit is out of range [1,%d]: %s",
                lineNumber, javaCodeLines.length, failureLine));
      }

      if (GenInputsAbstract.flaky_test_behavior == FlakyTestAction.HALT) {
        StringBuilder message = new StringBuilder();
        message.append(
            String.join(
                System.lineSeparator(),
                "A test code assertion failed during flaky-test filtering. Most likely,",
                "you ran Randoop on a program with nondeterministic behavior. See section",
                "\"Nondeterminism\" in the Randoop manual for ways to diagnose and handle this.",
                String.format(
                    "Class: %s, Method: %s, Line number: %d, Source line:%n%s%n",
                    classname, methodName, lineNumber, javaCodeLines[lineNumber - 1])));

        // fromLine and toLine are 0-based.
        int fromLine = lineNumber - 1;
        while (fromLine > 0 && !javaCodeLines[fromLine].contains("@Test")) {
          fromLine--;
        }
        int toLine = lineNumber;
        while (toLine < javaCodeLines.length && !javaCodeLines[toLine].contains("@Test")) {
          toLine++;
        }
        message.append(String.format("Containing method:%n"));
        for (int i = fromLine; i < toLine; i++) {
          message.append(String.format("%s%n", javaCodeLines[i]));
        }

        if (GenInputsAbstract.print_non_compiling_file) {
          message.append(String.format("Full source file:%n%s%n", javaCode));
        } else {
          message.append(
              String.format(
                  "Use --print-non-compiling-file to print the full file with the flaky test.%n"));
        }
        throw new RandoopUsageError(message.toString());
      }

      if (testFrame == null) {
        commentTestBody(javaCodeLines, lineNumber, failureLine);
      } else {
        javaCodeLines[lineNumber - 1] =
            flakyLineReplacement(javaCodeLines[lineNumber - 1], failureLine);
      }
    }

    // TODO: For efficiency, have this method return the array and redo writeClass so that it writes
    // from array (?).
    return StringsPlume.joinLines(javaCodeLines);
  }

  /**
   * Returns the line number of the declaration of a test method.
   *
   * @param javaCodeLines the lines of the source code for the test class
   * @param methodName the name of a test method, such as "test005"
   * @return the 1-based line number of the declaration of {@code methodName}
   * @throws RandoopBug if {@code javaCodeLines} does not declare {@code methodName}
   */
  private static int testMethodLine(String[] javaCodeLines, String methodName) {
    String declaration = "public void " + methodName + "() ";
    for (int i = 0; i < javaCodeLines.length; i++) {
      if (javaCodeLines[i].trim().startsWith(declaration)) {
        return i + 1;
      }
    }
    throw new RandoopBug("No declaration of test method " + methodName);
  }

  /**
   * Comments out each line in the body of a test method.
   *
   * @param javaCodeLines the lines of the source code for the test class; this method side-effects
   *     the array. The "}" that ends the test method must be on its own line and must have the same
   *     indentation as the declaration of the test method.
   * @param methodLine the 1-based line number of the declaration of the test method
   * @param failure the reason for flakiness, which this method puts in each comment
   * @throws RandoopBug if every line in the body is already commented out, so the body does not
   *     cause the failure
   */
  private static void commentTestBody(String[] javaCodeLines, int methodLine, String failure) {
    String declaration = javaCodeLines[methodLine - 1];
    String end = declaration.substring(0, declaration.indexOf("public")) + "}";
    boolean changed = false;
    // The 0-based index of the first line of the body is methodLine.
    for (int i = methodLine; !javaCodeLines[i].equals(end); i++) {
      if (!javaCodeLines[i].startsWith("// flaky ")) {
        javaCodeLines[i] = flakyComment(javaCodeLines[i], failure);
        changed = true;
      }
    }
    if (!changed) {
      // For example, a method annotated by `@Before` throws an exception.
      throw new RandoopBug("Failure is not in the body of the test method: " + failure);
    }
  }

  /**
   * Returns the number of JUnit failures, parsed from the JUnit output.
   *
   * @param lineIterator an iterator over the lines of JUnit output
   * @param status the result of running JUnit
   * @param qualifiedClassname the name of the JUnit class, used only for debugging output
   * @param javaCode the JUnit class source code, used only for debugging output
   * @return the number of JUnit failures, a non-negative integer
   */
  private int numJunitFailures(
      Iterator<String> lineIterator, Status status, String qualifiedClassname, String javaCode) {
    String failureCount;
    try {
      failureCount = readUntilMatch(lineIterator, FAILURE_MESSAGE_PATTERN);
    } catch (NotMatchedException e) {
      if (status.errorOutputLines.size() == 1) {
        String stderr = status.errorOutputLines.get(0);
        if (stderr.equals("Error: Could not find or load main class org.junit.runner.JUnitCore")) {
          throw new RandoopUsageError(
              "Classpath does not contain JUnit.  "
                  + "Please correct the classpath and re-run Randoop.",
              e);
        }
      }
      StringBuilder errorMessage = new StringBuilder(256);
      if (status.exitStatus == 137) {
        errorMessage.append("Exit status 137.  Probably interrupted or out of memory.");
        errorMessage.append(Globals.lineSep);
      } else {
        errorMessage.append(
            String.format(
                "Did not find \"%s\" in execution of %s%nstatus=%s%n",
                FAILURE_MESSAGE_PATTERN.pattern(), qualifiedClassname, status));
      }
      errorMessage.append("Standard output:");
      errorMessage.append(Globals.lineSep);
      for (String line : status.standardOutputLines) {
        errorMessage.append(line);
        errorMessage.append(Globals.lineSep);
      }
      errorMessage.append("... end of standard output.");
      errorMessage.append("Error output:");
      errorMessage.append(Globals.lineSep);
      for (String line : status.errorOutputLines) {
        errorMessage.append(line);
        errorMessage.append(Globals.lineSep);
      }
      errorMessage.append("... end of error output.");
      errorMessage.append(Globals.lineSep);
      if (AbstractGenerator.dump_sequences) {
        errorMessage.append(Globals.lineSep);
        errorMessage.append("Generated tests:");
        errorMessage.append(Globals.lineSep);
        errorMessage.append(javaCode);
      }
      if (status.exitStatus == 137) {
        throw new RandoopUsageError(errorMessage.toString(), e);
      } else {
        throw new RandoopBug(errorMessage.toString(), e);
      }
    }
    int totalFailures = Integer.parseInt(failureCount);
    if (totalFailures <= 0) {
      throw new RandoopBug("JUnit has non-zero exit status, but no failure found");
    }
    return totalFailures;
  }

  /**
   * Given a flaky line (one that throws an exception but was not expected to), return a commented
   * version of the line that does no computation.
   *
   * @param flakyLine the line that throws an exception
   * @param failure the reason for flakiness, which is put in a comment in the returned line
   * @return the line, with its computation commented out and a failure reason in a comment
   */
  private String flakyLineReplacement(String flakyLine, String failure) {
    Matcher varDeclMatcher = VARIABLE_DECLARATION_LINE.matcher(flakyLine);
    if (varDeclMatcher.matches()) {
      String varType = varDeclMatcher.group(2);
      String newInitializer;
      switch (varType) {
        case "boolean":
          newInitializer = "false";
          break;
        case "byte":
        case "char":
        case "short":
        case "int":
          newInitializer = "0";
          break;
        case "long":
          newInitializer = "0L";
          break;
        case "float":
          newInitializer = "0.0f";
          break;
        case "double":
          newInitializer = "0.0";
          break;
        default:
          newInitializer = "null";
      }
      return varDeclMatcher.group(1)
          + newInitializer
          + "; // flaky \""
          + failure
          + "\": "
          + varDeclMatcher.group(3);
    } else {
      return flakyComment(flakyLine, failure);
    }
  }

  /**
   * Returns a comment that contains a flaky line.
   *
   * @param flakyLine a line of source code
   * @param failure the reason for flakiness, which is put in the comment
   * @return a comment that contains {@code flakyLine} and {@code failure}
   */
  private static String flakyComment(String flakyLine, String failure) {
    return "// flaky \"" + failure + "\": " + flakyLine;
  }

  /**
   * Returns the JUnit4 header lines for all the failures, in order.
   *
   * <p>A line of a multi-line exception message can look like a header line, and the stack trace of
   * a failure might not mention the failing test method. Therefore, this method chooses one line
   * for each failure number such that the lines are in increasing order and the output for as many
   * failures as possible contains a stack trace entry for the failing test method. The output for a
   * failure ends at the header line of the next failure. In case of a tie, this method prefers
   * earlier lines.
   *
   * <p>This method makes only one pass over the output, because an exception message can contain
   * many lines that look like a header line.
   *
   * @param lines the lines of JUnit output
   * @param start the 0-based index of the first line to search
   * @param totalFailures the number of failures, which is positive
   * @param testFramePattern a pattern that matches a stack trace entry for a test method; group 1
   *     is the name of the test method
   * @return the header lines; the list has length {@code totalFailures}
   * @throws NotMatchedException if some failure has no header line
   */
  @SuppressWarnings("nullness:argument") // each group participates in every match of its pattern
  private static List<FailureHeader> findFailureHeaders(
      List<String> lines, int start, int totalFailures, @Regex(1) Pattern testFramePattern) {
    // Element n is the best candidate, among the lines processed so far, for the header line of
    // failure n.  Element 0 is unused.
    @Nullable FailureHeader[] best = new @Nullable FailureHeader[totalFailures + 1];
    // Maps a method name to the candidates for which no stack trace entry has been found so far.
    Map<String, List<FailureHeader>> lackingFrame = new HashMap<>();

    for (int i = start; i < lines.size(); i++) {
      String line = lines.get(i);

      Matcher headerMatcher = FAILURE_HEADER_PATTERN.matcher(line);
      if (headerMatcher.matches()) {
        int number = Integer.parseInt(headerMatcher.group(1));
        if (number > totalFailures) {
          continue;
        }
        FailureHeader previous = best[number - 1];
        // JUnit prints the first header line before any exception message, so the first candidate
        // for failure 1 is the header line.
        if (number == 1 ? best[1] != null : previous == null) {
          continue;
        }
        FailureHeader header = new FailureHeader(i, line, number, headerMatcher.group(2), previous);
        updateBest(best, header);
        lackingFrame.computeIfAbsent(header.methodName, k -> new ArrayList<>()).add(header);
        continue;
      }

      Matcher frameMatcher = testFramePattern.matcher(line);
      if (frameMatcher.matches()) {
        List<FailureHeader> headers = lackingFrame.remove(frameMatcher.group(1));
        if (headers != null) {
          for (FailureHeader header : headers) {
            header.testFrame = line;
            header.testFrameIndex = i;
            header.numTestFrames++;
            updateBest(best, header);
          }
        }
      }
    }

    FailureHeader last = best[totalFailures];
    if (last == null) {
      throw new NotMatchedException(FAILURE_HEADER_PATTERN);
    }
    List<FailureHeader> result = new ArrayList<>(totalFailures);
    int endIndex = lines.size();
    for (FailureHeader header = last; header != null; header = header.previous) {
      if (header.testFrameIndex >= endIndex) {
        // The stack trace entry is in the output for a later failure.
        header.testFrame = null;
      }
      endIndex = header.index;
      result.add(header);
    }
    Collections.reverse(result);
    return result;
  }

  /**
   * Makes a candidate the best one for its failure number, if it is better than the current best.
   *
   * @param best the best candidate for each failure number; this method side-effects the array
   * @param header a candidate for a header line
   */
  private static void updateBest(@Nullable FailureHeader[] best, FailureHeader header) {
    FailureHeader current = best[header.number];
    if (current == null || header.numTestFrames > current.numTestFrames) {
      best[header.number] = header;
    }
  }

  /**
   * Returns the line number in a stack trace entry.
   *
   * @param stackFrame a stack trace entry, such as "at pkg.MyTest.test5(MyTest.java:22)"
   * @return the line number in {@code stackFrame}, such as 22
   */
  private static int stackFrameLineNumber(String stackFrame) {
    return Integer.parseInt(
        stackFrame.substring(stackFrame.lastIndexOf(':') + 1, stackFrame.lastIndexOf(')')));
  }

  /**
   * Reads lines of the JUnit output using the iterator until finding a match for the pattern, and
   * then returns the text matching the first group of the pattern. Assumes that there is a match,
   * and that the first group participates in every match of the pattern.
   *
   * @param lineIterator the iterator for reading from the JUnit output
   * @param pattern the pattern for a regex whose first group participates in every match
   * @return the text matching the first group
   * @throws RandoopBug if the iterator has no more lines, but the pattern hasn't been matched
   */
  @SuppressWarnings("nullness:return") // group 1 participates in every match of `pattern`
  private String readUntilMatch(Iterator<String> lineIterator, @Regex(1) Pattern pattern) {
    // Not a for loop because the iterator is side effected and passed around.
    while (lineIterator.hasNext()) {
      Matcher matcher = pattern.matcher(lineIterator.next());
      if (matcher.matches()) {
        return matcher.group(1);
      }
    }
    throw new NotMatchedException(pattern);
  }

  /** An exception that indicates that an expected pattern was not found. */
  private static class NotMatchedException extends RuntimeException {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20171024;

    /** The pattern that was not found. */
    public final Pattern pattern;

    /**
     * Create a new NotMatchedException.
     *
     * @param pattern the pattern that was not found
     */
    public NotMatchedException(Pattern pattern) {
      super();
      this.pattern = pattern;
    }

    @Override
    public String getMessage() {
      return "NotMatchedException(" + pattern + ")";
    }
  }

  /**
   * Compiles a test class. Writes both the source file and the resulting class files to the given
   * directory, rather than writing the source file to Randoop's output directory, because the class
   * might not compile.
   *
   * @param packageName the package name for the test class
   * @param classname the name of the test class
   * @param classSource the text of the test class
   * @param destinationDir the directory for the source file and the class files
   * @return the name of the source file
   * @throws FileCompiler.FileCompilerException if the file does not compile
   */
  private Path compileTestClass(
      String packageName, String classname, String classSource, Path destinationDir) {
    // TODO: The use of FileCompiler is temporary. Should be replaced by use of SequenceCompiler,
    // which will compile from source, once it is able to write the class file to disk.
    Path sourceFile;
    try {
      sourceFile =
          new JavaFileWriter(destinationDir.toString())
              .writeClassCode(packageName, classname, classSource);
    } catch (RandoopOutputException e) {
      throw new RandoopBug("Output error during flaky-test filtering", e);
    }
    FileCompiler fileCompiler = new FileCompiler();
    fileCompiler.compile(sourceFile, destinationDir);
    return sourceFile;
  }

  /**
   * Creates a temporary directory by concatenating the class name and a pass count to form the
   * directory name.
   *
   * @param classname the class name
   * @param pass the pass count
   * @return the {@code Path} for the directory created
   */
  private Path createWorkingDirectory(String classname, int pass) {
    try {
      Path workingDirectory = Files.createTempDirectory("check" + classname + pass);
      return workingDirectory;
    } catch (IOException e) {
      // not RandoopBug
      System.err.printf(
          "Unable to create temporary directory for flaky-test filtering, exception: %s%n",
          e.getMessage());
      System.exit(1);
      throw new Error("unreachable statement", e);
    }
  }

  /** A line of JUnit output that might be the header line for a failure. */
  private static class FailureHeader {

    /** The 0-based index of the line in the JUnit output. */
    /*package*/ final int index;

    /** The line. */
    /*package*/ final String line;

    /** The 1-based number of the failure. */
    /*package*/ final int number;

    /** The name of the failing test method. */
    /*package*/ final String methodName;

    /** The header line for the previous failure, or null if this is for the first failure. */
    /*package*/ final @Nullable FailureHeader previous;

    /** The first stack trace entry for {@link #methodName} after this line, or null if none. */
    /*package*/ @Nullable String testFrame = null;

    /** The 0-based index of {@link #testFrame} in the JUnit output, or -1 if none. */
    /*package*/ int testFrameIndex = -1;

    /**
     * The number of failures, among this one and the previous ones, whose output contains a stack
     * trace entry for the failing test method.
     */
    /*package*/ int numTestFrames;

    /**
     * Creates a {@link FailureHeader} for which no stack trace entry has been found.
     *
     * @param index the 0-based index of the line in the JUnit output
     * @param line the line
     * @param number the 1-based number of the failure
     * @param methodName the name of the failing test method
     * @param previous the header line for the previous failure, or null if this is for the first
     *     failure
     */
    /*package*/ FailureHeader(
        int index, String line, int number, String methodName, @Nullable FailureHeader previous) {
      this.index = index;
      this.line = line;
      this.number = number;
      this.methodName = methodName;
      this.previous = previous;
      this.numTestFrames = previous == null ? 0 : previous.numTestFrames;
    }
  }
}
