package randoop.test;

import static randoop.main.GenInputsAbstract.BehaviorType.EXPECTED;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Executable;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.StringJoiner;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.ExceptionalExecution;
import randoop.compile.SequenceCompiler;
import randoop.main.ExceptionBehaviorClassifier;
import randoop.main.GenInputsAbstract;
import randoop.operation.TypedOperation;
import randoop.reflection.AccessibilityPredicate;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;

/**
 * A check generator that when given an exception, generates either an {@code
 * ExpectedExceptionCheck} object or an {@code EmptyExceptionCheck}. Resulting tests only enforce
 * expected matching exceptions.
 *
 * @see
 *     randoop.test.RegressionCaptureGenerator#generateTestChecks(randoop.sequence.ExecutableSequence)
 */
public class ExpectedExceptionCheckGen {

  /**
   * The result of {@link #isCatchable} for each source code that it compiled. The result depends
   * only on the source code.
   */
  private static final Map<String, Boolean> catchable = new HashMap<>();

  /** Determines whether a {@code catch} clause compiles. */
  @SuppressWarnings("resourceleak:required.method.not.called") // used until Randoop exits
  private static final SequenceCompiler compiler =
      new SequenceCompiler(
          Arrays.asList(
              "-Xmaxerrs",
              "1",
              "-implicit:none",
              "-proc:none",
              "-Xlint:none",
              // Do not write a class file: stop after the phase that checks each `catch` clause.
              // Java 8 uses the first name of the option, and later versions use the second one.
              "-XDshouldStopPolicyIfNoError=FLOW",
              "-XDshould-stop.ifNoError=FLOW"));

  /** A predicate to determine accessibility of exception classes. */
  private final AccessibilityPredicate accessibility;

  /**
   * Create an object that generates expected exception checks for exceptions that satisfy the given
   * predicate, and empty exception checks for others.
   *
   * @param accessibility a predicate to determine accessibility of exception classes
   */
  public ExpectedExceptionCheckGen(AccessibilityPredicate accessibility) {
    this.accessibility = accessibility;
  }

  /**
   * Constructs an {@code ExceptionCheck} for the given exception and statement based on criteria of
   * this generator.
   *
   * @param exec the exception outcome of executing the statement in a sequence
   * @param eseq the sequence where exception occurred
   * @param statementIndex the position of the statement in the sequence
   * @return an {@code ExpectedExceptionCheck} object for exception and statement if exception is
   *     checked, and an {@code EmptyExceptionCheck} otherwise
   */
  /*package*/ ExceptionCheck getExceptionCheck(
      ExceptionalExecution exec, ExecutableSequence eseq, int statementIndex) {
    Throwable e = exec.getException();
    boolean enforce = ExceptionBehaviorClassifier.classify(exec, eseq) == EXPECTED;
    return createExceptionCheck(e, eseq.sequence, statementIndex, accessibility, enforce);
  }

  /**
   * Returns a check for an exception that a statement throws. The {@code catch} clause names the
   * nearest accessible superclass of the exception's class, unless the compiler rejects that clause
   * because the statement does not declare the exception. In that case, the {@code catch} clause
   * names {@code Exception} (or {@code Throwable} if the exception is not an {@code Exception}).
   *
   * <p>If the {@code catch} clause names {@code Exception} or {@code Throwable} and the statement
   * does not declare the exception, then an {@link ExpectedExceptionCheck} also tests the
   * exception's class.
   *
   * @param exception the exception that the statement throws
   * @param sequence the sequence that contains the statement
   * @param statementIndex the position of the statement in {@code sequence}
   * @param accessibility a predicate that is true of each class that the generated test can name
   * @param enforce if true, return an {@link ExpectedExceptionCheck}; if false, return an {@link
   *     EmptyExceptionCheck}
   * @return a check for {@code exception}
   */
  /*package*/ static ExceptionCheck createExceptionCheck(
      Throwable exception,
      Sequence sequence,
      int statementIndex,
      AccessibilityPredicate accessibility,
      boolean enforce) {
    Class<?> catchClass = nearestAccessibleSuperclass(exception.getClass(), accessibility);
    boolean checkClass;
    if (exception instanceof RuntimeException || exception instanceof Error) {
      checkClass = false;
    } else if (catchClass.isAssignableFrom(Exception.class)) {
      TypedOperation operation = sequence.getStatement(statementIndex).getOperation();
      checkClass = !isDeclared(exception.getClass(), catchClass, operation);
    } else {
      checkClass = !isCatchable(catchClass.getCanonicalName(), sequence, statementIndex);
      if (checkClass) {
        catchClass = exception instanceof Exception ? Exception.class : Throwable.class;
      }
    }
    @SuppressWarnings("nullness:assignment") // nearestAccessibleSuperclass ensures it is non-null
    String catchClassName = catchClass.getCanonicalName();
    return enforce
        ? new ExpectedExceptionCheck(exception, statementIndex, catchClassName, checkClass)
        : new EmptyExceptionCheck(exception, statementIndex, catchClassName);
  }

  /**
   * Returns the nearest superclass that is accessible and has a canonical name -- usually the
   * argument itself.
   *
   * @param c the class for which superclass is needed
   * @param accessibility only superclasses satisfying this predicate may be returned
   * @return the nearest accessible class with a canonical name that is the argument or a superclass
   */
  private static Class<?> nearestAccessibleSuperclass(
      Class<?> c, AccessibilityPredicate accessibility) {
    while (!accessibility.isAccessible(c) || c.getCanonicalName() == null) {
      c = c.getSuperclass();
    }
    assert c != null : "@AssumeAssertion(nullness): Object is accessible";
    return c;
  }

  /**
   * Returns true if the method or constructor that an operation calls declares an exception that a
   * {@code catch} clause for {@code Exception} or {@code Throwable} catches.
   *
   * <p>If a test cannot name the exception's class, then a declaration of {@code Exception} or
   * {@code Throwable} does not count, because it says nothing about that class.
   *
   * @param exceptionClass the class of an exception that {@code operation} throws
   * @param catchClass the nearest accessible superclass of {@code exceptionClass}; is {@code
   *     Exception} or {@code Throwable}
   * @param operation an operation
   * @return true if {@code operation} declares {@code exceptionClass} or a superclass of it
   */
  private static boolean isDeclared(
      Class<?> exceptionClass, Class<?> catchClass, TypedOperation operation) {
    AccessibleObject callee = operation.getOperation().getReflectionObject();
    if (!(callee instanceof Executable)) {
      return false;
    }
    for (Class<?> declared : ((Executable) callee).getExceptionTypes()) {
      if (declared.isAssignableFrom(exceptionClass)
          && (exceptionClass == catchClass || !declared.isAssignableFrom(catchClass))) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if a {@code catch} clause for a checked exception compiles when the {@code try}
   * block contains only one statement. The compiler rejects the clause if, according to the
   * declarations that the compiler uses, the statement cannot throw the exception.
   *
   * @param catchClassName the canonical name of a checked exception class
   * @param sequence the sequence that contains the statement
   * @param statementIndex the position of the statement in {@code sequence}
   * @return true if a {@code catch} clause for {@code catchClassName} compiles
   */
  private static boolean isCatchable(
      @Nullable String catchClassName, Sequence sequence, int statementIndex) {
    // Each input is a formal parameter, so its value does not matter.
    StringJoiner parameters = new StringJoiner(", ", "(", ")");
    for (Variable input : new LinkedHashSet<>(sequence.getInputs(statementIndex))) {
      parameters.add(input.getType().getFqName() + " " + input.getName());
    }
    String packageName = GenInputsAbstract.junit_package_name;
    String className = "RandoopCatchClause";
    StringBuilder source = new StringBuilder();
    if (packageName != null) {
      source.append("package ").append(packageName).append("; ");
    }
    source.append("class ").append(className).append(" { void test").append(parameters);
    source.append(" throws Throwable { try { ");
    sequence.appendCode(source, statementIndex);
    source.append(" } catch (").append(catchClassName).append(" e) { } } }");
    return catchable.computeIfAbsent(
        source.toString(), code -> compiler.isCompilable(packageName, className, code));
  }
}
