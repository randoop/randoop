package randoop.contract;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import org.apache.commons.lang3.ClassUtils;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.regex.qual.Regex;
import randoop.ExecutionOutcome;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.InstantiatedType;
import randoop.types.JavaTypes;
import randoop.types.ParameterType;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceType;
import randoop.types.Type;
import randoop.util.ObjectContractReflectionCode;
import randoop.util.ReflectionCode;
import randoop.util.ReflectionExecutor;

/** Utility methods for safely executing and printing {@link ObjectContract} code. */
public final class ObjectContractUtils {

  /** Do not instantiate. */
  private ObjectContractUtils() {
    throw new UnsupportedOperationException("Do not instantiate");
  }

  /**
   * Executes the given contract via reflection.
   *
   * @param c the contract to execute
   * @param objs the list of values to substitute for variables
   * @return the outcome from the execution
   */
  public static ExecutionOutcome execute(final ObjectContract c, final Object... objs) {
    ReflectionCode refl = new ObjectContractReflectionCode(c, objs);
    return ReflectionExecutor.executeReflectionCode(refl);
  }

  /**
   * Replace dummy variables such as "x0" in the code by their real names.
   *
   * @param str the contract code as a string with dummy variables
   * @param vars list of {@link randoop.sequence.Variable Variable} objects
   * @return the contract code with actual variable names substituted for dummy names
   */
  public static String localizeContractCode(String str, Variable... vars) {
    for (int i = 0; i < vars.length; i++) {
      // See documentation for ObjectContract.toCommentString().
      @SuppressWarnings("regex:assignment")
      @Regex String pattern = "\\bx" + i + "\\b";
      str = str.replaceAll(pattern, Matcher.quoteReplacement(vars[i].getName()));
    }
    return str;
  }

  /**
   * Returns {@code code}, with a cast to {@code Object} of each receiver of {@code equals} whose
   * class has an overload of {@code equals} that accepts some variable among {@code vars}. Without
   * the cast, the compiler might choose the overload or reject the call as ambiguous. This method
   * does not change a call whose argument is not a dummy variable.
   *
   * @param code contract code with dummy variables, such as {@code "x0.equals(x1)"}
   * @param vars the variables that the dummy variables stand for
   * @return {@code code}, with casts of some receivers
   */
  /*package*/ static String castEqualsReceivers(String code, Variable... vars) {
    for (int i = 0; i < vars.length; i++) {
      if (isOverloaded(vars[i].getType(), "equals", Object.class, vars)) {
        code =
            code.replaceAll("\\bx" + i + "(?=\\.equals\\(x\\d)", "((java.lang.Object) x" + i + ")");
      }
    }
    return code;
  }

  /**
   * Returns true if the compiler might not choose the method {@code methodName(parameterClass)} of
   * {@code receiverType}, because {@code receiverType} has another public one-parameter method of
   * that name, and the other method accepts some variable among {@code arguments}.
   *
   * @param receiverType the declared type of a receiver
   * @param methodName the name of a method that has one parameter
   * @param parameterClass the erased type of the method's parameter
   * @param arguments the variables that a call might pass to the method
   * @return true if an overload of the method accepts some variable among {@code arguments}
   */
  private static boolean isOverloaded(
      Type receiverType, String methodName, Class<?> parameterClass, Variable... arguments) {
    if (!receiverType.isClassOrInterfaceType()) {
      // An array has no overloads. A type variable has no run-time class to examine.
      return false;
    }
    Method[] methods;
    try {
      methods = receiverType.getRuntimeClass().getMethods();
    } catch (LinkageError e) {
      // A class that a method mentions is absent, so the overloads are unknown.
      return true;
    }
    for (Method method : methods) {
      // An overload whose parameter type is a supertype is less specific.
      if (method.getName().equals(methodName)
          && method.getParameterCount() == 1
          && !method.getParameterTypes()[0].isAssignableFrom(parameterClass)) {
        for (Variable argument : arguments) {
          Type argumentType = argument.getType();
          // The compiler considers boxing only if no overload is applicable without it.
          if (argumentType instanceof ParameterType
              || ClassUtils.isAssignable(
                  argumentType.getRuntimeClass(), method.getParameterTypes()[0], false)) {
            return true;
          }
        }
      }
    }
    return false;
  }

  /**
   * Returns the receivers of compareTo in contract code that calls compareTo on {@code vars}, such
   * as {@code x0.compareTo(x1)}.
   *
   * <p>Each element of the result for {@code x2} is either "x2" or "((java.lang.Comparable) x2)".
   * The result casts a variable if contract code that passes some variable among {@code vars} to
   * the variable's compareTo method might not compile without the cast, so the result can cast some
   * variables but not others.
   *
   * <p>The result casts a receiver of compareTo in each of the following cases:
   *
   * <ul>
   *   <li>A type argument of the declared type of the receiver, or of an enclosing type, is a
   *       wildcard, as in {@code Comparable<?>}. For such a type, {@code x0.compareTo(x0)} usually
   *       does not compile. Not every such type needs the cast, but the result casts it anyway: for
   *       {@code Foo<?>}, where {@code Foo<T>} implements {@code Comparable<Object>}, {@code
   *       x0.compareTo(x0)} compiles.
   *   <li>The declared type of the receiver does not implement {@code Comparable}, or is not a
   *       class or interface type, as for an array type.
   *   <li>The declared type of some variable is not assignable to the type argument of the {@code
   *       Comparable} supertype of the declared type of the receiver, as for {@code Comparable<C>}
   *       or {@code Enum<E>}, which are not assignable to C or E. If {@code x0} has type {@code C},
   *       which implements {@code Comparable<C>}, and {@code x1} has type {@code Comparable<C>},
   *       then neither {@code x0.compareTo(x1)} nor {@code x1.compareTo(x1)} compiles.
   *   <li>The class of the receiver has an overload of compareTo that accepts some variable, so the
   *       compiler might choose the overload or reject the call as ambiguous.
   * </ul>
   *
   * <p>{@link randoop.test.ContractCheckingGenerator#typesMatch} matches a compareTo contract only
   * to values that are comparable to one another, but the declared types of the variables in the
   * contract code can be any of the above. The reason is that the variables can be aliases, such as
   * variables of type {@code Object}, of the values on which the contract was checked. The contract
   * code uses the first variable that holds each value (see {@link ObjectContract#failedContract}),
   * which need not be the one whose type matched the contract's input type.
   *
   * <p>This method does not know which variables the contract code passes to which receivers, so it
   * casts a receiver whose compareTo method rejects any variable among {@code vars}, even a
   * variable that the contract code never passes to that receiver.
   *
   * @param vars some variables on which the contract code calls compareTo, in the order of their
   *     dummy names
   * @return the receivers of compareTo in the contract code, in terms of "x0", "x1", and so on, one
   *     per element of {@code vars}
   */
  /*package*/ static String[] compareToReceivers(Variable... vars) {
    // Use fully qualified "java.lang.Comparable" in case the package of the generated test contains
    // a class named Comparable.
    String[] result = new String[vars.length];
    for (int i = 0; i < vars.length; i++) {
      result[i] =
          needsComparableCast(vars[i], vars) ? "((java.lang.Comparable) x" + i + ")" : "x" + i;
    }
    return result;
  }

  /**
   * Returns true if contract code that passes {@code arguments} to the compareTo method of {@code
   * receiver} needs to cast {@code receiver} to the raw type {@code Comparable}. See {@link
   * #compareToReceivers}.
   *
   * @param receiver a receiver of compareTo
   * @param arguments the variables that the contract code might pass to the compareTo method of
   *     {@code receiver}
   * @return true if contract code that passes {@code arguments} to the compareTo method of {@code
   *     receiver} needs to cast {@code receiver} to the raw type {@code Comparable}
   */
  private static boolean needsComparableCast(Variable receiver, Variable[] arguments) {
    ReferenceType comparedType = comparedType(receiver.getType());
    if (comparedType == null) {
      return true;
    }
    for (Variable argument : arguments) {
      if (!comparedType.isAssignableFrom(argument.getType())) {
        return true;
      }
    }
    return isOverloaded(receiver.getType(), "compareTo", comparedType.getRuntimeClass(), arguments);
  }

  /**
   * Returns the type argument T of {@code type}, if {@code type} is {@code Comparable<T>}, or of
   * the supertype {@code Comparable<T>} of {@code type}. Returns null if {@code type} is not a
   * class or interface type, if a type argument of {@code type} or of an enclosing type is a
   * wildcard, or if neither {@code type} nor any of its supertypes is a parameterized type {@code
   * Comparable<T>}.
   *
   * @param type a receiver's declared type
   * @return the type argument T of the supertype {@code Comparable<T>} of {@code type}, or null
   */
  private static @Nullable ReferenceType comparedType(Type type) {
    if (!type.isClassOrInterfaceType()) {
      return null;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    if (classType.hasWildcardArgument()) {
      return null;
    }
    InstantiatedType comparableType =
        classType instanceof InstantiatedType
                && classType.isInstantiationOf(JavaTypes.COMPARABLE_TYPE)
            ? (InstantiatedType) classType
            : classType.getMatchingSupertype(JavaTypes.COMPARABLE_TYPE);
    if (comparableType == null) {
      return null;
    }
    // The type argument is not a wildcard: hasWildcardArgument() rejects Comparable<?>, and Java
    // forbids a wildcard as a type argument of a supertype.
    return ((ReferenceArgument) comparableType.getTypeArguments().get(0)).getReferenceType();
  }

  /**
   * Returns true unless the run-time class of {@code o} implements {@code Comparable<T>} for a type
   * {@code T} whose erasure {@code o} is not an instance of. For example, this returns false for an
   * object whose class implements {@code Comparable<String>}. Passing such an object to its own
   * compareTo method throws a {@code ClassCastException}, as in the compiler-generated bridge
   * method {@code compareTo(Object)}, which casts its argument to {@code String}, and that
   * exception does not reveal a defect.
   *
   * <p>A contract that passes a value to the value's own compareTo method does not apply to such a
   * value. {@link randoop.test.ContractCheckingGenerator#typesMatch} cannot rule out such a value,
   * because the declared type of the value, such as {@code Comparable<?>}, does not determine the
   * type argument of {@code Comparable} for the run-time class of the value.
   *
   * <p>If the type argument cannot be determined, this method returns true.
   *
   * @param o an object
   * @return false if {@code o} is known not to be comparable to itself, true otherwise
   */
  /*package*/ static boolean acceptsItself(Comparable<?> o) {
    // The erasure of the type argument of Comparable, or null if it is unknown.
    Class<?> compared;
    try {
      // The supertypes of the run-time class are the ones that it declares, even if it is generic.
      compared = comparedClass(o.getClass(), new HashMap<>(), false);
    } catch (RuntimeException | LinkageError e) {
      // Reading the generic supertypes of a class can fail, as with a TypeNotPresentException or a
      // GenericSignatureFormatError.
      return true;
    }
    return compared == null || compared.isInstance(o);
  }

  /**
   * Returns the erasure of the type argument of the supertype {@code Comparable<T>} of {@code
   * type}, or null if it cannot be determined or {@code type} is not a subtype of {@code
   * Comparable}. Returns {@code Object} if the supertype is the raw type {@code Comparable}.
   *
   * @param type a class or parameterized type
   * @param bindings the type arguments of the type variables that can occur in {@code type}; a type
   *     variable that it does not map is unknown, and its erasure is the erasure of its leftmost
   *     bound
   * @param erased true if the supertypes of {@code type} are erased, because {@code type} is a raw
   *     type (JLS section 4.8)
   * @return the erasure of the type argument of {@code Comparable} for {@code type}, or null
   */
  private static @Nullable Class<?> comparedClass(
      java.lang.reflect.Type type,
      Map<java.lang.reflect.TypeVariable<?>, java.lang.reflect.Type> bindings,
      boolean erased) {
    Class<?> rawClass;
    Map<java.lang.reflect.TypeVariable<?>, java.lang.reflect.Type> newBindings = new HashMap<>();
    if (type instanceof Class<?>) {
      rawClass = (Class<?>) type;
    } else if (type instanceof java.lang.reflect.ParameterizedType) {
      java.lang.reflect.ParameterizedType parameterizedType =
          (java.lang.reflect.ParameterizedType) type;
      rawClass = (Class<?>) parameterizedType.getRawType();
      java.lang.reflect.TypeVariable<?>[] parameters = rawClass.getTypeParameters();
      java.lang.reflect.Type[] arguments = parameterizedType.getActualTypeArguments();
      for (int i = 0; i < parameters.length && i < arguments.length; i++) {
        java.lang.reflect.Type argument = arguments[i];
        java.lang.reflect.Type bound = bindings.get(argument);
        newBindings.put(parameters[i], bound != null ? bound : argument);
      }
    } else {
      return null;
    }
    if (rawClass == Comparable.class) {
      if (!(type instanceof java.lang.reflect.ParameterizedType)) {
        // The raw type Comparable has the method compareTo(Object).
        return Object.class;
      }
      java.lang.reflect.Type argument = newBindings.get(Comparable.class.getTypeParameters()[0]);
      return argument == null ? null : erasure(argument);
    }
    List<java.lang.reflect.Type> supertypes = new ArrayList<>();
    if (erased) {
      Class<?> superclass = rawClass.getSuperclass();
      if (superclass != null) {
        supertypes.add(superclass);
      }
      supertypes.addAll(Arrays.asList(rawClass.getInterfaces()));
    } else {
      java.lang.reflect.Type superclass = rawClass.getGenericSuperclass();
      if (superclass != null) {
        supertypes.add(superclass);
      }
      supertypes.addAll(Arrays.asList(rawClass.getGenericInterfaces()));
    }
    for (java.lang.reflect.Type supertype : supertypes) {
      // Skip a supertype whose class does not implement Comparable.  Otherwise, a diamond of
      // unrelated interfaces would make this search visit exponentially many paths.
      Class<?> supertypeClass = erasure(supertype);
      if (supertypeClass == null || !Comparable.class.isAssignableFrom(supertypeClass)) {
        continue;
      }
      // A supertype that is a generic class, rather than a parameterized type, is raw:  either the
      // class declares it as raw, or it is the erasure of a supertype of a raw type.  Either way,
      // its own supertypes are erased.  A class that is not generic has the supertypes that it
      // declares.
      boolean supertypeErased =
          supertype instanceof Class<?> && ((Class<?>) supertype).getTypeParameters().length > 0;
      Class<?> result = comparedClass(supertype, newBindings, supertypeErased);
      if (result != null) {
        return result;
      }
    }
    return null;
  }

  /**
   * Returns the erasure of the given type (JLS section 4.6), or null if it cannot be determined.
   *
   * @param type a type
   * @return the erasure of {@code type}, or null
   */
  private static @Nullable Class<?> erasure(java.lang.reflect.Type type) {
    if (type instanceof Class<?>) {
      return (Class<?>) type;
    }
    if (type instanceof java.lang.reflect.ParameterizedType) {
      java.lang.reflect.Type rawType = ((java.lang.reflect.ParameterizedType) type).getRawType();
      return rawType instanceof Class<?> ? (Class<?>) rawType : null;
    }
    if (type instanceof java.lang.reflect.TypeVariable<?>) {
      // The erasure of a type variable is the erasure of its leftmost bound.  A bound cannot
      // refer back to the type variable itself, except within type arguments, which erasure
      // discards, so this recursion terminates.
      java.lang.reflect.Type[] bounds = ((java.lang.reflect.TypeVariable<?>) type).getBounds();
      return bounds.length == 0 ? Object.class : erasure(bounds[0]);
    }
    if (type instanceof java.lang.reflect.GenericArrayType) {
      Class<?> componentClass =
          erasure(((java.lang.reflect.GenericArrayType) type).getGenericComponentType());
      return componentClass == null ? null : Array.newInstance(componentClass, 0).getClass();
    }
    return null;
  }
}
