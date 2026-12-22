package randoop.test;

import static randoop.main.GenInputsAbstract.BehaviorType.EXPECTED;

import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.List;
import randoop.ExceptionalExecution;
import randoop.main.ExceptionBehaviorClassifier;
import randoop.operation.CallableOperation;
import randoop.operation.ConstructorCall;
import randoop.operation.MethodCall;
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

    String catchClassName = getCatchClassName(e, eseq.sequence, statementIndex, accessibility);

    if (ExceptionBehaviorClassifier.classify(exec, eseq) == EXPECTED) {
      return new ExpectedExceptionCheck(e, statementIndex, catchClassName);
    } else {
      return new EmptyExceptionCheck(e, statementIndex, catchClassName);
    }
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
   * Returns the canonical name of a class that a {@code catch} clause can use to catch an exception
   * that a statement throws. It is the nearest accessible superclass of the exception's class,
   * unless the compiler would reject a {@code catch} clause for that class because the statement
   * does not declare it. In that case, it is {@code java.lang.Exception}, or {@code
   * java.lang.Throwable} if the exception is not an {@code Exception}.
   *
   * @param exception the exception that the statement throws
   * @param sequence the sequence that contains the statement
   * @param statementIndex the position of the statement in {@code sequence}
   * @param accessibility the result satisfies this predicate
   * @return the canonical name of a class that can catch {@code exception}
   */
  @SuppressWarnings("nullness:return") // a catch class always has a name
  /*package*/ static String getCatchClassName(
      Throwable exception,
      Sequence sequence,
      int statementIndex,
      AccessibilityPredicate accessibility) {
    Class<?> catchClass = nearestAccessibleSuperclass(exception.getClass(), accessibility);
    if (!isCatchable(catchClass, sequence, statementIndex)) {
      catchClass = exception instanceof Exception ? Exception.class : Throwable.class;
    }
    return catchClass.getCanonicalName();
  }

  /**
   * Returns true if a {@code catch} clause for the given class compiles when the {@code try} block
   * contains only the given statement. See <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-11.html#jls-11.2.3">JLS section
   * 11.2.3</a>.
   *
   * @param catchClass {@code Throwable} or a subclass of it
   * @param sequence the sequence that contains the statement
   * @param statementIndex the position of the statement in {@code sequence}
   * @return true if a {@code catch} clause for {@code catchClass} compiles
   */
  private static boolean isCatchable(Class<?> catchClass, Sequence sequence, int statementIndex) {
    if (RuntimeException.class.isAssignableFrom(catchClass)
        || Error.class.isAssignableFrom(catchClass)
        || catchClass.isAssignableFrom(Exception.class)) {
      return true;
    }
    for (Type declared : declaredExceptions(sequence, statementIndex)) {
      // If `declared` is a type variable, the compiler might infer an unchecked exception for it.
      if (declared instanceof Class) {
        Class<?> declaredClass = (Class<?>) declared;
        if (declaredClass.isAssignableFrom(catchClass)
            || catchClass.isAssignableFrom(declaredClass)) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Returns the exception types that, according to the compiler, a statement can throw.
   *
   * @param sequence the sequence that contains the statement
   * @param statementIndex the position of the statement in {@code sequence}
   * @return the types in the {@code throws} clause of the method or constructor that the statement
   *     calls. The result is empty if the statement does not call a method or constructor, or if
   *     this method cannot determine the {@code throws} clause.
   */
  private static Type[] declaredExceptions(Sequence sequence, int statementIndex) {
    CallableOperation operation =
        sequence.getStatement(statementIndex).getOperation().getOperation();
    if (operation instanceof ConstructorCall) {
      return ((ConstructorCall) operation).getConstructor().getGenericExceptionTypes();
    }
    if (!(operation instanceof MethodCall)) {
      return new Type[0];
    }
    Method method = ((MethodCall) operation).getMethod();
    if (!operation.isStatic()) {
      // The compiler uses the throws clause of the method in the receiver variable's class, which
      // can declare fewer exceptions than the method that it overrides.
      List<Variable> inputs = sequence.getInputs(statementIndex);
      Class<?> receiverClass = inputs.get(0).getType().getRuntimeClass();
      try {
        method = receiverClass.getMethod(method.getName(), method.getParameterTypes());
      } catch (NoSuchMethodException e) {
        // The method is not public.  Use its own throws clause.
      }
    }
    // A bridge method has the throws clause of the overridden method, not the overriding one.
    return method.isBridge() ? new Type[0] : method.getGenericExceptionTypes();
  }

  /**
   * Returns the canonical name for the nearest public class that will catch an exception with the
   * given class.
   *
   * @param c the exception class
   * @return the nearest public accessible, c or a superclass of c
   */
  @SuppressWarnings("nullness:return") // a catch class always has a name
  public static String getCatchClassName(Class<? extends Throwable> c) {
    Class<?> catchClass = nearestAccessibleSuperclass(c, AccessibilityPredicate.IS_PUBLIC);
    return catchClass.getCanonicalName();
  }
}
