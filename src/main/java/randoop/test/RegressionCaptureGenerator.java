package randoop.test;

import static randoop.contract.PrimValue.EqualityMode.EQUALSEQUALS;
import static randoop.contract.PrimValue.EqualityMode.EQUALSMETHOD;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.StringsPlume;
import randoop.ExceptionalExecution;
import randoop.ExecutionOutcome;
import randoop.NormalExecution;
import randoop.NotExecuted;
import randoop.condition.RandoopSpecificationError;
import randoop.contract.EnumValue;
import randoop.contract.IsNotNull;
import randoop.contract.IsNull;
import randoop.contract.ObjectContract;
import randoop.contract.ObserverEqArray;
import randoop.contract.ObserverEqValue;
import randoop.contract.PrimValue;
import randoop.main.RandoopBug;
import randoop.operation.MethodCall;
import randoop.operation.TypedClassOperation;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.OmitMethodsPredicate;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Statement;
import randoop.sequence.Value;
import randoop.sequence.Variable;
import randoop.types.ExplicitTypeVariable;
import randoop.types.PrimitiveTypes;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeVariable;
import randoop.util.Log;
import randoop.util.MultiMap;
import randoop.util.Util;

/**
 * A {@code TestCheckGenerator} that records regression checks on the values created by the
 * sequence.
 *
 * <p>NOTES:
 *
 * <ul>
 *   <li>Only creates checks over values whose type is primitive or String.
 *   <li>Does not create checks for Strings that contain the string ";@" as this is a good
 *       indication that at least part of the String came from a call of Object.toString() (e.g.
 *       "[[Ljava.lang.Object;@5780d9]" is the string representation of a list containing one
 *       Object).
 * </ul>
 */
public final class RegressionCaptureGenerator extends TestCheckGenerator {

  /** The generator for expected exceptions. */
  private final ExpectedExceptionCheckGen exceptionExpectation;

  /** The map from a type to the set of side-effect-free operations for the type. */
  private final MultiMap<Type, TypedClassOperation> sideEffectFreeMethodsByType;

  /** The accessibility predicate. */
  private final AccessibilityPredicate isAccessible;

  /** The user-supplied predicate for methods that should not be called. */
  private final OmitMethodsPredicate omitMethodsPredicate;

  /**
   * If true, include regression assertions. If false, no assertions are added for sequences whose
   * execution is NormalExecution.
   */
  private final boolean includeAssertions;

  /** The maximum length (inclusive) of arrays in generated tests. */
  private static final int MAX_ARRAY_LENGTH = 25;

  /**
   * Create a RegressionCaptureGenerator.
   *
   * @param exceptionExpectation the generator for expected exceptions
   * @param sideEffectFreeMethodsByType the map from a type to the side-effect-free operations for
   *     the type; assertions may call these methods
   * @param isAccessible the accessibility predicate
   * @param omitMethodsPredicate the user-supplied predicate for methods that should not be called
   * @param includeAssertions if true, include regression assertions
   */
  public RegressionCaptureGenerator(
      ExpectedExceptionCheckGen exceptionExpectation,
      MultiMap<Type, TypedClassOperation> sideEffectFreeMethodsByType,
      AccessibilityPredicate isAccessible,
      OmitMethodsPredicate omitMethodsPredicate,
      boolean includeAssertions) {
    super();
    this.exceptionExpectation = exceptionExpectation;
    this.sideEffectFreeMethodsByType = sideEffectFreeMethodsByType;
    this.isAccessible = isAccessible;
    this.omitMethodsPredicate = omitMethodsPredicate;
    this.includeAssertions = includeAssertions;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Iterates over all statements of the sequence to create regression assertions. If visitor is
   * set to include assertions, then assertions are generated for both normal execution and
   * exceptions. A try-catch block is always generated for exceptions, but whether assertions are
   * included is determined by the {@link ExpectedExceptionCheckGen} given when creating this
   * visitor.
   *
   * @throws Error if any statement is not executed, or exception occurs before last statement
   */
  @Override
  public RegressionChecks generateTestChecks(ExecutableSequence eseq)
      throws RandoopSpecificationError {

    List<Check> checks = new ArrayList<>();
    ExceptionCheck exceptionCheck = null;

    int size = eseq.sequence.size();
    int finalIndex = size - 1;

    // Capture checks for each value created/returned by a statement.
    // Does not currently capture checks for values side-effected by a statement.
    for (int i = 0; i < size; i++) {

      Statement statement = eseq.sequence.getStatement(i);
      ExecutionOutcome result = eseq.getResult(i);
      if (result instanceof NotExecuted) {
        throw new Error("Abnormal execution in sequence: " + eseq);
      } else if (result instanceof NormalExecution) {
        if (includeAssertions) {
          NormalExecution execution = (NormalExecution) result;
          // If value is like x in "int x = 3" don't capture checks.  There is nothing interesting
          // to assert, and the statement might not even appear in the output because the RHS might
          // get inlined at uses.
          if (statement.isNonreceivingInitialization()) {
            continue;
          }

          // If value's type is void (i.e. its statement is a void-return method call),
          // don't capture checks (nothing interesting).
          Type outputType = statement.getOutputType();
          if (outputType.isVoid()) {
            continue;
          }

          Object runtimeValue = execution.getRuntimeValue();

          Variable var = eseq.sequence.getVariable(i);

          if (runtimeValue == null) {
            checks.add(new ObjectCheck(new IsNull(), var));
          } else if (PrimitiveTypes.isBoxedPrimitive(runtimeValue.getClass())
              || runtimeValue.getClass().equals(String.class)) {
            if (Value.isUnassertableString(runtimeValue)) {
              continue;
            }
            // System.out.printf("Adding objectcheck %s to seq %08X%n", poc, s.seq_id());
            PrimValue.EqualityMode equalityMode;
            if (var.getType().isPrimitive() || var.getType().isBoxedPrimitive()) {
              equalityMode = EQUALSEQUALS;
            } else {
              equalityMode = EQUALSMETHOD;
            }

            ObjectCheck oc = new ObjectCheck(new PrimValue(runtimeValue, equalityMode), var);
            checks.add(oc);
          } else if (runtimeValue instanceof Enum
              // The assertion will be "assertSame(EnumClass.ENUM, foo)", which names the enum.
              && isNameable((Enum<?>) runtimeValue)) {
            ObjectCheck oc = new ObjectCheck(new EnumValue((Enum<?>) runtimeValue), var);
            checks.add(oc);
          } else if (runtimeValue.getClass().isArray()
              // The assertion passes the variable to `assertArrayEquals`, which does not compile
              // if the variable's declared type is not an array type, such as `Serializable`.
              && var.getType().isArray()
              // Test the length first, because `isLiteralType` may examine every element.
              && Array.getLength(runtimeValue) <= MAX_ARRAY_LENGTH
              && ObserverEqArray.isLiteralType(runtimeValue, isAccessible)) {

            if (!statement.isConstructorCall()) {
              checks.add(new ObjectCheck(new IsNotNull(), var));
            }

            ObjectContract observerEqArray = new ObserverEqArray(runtimeValue, isAccessible);
            ObjectCheck observerCheck = new ObjectCheck(observerEqArray, var);
            checks.add(observerCheck);

          } else { // It's a more complex type with a non-null value.

            // Assert that the value is not null.
            // Exception: if the value comes directly from a constructor call,
            // not interesting that it's non-null; omit the check.
            if (!statement.isConstructorCall()) {
              checks.add(new ObjectCheck(new IsNotNull(), var));
            }

            // Put out any side-effect-free methods that exist for this type.
            // Skip arrays (e.g., an array stored in an Object-typed variable):  arrays inherit
            // all their methods from Object, whose results (such as hashCode) depend on object
            // identity and so differ across executions.
            Variable var0 = eseq.sequence.getVariable(i);
            Set<TypedClassOperation> sideEffectFreeMethods =
                sideEffectFreeMethodsByType.getValues(var0.getType());
            if (sideEffectFreeMethods != null && !runtimeValue.getClass().isArray()) {
              for (TypedClassOperation m : sideEffectFreeMethods) {

                AccessibleObject executable = m.getOperation().getReflectionObject();
                if (executable instanceof Method) {
                  if (!MethodCall.isUnarySelfType((Method) executable)) {
                    continue;
                  }
                }

                if (!isAssertableMethod(
                    m, omitMethodsPredicate, isAccessible, runtimeValue.getClass())) {
                  continue;
                }

                TypedClassOperation observer = instantiateObserver(m, var0.getType());
                if (observer == null || !observer.isExpressible(Collections.singletonList(var0))) {
                  continue;
                }

                // Avoid making a call that will fail looksLikeObjectToString.
                if (isObjectToString(observer) && runtimeValue.getClass() == Object.class) {
                  continue;
                }

                ExecutionOutcome outcome = observer.execute(new Object[] {runtimeValue});
                if (outcome instanceof ExceptionalExecution) {
                  // The program under test threw an exception.  Don't call this method in the test.
                  continue;
                }

                Object value = ((NormalExecution) outcome).getRuntimeValue();

                if (Value.isUnassertableString(value)) {
                  continue;
                }
                // The assertion would name the enum constant.
                if (value instanceof Enum && !isNameable((Enum<?>) value)) {
                  continue;
                }

                ObjectContract observerEqValue = new ObserverEqValue(observer, value);
                ObjectCheck observerCheck = new ObjectCheck(observerEqValue, var);
                Log.logPrintf("Adding observer check %s%n", observerCheck);
                checks.add(observerCheck);
              }
            }
          }
        }
      } else if (result instanceof ExceptionalExecution) {
        // The code threw an exception.

        // if happens before last statement, sequence is malformed
        if (i != finalIndex) {
          throw new Error("Exception thrown before end of sequence");
        }

        if (exceptionCheck != null) {
          throw new RandoopBug("Multiple exception checks: " + exceptionCheck + " " + result);
        }

        ExceptionalExecution e = (ExceptionalExecution) result;
        exceptionCheck = exceptionExpectation.getExceptionCheck(e, eseq, i);
      } else { // statement not executed
        throw new Error("Unexpected result type: " + StringsPlume.toStringAndClass(result));
      }
    }
    return new RegressionChecks(checks, exceptionCheck);
  }

  /**
   * Returns true if source code in a generated test can name an enum constant.
   *
   * @param constant an enum constant, which can have a body
   * @return true if source code in a generated test can name {@code constant}
   */
  private boolean isNameable(Enum<?> constant) {
    // For a constant that has a body, `getClass()` returns an anonymous class.
    return isAccessible.isAccessible(constant.getDeclaringClass())
        && Util.isJavaIdentifier(constant.name());
  }

  /**
   * Returns {@code observer}, with its type parameters instantiated so that it accepts an argument
   * of type {@code argumentType}. For example, if {@code observer} is {@code <T extends Foo> int
   * size(T)} and {@code argumentType} is {@code Foo}, returns {@code int size(Foo)}. Source code
   * for a call to an uninstantiated operation might contain a cast to {@code T}, which does not
   * compile.
   *
   * @param observer a method or constructor that has one input
   * @param argumentType the type of the value that an assertion would pass to {@code observer}
   * @return the instantiated observer, or null if {@code argumentType} does not satisfy the bounds
   *     of a type parameter
   */
  private static @Nullable TypedClassOperation instantiateObserver(
      TypedClassOperation observer, Type argumentType) {
    Type inputType = observer.getInputTypes().get(0);
    if (!inputType.isGeneric()) {
      return observer;
    }
    Substitution substitution =
        ((ReferenceType) argumentType).getInstantiatingSubstitution((ReferenceType) inputType);
    return substitution == null ? null : observer.substitute(substitution);
  }

  /**
   * Returns true if the method is {@code Object.toString} (which is nondeterministic for classes
   * that have not overridden it).
   *
   * @param m the method to test
   * @return true if the method is {@code Object.toString}
   */
  private static boolean isObjectToString(TypedClassOperation m) {
    Class<?> declaringClass = m.getDeclaringType().getRuntimeClass();
    if (declaringClass == Object.class || declaringClass == Objects.class) {
      return m.getUnqualifiedBinaryName().equals("toString");
    }
    if (declaringClass == String.class) {
      return m.getUnqualifiedBinaryName().equals("valueOf");
    }
    return false;
  }

  /**
   * Returns true if the given side-effect-free method or constructor can be used in an assertion in
   * Randoop.
   *
   * @param m a method or constructor, which must be side-effect-free
   * @param omitMethodsPredicate the user-supplied predicate for methods and constructors that
   *     should not be called
   * @param accessibility the predicate used to check whether a method or constructor is accessible
   *     to call
   * @param receiverClass the run-time class of the value that the assertion would pass to {@code m}
   * @return true if we can use this method or constructor in a side-effect-free assertion
   * @throws IllegalArgumentException if m is not either a Method or a Constructor
   */
  private static boolean isAssertableMethod(
      TypedClassOperation m,
      OmitMethodsPredicate omitMethodsPredicate,
      AccessibilityPredicate accessibility,
      Class<?> receiverClass) {

    AccessibleObject executable = m.getOperation().getReflectionObject();

    // Source code must be able to name the method. Test this first, because `shouldOmit` throws an
    // exception if the method's name is not a Java identifier.
    if (executable instanceof Method && !Util.isJavaIdentifier(((Method) executable).getName())) {
      return false;
    }

    if (omitMethodsPredicate.shouldOmit(m, receiverClass)) {
      return false;
    }

    // Must be accessible.
    if (executable instanceof Method) {
      Method method = (Method) executable;
      if (!accessibility.isAccessible(method)) {
        return false;
      }
      // A hash code might depend on an identity hash code (for example, that of an enum constant)
      // or on the environment (for example, that of a URL), so it might differ across executions.
      if (method.getName().equals("hashCode")) {
        return false;
      }
    } else if (executable instanceof Constructor) {
      if (!accessibility.isAccessible((Constructor) executable)) {
        return false;
      }
    } else {
      throw new IllegalArgumentException(
          "TypedClassOperation " + m + " must be either of type Constructor or Method.");
    }

    // Must have a single formal parameter.
    if (m.getInputTypes().size() != 1) {
      return false;
    }

    // Must return non-void.
    Type outputType = m.getOutputType();
    if (outputType.isVoid()) {
      return false;
    }

    Class<?> outputClass;
    try {
      if (outputType instanceof ExplicitTypeVariable) {
        List<TypeVariable> methodTypeParams = m.getTypeParameters();
        System.out.println("m : " + m);
        System.out.printf("  output type: %s [%s]%n", outputType, outputType.getClass());
        System.out.println("  " + methodTypeParams.contains(outputType));
        for (TypeVariable tv : methodTypeParams) {
          System.out.printf("  %s [%s] %s%n", tv, tv.getClass(), outputType.equals(tv));
        }
        outputClass = null;
      } else {
        outputClass = outputType.getRuntimeClass();
      }
    } catch (Exception e) {
      throw new Error(String.format("Problem with %s [%s]", m, m.getClass()), e);
    }
    // Ignore the null reference type.
    if (outputClass == null) {
      return false;
    }

    // Don't create assertions over types that are not primitives, boxed primitives, strings, or
    // enums.
    if (!outputClass.isPrimitive()
        && !PrimitiveTypes.isBoxedPrimitive(outputClass)
        && !outputClass.equals(String.class)
        && !outputClass.isEnum()) {
      return false;
    }

    return true;
  }
}
