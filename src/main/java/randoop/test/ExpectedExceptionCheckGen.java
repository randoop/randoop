package randoop.test;

import static randoop.main.GenInputsAbstract.BehaviorType.EXPECTED;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Executable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import randoop.ExceptionalExecution;
import randoop.compile.SequenceCompiler;
import randoop.main.ExceptionBehaviorClassifier;
import randoop.main.GenInputsAbstract;
import randoop.operation.NonreceiverTerm;
import randoop.operation.TypedOperation;
import randoop.reflection.AccessibilityPredicate;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;
import randoop.types.Type;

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

  /** The simple name of the class that {@link #catchClauseSource} creates. */
  private static final String CATCH_CLAUSE_CLASS = "RandoopCatchClause";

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
              // Do not create a class file: stop after the phase that checks each `catch` clause.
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
    return createExceptionCheck(
        e, eseq.sequence, statementIndex, accessibility, Collections.emptyList(), enforce);
  }

  /**
   * Returns a check for an exception that a statement throws. The {@code catch} clause usually
   * names the nearest accessible superclass of the exception's class. However, if the thrown
   * exception is checked, then the {@code catch} clause names {@code Exception} (or {@code
   * Throwable} if the thrown exception is not an {@code Exception}) in each of these cases:
   *
   * <ul>
   *   <li>The compiler rejects a {@code catch} clause that names the nearest accessible superclass,
   *       because the statement does not declare the exception.
   *   <li>Some class in {@code requiredClasses} is not a superclass of the nearest accessible
   *       superclass, so the {@code catch} block uses the caught exception. The compiler accepts a
   *       {@code catch} clause for {@code Exception} or {@code Throwable} even if {@link
   *       randoop.output.FailingAssertionCommentWriter} comments out the statement.
   * </ul>
   *
   * <p>An {@link ExpectedExceptionCheck} also tests the exception's class in each of these cases:
   *
   * <ul>
   *   <li>The {@code catch} clause names {@code Exception} or {@code Throwable}, and the statement
   *       does not declare the exception.
   *   <li>The {@code catch} clause catches {@code AssertionError}, which the generated test throws
   *       if the statement does not throw an exception.
   *   <li>Some class in {@code requiredClasses} is not a superclass of the class that the {@code
   *       catch} clause names. The {@code catch} clause then catches exceptions that do not satisfy
   *       the specification that requires that class.
   * </ul>
   *
   * @param exception the exception that the statement throws
   * @param sequence the sequence that contains the statement
   * @param statementIndex the position of the statement in {@code sequence}
   * @param accessibility a predicate that is true of each class that the generated test can name
   * @param requiredClasses for each specification that requires the statement to throw an
   *     exception, the exception class that the specification names, which is {@code exception}'s
   *     class or a superclass of it
   * @param enforce if true, return an {@link ExpectedExceptionCheck}; if false, return an {@link
   *     EmptyExceptionCheck}
   * @return a check for {@code exception}
   */
  /*package*/ static ExceptionCheck createExceptionCheck(
      Throwable exception,
      Sequence sequence,
      int statementIndex,
      AccessibilityPredicate accessibility,
      List<Class<?>> requiredClasses,
      boolean enforce) {
    Class<?> catchClass = nearestAccessibleSuperclass(exception.getClass(), accessibility);
    boolean checkClass = false;
    for (Class<?> requiredClass : requiredClasses) {
      checkClass |= !requiredClass.isAssignableFrom(catchClass);
    }
    if (exception instanceof RuntimeException || exception instanceof Error) {
      // The compiler accepts every `catch` clause for an unchecked exception.
    } else if (catchClass.isAssignableFrom(Exception.class)) {
      TypedOperation operation = sequence.getStatement(statementIndex).getOperation();
      checkClass |= !isDeclared(exception.getClass(), operation);
    } else if (checkClass || !isCatchable(catchClass, sequence, statementIndex)) {
      checkClass = true;
      catchClass = exception instanceof Exception ? Exception.class : Throwable.class;
    }
    // If the statement does not throw an exception, then the `try` block throws an AssertionError,
    // which the `catch` block must rethrow.
    checkClass |= catchClass.isAssignableFrom(AssertionError.class);
    String catchClassName = catchClass.getCanonicalName();
    assert catchClassName != null
        : "@AssumeAssertion(nullness): nearestAccessibleSuperclass ensures it is non-null";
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
      Class<?> superclass = c.getSuperclass();
      assert superclass != null
          : "@AssumeAssertion(nullness): Object is accessible and has a canonical name";
      c = superclass;
    }
    return c;
  }

  /**
   * Returns true if the method or constructor that an operation calls declares an exception.
   *
   * @param exceptionClass the class of an exception that {@code operation} throws
   * @param operation an operation
   * @return true if {@code operation} declares {@code exceptionClass} or a superclass of it
   */
  private static boolean isDeclared(Class<?> exceptionClass, TypedOperation operation) {
    AccessibleObject callee = operation.getOperation().getReflectionObject();
    if (!(callee instanceof Executable)) {
      return false;
    }
    for (Class<?> declared : ((Executable) callee).getExceptionTypes()) {
      if (declared.isAssignableFrom(exceptionClass)) {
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
   * @param catchClass a checked exception class that has a canonical name
   * @param sequence the sequence that contains the statement
   * @param statementIndex the position of the statement in {@code sequence}
   * @return true if a {@code catch} clause for {@code catchClass} compiles
   */
  private static boolean isCatchable(Class<?> catchClass, Sequence sequence, int statementIndex) {
    return catchable.computeIfAbsent(
        catchClauseSource(catchClass, sequence, statementIndex),
        source -> compiler.getCompilationError(CATCH_CLAUSE_CLASS, source) == null);
  }

  /**
   * Returns the source code of a class that contains a {@code try} statement. The {@code try} block
   * contains only one statement of a sequence. The result depends on the operation of the statement
   * and on the types of its inputs, but not on the values of its inputs or on its position in the
   * sequence. Therefore, few distinct results exist, and {@link #catchable} is effective.
   *
   * @param catchClass a checked exception class that has a canonical name
   * @param sequence the sequence that contains the statement
   * @param statementIndex the position of the statement in {@code sequence}
   * @return the source code of a class that contains a {@code catch} clause for {@code catchClass}
   */
  /*package*/ static String catchClauseSource(
      Class<?> catchClass, Sequence sequence, int statementIndex) {
    // A sequence that creates each input and then executes the statement.
    Sequence canonical = new Sequence();
    // Each input is a formal parameter, so its value does not matter.
    StringJoiner parameters = new StringJoiner(", ", "(", ")");
    for (Variable input : sequence.getInputs(statementIndex)) {
      Type type = input.getType();
      canonical = canonical.extend(createInitialization(type));
      parameters.add(type.getFqName() + " " + canonical.getLastVariable().getName());
    }
    int numInputs = canonical.size();
    List<Variable> inputs = new ArrayList<>(numInputs);
    for (int i = 0; i < numInputs; i++) {
      inputs.add(canonical.getVariable(i));
    }
    canonical = canonical.extend(sequence.getStatement(statementIndex), inputs);

    String packageName = GenInputsAbstract.junit_package_name;
    StringBuilder source = new StringBuilder();
    if (packageName != null) {
      source.append("package ").append(packageName).append("; ");
    }
    source.append("class ").append(CATCH_CLAUSE_CLASS).append(" { void test").append(parameters);
    // The package might contain a class named `Throwable`.
    source.append(" throws java.lang.Throwable { try { ");
    canonical.appendCode(source, numInputs);
    source.append(" } catch (").append(catchClass.getCanonicalName()).append(" e) { } } }");
    return source.toString();
  }

  /**
   * Returns an operation that initializes a variable of exactly the given type. By contrast, {@link
   * TypedOperation#createNullOrZeroInitializationForType} creates a variable of a primitive type
   * when its argument is a boxed type.
   *
   * @param type a type other than {@code void}
   * @return an operation that initializes a variable of type {@code type}
   */
  private static TypedOperation createInitialization(Type type) {
    return type.isPrimitive()
        ? TypedOperation.createNullOrZeroInitializationForType(type)
        : TypedOperation.createNonreceiverInitialization(new NonreceiverTerm(type, null));
  }
}
