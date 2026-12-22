package randoop.test;

import static randoop.main.GenInputsAbstract.BehaviorType.EXPECTED;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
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
    boolean enforce = ExceptionBehaviorClassifier.classify(exec, eseq) == EXPECTED;
    return createExceptionCheck(e, eseq.sequence, statementIndex, accessibility, enforce);
  }

  /**
   * Returns a check for an exception that a statement throws. The {@code catch} clause names the
   * nearest accessible superclass of the exception's class, unless the compiler might reject that
   * clause because the statement does not declare the exception. In that case, the {@code catch}
   * clause names {@code Exception} (or {@code Throwable} if the exception is not an {@code
   * Exception}), and an {@link ExpectedExceptionCheck} also tests the exception's class.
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
    boolean checkClass = false;
    if (!isCatchable(catchClass, sequence, statementIndex)) {
      catchClass = exception instanceof Exception ? Exception.class : Throwable.class;
      checkClass = true;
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
   * Returns true if a {@code catch} clause for a class is certain to compile when the {@code try}
   * block contains only one statement. See <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-11.html#jls-11.2.3">JLS section
   * 11.2.3</a>.
   *
   * @param catchClass {@code Throwable} or a subclass of it
   * @param sequence the sequence that contains the statement
   * @param statementIndex the position of the statement in {@code sequence}
   * @return true if a {@code catch} clause for {@code catchClass} is certain to compile
   */
  private static boolean isCatchable(Class<?> catchClass, Sequence sequence, int statementIndex) {
    if (RuntimeException.class.isAssignableFrom(catchClass)
        || Error.class.isAssignableFrom(catchClass)
        || catchClass.isAssignableFrom(Exception.class)) {
      return true;
    }
    try {
      Collection<? extends Executable> declarations = declarations(sequence, statementIndex);
      return !declarations.isEmpty()
          && declarations.stream().allMatch(d -> declaresException(d, catchClass));
    } catch (LinkageError | TypeNotPresentException e) {
      // A class that some declaration mentions is not on the classpath.
      return false;
    }
  }

  /**
   * Returns true if the {@code throws} clause of a method or constructor permits a {@code catch}
   * clause for a checked exception.
   *
   * @param executable a method or constructor
   * @param catchClass a checked exception class
   * @return true if {@code executable} declares a subclass or superclass of {@code catchClass}
   */
  private static boolean declaresException(Executable executable, Class<?> catchClass) {
    Class<?>[] erasures = executable.getExceptionTypes();
    Type[] types = executable.getGenericExceptionTypes();
    for (int i = 0; i < erasures.length; i++) {
      // If types[i] is a type variable, then erasures[i] is its bound, and the compiler might infer
      // any subtype of the bound (or RuntimeException, if that satisfies the bound).
      if (catchClass.isAssignableFrom(erasures[i])
          || (types[i] instanceof Class && erasures[i].isAssignableFrom(catchClass))) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the declarations whose {@code throws} clauses the compiler might use for a statement.
   *
   * <p>For a call to an instance method, the result is the declarations in the class of the
   * receiver variable and in its supertypes, except those that another one overrides. The result
   * can contain more than one method, for example if the receiver variable's class inherits the
   * method from two interfaces. The result does not contain a bridge method, because the {@code
   * throws} clause of a bridge method can differ from that of the method that the compiler uses.
   *
   * @param sequence the sequence that contains the statement
   * @param statementIndex the position of the statement in {@code sequence}
   * @return the methods or constructors that the statement might call, according to the compiler;
   *     is empty if the statement does not call a method or constructor
   */
  private static Collection<? extends Executable> declarations(
      Sequence sequence, int statementIndex) {
    CallableOperation operation =
        sequence.getStatement(statementIndex).getOperation().getOperation();
    if (operation instanceof ConstructorCall) {
      return Collections.singleton(((ConstructorCall) operation).getConstructor());
    }
    if (!(operation instanceof MethodCall)) {
      return Collections.emptySet();
    }
    Method method = ((MethodCall) operation).getMethod();
    if (operation.isStatic()) {
      return Collections.singleton(method);
    }

    Set<Method> candidates = new LinkedHashSet<>();
    // The search below does not find a method of Object if the receiver's type is an interface.
    candidates.add(method);
    Variable receiver = sequence.getInputs(statementIndex).get(0);
    for (Class<?> c : supertypes(receiver.getType().getRuntimeClass())) {
      for (Method m : c.getDeclaredMethods()) {
        if (!Modifier.isPrivate(m.getModifiers())
            && !Modifier.isStatic(m.getModifiers())
            && mightOverride(m, method)) {
          candidates.add(m);
        }
      }
    }
    candidates.removeIf(Method::isBridge);
    Set<Method> result = new LinkedHashSet<>(candidates);
    result.removeIf(m -> candidates.stream().anyMatch(other -> overrides(other, m)));
    return Collections.unmodifiableSet(result);
  }

  /**
   * Returns true if one instance method is certain to override another.
   *
   * @param overrider a non-private instance method
   * @param overridden a non-private instance method with the same name as {@code overrider}
   * @return true if {@code overrider} has the same parameter types as {@code overridden}, and its
   *     class is a proper subtype of that of {@code overridden}
   */
  private static boolean overrides(Method overrider, Method overridden) {
    Class<?> subtype = overrider.getDeclaringClass();
    Class<?> supertype = overridden.getDeclaringClass();
    return subtype != supertype
        && supertype.isAssignableFrom(subtype)
        && Arrays.equals(overrider.getParameterTypes(), overridden.getParameterTypes());
  }

  /**
   * Returns a class and all its superclasses and superinterfaces.
   *
   * @param c a class or interface
   * @return {@code c} and all its supertypes
   */
  private static Set<Class<?>> supertypes(Class<?> c) {
    Set<Class<?>> result = new LinkedHashSet<>();
    result.add(c);
    Class<?> superclass = c.getSuperclass();
    if (superclass != null) {
      result.addAll(supertypes(superclass));
    }
    for (Class<?> superinterface : c.getInterfaces()) {
      result.addAll(supertypes(superinterface));
    }
    return result;
  }

  /**
   * Returns true if one method has the same name and erasure as another, or could have a different
   * erasure because it overrides the other in a subtype that instantiates a type variable.
   *
   * @param overrider a method
   * @param overridden a method
   * @return true if the signature of {@code overrider} permits it to override {@code overridden}
   */
  private static boolean mightOverride(Method overrider, Method overridden) {
    Class<?>[] subParameters = overrider.getParameterTypes();
    Class<?>[] parameters = overridden.getParameterTypes();
    if (!overrider.getName().equals(overridden.getName())
        || subParameters.length != parameters.length) {
      return false;
    }
    Type[] genericParameters = overridden.getGenericParameterTypes();
    for (int i = 0; i < parameters.length; i++) {
      // A bridge method has no information about type variables.
      boolean canDiffer = overridden.isBridge() || !(genericParameters[i] instanceof Class);
      if (subParameters[i] != parameters[i]
          && !(canDiffer && parameters[i].isAssignableFrom(subParameters[i]))) {
        return false;
      }
    }
    return true;
  }
}
