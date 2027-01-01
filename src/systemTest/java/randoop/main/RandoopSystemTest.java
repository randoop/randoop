package randoop.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.apache.commons.io.FileUtils;
import org.junit.BeforeClass;
import org.junit.FixMethodOrder;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runners.MethodSorters;
import org.plumelib.util.StringsPlume;

/**
 * A JUnit test class that runs the Randoop system tests, each within its own new JVM. (Thus, there
 * is no need to run Randomness.setSeed(0) or ReflectionExecutor.resetStatistics() at the beginning
 * of each test.)
 *
 * <p>The test methods in this class assume that the current working directory has subdirectories
 * {@code resources/systemTest} where resources files are located (standard Gradle organization),
 * and {@code working-directories/} where working files can be written. The Gradle file sets the
 * working directory for the {@code systemTest} source set to which this class belongs.
 *
 * <p>Each of the test methods
 *
 * <ul>
 *   <li>creates its own subdirectory,
 *   <li>runs Randoop and saves generated tests to the subdirectory, and
 *   <li>compiles the generated test files.
 * </ul>
 *
 * Most of the methods then run the tests and check that the expected number of failed tests matches
 * the number of error-revealing tests, or that the number of passed tests matches the number of
 * regression tests.
 *
 * <p>These are tests that used to be run from within the original Makefile using shell commands.
 * The Makefile also checked diffs of generated tests for some of the tests. These methods do not do
 * this check.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class RandoopSystemTest {

  final String lineSep = System.lineSeparator();

  // Keep this in synch with GenTests.NO_OPERATIONS_TO_TEST.  (Since we are avoiding dependencies
  // of the system tests on Randoop code, the tests can't directly use GenTests.NO_METHODS_TO_TEST.)
  // XXX Factor into module of shared dependencies.
  private static final String NO_OPERATIONS_TO_TEST =
      "There are no methods for Randoop to test.  See diagnostics above.  Exiting.";

  private static SystemTestEnvironmentManager systemTestEnvironmentManager;

  /** A directory for classes that a test compiles. */
  @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder();

  /** Sets up the environment for test execution. */
  @BeforeClass
  public static void setupClass() {
    String classpath = System.getProperty("java.class.path");
    // The current working directory for this test class.
    Path buildDir = Paths.get("").toAbsolutePath().normalize();
    systemTestEnvironmentManager =
        SystemTestEnvironmentManager.createSystemTestEnvironmentManager(classpath, buildDir);
  }

  /**
   * Creates a RandoopOptions object configured for a system test.
   *
   * @param testEnvironment test-specific testEnvironment
   * @return RandoopOptions with default system test options, for the given test environment
   */
  public static RandoopOptions createRandoopOptions(SystemTestEnvironment testEnvironment) {
    RandoopOptions options = RandoopOptions.createOptions(testEnvironment);
    options.setOption("side-effect-free-methods", "resources/systemTest/JDK7-sef-methods.txt");
    options.setOption("omit-methods-file", "resources/systemTest/JDK7-omitmethods.txt");
    return options;
  }

  /**
   * Enumerated type to quantify expected test generation:
   *
   * <ul>
   *   <li>{@code SOME} - at least one test is generated,
   *   <li>{@code NONE} - no tests are generated, or
   *   <li>{@code DONT_CARE} - the number of tests does not need to be checked.
   * </ul>
   */
  private enum ExpectedTests {
    SOME,
    NONE,
    DONT_CARE
  }

  /* --------------------------------------- test methods --------------------------------------- */

  /*
   * WRITING TEST METHODS:
   *
   * Methods with the @Test annotation will be run normally as JUnit tests.
   * Each method should consist of one system test, and is responsible for setting up the
   * directories for the test, setting the options for Randoop, running Randoop, compiling the
   * generated tests, and then doing whatever checks are required for the test.  The steps each
   * test should follow are:
   *
   * 1. Set up the test environment.
   *
   *    Each test method should create the working environment for running the test with a call like
   *
   *      SystemTestEnvironment testEnvironment = systemTestEnvironmentManager.createTestEnvironment(testName);
   *
   *    where testName is the name of your test (be sure that it doesn't conflict with the name
   *    of any test already in this class).
   *    The variable systemTestEnvironmentManager refers to the global environment for a run of the
   *    system tests, and contains information about the classpath, and directories needed while
   *    running all of the system tests.
   *
   * 2. Set the options for Randoop.
   *
   *    The method that executes Randoop takes the command-line arguments as a RandoopOptions object,
   *    which can be constructed by the line
   *      RandoopOptions options = createRandoopOptions(testEnvironment);
   *    using the SystemTestEnvironment built in the first step.
   *    This will initialize options with the options common to all system tests.
   *    This class has methods to explicitly set the test package name and base names:
   *      options.setPackageName("foo.bar");
   *      options.setRegressionBasename("TestClass");
   *      options.setErrorBasename("ErrorTestClass");
   *    And, the input classes should be specified by using the methods
   *      options.addTestClass(testClassName);
   *      options.addClassList(classListFilename);
   *    that correspond to the Randoop arguments.
   *    Other options can be set using the methods
   *      options.setFlag(flagName);
   *      options.setOption(optionName, optionValue);
   *    This object will also set options for output directories and logging, so only options
   *    affecting generation are needed.
   *
   *    Input files should be placed in src/systemTest/resources (or src/inputtest/resources if they
   *    relate to classes in the inputTest source set), and can be used in option using the path
   *    prefix resources/systemTest/.
   *
   *
   *  3. Run Randoop and compile generated tests.
   *
   *     This is where things can vary somewhat depending on the condition of the test.
   *
   *     In the majority of cases, we want to check that Randoop generates an expected number of
   *     regression and/or error-revealing tests; that the generated tests compile; and that when run,
   *     regression tests succeed, error tests fail, and that the methods of the classes-under-test
   *     are covered by all tests.  In this case, the test method will make a call like
   *
   *       generateAndTest(
   *         testEnvironment,
   *         options,
   *         expectedRegressionTests,
   *         expectedErrorTests);
   *
   *     where testEnvironment, packageName, regressionBasename, errorBasename, and options are all
   *     defined in steps 1 and 2.
   *     The expected-tests parameters are values of the ExpectedTests enumerated type.
   *     Use the value SOME if there must be at least one test, NONE if there should be no tests,
   *     and DONT_CARE if, well, it doesn't matter how many tests there are.
   *     The generateAndTest() method handles the standard test behavior, checking the
   *     standard assumptions about regression and error tests (given the quantifiers), and dumping
   *     output when the results don't meet expectations.
   *
   *     By default, coverage is checked against all methods returned by Class.getDeclaredMethods()
   *     for an input class. Some tests need to specifically exclude methods that Randoop should not
   *     generate, or need to ignore methods.  These can be indicated by creating a
   *     CoverageChecker object and adding these method names using either the exclude() or ignore()
   *     methods, and then giving the CoverageChecker as the last argument to the alternate version
   *     of generateAndTest(). When excluded methods are given, these methods may not be
   *     covered, and, unless ignored, any method not excluded is expected to be covered.
   *     To learn which methods a test covers under some random seeds but not others, run
   *     scripts/coverage-stability.sh.
   *     To update a file of coverage goals to match the coverage on one or more JDK versions, run
   *     scripts/update-coverage-goals.sh.
   */
  @Test
  public void runCollectionsTest() {

    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("collections-test");

    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName("foo.bar");
    options.setRegressionBasename("TestClass");
    options.addTestClass("java7.util7.TreeSet");
    options.addTestClass("java7.util7.Collections");
    options.setFlag("no-error-revealing-tests");
    options.setOption("output_limit", "5000");
    options.setOption("npe-on-null-input", "EXPECTED");
    options.setFlag("debug_checks");
    options.setOption("omit-field-file", "resources/systemTest/testclassomitfields.txt");

    // The file is ../../../resources/test-covgoals/CollectionsTest.covgoals .
    CoverageChecker coverageChecker =
        CoverageChecker.fromFile(options, 57, "CollectionsTest.covgoals");
    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;

    generateAndTest(
        testEnvironment, options, expectedRegressionTests, expectedErrorTests, coverageChecker);
  }

  /** Test formerly known as randoop2. Previously did a diff on generated test. */
  @Test
  public void runNaiveCollectionsTest() {
    String directoryName = "naive-collections-test";
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment(directoryName);
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName("foo.bar");
    options.setRegressionBasename("NaiveRegression");
    options.setErrorBasename("NaiveError");
    options.setOption("output_limit", "10000");
    options.addTestClass("java7.util7.TreeSet");
    options.addTestClass("java7.util7.ArrayList");
    options.addTestClass("java7.util7.LinkedList");
    options.addTestClass("java7.util7.Collections");
    options.setOption("omit-field-file", "resources/systemTest/naiveomitfields.txt");
    options.setOption("operation-history-log", "operation-log.txt");

    // The file is ../../../resources/test-covgoals/NaiveCollectionsTest.covgoals .
    CoverageChecker coverageChecker =
        CoverageChecker.fromFile(options, 126, "NaiveCollectionsTest.covgoals");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.DONT_CARE;

    generateAndTest(
        testEnvironment, options, expectedRegressionTests, expectedErrorTests, coverageChecker);
  }

  /**
   * Test formerly known as randoop3. Previously this test did nothing beyond generating the tests.
   */
  @Test
  public void runJDKTest() {

    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("jdk-test");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName("jdktests");
    options.setRegressionBasename("JDK_Tests_regression");
    options.setErrorBasename("JDK_Tests_error");

    options.setOption("generated_limit", "20000");
    // Using these values instead slightly reduced coverage:
    // options.setOption("null-ratio", "0.1");
    // options.setOption("alias-ratio", "0.2");
    options.setOption("null-ratio", "0.3");
    options.setOption("alias-ratio", "0.3");
    options.setOption("input-selection", "small-tests");
    options.setOption("clear", "2500");
    options.addClassList("resources/systemTest/jdk_classlist.txt");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.DONT_CARE;

    // The file is ../../../resources/test-covgoals/JDKTest.covgoals .
    CoverageChecker coverageChecker = CoverageChecker.fromFile(options, 476, "JDKTest.covgoals");
    generateAndTest(
        testEnvironment, options, expectedRegressionTests, expectedErrorTests, coverageChecker);
  }

  /**
   * Test formerly known as randoop-contracts. Takes a long time. Evidence from running {@code time
   * make randoop-contracts} with previous Makefile. Reports:
   *
   * <pre>
   *  real	0m15.976s
   *  user	0m17.902s
   *  sys	0m9.814s
   * </pre>
   */
  @Test
  public void runContractsTest() {

    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("contracts-test"); // temp directory
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setErrorBasename("BuggyTest");

    options.setFlag("no-regression-tests");
    options.setOption("generated_limit", "1000");
    // Don't minimize the tests because it would take too long to finish.
    options.setOption("minimize_error_test", "false");
    options.addClassList("resources/systemTest/buggyclasses.txt");

    ExpectedTests expectedRegressionTests = ExpectedTests.NONE;
    ExpectedTests expectedErrorTests = ExpectedTests.SOME;

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            43,
            // Whether this is covered depends on whether Randoop happens to generate a
            // transitivity-violating triple, so don't require that it is or isn't covered.
            "examples.Buggy.BuggyEqualsTransitive.getTwo() ignore",
            "examples.Buggy.throwStackOverflowError() ignore",
            "examples.Buggy.toString() ignore",

            // These should be covered, but are in failing assertions and won't show up in JaCoCo
            // results.
            "examples.Buggy.BuggyCompareToAntiSymmetric.compareTo(java.lang.Object) exclude",
            "examples.Buggy.BuggyCompareToEquals.compareTo(java.lang.Object) exclude",
            "examples.Buggy.BuggyCompareToEquals.equals(java.lang.Object) exclude",
            "examples.Buggy.BuggyCompareToReflexive.compareTo(java.lang.Object) exclude",
            "examples.Buggy.BuggyCompareToReflexive.equals(java.lang.Object) exclude",
            "examples.Buggy.BuggyCompareToSubs.compareTo(java.lang.Object) exclude",
            "examples.Buggy.BuggyCompareToTransitive.compareTo(java.lang.Object) exclude"
            // end of list (line break to permit easier sorting)
            );

    generateAndTest(
        testEnvironment, options, expectedRegressionTests, expectedErrorTests, coverageChecker);
  }

  /** Test formerly known as randoop-checkrep. */
  @Test
  public void runCheckRepTest() {

    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("checkrep-test"); // temp directory
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setErrorBasename("CheckRepTest");

    options.setFlag("no-regression-tests");
    options.setOption("attempted_limit", "1000");
    options.setOption("generated_limit", "200");
    options.addTestClass("examples.CheckRep1");
    options.addTestClass("examples.CheckRep2");

    ExpectedTests expectedRegressionTests = ExpectedTests.NONE;
    ExpectedTests expectedErrorTests = ExpectedTests.SOME;

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            2,
            // I don't see how to cover a checkRep method that always throws an exception.
            "examples.CheckRep1.throwsException() ignore");

    generateAndTest(
        testEnvironment, options, expectedRegressionTests, expectedErrorTests, coverageChecker);
  }

  /**
   * Test formerly known as randoop-literals. Previously did a diff on generated test file and goal.
   */
  @Test
  public void runLiteralsTest() {

    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("literals-test"); // temp directory
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName(null);
    options.setRegressionBasename("LiteralsReg");
    options.setErrorBasename("LiteralsErr");

    options.setOption("generated_limit", "1000");
    options.addTestClass("randoop.literals.A");
    options.addTestClass("randoop.literals.A2");
    options.addTestClass("randoop.literals.B");
    options.setOption("literals-level", "CLASS");
    options.setOption("literals-file", "resources/systemTest/literalsfile.txt");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;
    generateAndTest(testEnvironment, options, 14, expectedRegressionTests, expectedErrorTests);
  }

  @Test
  public void runLiteralTfIdfTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("literal-tfidf-test"); // temp directory
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName(null);
    options.setRegressionBasename("LiteralTfIdfTest");
    options.setErrorBasename("ConstantTfIdfErr");

    options.setOption("attempted_limit", "1000");
    options.setOption("generated_limit", "100");
    options.addTestClass("literaltfidf.hospital.Doctor");
    options.addTestClass("literaltfidf.hospital.Patient");
    options.addTestClass("literaltfidf.hospital.AgeConstants");
    options.addTestClass("literaltfidf.pharmacy.MedicationConstants");
    options.addTestClass("literaltfidf.pharmacy.Pharmacist");
    options.addTestClass("literaltfidf.pharmacy.Prescription");

    options.setOption("literals-level", "ALL");
    options.setOption("literal-tfidf", "true");
    options.setOption("literal-tfidf-probability", "1");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;
    generateAndTest(
        testEnvironment, options, /*TODO*/ 0, expectedRegressionTests, expectedErrorTests);
  }

  /**
   * Test formerly known as randoop-long-string. Previously performed a diff on generated test and
   * goal file.
   */
  @Test
  public void runLongStringTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("longstring-test"); // temp directory
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName(null);
    options.setRegressionBasename("LongString");
    // options.setErrorBasename("");

    options.setOption("attempted_limit", "1000");
    options.setOption("generated_limit", "100");
    options.addTestClass("randoop.test.LongString");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            2,
            // XXX after adding compile check this method did not appear in JDK7 runs
            "randoop.test.LongString.tooLongString() ignore");
    generateAndTest(
        testEnvironment, options, expectedRegressionTests, expectedErrorTests, coverageChecker);
  }

  @Test
  public void runAccessibilityTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("accessibility-test"); // temp directory
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName(null);
    options.setRegressionBasename("AccessibilityTest");
    // options.setErrorBasename("");

    options.setOption("attempted_limit", "1000");
    options.setOption("generated_limit", "200");
    options.addTestClass("examples.Visibility");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            2,
            "examples.Visibility.getNonVisible() exclude",
            "examples.Visibility.takesNonVisible(examples.NonVisible) exclude");

    generateAndTest(
        testEnvironment, options, expectedRegressionTests, expectedErrorTests, coverageChecker);
  }

  /**
   * Tests that Randoop generates only compilable tests for classes whose members mention
   * inaccessible types, and that Randoop still calls each member that an accessible class inherits
   * from an inaccessible class.
   */
  @Test
  public void runInaccessibleTypesTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("inaccessible-types");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.InaccessibleTypes");
    options.addTestClass("compileerr.InaccessibleTypes$RawSub");
    options.addTestClass("compileerr.InaccessibleClass");
    options.addTestClass("compileerr.InaccessibleEnum");
    options.addTestClass("compileerr.InaccessibleGeneric");
    options.addTestClass("compileerr.InaccessibleUtilities");
    options.setErrorBasename("InaccessibleTypesError");
    options.setRegressionBasename("InaccessibleTypesRegression");
    options.setOption("attempted_limit", "3000");
    options.unsetFlag("check-compilable");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            7,
            // Source code cannot name the type of these methods.
            "compileerr.InaccessibleTypes.countPrivs(java.util.List) exclude",
            "compileerr.InaccessibleTypes.getPrivs() exclude",
            // The only method that yields an accessible Map type is HashMap.newHashMap,
            // which JDK 19 introduced.
            "compileerr.InaccessibleTypes.sizeOf(java.util.Map) exclude18-",
            // Source code cannot name the class of these methods.
            "compileerr.InaccessibleEnum.$values() ignore",
            "compileerr.InaccessibleEnum.value() exclude",
            "compileerr.InaccessibleEnum.valueOf(java.lang.String) exclude",
            "compileerr.InaccessibleEnum.values() exclude",
            "compileerr.InaccessibleUtilities.utility() exclude");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * Tests that Randoop generates only compilable tests for classes that inherit a field whose
   * simple name is ambiguous or denotes a different field.
   */
  @Test
  public void runAmbiguousFieldsTest() throws IOException {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("ambiguous-fields");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.AmbiguousFields$Ambiguous");
    options.addTestClass("compileerr.AmbiguousFields$TwoInterfaces");
    options.addTestClass("compileerr.AmbiguousFields$HiddenByIntermediate");
    options.addTestClass("compileerr.AmbiguousFields$BelowMiddle");
    options.addTestClass("compileerr.AmbiguousFields$PrivateAndInterface");
    options.addTestClass("compileerr.AmbiguousFields$GenericSub");
    // The test classes omit GenericMiddle, so that only the operations for GenericSub can put
    // GenericMiddle.s in the generated tests.
    options.setErrorBasename("AmbiguousFieldsError");
    options.setRegressionBasename("AmbiguousFieldsRegression");
    options.setOption("attempted_limit", "1000");
    options.unsetFlag("check-compilable");

    generateAndTest(
        testEnvironment,
        options,
        ExpectedTests.SOME,
        ExpectedTests.NONE,
        new CoverageChecker(options, 0));

    String packageString = options.getPackageName();
    String packagePathString = packageString == null ? "" : packageString.replace('.', '/');
    Path srcDir = testEnvironment.sourceDir.resolve(packagePathString);
    StringBuilder testsBuilder = new StringBuilder();
    try (DirectoryStream<Path> testFiles =
        Files.newDirectoryStream(srcDir, options.getRegressionBasename() + "*.java")) {
      for (Path path : testFiles) {
        testsBuilder.append(FileUtils.readFileToString(path.toFile(), (String) null));
      }
    }
    assertTrue(
        "Randoop should use a static field through a generic superclass",
        testsBuilder.toString().contains("compileerr.AmbiguousFields.GenericMiddle.s"));
  }

  /**
   * Test formerly known as randoop-no-output. Runs with {@code --progressdisplay=false} and so
   * should have no output.
   */
  @Test
  public void runNoOutputTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("no-output-test"); // temp directory
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName(null);
    options.setRegressionBasename("NoOutputTest");
    // options.setErrorBasename("");

    options.setOption("generated_limit", "100");
    options.addTestClass("java.util.LinkedList");
    options.setOption("progressdisplay", "false");

    RandoopRunStatus randoopRunStatus =
        RandoopRunStatus.generateAndCompile(testEnvironment, options, false);

    List<String> outputLines = randoopRunStatus.processStatus.outputLines;
    // outputLines is a java.util.Arrays$ArrayList (not a java.util.ArrayList) and an iterator over
    // it does not support remove().
    List<String> outputLinesFiltered = new ArrayList<>(outputLines.size());
    for (String line : outputLines) {
      if (!isIllegalReflectiveAccessWarning(line)) {
        outputLinesFiltered.add(line);
      }
    }

    if (!outputLinesFiltered.isEmpty()) {
      fail(
          "There should be no output, but got "
              + outputLinesFiltered.size()
              + " lines:"
              + lineSep
              + StringsPlume.join(lineSep, outputLinesFiltered));
    }
  }

  /**
   * Returns true if the line is a warning about an illegal reflective access.
   *
   * @param line the line of output to test
   * @return true if the line is a warning about an illegal reflective access
   */
  private boolean isIllegalReflectiveAccessWarning(String line) {
    return (line.startsWith("WARNING: An illegal reflective access operation has occurred")
        || line.startsWith("WARNING: Illegal reflective access by ")
        || line.startsWith("WARNING: Please consider reporting this to the maintainers of ")
        || line.startsWith(
            "WARNING: Use --illegal-access=warn to enable warnings of further illegal reflective"
                + " access operations")
        || line.startsWith(
            "WARNING: All illegal access operations will be denied in a future release"));
  }

  /**
   * Returns options that make each candidate test uncompilable, because the code that runs before
   * each test does not compile. Thus, Randoop discards each candidate test.
   *
   * @param testEnvironment a working environment
   * @return options that make each candidate test uncompilable
   */
  private RandoopOptions uncompilableOptions(SystemTestEnvironment testEnvironment) {
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("examples.Dummy");
    options.setOption("junit-before-each", "resources/systemTest/uncompilablecode.txt");
    options.setOption("attempted_limit", "20");
    // Randoop reports an uncompilable test even when it prints nothing else.
    options.setOption("progressdisplay", "false");
    return options;
  }

  /**
   * Fails the calling test unless {@code outputLines} reports uncompilable tests, with the code and
   * the source line of a compilation error.
   *
   * @param outputLines the output of Randoop
   */
  private void checkUncompilableReport(List<String> outputLines) {
    for (int i = 0; i < outputLines.size() - 1; i++) {
      if (outputLines.get(i).startsWith("Uncompilable sequences generated (count: ")) {
        String detail = outputLines.get(i + 1);
        assertTrue(detail, detail.contains("code: compiler.err."));
        assertTrue(detail, detail.endsWith("source line: int i = \"a string\";"));
        return;
      }
    }
    fail("No report of uncompilable tests in: " + StringsPlume.join(lineSep, outputLines));
  }

  /** Tests that Randoop reports why it discarded a candidate test that does not compile. */
  @Test
  public void runUncompilableReportTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("uncompilable-report");
    List<String> outputLines =
        generate(testEnvironment, uncompilableOptions(testEnvironment)).outputLines;
    checkUncompilableReport(outputLines);
    // The error is in the user's code, so the report does not simply blame Randoop.
    String output = StringsPlume.join(lineSep, outputLines);
    assertTrue(output, output.contains("--junit-before-each"));
    assertFalse(output, output.contains("This is a bug in Randoop."));
  }

  /**
   * Tests that Randoop reports a discarded candidate test before it writes any test, so that a
   * crash while writing tests does not hide the report. The code that runs before each test names
   * the class of the first candidate test, so Randoop discards every other candidate test. The
   * regression test class that Randoop writes has the same name, so it compiles.
   */
  @Test
  public void runUncompilableReportPrecedesWritingTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("uncompilable-report-order");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("examples.Dummy");
    options.setOption(
        "junit-before-each", "resources/systemTest/compilableonlyinfirstcandidate.txt");
    options.setPackageName(null);
    options.setRegressionBasename("RandoopTemporarySeqTest");
    options.setOption("attempted_limit", "20");
    List<String> outputLines = generate(testEnvironment, options).outputLines;
    String output = StringsPlume.join(lineSep, outputLines);
    int reportIndex = output.indexOf("Uncompilable sequences generated");
    int writingIndex = output.indexOf("Writing regression JUnit tests...");
    assertNotEquals(output, -1, reportIndex);
    assertNotEquals(output, -1, writingIndex);
    assertTrue(output, reportIndex < writingIndex);
    assertTrue(output, output.contains("Wrote regression JUnit tests."));
    assertTrue(
        output, Files.exists(testEnvironment.sourceDir.resolve("RandoopTemporarySeqTest0.java")));
  }

  /** Tests that a system test fails if Randoop discards an uncompilable candidate test. */
  @Test
  public void runUncompilableFailsSystemTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("uncompilable-fails");
    AssertionError e =
        assertThrows(
            AssertionError.class,
            () -> generateAndCompile(testEnvironment, uncompilableOptions(testEnvironment), false));
    assertTrue(e.getMessage(), e.getMessage().startsWith("Randoop discarded "));
  }

  /** Runs with --side-effect-free-methods flag. */
  @Test
  public void runSideEffectFreeMethodTest() {
    String directoryName = "side-effect-free-method-test";
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment(directoryName);
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName(null);
    options.setRegressionBasename("SideEffectFreeTest");
    options.setErrorBasename("SideEffectFreeTestError");
    options.addTestClass("sideeffectfree.Box");
    options.setOption("maxsize", "7");
    options.setOption("attempted-limit", "1000");
    options.setOption(
        "side-effect-free-methods", "resources/systemTest/side_effect_free_Box_methods.txt");

    RandoopRunStatus runStatus = generateAndCompile(testEnvironment, options, false);

    int expectedTests = 5;
    assertEquals(expectedTests, runStatus.regressionTestCount);
  }

  @Test
  public void runInnerClassTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("inner-class-test");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName(null);
    options.setRegressionBasename("InnerClassRegression");
    options.setErrorBasename("InnerClassError");
    options.addTestClass("randoop.test.ClassWithInnerClass");
    options.addTestClass("randoop.test.ClassWithInnerClass$A");
    options.setOption("generated_limit", "40");
    options.setFlag("ignore-bad-class-names");
    options.setOption("unchecked-exception", "ERROR");
    options.setOption("npe-on-null-input", "ERROR");
    options.setOption("npe-on-non-null-input", "ERROR");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.SOME;
    generateAndTest(testEnvironment, options, 5, expectedRegressionTests, expectedErrorTests);
  }

  /**
   * Tests that a call to the constructor of an inner class of a generic class compiles. The type of
   * the new object depends on the type of the outer instance, which can be raw. See issue #178.
   */
  @Test
  public void runInnerClassOfGenericClassTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("inner-class-of-generic-class");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.OuterGeneric");
    options.addTestClass("compileerr.OuterGeneric$Inner");
    options.addTestClass("compileerr.OuterGeneric$Inner$Deep");
    options.addTestClass("compileerr.OuterGeneric$GInner");
    options.addTestClass("compileerr.OuterGeneric$GInner$GDeep");
    options.addTestClass("compileerr.OuterGeneric$GenericConstructor");
    options.setRegressionBasename("InnerOfGenericRegression");
    options.setErrorBasename("InnerOfGenericError");
    options.setOption("attempted_limit", "3000");
    options.unsetFlag("check-compilable");

    generateAndTest(testEnvironment, options, 13, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  /**
   * Tests that a call to the constructor of an inner class compiles if the static type of the outer
   * instance is a subclass of the class that declares the inner class, even if the subclass hides
   * the inner class. The generated tests are in the package of the classes under test, so that they
   * can access package-private members, but they must not use the synthetic field {@code this$0}
   * that holds the outer instance.
   */
  @Test
  public void runInheritedInnerClassTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("inherited-inner-class");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.OuterGeneric$Inner");
    options.addTestClass("compileerr.OuterGeneric$GInner");
    options.addTestClass("compileerr.OuterSubclass");
    options.addTestClass("compileerr.OuterSubclass$Inner");
    options.addTestClass("compileerr.OuterSubclass$SubclassInner");
    options.addTestClass("compileerr.GenericOuterSubclass");
    options.setPackageName("compileerr");
    options.setRegressionBasename("InheritedInnerRegression");
    options.setErrorBasename("InheritedInnerError");
    options.setOption("attempted_limit", "3000");
    options.unsetFlag("check-compilable");

    generateAndTest(testEnvironment, options, 10, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  /**
   * Tests that Randoop creates an object of an inner class if every possible outer instance is an
   * instance of a subclass of the raw outer class.
   */
  @Test
  public void runInnerClassOfRawSuperclassTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("inner-class-of-raw-superclass");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.AbstractOuter");
    options.addTestClass("compileerr.AbstractOuter$Inner");
    options.addTestClass("compileerr.AbstractOuter$GInner");
    options.addTestClass("compileerr.RawOuterSubclass");
    options.setRegressionBasename("InnerOfRawSuperclassRegression");
    options.setErrorBasename("InnerOfRawSuperclassError");
    options.setOption("attempted_limit", "1000");
    options.unsetFlag("check-compilable");

    // An abstract class's constructor cannot be called directly, but a subclass's constructor calls
    // it.
    generateAndTest(testEnvironment, options, 6, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  /**
   * Tests that a use of a member compiles if the static type of the receiver is a subclass of the
   * raw type of the class that declares the member.
   */
  @Test
  public void runRawReceiverSubclassTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("raw-receiver-subclass");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.RawReceiver");
    options.setRegressionBasename("RawReceiverRegression");
    options.setErrorBasename("RawReceiverError");
    options.setOption("attempted_limit", "500");
    options.unsetFlag("check-compilable");

    generateAndTest(testEnvironment, options, 3, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  /**
   * Tests that demand-driven input creation creates the outer instance of an inner class of a
   * generic class that is not under test.
   */
  @Test
  public void runDemandDrivenOuterInstanceTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("demand-driven-outer-instance");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    // The class file has a generic signature for the constructor of this class.
    options.addTestClass("compileerr.OuterGeneric$GInner");
    // A method of this class returns the outer instance.
    options.addTestClass("compileerr.OuterGeneric$Inner");
    options.setRegressionBasename("DemandDrivenOuterRegression");
    options.setErrorBasename("DemandDrivenOuterError");
    options.setOption("call_non_sut_methods", "true");
    options.setOption("attempted_limit", "1000");
    options.unsetFlag("check-compilable");

    generateAndTest(testEnvironment, options, 5, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  @Test
  public void runParameterizedTypeTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("parameterized-type");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName(null);
    options.setRegressionBasename("ParamTypeReg");
    options.setErrorBasename("ParamTypeErr");
    options.addTestClass("muse.SortContainer");
    options.setOption("generated_limit", "30000");
    options.setOption("output_limit", "100");
    options.setFlag("forbid-null");
    options.setOption("null-ratio", "0");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;
    generateAndTest(testEnvironment, options, 6, expectedRegressionTests, expectedErrorTests);
  }

  @Test
  public void runRecursiveBoundTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("recursive-bound");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName("muse");
    options.setRegressionBasename("BoundsReg");
    options.setErrorBasename("BoundsErr");
    options.addTestClass("muse.RecursiveBound");
    options.setOption("generated_limit", "30000");
    options.setOption("output_limit", "100");
    options.setFlag("forbid-null");
    options.setOption("null-ratio", "0");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;
    generateAndTest(testEnvironment, options, 2, expectedRegressionTests, expectedErrorTests);
  }

  /**
   * Tests that Randoop generates only compilable tests for a class that has bridge methods, and
   * that Randoop calls each public method that the class inherits from a package-private class.
   */
  @Test
  public void runBridgeMethodsTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("bridge-methods");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.BridgeSub");
    options.addTestClass("compileerr.BridgeMethods$Levels");
    options.addTestClass("compileerr.BridgeMethods$RawChild");
    options.addTestClass("compileerr.BridgeMethods$RawOverloadingChild");
    options.addTestClass("compileerr.BridgeMethods$GenericMethodChild");
    options.addTestClass("compileerr.BridgeMethods$CovariantGrandchild");
    options.addTestClass("compileerr.BridgeMethods$CovariantChild");
    options.addTestClass("compileerr.BridgeMethods$OverloadingChild");
    options.addTestClass("compileerr.BridgeMethods$GenericOverloadingChild");
    options.addTestClass("compileerr.BridgeMethods$HiddenChild");
    options.setErrorBasename("BridgeError");
    options.setRegressionBasename("BridgeRegression");
    options.setOption("generated_limit", "3000");
    options.setOption("output_limit", "1000");
    options.unsetFlag("check-compilable");

    // Coverage measurement ignores a bridge method, so check the coverage of the methods that the
    // bridge methods expose, which are in the package-private superclasses.
    Set<String> superclasses =
        new TreeSet<>(
            Arrays.asList(
                "compileerr.BridgeBase",
                "compileerr.BridgeMethods$Base",
                "compileerr.BridgeMethods$Middle",
                "compileerr.BridgeMethods$GenericMethodBase",
                "compileerr.BridgeMethods$CovariantMiddle",
                "compileerr.BridgeMethods$OverloadedBase",
                "compileerr.BridgeMethods$GenericOverloadedBase",
                "compileerr.BridgeMethods$HiddenBase"));
    CoverageChecker coverageChecker = new CoverageChecker(superclasses, 10);
    coverageChecker.methods(
        // The only public subclass overrides this method.
        "compileerr.BridgeBase.put(java.lang.Object) exclude",
        // This method is a bridge method.
        "compileerr.BridgeMethods.Middle.put(java.lang.Object) ignore");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /** Runs Randoop on a class in the default package to ensure nothing breaks. */
  @Test
  public void runDefaultPackageTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("default-package");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName(null);
    options.setRegressionBasename("DefaultPackageReg");
    options.setErrorBasename("DefaultPackageErr");
    options.addTestClass("ClassInDefaultPackage");
    options.setOption("generated_limit", "20");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;
    generateAndTest(testEnvironment, options, 2, expectedRegressionTests, expectedErrorTests);
  }

  /** Tests that Randoop deals properly with exceptions. */
  @Test
  public void runExceptionTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("exception-tests");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName("misc");
    options.setRegressionBasename("ExceptionTest");
    options.setErrorBasename("ExceptionErr");
    options.addTestClass("misc.ThrowsAnonymousException");
    options.setOption("output_limit", "5");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;
    generateAndTest(testEnvironment, options, 2, expectedRegressionTests, expectedErrorTests);
  }

  /** Tests that Randoop deals properly with ConcurrentModificationException in contract checks. */
  @Test
  public void runCMExceptionTest() {

    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("cm-exception-tests");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName("misc");
    options.setRegressionBasename("CMExceptionTest");
    options.setErrorBasename("CMExceptionErr");
    options.addTestClass("misc.MyCmeList");
    options.setOption("output_limit", "100");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            6,
            // Randoop does not test hashCode(), because it may be nondeterministic
            "misc.MyCmeList.hashCode() ignore");

    generateAndTest(
        testEnvironment, options, expectedRegressionTests, expectedErrorTests, coverageChecker);
  }

  /**
   * Test collection generation.
   *
   * <p>Uses collectiongen package in testInput. Expect that generated test will cover all methods
   * of collectiongen.InputClass as long as method input type is a test class. This will include the
   * enum Day and the class AnInputClass, but exclude the enum Season and the class ANonInputClass.
   * Exception: on JDK 17, whether the generated tests cover {@code
   * InputClass.checkMemberOfAnInputClassSet} depends on Randoop's random choices, so this test
   * ignores that method on JDK 17.
   *
   * <p>Note: if this test is failing coverage for a generic method (the message says a parameter is
   * Object), make sure that there are no overloads of the generic method with more specific
   * arguments in InputClass. If there are, method resolution rules may lead to a call that Randoop
   * thinks is to the generic method turning into a call to a more specific method, leading to
   * coverage issues.
   */
  @Test
  public void runCollectionGenerationTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("coll-gen-tests");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName("gen");
    options.setRegressionBasename("GenRegressionTest");
    options.setErrorBasename("GenErrorTest");
    options.addTestClass("collectiongen.InputClass");
    options.addTestClass("collectiongen.Day");
    options.addTestClass("collectiongen.AnInputClass");
    options.setOption("input-selection", "small-tests");
    options.setOption("generated_limit", "500");
    options.setOption("omit-methods", "hashCode\\(\\)");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            // JDK 17 covers 24 methods; the other JDKs cover 26.
            CoverageChecker.javaVersion == 17 ? 24 : 25,
            "collectiongen.AnInputClass.hashCode() ignore",
            "collectiongen.Day.$values() ignore",
            "collectiongen.Day.valueOf(java.lang.String) exclude",
            "collectiongen.Day.values() ignore",
            "collectiongen.InputClass.checkMemberOfAnInputClassSet(collectiongen.AnInputClass, java.util.Set) ignore17"
            // end of list (line break to permit easier sorting)
            );
    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;
    generateAndTest(
        testEnvironment, options, expectedRegressionTests, expectedErrorTests, coverageChecker);
  }

  /**
   * Test for Enum value assertion generation.
   *
   * <p>Uses examples.Option class in testInput. Only actually tests whether methods are called.
   *
   * <p>Need to scrape generated source file for Enum constant values.
   */
  @Test
  public void runEnumAssertionTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("enum-assertions");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName("check");
    options.setRegressionBasename("EnumCheckRegression");
    options.setErrorBasename("EnumCheckError");
    options.addTestClass("examples.Option");
    options.setOption("input-selection", "small-tests");
    options.setOption("generated_limit", "20");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;
    generateAndTest(testEnvironment, options, 2, expectedRegressionTests, expectedErrorTests);
  }

  /**
   * Tests that Randoop generates code that compiles when a method throws an undeclared exception.
   */
  @Test
  public void runUndeclaredExceptionTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("undeclared-exception");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.UndeclaredException");
    options.addTestClass("compileerr.UndeclaredException$Acceptor");
    options.addTestClass("compileerr.UndeclaredException$Action");
    options.addTestClass("compileerr.UndeclaredException$UndeclaringAcceptor");
    options.addTestClass("compileerr.UndeclaredException$UndeclaringAction");
    options.setRegressionBasename("UndeclaredExceptionRegression");
    options.setErrorBasename("UndeclaredExceptionError");
    options.setOption("generated_limit", "500");
    options.unsetFlag("check-compilable");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            18,
            "compileerr.UndeclaredException.Acceptor.accept(java.lang.Object) ignore",
            "compileerr.UndeclaredException.Action.run() ignore",
            "compileerr.UndeclaredException.UndeclaringAcceptor.accept(java.lang.Object) ignore");
    // If a catch clause that Randoop generated does not compile, Randoop throws a RandoopBug.  If a
    // catch clause becomes illegal only because Randoop commented out a flaky call, Randoop makes
    // it catch Exception.
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker, null);
  }

  /**
   * Tests that Randoop generates code that compiles when the exceptions that a method declares
   * depend on inheritance. The generated tests can use package-private classes.
   */
  @Test
  public void runInheritedThrowsTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("inherited-throws");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName("compileerr");
    options.addTestClass("compileerr.InheritedThrows");
    options.addTestClass("compileerr.InheritedThrows$Acceptor");
    options.addTestClass("compileerr.InheritedThrows$AccessibleSubclass");
    options.addTestClass("compileerr.InheritedThrows$DeclaringAcceptor");
    options.addTestClass("compileerr.InheritedThrows$GenericBase");
    options.addTestClass("compileerr.InheritedThrows$InheritsDisjoint");
    options.addTestClass("compileerr.InheritedThrows$InheritsImplementation");
    options.addTestClass("compileerr.InheritedThrows$InheritsTwice");
    options.addTestClass("compileerr.InheritedThrows$OverloadedAcceptor");
    options.addTestClass("compileerr.InheritedThrows$PackagePrivateDeclares");
    options.addTestClass("compileerr.InheritedThrows$PackagePrivateOverrides");
    options.addTestClass("compileerr.InheritedThrows$ThrowsChecked");
    options.addTestClass("compileerr.InheritedThrows$ThrowsCheckedForString");
    options.addTestClass("compileerr.InheritedThrows$ThrowsEOF");
    options.addTestClass("compileerr.InheritedThrows$ThrowsFileNotFound");
    options.addTestClass("compileerr.InheritedThrows$ThrowsIO");
    options.addTestClass("compileerr.InheritedThrows$ThrowsTypeParameter");
    options.setRegressionBasename("InheritedThrowsRegression");
    options.setErrorBasename("InheritedThrowsError");
    options.setOption("generated_limit", "500");
    options.unsetFlag("check-compilable");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            13,
            "compileerr.InheritedThrows.Acceptor.accept(java.lang.Object) ignore",
            "compileerr.InheritedThrows.AccessibleSubclass.visibilityBridge() ignore",
            "compileerr.InheritedThrows.DeclaringAcceptor.accept(java.lang.Object) ignore",
            "compileerr.InheritedThrows.InheritsImplementation.implementedByBase(java.lang.String)"
                + " ignore",
            "compileerr.InheritedThrows.OverloadedAcceptor.accept(java.lang.Object) ignore",
            "compileerr.InheritedThrows.ThrowsChecked.inheritedTwice() ignore",
            "compileerr.InheritedThrows.ThrowsCheckedForString.implementedByBase(java.lang.String)"
                + " ignore",
            "compileerr.InheritedThrows.ThrowsEOF.disjoint() ignore",
            "compileerr.InheritedThrows.ThrowsFileNotFound.disjoint() ignore",
            "compileerr.InheritedThrows.ThrowsIO.inheritedTwice() ignore");
    // If a catch clause that Randoop generated does not compile, Randoop throws a RandoopBug.  If a
    // catch clause becomes illegal only because Randoop commented out a flaky call, Randoop makes
    // it catch Exception.
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker, null);
  }

  /**
   * Tests that Randoop generates code that compiles when the package of the test contains classes
   * with the same simple names as classes in {@code java.lang}.
   */
  @Test
  public void runShadowedJavaLangTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("shadowed-java-lang");
    RandoopOptions options = createShadowedJavaLangOptions(testEnvironment);

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options, 8, "compileerr.shadow.Shadowed.compareTo(java.lang.Object) ignore");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.SOME, coverageChecker, null);
  }

  /** Like {@link #runShadowedJavaLangTest}, but generates a driver instead of a JUnit suite. */
  @Test
  public void runShadowedJavaLangDriverTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("shadowed-java-lang-driver");
    RandoopOptions options = createShadowedJavaLangOptions(testEnvironment);
    options.unsetFlag("junit-reflection-allowed");

    generateAndCompile(testEnvironment, options, false);
  }

  /**
   * Returns options for a test whose package contains classes with the same simple names as classes
   * in {@code java.lang}.
   *
   * @param testEnvironment the working environment
   * @return the options
   */
  private static RandoopOptions createShadowedJavaLangOptions(
      SystemTestEnvironment testEnvironment) {
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName("compileerr.shadow");
    options.addTestClass("compileerr.shadow.Shadowed");
    options.setRegressionBasename("ShadowedRegression");
    options.setErrorBasename("ShadowedError");
    options.setOption("generated_limit", "500");
    options.setFlag("cast-to-run-time-type");
    options.unsetFlag("check-compilable");
    return options;
  }

  /** Tests that Randoop generates code that compiles when a string contains a lone surrogate. */
  @Test
  public void runLoneSurrogateTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("lone-surrogate");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.LoneSurrogate");
    options.setRegressionBasename("LoneSurrogateRegression");
    options.setErrorBasename("LoneSurrogateError");
    options.setOption("generated_limit", "500");
    options.setOption("literals-file", "CLASSES");
    options.setOption("literals-level", "CLASS");
    options.unsetFlag("check-compilable");

    CoverageChecker coverageChecker = new CoverageChecker(options, 10);
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker, null);
  }

  /** Test what happens when have empty input class names. */
  @Test
  public void runEmptyInputNamesTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("empty-names");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addClassList("resources/systemTest/emptyclasslist.txt");
    options.setOption("attempted_limit", "20");

    ProcessStatus result = generate(testEnvironment, options);

    Iterator<String> it = result.outputLines.iterator();
    String line = "";
    while (!line.contains(NO_OPERATIONS_TO_TEST) && it.hasNext()) {
      line = it.next();
    }
    boolean success = line.contains(NO_OPERATIONS_TO_TEST);
    if (!success) {
      System.out.println(result.dump());
    }
    assertTrue(success);
  }

  /**
   * Test for flaky NaN: the value Double.NaN and the computed NaN value are distinct. This means
   * that the same computation over each can have different outcomes, but both are printed as
   * Double.NaN so when run may have a different result from test during generation.
   */
  @Test
  public void runFlakyNaNTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("flaky-nan");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("examples.NaNBadness");
    options.setRegressionBasename("NaNRegression");
    options.setErrorBasename("NaNError");
    options.setOption("generated_limit", "200");

    ExpectedTests expectedRegressionTests = ExpectedTests.SOME;
    ExpectedTests expectedErrorTests = ExpectedTests.NONE;
    generateAndTest(testEnvironment, options, 6, expectedRegressionTests, expectedErrorTests);
  }

  /**
   * This test case checks that methods that cause flaky tests are categorized as flaky per the
   * tf-idf metric.
   */
  @Test
  public void runFlakyTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("flaky-test");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("flaky.FlakyClass");
    options.setOption("generated_limit", "1000");
    options.setOption("output_limit", "1000");
    options.setOption("flaky-test-behavior", "OUTPUT");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options, 5, "flaky.FlakyClass.flakyDefaultHashCode() ignore"
            // "include" is the default.
            // "flaky.FlakyClass.getThree() include",
            // "flaky.FlakyClass.getTwo() include",
            // "flaky.FlakyClass.multiply(int, int) include"
            // end of list (line break to permit easier sorting)
            );

    List<String> expectedFlakyMethodsInOrder = new ArrayList<>();
    expectedFlakyMethodsInOrder.add("flaky.FlakyClass.flakyDefaultHashCode()");

    generateAndTest(
        testEnvironment,
        options,
        ExpectedTests.DONT_CARE,
        ExpectedTests.DONT_CARE,
        coverageChecker,
        expectedFlakyMethodsInOrder);
  }

  /**
   * Tests that Randoop does not suspect a method that no test calls. Every {@code int} in the
   * generated tests is the result of a flaky method, but no assertion about an {@code int} calls a
   * side-effect-free method such as {@code Integer.signum(int)}.
   */
  @Test
  public void runFlakyUncalledObserverTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("flaky-uncalled-observer-test");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("flaky.FlakyClass");
    options.setOption("generated_limit", "8");
    options.setOption("flaky-test-behavior", "OUTPUT");
    options.setOption("omit-methods", "flaky\\.FlakyClass\\.(getTwo|getThree|multiply)\\(");

    RandoopRunStatus runStatus = generateAndCompile(testEnvironment, options, false);

    List<String> suspects = runStatus.suspectedFlakyMethodNames;
    assertFalse("no suspected flaky methods", suspects.isEmpty());
    assertEquals(suspects.toString(), "flaky.FlakyClass.flakyDefaultHashCode()", suspects.get(0));
    for (String suspect : suspects) {
      assertFalse(suspects.toString(), suspect.startsWith("java.lang.Integer."));
    }
  }

  /** This test case verifies that flaky methods are excluded via --omit-methods. */
  @Test
  public void runFlakyOmitMethodsTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("flaky-omit-methods-test");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("flaky.FlakyClass");
    options.setOption("generated_limit", "1000");
    options.setOption("output_limit", "1000");
    options.setOption("flaky-test-behavior", "OUTPUT");
    options.setOption("omit-methods", "flaky\\.FlakyClass\\.flakyDefaultHashCode\\(\\)");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options, 4, "flaky.FlakyClass.flakyDefaultHashCode() ignore"
            // "include" is the default.
            // "flaky.FlakyClass.getThree() include",
            // "flaky.FlakyClass.getTwo() include",
            // "flaky.FlakyClass.multiply(int, int) include"
            // end of list (line break to permit easier sorting)
            );

    List<String> expectedFlakyMethodsInOrder = null;

    generateAndTest(
        testEnvironment,
        options,
        ExpectedTests.DONT_CARE,
        ExpectedTests.DONT_CARE,
        coverageChecker,
        expectedFlakyMethodsInOrder);
  }

  /** Test for inserted test fixtures. */
  @Test
  public void runFixtureTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("fixtures");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("examples.Dummy");
    options.setRegressionBasename("FixtureRegression");
    options.setOption("junit-before-all", "resources/systemTest/beforeallcode.txt");
    options.setOption("junit-after-all", "resources/systemTest/afterallcode.txt");
    options.setOption("junit-before-each", "resources/systemTest/beforeeachcode.txt");
    options.setOption("junit-after-each", "resources/systemTest/aftereachcode.txt");
    options.setOption("generated_limit", "200");
    options.setFlag("no-error-revealing-tests");

    RandoopRunStatus runStatus = generateAndCompile(testEnvironment, options, false);
    String packageName = options.getPackageName();
    TestRunStatus regressionRunStatus =
        runRegressionTests(testEnvironment, options, ExpectedTests.SOME, runStatus, packageName);

    int beforeAllCount = 0;
    int beforeEachCount = 0;
    int afterAllCount = 0;
    int afterEachCount = 0;
    for (String line : regressionRunStatus.processStatus.outputLines) {
      if (line.contains("Before All")) {
        beforeAllCount++;
      }
      if (line.contains("Before Each")) {
        beforeEachCount++;
      }
      if (line.contains("After All")) {
        afterAllCount++;
      }
      if (line.contains("After Each")) {
        afterEachCount++;
      }
    }

    assertEquals(1, beforeAllCount);
    assertEquals(1, afterAllCount);
    assertEquals(regressionRunStatus.testsRun, beforeEachCount);
    assertEquals(regressionRunStatus.testsRun, afterEachCount);
  }

  /** Runs the FixtureTest except with a driver instead of a JUnit test suite. */
  @Test
  public void runFixtureDriverTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("fixture-driver");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("examples.Dummy");
    options.setRegressionBasename("FixtureRegression");
    options.setOption("junit-before-all", "resources/systemTest/beforeallcode.txt");
    options.setOption("junit-after-all", "resources/systemTest/afterallcode.txt");
    options.setOption("junit-before-each", "resources/systemTest/beforeeachcode.txt");
    options.setOption("junit-after-each", "resources/systemTest/aftereachcode.txt");
    options.setOption("generated_limit", "200");
    options.setFlag("no-error-revealing-tests");
    options.unsetFlag("junit-reflection-allowed");

    RandoopRunStatus runStatus = generateAndCompile(testEnvironment, options, false);
    String driverName = options.getRegressionBasename() + "Driver";
    List<String> command = new ArrayList<>(7);
    command.add(ProcessStatus.javaExecutable);
    command.add("-ea");
    // cannot use randoop.main.GenInputsAbstract.jvm_max_memory due to package clash
    command.add("-Xmx3000m");
    command.add("-XX:+HeapDumpOnOutOfMemoryError");
    command.add("-classpath");
    command.add(testEnvironment.testClassPath);
    command.add(driverName);
    ProcessStatus status = ProcessStatus.runCommand(command);

    int beforeAllCount = 0;
    int beforeEachCount = 0;
    int afterAllCount = 0;
    int afterEachCount = 0;
    for (String line : status.outputLines) {
      if (line.contains("Before All")) {
        beforeAllCount++;
      }
      if (line.contains("Before Each")) {
        beforeEachCount++;
      }
      if (line.contains("After All")) {
        afterAllCount++;
      }
      if (line.contains("After Each")) {
        afterEachCount++;
      }
    }

    assertEquals(1, beforeAllCount);
    assertEquals(1, afterAllCount);
    assertEquals(runStatus.regressionTestCount, beforeEachCount);
    assertEquals(runStatus.regressionTestCount, afterEachCount);
  }

  // TODO figure out why Randoop won't generate the error test for this input class/spec.
  @Test
  public void runConditionInputTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("condition-input");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("randoop.condition.ClassWithConditions");
    options.setOption(
        "specifications", "resources/systemTest/randoop/condition/classwithconditions.json");
    options.unsetFlag("use-jdk-specifications");
    options.setErrorBasename("ConditionError");
    options.setRegressionBasename("ConditionRegression");
    options.setOption("output_limit", "200");

    // TODO should check for invalid test count
    generateAndTest(testEnvironment, options, 5, ExpectedTests.SOME, ExpectedTests.DONT_CARE);
  }

  /** Test input based on Toradocu tutorial example. */
  @Test
  public void runToradocuExampleTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("toradocu-input");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("net.Connection");
    options.setOption(
        "specifications", "resources/systemTest/net/net_connection_toradocu_spec.json");
    options.unsetFlag("use-jdk-specifications");
    options.setErrorBasename("ConditionError");
    options.setRegressionBasename("ConditionRegression");
    options.setOption("output_limit", "200");

    // TODO should check for invalid test count
    generateAndTest(testEnvironment, options, 6, ExpectedTests.SOME, ExpectedTests.DONT_CARE);
  }

  // TODO need these 3 together: counts should not change when standard classification changes
  @Test
  public void runToradocuExampleWithInvalidExceptionsTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("toradocu-invalid");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("net.Connection");
    options.setOption(
        "specifications", "resources/systemTest/net/net_connection_toradocu_spec.json");
    options.unsetFlag("use-jdk-specifications");
    options.setErrorBasename("ConditionError");
    options.setRegressionBasename("ConditionRegression");
    options.setOption("output_limit", "200");
    options.setOption("checked-exception", "INVALID");
    options.setOption("unchecked-exception", "INVALID");

    // TODO should check for invalid test count
    generateAndTest(testEnvironment, options, 6, ExpectedTests.SOME, ExpectedTests.DONT_CARE);
  }

  @Test
  public void runToradocuExampleWithErrorExceptionsTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("toradocu-error");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("net.Connection");
    options.setOption(
        "specifications", "resources/systemTest/net/net_connection_toradocu_spec.json");
    options.unsetFlag("use-jdk-specifications");
    options.setErrorBasename("ConditionError");
    options.setRegressionBasename("ConditionRegression");
    options.setOption("output_limit", "200");
    options.setOption("checked-exception", "ERROR");
    options.setOption("unchecked-exception", "ERROR");

    // TODO should check for invalid test count
    generateAndTest(testEnvironment, options, 6, ExpectedTests.SOME, ExpectedTests.DONT_CARE);
  }

  @Test
  public void runInheritedToradocuTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("toradocu-inherited");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("pkg.SubClass");
    options.setOption("specifications", "resources/systemTest/pkg/pkg_subclass_toradocu_spec.json");
    options.unsetFlag("use-jdk-specifications");
    options.setErrorBasename("ConditionError");
    options.setRegressionBasename("ConditionRegression");
    options.setOption("output_limit", "200");

    generateAndTest(testEnvironment, options, 3, ExpectedTests.SOME, ExpectedTests.DONT_CARE);
  }

  /**
   * Tests pre-conditions that throw exceptions. The methods in the class under test with failing
   * preconditions should not be covered by the generated tests.
   *
   * <p>The generation limits are set carefully, since only a few sequences are generated.
   */
  @Test
  public void runConditionWithExceptionTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("condition-with-exception");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("randoop.condition.ConditionWithException");
    options.setOption(
        "specifications", "resources/systemTest/randoop/condition/condition_with_exception.json");
    options.unsetFlag("use-jdk-specifications");
    options.setFlag("ignore-condition-exception");
    // Exceptions are expected, so don't print alarming messages to the console.
    options.setFlag("ignore-condition-exception-quiet");
    options.setErrorBasename("ConditionError");
    options.setRegressionBasename("ConditionRegression");
    options.setOption("output_limit", "200");
    options.setOption("attempted_limit", "16");

    // These methods should not be called because the pre-conditions throw exceptions
    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            3,
            "randoop.condition.ConditionWithException.getOne() exclude",
            "randoop.condition.ConditionWithException.getZero() exclude"
            //
            );

    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  @Test
  public void runInheritedConditionsTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("conditions-inherited");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("randoop.condition.OverridingConditionsClass");
    options.setOption(
        "specifications", "resources/systemTest/randoop/condition/overridingconditionsclass.json");
    options.unsetFlag("use-jdk-specifications");
    options.setErrorBasename("ConditionsError");
    options.setRegressionBasename("ConditionsRegression");
    options.setOption("output_limit", "200");

    generateAndTest(testEnvironment, options, 2, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  @Test
  public void runSuperclassConditionsTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("conditions-superclass");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("randoop.condition.OverridingConditionsClass");
    options.setOption(
        "specifications", "resources/systemTest/randoop/condition/conditionsuperclass.json");
    options.unsetFlag("use-jdk-specifications");
    options.setErrorBasename("ConditionsError");
    options.setRegressionBasename("ConditionsRegression");
    options.setOption("output_limit", "200");

    generateAndTest(testEnvironment, options, 2, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  @Test
  public void runInterfaceConditionsTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("conditions-interface");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("randoop.condition.OverridingConditionsClass");
    options.setOption(
        "specifications", "resources/systemTest/randoop/condition/conditionsinterface.json");
    options.unsetFlag("use-jdk-specifications");
    options.setErrorBasename("ConditionsError");
    options.setRegressionBasename("ConditionsRegression");
    options.setOption("output_limit", "200");

    generateAndTest(testEnvironment, options, 2, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  @Test
  public void runSuperSuperclassConditionsTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("conditions-supersuperclass");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("randoop.condition.OverridingConditionsClass");
    options.setOption(
        "specifications", "resources/systemTest/randoop/condition/conditionsupersuperclass.json");
    options.unsetFlag("use-jdk-specifications");
    options.setErrorBasename("ConditionsError");
    options.setRegressionBasename("ConditionsRegression");
    options.setOption("output_limit", "200");

    generateAndTest(testEnvironment, options, 2, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  /**
   * recreate problem with tests over Google Guava where value from private enum returned by public
   * method and value used in {@code randoop.test.ObjectCheck} surfaces in test code, creating
   * uncompilable code.
   */
  @Test
  public void runPrivateEnumTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("private-enum");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("generror.Ints");
    options.setErrorBasename("LexError");
    options.setRegressionBasename("LexRegression");
    options.setOption("attempted_limit", "10000");
    options.setOption("generated_limit", "3000");

    generateAndTest(testEnvironment, options, 3, ExpectedTests.SOME, ExpectedTests.DONT_CARE);
  }

  /** This test uses input classes that result in uncompilable tests. */
  @Test
  public void runInstantiationErrorTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("compile-error");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.WildcardCollection");
    options.setErrorBasename("CompError");
    options.setRegressionBasename("CompRegression");
    options.setOption("attempted_limit", "3000");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            4,
            "compileerr.WildcardCollection.munge(java.util.List, java.util.List) ignore");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * Tests that Randoop generates only compilable tests for classes that extend or implement a raw
   * type, and that Randoop calls the methods that those classes declare.
   */
  @Test
  public void runRawSupertypesTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("raw-supertypes");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.RawSupertypes$Base");
    options.addTestClass("compileerr.RawSupertypes$RawIterator");
    options.addTestClass("compileerr.RawSupertypes$RawMap");
    options.addTestClass("compileerr.RawSupertypes$RawSub");
    options.addTestClass("compileerr.RawSupertypes$RawSubSub");
    options.addTestClass("compileerr.RawSupertypes$HidingSub");
    options.addTestClass("compileerr.RawSupertypes$HidingSubSub");
    options.addTestClass("compileerr.RawSupertypes$InaccessibleRawSub");
    options.addTestClass("compileerr.RawSupertypes$HidingInaccessibleRawSub");
    options.addTestClass("compileerr.RawSupertypes$GenericRawSub");
    options.addTestClass("compileerr.RawSupertypes$StringSub");
    options.addTestClass("compileerr.RawSupertypes$RawEnum");
    options.setErrorBasename("RawSupertypesError");
    options.setRegressionBasename("RawSupertypesRegression");
    options.setOption("attempted_limit", "3000");
    options.unsetFlag("check-compilable");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            6,
            // Randoop does not call the methods that the compiler creates for an enum.
            "compileerr.RawSupertypes.RawEnum.$values() ignore",
            "compileerr.RawSupertypes.RawEnum.valueOf(java.lang.String) ignore",
            "compileerr.RawSupertypes.RawEnum.values() ignore");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /** This test uses an input class whose name contains {@code $}, as does a method's name. */
  @Test
  public void runDollarNameTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("dollar-name");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.$Dollar$Name");
    options.setErrorBasename("DollarError");
    options.setRegressionBasename("DollarRegression");
    options.setOption("attempted_limit", "1000");
    // Fail, rather than discard the test, if a generated test does not compile.
    options.unsetFlag("check-compilable");

    CoverageChecker coverageChecker = new CoverageChecker(options, 2);
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /** This test uses an input class whose methods return NaN with various static types. */
  @Test
  public void runNaNTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("nan");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.NaNs");
    options.setErrorBasename("NaNError");
    options.setRegressionBasename("NaNRegression");
    options.setOption("attempted_limit", "1000");
    // Fail, rather than discard the test, if a generated test does not compile.
    options.unsetFlag("check-compilable");

    CoverageChecker coverageChecker = new CoverageChecker(options, 6);
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  @Test
  public void runCoveredClassFilterTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("covered-class");
    testEnvironment.addJavaAgent(systemTestEnvironmentManager.coveredClassAgentPath);
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addClassList("resources/systemTest/instrument/testcase/allclasses.txt");
    options.setOption(
        "require-covered-classes", "resources/systemTest/instrument/testcase/coveredclasses.txt");
    options.setOption("generated_limit", "500");
    options.setOption("output_limit", "250");
    options.setErrorBasename("ExError");
    options.setRegressionBasename("ExRegression");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            5,
            // TODO figure out why this method is not covered.
            "instrument.testcase.A.toString() ignore",
            "instrument.testcase.C.getValue() exclude",
            "instrument.testcase.C.isZero() exclude",
            "instrument.testcase.C.jumpValue() exclude");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * Tests that Randoop casts a value to its non-generic run-time type if and only if a test in
   * another package can name that type.
   */
  @Test
  public void runRunTimeTypesTest() {
    runTimeTypesTest(
        "run-time-types",
        null,
        false,
        // Source code outside the package cannot name the parameter type.
        "compileerr.RunTimeTypes.gotPackagePrivate() exclude",
        "compileerr.RunTimeTypes.takesPackagePrivate(compileerr.PackagePrivate) exclude");
  }

  /**
   * Tests that Randoop casts a value to its non-generic run-time type if and only if a test in the
   * same package can name that type.
   */
  @Test
  public void runRunTimeTypesSamePackageTest() {
    runTimeTypesTest("run-time-types-same-package", "compileerr", false);
  }

  /**
   * Tests that Randoop casts a value to its non-generic run-time type if and only if that type is
   * public and a test in the same package can name it.
   */
  @Test
  public void runRunTimeTypesOnlyPublicTest() {
    runTimeTypesTest(
        "run-time-types-only-public",
        "compileerr",
        true,
        // The type and the method are not public.
        "compileerr.RunTimeTypes.gotPackagePrivate() exclude",
        "compileerr.RunTimeTypes.takesPackagePrivate(compileerr.PackagePrivate) exclude");
  }

  /**
   * Runs Randoop on {@code compileerr.RunTimeTypes} with run-time casts, without checking whether
   * each test compiles.
   *
   * @param directoryName the name of the working directory
   * @param packageName the package of the generated tests, or null for the unnamed package
   * @param onlyPublic true if the generated tests use only public members
   * @param methodSpecs the coverage goals of the methods that Randoop cannot cover
   */
  private void runTimeTypesTest(
      String directoryName, String packageName, boolean onlyPublic, String... methodSpecs) {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment(directoryName);
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setPackageName(packageName);
    options.addTestClass("compileerr.RunTimeTypes");
    options.setErrorBasename("RunTimeTypesError");
    options.setRegressionBasename("RunTimeTypesRegression");
    options.setOption("only-test-public-members", String.valueOf(onlyPublic));
    options.setOption("cast_to_run_time_type", "true");
    options.setOption("attempted_limit", "3000");
    options.unsetFlag("check-compilable");

    CoverageChecker coverageChecker = new CoverageChecker(options, 20, methodSpecs);
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * Expecting something like.
   *
   * <pre>
   * generation.Dim6Matrix dim6Matrix = new generation.Dim6Matrix();
   * generation.Dim5Matrix copy = dim6Matrix.copy();
   * double d = copy.a1;
   * </pre>
   *
   * which fails at the second line in the JVM because of a bad cast that is not caught using
   * reflection.
   */
  @Test
  public void runBadCopyCastTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("bad-copy-cast");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("generation.Dim5Matrix");
    options.addTestClass("generation.Dim6Matrix");
    options.setOption("generated_limit", "2000");
    options.setOption("output_limit", "200");

    generateAndTest(testEnvironment, options, 6, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  /** This test tests the contract collection.toArray().length == collection.size() */
  @Test
  public void runBadCollectionSizeTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("bad-collection-size");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("collections.BadCollection");
    options.setOption("generated_limit", "10");
    options.setOption("output_limit", "10");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            3,
            "collections.BadCollection.add(java.lang.Object) exclude",
            "collections.BadCollection.addAll(java.util.Collection) exclude",
            "collections.BadCollection.clear() exclude",
            "collections.BadCollection.contains(java.lang.Object) exclude",
            "collections.BadCollection.containsAll(java.util.Collection) exclude",
            "collections.BadCollection.isEmpty() exclude",
            "collections.BadCollection.iterator() exclude",
            "collections.BadCollection.remove(java.lang.Object) exclude",
            "collections.BadCollection.removeAll(java.util.Collection) exclude",
            "collections.BadCollection.retainAll(java.util.Collection) exclude",
            "collections.BadCollection.toArray(java.lang.Object[]) exclude"
            // end of list (line break to permit easier sorting)
            );

    generateAndTest(
        testEnvironment, options, ExpectedTests.DONT_CARE, ExpectedTests.SOME, coverageChecker);
  }

  /* Test based on classes from the olajgo library. Has an instantiation error for
      <N> randoop.types.CompoundFunction<N>.<init> : () -> randoop.types.CompoundFunction<N>
      and generates no sequences
  @Test
  public void runAbstractWithRecursiveBoundTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("abstract-recursive-bound");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("randoop.types.AbstractMultiary"); // abstract shouldn't load
    options.addTestClass("randoop.types.CompoundFunction"); // uses AbstractMultiary
    options.setOption("generated_limit", "1");
    generateAndTest(testEnvironment, options, ExpectedTests.SOME, ExpectedTests.SOME);
  }
  */

  @Test
  public void runSystemExitTest() {
    String classpath =
        systemTestEnvironmentManager.classpath
            + java.io.File.pathSeparator
            + systemTestEnvironmentManager.replacecallAgentPath;
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment(
            "system-exit-test",
            classpath,
            systemTestEnvironmentManager.replacecallAgentPath.toString());
    testEnvironment.addJavaAgent(
        systemTestEnvironmentManager.replacecallAgentPath,
        "--dont-transform=resources/systemTest/replacecall-exclusions.txt");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("input.SystemExitClass");
    options.setOption("output_limit", "20");
    options.setOption("generated_limit", "80");
    CoverageChecker coverageChecker =
        new CoverageChecker(options, 5, "input.SystemExitClass.hashCode() ignore");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  @Test
  public void runNoReplacementsTest() {
    String classpath =
        systemTestEnvironmentManager.classpath
            + java.io.File.pathSeparator
            + systemTestEnvironmentManager.replacecallAgentPath;
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment(
            "no-replacement-test",
            classpath,
            systemTestEnvironmentManager.replacecallAgentPath.toString());
    testEnvironment.addJavaAgent(
        systemTestEnvironmentManager.replacecallAgentPath,
        "--dont-transform=resources/systemTest/replacecall-exclusions.txt");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("input.NoExitClass");
    options.setOption("output_limit", "20");
    options.setOption("generated_limit", "40");
    CoverageChecker coverageChecker =
        new CoverageChecker(options, 6, "input.NoExitClass.hashCode() exclude");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * Tests that Randoop does not directly call a constructor that the replacecall agent replaces.
   */
  @Test
  public void runReplacedConstructorTest() throws IOException {
    String classpath =
        systemTestEnvironmentManager.classpath
            + java.io.File.pathSeparator
            + systemTestEnvironmentManager.replacecallAgentPath;
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment(
            "replaced-constructor-test",
            classpath,
            systemTestEnvironmentManager.replacecallAgentPath.toString());
    testEnvironment.addJavaAgent(
        systemTestEnvironmentManager.replacecallAgentPath,
        "--dont-transform=resources/systemTest/replacecall-exclusions.txt");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    // The agent's default replacements include the java.util.Random() constructor.
    options.addTestClass("java.util.Random");
    // The default omit patterns also list java.util.Random(); disable them so that only the agent's
    // list of replaced methods causes Randoop to omit it.
    options.setFlag("omit-methods-no-defaults");
    options.setFlag("no-error-revealing-tests");
    options.setOption("generated_limit", "100");

    generateAndCompile(testEnvironment, options, false);

    String packageString = options.getPackageName();
    String packagePathString = packageString == null ? "" : packageString.replace('.', '/');
    Path srcDir = testEnvironment.sourceDir.resolve(packagePathString);
    StringBuilder testsBuilder = new StringBuilder();
    try (DirectoryStream<Path> testFiles =
        Files.newDirectoryStream(srcDir, options.getRegressionBasename() + "*.java")) {
      for (Path path : testFiles) {
        testsBuilder.append(FileUtils.readFileToString(path.toFile(), (String) null));
      }
    }
    String tests = testsBuilder.toString();
    assertTrue(
        "Randoop should call java.util.Random(long)", tests.contains("new java.util.Random("));
    assertFalse(
        "Randoop should not call the replaced java.util.Random()",
        tests.contains("new java.util.Random()"));
  }

  /**
   * Tests that, with {@code --dont-omit-replaced-methods}, Randoop calls a replaced method ({@code
   * java.util.Random()}) even though a default omit pattern matches it.
   */
  @Test
  public void runDontOmitReplacedMethodsTest() throws IOException {
    String classpath =
        systemTestEnvironmentManager.classpath
            + java.io.File.pathSeparator
            + systemTestEnvironmentManager.replacecallAgentPath;
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment(
            "dont-omit-replaced-methods-test",
            classpath,
            systemTestEnvironmentManager.replacecallAgentPath.toString());
    testEnvironment.addJavaAgent(
        systemTestEnvironmentManager.replacecallAgentPath,
        "--dont-transform=resources/systemTest/replacecall-exclusions.txt");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    // The agent's default replacements include the java.util.Random() constructor.
    options.addTestClass("java.util.Random");
    // Use the default omit patterns, which match java.util.Random().
    options.setFlag("dont-omit-replaced-methods");
    options.setFlag("no-error-revealing-tests");
    options.setOption("generated_limit", "100");

    generateAndCompile(testEnvironment, options, false);

    String packageString = options.getPackageName();
    String packagePathString = packageString == null ? "" : packageString.replace('.', '/');
    Path srcDir = testEnvironment.sourceDir.resolve(packagePathString);
    StringBuilder testsBuilder = new StringBuilder();
    try (DirectoryStream<Path> testFiles =
        Files.newDirectoryStream(srcDir, options.getRegressionBasename() + "*.java")) {
      for (Path path : testFiles) {
        testsBuilder.append(FileUtils.readFileToString(path.toFile(), (String) null));
      }
    }
    String tests = testsBuilder.toString();
    assertTrue(
        "Randoop should call the replaced java.util.Random()",
        tests.contains("new java.util.Random()"));
  }

  @Test
  public void runJDKSpecificationsTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("jdk-specification-test");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("java7.util7.ArrayList");
    options.addTestClass("java7.util7.LinkedHashSet");
    options.setFlag("use-jdk-specifications");
    options.setOption("output_limit", "2000");
    options.setOption("generated_limit", "5000");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            35,
            "java7.util7.ArrayList.addAll(int, java7.util7.Collection) ignore",
            "java7.util7.ArrayList.addAll(java7.util7.Collection) ignore",
            "java7.util7.ArrayList.elementData(int) ignore",
            "java7.util7.ArrayList.ensureCapacity(int) exclude",
            "java7.util7.ArrayList.fastRemove(int) ignore",
            "java7.util7.ArrayList.hugeCapacity(int) exclude",
            "java7.util7.ArrayList.readObject(java.io.ObjectInputStream) exclude",
            "java7.util7.ArrayList.removeRange(int, int) exclude",
            "java7.util7.ArrayList.subList(int, int) ignore",
            "java7.util7.ArrayList.writeObject(java.io.ObjectOutputStream) exclude"
            // end of list (line break to permit easier sorting)
            );
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * This test calls overloaded generic methods and constructors. It turns off {@code
   * --check-compilable}, so it fails if any generated call does not compile, such as a call for
   * which javac chooses a different overload than Randoop did.
   */
  @Test
  public void runOverloadedGenericTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("overloaded-generic");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.OverloadedGeneric");
    options.addTestClass("compileerr.OverloadedGeneric$Box");
    options.addTestClass("compileerr.OverloadedGeneric$SubBox");
    options.addTestClass("compileerr.OverloadedGeneric$Zero");
    options.addTestClass("compileerr.OverloadedGeneric$IntBox");
    options.addTestClass("compileerr.OverloadedGeneric$Constructors");
    options.addTestClass("compileerr.OverloadedGeneric$AmbiguousConstructor");
    options.addTestClass("compileerr.OverloadedGeneric$QuietAndLoud");
    options.addTestClass("compileerr.OverloadedGeneric$Interface");
    options.addTestClass("compileerr.OverloadedGeneric$Super");
    options.addTestClass("compileerr.OverloadedGeneric$Sub");
    options.addTestClass("compileerr.OverloadedGeneric$KeyedFactory");
    options.addTestClass("compileerr.OverloadedGeneric$StringKeyedFactory");
    options.addTestClass("compileerr.OverloadedGeneric$Element");
    options.addTestClass("compileerr.OverloadedGeneric$SubElement");
    options.unsetFlag("check-compilable");
    options.setOption("generated_limit", "3000");
    options.setOption("output_limit", "1500");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            35,
            // Source code cannot call this constructor.
            "compileerr.OverloadedGeneric.AmbiguousConstructor.AmbiguousConstructor(java.util.List)"
                + " exclude",
            // An abstract method has no code to cover.
            "compileerr.OverloadedGeneric.KeyedFactory.create(java.lang.Object, java.lang.Object)"
                + " exclude",
            // Each of these is a bridge method.
            "compileerr.OverloadedGeneric.StringKeyedFactory.create(java.lang.Object,"
                + " java.lang.Object) ignore",
            "compileerr.OverloadedGeneric.Zero.compareTo(java.lang.Object) ignore");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * This test calls an overloaded constructor that source code cannot call, when GRT Fuzzing uses
   * the constructor as a mutator. It turns off {@code --check-compilable}, so it fails if any
   * generated call does not compile.
   */
  @Test
  public void runGrtFuzzingOverloadedGenericTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("fuzzing-overloaded-generic");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.OverloadedGeneric$AmbiguousConstructor");
    options.addTestClass("compileerr.OverloadedGeneric$ListFactory");
    options.unsetFlag("check-compilable");
    options.setOption("generated_limit", "500");
    options.setOption("output_limit", "250");
    options.setOption("grt-fuzzing", "true");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            3,
            // Source code cannot call this constructor.
            "compileerr.OverloadedGeneric.AmbiguousConstructor.AmbiguousConstructor(java.util.List)"
                + " exclude");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * Tests that Randoop uses its built-in JDK specifications by default: a call to an inherited JDK
   * method that violates the method's specification leads to an error-revealing test.
   */
  @Test
  public void runInheritedJDKSpecificationTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("inherited-jdk-specification");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("misc.WrongSizeQueue");
    options.setOption("generated_limit", "1000");
    options.setOption("output_limit", "200");

    generateAndTest(testEnvironment, options, 2, ExpectedTests.SOME, ExpectedTests.SOME);
  }

  /** Test GRT Fuzzing component {@link randoop.generation.GrtFuzzing} */
  @Test
  public void runGrtFuzzingSeedCollectionTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("fuzzing-seed-collection");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("collections.SeedIntegerCollection");
    options.setOption("output_limit", "20");
    options.setOption("grt-fuzzing", "true");
    options.setOption("grt_fuzzing_stddev", "10000");
    CoverageChecker coverageChecker =
        new CoverageChecker(
            options, 3
            // , "collections.SeedIntegerCollection.handleSeedNotFound() include"
            );
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * Test that Randoop casts the receiver of a call or a field access if the static type of the
   * receiver would make the expression denote a different member, or give the member a different
   * type.
   */
  @Test
  public void runHiddenMembersTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("hidden-members");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    // Do not discard a test that does not compile.
    options.unsetFlag("check-compilable");
    options.addTestClass("compileerr.HiddenMembers");
    options.addTestClass("compileerr.HiddenMembers$Box");
    options.addTestClass("compileerr.HiddenMembers$Base");
    options.addTestClass("compileerr.HiddenMembers$Intermediate");
    options.addTestClass("compileerr.HiddenMembers$Derived");
    options.addTestClass("compileerr.HiddenMembers$ConverterFactory");
    options.addTestClass("compileerr.HiddenMembers$RawConverterFactory");
    options.addTestClass("compileerr.HiddenMembers$StringConverter");
    options.addTestClass("compileerr.HiddenMembers$Node");
    options.addTestClass("compileerr.HiddenMembers$GenericNode");
    options.addTestClass("compileerr.HiddenMembers$RawNodeSubclass");
    options.addTestClass("compileerr.HiddenMembers$StringNode");
    options.addTestClass("compileerr.HiddenMembers$StringNodeSubclass");
    // Do not use addTestClass, which would require the test to cover each method of Collection.
    options.setOption("testclass", "java.util.Collection");
    options.setOption("generated_limit", "3000");
    options.setOption("output_limit", "1000");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            12,
            // Randoop calls this method, but nearly always on a Derived, which overrides it.
            "compileerr.HiddenMembers.Base.covariant() ignore",
            // Randoop calls each of these methods, but nearly always on an instance of a subclass
            // of Node, which overrides it.
            "compileerr.HiddenMembers.Node.accept(compileerr.HiddenMembers.Converter) ignore",
            "compileerr.HiddenMembers.Node.same(java.lang.Class) ignore",
            // An abstract method has no code to cover.
            "compileerr.HiddenMembers.ConverterFactory.choose(java.lang.Object) exclude",
            "compileerr.HiddenMembers.ConverterFactory.getConverter(java.lang.Class) exclude");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * Test that Randoop casts the receiver if a non-public member is accessible in the class that
   * declares it, but not in the class of the receiver, which is in a different package.
   */
  @Test
  public void runHiddenNonPublicMembersTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("hidden-non-public-members");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    // Do not discard a test that does not compile.
    options.unsetFlag("check-compilable");
    options.setPackageName("compileerr");
    options.addTestClass("compileerr.NonPublicMembers");
    options.addTestClass("compileerr.hidden.NonPublicMembersSubclass");
    options.setOption("generated_limit", "1000");
    options.setOption("output_limit", "500");

    CoverageChecker coverageChecker = new CoverageChecker(options, 6);
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  @Test
  public void runElephantBrainTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("elephant-brain-test");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("misc.elephantbrain.ElephantBrainTest");
    options.addTestClass("misc.elephantbrain.GrandParent");
    options.addTestClass("misc.elephantbrain.Parent");
    options.addTestClass("misc.elephantbrain.ChildA");
    options.addTestClass("misc.elephantbrain.ChildB");
    options.setOption("cast_to_run_time_type", "true");
    options.setOption("output_limit", "50");
    options.setOption("generated_limit", "100");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            12,
            // "include" is the default.
            // "misc.elephantbrain.ElephantBrainTest.testA() include",
            // "misc.elephantbrain.ElephantBrainTest.testB() include",
            "misc.elephantbrain.ElephantBrainTest.testP() exclude",
            "misc.elephantbrain.GrandParent.toString() ignore");
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /** Test Nonnull methods. */
  @Test
  public void NonNullCollectionTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("non-null-check");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("collections.NonNullCollection");
    options.setOption("output_limit", "20");
    generateAndTest(testEnvironment, options, 4, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  /**
   * Tests that Randoop drops only an operation that depends on a type that is not on the classpath,
   * and generates tests for the others.
   *
   * <p>The declarations of {@code Bound}, {@code Mark}, {@code Util}, {@code Impl}, and {@code
   * GenericImpl} mention {@code Absent}. The other classes under test do not, but Randoop can
   * obtain a {@code Mark} from {@code Factory.mark()} and from the run-time class of the result of
   * {@code Factory.object()}. To choose an argument for {@code Factory.six}, Randoop tests whether
   * {@code Mark} is a subtype of {@code Comparable<String>}, because {@code MarkCell} is a subtype
   * of {@code Cell<Mark>}.
   *
   * <p>A call to {@code Base.danger()} or {@code Base.hazard()} must not appear in a test, because
   * the call would dispatch to an omitted method. {@code Impl} is a class under test, but {@code
   * GenericImpl} appears only in the method list.
   */
  @Test
  public void runAbsentTypeTest() throws IOException {
    Path dir = temporaryFolder.getRoot().toPath();
    writeAndCompile(
        dir,
        "package absent; public class Absent {}",
        "package absent; public class Bound<T extends Absent> { public int two() { return 2; }"
            + " public static class Nested { public int four() { return 4; } }"
            + " public static int five() { return 5; } }",
        "package absent; interface Tag<T> {}",
        "package absent; public class Mark implements Comparable<Mark>, Tag<Absent> {"
            + " public int compareTo(Mark m) { return 0; } }",
        "package absent; public class Factory {"
            + " public static Mark mark() { return new Mark(); }"
            + " public static Object object() { return new Mark(); }"
            + " public static int one() { return 1; }"
            + " public static int six(Cell<? extends Comparable<String>> c) { return 6; } }",
        "package absent; public class Cell<T> { T x; public T value() { return x; } }",
        "package absent; public class MarkCell extends Cell<Mark> {"
            + " public MarkCell() { x = new Mark(); } public int three() { return 3; } }",
        "package absent; public class Util implements Tag<Absent> { private Util() {}"
            + " public static int seven() { return 7; } }",
        "package absent; public class Base { public int danger() { return 8; }"
            + " public int hazard() { return 9; } public int safe() { return 10; }"
            + " public static Base impl() { return new Impl(); }"
            + " public static Base genericImpl() { return new GenericImpl<Absent>(); } }",
        "package absent; public class Impl extends Base implements Tag<Absent> {"
            + " public int danger() { return 666; } }",
        "package absent; public class GenericImpl<T extends Absent> extends Base {"
            + " public int hazard() { return 667; } }");
    Files.delete(dir.resolve("absent/Absent.class"));

    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment(
            "absent-type",
            systemTestEnvironmentManager.classpath + java.io.File.pathSeparator + dir,
            null);
    RandoopOptions options = createRandoopOptions(testEnvironment);
    for (String className :
        Arrays.asList(
            "Bound",
            "Bound$Nested",
            "Mark",
            "Factory",
            "Cell",
            "MarkCell",
            "Util",
            "Base",
            "Impl")) {
      options.addTestClass("absent." + className);
    }
    Path methodList = temporaryFolder.newFile("methodlist.txt").toPath();
    Files.write(
        methodList,
        Arrays.asList(
            "absent.Bound.five()", "absent.Factory.mark()", "absent.GenericImpl.hazard()"));
    options.setOption("methodlist", methodList.toString());
    options.setOption("omit-methods", "Impl\\.(danger|hazard)\\(\\)");
    options.setRegressionBasename("AbsentTypeRegression");
    options.setOption("cast-to-run-time-type", "true");
    options.setOption("attempted_limit", "300");

    // Do not use generateAndTest, because a CoverageChecker cannot load the classes in `dir`.
    RandoopRunStatus runStatus = generateAndCompile(testEnvironment, options, false);
    assertTrue(
        runStatus.processStatus.outputLines.contains(
            "Will not test absent.Bound because Randoop cannot read its declaration"
                + " or that of a type on which it depends:"));
    for (String className : Arrays.asList("Mark", "Util", "Impl")) {
      assertTrue(
          className,
          runStatus.processStatus.outputLines.contains(
              "Will test only static members of absent."
                  + className
                  + " because Randoop cannot read its declaration"
                  + " or that of a type on which it depends:"));
    }
    runRegressionTests(
        testEnvironment, options, ExpectedTests.SOME, runStatus, options.getPackageName());

    StringBuilder tests = new StringBuilder();
    try (DirectoryStream<Path> testFiles =
        Files.newDirectoryStream(testEnvironment.sourceDir, "AbsentTypeRegression*.java")) {
      for (Path path : testFiles) {
        tests.append(FileUtils.readFileToString(path.toFile(), (String) null));
      }
    }
    for (String used :
        Arrays.asList(
            "absent.Factory.one()",
            "absent.Factory.object()",
            ".three()",
            ".four()",
            "absent.Util.seven()",
            ".safe()")) {
      assertTrue("No generated test uses " + used, tests.indexOf(used) != -1);
    }
    for (String unused :
        Arrays.asList(
            "absent.Bound<",
            "absent.Bound ",
            "absent.Mark ",
            ".mark()",
            ".danger()",
            ".hazard()")) {
      assertEquals("A generated test uses " + unused, -1, tests.indexOf(unused));
    }
  }

  /**
   * Tests that {@code --omit-classes-file} excludes an inaccessible class that {@code
   * --test-package} finds. An omit pattern matches {@code Hidden.h()}, but because {@code Hidden}
   * is excluded, Randoop still calls {@code Api.h()}, which {@code Hidden.h()} overrides.
   */
  @Test
  public void runOmitClassesFileInaccessibleClassTest() throws IOException {
    Path dir = temporaryFolder.getRoot().toPath();
    writeAndCompile(
        dir,
        "package omitclasses; public interface Api { int h(); }",
        "package omitclasses; class Hidden implements Api { public int h() { return 1; } }",
        "package omitclasses; public class Factory {"
            + " public static Api create() { return new Hidden(); } }");

    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment(
            "omit-classes-file-inaccessible",
            systemTestEnvironmentManager.classpath + java.io.File.pathSeparator + dir,
            null);
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.setOption("test-package", "omitclasses");
    Path omitClassesFile = temporaryFolder.newFile("omitclasses.txt").toPath();
    Files.write(omitClassesFile, Arrays.asList("^omitclasses\\.Hidden$"));
    options.setOption("omit-classes-file", omitClassesFile.toString());
    options.setOption("omit-methods", "^omitclasses\\.Hidden\\.h\\(\\)$");
    options.setRegressionBasename("OmitClassesFileRegression");
    options.setOption("attempted_limit", "100");

    // Do not use generateAndTest, because a CoverageChecker cannot load the classes in `dir`.
    RandoopRunStatus runStatus = generateAndCompile(testEnvironment, options, false);
    runRegressionTests(
        testEnvironment, options, ExpectedTests.SOME, runStatus, options.getPackageName());

    StringBuilder tests = new StringBuilder();
    try (DirectoryStream<Path> testFiles =
        Files.newDirectoryStream(testEnvironment.sourceDir, "OmitClassesFileRegression*.java")) {
      for (Path path : testFiles) {
        tests.append(FileUtils.readFileToString(path.toFile(), (String) null));
      }
    }
    assertTrue("No generated test calls Api.h()", tests.indexOf(".h()") != -1);
  }

  @Test
  public void UnaryObserverPurityEnforcementTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("unary-observer-purity-enforcement");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("misc.PureStaticUnaryMethodExample");
    options.setOption("generated_limit", "100");
    generateAndTest(
        testEnvironment,
        options,
        ExpectedTests.SOME,
        ExpectedTests.NONE,
        new CoverageChecker(
            options,
            3,
            "misc.PureStaticUnaryMethodExample.describeLength(java.lang.String) ignore",
            "misc.PureStaticUnaryMethodExample.printAndStore(java.lang.String) ignore"));
  }

  @Test
  public void impurityObjectFuzzingTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("object-fuzzing-test");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("misc.impurity.PureAndImpure");
    options.setOption("grt-fuzzing", "true");
    options.setOption("output_limit", "10");
    options.setOption("generated_limit", "10");

    CoverageChecker coverageChecker =
        new CoverageChecker(
            options,
            1,
            // Include only the one impure method
            // "include" is the default.
            // "misc.impurity.PureAndImpure.doImpure(int) include",
            // Ignore every other method in PureAndImpure
            "misc.impurity.PureAndImpure.getConstant0() ignore",
            "misc.impurity.PureAndImpure.getConstant1() ignore",
            "misc.impurity.PureAndImpure.getConstant2() ignore",
            "misc.impurity.PureAndImpure.square(int) ignore",
            "misc.impurity.PureAndImpure.plusOne(int) ignore",
            "misc.impurity.PureAndImpure.hello() ignore",
            "misc.impurity.PureAndImpure.echo(java.lang.String) ignore",
            "misc.impurity.PureAndImpure.alwaysTrue() ignore",
            "misc.impurity.PureAndImpure.isZero(int) ignore",
            "misc.impurity.PureAndImpure.half(double) ignore",
            "misc.impurity.PureAndImpure.getCounter() ignore");

    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  /**
   * Tests that the object fuzzer instantiates the type parameters of a generic method that it
   * calls.
   */
  @Test
  public void runGenericMutatorFuzzingTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("generic-mutator-fuzzing");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("compileerr.GenericMutator");
    options.addTestClass("compileerr.GenericMutator$Box");
    options.setOption("grt-fuzzing", "true");
    options.setOption("attempted_limit", "500");
    // Do not discard an uncompilable test.
    options.unsetFlag("check-compilable");

    CoverageChecker coverageChecker = new CoverageChecker(options, 4);
    generateAndTest(
        testEnvironment, options, ExpectedTests.SOME, ExpectedTests.NONE, coverageChecker);
  }

  // Test randoop.generation.DemandDrivenInputCreator
  @Test
  public void runDemandDrivenTest() {
    SystemTestEnvironment testEnvironment =
        systemTestEnvironmentManager.createTestEnvironment("demand-driven-test");
    RandoopOptions options = createRandoopOptions(testEnvironment);
    options.addTestClass("randoop.test.A");
    options.setOption("call_non_sut_methods", "true");
    options.setOption("output_limit", "100");
    options.setOption("generated_limit", "200");

    generateAndTest(testEnvironment, options, 3, ExpectedTests.SOME, ExpectedTests.NONE);
  }

  /* ------------------------------ utility methods ---------------------------------- */

  /**
   * Writes and compiles Java source files.
   *
   * @param dir the directory in which to write the source files and the class files
   * @param sources the contents of the source files, each of which declares one top-level class or
   *     interface
   * @throws IOException if writing a file fails
   */
  private static void writeAndCompile(Path dir, String... sources) throws IOException {
    List<String> arguments = new ArrayList<>(Arrays.asList("-d", dir.toString()));
    Pattern declaredName = Pattern.compile("\\b(?:class|interface) (\\w+)");
    for (String source : sources) {
      Matcher matcher = declaredName.matcher(source);
      assertTrue(matcher.find());
      Path file = dir.resolve(matcher.group(1) + ".java");
      Files.write(file, Collections.singletonList(source));
      arguments.add(file.toString());
    }
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    assertEquals(0, compiler.run(null, null, null, arguments.toArray(new String[0])));
  }

  /**
   * Runs a standard system test:
   *
   * <ol>
   *   <li>runs Randoop and compiles the generated tests,
   *   <li>checks that the number of generated tests meets the expectation (none or some),
   *   <li>runs any generated tests,
   *   <li>checks that types of tests run as expected,
   *   <li>checks that suspected flaky methods are identified as expected.
   * </ol>
   *
   * @param environment the working environment
   * @param options the Randoop command-line arguments
   * @param expectedRegression the minimum expected number of regression tests
   * @param expectedError the minimum expected number of error tests
   * @param coverageChecker the expected code coverage checker
   * @param expectedFlakyMethodNames the first few expected suspected flaky method names that must
   *     appear in this order. If this parameter is null, Randoop should output no flaky methods.
   */
  private void generateAndTest(
      SystemTestEnvironment environment,
      RandoopOptions options,
      ExpectedTests expectedRegression,
      ExpectedTests expectedError,
      CoverageChecker coverageChecker,
      List<String> expectedFlakyMethodNames) {

    if (expectedError == ExpectedTests.NONE) {
      options.setFlag("stop-on-error-test");
    }

    RandoopRunStatus runStatus = generateAndCompile(environment, options, false);

    List<String> generatedFlakyMethodNames = runStatus.suspectedFlakyMethodNames;
    if (expectedFlakyMethodNames == null) {
      assertTrue(generatedFlakyMethodNames.isEmpty());
    } else {
      // Assert that the flaky methods identified are present and in the order expected.
      assertTrue(generatedFlakyMethodNames.size() >= expectedFlakyMethodNames.size());
      for (int i = 0; i < expectedFlakyMethodNames.size(); i++) {
        assertEquals(
            "Mismatch at position " + i,
            expectedFlakyMethodNames.get(i),
            generatedFlakyMethodNames.get(i));
      }
    }

    String packageName = options.getPackageName();

    TestRunStatus regressionRunStatus =
        runRegressionTests(environment, options, expectedRegression, runStatus, packageName);

    TestRunStatus errorRunStatus =
        runErrorTests(environment, options, expectedError, runStatus, packageName);

    coverageChecker.checkCoverage(regressionRunStatus, errorRunStatus);
  }

  /**
   * Runs a standard system test:
   *
   * <ol>
   *   <li>runs Randoop and compiles the generated tests,
   *   <li>checks that the number of generated tests meets the expectation (none or some),
   *   <li>runs any generated tests,
   *   <li>checks that types of tests run as expected.
   * </ol>
   *
   * @param environment the working environment
   * @param options the Randoop command-line arguments
   * @param expectedRegression the minimum expected number of regression tests
   * @param expectedError the minimum expected number of error tests
   * @param coverageChecker the expected code coverage checker
   */
  private void generateAndTest(
      SystemTestEnvironment environment,
      RandoopOptions options,
      ExpectedTests expectedRegression,
      ExpectedTests expectedError,
      CoverageChecker coverageChecker) {

    generateAndTest(
        environment,
        options,
        expectedRegression,
        expectedError,
        coverageChecker,
        Collections.emptyList());
  }

  /**
   * Performs a standard test of Randoop including a check of coverage that assumes all declared
   * methods of the classes under test should be covered.
   *
   * @param environment the working environment of the test
   * @param options the Randoop options
   * @param minMethodsToCover the minimum number of methods that must be covered by this test
   * @param expectedRegression the minimum expected number of regression tests
   * @param expectedError the minimum expected error tests
   */
  private void generateAndTest(
      SystemTestEnvironment environment,
      RandoopOptions options,
      int minMethodsToCover,
      ExpectedTests expectedRegression,
      ExpectedTests expectedError) {
    generateAndTest(
        environment,
        options,
        expectedRegression,
        expectedError,
        new CoverageChecker(options, minMethodsToCover));
  }

  /**
   * Checks that the expected number of error-revealing tests have been generated, and if any are
   * expected runs them, captures and returns the result.
   *
   * @param environment the working environment for the test
   * @param options the Randoop options
   * @param expectedError the quantifier for the expected number of error tests
   * @param runStatus the status of the Randoop run
   * @param packageName the package name for generated tests
   * @return the {@link TestRunStatus} for running the error tests, may be null
   */
  private TestRunStatus runErrorTests(
      SystemTestEnvironment environment,
      RandoopOptions options,
      ExpectedTests expectedError,
      RandoopRunStatus runStatus,
      String packageName) {
    TestRunStatus errorRunStatus = null;
    String errorBasename = options.getErrorBasename();
    switch (expectedError) {
      case SOME:
        assertNotEquals("Test suite should have error tests", 0, runStatus.errorTestCount);
        try {
          errorRunStatus = TestRunStatus.runTests(environment, packageName, errorBasename);
        } catch (IOException e) {
          fail("Exception collecting coverage from error tests: " + e.getMessage());
        }
        assertTrue("JUnit should exit with error", errorRunStatus.processStatus.exitStatus != 0);
        if (errorRunStatus.testsFail != errorRunStatus.testsRun) {
          for (String line : errorRunStatus.processStatus.outputLines) {
            System.err.println(line);
          }
          fail(
              "All error tests should fail, but "
                  + errorRunStatus.testsSucceed
                  + " error tests passed");
        }
        break;
      case NONE:
        if (runStatus.errorTestCount != 0) {
          // TODO: should output the error tests.  Print the file?
          StringBuilder message = new StringBuilder();
          message.append(
              String.format(
                  "Test suite should have no error tests, but has %d:%n%n",
                  runStatus.errorTestCount));

          String packageString = options.getPackageName();
          String packagePathString = packageString == null ? "" : packageString.replace('.', '/');
          Path srcDir = environment.sourceDir.resolve(packagePathString);
          try (DirectoryStream<Path> testFiles =
              Files.newDirectoryStream(srcDir, errorBasename + "*.java")) {
            for (Path path : testFiles) {
              message.append(FileUtils.readFileToString(path.toFile(), (String) null));
              message.append(lineSep);
            }
          } catch (IOException e) {
            // The user can do nothing about this, and the test failure is more important.
            System.out.println("Ignoring error:");
            e.printStackTrace(System.out);
          }
          fail(message.toString());
        }
        break;
      case DONT_CARE:
        break;
    }
    return errorRunStatus;
  }

  /**
   * Checks that the expected number of regression tests have been generated, and if so runs them,
   * captures and returns the results.
   *
   * @param environment the working environment of the test
   * @param options the Randoop options
   * @param expectedRegression the quantifier for expected regression tests
   * @param runStatus the Randoop run status
   * @param packageName the package name for generated tests
   * @return the {@link TestRunStatus} for the execution of the regression tests, null if there are
   *     none
   */
  private TestRunStatus runRegressionTests(
      SystemTestEnvironment environment,
      RandoopOptions options,
      ExpectedTests expectedRegression,
      RandoopRunStatus runStatus,
      String packageName) {
    TestRunStatus regressionRunStatus = null;
    if (expectedRegression == ExpectedTests.NONE) {
      if (runStatus.regressionTestCount != 0) {
        fail(
            "Test suite should have no regression tests, but has " + runStatus.regressionTestCount);
      }
    } else if (expectedRegression == ExpectedTests.SOME
        || (expectedRegression == ExpectedTests.DONT_CARE && runStatus.regressionTestCount > 0)) {
      assertNotEquals("...has regression tests", 0, runStatus.regressionTestCount);
      String regressionBasename = options.getRegressionBasename();
      try {
        regressionRunStatus = TestRunStatus.runTests(environment, packageName, regressionBasename);
      } catch (IOException e) {
        fail("Exception collecting coverage from regression tests: " + e.getMessage());
      }
      if (regressionRunStatus.processStatus.exitStatus != 0) {
        for (String line : regressionRunStatus.processStatus.outputLines) {
          System.err.println(line);
        }
        System.err.printf("environment = %s%n", environment);
        System.err.printf("options = %s%n", options);
        System.err.printf("expectedRegression = %s%n", expectedRegression);
        System.err.printf("runStatus = %s%n", runStatus);
        System.err.printf("packageName = %s%n", packageName);
        fail("JUnit should exit properly, see diagnostics above");
      }
      if (regressionRunStatus.testsSucceed != regressionRunStatus.testsRun) {
        for (String line : regressionRunStatus.processStatus.outputLines) {
          System.err.println(line);
        }
        fail(
            "All regression tests should pass, but "
                + regressionRunStatus.testsFail
                + " regression tests failed");
      }
    } else if (expectedRegression == ExpectedTests.DONT_CARE
        && runStatus.regressionTestCount == 0) {
      // nothing to do
    } else {
      throw new Error("Unexpected fallthrough");
    }
    return regressionRunStatus;
  }

  /**
   * Runs Randoop using the given test environment and options, printing captured output to standard
   * output. Failure of Randoop may be allowed by passing true for {@code allowRandoopFailure},
   * otherwise, the test will fail.
   *
   * @param environment the working environment for the test
   * @param options the Randoop options
   * @param allowRandoopFailure flag whether to allow Randoop failure
   * @return the captured {@link RandoopRunStatus} from running Randoop
   */
  private RandoopRunStatus generateAndCompile(
      SystemTestEnvironment environment, RandoopOptions options, boolean allowRandoopFailure) {
    RandoopRunStatus runStatus =
        RandoopRunStatus.generateAndCompile(environment, options, allowRandoopFailure);

    if (!allowRandoopFailure) {
      System.out.println("Randoop:");
      boolean prevLineIsBlank = false;
      for (String line : runStatus.processStatus.outputLines) {
        if ((line.isEmpty() && !prevLineIsBlank)
            || (!line.isEmpty() && !line.startsWith("Progress update:"))) {
          System.out.println(line);
        }
        prevLineIsBlank = line.isEmpty();
      }
    }
    return runStatus;
  }

  private ProcessStatus generate(SystemTestEnvironment testEnvironment, RandoopOptions options) {
    ProcessStatus status = RandoopRunStatus.generate(testEnvironment, options);

    System.out.println("Randoop:");
    boolean prevLineIsBlank = false;
    for (String line : status.outputLines) {
      if ((line.isEmpty() && !prevLineIsBlank)
          || (!line.isEmpty() && !line.startsWith("Progress update:"))) {
        System.out.println(line);
      }
      prevLineIsBlank = line.isEmpty();
    }
    return status;
  }
}
