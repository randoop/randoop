package randoop.main;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.checkerframework.checker.mustcall.qual.Owning;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.regex.qual.Regex;
import org.checkerframework.checker.signature.qual.BinaryName;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.checkerframework.checker.signature.qual.InternalForm;
import org.plumelib.options.Option;
import org.plumelib.options.OptionGroup;
import org.plumelib.options.Options;
import org.plumelib.options.Unpublicized;
import org.plumelib.reflection.ReflectionPlume;
import org.plumelib.reflection.Signatures;
import org.plumelib.util.EntryReader;
import org.plumelib.util.EntryReader.CommentFormat;
import org.plumelib.util.EntryReader.EntryFormat;
import org.plumelib.util.FileWriterWithName;
import randoop.Globals;
import randoop.reflection.AccessibilityPredicate;
import randoop.util.Randomness;
import randoop.util.ReflectionExecutor;
import randoop.util.Util;

/** Container for Randoop options. They are stored as static variables, not instance variables. */
@SuppressWarnings("WeakerAccess")
public abstract class GenInputsAbstract extends CommandHandler {

  /**
   * Creates a GenInputsAbstract. Every argument other than {@code command} and {@code options} may
   * be null, which means that the information is undocumented.
   *
   * @param command the name of the command
   * @param pitch the description of the command
   * @param commandGrammar the usage of the command
   * @param where the where
   * @param summary the summary of the command
   * @param notes the notes for the command
   * @param input the input
   * @param output the output
   * @param example the usage example
   * @param options the command line arguments
   */
  @SuppressWarnings("PMD.ExcessiveParameterList")
  protected GenInputsAbstract(
      String command,
      @Nullable String pitch,
      @Nullable String commandGrammar,
      @Nullable String where,
      @Nullable String summary,
      @Nullable List<String> notes,
      @Nullable String input,
      @Nullable String output,
      @Nullable String example,
      Options options) {
    super(command, pitch, commandGrammar, where, summary, notes, input, output, example, options);
  }

  /**
   * Treat every class in the given jar file as a class to test. The jarfile must be on the
   * classpath.
   *
   * <p>See the notes about <a
   * href="https://randoop.github.io/randoop/manual/#specifying-methods">specifying methods that may
   * appear in a test</a>.
   */
  // ///////////////////////////////////////////////////////////////////
  @OptionGroup("Code under test:  which classes and members may be used by a test")
  @Option("A jarfile, all of whose classes should be tested")
  public static List<Path> testjar = new ArrayList<>();

  /**
   * Package to test. All classes on the classpath within the package are classes to test. Does not
   * include classes in sub-packages.
   *
   * <p>The classes in the package are tested in addition to any specified using {@code --testjar},
   * {@code --testclass}, and {@code --classlist}
   */
  @Option("Package whose classes to test. Does not include classes in inner packages")
  public static List<String> test_package = new ArrayList<>();

  /**
   * File that lists classes to test. All of their methods are methods under test.
   *
   * <p>In the file, each class under test is specified by its binary name on a separate line. See
   * an <a href= "https://randoop.github.io/randoop/manual/class_list_example.txt"> example</a>.
   * These classes are tested in addition to any specified using {@code --testjar}, {@code
   * --test-package}, and {@code --testclass}.
   *
   * <p>Using {@code --classlist} is less common than {@code --testjar}. See the notes about <a
   * href="https://randoop.github.io/randoop/manual/#specifying-methods">specifying methods that may
   * appear in a test</a>.
   */
  @Option("File that lists classes under test")
  public static @MonotonicNonNull Path classlist = null;

  /**
   * The fully-qualified raw name of a class to test; for example, {@code
   * --testclass=java.util.TreeSet}. All of its methods are methods under test. This class is tested
   * in addition to any specified using {@code --testjar}, {@code --test-package}, and {@code
   * --classlist}.
   *
   * <p>It is unusual to specify just one or a few classes to test. See the notes about <a
   * href="https://randoop.github.io/randoop/manual/#specifying-methods">specifying methods that may
   * appear in a test</a>.
   */
  @Option("The binary name of a class under test")
  public static List<@BinaryName String> testclass = new ArrayList<>();

  // A relative URL like <a href="#specifying-methods"> works when this
  // Javadoc is pasted into the manual, but not in Javadoc proper.
  /**
   * A file containing a list of methods and constructors to call in tests, each given as a <a
   * href="https://randoop.github.io/randoop/manual/#fully-qualified-signature">fully-qualified
   * signature</a> on a separate line.
   *
   * <p>These methods augment any methods from classes given by the {@code --testjar}, {@code
   * --classlist}, and {@code --testclass} options.
   *
   * <p>See an <a href= "https://randoop.github.io/randoop/manual/method_list_example.txt">example
   * file</a>.
   *
   * <p>Using {@code --methodlist} is less common, and more error-prone, than {@code --testjar},
   * {@code --test-package}, {@code --classlist}, or {@code --testclass}. See the notes about <a
   * href="https://randoop.github.io/randoop/manual/#specifying-methods">specifying methods that may
   * appear in a test</a>.
   */
  @Option("File that lists methods under test")
  public static @MonotonicNonNull Path methodlist = null;

  /**
   * A regex that indicates classes that should not be used in tests, even if included by some other
   * command-line option. The regex is matched against fully-qualified class names. If the regular
   * expression contains anchors "{@code ^}" or "{@code $}", they refer to the beginning and the end
   * of the class name.
   */
  @Option("Do not test classes that match regular expression <string>")
  public static List<Pattern> omit_classes = new ArrayList<>();

  /**
   * A file containing a list of regular expressions that indicate classes not to call in a test.
   * These patterns are used along with those provided with {@code --omit-classes}.
   */
  @Option("File containing regular expressions for classes to omit")
  public static List<Path> omit_classes_file = new ArrayList<>();

  /**
   * A regex that indicates methods that should not be called directly in generated tests. This does
   * not prevent indirect calls to such methods from other, allowed methods; to prevent them, see
   * the <a href="https://randoop.github.io/randoop/manual/index.html#replacecall">{@code
   * replacecall} agent</a>.
   *
   * <p>Suppose that the <a
   * href="https://randoop.github.io/randoop/manual/#fully-qualified-signature">fully-qualified
   * signature</a> of method M matches the regular expression. The signature names the class that
   * declares M, not a class that inherits M. Randoop will not directly call M. Randoop might call a
   * method that overrides M.
   *
   * <p>If Randoop knows about M, then Randoop also will not directly call any method that M
   * overrides, because such a call might dispatch to M at run time. Randoop knows about M if {@code
   * --testjar}, {@code --test-package}, {@code --classlist}, or {@code --testclass} specifies the
   * class that declares M, even if M or that class is not accessible from the tests. Randoop also
   * knows about M if M is accessible from the tests and is listed in the {@code --methodlist} file.
   * A call can still dispatch to any other omitted method. An example is an omitted method of a
   * non-public class that implements an interface under test, if no command-line argument specifies
   * the non-public class. Specifying a class does not specify an inaccessible class that is nested
   * in it. Specifying a class has no effect if the class is excluded by {@code --omit-classes},
   * {@code --omit-classes-file}, or the default list of classes to omit. Another example is an
   * inaccessible method in a module that does not open its package to Randoop, such as a method of a
   * non-public JDK class. A third example is a method that reflection cannot list, because a method
   * of the same class mentions a class that is not on the classpath.
   *
   * <p>If the regular expression contains anchors "{@code ^}" or "{@code $}", they refer to the
   * beginning and the end of the signature string.
   *
   * <p>Methods replaced by the <a
   * href="https://randoop.github.io/randoop/manual/index.html#replacecall">{@code replacecall}
   * agent</a> are also automatically omitted.
   */
  @Option("Do not call methods that match regular expression <string>")
  public static List<Pattern> omit_methods = new ArrayList<>();

  /**
   * A file containing a list of regular expressions that indicate methods that should not be
   * included in generated tests. These patterns are used along with those provided with {@code
   * --omit-methods}, and the default omissions.
   */
  @Option("File containing regular expressions for methods to omit")
  public static @MonotonicNonNull List<Path> omit_methods_file = null;

  /**
   * Include methods that are otherwise omitted by default. Unless you set this to true, every
   * method replaced by the {@code replacecall} agent is treated as if it had been supplied as an
   * argument to {@code --omit-methods}.
   */
  @Unpublicized
  @Option("Don't use the default omit-methods value")
  public static boolean omit_methods_no_defaults = false;

  /** Include classes that are otherwise omitted by default. */
  @Unpublicized
  @Option("Don't use the default omit-classes value")
  public static boolean omit_classes_no_defaults = false;

  /**
   * Include methods that are otherwise omitted by default. Unless you set this to true, every
   * method replaced by the {@code replacecall} agent is treated as if it had been supplied as an
   * argument to {@code --omit-methods}. If you set this to true, then the default omit patterns do
   * not omit a replaced method, even if one matches the method or the method that it overrides.
   * Patterns that you supply via {@code --omit-methods} or {@code --omit-methods-file} still apply.
   */
  @Unpublicized
  @Option("Don't omit methods that are replaced by the replacecall agent")
  public static boolean dont_omit_replaced_methods = false;

  /**
   * A fully-qualified field name of a field to be excluded from test generation. An accessible
   * field is used unless it is omitted by this or the {@code --omit-field-file} option.
   */
  @Option("Omit field from generated tests")
  public static @MonotonicNonNull List<String> omit_field = null;

  /**
   * File that contains fully-qualified field names to be excluded from test generation. An
   * accessible field is used unless it is omitted by this or the {@code --omit-field} option.
   */
  @Option("File containing field names to omit from generated tests")
  public static @MonotonicNonNull Path omit_field_file = null;

  /**
   * File that contains fully-qualified field names to be excluded from test generation. An
   * accessible field is used unless it is omitted by this or the {@code --omit-field} option.
   */
  @Unpublicized
  @Option("File containing field names to omit from generated tests")
  public static @MonotonicNonNull Path omit_field_list = null;

  /**
   * Restrict tests to only call public members of classes.
   *
   * <p>When this is false, the setting of {@code --junit-package-name} and package accessibility is
   * used to determine which members will be used in tests.
   */
  @Option("Only use public members in tests")
  public static boolean only_test_public_members = false;

  /**
   * If true, Randoop prints a warning and continues when a class named via {@code --testclass},
   * {@code --classlist}, or {@code --require-covered-classes} cannot be found or cannot be loaded
   * (for example, because its static initializer throws an exception). If false, Randoop exits with
   * an error in that case.
   *
   * <p>This option does not affect classes found via {@code --testjar} or {@code --test-package}.
   */
  @Option(
      value =
          "Warn about, rather than fail on, user-specified classes that cannot be found or loaded",
      aliases = {"--silently-ignore-bad-class-names"})
  public static boolean ignore_bad_class_names = false;

  /**
   * (For debugging.) If an error or exception is thrown during type instantiation or input
   * selection, this option allows the error to be passed through to {@link
   * GenTests#handle(String[])} where a comprehensive error message is printed.
   */
  @Unpublicized
  @Option("Allow Randoop to fail on any error during test generation")
  public static boolean fail_on_generation_error = false;

  /**
   * Possible behaviors if Randoop generates a flaky test.
   *
   * @see #flaky_test_behavior
   */
  public enum FlakyTestAction {
    /**
     * Randoop halts with a diagnostic message. You can determine the responsible methods, fix or
     * exclude them, and re-run Randoop.
     */
    HALT,
    /**
     * Discard the flaky test. This option should be a last resort. It is inefficient and
     * unproductive for Randoop to produce and discard a lot of flaky tests.
     */
    DISCARD,
    /**
     * Output the flaky test, but with flaky assertions commented out. When the value is {@code
     * OUTPUT}, Randoop also suggests methods under test that might have caused the flakiness. You
     * should <a
     * href="https://randoop.github.io/randoop/manual/index.html#nondeterminism">investigate</a>
     * them, fix or exclude them, then re-run Randoop.
     */
    OUTPUT
  }

  /**
   * What to do if Randoop generates a flaky test. A flaky test is one that behaves differently on
   * different executions.
   *
   * <p>Flaky tests are usually due to calling Randoop on side-effecting or nondeterministic
   * methods, and ultimately, the solution is not to call Randoop on such methods; see section <a
   * href="https://randoop.github.io/randoop/manual/index.html#nondeterminism">Nondeterminism</a> in
   * the Randoop manual.
   */
  @Option("What to do if a flaky test is generated")
  public static FlakyTestAction flaky_test_behavior = FlakyTestAction.OUTPUT;

  /**
   * How many suspected side-effecting or nondeterministic methods (from the program under test) to
   * print.
   */
  @Option("Number of suspected nondeterministic methods to print")
  public static int nondeterministic_methods_to_output = 10;

  /**
   * If true, do not output error-revealing tests. Disables all output when used with {@code
   * --no-regression-tests}. Restricting output can result in long runs if the default values of
   * {@code --generated-limit} and {@code --time-limit} are used.
   */
  // ///////////////////////////////////////////////////////////////////////////
  @OptionGroup("Which tests to output")
  @Option("Whether to output error-revealing tests")
  public static boolean no_error_revealing_tests = false;

  /**
   * If true, do not output regression tests. Disables all output when used with {@code
   * --no-error-revealing-tests}. Restricting output can result in long runs if the default values
   * of {@code --generated-limit} and {@code --time-limit} are used.
   */
  @Option("Whether to output regression tests")
  public static boolean no_regression_tests = false;

  /**
   * If true, include assertions in regression tests. If false, then the regression tests contain no
   * assertions (except that if the test throws an exception, it should continue to throw an
   * exception of the same type). Tests without assertions can be used to exercise the code, but
   * they do not enforce any particular behavior, such as values returned.
   */
  @Option("Whether to include assertions in regression tests")
  public static boolean no_regression_assertions = false;

  /**
   * If true, check that generated sequences can be compiled. If true, the code for each generated
   * sequence is compiled, and the sequence is only kept if the compilation succeeds without error.
   * This check is useful because the assumptions in Randoop generation heuristics are sometimes
   * violated by input methods, and, as a result, a generated test may not compile. This check does
   * increase the runtime by approximately 50%.
   */
  @Option("Whether to check if test sequences are compilable")
  public static boolean check_compilable = true;

  /**
   * Classes that must occur in a test. Randoop will only output tests whose source code has at
   * least one use of a member of a class whose name matches the regular expression.
   */
  @Option("Classes that must occur in a test")
  public static @MonotonicNonNull Pattern require_classname_in_test = null;

  /**
   * File containing binary names of classes that the tests must use, directly or indirectly. This
   * option only works if Randoop is run using the <a
   * href="https://randoop.github.io/randoop/manual/index.html#covered-filter">covered-class
   * javaagent</a> to instrument the classes. A test is output only if it uses at least one of the
   * class names in the file. A test uses a class if it invokes any constructor or method of the
   * class, directly or indirectly (the constructor or method might not appear in the source code of
   * the test). Included classes may be abstract.
   */
  @Option("File containing class names that tests must cover")
  public static @MonotonicNonNull Path require_covered_classes = null;

  /**
   * If true, Randoop outputs both original error-revealing tests and a minimized version. Setting
   * this option may cause long Randoop run times if Randoop outputs and minimizes more than about
   * 100 error-revealing tests; consider using <a
   * href="https://randoop.github.io/randoop/manual/index.html#option:stop-on-error-test">{@code
   * --stop-on-error-test=true}</a>. Also see the <a
   * href="https://randoop.github.io/randoop/manual/index.html#optiongroup:Test-case-minimization">test
   * case minimization options</a>.
   */
  // Omit this to keep the documentation short:
  // Regardless of this option's setting, minimization is enabled when
  // {@code --stop-on-error-test} is set.
  @Option("<boolean> to indicate automatic minimization of error-revealing tests")
  // Defaulting to true sometimes causes unacceptable slowdowns.
  public static boolean minimize_error_test = false;

  /** The possible values for exception behavior types. */
  public enum BehaviorType {
    /** Occurrence of exception reveals an error. */
    ERROR,
    /** Occurrence of exception is expected behavior. */
    EXPECTED,
    /** Occurrence of exception indicates an invalid test. */
    INVALID
  }

  /**
   * If a test throws a checked exception, should it be included in the error-revealing test suite
   * (value: ERROR), regression test suite (value: EXPECTED), or should it be discarded (value:
   * INVALID)?
   */
  // ///////////////////////////////////////////////////////////////////////////
  @OptionGroup("Test classification")
  @Option("Whether checked exception is an ERROR, EXPECTED or INVALID")
  public static BehaviorType checked_exception = BehaviorType.EXPECTED;

  /**
   * If a test throws an unchecked exception other than {@code ConcurrentModificationException},
   * {@code NoClassDefFoundError}, {@code NullPointerException}, {@code OutOfMemoryError}, and
   * {@code StackOverflowError}, should the test be included in the error-revealing test suite
   * (value: ERROR), regression test suite (value: EXPECTED), or should it be discarded (value:
   * INVALID)?
   *
   * <p>The arguments {@code --cm-exception}, {@code --ncdf-exception}, {@code --npe-on-null-input},
   * {@code --npe-on-non-null-input}, {@code --oom-exception}, and {@code --sof-exception} handle
   * special cases of unchecked exceptions.
   */
  @Option("Whether unchecked exception is an ERROR, EXPECTED or INVALID")
  public static BehaviorType unchecked_exception = BehaviorType.EXPECTED;

  /**
   * If a test throws a {@code ConcurrentModificationException} exception, should it be included in
   * the error-revealing test suite (value: ERROR), regression test suite (value: EXPECTED), or
   * should it be discarded (value: INVALID)?
   */
  @Option("Whether ConcurrentModificationException is an ERROR, EXPECTED or INVALID")
  public static BehaviorType cm_exception = BehaviorType.INVALID;

  /**
   * If a test throws a {@code NoClassDefFoundError} exception, should it be included in the
   * error-revealing test suite (value: ERROR), regression test suite (value: EXPECTED), or should
   * it be discarded (value: INVALID)?
   */
  @Option("Whether NoClassDefFoundError is an ERROR, EXPECTED or INVALID")
  public static BehaviorType ncdf_exception = BehaviorType.INVALID;

  /**
   * If a test that passes {@code null} as an argument throws a {@code NullPointerException}, should
   * the test be included in the error-revealing test suite (value: ERROR), regression test suite
   * (value: EXPECTED), or should it be discarded (value: INVALID)?
   */
  @Option("Whether NullPointerException on null inputs is an ERROR, EXPECTED or INVALID")
  public static BehaviorType npe_on_null_input = BehaviorType.EXPECTED;

  /**
   * If a test that never passes {@code null} as an argument throws a {@code NullPointerException},
   * should the test be included in the error-revealing test suite (value: ERROR), regression test
   * suite (value: EXPECTED), or should it be discarded (value: INVALID)?
   */
  @Option("Whether NullPointerException on non-null inputs is an ERROR, EXPECTED or INVALID")
  public static BehaviorType npe_on_non_null_input = BehaviorType.ERROR;

  /**
   * If a test throws an {@code OutOfMemoryError} exception, should it be included in the
   * error-revealing test suite (value: ERROR), regression test suite (value: EXPECTED), or should
   * it be discarded (value: INVALID)?
   */
  @Option("Whether OutOfMemoryError is an ERROR, EXPECTED or INVALID")
  public static BehaviorType oom_exception = BehaviorType.INVALID;

  /**
   * If a test throws a {@code StackOverflowError} exception, should it be included in the
   * error-revealing test suite (value: ERROR), regression test suite (value: EXPECTED), or should
   * it be discarded (value: INVALID)?
   */
  @Option("Whether StackOverflowError is an ERROR, EXPECTED or INVALID")
  public static BehaviorType sof_exception = BehaviorType.INVALID;

  /**
   * Read file of specifications; see manual section <a
   * href="https://randoop.github.io/randoop/manual/index.html#specifying-behavior">"Specifying
   * expected code behavior"</a>.
   */
  // ///////////////////////////////////////////////////////////////////
  @OptionGroup("Specifications for methods/constructors")
  @Option("JSON specifications for methods/constructors")
  public static @MonotonicNonNull List<Path> specifications = null;

  /**
   * Use built-in specifications for JDK classes and for classes that inherit from them, as if they
   * had been supplied using the {@code --specifications} command-line argument.
   */
  @Option("Use specifications for JDK classes to classify behaviors for methods/constructors")
  public static boolean use_jdk_specifications = true;

  /**
   * Make Randoop proceed, instead of failing, if the Java condition text of a specification cannot
   * be compiled.
   */
  @Option("Terminate Randoop if specification condition is uncompilable")
  public static boolean ignore_condition_compilation_error = false;

  /**
   * Make Randoop treat a specification whose execution throws an exception as returning {@code
   * false}. If true, Randoop treats {@code x.f == 22} equivalently to the wordier {@code x != null
   * && x.f == 22}. If false, Randoop halts when a specification throws an exception.
   */
  @Option("Terminate Randoop if specification condition throws an exception")
  public static boolean ignore_condition_exception = false;

  /**
   * If true, don't print diagnostics about specification that throw an exception. Has no effect
   * unless {@code --ignore-condition-exception} is set.
   */
  @Unpublicized
  @Option("Terminate Randoop if specification condition throws an exception")
  public static boolean ignore_condition_exception_quiet = false;

  /**
   * File containing side-effect-free methods (also known as "pure methods"), each given as a <a
   * href="https://randoop.github.io/randoop/manual/#fully-qualified-signature">fully-qualified
   * signature</a> on a separate line. Specifying side-effect-free methods has two benefits: it
   * makes regression tests stronger, and it helps Randoop create smaller tests.
   */
  // ///////////////////////////////////////////////////////////////////
  @OptionGroup("Side-effect-free methods")
  @Option("File containing side-effect-free methods")
  public static @MonotonicNonNull Path side_effect_free_methods = null;

  /**
   * Maximum number of seconds to spend generating tests. Zero means no limit. If nonzero, Randoop
   * is nondeterministic: it may generate different test suites on different runs.
   *
   * <p>This is the overall limit, not the limit per class under test. The default value is too
   * small to be effective for generating tests for an entire project. If you are testing multiple
   * classes, you may wish to multiply the default value by the number of classes under test.
   *
   * <p>Randoop may run for longer than this because of a long-running test. The elapsed time is
   * checked after each test, not during a test's execution.
   */
  // ///////////////////////////////////////////////////////////////////
  @OptionGroup("Limiting test generation")
  @Option("Maximum number of seconds to spend generating tests")
  public static int time_limit = 100;

  /**
   * The default value for the {@code --attempted-limit}, {@code --generated-limit}, and {@code
   * --output-limit} command-line options.
   */
  private static int LIMIT_DEFAULT = 100_000_000;

  /** Maximum number of attempts to generate a test method candidate. */
  @Option("Maximum number of attempts to generate a candidate test")
  public static int attempted_limit = LIMIT_DEFAULT;

  /** Maximum number of test method candidates generated internally. */
  @Option("Maximum number of candidate tests generated")
  public static int generated_limit = LIMIT_DEFAULT;

  /**
   * The maximum number of regression and error-revealing tests to output. If there is no output,
   * this limit has no effect. There is no output when using either {@code --dont-output-tests} or
   * {@code --no-error-revealing-tests} together with {@code --no-regression-tests}.
   *
   * <p>In the current implementation, the number of tests in the output can be substantially
   * smaller than this limit. One reason is that Randoop does not output subsumed tests, which
   * appear as a subsequence of some longer test.
   */
  @Option("Maximum number of tests to output")
  public static int output_limit = LIMIT_DEFAULT;

  /**
   * Wraps the three ways of limiting Randoop test generation.
   *
   * <p>The purpose is to shorten parameter lists and make them easier to read.
   */
  @SuppressWarnings("PMD.DataClass") // a parameter object, whose fields are meant to be public
  public static class Limits {
    /**
     * Maximum time in milliseconds to spend in generation. Must be non-negative. Zero means no
     * limit.
     */
    public int time_limit_millis;

    /** Maximum number of attempts to generate a sequence. Must be non-negative. */
    public int attempted_limit;

    /** Maximum number of sequences to generate. Must be non-negative. */
    public int generated_limit;

    /** Maximum number of sequences to output. Must be non-negative. */
    public int output_limit;

    /** Creates a Limits with the limits given by the command-line options. */
    @SuppressWarnings("PMD.UnnecessaryFullyQualifiedName")
    public Limits() {
      this(
          GenInputsAbstract.time_limit,
          GenInputsAbstract.attempted_limit,
          GenInputsAbstract.generated_limit,
          GenInputsAbstract.output_limit);
    }

    /**
     * @param time_limit maximum time in seconds to spend in generation. Must be non-negative. Zero
     *     means no limit.
     * @param attempted_limit the maximum number of attempts to create a sequence. Must be
     *     non-negative.
     * @param generated_limit the maximum number of sequences to output. Must be non-negative.
     * @param output_limit the maximum number of sequences to generate. Must be non-negative.
     */
    public Limits(int time_limit, int attempted_limit, int generated_limit, int output_limit) {
      this.time_limit_millis = time_limit * 1000;
      this.attempted_limit = attempted_limit;
      this.generated_limit = generated_limit;
      this.output_limit = output_limit;
    }
  }

  /** Do not generate tests with more than this many statements. */
  @Option("Do not generate tests with more than this many statements")
  public static int maxsize = 100;

  /**
   * Stop generation as soon as one error-revealing test has been generated. Implies {@code
   * --minimize-error-test}.
   */
  @Option("Stop after generating any error-revealing test")
  public static boolean stop_on_error_test = false;

  /**
   * The default value for the {@code --null-ratio} command-line argument. Used to test whether the
   * command-line argument was present.
   */
  private static double null_ratio_default = 0.05;

  /**
   * Use null with the given frequency as an argument to method calls.
   *
   * <p>For example, a null ratio of 0.05 directs Randoop to use {@code null} as an input 5 percent
   * of the time when a non-{@code null} value of the appropriate type is available.
   *
   * <p>Unless {@code --forbid-null} is supplied, a {@code null} value will still be used if no
   * other value can be passed as an argument even if {@code --null-ratio=0}.
   *
   * <p>Randoop never uses {@code null} for receiver values.
   */
  // ///////////////////////////////////////////////////////////////////
  @OptionGroup("Values used in tests")
  @Option("Use null as an input with the given frequency")
  public static double null_ratio = 0.05;

  /**
   * Do not use {@code null} as input to methods or constructors, even when no other argument value
   * can be generated.
   *
   * <p>If true, Randoop will not generate a test when unable to find a non-null value of
   * appropriate type as an input. This could result in certain class members being untested.
   */
  @Option("Never use null as input to methods or constructors")
  public static boolean forbid_null = false;

  /**
   * A file containing literal values to be used as inputs to methods under test, or "CLASSES".
   *
   * <p>Literals in these files are used in addition to all other literals in the pool. For the
   * format of this file, see documentation in class {@link randoop.reflection.LiteralFileReader}.
   * The special value "CLASSES" (with no quotes) means to read literals from all classes under
   * test; it may be specified in addition to one or more files.
   */
  @Option("A file containing literal values to be used as inputs to methods under test")
  public static List<String> literals_file = new ArrayList<>();

  /**
   * Where to use literal values as method arguments. Should a literal be used as an argument to any
   * method, or only to methods defined in the class where the literal appears, or only in the
   * package where the literal appears?
   *
   * <p>The literal values might have been obtained from the bytecode and/or from a file provided
   * via the {@code --literals-file} command-line option.
   */
  @Option("How to use literal values: ALL, PACKAGE, CLASS, or NONE")
  public static ClassLiteralsMode literals_level = ClassLiteralsMode.CLASS;

  /**
   * The possible values of the literals_level command-line argument.
   *
   * @see #literals_level
   */
  public enum ClassLiteralsMode {
    /** Do not use literals specified in a literals file. */
    NONE,
    /** A literal for a given class is used as input only to methods of that class. */
    CLASS,
    /** A literal is used as input to methods of any classes in the same package. */
    PACKAGE,
    /** Each literal is used as input to any method under test. */
    ALL
  }

  /** If true, use Literal-TF-IDF for selecting constants as procedure inputs. */
  @Option("Whether to use Literal-TF-IDF for selecting constants as procedure inputs")
  public static boolean literal_tfidf = false;

  /**
   * The probability of using a constant value as an input to a method under test. This option is
   * only used when {@code --literal-tfidf} is set to true.
   */
  @Option("The probability to use Literal-TF-IDF")
  public static double literal_tfidf_probability = 0.01;

  /**
   * If true, include literals from superclasses when computing literal statistics for TF-IDF. When
   * true, a class's literal statistics will include literals from all of its superclasses. This
   * option only applies when {@code --literal-tfidf} is set to true and {@code --literals-level} is
   * set to CLASS.
   */
  @Option(
      "Whether to include literals from superclasses when computing literal statistics for TF-IDF")
  public static boolean include_superclass_literals = false;

  /**
   * Randoop generates new tests by choosing from a set of methods under test. This controls how the
   * next method is chosen, from among all methods under test.
   */
  @Option("How to choose the next method to test")
  public static MethodSelectionMode method_selection = MethodSelectionMode.UNIFORM;

  /** The possible values of the method_selection command-line argument. */
  public enum MethodSelectionMode {
    /** Select methods randomly with uniform probability. */
    UNIFORM,
    /**
     * The "Bloodhound" technique from the GRT paper prioritizes methods with lower branch coverage.
     * It weights each method under test based on the method's branch coverage and the number of
     * times the method is chosen for a new sequence. It requires the Jacoco code coverage tool; run
     * Randoop with {@code -Xbootclasspath/a:/path/to/jacocoagent.jar
     * -javaagent:/path/to/jacocoagent.jar}. Note that the Jacoco coverage tool cannot collect any
     * data from the Java runtime libraries, e.g., {@code java.lang}; thus they are not useful
     * candidates for the Bloodhound technique.
     */
    BLOODHOUND
  }

  /** Print to standard out, method weights and method uncovered ratios. */
  @Unpublicized
  @Option("Output Bloodhound-related information such as method weights and coverage ratios")
  public static boolean bloodhound_logging = false;

  /**
   * Bloodhound can update coverage information at a regular interval that is either based on time
   * or on the number of successful invocations.
   */
  @Unpublicized
  @Option("Specify how Bloodhound decides when to update coverage information")
  public static BloodhoundCoverageUpdateMode bloodhound_update_mode =
      BloodhoundCoverageUpdateMode.TIME;

  /** The possible modes for updating the coverage information that is used by Bloodhound. */
  public enum BloodhoundCoverageUpdateMode {
    /** Update coverage information at some regular interval of time. */
    TIME,
    /** Update coverage information after some number of successful invocations. */
    INVOCATIONS
  }

  // Implementation note: when checking whether a String S exceeds the given
  // maxlength, we test if StringsPlume.escapeJava(S), because this is
  // the length of the string that will actually be printed out as code.
  /**
   * Maximum length of strings in generated tests, including in assertions. Strings longer than 65KB
   * (or about 10,000 characters) may be rejected by the Java compiler, according to the Java
   * Virtual Machine specification.
   */
  @Option("Maximum length of Strings in generated tests")
  public static int string_maxlen = 1000;

  // This enables Randoop's "demand-driven" strategy.
  /**
   * Constructs missing method inputs on demand.
   *
   * <p>Normally, Randoop selects method inputs from values already present in the sequence
   * collection. Thus, Randoop cannot test a method until the required input types have themselves
   * been generated. If no method in the software under test (SUT) returns the required type, then
   * Randoop can never generate or select objects of that type. With this option enabled, Randoop
   * attempts to generate instances of types it cannot construct normally.
   *
   * <p>Enabling this option may violate the guarantee that Randoop's tests only use classes that
   * the user specified. Any violation of this guarantee will be reported as part of the console
   * output.
   */
  @Option("Call non-SUT methods if needed to create method inputs for SUT methods")
  public static boolean call_non_sut_methods = false;

  /**
   * Log information about the classes used and the uninstantiable types encountered when creating
   * values by calling non-SUT methods.
   */
  @Option("Log information about demand-driven input creation")
  public static @MonotonicNonNull FileWriterWithName call_non_sut_methods_log = null;

  /**
   * The "GRT Impurity" technique from the GRT paper modifies the inputs of methods used in tests.
   * When GRT Fuzzing is enabled, Randoop will fuzz primitive/String values. (Randoop by default
   * starts with a small fixed set of primitive/String inputs to use as arguments to methods.)
   *
   * <p>Non-primitive input fuzzing will be added in the future.
   */
  @Unpublicized
  @Option("Fuzz the inputs of methods used in tests")
  public static boolean grt_fuzzing = false;

  /**
   * The standard deviation parameter for the Gaussian distribution used to fuzz the primitive
   * number inputs used in tests. Only used when {@code --grt-fuzzing} is set to true.
   */
  @Unpublicized
  @Option("Standard deviation for the Gaussian distribution used by GRT Impurity to fuzz numbers")
  public static double grt_fuzzing_stddev = 30.0;

  /**
   * If this is false, then each variable in a test is declared according to the compile-time type
   * of the expression being assigned to it. If this is true, then the variable is declared
   * according to the run-time type of the expression's value.
   */
  @Option("Declare variables with the exact types obtained at run time")
  public static boolean cast_to_run_time_type = false;

  /**
   * Try to reuse values from a sequence with the given frequency. If an alias ratio is given, it
   * should be between 0 and 1.
   *
   * <p>A ratio of 0 results in tests where each value created within a test input is typically used
   * at most once as an argument in a method call. A ratio of 1 tries to maximize the number of
   * times values are used as inputs to parameters within a test.
   */
  // ///////////////////////////////////////////////////////////////////
  @OptionGroup("Varying the nature of generated tests")
  @Option("Reuse values with the given frequency")
  public static double alias_ratio = 0;

  /** How to select inputs: the random choice strategy. */
  public enum InputSelectionMode {
    /** Favor sequences with lower number of method calls and cumulative execution time. */
    ORIENTEERING,
    /** Favor shorter sequences. This makes Randoop produce smaller JUnit tests. */
    SMALL_TESTS,
    /** Select sequences uniformly at random. */
    UNIFORM,
  }

  /**
   * Randoop generates new tests by combining old previously-generated tests. This controls how the
   * old tests are chosen, from among all existing tests.
   */
  @Option("How to choose tests for Randoop to extend")
  public static InputSelectionMode input_selection = InputSelectionMode.UNIFORM;

  /**
   * Clear the component set each time this many generated sequences have been added to it since it
   * was last cleared. Seed sequences are not counted.
   *
   * <p>Randoop stores previously-generated tests in a "component" set, and uses them to generate
   * new tests. Setting this variable to a small number can sometimes result in a greater variety of
   * tests generated during a single run.
   *
   * <p>Must be positive.
   */
  @Option("Clear the component set after this many sequences are added to it")
  public static int clear = 100_000_000;

  /**
   * Clear the component set each time Randoop uses this much memory.
   *
   * <p>Setting this variable to a smaller number may prevent an out-of-memory exception or a run
   * that is slow due to thrashing and garbage collection.
   *
   * <p>Must be positive.
   */
  @Option("Clear the component set when Randoop uses this much memory")
  public static long clear_memory = 4_000_000_000L; // default: 4G

  /**
   * Maximum number of tests to write to each JUnit file.
   *
   * <p>Must be positive.
   */
  // ///////////////////////////////////////////////////////////////////
  @OptionGroup("Outputting the JUnit tests")
  @Option("Maximum number of tests to write to each JUnit file")
  public static int testsperfile = 500;

  /** Base name (no ".java" suffix) of the JUnit file containing error-revealing tests */
  @Option("Base name of the JUnit file(s) containing error-revealing tests")
  public static String error_test_basename = "ErrorTest";

  /**
   * Class name for the JUnit regression tests. Equivalently, the base name (no ".java" suffix) of
   * the JUnit file containing regression tests
   */
  @Option("Class name for the JUnit regression tests")
  public static String regression_test_basename = "RegressionTest";

  /**
   * Name of the package for the generated JUnit files. Enables testing non-public members. Tests
   * can be restricted to public members only by also using the option {@code
   * --only-test-public-members}.
   */
  @Option("Name of the package for the generated JUnit files (optional)")
  public static @MonotonicNonNull String junit_package_name = null;

  /**
   * Name of file containing code text to be added to the <a
   * href="https://junit.org/junit4/javadoc/4.12/org/junit/Before.html">{@code @Before}</a>-annotated
   * method of each generated test class. Code is uninterpreted, and, so, is not run during
   * generation. Intended for use when run-time behavior of classes under test requires setup
   * behavior that is not needed for execution by reflection. (The annotation {@code @Before} is
   * JUnit 4, and {@code @BeforeEach} is JUnit 5.)
   *
   * <p>The classpath must contain the class file of each class that the code uses; Randoop ignores
   * source files.
   */
  @Option("Filename for code to include in Before-annotated method of test classes")
  public static @MonotonicNonNull String junit_before_each = null;

  /**
   * Name of file containing code text to be added to the <a
   * href="https://junit.org/junit4/javadoc/4.12/org/junit/After.html">{@code @After} </a>-annotated
   * method of each generated test class. Intended for use when run-time behavior of classes under
   * test requires tear-down behavior that is not needed for execution by reflection. Code is
   * uninterpreted, and, so, is not run during generation. (The annotation {@code @After} is JUnit
   * 4, and {@code @AfterEach} is JUnit 5.)
   *
   * <p>The classpath must contain the class file of each class that the code uses; Randoop ignores
   * source files.
   */
  @Option("Filename for code to include in After-annotated method of test classes")
  public static @MonotonicNonNull String junit_after_each = null;

  /**
   * Name of file containing code text to be added to the <a
   * href="https://junit.org/junit4/javadoc/4.12/org/junit/BeforeClass.html">{@code @BeforeClass}</a>-annotated
   * method of each generated test class. Intended for use when run-time behavior of classes under
   * test requires setup behavior that is not needed for execution by reflection. Code is
   * uninterpreted, and, so, is not run during generation. (The annotation {@code @BeforeClass} is
   * JUnit 4, and {@code @BeforeAll} is JUnit 5.)
   *
   * <p>The classpath must contain the class file of each class that the code uses; Randoop ignores
   * source files.
   */
  @Option("Filename for code to include in BeforeClass-annotated method of test classes")
  public static @MonotonicNonNull String junit_before_all = null;

  /**
   * Name of file containing code text to be added to the <a
   * href="https://junit.org/junit4/javadoc/4.12/org/junit/AfterClass.html">{@code @AfterClass}</a>-annotated
   * method of each generated test class. Intended for use when run-time behavior of classes under
   * test requires tear-down behavior that is not needed for execution by reflection. Code is
   * uninterpreted, and, so, is not run during generation. (The annotation {@code @AfterClass} is
   * JUnit 4, and {@code @AfterAll} is JUnit 5.)
   *
   * <p>The classpath must contain the class file of each class that the code uses; Randoop ignores
   * source files.
   */
  @Option("Filename for code to include in AfterClass-annotated method of test classes")
  public static @MonotonicNonNull String junit_after_all = null;

  /** Name of the directory in which JUnit files should be written. */
  @Option("Name of the directory to which JUnit files should be written")
  public static @MonotonicNonNull String junit_output_dir = null;

  /**
   * Run test generation without output. May be desirable when running with a visitor.
   *
   * <p>NOTE: Because there is no output, the value of {@code --output-limit} will never be met, so
   * be sure to set {@code --generated-limit} or {@code --time-limit} to a reasonable value when
   * using this option.
   */
  @Option("Run Randoop but do not output JUnit tests")
  public static boolean dont_output_tests = false;

  /**
   * If true, use JUnit's standard reflective mechanisms for invoking tests. JUnit's reflective
   * invocations can interfere with code instrumentation, such as by the DynComp tool. If that is a
   * problem, then set this to false and Randoop will output tests that use direct method calls
   * instead of reflection. The tests will include a {@code main} method and will execute methods
   * and assertions, but won't be JUnit suites.
   */
  @Option("If true, use JUnit's reflective invocation; if false, use direct method calls")
  public static boolean junit_reflection_allowed = true;

  /** System properties that Randoop will set similarly to {@code java -D}, of the form "x=y". */
  // ///////////////////////////////////////////////////////////////////
  @OptionGroup("Runtime environment")
  // This list enables Randoop to pass these properties to other JVMs, which would not be easy if
  // the
  // user ran Randoop using `java -D`.  (But, Randoop does not seem to do so!  It was removed.)
  @Option("-D Specify system properties to be set; similar to {@code java -Dx=y}.")
  public static List<String> system_props = new ArrayList<>();

  /**
   * How much memory Randoop should use when starting new JVMs. This only affects new JVMs; you
   * still need to supply {@code -Xmx...} when starting Randoop itself.
   */
  @Option("Maximum memory for JVM; will be passed with {@code -Xmx}.")
  // CircleCI runs out of memory during test generation if 2500m.
  public static String jvm_max_memory = "3000m";

  /**
   * If true, Randoop captures everything written to standard output and standard error while
   * executing each statement, and stores it in the statement's {@link randoop.ExecutionOutcome}.
   */
  @Unpublicized
  @Option("Store all output to stdout and stderr in the ExecutionOutcome.")
  public static boolean capture_output = false;

  /**
   * The random seed to use in the generation process. You do not need to provide this option to
   * make Randoop deterministic, because Randoop is deterministic by default. It is recommended to
   * run Randoop multiple times with a different random seed, in order to produce multiple different
   * test suites.
   */
  // ///////////////////////////////////////////////////////////////////
  @OptionGroup("Controlling randomness")
  @Option("The random seed to use in the generation process")
  public static int randomseed = (int) Randomness.DEFAULT_SEED;

  // Currently, Randoop is deterministic, and there isn't a way to make Randoop not pay the costs of
  // (for example) LinkedHashMaps instead of HashMaps.  The only effect of this command-line
  // argument is to forbid certain other command-line arguments that would themselves introduce
  // nondeterminism.
  /**
   * By default, Randoop is deterministic: running Randoop twice with the same arguments will
   * produce the same test suite, so long as the program under test is deterministic. (To produce
   * multiple different test suites, use the {@code --randomseed} command-line option.) However,
   * there are command-line arguments that make Randoop non-deterministic. Passing {@code
   * --deterministic} makes Randoop fail if one of the non-deterministic command-line arguments is
   * also passed; that is, passing {@code --deterministic} is a way to ensure you are not invoking
   * Randoop in a way that may lead to non-deterministic output. The {@code --deterministic} command
   * line argument doesn't itself do anything except check other command-line arguments.
   */
  @Option("If true, Randoop is deterministic")
  public static boolean deterministic = false;

  /** Run noisily: display information such as progress updates. */
  // /////////////////////////////////////////////////////////////////
  @OptionGroup("Logging, notifications, and troubleshooting Randoop")
  @Option("Run noisily: display information such as progress updates.")
  public static boolean progressdisplay = true;

  /** Default value for progressintervalmillis; helps to see if user has set it. */
  public static long PROGRESSINTERVALMILLIS_DEFAULT = 60_000;

  /** Display a progress message every &lt;int&gt; milliseconds; -1 means no display. */
  @Option("Display progress message every <int> milliseconds; -1 means no display.")
  public static long progressintervalmillis = PROGRESSINTERVALMILLIS_DEFAULT;

  /** Display a progress message every &lt;int&gt; attempts to create a test; -1 means none. */
  @Option("Display progress message every <int> attempts to create a test; -1 means none")
  public static long progressintervalsteps = 1000;

  /** Perform expensive internal checks (for Randoop debugging). */
  @Option("Perform expensive internal checks (for Randoop debugging)")
  public static boolean debug_checks = false;

  /** Turns on all the logs. */
  @Option("Turn on all the logs")
  public static boolean all_logs = false;

  /**
   * A file to which to log lots of information. If not specified, no logging is done. Enabling the
   * logs slows down Randoop.
   */
  @SuppressWarnings("PMD.ModifierOrder") // `@Owning` isn't a type annotation, but should be.
  @Option("<filename> Log lots of information to this file")
  public static @Owning @MonotonicNonNull FileWriterWithName log = null;

  /**
   * A file to which to log selections; helps find sources of non-determinism (randomness). If not
   * specified, no logging is done.
   */
  @SuppressWarnings("PMD.ModifierOrder") // `@Owning` isn't a type annotation, but should be.
  @Option("<filename> Log each random selection to this file")
  public static @Owning @MonotonicNonNull FileWriterWithName selection_log = null;

  /** A file to which to write operation usage, when Randoop exits. */
  @Option("<filename> Write operation usage counts to this file")
  public static @MonotonicNonNull FileWriterWithName operation_history_log = null;

  /**
   * True if Randoop should print generated tests that do not compile, which indicate Randoop bugs.
   */
  @Option("Display source if a generated test contains a compilation error.")
  public static boolean print_non_compiling_file = false;

  /**
   * Create sequences but never execute them. Used to test performance of Randoop's sequence
   * generation code.
   */
  @Unpublicized
  @Option("Create sequences but never execute them")
  public static boolean dontexecute = false;

  /** Install the given runtime visitor. See class randoop.ExecutionVisitor. */
  // ///////////////////////////////////////////////////////////////////
  @OptionGroup("Advanced extension points")
  @Option("Install the given runtime visitor")
  public static List<@ClassGetName String> visitor = new ArrayList<>();

  /**
   * If true, then with probability 0.1, after extending a sequence with an operation (such as a
   * method call, constructor call, or field access), Randoop repeats that operation a random number
   * of times (fewer than 100).
   */
  // ///////////////////////////////////////////////////////////////////
  // This is only here to keep the ICSE07ContainersTest working.
  // TODO: Decide whether to keep the heuristic in ForwardGenerator that uses this.
  @OptionGroup(value = "Pacheco thesis", unpublicized = true)
  @Unpublicized
  @Option("Use heuristic that may randomly repeat an operation several times")
  public static boolean repeat_heuristic = false;

  /** Check that the options given satisfy any specified constraints, and fail if they do not. */
  public void checkOptionsValid() {

    if (alias_ratio < 0 || alias_ratio > 1) {
      throw new RandoopUsageError("--alias-ratio must be between 0 and 1, inclusive.");
    }

    if (null_ratio < 0 || null_ratio > 1) {
      throw new RandoopUsageError("--null-ratio must be between 0 and 1, inclusive.");
    }
    if (forbid_null) {
      if (null_ratio != 0 && null_ratio != null_ratio_default) {
        throw new RandoopUsageError("Both --forbid-null and --null-ratio were provided");
      } else {
        null_ratio = 0;
      }
    }

    if (maxsize <= 0) {
      throw new RandoopUsageError(
          "Maximum sequence size --maxsize must be greater than zero but was " + maxsize);
    }

    if (clear <= 0) {
      throw new RandoopUsageError("--clear must be greater than zero but was " + clear);
    }

    if (clear_memory <= 0) {
      throw new RandoopUsageError(
          "--clear-memory must be greater than zero but was " + clear_memory);
    }

    if (testsperfile <= 0) {
      throw new RandoopUsageError(
          "--testsperfile must be greater than zero but was " + testsperfile);
    }

    if (!literals_file.isEmpty() && literals_level == ClassLiteralsMode.NONE) {
      throw new RandoopUsageError(
          "Invalid parameter combination:"
              + " specified a class literal file and --literals-level=NONE");
    }

    if (literal_tfidf && literals_level == ClassLiteralsMode.NONE) {
      throw new RandoopUsageError(
          "Invalid parameter combination:"
              + " specified --literal-tfidf and --literals-level=NONE");
    }

    if (include_superclass_literals && !literal_tfidf) {
      throw new RandoopUsageError(
          "Invalid parameter combination:"
              + " --include-superclass-literals requires --literal-tfidf to be enabled");
    }

    if (include_superclass_literals && literals_level != ClassLiteralsMode.CLASS) {
      throw new RandoopUsageError(
          "Invalid parameter combination:"
              + " --include-superclass-literals only works with --literals-level=CLASS");
    }

    // Allow edge probabilities 0 and 1 for determinism and consistency with
    // Randomness.weightedCoinFlip(), which accepts values in [0, 1].
    if (literal_tfidf_probability < 0 || literal_tfidf_probability > 1) {
      throw new RandoopUsageError(
          "Probability --literal-tfidf-probability="
              + literal_tfidf_probability
              + " must be in [0, 1]");
    }

    if (deterministic && ReflectionExecutor.usethreads) {
      throw new RandoopUsageError(
          "Invalid parameter combination: --deterministic with --usethreads");
    }

    if (deterministic && time_limit != 0) {
      throw new RandoopUsageError(
          "Invalid parameter combination: --deterministic without --time-limit=0");
    }

    if (deterministic && progressintervalmillis != -1) {
      if (progressintervalmillis == PROGRESSINTERVALMILLIS_DEFAULT) {
        // User didn't supply --progressintervalmillis_default; set it to -1 to suppress output
        progressintervalmillis = -1;
      } else {
        throw new RandoopUsageError(
            "Invalid parameter combination: --deterministic with --progressintervalmillis");
      }
    }

    if (deterministic && input_selection == InputSelectionMode.ORIENTEERING) {
      throw new RandoopUsageError(
          "Invalid parameter combination: --deterministic with --input-selection==orienteering");
    }

    if (deterministic
        && method_selection == MethodSelectionMode.BLOODHOUND
        && bloodhound_update_mode == BloodhoundCoverageUpdateMode.TIME) {
      throw new RandoopUsageError(
          "Invalid parameter combination: --deterministic with --bloodhound-update-mode=time");
    }

    if (ReflectionExecutor.call_timeout_millis != ReflectionExecutor.CALL_TIMEOUT_MILLIS_DEFAULT
        && !ReflectionExecutor.usethreads) {
      throw new RandoopUsageError(
          "Invalid parameter combination: --call-timeout-millis without --usethreads");
    }

    if (ReflectionExecutor.timed_out_tests != null && !ReflectionExecutor.usethreads) {
      throw new RandoopUsageError(
          "Invalid parameter combination: --timed-out-tests without --usethreads");
    }

    if (time_limit == 0
        && attempted_limit >= LIMIT_DEFAULT
        && generated_limit >= LIMIT_DEFAULT
        && output_limit >= LIMIT_DEFAULT) {
      throw new RandoopUsageError(
          String.format(
              "Unlikely parameter combination: --time-limit=0 and high other limits:%n"
                  + " --attempted-limit=%s --generated-limit=%s --output-limit=%s",
              attempted_limit, generated_limit, output_limit));
    }

    if (testclass.isEmpty()
        && testjar.isEmpty()
        && classlist == null
        && methodlist == null
        && test_package.isEmpty()) {
      throw new RandoopUsageError(
          "You must specify some classes or methods to test."
              + Globals.lineSep
              + "Use --testjar, --test-package, --classlist, --testclass, or --methodlist.");
    }

    validateClassName(regression_test_basename, "regression-test-basename");
  }

  /**
   * Validates an argument that should be a class name. Throws RandoopUsageError if it is not valid.
   *
   * @param className an argument that should be a class name
   * @param commandLineOption the command line option name, without leading "--"
   */
  /*package*/ static void validateClassName(String className, String commandLineOption) {
    if (className.isEmpty()) {
      throw new RandoopUsageError(
          "Do not provide the empty string as the argument to --" + commandLineOption + ".");
    }
    if (className.indexOf('.') == -1 && !Character.isUpperCase(className.charAt(0))) {
      throw new RandoopUsageError(
          String.format(
              "Java classnames start with an uppercase letter. You provided --%s=%s",
              commandLineOption, className));
    }

    if (className.charAt(0) == '[' || !Signatures.isClassGetName(className)) {
      throw new RandoopUsageError(
          String.format(
              "Invalid Java classname. You provided --%s=%s", commandLineOption, className));
    }
  }

  /**
   * Returns true if the class should be omitted, according to the {@link #omit_classes} field.
   *
   * @param classname a class name
   * @return true if the class should be omitted
   */
  private static boolean shouldOmitClass(String classname) {
    for (Pattern p : omit_classes) {
      if (p.matcher(classname).find()) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the names of the classes under test, as provided with the {@code --classlist}, {@code
   * --testjar}, {@code --test-package}, and {@code --testclass} command-line arguments.
   *
   * @param accessibility the accessibility predicate
   * @param inaccessibleClassnames the set to which to add the name of each non-accessible class
   *     that is provided via {@code --testjar} or {@code --test-package}; is side-effected
   * @return the names of the accessible classes provided via {@code --testjar} or {@code
   *     --test-package}, and of all the classes provided via {@code --classlist} or {@code
   *     --testclass}
   * @throws RandoopClassNameError if a class named by an argument cannot be loaded
   */
  public static Set<@ClassGetName String> getClassnamesFromArgs(
      AccessibilityPredicate accessibility, Set<@ClassGetName String> inaccessibleClassnames)
      throws RandoopClassNameError {
    Set<@ClassGetName String> classnames = getClassNamesFromFile(classlist);
    for (Path jarFile : testjar) {
      classnames.addAll(getClassnamesFromJarFile(jarFile, accessibility, inaccessibleClassnames));
    }
    for (String packageName : test_package) {
      classnames.addAll(
          getClassnamesFromPackage(packageName, accessibility, inaccessibleClassnames));
    }
    for (String classname : testclass) {
      if (!Signatures.isClassGetName(classname)) {
        throw new RandoopUsageError(
            "Illegal argument --testclass=" + classname + ", should be a class name");
      }
      classnames.add(classname);
    }

    // This does not exclude explicitly-specified methods.  In other words, if the user specified a
    // method explicitly, this does not exclude it even if it is in an excluded class.
    for (Iterator<String> itor = classnames.iterator(); itor.hasNext(); ) {
      String classname = itor.next();
      if (shouldOmitClass(classname)) {
        itor.remove();
      }
    }
    inaccessibleClassnames.removeIf(GenInputsAbstract::shouldOmitClass);

    return classnames;
  }

  /**
   * Returns the names of the accessible classes in a jar file. Ignores classes that cannot be
   * loaded.
   *
   * @param jarFile the jar file from which to read classes
   * @param accessibility the accessibility predicate
   * @param inaccessibleClassnames the set to which to add the name of each non-accessible class; is
   *     side-effected
   * @return the names of the accessible classes in the jar file
   */
  public static Set<@ClassGetName String> getClassnamesFromJarFile(
      Path jarFile,
      AccessibilityPredicate accessibility,
      Set<@ClassGetName String> inaccessibleClassnames) {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jarFile))) {
      Set<@ClassGetName String> classNames = new TreeSet<>();
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (!entry.isDirectory() && entry.getName().endsWith(".class")) {
          // This ZipEntry represents a class. Now, what class does it represent?
          String classFileName = entry.getName();
          @SuppressWarnings("signature") // string manipulation: convert filename to class name
          @InternalForm String ifClassName =
              classFileName.substring(0, classFileName.length() - ".class".length());
          @ClassGetName String className = Signatures.internalFormToClassGetName(ifClassName);
          if (shouldOmitClass(className)) {
            continue;
          }
          Class<?> c;
          try {
            c = Class.forName(className);
          } catch (ClassNotFoundException e) { // NoClassDefFoundError is caught below
            throw new RandoopUsageError(
                String.format(
                    "%s was read from %s but was not found on classpath."
                        + "  Ensure that %s is on the classpath.  Classpath:%n%s",
                    className, jarFile, jarFile, ReflectionPlume.classpathToString()),
                e);
          } catch (ExceptionInInitializerError e) {
            // There was a problem with initializing the class (= setting static fields).
            System.out.printf(
                "Ignoring %s which was read from %s but could not be initialized: %s%n",
                className, jarFile, e);
            continue;
          } catch (NoClassDefFoundError e) {
            String eMsg = e.getMessage();
            if (eMsg.startsWith("Could not initialize class ")) {
              if (eMsg.endsWith(": " + className)) {
                System.out.printf(
                    "Ignoring %s which was read from %s but could not be initialized: %s%n",
                    className, jarFile, e);
                continue;
              } else {
                System.out.printf(
                    "Ignoring %s which was read from %s but a class could not be initialized: %s%n",
                    className, jarFile, e);
                continue;
              }
            }
            if (className.equals(e.getMessage())) {
              System.out.printf(
                  "Ignoring %s which was read from %s but could not be loaded: %s%n",
                  className, jarFile, e);
              continue;
            } else {
              System.out.printf(
                  "Ignoring %s which was read from %s but a class could not be loaded: %s%n",
                  className, jarFile, e);
              continue;
            }
          } catch (Error e) {
            // One example is: "java.lang.Error: FileMonitor not implemented for Linux".
            // Another is an UnsatisfiedLinkError, which happens when a class's native library is
            // unavailable, as for some classes in java.awt.* on a headless JDK.
            System.out.printf(
                "Ignoring %s which was read from %s but could not be loaded: %s%n",
                className, jarFile, e);
            continue;
          }
          (accessibility.isAccessible(c) ? classNames : inaccessibleClassnames).add(className);
        }
      }
      return classNames;
    } catch (IOException e) {
      String message =
          String.format(
              "Error while reading jar file %s: %s%n",
              Util.pathAndAbsolute(jarFile), e.getMessage());
      throw new RandoopUsageError(message, e);
    }
  }

  /**
   * Returns the accessible classes from the classpath that are in the given package. Does not
   * include classes in sub-packages. Ignores classes that cannot be initialized.
   *
   * @param packageName a package name; can be the empty string
   * @param accessibility the accessibility predicate
   * @param inaccessibleClassnames the set to which to add the name of each non-accessible class; is
   *     side-effected
   * @return accessible classes in package {@code packageName}
   * @throws RandoopClassNameError if a class in the package cannot be loaded
   */
  private static List<@ClassGetName String> getClassnamesFromPackage(
      String packageName,
      AccessibilityPredicate accessibility,
      Set<@ClassGetName String> inaccessibleClassnames)
      throws RandoopClassNameError {
    List<@ClassGetName String> classnames = new ArrayList<>();

    for (String path : Globals.getClassPath().split(File.pathSeparator)) {
      File location = new File(path);
      if (location.isFile() && location.getName().endsWith(".jar")) {
        classnames.addAll(
            getClassesWithPackageFromJar(
                location, packageName, accessibility, inaccessibleClassnames));
      } else if (location.isDirectory()) {
        classnames.addAll(
            getClassesWithPackageFromDirectory(
                location, packageName, accessibility, inaccessibleClassnames));
      }
    }

    return classnames;
  }

  /**
   * Given a directory on the CLASSPATH, returns the accessible classes in the given package. These
   * classes are found in a subdirectory of the given directory, whose name depends on the given
   * package. Ignores classes that cannot be initialized.
   *
   * @param directory a directory on the CLASSPATH
   * @param packageName a package name
   * @param accessibility the accessibility predicate
   * @param inaccessibleClassnames the set to which to add the name of each non-accessible class; is
   *     side-effected
   * @return accessible classes with the given package
   * @throws RandoopClassNameError if a class in the directory cannot be loaded
   */
  private static List<@ClassGetName String> getClassesWithPackageFromDirectory(
      File directory,
      String packageName,
      AccessibilityPredicate accessibility,
      Set<@ClassGetName String> inaccessibleClassnames)
      throws RandoopClassNameError {
    String packageNameAsFile = packageName.replace(".", File.separator);
    // This directory contains the .class files.
    File packageDirectory = directory.toPath().resolve(packageNameAsFile).toFile();
    if (packageDirectory.exists() && packageDirectory.isDirectory()) {
      File[] files = packageDirectory.listFiles(f -> f.isFile() && f.getName().endsWith(".class"));
      List<@ClassGetName String> classnames = new ArrayList<>(files.length);
      for (File file : files) {

        String relativePath = directory.toPath().relativize(file.toPath()).toString();
        String classname = Signatures.classfilenameToBinaryName(relativePath);
        try {
          Class<?> classFromPackage = initializeClass(classname, directory);
          if (classFromPackage != null) {
            (accessibility.isAccessible(classFromPackage) ? classnames : inaccessibleClassnames)
                .add(classname);
          }
        } catch (ClassNotFoundException | NoClassDefFoundError e) {
          throw new RandoopClassNameError(
              classname,
              String.format("Cannot load class found in directory %s", directory.getAbsolutePath()),
              e);
        }
      }
      return classnames;
    }
    return new ArrayList<>(0);
  }

  /**
   * Returns the accessible classes with the given package in the given jar file. Ignores classes
   * that cannot be initialized.
   *
   * @param jarFile a jar file containing classes
   * @param packageName a package name
   * @param accessibility the accessibility predicate
   * @param inaccessibleClassnames the set to which to add the name of each non-accessible class; is
   *     side-effected
   * @return accessible classes in package {@code packageName} in the given jar file
   * @throws RandoopClassNameError if a class in the jar file cannot be loaded
   */
  private static List<@ClassGetName String> getClassesWithPackageFromJar(
      File jarFile,
      String packageName,
      AccessibilityPredicate accessibility,
      Set<@ClassGetName String> inaccessibleClassnames)
      throws RandoopClassNameError {
    List<@ClassGetName String> classnames = new ArrayList<>();
    String classname = ""; // Declared here to be able to use variable in catch block
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jarFile.toPath()))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (!entry.isDirectory() && entry.getName().endsWith(".class")) {
          classname =
              Signatures.binaryNameToClassGetName(
                  Signatures.classfilenameToBinaryName(entry.getName()));
          int lastDotPos = classname.lastIndexOf('.');
          String classPackageName = lastDotPos == -1 ? "" : classname.substring(0, lastDotPos);
          if (classPackageName.equals(packageName)) {
            Class<?> classFromPackage = initializeClass(classname, jarFile);
            if (classFromPackage != null) {
              (accessibility.isAccessible(classFromPackage) ? classnames : inaccessibleClassnames)
                  .add(classname);
            }
          }
        }
      }
    } catch (FileNotFoundException e) {
      throw new RandoopUsageError(
          String.format(
              "Cannot find .jar file %s specified in classpath: %s",
              jarFile.getAbsolutePath(), Globals.getClassPath()),
          e);
    } catch (IOException e) {
      throw new RandoopUsageError(
          String.format("Cannot read .jar file %s", Util.fileAndAbsolute(jarFile)), e);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      throw new RandoopClassNameError(
          classname, String.format("Cannot load class found in %s", jarFile.getAbsolutePath()), e);
    }
    return classnames;
  }

  /**
   * Loads and initializes a class. If the class cannot be initialized, prints a message and returns
   * null.
   *
   * @param classname the name of a class
   * @param location the directory or jar file that contains the class; used for diagnostics
   * @return the class named {@code classname}, or null if its static initializer throws an
   *     exception or error
   * @throws ClassNotFoundException if the class is not on the classpath
   * @throws NoClassDefFoundError if the class refers to a class that is not on the classpath
   */
  private static @Nullable Class<?> initializeClass(@ClassGetName String classname, File location)
      throws ClassNotFoundException {
    try {
      return Class.forName(classname);
    } catch (NoClassDefFoundError e) {
      String message = e.getMessage();
      if (message == null || !message.startsWith("Could not initialize class ")) {
        throw e;
      }
      // An earlier attempt to initialize the class, or a class that its static initializer uses,
      // failed.
      printCannotInitialize(classname, location, e);
      return null;
    } catch (Error e) {
      // One example is an ExceptionInInitializerError.  Another is an UnsatisfiedLinkError, which
      // happens when a class's native library is unavailable.
      printCannotInitialize(classname, location, e);
      return null;
    }
  }

  /**
   * Prints a message saying that Randoop ignores a class because it cannot be initialized.
   *
   * @param classname the name of the class
   * @param location the directory or jar file that contains the class
   * @param e the error that initializing the class threw
   */
  private static void printCannotInitialize(String classname, File location, Error e) {
    System.out.printf(
        "Ignoring %s which was read from %s but could not be initialized: %s%n",
        classname, location, e);
  }

  /**
   * Returns the class names listed in the file.
   *
   * @param file the file containing the class names, or null
   * @return the class names in the file, or an empty set if {@code file} is null
   */
  public static Set<@ClassGetName String> getClassNamesFromFile(@Nullable Path file) {
    Set<@ClassGetName String> result = new LinkedHashSet<>();
    for (String line : getStringSetFromFile(file, "class names")) {
      if (!Signatures.isClassGetName(line)) {
        throw new RandoopUsageError(
            "Illegal value \""
                + line
                + "\" in "
                + file
                + ", should be a class name in the format of Class.GetName()");
      }

      result.add(line);
    }
    return result;
  }

  /**
   * Returns a set consisting of the lines of the file, except those starting with "#". Returns
   * empty set if listFile is null.
   *
   * @param listFile the file containing the strings, or null
   * @param fileDescription string used in error messages
   * @return the lines in the file, or an empty set if {@code listFile} is null
   */
  public static Set<String> getStringSetFromFile(@Nullable Path listFile, String fileDescription) {
    return getStringSetFromFile(listFile, fileDescription, "^#.*", null);
  }

  /**
   * Returns a set consisting of the lines of the file. Returns empty set if listFile is null.
   *
   * @param listFile the file containing the strings, or null
   * @param fileDescription string used in error messages
   * @param commentRegex indicates which lines are comments that should be ignored
   * @param includeRegex if this regex matches a line of the file, then another file is recursively
   *     read; if null, no other file is read
   * @return the strings in the file, or an empty set if {@code listFile} is null
   */
  @SuppressWarnings("SameParameterValue")
  public static Set<String> getStringSetFromFile(
      @Nullable Path listFile,
      String fileDescription,
      @Regex String commentRegex,
      @Nullable @Regex(1) String includeRegex) {
    Set<String> elementSet = new LinkedHashSet<>();
    if (listFile != null) {
      try (EntryReader er =
          new EntryReader(
              listFile, EntryFormat.DEFAULT, new CommentFormat(commentRegex), includeRegex)) {
        for (String line : er) {
          String trimmed = line.trim();
          if (!trimmed.isEmpty()) {
            elementSet.add(trimmed);
          }
        }
      } catch (IOException e) {
        String message =
            String.format(
                "Error while reading %s file %s: %s%n",
                fileDescription, Util.pathAndAbsolute(listFile), e.getMessage());
        throw new RandoopUsageError(message, e);
      }
    }
    return elementSet;
  }
}
