package randoop.main;

import com.github.javaparser.ParseException;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.stmt.BlockStmt;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.lang.annotation.Annotation;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.StringJoiner;
import java.util.StringTokenizer;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;
import org.checkerframework.checker.regex.qual.Regex;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.checkerframework.checker.signature.qual.Identifier;
import org.plumelib.options.Options;
import org.plumelib.options.Options.ArgException;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.EntryReader;
import org.plumelib.util.EntryReader.CommentFormat;
import org.plumelib.util.EntryReader.EntryFormat;
import org.plumelib.util.FileWriterWithName;
import org.plumelib.util.MapsP;
import org.plumelib.util.SIList;
import org.plumelib.util.StringsPlume;
import org.plumelib.util.UtilPlume;
import randoop.ExecutionVisitor;
import randoop.Globals;
import randoop.MethodReplacements;
import randoop.compile.CompilationError;
import randoop.condition.RandoopSpecificationError;
import randoop.condition.SpecificationCollection;
import randoop.execution.TestEnvironment;
import randoop.generation.AbstractGenerator;
import randoop.generation.ComponentManager;
import randoop.generation.DemandDrivenInputCreator;
import randoop.generation.ForwardGenerator;
import randoop.generation.NonSutClassSet;
import randoop.generation.OperationHistoryLogger;
import randoop.generation.RandoopGenerationError;
import randoop.generation.SeedSequences;
import randoop.instrument.CoveredClassVisitor;
import randoop.operation.CallableOperation;
import randoop.operation.MethodCall;
import randoop.operation.Operation;
import randoop.operation.OperationParseException;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.operation.TypedOperation.RankedTypeOperation;
import randoop.output.CodeWriter;
import randoop.output.FailingAssertionCommentWriter;
import randoop.output.JUnitCreator;
import randoop.output.JavaFileWriter;
import randoop.output.MinimizerWriter;
import randoop.output.NameGenerator;
import randoop.output.RandoopOutputException;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.DefaultReflectionPredicate;
import randoop.reflection.OmitMethodsPredicate;
import randoop.reflection.OperationModel;
import randoop.reflection.RandoopInstantiationError;
import randoop.reflection.RawSignature;
import randoop.reflection.ReflectionPredicate;
import randoop.reflection.SignatureParseException;
import randoop.reflection.TypedClassOperationProvider;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.sequence.SequenceExceptionError;
import randoop.sequence.SequenceExecutionException;
import randoop.sequence.Statement;
import randoop.test.CompilableTestPredicate;
import randoop.test.ContractCheckingGenerator;
import randoop.test.ContractSet;
import randoop.test.ErrorTestPredicate;
import randoop.test.ExcludeTestPredicate;
import randoop.test.ExpectedExceptionCheckGen;
import randoop.test.ExtendGenerator;
import randoop.test.IncludeIfCoversPredicate;
import randoop.test.IncludeTestPredicate;
import randoop.test.RegressionCaptureGenerator;
import randoop.test.RegressionTestPredicate;
import randoop.test.TestCheckGenerator;
import randoop.test.ValidityCheckingGenerator;
import randoop.test.ValueSizePredicate;
import randoop.types.ClassOrInterfaceType;
import randoop.types.Type;
import randoop.util.DemandDrivenLog;
import randoop.util.Log;
import randoop.util.MultiMap;
import randoop.util.Randomness;
import randoop.util.RandoopLoggingError;
import randoop.util.ReflectionExecutor;
import randoop.util.Util;
import randoop.util.predicate.AlwaysFalse;

/** Test generation. */
@SuppressWarnings({
  "PMD.UnnecessaryFullyQualifiedName",
  "PMD.AvoidFileStream" // Fix after Java 8 is no longer supported
})
public class GenTests extends GenInputsAbstract {

  /** The prefix for Randoop annotations. */
  private static final String RANDOOP_PREFIX = "randoop.";

  /** The annotation for pure methods. */
  private static final String PURE_ANNOTATION =
      RANDOOP_PREFIX + "org.checkerframework.dataflow.qual.Pure";

  /** The annotation for side-effect-free methods. */
  private static final String SIDE_EFFECT_FREE =
      RANDOOP_PREFIX + "org.checkerframework.dataflow.qual.SideEffectFree";

  /** The message printed when there are no operations to test. */
  // If this is changed, also change RandoopSystemTest.NO_OPERATIONS_TO_TEST
  private static final String NO_OPERATIONS_TO_TEST =
      "There are no methods for Randoop to test.  See diagnostics above.  Exiting.";

  /** The name of this command. */
  private static final String command = "gentests";

  /** A one-line description of this command. */
  private static final String pitch = "Generates unit tests for a set of classes.";

  /** The usage of this command, shown in its documentation. */
  private static final String commandGrammar = "gentests OPTIONS";

  /** Constraints on the command-line arguments, shown in this command's documentation. */
  private static final String where =
      "At least one of `--testjar', `--classlist', `--testclass', or `--methodlist' is"
          + " specified.";

  /** A summary of what this command does. */
  private static final String summary =
      "Uses feedback-directed random test generation to generate "
          + "error-revealing tests and regression tests. ";

  /** A description of this command's input. */
  private static final String input =
      "One or more names of classes to test. A class to test can be specified "
          + "via the `--testjar', `--classlist', or `--testclass' options.";

  /** A description of this command's output. */
  private static final String output =
      "Two JUnit test suites (each as one or more Java source files): "
          + "an error-revealing test suite and a regression test suite.";

  /** An example invocation of this command. */
  private static final String example =
      "java randoop.main.Main gentests --testclass=java.util.Collections "
          + "--testclass=java.util.TreeSet";

  /** Explanations printed to the user. */
  private static final List<String> notes;

  /** The prefix for test method names. */
  public static final @Regex(0) @Identifier String TEST_METHOD_NAME_PREFIX = "test";

  /**
   * The body of the fixture method to run once after all tests, parsed from the file named by
   * {@link GenInputsAbstract#junit_after_all}. Null if that option is not set, if the fixture has
   * not yet been parsed, or if it could not be parsed.
   */
  private @Nullable BlockStmt afterAllFixtureBody;

  /**
   * The body of the fixture method to run after each test, parsed from the file named by {@link
   * GenInputsAbstract#junit_after_each}. Null if that option is not set, if the fixture has not yet
   * been parsed, or if it could not be parsed.
   */
  private @Nullable BlockStmt afterEachFixtureBody;

  /**
   * The body of the fixture method to run once before all tests, parsed from the file named by
   * {@link GenInputsAbstract#junit_before_all}. Null if that option is not set, if the fixture has
   * not yet been parsed, or if it could not be parsed.
   */
  private @Nullable BlockStmt beforeAllFixtureBody;

  /**
   * The body of the fixture method to run before each test, parsed from the file named by {@link
   * GenInputsAbstract#junit_before_each}. Null if that option is not set, if the fixture has not
   * yet been parsed, or if it could not be parsed.
   */
  private @Nullable BlockStmt beforeEachFixtureBody;

  static {
    notes = new ArrayList<>(4);
    notes.add("See the Randoop manual for guidance.  Here are a few tips.");
    notes.add(
        "Randoop executes the code under test, with no mechanisms to protect your system from harm"
            + " resulting from arbitrary code execution. If random execution of your code could"
            + " have undesirable effects (e.g., deletion of files, opening network connections,"
            + " etc.), execute Randoop in a sandbox.");
    notes.add(
        "Randoop will only use methods from the classes that you specify for testing. "
            + "If Randoop is not generating tests for a particular method, make sure that you "
            + "include classes for the types that the method requires.");
    notes.add(
        "Randoop can be deterministic when the code under test is itself deterministic. "
            + "This means that two runs of Randoop may generate the same tests. "
            + "To produce different tests across runs, use the --randomseed option.");
  }

  /** The command-line options for this command. */
  private static Options options =
      new Options(
          GenTests.class,
          GenInputsAbstract.class,
          ReflectionExecutor.class,
          ForwardGenerator.class,
          AbstractGenerator.class);

  /** The sequences that failed to compile. */
  private final UncompilableSequences uncompilableSequences = new UncompilableSequences();

  /** GenTests constructor that uses default messages. */
  public GenTests() {
    super(command, pitch, commandGrammar, where, summary, notes, input, output, example, options);
  }

  /**
   * Extract the major version number from the "java.version" system property.
   *
   * @return the major version of the Java runtime
   */
  private static int getJavaVersion() {
    String version = System.getProperty("java.version");
    if (version.startsWith("1.")) {
      // Up to Java 8, from a version string like "1.8.whatever", extract "8".
      version = version.substring(2, 3);
    } else {
      // Since Java 9, from a version string like "11.0.1", extract "11".
      int i = version.indexOf('.');
      if (i < 0) {
        // Some Linux dockerfiles return only the major version number for
        // the system property "java.version"; i.e., no ".<minor version>".
        // Return 'version' unchanged in this case.
      } else {
        version = version.substring(0, i);
      }
    }
    // Handle version strings like "18-ea".
    int i = version.indexOf('-');
    if (i > 0) {
      version = version.substring(0, i);
    }
    return Integer.parseInt(version);
  }

  @Override
  @SuppressWarnings("builder:required.method.not.called") // these few logs are closed upon exit
  public boolean handle(String[] args) throws RandoopClassNameError, RandoopSpecificationError {

    {
      String[] nonargs;
      try {
        nonargs = options.parse(args);
      } catch (ArgException ae) {
        // usage() exits the program by calling System.exit().
        usage("While parsing command-line arguments: %s", ae.getMessage());
        throw new Error("unreachable", ae);
      }
      if (nonargs.length > 0) {
        usage("Unrecognized command-line arguments: %s", Arrays.toString(nonargs));
      }
    }

    if (GenInputsAbstract.progressdisplay) {
      System.out.println("Randoop for Java version " + Globals.getRandoopVersion() + ".");
      System.out.println("Java version " + getJavaVersion() + ".");
    }

    checkOptionsValid();

    Randomness.setSeed(randomseed);

    // java.security.Policy policy = java.security.Policy.getPolicy();

    // This is distracting to the user as the first thing shown, and is not very informative.
    // Reinstate it with a --verbose option.
    // if (GenInputsAbstract.progressdisplay) {
    //   System.out.printf("Using security policy %s%n", policy);
    // }

    // If some properties were specified, set them
    for (String prop : GenInputsAbstract.system_props) {
      String[] pa = prop.split("=", 2);
      if (pa.length != 2) {
        usage("invalid property definition: %s%n", prop);
      }
      System.setProperty(pa[0], pa[1]);
    }

    /*
     * If there is fixture code check that it can be parsed first
     */
    if (!createFixtureCode()) {
      System.exit(1);
    }

    /*
     * Setup model of classes under test
     */

    AccessibilityPredicate accessibility = AccessibilityPredicate.forGeneratedTests();
    if (GenInputsAbstract.junit_package_name != null
        && GenInputsAbstract.only_test_public_members) {
      System.out.println(
          "Not using package "
              + GenInputsAbstract.junit_package_name
              + " since --only-test-public-members is set");
    }

    // Get names of classes under test
    Set<@ClassGetName String> classnames = GenInputsAbstract.getClassnamesFromArgs(accessibility);

    // Get names of classes that must be covered by output tests
    Set<@ClassGetName String> coveredClassnames =
        GenInputsAbstract.getClassNamesFromFile(require_covered_classes);

    // Get names of fields to be omitted
    Set<String> omitFields = GenInputsAbstract.getStringSetFromFile(omit_field_file, "fields");
    omitFields.addAll(omit_field);
    // Temporary, for backward compatibility
    omitFields.addAll(GenInputsAbstract.getStringSetFromFile(omit_field_list, "fields"));

    for (Path omitMethodsFile : GenInputsAbstract.omit_methods_file) {
      omit_methods.addAll(readPatterns(omitMethodsFile));
    }

    for (Path omitClassesFile : GenInputsAbstract.omit_classes_file) {
      omit_classes.addAll(readPatterns(omitClassesFile));
    }

    // Patterns for the default omissions.  They do not omit an operation whose signature matches a
    // pattern in `exemptFromDefaultOmitMethods`.
    List<Pattern> defaultOmitMethods = new ArrayList<>();
    // Patterns for the signatures of operations that `defaultOmitMethods` does not omit.
    List<Pattern> exemptFromDefaultOmitMethods = new ArrayList<>();
    List<Pattern> replacedMethodPatterns =
        createPatternsFromSignatures(MethodReplacements.getSignatureList());
    if (GenInputsAbstract.dont_omit_replaced_methods) {
      // A replacement can make a nondeterministic method deterministic.  Stop omitting the
      // replaced methods, but continue to omit other methods that a default pattern matches.
      exemptFromDefaultOmitMethods.addAll(replacedMethodPatterns);
    } else {
      omit_methods.addAll(replacedMethodPatterns);
    }
    if (!GenInputsAbstract.omit_methods_no_defaults) {
      defaultOmitMethods.addAll(readPatternsFromResource("/omitmethods-defaults.txt"));
      defaultOmitMethods.addAll(readPatternsFromResource("/JDK-nondet-methods.txt"));
    }

    if (!GenInputsAbstract.omit_classes_no_defaults) {
      String omitClassesDefaultsFileName = "/omit-classes-defaults.txt";
      try (InputStream inputStream =
          GenTests.class.getResourceAsStream(omitClassesDefaultsFileName)) {
        omit_classes.addAll(readPatterns(inputStream, omitClassesDefaultsFileName));
      } catch (IOException e) {
        throw new RandoopBug(e);
      }
    }

    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate(omitFields);

    ClassNameErrorHandler classNameErrorHandler = new ThrowClassNameError();
    if (ignore_bad_class_names) {
      classNameErrorHandler = new WarnOnBadClassName();
    }

    if (test_add_dependencies) {
      // The first two lines are in this order to avoid having getDependentClassnamesFromClassnames
      // act on classes added by getDependentClassnamesFromMethodList.
      classnames.addAll(getDependentClassnamesFromClassnames(classnames, accessibility));
      classnames.addAll(
          getDependentClassnamesFromMethodList(
              methodlist,
              accessibility,
              new OmitMethodsPredicate(
                  omit_methods, defaultOmitMethods, exemptFromDefaultOmitMethods)));
      Set<@ClassGetName String> searchDependenciesFor = classnames;
      for (int depth = 2; depth <= test_add_dependencies_depth; ++depth) {
        Set<@ClassGetName String> dependencies =
            getDependentClassnamesFromClassnames(searchDependenciesFor, accessibility);
        dependencies.removeAll(classnames);
        classnames.addAll(dependencies);
        searchDependenciesFor = dependencies;
        if (searchDependenciesFor.isEmpty()) {
          break;
        }
      }
    }

    String classpath = Globals.getClassPath();

    /*
     * Setup pre/post/throws-conditions for operations.
     */
    List<Path> jdkSpecifications =
        GenInputsAbstract.use_jdk_specifications
            ? getJDKSpecificationFiles()
            : Collections.emptyList();
    OperationModel operationModel = null;
    try (SpecificationCollection operationSpecifications =
        SpecificationCollection.create(GenInputsAbstract.specifications, jdkSpecifications)) {

      try {
        operationModel =
            OperationModel.createModel(
                accessibility,
                reflectionPredicate,
                omit_methods,
                defaultOmitMethods,
                exemptFromDefaultOmitMethods,
                classnames,
                coveredClassnames,
                classNameErrorHandler,
                GenInputsAbstract.literals_file,
                operationSpecifications);
      } catch (SignatureParseException e) {
        System.out.printf("%nError: parse exception thrown %s%n", e);
        System.out.println("Exiting Randoop.");
        System.exit(1);
      } catch (NoSuchMethodException e) {
        System.out.printf("%nError building operation model: %s%n", e);
        System.out.println("Exiting Randoop.");
        System.exit(1);
      } catch (RandoopClassNameError e) {
        System.out.printf("Class Name Error: %s%n", e.getMessage());
        if (e.getMessage().startsWith("No class with name \"")) {
          System.out.println("More specifically, none of the following files could be found:");
          StringTokenizer tokenizer = new StringTokenizer(classpath, File.pathSeparator);
          while (tokenizer.hasMoreTokens()) {
            String classPathElt = tokenizer.nextToken();
            if (classPathElt.endsWith(".jar")) {
              String classFileName = e.className.replace(".", "/") + ".class";
              System.out.println("  " + classFileName + " in " + classPathElt);
            } else {
              String classFileName = e.className.replace(".", File.separator) + ".class";
              String classPathDir =
                  classPathElt.endsWith(File.separator)
                      ? classPathElt
                      : classPathElt + File.separator;
              System.out.println("  " + classPathDir + classFileName);
            }
          }
          System.out.println("Correct your classpath or the class name and re-run Randoop.");
        } else {
          System.out.println("Problem in OperationModel.createModel().");
          System.out.println("  accessibility = " + accessibility);
          System.out.println("  reflectionPredicate = " + reflectionPredicate);
          System.out.println("  omit_methods = " + omit_methods);
          System.out.println("  defaultOmitMethods = " + defaultOmitMethods);
          System.out.println("  exemptFromDefaultOmitMethods = " + exemptFromDefaultOmitMethods);
          System.out.println("  classnames = " + classnames);
          System.out.println("  coveredClassnames = " + coveredClassnames);
          System.out.println("  classNameErrorHandler = " + classNameErrorHandler);
          System.out.println(
              "  GenInputsAbstract.literals_file = " + GenInputsAbstract.literals_file);
          System.out.println("  operationSpecifications = " + operationSpecifications);
          e.printStackTrace(System.out);
        }
        System.exit(1);
      }
    } catch (RandoopSpecificationError e) {
      System.out.printf("Specification Error: %s%n", e.getMessage());
      System.exit(1);
    }
    assert operationModel != null;

    List<TypedOperation> operations = operationModel.getOperations();
    Set<ClassOrInterfaceType> classesUnderTest = operationModel.getClassTypes();

    /*
     * Stop if there is only 1 operation. This will be the Object() constructor.
     */
    if (operations.size() <= 1) {
      System.out.println("You provided no methods to test, so no tests for them can be generated.");
      System.out.println();
      System.out.println("Additional diagnostics appear below.");
      operationModel.dumpModel(System.out);
      System.out.println();
      System.out.println(NO_OPERATIONS_TO_TEST);
      System.exit(1);
    }
    if (GenInputsAbstract.progressdisplay) {
      System.out.println("PUBLIC MEMBERS=" + operations.size());
    }

    /*
     * Initialize components:
     * <ul>
     *   <li>Add default seeds for primitive types
     *   <li>Add any values for TestValue annotated static fields in operationModel
     * </ul>
     */
    Set<Sequence> defaultSeeds = SeedSequences.defaultSeeds();
    Set<Sequence> annotatedTestValues = operationModel.getAnnotatedTestValues();
    Set<Sequence> components =
        new LinkedHashSet<>(MapsP.mapCapacity(defaultSeeds.size() + annotatedTestValues.size()));
    components.addAll(defaultSeeds);
    components.addAll(annotatedTestValues);

    ComponentManager componentMgr = new ComponentManager(components, accessibility);

    if (GenInputsAbstract.call_non_sut_methods) {
      componentMgr.addSutParameterOnlyTypes(operationModel.getSutParameterOnlyTypes());
    }
    operationModel.addClassLiterals(componentMgr);

    MultiMap<Type, TypedClassOperation> sideEffectFreeMethodsByType = readSideEffectFreeMethods();

    for (TypedOperation op : operations) {
      CallableOperation operation = op.getOperation();
      if (operation.isMethodCall()) {
        MethodCall methodCall = (MethodCall) operation;
        Method m = methodCall.getMethod();
        // Read method annotations for @Pure and @SideEffectFree
        for (Annotation annotation : m.getAnnotations()) {
          // TODO: All instances of "org.checkerframework" are replaced with
          //  "randoop.org.checkerframework", annotation name and the check must be prefixed with
          //  "randoop.". Is there a better way to check annotations?
          String annotationName = RANDOOP_PREFIX + annotation.annotationType().getName();
          if (annotationName.equals(PURE_ANNOTATION) || annotationName.equals(SIDE_EFFECT_FREE)) {
            // Get the declaring class of the method and create a Type object for it.
            Class<?> declaringClass = m.getDeclaringClass();
            Type type = Type.forClass(declaringClass);
            try {
              sideEffectFreeMethodsByType.add(type, TypedOperation.forMethod(m));
            } catch (RandoopSpecificationError e) {
              System.out.printf("Specification Error: %s%n", e.getMessage());
              System.exit(1);
            }
            break;
          }
        }
      }
    }

    Set<TypedOperation> sideEffectFreeMethods = new LinkedHashSet<>();
    for (Type keyType : sideEffectFreeMethodsByType.keySet()) {
      sideEffectFreeMethods.addAll(sideEffectFreeMethodsByType.getValues(keyType));
    }

    operationModel.log();

    /*
     * Create the generator for this session.
     */
    AbstractGenerator explorer =
        new ForwardGenerator(
            operations,
            sideEffectFreeMethods,
            new GenInputsAbstract.Limits(),
            componentMgr,
            /* stopper= */ null,
            classesUnderTest);

    // log setup.
    if (GenInputsAbstract.all_logs) {
      if (GenInputsAbstract.selection_log == null) {
        try {
          GenInputsAbstract.selection_log = new FileWriterWithName("selection.log");
        } catch (IOException e) {
          throw new RuntimeException(e);
        }
      }
      if (GenInputsAbstract.operation_history_log == null) {
        try {
          GenInputsAbstract.operation_history_log = new FileWriterWithName("operation-history.log");
        } catch (IOException e) {
          throw new RuntimeException(e);
        }
      }
      if (GenInputsAbstract.log == null) {
        try {
          GenInputsAbstract.log = new FileWriterWithName("randoop.log");
        } catch (IOException e) {
          throw new RuntimeException(e);
        }
      }
    }
    operationModel.log();
    if (GenInputsAbstract.operation_history_log != null) {
      OperationHistoryLogger historyLogger =
          new OperationHistoryLogger(new PrintWriter(GenInputsAbstract.operation_history_log));
      explorer.setOperationHistoryLogger(historyLogger);
    }

    // These two debugging lines make runNoOutputTest() fail:
    // operationModel.dumpModel(System.out);
    // System.out.println("isLoggingOn = " + Log.isLoggingOn());

    /*
     * Create the test check generator for the contracts and side-effect-free methods
     */
    ContractSet contracts = operationModel.getContracts();
    TestCheckGenerator testGen =
        createTestCheckGenerator(
            accessibility,
            contracts,
            sideEffectFreeMethodsByType,
            operationModel.getOmitMethodsPredicate());
    explorer.setTestCheckGenerator(testGen);

    /*
     * Setup for test predicate
     */
    // Always exclude a singleton sequence with just new Object()
    TypedOperation objectConstructor;
    try {
      objectConstructor = TypedOperation.forConstructor(Object.class.getConstructor());
    } catch (NoSuchMethodException e) {
      throw new RandoopBug("failed to get Object constructor", e);
    }

    Sequence newObj = new Sequence().extend(objectConstructor);
    Set<Sequence> excludeSet = new LinkedHashSet<>(MapsP.mapCapacity(1));
    excludeSet.add(newObj);

    // Define test predicate to decide which test sequences will be output.
    // It returns true if the sequence should be output.
    Predicate<ExecutableSequence> isOutputTest =
        createTestOutputPredicate(
            excludeSet,
            operationModel.getCoveredClassesGoal(),
            GenInputsAbstract.require_classname_in_test);

    explorer.setTestPredicate(isOutputTest);

    /*
     * Setup visitors
     */
    List<ExecutionVisitor> visitors = new ArrayList<>();
    // instrumentation visitor
    if (GenInputsAbstract.require_covered_classes != null) {
      visitors.add(new CoveredClassVisitor(operationModel.getCoveredClassesGoal()));
    }
    // Install any user-specified visitors.
    if (!GenInputsAbstract.visitor.isEmpty()) {
      for (String visitorClsName : GenInputsAbstract.visitor) {
        try {
          @SuppressWarnings("unchecked")
          Class<ExecutionVisitor> cls = (Class<ExecutionVisitor>) Class.forName(visitorClsName);
          ExecutionVisitor vis = cls.getDeclaredConstructor().newInstance();
          visitors.add(vis);
        } catch (Exception e) {
          throw new RandoopBug("Error while loading visitor class " + visitorClsName, e);
        }
      }
    }
    explorer.setExecutionVisitor(visitors);

    // Diagnostic output
    if (GenInputsAbstract.progressdisplay) {
      System.out.printf("Explorer = %s%n", explorer);
    }
    // These two debugging lines make runNoOutputTest() fail:
    // operationModel.dumpModel(System.out);
    // System.out.println("isLoggingOn = " + Log.isLoggingOn());
    if (Log.isLoggingOn()) {
      Log.logPrintf("Initial sequences (seeds):%n");
      componentMgr.log();
    }

    // Generate tests
    try {
      explorer.createAndClassifySequences();
    } catch (SequenceExceptionError e) {
      printSequenceExceptionError(explorer, e);
      System.exit(1);
    } catch (RandoopInstantiationError e) {
      throw new RandoopBug("Error instantiating operation " + e.getOpName(), e);
    } catch (RandoopGenerationError e) {
      throw new RandoopBug("Error in generation with operation " + e.getInstantiatedOperation(), e);
    } catch (SequenceExecutionException e) {
      throw new RandoopBug("Error executing generated sequence", e);
    } catch (RandoopLoggingError e) {
      throw new RandoopBug("Logging error", e);
    } catch (Throwable e) {
      System.out.printf(
          "createAndClassifySequences threw an exception%n%s%n", UtilPlume.stackTraceToString(e));
      throw e;
    }

    // Print this even if --progressdisplay=false, because it reports an error. Print it before
    // writing tests, so that a crash while writing tests does not hide it.
    System.out.print(uncompilableSequences.report(hasFixtureCode()));

    // post generation
    if (GenInputsAbstract.dont_output_tests) {
      return true;
    }

    JUnitCreator junitCreator =
        JUnitCreator.getTestCreator(
            junit_package_name,
            beforeAllFixtureBody,
            afterAllFixtureBody,
            beforeEachFixtureBody,
            afterEachFixtureBody);

    JavaFileWriter javaFileWriter = new JavaFileWriter(junit_output_dir);

    if (!GenInputsAbstract.no_error_revealing_tests) {
      CodeWriter codeWriter = javaFileWriter;
      if (GenInputsAbstract.minimize_error_test || GenInputsAbstract.stop_on_error_test) {
        codeWriter = new MinimizerWriter(javaFileWriter);
      }
      writeTestFiles(
          junitCreator,
          explorer.getErrorTestSequences(),
          codeWriter,
          GenInputsAbstract.error_test_basename,
          "Error-revealing");
    }

    if (!GenInputsAbstract.no_regression_tests) {
      final TestEnvironment testEnvironment =
          new TestEnvironment(convertClasspathToAbsolute(classpath));
      String agentPathString = MethodReplacements.getAgentPath();
      String agentArgs = MethodReplacements.getAgentArgs();
      if (agentPathString != null && !agentPathString.isEmpty()) {
        Path agentPath = Paths.get(agentPathString);
        testEnvironment.setReplaceCallAgent(agentPath, agentArgs);
      }

      List<ExecutableSequence> regressionSequences = explorer.getRegressionSequences();

      if (GenInputsAbstract.progressdisplay) {
        System.out.printf(
            "%nAbout to look for failing assertions in %d regression sequences.%n",
            regressionSequences.size());
      }
      FailingAssertionCommentWriter codeWriter =
          new FailingAssertionCommentWriter(testEnvironment, javaFileWriter);
      writeTestFiles(
          junitCreator,
          regressionSequences,
          codeWriter,
          GenInputsAbstract.regression_test_basename,
          "Regression");

      // TODO: We don't rerun Error Test Sequences, so we do not know whether they are flaky.
      if (GenInputsAbstract.progressdisplay) {
        System.out.printf("About to look for flaky methods.%n");
        System.out.flush();
      }
      processAndOutputFlakyMethods(
          testNamesToSequences(codeWriter.getFlakyTestNames(), regressionSequences),
          regressionSequences,
          sideEffectFreeMethodsByType,
          operationModel.getOmitMethodsPredicate(),
          accessibility);
      if (GenInputsAbstract.progressdisplay) {
        System.out.printf("Done looking for flaky methods.%n");
        System.out.flush();
      }
    } // if (!GenInputsAbstract.no_regression_tests)

    // Diagnostic output for demand-driven test generation.
    if (GenInputsAbstract.call_non_sut_methods) {
      DemandDrivenInputCreator demandDrivenInputCreator =
          componentMgr.getDemandDrivenInputCreator();

      // Build an SUT runtime-class set.
      Set<Class<?>> sutRuntimeClasses =
          new LinkedHashSet<>(
              CollectionsPlume.mapList(
                  ClassOrInterfaceType::getRuntimeClass, operationModel.getClassTypes()));

      // `nonSutTypes` are a subset of visited types.
      Set<Type> visited = demandDrivenInputCreator.getVisitedTypes();
      Set<Type> nonSutTypes = new LinkedHashSet<>(MapsP.mapCapacity(visited.size()));
      for (Type t : visited) {
        Class<?> rc = t.getRuntimeClass();
        if (rc == null || t.isPrimitive() || t.isVoid()) {
          continue; // skip unsupported/nonreceiver types
        }
        if (!sutRuntimeClasses.contains(rc)) {
          nonSutTypes.add(t);
        }
      }

      NonSutClassSet nonSutClassSet = new NonSutClassSet(nonSutTypes);
      DemandDrivenLog.printNonSutClasses(nonSutClassSet.getNonJdkNonSutClasses());
      Set<Type> uninstantiableTypes = demandDrivenInputCreator.getUninstantiableTypes();
      DemandDrivenLog.printUninstantiableTypes(uninstantiableTypes);
      if (DemandDrivenLog.isLoggingOn()) {
        // Log all non-SUT classes, including those in the JDK that were not specified.
        DemandDrivenLog.logNonSutClasses(nonSutClassSet.getNonSutClasses());
        DemandDrivenLog.logUninstantiableTypes(uninstantiableTypes);
      }
    }
    if (explorer.invalidSequenceCount > 0) {
      System.out.printf("%nInvalid tests generated: %d%n", explorer.invalidSequenceCount);
      System.out.flush();
    }

    // Operation history includes counts determined by getting regression sequences from explorer,
    // so dump after all done.
    explorer.getOperationHistory().outputTable();

    if (GenInputsAbstract.log != null) {
      try {
        GenInputsAbstract.log.close();
      } catch (IOException e) {
        throw new RandoopBug("Error closing " + GenInputsAbstract.log.getFileName(), e);
      }
    }
    if (GenInputsAbstract.selection_log != null) {
      try {
        GenInputsAbstract.selection_log.close();
      } catch (IOException e) {
        throw new RandoopBug("Error closing " + GenInputsAbstract.selection_log.getFileName(), e);
      }
    }
    if (GenInputsAbstract.operation_history_log != null) {
      try {
        GenInputsAbstract.operation_history_log.close();
      } catch (IOException e) {
        throw new RandoopBug(
            "Error closing " + GenInputsAbstract.operation_history_log.getFileName(), e);
      }
    }
    if (GenInputsAbstract.call_non_sut_methods_log != null) {
      try {
        GenInputsAbstract.call_non_sut_methods_log.close();
      } catch (IOException e) {
        throw new RandoopBug(
            "Error closing " + GenInputsAbstract.call_non_sut_methods_log.getFileName(), e);
      }
    }

    return true;
  }

  /**
   * Read side-effect-free methods from the default JDK side-effect-free method list, and from a
   * user-provided method list if provided.
   *
   * @return a map from a Type to a set of side-effect-free methods defined in it
   */
  public static MultiMap<Type, TypedClassOperation> readSideEffectFreeMethods() {
    MultiMap<Type, TypedClassOperation> sideEffectFreeJDKMethods;
    String sefDefaultsFileName = "/JDK-sef-methods.txt";
    try (InputStream inputStream = GenTests.class.getResourceAsStream(sefDefaultsFileName)) {
      sideEffectFreeJDKMethods =
          OperationModel.readOperations(inputStream, sefDefaultsFileName, true);
    } catch (IOException e) {
      throw new RandoopBug(e);
    }

    MultiMap<Type, TypedClassOperation> sideEffectFreeUserMethods;
    try {
      sideEffectFreeUserMethods =
          OperationModel.readOperations(GenInputsAbstract.side_effect_free_methods);
    } catch (OperationParseException e) {
      throw new RandoopUsageError(
          String.format(
              "Incorrectly formatted method in file %s: %s%n",
              GenInputsAbstract.side_effect_free_methods, e));
    }

    MultiMap<Type, TypedClassOperation> result =
        new MultiMap<>(
            MapsP.mapCapacity(sideEffectFreeJDKMethods.size() + sideEffectFreeUserMethods.size()));
    result.addAll(sideEffectFreeJDKMethods);
    result.addAll(sideEffectFreeUserMethods);
    return result;
  }

  /** Is output to the user before each possibly flaky method. */
  public static final String POSSIBLY_FLAKY_PREFIX = "  Possibly flaky:  ";

  /** Methods that are known to be non-flaky. */
  private static final List<RawSignature> nonFlakyMethods = new ArrayList<>();

  static {
    nonFlakyMethods.add(
        new RawSignature(
            "java.util.regex", "Pattern", "quote", new Class<?>[] {java.lang.String.class}));
    nonFlakyMethods.add(new RawSignature("java.lang", "String", "trim", new Class<?>[0]));
  }

  /**
   * Returns true if the operation is definitely non-flaky.
   *
   * @param op an operation
   * @return true if the operation is definitely non-flaky
   */
  private static boolean isNonFlaky(TypedClassOperation op) {
    RawSignature opSig = op.getRawSignature();
    for (RawSignature nonFlaky : nonFlakyMethods) {
      if (opSig.equals(nonFlaky)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Outputs names of suspected flaky methods by using the tf-idf metric (Term Frequency - Inverse
   * Document Frequency), which is:
   *
   * <pre>(number of flaky tests M occurs in) / (number of total tests M occurs in)</pre>
   *
   * @param flakySequences the flaky test sequences
   * @param sequences all the sequences (flaky and non-flaky)
   * @param sideEffectFreeMethodsByType side-effect-free methods; will use the unary ones in
   *     assertions
   * @param omitMethodsPredicate the user-supplied predicate for which methods should not be used
   *     during test generation
   * @param accessibilityPredicate accessibility predicate for side-effect-free methods
   */
  private void processAndOutputFlakyMethods(
      List<ExecutableSequence> flakySequences,
      List<ExecutableSequence> sequences,
      MultiMap<Type, TypedClassOperation> sideEffectFreeMethodsByType,
      OmitMethodsPredicate omitMethodsPredicate,
      AccessibilityPredicate accessibilityPredicate) {

    if (flakySequences.isEmpty()) {
      return;
    }

    // Exclude methods that were omitted during test generation.
    MultiMap<Type, TypedClassOperation> assertableSideEffectFreeMethods = new MultiMap<>();
    for (Type t : sideEffectFreeMethodsByType.keySet()) {
      Set<TypedClassOperation> typeOperations = sideEffectFreeMethodsByType.getValues(t);
      for (TypedClassOperation tco : typeOperations) {
        if (!RegressionCaptureGenerator.isAssertableMethod(
            tco, omitMethodsPredicate, accessibilityPredicate, null)) {
          continue;
        }

        assertableSideEffectFreeMethods.add(t, tco);
      }
    }

    System.out.println();
    System.out.println("Flaky tests were generated. This means that your program contains");
    System.out.println("methods that are nondeterministic or depend on non-local state.");

    if (GenInputsAbstract.nondeterministic_methods_to_output > 0) {
      // How many flaky tests an operation occurs in (regardless of how many times it appears in
      // that test).
      Map<TypedClassOperation, Integer> testOccurrences =
          countSequencesPerOperation(sequences, assertableSideEffectFreeMethods);

      // How many tests an operation occurs in (regardless of how many times it appears in that
      // flaky test).
      Map<TypedClassOperation, Integer> flakyOccurrences =
          countSequencesPerOperation(flakySequences, assertableSideEffectFreeMethods);

      // TODO: This isn't exactly tf-idf, though it may be a useful metric nonetheless.
      // Priority queue of methods ordered by tf-idf heuristic, highest first.
      PriorityQueue<RankedTypeOperation> methodHeuristicPriorityQueue =
          new PriorityQueue<>(TypedOperation.compareRankedTypeOperation.reversed());
      for (TypedClassOperation op : flakyOccurrences.keySet()) {
        if (isNonFlaky(op)) {
          continue;
        }
        // `op` is a key in both maps.
        // (The keys of testOccurrences are a superset of the keys of flakyOccurrences.)
        double tfIdfMetric = (double) flakyOccurrences.get(op) / testOccurrences.get(op);
        RankedTypeOperation rankedMethod = new RankedTypeOperation(tfIdfMetric, op);
        methodHeuristicPriorityQueue.add(rankedMethod);
      }

      System.out.println("The following methods, in decreasing order of likelihood,");
      System.out.println("are the most likely to be the problem.");
      int maxMethodsToOutput = GenInputsAbstract.nondeterministic_methods_to_output;
      for (int i = 0; i < maxMethodsToOutput && !methodHeuristicPriorityQueue.isEmpty(); i++) {
        RankedTypeOperation rankedMethod = methodHeuristicPriorityQueue.remove();
        System.out.println(
            POSSIBLY_FLAKY_PREFIX + rankedMethod.operation.getFullyQualifiedSignature());
      }
    }

    System.out.println(
        "To prevent the generation of flaky tests, see section 'Randoop generated flaky tests'");
    System.out.println(" at https://randoop.github.io/randoop/manual/#flaky-tests .");
    System.out.println();
  }

  /**
   * Given a collection of test names of the form "test005", returns the corresponding elements from
   * the given list.
   *
   * @param testNames names of the form "test005"
   * @param sequences test sequences (error or regression), numbered sequentially
   * @return the sequences corresponding to the test names
   */
  private List<ExecutableSequence> testNamesToSequences(
      Iterable<String> testNames, List<ExecutableSequence> sequences) {
    List<ExecutableSequence> result = new ArrayList<>();
    for (String testName : testNames) {
      int testNum = Integer.parseInt(testName.substring(TEST_METHOD_NAME_PREFIX.length()));
      // Tests start at 001, not 000, so subtract 1.
      ExecutableSequence eseq = sequences.get(testNum - 1);
      result.add(eseq);
    }
    return result;
  }

  /**
   * Counts the number of sequences each operation occurs in.
   *
   * @param sequences a list of sequences
   * @param assertableSideEffectFreeMethods a map from a type to all its side-effect-free methods
   *     that can be used in assertions
   * @return a map from operation to the number of sequences in which the operation occurs at least
   *     once
   */
  private Map<TypedClassOperation, Integer> countSequencesPerOperation(
      List<ExecutableSequence> sequences,
      MultiMap<Type, TypedClassOperation> assertableSideEffectFreeMethods) {
    // Map from method call operations to number of sequences it occurs in.
    Map<TypedClassOperation, Integer> numSequencesUsedIn = new HashMap<>();

    for (ExecutableSequence es : sequences) {
      Set<TypedClassOperation> ops = getOperationsInSequence(es);

      // The test case consists of a sequence of calls, then assertions over the value produced by
      // the final call.
      // 1. Count up calls in the main sequence of calls.
      for (TypedClassOperation to : ops) {
        numSequencesUsedIn.merge(to, 1, Integer::sum); // increment value associated with key `to`
      }

      // 2. Count up calls that appear in assertions over the final value.
      SIList<Statement> statements = es.sequence.statements;
      Statement lastStatement = statements.get(statements.size() - 1);
      Type lastValueType = lastStatement.getOutputType();
      for (TypedClassOperation tco : assertableSideEffectFreeMethods.getValues(lastValueType)) {
        numSequencesUsedIn.merge(tco, 1, Integer::sum);
      }
    }
    return numSequencesUsedIn;
  }

  /**
   * Constructs a set of method-call operations appearing in an Executable Sequence. Non-method-call
   * operations are excluded.
   *
   * @param es an ExecutableSequence
   * @return the set of method call operations in {@code es}
   */
  private Set<TypedClassOperation> getOperationsInSequence(ExecutableSequence es) {
    Set<TypedClassOperation> ops = new HashSet<>();

    SIList<Statement> statements = es.sequence.statements;
    for (Statement s : statements) {
      TypedOperation to = s.getOperation();
      if (to.isMethodCall()) {
        ops.add((TypedClassOperation) to);
      }
    }
    return ops;
  }

  /**
   * Convert each element of the given classpath from a relative to an absolute path.
   *
   * @param classpath the classpath to replace
   * @return a version of classpath with relative paths replaced by absolute paths
   */
  private String convertClasspathToAbsolute(String classpath) {
    String[] relpaths = classpath.split(File.pathSeparator);
    int length = relpaths.length;
    String[] abspaths = new String[length];
    for (int i = 0; i < length; i++) {
      String rel = relpaths[i];
      String abs;
      if (rel.equals("")) {
        abs = rel;
      } else {
        abs = Paths.get(rel).toAbsolutePath().toString();
      }
      abspaths[i] = abs;
    }
    return StringsPlume.join(File.pathSeparator, abspaths);
  }

  /**
   * Creates the test classes for the test sequences using the {@link JUnitCreator} and then writes
   * the files using the {@link CodeWriter}. Writes the test suite if {@link
   * GenInputsAbstract#junit_reflection_allowed} is true, or the test driver, otherwise.
   *
   * <p>Class names are numbered with {@code classNamePrefix} as the prefix. The package for tests
   * is {@link GenInputsAbstract#junit_package_name}.
   *
   * @param junitCreator the {@link JUnitCreator} to create the test class source
   * @param testSequences a list of {@link ExecutableSequence} objects for test methods
   * @param codeWriter the {@link CodeWriter} to output the test classes
   * @param classNamePrefix the prefix for the class name
   * @param testKind a {@code String} indicating the kind of tests for logging and error messages
   */
  private void writeTestFiles(
      JUnitCreator junitCreator,
      List<ExecutableSequence> testSequences,
      CodeWriter codeWriter,
      String classNamePrefix,
      String testKind) {
    if (testSequences.isEmpty()) {
      if (GenInputsAbstract.progressdisplay) {
        System.out.printf("%nNo %s tests to output.%n", testKind.toLowerCase(Locale.getDefault()));
      }
      return;
    }
    if (GenInputsAbstract.progressdisplay) {
      System.out.printf("%n%s test output:%n", testKind);
      System.out.printf("%s test count: %d%n", testKind, testSequences.size());
      System.out.printf("Writing %s JUnit tests...%n", testKind.toLowerCase(Locale.getDefault()));
    }
    try {
      List<String> testClasses = new ArrayList<>();

      int numTests = testSequences.size();
      // Test class names are classNamePrefix, followed by an integer in 0..numFiles-1.
      int numFiles = (numTests - 1) / testsperfile + 1;

      NameGenerator methodNameGenerator = new NameGenerator(TEST_METHOD_NAME_PREFIX, 1, numTests);

      for (int i = 0; i < numFiles; i++) {
        List<ExecutableSequence> partition =
            testSequences.subList(i * testsperfile, Math.min((i + 1) * testsperfile, numTests));
        String testClassName = classNamePrefix + i;
        testClasses.add(testClassName);
        CompilationUnit classAST =
            junitCreator.createTestClass(testClassName, methodNameGenerator, partition);
        String classSource = classAST.toString();
        Path testFile =
            codeWriter.writeClassCode(
                GenInputsAbstract.junit_package_name, testClassName, classSource);
        if (GenInputsAbstract.progressdisplay) {
          System.out.printf("Created file %s%n", testFile.toAbsolutePath());
        }
      }

      // Create and write suite or driver class.
      String driverName;
      String classSource;
      if (GenInputsAbstract.junit_reflection_allowed) {
        driverName = classNamePrefix;
        classSource = junitCreator.createTestSuite(driverName, testClasses);
      } else {
        driverName = classNamePrefix + "Driver";
        classSource = junitCreator.createTestDriver(driverName, testClasses, numTests);
      }
      Path suiteFile =
          codeWriter.writeUnmodifiedClassCode(
              GenInputsAbstract.junit_package_name, driverName, classSource);
      if (GenInputsAbstract.progressdisplay) {
        System.out.printf("Created file %s%n", suiteFile.toAbsolutePath());
      }
    } catch (RandoopOutputException e) {
      System.out.printf("%nError writing %s tests%n", testKind.toLowerCase(Locale.getDefault()));
      e.printStackTrace(System.out);
      System.exit(1);
    } catch (Throwable e) {
      System.out.printf("GenTests.writeTestFiles threw an exception%n");
      e.printStackTrace(System.out);
      throw e;
    }

    if (GenInputsAbstract.progressdisplay) {
      System.out.printf("Wrote %s JUnit tests.%n", testKind.toLowerCase(Locale.getDefault()));
    }
  }

  /**
   * Create fixture code from {@link GenInputsAbstract#junit_after_all}, {@link
   * GenInputsAbstract#junit_after_each}, {@link GenInputsAbstract#junit_before_all}, and {@link
   * GenInputsAbstract#junit_before_each} and set fixture body variables.
   *
   * @return true if all fixtures were read without error, false, otherwise
   */
  private boolean createFixtureCode() {
    List<String> errors = new ArrayList<>();
    afterAllFixtureBody = parseFixtureFile(GenInputsAbstract.junit_after_all, "after-all", errors);
    afterEachFixtureBody =
        parseFixtureFile(GenInputsAbstract.junit_after_each, "after-each", errors);
    beforeAllFixtureBody =
        parseFixtureFile(GenInputsAbstract.junit_before_all, "before-all", errors);
    beforeEachFixtureBody =
        parseFixtureFile(GenInputsAbstract.junit_before_each, "before-each", errors);
    return errors.isEmpty();
  }

  /**
   * Parses the fixture text in the given file. If the fixture text cannot be parsed, prints a
   * message and adds it to {@code errors}.
   *
   * @param filename the file containing the fixture text, or null
   * @param fixtureKind the kind of fixture, such as "after-all", for use in error messages
   * @param errors a list to which this adds a message if the fixture text cannot be parsed
   * @return the parsed fixture text, or null if {@code filename} is null or the fixture text cannot
   *     be parsed
   */
  private static @Nullable BlockStmt parseFixtureFile(
      @Nullable String filename, String fixtureKind, List<String> errors) {
    try {
      return JUnitCreator.parseFixture(getFileText(filename));
    } catch (ParseException e) {
      String error =
          String.format("Error in %s fixture file %s: %s", fixtureKind, filename, e.getMessage());
      // Print the message now, because getFileText exits if a later fixture file cannot be read.
      System.out.println(error);
      errors.add(error);
      return null;
    }
  }

  /**
   * Returns patterns read from the given user-provided file.
   *
   * @param path the file to read from, may be null (in which case this returns an empty list)
   * @return contents of the file, as a list of Patterns
   */
  private List<Pattern> readPatterns(Path path) {
    if (path != null) {
      try (EntryReader er = new EntryReader(path, EntryFormat.DEFAULT, CommentFormat.SHELL, null)) {
        return readPatterns(er);
      } catch (IOException e) {
        throw new RandoopUsageError("Error reading file " + Util.pathAndAbsolute(path) + ":", e);
      }
    }
    return new ArrayList<>();
  }

  /**
   * Returns patterns read from the given resource.
   *
   * @param filename the resource from which to read
   * @return contents of the resource, as a list of Patterns
   */
  private List<Pattern> readPatternsFromResource(String filename) {
    try (InputStream inputStream = GenTests.class.getResourceAsStream(filename)) {
      return readPatterns(inputStream, filename);
    } catch (IOException e) {
      throw new RandoopBug(e);
    }
  }

  /**
   * Returns patterns read from the given stream.
   *
   * @param is the stream from which to read
   * @param filename the file name to use in diagnostic messages
   * @return contents of the file, as a list of Patterns
   */
  private List<Pattern> readPatterns(InputStream is, String filename) {
    // Read method omissions from user-provided file
    try (EntryReader er =
        new EntryReader(is, "UTF-8", filename, EntryFormat.DEFAULT, CommentFormat.SHELL, null)) {
      return readPatterns(er);
    } catch (IOException e) {
      throw new RandoopBug("Error reading from " + Util.filenameAndAbsolute(filename), e);
    }
  }

  /**
   * Returns patterns read from the given EntryReader.
   *
   * @param er the EntryReader to read from
   * @return contents of the file, as a list of Patterns
   */
  private List<Pattern> readPatterns(EntryReader er) {
    List<Pattern> result = new ArrayList<>();
    for (String line : er) {
      String trimmed = line.trim();
      if (!trimmed.isEmpty()) {
        try {
          @SuppressWarnings("regex:argument") // caught immediately below
          Pattern pattern = Pattern.compile(trimmed);
          result.add(pattern);
        } catch (PatternSyntaxException e) {
          throw new RandoopUsageError(
              "Bad regex " + trimmed + " while reading file " + er.getFileName(), e);
        }
      }
    }
    return result;
  }

  /**
   * Creates a list of signature strings (see {@link RawSignature#toString()} to a list of {@code
   * Pattern}.
   *
   * @param signatures the list of signature strings
   * @return the list of patterns for the signature strings
   */
  private List<Pattern> createPatternsFromSignatures(List<String> signatures) {
    return CollectionsPlume.mapList(GenTests::signatureToPattern, signatures);
  }

  /**
   * Converts a signature string, in the format of {@link RawSignature#toString()} but possibly with
   * binary names in place of canonical names, to a {@code Pattern} that matches exactly the {@link
   * RawSignature#toString()} of the same constructor or method. Each "$" in the signature string
   * matches either "$" or ".", because a "$" in a binary name may separate the name of a nested
   * class from the name of its enclosing class, or it may be part of a class name.
   *
   * @param signatureString the string representation of a signature
   * @return the pattern to match {@code signatureString}
   */
  public static Pattern signatureToPattern(String signatureString) {
    StringJoiner patternJoiner = new StringJoiner("[.$]", "^", "$");
    for (String part : signatureString.split("\\$", -1)) {
      patternJoiner.add(Pattern.quote(part));
    }
    @SuppressWarnings("regex:assignment") // concatenation of quoted strings and "[.$]"
    @Regex String patternString = patternJoiner.toString();
    return Pattern.compile(patternString);
  }

  /**
   * Prints information about a {@code SequenceExceptionError} that indicates a flaky test has been
   * found. Prints information to help user identify source of flakiness, including exception,
   * statement that threw the exception, the full sequence where exception was thrown, and the input
   * subsequence.
   *
   * @param explorer the test generator
   * @param e the sequence exception
   */
  private void printSequenceExceptionError(AbstractGenerator explorer, SequenceExceptionError e) {

    StringJoiner msg = new StringJoiner(Globals.lineSep);
    msg.add("");
    msg.add("");
    msg.add("ERROR: Randoop stopped because of a flaky test.");
    msg.add("");
    msg.add("This can happen when Randoop is run on methods that side-effect global state.");
    msg.add("It can also indicate a bug in Randoop.  For example, it is often a bug in");
    msg.add("Randoop if the Exception is ClassCastException and the Input Subsequence\"");
    msg.add("below compiles but does not run.");
    msg.add("See the below info and https://randoop.github.io/randoop/manual/#flaky-tests .");
    msg.add("");
    msg.add(String.format("Exception:%n  %s%n", e.getError()));
    msg.add(String.format("Statement:%n  %s%n", e.getStatement()));
    // No trailing newline needed.
    msg.add(String.format("Full sequence:%n%s", e.getSequence()));
    // No trailing newline needed.
    msg.add(String.format("Input subsequence:%n%s", e.getSubsequence().toCodeString()));

    Log.logPrintf("%s%n", msg);
    System.out.println(msg);

    if (GenInputsAbstract.log == null) {
      System.out.println("For more details, rerun with logging turned on with --log=FILENAME.");
    } else {
      System.out.println("For more details, see the log at " + GenInputsAbstract.log);
    }

    if (Log.isLoggingOn()) {

      Sequence subsequence = e.getSubsequence();

      /*
       * Get the set of operations executed since the most recent creation of the flaky subsequence
       */
      List<String> executedOperationTrace = new ArrayList<>();
      boolean flakySequenceFound = false;
      for (Sequence sequence : explorer.getAllSequences()) {
        // Look for occurrence of flaky sequence
        if (subsequence.equals(sequence)) {
          flakySequenceFound = true;
        }
        // Once flaky sequence found, collect the operations executed
        if (flakySequenceFound) {
          SIList<Statement> seqStatements = sequence.statements;
          for (Statement s : seqStatements) {
            Operation operation = s.getOperation();
            if (!operation.isNonreceivingValue()) {
              executedOperationTrace.add(operation.toString());
            }
          }
        }
      }

      if (!executedOperationTrace.isEmpty()) {
        Log.logPrintf("Operations performed since subsequence was most recently created:%n");
        for (String opName : executedOperationTrace) {
          Log.logPrintf("%s%n", opName);
        }
      } else {
        Log.logPrintf(
            "No previous occurrence of subsequence where exception was thrown:%n" + "%s%n"
            // + "Please submit an issue at https://github.com/randoop/randoop/issues/new%n"
            ,
            subsequence);
      }
      Log.logPrintf("%n");
      Log.logStackTrace(e);
    }
  }

  /**
   * Builds the test predicate that determines whether a particular sequence will be included in the
   * output based on command-line arguments. A true result means the test is a candidate for output.
   *
   * @param excludeSet the set of sequences to exclude
   * @param coveredClasses the list of classes to test for coverage
   * @param includePattern the pattern for method name inclusion
   * @return the predicate
   */
  public Predicate<ExecutableSequence> createTestOutputPredicate(
      Set<Sequence> excludeSet, Set<Class<?>> coveredClasses, Pattern includePattern) {
    if (GenInputsAbstract.dont_output_tests) {
      return new AlwaysFalse<>();
    }

    Predicate<ExecutableSequence> baseTest;
    // Base case: exclude sequences in excludeSet, keep everything else.
    baseTest = new ExcludeTestPredicate(excludeSet);
    if (includePattern != null) {
      baseTest = baseTest.and(new IncludeTestPredicate(includePattern));
    }
    if (!coveredClasses.isEmpty()) {
      baseTest = baseTest.and(new IncludeIfCoversPredicate(coveredClasses));
    }

    baseTest = baseTest.and(new ValueSizePredicate());

    // Use command-line arguments to determine which kinds of tests to output.
    Predicate<ExecutableSequence> checkTest;
    if (GenInputsAbstract.no_regression_tests && GenInputsAbstract.no_error_revealing_tests) {
      checkTest = new AlwaysFalse<>();
    } else if (GenInputsAbstract.no_regression_tests) {
      checkTest = new ErrorTestPredicate();
    } else if (GenInputsAbstract.no_error_revealing_tests) {
      checkTest = new RegressionTestPredicate();
    } else {
      checkTest = new ErrorTestPredicate().or(new RegressionTestPredicate());
    }

    Predicate<ExecutableSequence> isOutputTest = baseTest.and(checkTest);

    if (GenInputsAbstract.check_compilable) {
      JUnitCreator junitCreator =
          JUnitCreator.getTestCreator(
              junit_package_name,
              beforeAllFixtureBody,
              afterAllFixtureBody,
              beforeEachFixtureBody,
              afterEachFixtureBody);
      try (CompilableTestPredicate ctp = new CompilableTestPredicate(junitCreator, this)) {
        isOutputTest = isOutputTest.and(ctp);
      } catch (IOException e) {
        throw new RandoopBug(e);
      }
    }

    return isOutputTest;
  }

  /**
   * Creates the test check generator for this run based on the command-line arguments. The goal of
   * the generator is to produce all appropriate checks for each sequence it is applied to.
   *
   * <p>The generator always contains validity and contract checks. If regression tests are to be
   * generated, it also contains the regression checks generator.
   *
   * @param accessibility the accessibility predicate
   * @param contracts the contract checks
   * @param sideEffectFreeMethodsByType the map from types to side-effect-free methods
   * @param omitMethodsPredicate the user-supplied predicate for which methods should not be used
   *     during test generation
   * @return the {@code TestCheckGenerator} that reflects command line arguments
   */
  public static TestCheckGenerator createTestCheckGenerator(
      AccessibilityPredicate accessibility,
      ContractSet contracts,
      MultiMap<Type, TypedClassOperation> sideEffectFreeMethodsByType,
      OmitMethodsPredicate omitMethodsPredicate) {

    // Start with checking for invalid exceptions.
    TestCheckGenerator testGen =
        new ValidityCheckingGenerator(
            GenInputsAbstract.flaky_test_behavior == FlakyTestAction.HALT);

    // Extend with contract checker.
    ContractCheckingGenerator contractVisitor = new ContractCheckingGenerator(contracts);
    testGen = new ExtendGenerator(testGen, contractVisitor);

    // And, generate regression tests, unless user says not to.
    if (!GenInputsAbstract.no_regression_tests) {
      ExpectedExceptionCheckGen expectation = new ExpectedExceptionCheckGen(accessibility);

      RegressionCaptureGenerator regressionVisitor =
          new RegressionCaptureGenerator(
              expectation,
              sideEffectFreeMethodsByType,
              accessibility,
              omitMethodsPredicate,
              !GenInputsAbstract.no_regression_assertions);

      testGen = new ExtendGenerator(testGen, regressionVisitor);
    }
    return testGen;
  }

  /**
   * Print message, then print usage information, then exit.
   *
   * @param format the string format
   * @param args the arguments
   */
  private static void usage(String format, @Nullable Object... args) {
    System.out.print("ERROR: ");
    System.out.printf(format, args);
    System.out.println();
    System.out.println(options.usage());
    System.exit(-1);
  }

  /**
   * Returns the text of the given file, as a list of lines. Returns null if the {@code filename}
   * argument is null. Terminates execution if the {@code filename} file cannot be read.
   *
   * @param filename the file to read
   * @return the contents of {@code filename}, as a list of strings
   */
  private static @PolyNull List<String> getFileText(@PolyNull String filename) {
    if (filename == null) {
      return null;
    }

    try {
      return Files.readAllLines(Paths.get(filename));
    } catch (IOException e) {
      System.err.println("Unable to read " + filename);
      System.exit(1);
      throw new Error("This can't happen.", e);
    }
  }

  /**
   * Returns the JDK specification files from the {@code specifications/jdk} resources directory,
   * sorted by name.
   *
   * @throws randoop.main.RandoopBug if there is an error locating the specification files, or if
   *     there are none
   * @return the list of JDK specification files
   */
  /*package*/ List<Path> getJDKSpecificationFiles() {
    List<Path> fileList = new ArrayList<>();
    final String specificationDirectory = "/specifications/jdk/";
    Path directoryPath = getResourceDirectoryPath(specificationDirectory);

    try (DirectoryStream<Path> stream = Files.newDirectoryStream(directoryPath, "*.json")) {
      for (Path entry : stream) {
        fileList.add(entry);
      }
    } catch (IOException e) {
      throw new RandoopBug("Error reading JDK specification directory", e);
    }
    if (fileList.isEmpty()) {
      throw new RandoopBug("No JDK specification files in " + directoryPath);
    }
    // The iteration order of a DirectoryStream is unspecified.
    Collections.sort(fileList);

    return fileList;
  }

  /**
   * A cache used by {@link #getResourceDirectoryPath}, to prevent {@code
   * FileSystemAlreadyExistsException}.
   */
  private final Map<URI, FileSystem> fileSystemCache = new HashMap<>();

  /**
   * Returns the path for the resource directory, which is in a jar file or, if Randoop is run from
   * its build directory, in the file system.
   *
   * @param resourceDirectory the resource directory relative to the root of the classpath element
   *     that contains it, should start with "/"
   * @throws randoop.main.RandoopBug if an error occurs when locating the directory
   * @return the {@code Path} for the resource directory
   */
  private Path getResourceDirectoryPath(String resourceDirectory) {
    URI directoryURI;
    try {
      directoryURI = GenTests.class.getResource(resourceDirectory).toURI();
    } catch (URISyntaxException e) {
      throw new RandoopBug("Error locating directory " + resourceDirectory, e);
    }

    if (directoryURI.getScheme().equals("file")) {
      return Paths.get(directoryURI);
    }

    FileSystem fileSystem = fileSystemCache.get(directoryURI);
    if (fileSystem == null) {
      try {
        fileSystem =
            FileSystems.newFileSystem(directoryURI, Collections.<String, Object>emptyMap());
        fileSystemCache.put(directoryURI, fileSystem);
      } catch (IOException e) {
        throw new RandoopBug("Error locating directory " + resourceDirectory, e);
      }
    }

    return fileSystem.getPath(resourceDirectory);
  }

  /**
   * Returns true if the user supplied fixture code, which each generated test class contains.
   *
   * @return true if a command-line option such as {@code --junit-before-each} is set
   */
  private static boolean hasFixtureCode() {
    return GenInputsAbstract.junit_before_all != null
        || GenInputsAbstract.junit_after_all != null
        || GenInputsAbstract.junit_before_each != null
        || GenInputsAbstract.junit_after_each != null;
  }

  /**
   * Records that a sequence failed to compile.
   *
   * @param error the reason that the sequence does not compile
   */
  public void recordSequenceCompileFailure(CompilationError error) {
    uncompilableSequences.add(error);
  }

  /**
   * Returns names of classes that the given classes depend on. A class is considered a dependency
   * if it is a parameter to a method/constructor. Does not return omitted or non-accessible
   * classes. Does not return dependencies for non-accessible methods/constructors.
   *
   * @param classnames names of dependent classes
   * @param accessibility accessibility predicate
   * @return classnames of dependencies
   */
  public static Set<@ClassGetName String> getDependentClassnamesFromClassnames(
      Set<@ClassGetName String> classnames, AccessibilityPredicate accessibility) {
    Set<@ClassGetName String> dependenciesClassnames = new TreeSet<>();

    for (String classname : classnames) {
      try {
        Class<?> getDependenciesFrom = Class.forName(classname);
        for (Method method : getDependenciesFrom.getDeclaredMethods()) {
          dependenciesClassnames.addAll(getAllowedParameterTypes(method, accessibility));
        }
        for (Constructor<?> constructor : getDependenciesFrom.getConstructors()) {
          dependenciesClassnames.addAll(getAllowedParameterTypes(constructor, accessibility));
        }
      } catch (ClassNotFoundException e) {
        throw new RandoopUsageError(String.format("Cannot load class %s", classname));
      }
    }
    return dependenciesClassnames;
  }

  /**
   * Returns names of classes that methods in {@code methodlist} depend on. Does not add
   * dependencies of methods that should be omitted. Does not add classes that are not accessible or
   * should be omitted.
   *
   * @param  methodlist path to file with methods' binary names
   * @param accessibilityPredicate an accessibility predicate
   * @param omitMethods each regex indicates methods that should not be called directly in generated
   *     tests
   * @return classnames of dependencies
   */
  public static Set<@ClassGetName String> getDependentClassnamesFromMethodList(
      @Nullable Path methodlist,
      AccessibilityPredicate accessibilityPredicate,
      List<Pattern> omitMethods) {
    return getDependentClassnamesFromMethodList(
        methodlist, accessibilityPredicate, new OmitMethodsPredicate(omitMethods));
  }

  /**
   * Returns names of classes that methods in {@code methodlist} depend on. Does not add
   * dependencies of methods that should be omitted. Does not add classes that are not accessible or
   * should be omitted.
   *
   * @param methodlist path to file with methods' binary names
   * @param accessibilityPredicate an accessibility predicate
   * @param omitMethodsPredicate indicates methods that should not be called directly in generated
   *     tests
   * @return classnames of dependencies
   */
  private static Set<@ClassGetName String> getDependentClassnamesFromMethodList(
      @Nullable Path methodlist,
      AccessibilityPredicate accessibilityPredicate,
      OmitMethodsPredicate omitMethodsPredicate) {
    if (methodlist == null) {
      return Collections.emptySet();
    }
    Set<@ClassGetName String> classnames = new TreeSet<>();
    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate();
    TypedClassOperationProvider provider = new TypedClassOperationProvider(omitMethodsPredicate);
    List<TypedClassOperation> operations = null;
    try {
      operations =
          provider.getOperationsFromFile(
              methodlist,
              accessibilityPredicate,
              reflectionPredicate,
              /* operationSpecifications= */ null);
    } catch (SignatureParseException e) {
      throw new RandoopUsageError(String.format("%nError: parse exception thrown %s%n", e));
    } catch (RandoopSpecificationError e) {
      throw new RandoopUsageError(String.format("Specification Error: %s", e.getMessage()), e);
    }
    for (TypedClassOperation operation : operations) {
      AccessibleObject accessibleObject = operation.getOperation().getReflectionObject();
      if (accessibleObject instanceof Executable) {
        classnames.addAll(getAllowedParameterTypes(
            (Executable) accessibleObject, accessibilityPredicate))        ;
      }
    }
    return classnames;
  }

  /**
   * Returns the parameter types of {@code executable} if parameter type is not String
   * or primitive, should not be omitted, and is accessible by accessibility predicate.
   *
   * @param executable a method or constructor
   * @param accessibilityPredicate accessibility predicate
   * @return classnames of parameter types
   */
  private static List<@ClassGetName String> getAllowedParameterTypes(
      Executable executable,
      AccessibilityPredicate accessibilityPredicate) {
    List<@ClassGetName String> classnames = new ArrayList<>();
    if (accessibilityPredicate.isAccessible(executable)) {
      for (Class<?> parameterType : executable.getParameterTypes()) {
        String parameterName = parameterType.getName();
        if (!shouldOmitClass(parameterName)
            && !Type.forClass(parameterType).isNonreceiverType()
            && accessibilityPredicate.isAccessible(parameterType)) {
          classnames.add(parameterName);
        }
      }
    }
    return classnames;
  }
}
