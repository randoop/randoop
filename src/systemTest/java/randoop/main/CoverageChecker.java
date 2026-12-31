package randoop.main;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.fail;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.jacoco.core.analysis.IClassCoverage;
import org.jacoco.core.analysis.IMethodCoverage;
import org.jacoco.report.JavaNames;
import org.plumelib.util.ClassDeterministic;
import org.plumelib.util.StringsPlume;

/** Checks coverage for a test, managing information needed to perform the coverage checks. */
class CoverageChecker {

  /** The classes whose methods must be covered. */
  private final Set<@ClassGetName String> classnames;

  /** The number of methods that must be covered. */
  private final int minMethodsToCover;

  /** The name of the file that contains the method coverage goals, or null. */
  private @Nullable String covGoalsFile;

  /**
   * The methods that must be covered, as explicitly stated. All unmentioned methods must also be
   * covered, but this set does not contain them.
   */
  // This isn't read; the main purpose of `include()` is to remove from the other two sets.
  private final Set<String> includedMethodsGoal = new HashSet<>();

  /** The methods that must not be covered. */
  private final Set<String> excludedMethodsGoal = new HashSet<>();

  /** The methods whose coverage should be ignored. */
  private final Set<String> ignoredMethodsGoal = new HashSet<>();

  /** The major version number of the Java runtime. */
  public static final int javaVersion = getJavaVersion();

  // This is identical to bcel-util's BcelUtil.getJavaVersion.
  // Starting in Java 9, you can use `Runtime.version()`.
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

  /**
   * Create a coverage checker for the set of class names.
   *
   * @param classnames the class name set
   * @param minMethodsToCover the minimum number of methods that must be covered by this test
   */
  CoverageChecker(Set<@ClassGetName String> classnames, int minMethodsToCover) {
    this.classnames = classnames;
    this.minMethodsToCover = minMethodsToCover;
  }

  /**
   * Create a coverage checker using the classnames from the option set. All other parts of the
   * options are ignored. Assumes all declared methods of the classes under test should be covered.
   *
   * @param options the test generation options
   * @param minMethodsToCover the minimum number of methods that must be covered by this test
   */
  CoverageChecker(RandoopOptions options, int minMethodsToCover) {
    this(options.getClassnames(), minMethodsToCover);
  }

  /**
   * Create a coverage checker using the classnames from the option set, and the method exclusions
   * in the given file.
   *
   * @param options the test generation options
   * @param minMethodsToCover the minimum number of methods that must be covered by this test
   * @param covGoalsFile which methods should be covered; see {@link #methods}
   */
  static CoverageChecker fromFile(
      RandoopOptions options, int minMethodsToCover, String covGoalsFile) {
    CoverageChecker result = new CoverageChecker(options, minMethodsToCover);
    List<String> covGoals = readCovGoals(covGoalsFile);
    ClassLoader cloader = MethodHandles.lookup().lookupClass().getClassLoader();
    result.covGoalsFile = cloader.getResource("test-covgoals/" + covGoalsFile).getPath();
    result.methods(covGoals);
    return result;
  }

  /**
   * Reads a coverage-goals file from the classpath.
   *
   * @param covGoalsFile the name of a file in {@code src/systemTest/resources/test-covgoals/}
   * @return the lines of the file
   */
  static List<String> readCovGoals(String covGoalsFile) {
    ClassLoader cloader = MethodHandles.lookup().lookupClass().getClassLoader();
    String resourceName = "test-covgoals/" + covGoalsFile;
    try (InputStream in = cloader.getResourceAsStream(resourceName)) {
      if (in == null) {
        throw new Error("Resource not found on classpath: " + resourceName);
      }
      return new BufferedReader(new InputStreamReader(in, UTF_8))
          .lines()
          .collect(Collectors.toList());
    } catch (IOException e) {
      throw new Error("Problem reading resource " + resourceName, e);
    }
  }

  /**
   * Create a coverage checker using the classnames from the option set, and the given method
   * exclusions.
   *
   * @param options the test generation options
   * @param minMethodsToCover the minimum number of methods that must be covered by this test
   * @param covGoals which methods should be covered; see {@link #methods}
   */
  CoverageChecker(RandoopOptions options, int minMethodsToCover, String... covGoals) {
    this(options.getClassnames(), minMethodsToCover);
    methods(covGoals);
  }

  /**
   * Add a method name to the included method names in this checker.
   *
   * @param methodName the name to add
   */
  void include(String methodName) {
    if (includedMethodsGoal.contains(methodName)) {
      throw new Error(
          "include coverage goal is redundant (exists for broader scope) for " + methodName);
    }
    includedMethodsGoal.add(methodName);
    boolean wasExcluded = excludedMethodsGoal.remove(methodName);
    boolean wasIgnored = ignoredMethodsGoal.remove(methodName);
    if (!wasExcluded && !wasIgnored) {
      throw new Error("include coverage goal is unneeded (it's the default) for " + methodName);
    }
  }

  /**
   * Add a method name to the excluded method names in this checker.
   *
   * @param methodName the name to add
   */
  void exclude(String methodName) {
    if (excludedMethodsGoal.contains(methodName)) {
      throw new Error(
          "exclude coverage goal is redundant (exists for broader scope) for " + methodName);
    }
    includedMethodsGoal.remove(methodName);
    excludedMethodsGoal.add(methodName);
    ignoredMethodsGoal.remove(methodName);
  }

  /**
   * Add a method name to the ignored methods names in this checker.
   *
   * @param methodName the name to add
   */
  void ignore(String methodName) {
    if (ignoredMethodsGoal.contains(methodName)) {
      throw new Error(
          "ignore coverage goal is redundant (exists for broader scope) for " + methodName);
    }
    includedMethodsGoal.remove(methodName);
    excludedMethodsGoal.remove(methodName);
    ignoredMethodsGoal.add(methodName);
  }

  /** Matches digits at the end of a string. */
  private static final Pattern TRAILING_NUMBER_PATTERN = Pattern.compile("^(.*?)([0-9]+)$");

  /**
   * Add method names to be excluded, ignored, or included. For documentation, see {@link
   * #methods(List)}.
   *
   * @param covGoals method coverage goals
   */
  void methods(String... covGoals) {
    methods(Arrays.asList(covGoals));
  }

  /**
   * Add method names to be excluded, ignored, or included (included has no effect, except to
   * override/remove a previous exclusion or ignoring).
   *
   * <p>Each string consists of a signature, a space, and an action: one of the words "exclude",
   * "ignore", or "include", optionally followed by a JDK version number, optionally followed by "+"
   * or "-". For example: "java7.util7.ArrayList.readObject(java.io.ObjectInputStream) exclude". A
   * JDK version number restricts the goal to that JDK version; "+" extends it to later versions,
   * and "-" extends it to earlier versions. For example, "exclude17" applies only on JDK 17,
   * "exclude17+" applies on JDK 17 and later, and "exclude17-" applies on JDK 17 and earlier. Text
   * from "#" to the end of the string is a comment.
   *
   * <p>This format is intended to make it easy to sort the arguments.
   *
   * <p>When multiple goals apply to a single method, the most specific one takes precedence: a goal
   * with a version number and no "+" or "-" is more specific than one with "+" or "-", which is
   * more specific than one with no version number. It is an error for two equally specific goals to
   * apply to a method, or for a goal to specify the action that a less specific goal (or the
   * default, "include") already specifies.
   *
   * @param covGoals method coverage goals
   */
  void methods(List<String> covGoals) {
    methods(covGoals, javaVersion);
  }

  /**
   * Add method names to be excluded, ignored, or included, using the goals that are active for the
   * given Java version. For documentation of the format, see {@link #methods(List)}.
   *
   * @param covGoals method coverage goals
   * @param jdkVersion the major Java version whose goals to apply
   */
  void methods(List<String> covGoals, int jdkVersion) {
    // Each method in `covGoals` is either:
    // * individually specified by "include", "exclude", or "ignore"
    // * not individually specified
    // The same goes for inclusion by range and for overall inclusion (without a JDK number).

    // Key is "overall" or "range" or "individual".
    // In value, key is methodName and value is "include", "exclude", "ignore", or missing (no key).
    Map<String, Map<String, String>> covGoalsMaps = new HashMap<>();
    covGoalsMaps.put("overall", new HashMap<>());
    covGoalsMaps.put("range", new HashMap<>());
    covGoalsMaps.put("individual", new HashMap<>());

    for (String s : covGoals) {
      int hashPos = s.indexOf('#');
      if (hashPos != -1) {
        s = s.substring(0, hashPos);
      }
      s = s.trim();
      if (s.isEmpty()) {
        continue;
      }
      int spacepos = s.lastIndexOf(' ');
      if (spacepos == -1) {
        throw new Error("Bad coverage goal, lacks action at end: " + s);
      }
      String methodName = s.substring(0, spacepos);
      String action = s.substring(spacepos + 1);

      boolean orGreater = false;
      boolean orLess = false;
      if (action.endsWith("+")) {
        action = action.substring(0, action.length() - 1);
        orGreater = true;
      } else if (action.endsWith("-")) {
        action = action.substring(0, action.length() - 1);
        orLess = true;
      }

      int actionJdk;
      Matcher m = TRAILING_NUMBER_PATTERN.matcher(action);
      if (m.matches()) {
        action = m.group(1);
        actionJdk = Integer.parseInt(m.group(2));
      } else {
        if (orGreater || orLess) {
          throw new Error("Bad coverage goal, \"+\" and \"-\" may only follow a JDK number: " + s);
        }
        actionJdk = 0;
      }

      String scope;
      if (actionJdk == 0) {
        scope = "overall";
      } else if (orGreater || orLess) {
        scope = "range";
      } else {
        scope = "individual";
      }

      Map<String, String> thisCovGoals = covGoalsMaps.get(scope);

      if (actionJdk == 0
          || (jdkVersion == actionJdk)
          || (orGreater && jdkVersion > actionJdk)
          || (orLess && jdkVersion < actionJdk)) {

        String oldAction = thisCovGoals.get(methodName);
        if (oldAction != null) {
          throw new Error(
              String.format(
                  "Duplicate %s coverage goal %sfor %s",
                  scope, (actionJdk == 0 ? "" : "for JDK " + actionJdk + " "), methodName));
        }
        thisCovGoals.put(methodName, action);
      }
    }

    // Apply goals from most general to most specific.
    applyCoverageGoal(covGoalsMaps.get("overall"));
    applyCoverageGoal(covGoalsMaps.get("range"));
    applyCoverageGoal(covGoalsMaps.get("individual"));
  }

  /**
   * Apply the coverage goals specified in {@code m}.
   *
   * @param covGoals coverage goals
   */
  void applyCoverageGoal(Map<String, String> covGoals) {
    for (Map.Entry<String, String> entry : covGoals.entrySet()) {
      String methodName = entry.getKey();
      String action = entry.getValue();
      switch (action) {
        case "exclude":
          exclude(methodName);
          break;
        case "ignore":
          ignore(methodName);
          break;
        case "include":
          include(methodName);
          break;
        default:
          throw new Error("Unrecognized action " + action + " in coverage goal for " + methodName);
      }
    }
  }

  /**
   * Performs a coverage check for the given set of classes. Each declared method of a class that
   * does not satisfy {@link #isIgnoredMethod(String)} is checked for coverage. If the method occurs
   * in the excluded methods, then it must not be covered by any test. Otherwise, the method must be
   * covered by some test.
   *
   * <p>If the system property {@code randoop.method.coverage.file} is set, this also writes to that
   * file a line "covered METHOD" or "uncovered METHOD" for each declared method of each class
   * (except methods that satisfy {@link #isIgnoredMethod(String)}), regardless of the coverage
   * goals.
   *
   * @param regressionStatus the {@link TestRunStatus} from the regression tests
   * @param errorStatus the {@link TestRunStatus} from the error tests
   */
  void checkCoverage(TestRunStatus regressionStatus, TestRunStatus errorStatus) {

    int numCoveredMethods = 0;
    Set<String> missingMethods = new TreeSet<>();
    Set<String> shouldBeMissingMethods = new TreeSet<>();
    // Each element is "covered METHOD" or "uncovered METHOD".
    Set<String> methodCoverage = new TreeSet<>();

    for (String classname : classnames) {
      String canonicalClassname = classname.replace('$', '.');

      Set<String> coveredMethods = new HashSet<>();
      coveredMethods.addAll(getCoveredMethodsForClass(regressionStatus, canonicalClassname));
      coveredMethods.addAll(getCoveredMethodsForClass(errorStatus, canonicalClassname));
      numCoveredMethods += coveredMethods.size();

      Class<?> c;
      try {
        c = Class.forName(classname);
      } catch (ClassNotFoundException | NoClassDefFoundError e) {
        fail("Could not load input class" + classname + ": " + e.getMessage());
        throw new Error("unreachable");
      }

      boolean firstLine = true;
      // Deterministic order is needed because of println within the loop.
      for (Method m : ClassDeterministic.getDeclaredMethods(c)) {
        String methodname = methodName(m);
        boolean isCovered = coveredMethods.contains(jacocoMethodName(m));
        boolean isIgnored = isIgnoredMethod(methodname);
        if (!isIgnored) {
          methodCoverage.add((isCovered ? "covered " : "uncovered ") + methodname);
        }
        if (!isIgnored && !ignoredMethodsGoal.contains(methodname)) {
          if (excludedMethodsGoal.contains(methodname)) {
            if (isCovered) {
              shouldBeMissingMethods.add(methodname);
            }
          } else {
            if (!isCovered) {
              missingMethods.add(methodname);
            }
          }
        } else {
          if (firstLine) {
            System.out.println();
            firstLine = false;
          }
          System.out.println("Ignoring " + methodname + " in coverage checks");
        }
      }
    }

    String methodCoverageFile = System.getProperty("randoop.method.coverage.file");
    if (methodCoverageFile != null && !methodCoverageFile.isEmpty()) {
      try {
        Files.write(Paths.get(methodCoverageFile), methodCoverage, UTF_8);
      } catch (IOException e) {
        throw new UncheckedIOException("Problem writing " + methodCoverageFile, e);
      }
    }

    StringBuilder failureMessage = new StringBuilder();
    String totalCoveredMethodsMsg =
        String.format(
            "Covered %d methods, expected at least %d%n", numCoveredMethods, minMethodsToCover);
    if (numCoveredMethods < minMethodsToCover) {
      failureMessage.append(totalCoveredMethodsMsg);
    }
    String inFileName = "";
    if (covGoalsFile != null) {
      covGoalsFile =
          covGoalsFile.replaceFirst("/build/resources/systemTest/", "/src/systemTest/resources/");
      // Special cases for CI (Azure and CircleCI, respectively).
      if (covGoalsFile.startsWith("/__w/1/s/")) {
        covGoalsFile = covGoalsFile.substring(9);
      } else if (covGoalsFile.startsWith("/root/project/")) {
        covGoalsFile = covGoalsFile.substring(14);
      }
      inFileName = String.format(" in%n%s", covGoalsFile);
    }
    if (!missingMethods.isEmpty()) {
      failureMessage.append(
          String.format(
              "Expected methods not covered (given lines adjust goals%s):%n", inFileName));
      for (String name : missingMethods) {
        failureMessage.append(String.format("  %s exclude%d%n", name, javaVersion));
      }
    }
    if (!shouldBeMissingMethods.isEmpty()) {
      failureMessage.append(
          String.format(
              "Excluded methods that are covered (given lines adjust goals%s):%n", inFileName));
      for (String name : shouldBeMissingMethods) {
        failureMessage.append(String.format("  %s include%d%n", name, javaVersion));
      }
    }
    if (regressionStatus == null) {
      System.out.printf("No regression tests.%n");
    } else {
      System.out.printf(
          "Ran %d tests, %d succeeded.%n",
          regressionStatus.testsRun, regressionStatus.testsSucceed);
    }
    String msg = failureMessage.toString();
    if (!msg.isEmpty()) {
      fail(msg);
    } else {
      System.out.println(totalCoveredMethodsMsg);
    }
  }

  /**
   * Returns the covered methods from the given class, as extracted from the {@link
   * MethodCoverageMap} of the given {@link TestRunStatus}.
   *
   * @param testRunStatus the {@link TestRunStatus}
   * @param classname the name of the class
   */
  private Set<String> getCoveredMethodsForClass(TestRunStatus testRunStatus, String classname) {
    if (testRunStatus != null) {
      Set<String> coveredMethods = testRunStatus.coverageMap.getMethods(classname);
      if (coveredMethods != null) {
        return coveredMethods;
      }
    }
    return Collections.emptySet();
  }

  /**
   * Constructs a method signature for a {@code java.lang.reflect.Method} object, in the format that
   * is used in coverage goals.
   *
   * @param m the {@code java.lang.reflect.Method} object
   * @return the method signature for the method object
   */
  private static String methodName(Method m) {
    return methodName(m, Class::getCanonicalName);
  }

  /**
   * Constructs a method signature for a {@code java.lang.reflect.Method} object in a format that
   * matches the name construction in {@link MethodCoverageMap#getMethodName(JavaNames,
   * IClassCoverage, IMethodCoverage)}.
   *
   * <p>JaCoCo writes each "$" in a type name as ".", even a "$" that is part of an identifier. It
   * does not change a "$" in the method's own name.
   *
   * @param m the {@code java.lang.reflect.Method} object
   * @return the method signature that JaCoCo uses for the method object
   */
  private static String jacocoMethodName(Method m) {
    // Unlike getCanonicalName(), getTypeName() is non-null for a local or anonymous class.
    return methodName(m, c -> c.getTypeName().replace('$', '.'));
  }

  /**
   * Constructs a method signature for a {@code java.lang.reflect.Method} object.
   *
   * @param m the {@code java.lang.reflect.Method} object
   * @param typeName converts the declaring class and each parameter type to a string
   * @return the method signature for the method object
   */
  private static String methodName(Method m, Function<Class<?>, String> typeName) {
    List<String> params = new ArrayList<>();
    for (Class<?> paramType : m.getParameterTypes()) {
      params.add(typeName.apply(paramType));
    }
    return typeName.apply(m.getDeclaringClass())
        + "."
        + m.getName()
        + "("
        + StringsPlume.join(", ", params)
        + ")";
  }

  /**
   * Pattern for excluding method names from coverage checks. Excludes JaCoCo, Java private access
   * inner class methods, and {@code hashCode()}.
   */
  private static final Pattern IGNORE_PATTERN =
      Pattern.compile("\\$jacocoInit|access\\$\\d+|(\\.hashCode\\(\\)$)");

  /**
   * Returns true if the given method name should be ignored during the coverage check.
   *
   * @param methodname the method name
   * @return true if the method should be ignored, false otherwise
   */
  private boolean isIgnoredMethod(String methodname) {
    Matcher matcher = IGNORE_PATTERN.matcher(methodname);
    return matcher.find();
  }
}
