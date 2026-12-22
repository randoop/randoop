package randoop.operation;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.CollectionsPlume;
import randoop.main.GenInputsAbstract;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.AccessibilityPredicate.PackageAccessibilityPredicate;
import randoop.types.ArrayType;
import randoop.types.ClassOrInterfaceType;
import randoop.types.InstantiatedType;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceBound;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeArgument;
import randoop.types.TypeTuple;
import randoop.types.WildcardArgument;

/**
 * Determines how source code calls a specific generic method or constructor, even if it is
 * overloaded.
 *
 * <p>An operation calls a specific method, but source code only names the method, and the compiler
 * chooses among the overloads. For example, suppose that a class declares {@code <T> Box<T> not(T)}
 * and {@code <T> Box<T> not(Box<T>)}, and that an operation calls the first one, with {@code T}
 * instantiated by {@code Box<String>}. The source code {@code C.not(b)} calls the second one. This
 * class chooses among these forms of the call:
 *
 * <ol>
 *   <li>{@code C.not(b)}, if the compiler chooses the right overload.
 *   <li>{@code C.<Box<String>>not(b)}, if source code can name the type arguments, and they make
 *       every overload inapplicable that the compiler might otherwise choose.
 *   <li>{@code (Box<Box<String>>) (Object) C.not((Object) b)}, which casts each argument to a type
 *       that is as general as the method permits. The compiler infers type arguments that differ
 *       from those of the operation, so the result needs a cast.
 * </ol>
 *
 * <p>The analysis is conservative. It might choose form 2 or 3 where form 1 would do. If it cannot
 * show that any form works, then {@link #isCallable()} returns false. An example is a call to
 * {@code <T extends Hidden> f(T)} with an argument of type {@code Sub}, if the class also declares
 * {@code f(Sub)}, and {@code Hidden} is an inaccessible superclass of {@code Sub}.
 */
final class OverloadDisambiguator {

  /** The form for a call that needs neither type arguments nor special casts. */
  private static final OverloadDisambiguator PLAIN =
      new OverloadDisambiguator(true, Collections.emptyList(), null);

  /** True if some form of the call makes the compiler choose the method or constructor. */
  private final boolean isCallable;

  /** The type arguments to write in the call; empty if the call needs none. */
  private final List<ReferenceType> typeArguments;

  /**
   * For each formal parameter, other than a receiver or outer instance, the type to which the call
   * casts the argument, or null if the call uses the parameter type of the operation. This field is
   * null if every element would be null.
   */
  private final @Nullable List<@Nullable GeneralType> argumentCasts;

  /**
   * Creates an OverloadDisambiguator.
   *
   * @param isCallable true if some form of the call makes the compiler choose the method or
   *     constructor
   * @param typeArguments the type arguments to write in the call
   * @param argumentCasts the types to which the call casts its arguments, or null
   */
  private OverloadDisambiguator(
      boolean isCallable,
      List<ReferenceType> typeArguments,
      @Nullable List<@Nullable GeneralType> argumentCasts) {
    this.isCallable = isCallable;
    this.typeArguments = typeArguments;
    this.argumentCasts = argumentCasts;
  }

  /**
   * Returns the form of a call to {@code callee}.
   *
   * @param callee a method or constructor
   * @param receiverType the type whose members the compiler searches: the type of the receiver
   *     expression, or the class that is named in a static method call or constructor call
   * @param inputTypes the input types of the operation that calls {@code callee}
   * @param startIndex the index in {@code inputTypes} of the first parameter: 1 if the first input
   *     type is that of a receiver or outer instance, and 0 otherwise
   * @param typeArguments the type arguments of the operation for the type parameters of {@code
   *     callee}, or an empty list if they are not known
   * @return the form of a call to {@code callee}
   */
  static OverloadDisambiguator create(
      Executable callee,
      Type receiverType,
      TypeTuple inputTypes,
      int startIndex,
      List<ReferenceType> typeArguments) {
    if (callee.getTypeParameters().length == 0) {
      return PLAIN;
    }
    List<Type> formalTypes = new ArrayList<>(inputTypes.size());
    for (int i = startIndex; i < inputTypes.size(); i++) {
      Type formalType = inputTypes.get(i);
      formalTypes.add(formalType);
      if (formalType.isGeneric(/* ignoreWildcards= */ true) || formalType.hasCaptureVariable()) {
        // The operation is not instantiated, so its code is only for people to read.
        return PLAIN;
      }
    }

    String testPackage = GenInputsAbstract.junit_package_name;
    AccessibilityPredicate accessibility =
        new PackageAccessibilityPredicate(testPackage == null ? "" : testPackage);
    boolean isAmbiguous = false;
    // An instance method or constructor of a raw type is not generic, so type arguments have no
    // effect.
    boolean isErased = receiverType.isRawtype() && !Modifier.isStatic(callee.getModifiers());
    boolean typeArgumentsSuffice = !isErased && areDenotable(typeArguments, accessibility);
    List<@Nullable GeneralType> casts = null;
    boolean castsSuffice = true;
    try {
      List<Type> calleeFormals = getFormalTypes(callee, receiverType, formalTypes.size());
      for (Executable other : getOverloads(callee, receiverType.getRuntimeClass(), accessibility)) {
        List<Type> otherFormals = getFormalTypes(other, receiverType, formalTypes.size());
        if (!isApplicable(other, otherFormals, formalTypes)
            || isLessSpecific(other, otherFormals, callee, calleeFormals)) {
          continue;
        }
        isAmbiguous = true;
        typeArgumentsSuffice =
            typeArgumentsSuffice && !isApplicable(other, otherFormals, formalTypes, typeArguments);
        if (casts == null) {
          casts = getGeneralTypes(callee, formalTypes.size(), accessibility);
        }
        castsSuffice =
            castsSuffice
                && casts != null
                && !isApplicableToCasts(other, otherFormals, callee, calleeFormals, casts);
      }
    } catch (LinkageError | TypeNotPresentException e) {
      // A class that an overload mentions is absent at run time, so reflection cannot determine
      // which overload the compiler chooses.
      return PLAIN;
    }

    if (!isAmbiguous) {
      return PLAIN;
    } else if (typeArgumentsSuffice) {
      return new OverloadDisambiguator(true, typeArguments, null);
    } else if (castsSuffice) {
      return new OverloadDisambiguator(true, Collections.emptyList(), casts);
    } else {
      return new OverloadDisambiguator(false, Collections.emptyList(), null);
    }
  }

  /**
   * Returns true if some form of the call makes the compiler choose the method or constructor. If
   * false, the compiler might choose another overload or reject the call as ambiguous.
   *
   * @return true if some form of the call makes the compiler choose the method or constructor
   */
  boolean isCallable() {
    return isCallable;
  }

  /**
   * Returns the source code for the type arguments, such as {@code "<java.lang.String>"}.
   *
   * @return the source code for the type arguments, or the empty string if the call needs none
   */
  String getTypeArgumentCode() {
    if (typeArguments.isEmpty()) {
      return "";
    }
    StringJoiner result = new StringJoiner(", ", "<", ">");
    for (ReferenceType typeArgument : typeArguments) {
      result.add(String.valueOf(typeArgument.getFqName()));
    }
    return result.toString();
  }

  /**
   * Returns the source code for a cast that precedes an argument, such as {@code "(int)"}.
   *
   * @param index the index of the argument, not counting a receiver or outer instance
   * @param formalType the parameter type of the operation
   * @param argumentType the type of the variable that is the argument
   * @return the source code for a cast, or the empty string if the argument needs no cast
   */
  String getArgumentCastCode(int index, Type formalType, Type argumentType) {
    String cast = argumentType.equals(formalType) ? "" : "(" + formalType.getFqName() + ")";
    GeneralType generalType = argumentCasts == null ? null : argumentCasts.get(index);
    if (generalType == null) {
      return cast;
    }
    if (generalType.name.equals(argumentType.getFqName())) {
      return "";
    }
    // Java forbids some casts from a primitive type to a general type, so box the argument first.
    return "(" + generalType.name + ")" + (argumentType.isPrimitive() ? " " + cast : "");
  }

  /**
   * Returns the source code for a cast that precedes a method call.
   *
   * @param method the method that is called
   * @param outputType the output type of the operation that calls {@code method}
   * @return the source code for a cast, or the empty string if the result needs no cast
   */
  String getResultCastCode(Method method, Type outputType) {
    if (argumentCasts == null || method.getGenericReturnType() instanceof Class) {
      return "";
    }
    // The compiler infers type arguments from the general types of the arguments.  Java forbids a
    // cast from Box<Object> to Box<String>, but it permits one from Object to Box<String>.
    return "(" + outputType.getFqName() + ") (Object) ";
  }

  /**
   * Returns true if the list is non-empty and source code can write each type as a type argument.
   *
   * @param types a list of types
   * @param accessibility the predicate for whether a test can access a class
   * @return true if source code can write {@code types} as type arguments
   */
  private static boolean areDenotable(
      List<ReferenceType> types, AccessibilityPredicate accessibility) {
    for (ReferenceType type : types) {
      // A wildcard is not a type argument of a method call, though it can occur within one.
      if (type.isVariable()
          || type.isGeneric(/* ignoreWildcards= */ true)
          || type.hasCaptureVariable()
          || !accessibility.isAccessible(type)) {
        return false;
      }
    }
    return !types.isEmpty();
  }

  /**
   * Returns the methods or constructors that the compiler considers for a call to {@code callee},
   * other than {@code callee} and those that override it or that it overrides.
   *
   * <p>Randoop passes one argument for each formal parameter, and an array for a varargs parameter.
   * So {@code callee} is applicable without variable-arity invocation, and the compiler ignores an
   * overload that is applicable only by variable-arity invocation. Thus, each element of the result
   * has as many formal parameters as {@code callee}.
   *
   * @param callee a method or constructor
   * @param receiverClass the class whose members the compiler searches
   * @param accessibility the predicate for whether a test can access a method
   * @return the overloads of {@code callee}
   */
  private static List<Executable> getOverloads(
      Executable callee, Class<?> receiverClass, AccessibilityPredicate accessibility) {
    List<Executable> candidates = new ArrayList<>();
    if (callee instanceof Constructor) {
      Collections.addAll(candidates, callee.getDeclaringClass().getDeclaredConstructors());
    } else {
      for (Class<?> c : getSupertypesInclusive(receiverClass)) {
        for (Method method : c.getDeclaredMethods()) {
          // A class or interface does not inherit a static method of an interface.
          if (method.getName().equals(callee.getName())
              && !(c.isInterface()
                  && Modifier.isStatic(method.getModifiers())
                  && !c.equals(receiverClass))) {
            candidates.add(method);
          }
        }
      }
    }
    candidates.removeIf(
        other ->
            other.isSynthetic()
                || other.getParameterCount() != callee.getParameterCount()
                || Arrays.equals(other.getParameterTypes(), callee.getParameterTypes())
                || !accessibility.isAccessible(other));
    return candidates;
  }

  /**
   * Returns the given class, its superclasses, and its superinterfaces. The result contains {@code
   * Object} even if {@code c} is an interface.
   *
   * @param c a class
   * @return the supertypes of {@code c}, including {@code c}
   */
  private static Set<Class<?>> getSupertypesInclusive(Class<?> c) {
    Set<Class<?>> result = new LinkedHashSet<>();
    Deque<Class<?>> worklist = new ArrayDeque<>();
    worklist.add(c);
    while (!worklist.isEmpty()) {
      Class<?> current = worklist.remove();
      if (result.add(current)) {
        Class<?> superclass = current.getSuperclass();
        if (superclass != null) {
          worklist.add(superclass);
        }
        Collections.addAll(worklist, current.getInterfaces());
      }
    }
    result.add(Object.class);
    return result;
  }

  /**
   * Returns the parameter types of {@code executable}, as a member of {@code receiverType}. They
   * can contain type parameters of {@code executable}.
   *
   * @param executable a method or constructor
   * @param receiverType a type that has {@code executable} as a member
   * @param count the number of parameters, not counting an outer instance
   * @return the last {@code count} parameter types of {@code executable}
   */
  private static List<Type> getFormalTypes(Executable executable, Type receiverType, int count) {
    Substitution substitution = null;
    ClassOrInterfaceType declaringType =
        ClassOrInterfaceType.forClass(executable.getDeclaringClass());
    if (declaringType.isGeneric()
        && receiverType instanceof ClassOrInterfaceType
        && !receiverType.isGeneric()
        && !receiverType.isRawtype()) {
      substitution =
          ((ClassOrInterfaceType) receiverType).getInstantiatingSubstitution(declaringType);
    }
    List<Type> result = new ArrayList<>(count);
    for (java.lang.reflect.Type type : lastElements(executable.getGenericParameterTypes(), count)) {
      Type formalType = Type.forType(type);
      result.add(substitution == null ? formalType : formalType.substitute(substitution));
    }
    return result;
  }

  /**
   * Returns the last {@code count} elements of an array. For the parameter types of a constructor
   * of an inner class, that omits the outer instance, which the generic parameter types of a
   * constructor sometimes omit.
   *
   * @param <T> the type of the array elements
   * @param array an array
   * @param count the number of elements to return
   * @return the last {@code count} elements of {@code array}
   */
  private static <T> List<T> lastElements(T[] array, int count) {
    return Arrays.asList(array).subList(array.length - count, array.length);
  }

  /**
   * Returns true if {@code other} might be applicable to arguments of the given types, by subtyping
   * alone.
   *
   * @param other a method or constructor
   * @param otherFormals the parameter types of {@code other}
   * @param argumentTypes the types of the arguments
   * @return true if {@code other} might be applicable
   */
  private static boolean isApplicable(
      Executable other, List<Type> otherFormals, List<Type> argumentTypes) {
    List<Class<?>> erasures = lastElements(other.getParameterTypes(), otherFormals.size());
    for (int i = 0; i < otherFormals.size(); i++) {
      Type otherFormal = otherFormals.get(i);
      Type argumentType = argumentTypes.get(i);
      if (otherFormal.isPrimitive() != argumentType.isPrimitive()) {
        // The compiler considers boxing and unboxing only if no overload is applicable without
        // them.
        return false;
      }
      boolean accepts =
          otherFormal.isAssignableFrom(argumentType)
              // An unchecked conversion permits any raw type, and a type variable can match.
              || ((otherFormal.isGeneric() || argumentType.isRawtype())
                  && accepts(erasures.get(i), argumentType.getRuntimeClass()));
      if (!accepts) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if {@code other} might be applicable to arguments that are cast to general types.
   *
   * @param other an overload of {@code callee} that is not less specific than {@code callee}
   * @param otherFormals the parameter types of {@code other}
   * @param callee a method or constructor
   * @param calleeFormals the parameter types of {@code callee}
   * @param casts the general types for {@code callee}; see {@link #getGeneralTypes}
   * @return true if {@code other} might be applicable
   */
  private static boolean isApplicableToCasts(
      Executable other,
      List<Type> otherFormals,
      Executable callee,
      List<Type> calleeFormals,
      List<@Nullable GeneralType> casts) {
    if (acceptsEveryInstantiation(callee)) {
      // The casts use wildcards.  A wildcard does not match a particular type argument, so `other`
      // is applicable only if it is less specific.
      return false;
    }
    List<Class<?>> otherErasures = lastElements(other.getParameterTypes(), casts.size());
    List<Class<?>> calleeErasures = lastElements(callee.getParameterTypes(), casts.size());
    for (int i = 0; i < casts.size(); i++) {
      Class<?> otherErasure = otherErasures.get(i);
      GeneralType cast = casts.get(i);
      List<Class<?>> argumentErasures =
          cast == null ? Collections.singletonList(calleeErasures.get(i)) : cast.erasures;
      if (argumentErasures.stream().noneMatch(erasure -> accepts(otherErasure, erasure))) {
        return false;
      }
    }

    // Each type parameter of `other` that must equal the capture of a wildcard in a cast, mapped to
    // the type argument of `callee` that the wildcard stands for.
    Map<Type, TypeArgument> captured = new HashMap<>();
    for (int i = 0; i < casts.size(); i++) {
      GeneralType cast = casts.get(i);
      Type otherFormal = otherFormals.get(i);
      if (cast == null || !cast.hasWildcards || !(otherFormal instanceof InstantiatedType)) {
        continue;
      }
      InstantiatedType otherClassType = (InstantiatedType) otherFormal;
      InstantiatedType matchingType =
          ((ClassOrInterfaceType) calleeFormals.get(i))
              .getMatchingSupertype(otherClassType.getGenericClassType());
      if (matchingType == null) {
        continue;
      }
      for (int j = 0; j < matchingType.getTypeArguments().size(); j++) {
        TypeArgument otherArgument = otherClassType.getTypeArguments().get(j);
        TypeArgument calleeArgument = matchingType.getTypeArguments().get(j);
        if (otherArgument.isWildcard()
            || !(calleeArgument.isWildcard() || calleeArgument.isVariable())) {
          continue;
        }
        Type otherType = ((ReferenceArgument) otherArgument).getReferenceType();
        if (getBounds(otherType, other) == null) {
          // The capture of a wildcard differs from every type that a declaration mentions.
          return false;
        }
        TypeArgument previous = captured.putIfAbsent(otherType, calleeArgument);
        if (previous != null && !previous.equals(calleeArgument)) {
          return false;
        }
      }
    }
    // No cast is to a capture variable, so a parameter whose type is one accepts no argument.
    for (Type otherFormal : otherFormals) {
      Type elementType =
          otherFormal.isArray() ? ((ArrayType) otherFormal).getElementType() : otherFormal;
      if (captured.containsKey(elementType)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if {@code other} might be applicable to arguments of the given types, in a call
   * that has the given type arguments.
   *
   * @param other a method or constructor
   * @param otherFormals the parameter types of {@code other}
   * @param argumentTypes the types of the arguments
   * @param typeArguments the type arguments of the call
   * @return true if {@code other} might be applicable
   */
  private static boolean isApplicable(
      Executable other,
      List<Type> otherFormals,
      List<Type> argumentTypes,
      List<ReferenceType> typeArguments) {
    TypeVariable<?>[] typeParameters = other.getTypeParameters();
    if (typeParameters.length == 0) {
      // Java ignores the type arguments of a call to a method that is not generic.
      return isApplicable(other, otherFormals, argumentTypes);
    }
    if (typeParameters.length != typeArguments.size()) {
      return false;
    }
    Substitution substitution =
        new Substitution(
            CollectionsPlume.mapList(randoop.types.TypeVariable::forType, typeParameters),
            typeArguments);
    return isApplicable(
        other,
        CollectionsPlume.mapList((Type type) -> type.substitute(substitution), otherFormals),
        argumentTypes);
  }

  /**
   * Returns true if the compiler prefers {@code callee} to {@code other} whenever both are
   * applicable: every argument that {@code callee} accepts, {@code other} accepts too. For example,
   * {@code <S> f(S)} is less specific than {@code <T> f(Box<T>)}. Returns false if this is not
   * certain.
   *
   * @param other an overload of {@code callee}
   * @param otherFormals the parameter types of {@code other}
   * @param callee a method or constructor
   * @param calleeFormals the parameter types of {@code callee}
   * @return true if {@code other} is less specific than {@code callee}
   */
  private static boolean isLessSpecific(
      Executable other, List<Type> otherFormals, Executable callee, List<Type> calleeFormals) {
    Map<Type, Type> inferred = new HashMap<>();
    for (int i = 0; i < otherFormals.size(); i++) {
      if (!isSupertype(otherFormals.get(i), other, calleeFormals.get(i), callee, inferred)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if {@code supertype} is a supertype of {@code subtype}, for some choice of the
   * type parameters of {@code other} and for every choice of the type parameters of {@code callee}.
   * Returns false if this is not certain.
   *
   * @param supertype a type that can contain type parameters of {@code other}
   * @param other a method or constructor
   * @param subtype a type that can contain type parameters of {@code callee}
   * @param callee a method or constructor
   * @param inferred the choices so far for the type parameters of {@code other}; this method adds
   *     to it
   * @return true if {@code supertype} is a supertype of {@code subtype}
   */
  private static boolean isSupertype(
      Type supertype, Executable other, Type subtype, Executable callee, Map<Type, Type> inferred) {
    if (supertype.equals(subtype) || (supertype.isObject() && !subtype.isPrimitive())) {
      return true;
    }

    List<Type> superBounds = getBounds(supertype, other);
    if (superBounds != null) {
      // `supertype` is a type parameter of `other`.
      Type previous = inferred.putIfAbsent(supertype, subtype);
      if (previous != null) {
        return previous.equals(subtype);
      }
      return superBounds.stream()
          .allMatch(bound -> isSupertype(bound, other, subtype, callee, inferred));
    }

    List<Type> subBounds = getBounds(subtype, callee);
    if (subBounds != null) {
      // `subtype` is a type parameter of `callee`.
      return subBounds.stream()
          .anyMatch(bound -> isSupertype(supertype, other, bound, callee, inferred));
    }

    if (supertype.isArray() && subtype.isArray()) {
      Type superComponent = ((ArrayType) supertype).getComponentType();
      Type subComponent = ((ArrayType) subtype).getComponentType();
      // An array type such as int[] has no supertype such as long[].
      return !superComponent.isPrimitive()
          && isSupertype(superComponent, other, subComponent, callee, inferred);
    }

    if (!(supertype instanceof InstantiatedType)) {
      return !supertype.isVariable()
          && !subtype.isVariable()
          && accepts(supertype.getRuntimeClass(), subtype.getRuntimeClass());
    }
    if (!(subtype instanceof ClassOrInterfaceType)) {
      return false;
    }
    InstantiatedType superClassType = (InstantiatedType) supertype;
    InstantiatedType matchingType =
        ((ClassOrInterfaceType) subtype).getMatchingSupertype(superClassType.getGenericClassType());
    if (matchingType == null || superClassType.isMemberClass()) {
      return false;
    }
    List<TypeArgument> superArguments = superClassType.getTypeArguments();
    List<TypeArgument> subArguments = matchingType.getTypeArguments();
    for (int i = 0; i < superArguments.size(); i++) {
      TypeArgument superArgument = superArguments.get(i);
      TypeArgument subArgument = subArguments.get(i);
      if (superArgument.equals(subArgument)) {
        continue;
      }
      // The type that `superArgument` mentions, and the corresponding type for `subArgument`.
      Type superType = getMentionedType(superArgument);
      Type subType = getMentionedType(subArgument);
      if (superType == null || subType == null) {
        return false;
      }
      boolean contains;
      if (!superArgument.isWildcard()) {
        contains = !subArgument.isWildcard() && getBounds(superType, other) != null;
      } else if (((WildcardArgument) superArgument).hasUpperBound()) {
        if (superType.isObject()) {
          continue;
        }
        contains = !subArgument.isWildcard() || ((WildcardArgument) subArgument).hasUpperBound();
      } else {
        contains =
            getBounds(superType, other) != null
                && (!subArgument.isWildcard() || !((WildcardArgument) subArgument).hasUpperBound());
      }
      // Except for a wildcard with an upper bound, the types must be equal. In that case,
      // `superType` is a type parameter, for which isSupertype requires equality.
      contains = contains && isSupertype(superType, other, subType, callee, inferred);
      if (!contains) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns the bounds of {@code type} if it is a type parameter of {@code executable}.
   *
   * @param type a type
   * @param executable a method or constructor
   * @return the bounds of {@code type}, or null if it is not a type parameter of {@code executable}
   */
  private static @Nullable List<Type> getBounds(Type type, Executable executable) {
    if (type.isVariable()) {
      for (TypeVariable<?> typeParameter : executable.getTypeParameters()) {
        if (type.equals(Type.forType(typeParameter))) {
          return CollectionsPlume.mapList(Type::forType, typeParameter.getBounds());
        }
      }
    }
    return null;
  }

  /**
   * Returns the type in a type argument, such as {@code String} for {@code String}, {@code ?
   * extends String}, or {@code ? super String}.
   *
   * @param argument a type argument
   * @return the type argument or, for a wildcard, its bound; null if the bound is not a single type
   */
  private static @Nullable Type getMentionedType(TypeArgument argument) {
    return argument.isWildcard()
        ? ReferenceBound.asReferenceType(((WildcardArgument) argument).getTypeBound())
        : ((ReferenceArgument) argument).getReferenceType();
  }

  /**
   * Returns true if a parameter whose erased type is {@code formal} accepts, without boxing or
   * unboxing, an argument whose erased type is {@code actual}.
   *
   * @param formal the erased type of a parameter
   * @param actual the erased type of an argument
   * @return true if the parameter accepts the argument
   */
  private static boolean accepts(Class<?> formal, Class<?> actual) {
    return (formal.isPrimitive() && actual.isPrimitive())
        ? Type.forClass(formal).isAssignableFrom(Type.forClass(actual))
        : formal.isAssignableFrom(actual);
  }

  /**
   * Returns true if whether {@code executable} is applicable depends only on the erased types of
   * the arguments. This is true of {@code <T> f(T, List<?>)} and {@code <T> f(Box<T>)}, but not of
   * {@code f(Box<String>)}, {@code <T> f(T, Box<T>)}, or {@code <T extends Comparable<T>> f(T)}.
   *
   * @param executable a method or constructor
   * @return true if each parameter accepts every type argument
   */
  private static boolean acceptsEveryInstantiation(Executable executable) {
    // Type parameters that occur as a parameter type, and as a type argument in a parameter type.
    Set<java.lang.reflect.Type> plainVariables = new HashSet<>();
    Set<java.lang.reflect.Type> argumentVariables = new HashSet<>();
    for (java.lang.reflect.Type type : executable.getGenericParameterTypes()) {
      if (type instanceof ParameterizedType) {
        if (!acceptsWildcards((ParameterizedType) type, executable, argumentVariables)) {
          return false;
        }
        continue;
      }
      java.lang.reflect.Type elementType = getElementType(type);
      if (elementType instanceof Class) {
        continue;
      }
      if (!isTypeParameter(elementType, executable)) {
        return false;
      }
      for (java.lang.reflect.Type bound : ((TypeVariable<?>) elementType).getBounds()) {
        if (!(bound instanceof Class)) {
          return false;
        }
      }
      plainVariables.add(elementType);
    }
    return Collections.disjoint(plainVariables, argumentVariables);
  }

  /**
   * Returns true if a parameter of type {@code type} accepts an argument of the same class whose
   * type arguments are all {@code ?}. If so, adds to {@code unavailable} the type parameters that
   * such an argument instantiates.
   *
   * @param type the type of a parameter of {@code executable}
   * @param executable a method or constructor
   * @param unavailable the type parameters that {@code ?} must not instantiate
   * @return true if the parameter accepts an argument whose type arguments are all {@code ?}
   */
  private static boolean acceptsWildcards(
      ParameterizedType type, Executable executable, Set<java.lang.reflect.Type> unavailable) {
    if (type.getOwnerType() instanceof ParameterizedType) {
      return false;
    }
    Set<java.lang.reflect.Type> instantiated = new HashSet<>();
    for (java.lang.reflect.Type argument : type.getActualTypeArguments()) {
      if (argument instanceof WildcardType) {
        WildcardType wildcard = (WildcardType) argument;
        if (wildcard.getLowerBounds().length > 0) {
          return false;
        }
        argument = wildcard.getUpperBounds()[0];
        if (argument.equals(Object.class)) {
          continue;
        }
      }
      if (!isTypeParameter(argument, executable)
          || !hasOnlyObjectBound((TypeVariable<?>) argument)
          || unavailable.contains(argument)
          || !instantiated.add(argument)) {
        return false;
      }
    }
    unavailable.addAll(instantiated);
    return true;
  }

  /**
   * Returns true if the only bound of {@code typeVariable} is {@code Object}.
   *
   * @param typeVariable a type variable
   * @return true if the only bound of {@code typeVariable} is {@code Object}
   */
  private static boolean hasOnlyObjectBound(TypeVariable<?> typeVariable) {
    return Arrays.equals(typeVariable.getBounds(), new Class<?>[] {Object.class});
  }

  /**
   * Returns the element type of an array type whose element type is generic.
   *
   * @param type a type
   * @return the element type of {@code type}, or {@code type} if it is not a generic array type
   */
  private static java.lang.reflect.Type getElementType(java.lang.reflect.Type type) {
    while (type instanceof GenericArrayType) {
      type = ((GenericArrayType) type).getGenericComponentType();
    }
    return type;
  }

  /**
   * Adds to {@code variables} each type variable that {@code type} mentions.
   *
   * @param type a bound of a type parameter, or a part of one
   * @param variables the set to add to
   */
  private static void addTypeVariables(
      java.lang.reflect.Type type, Set<java.lang.reflect.Type> variables) {
    if (type instanceof TypeVariable) {
      variables.add(type);
    } else if (type instanceof GenericArrayType) {
      addTypeVariables(((GenericArrayType) type).getGenericComponentType(), variables);
    } else if (type instanceof ParameterizedType) {
      for (java.lang.reflect.Type argument : ((ParameterizedType) type).getActualTypeArguments()) {
        addTypeVariables(argument, variables);
      }
    } else if (type instanceof WildcardType) {
      for (java.lang.reflect.Type bound : ((WildcardType) type).getUpperBounds()) {
        addTypeVariables(bound, variables);
      }
      for (java.lang.reflect.Type bound : ((WildcardType) type).getLowerBounds()) {
        addTypeVariables(bound, variables);
      }
    }
  }

  /**
   * Returns true if {@code type} is a type parameter of {@code executable}, rather than some other
   * type or a type parameter of a class.
   *
   * @param type a type
   * @param executable a method or constructor
   * @return true if {@code type} is a type parameter of {@code executable}
   */
  private static boolean isTypeParameter(java.lang.reflect.Type type, Executable executable) {
    return type instanceof TypeVariable
        && ((TypeVariable<?>) type).getGenericDeclaration().equals(executable);
  }

  /** A type to which source code casts an argument. It has no type argument except {@code ?}. */
  private static final class GeneralType {

    /** Source code for the type, such as {@code java.util.List<?>}. */
    final String name;

    /** The erasure of the type, or of each component of an intersection type. */
    final List<Class<?>> erasures;

    /** True if each type argument of the type is {@code ?}; false if the type has none. */
    final boolean hasWildcards;

    /**
     * Creates a GeneralType.
     *
     * @param name source code for the type
     * @param erasures the erasure of the type, or of each component of an intersection type
     * @param hasWildcards true if each type argument of the type is {@code ?}
     */
    GeneralType(String name, List<Class<?>> erasures, boolean hasWildcards) {
      this.name = name;
      this.erasures = erasures;
      this.hasWildcards = hasWildcards;
    }
  }

  /**
   * Returns, for each parameter of {@code callee}, a type that is as general as {@code callee}
   * accepts. An element is null if the parameter type contains no type variable or type argument.
   *
   * <p>A type has wildcards, which make more overloads inapplicable, unless that would make {@code
   * callee} inapplicable; then it is raw. For example, {@code <T> f(T, Box<T>)} does not accept an
   * {@code Object} and a {@code Box<?>}, but it accepts an {@code Object} and a raw {@code Box}, by
   * an unchecked conversion. Likewise, {@code <T> f(Box<T>, Box<T>)} accepts a {@code Box<?>} and a
   * raw {@code Box}.
   *
   * @param callee a method or constructor
   * @param count the number of parameters, not counting an outer instance
   * @param accessibility the predicate for whether a test can access a class
   * @return the general type for each of the last {@code count} parameters, or null if source code
   *     cannot write some general type
   */
  private static @Nullable List<@Nullable GeneralType> getGeneralTypes(
      Executable callee, int count, AccessibilityPredicate accessibility) {
    // The type parameters that a type argument `?` must not instantiate.
    Set<java.lang.reflect.Type> unavailable = new HashSet<>();
    for (java.lang.reflect.Type type : callee.getGenericParameterTypes()) {
      unavailable.add(getElementType(type));
    }
    for (TypeVariable<?> typeParameter : callee.getTypeParameters()) {
      if (!hasOnlyObjectBound(typeParameter)) {
        unavailable.add(typeParameter);
      }
      for (java.lang.reflect.Type bound : typeParameter.getBounds()) {
        addTypeVariables(bound, unavailable);
      }
    }
    List<@Nullable GeneralType> result = new ArrayList<>(count);
    for (java.lang.reflect.Type type : lastElements(callee.getGenericParameterTypes(), count)) {
      if (type instanceof Class) {
        result.add(null);
        continue;
      }
      int dimensions = 0;
      while (type instanceof GenericArrayType) {
        type = ((GenericArrayType) type).getGenericComponentType();
        dimensions++;
      }
      List<Class<?>> erasures = getErasures(type);
      if (dimensions > 0 && erasures.size() > 1) {
        // Java has no syntax for an array whose element type is an intersection type.
        return null;
      }
      StringJoiner name = new StringJoiner(" & ");
      for (Class<?> erasure : erasures) {
        if (!accessibility.isAccessible(erasure)) {
          return null;
        }
        name.add(String.valueOf(erasure.getCanonicalName()));
      }
      String suffix = String.join("", Collections.nCopies(dimensions, "[]"));
      boolean hasWildcards =
          dimensions == 0
              && type instanceof ParameterizedType
              && acceptsWildcards((ParameterizedType) type, callee, unavailable);
      if (hasWildcards) {
        int numArguments = ((ParameterizedType) type).getActualTypeArguments().length;
        suffix = "<" + String.join(", ", Collections.nCopies(numArguments, "?")) + ">";
      }
      for (int i = 0; i < dimensions; i++) {
        erasures =
            CollectionsPlume.mapList(
                (Class<?> erasure) -> Array.newInstance(erasure, 0).getClass(), erasures);
      }
      result.add(new GeneralType(name + suffix, erasures, hasWildcards));
    }
    return result;
  }

  /**
   * Returns the erasure of {@code type}. If {@code type} is a type variable, returns the erasure of
   * each of its bounds, except a bound that is a supertype of another bound.
   *
   * @param type a class, a parameterized type, or a type variable
   * @return the erasure of {@code type}, or of its bounds
   */
  private static List<Class<?>> getErasures(java.lang.reflect.Type type) {
    Set<Class<?>> erasures = new LinkedHashSet<>();
    if (type instanceof Class) {
      erasures.add((Class<?>) type);
    } else if (type instanceof ParameterizedType) {
      erasures.add((Class<?>) ((ParameterizedType) type).getRawType());
    } else {
      for (java.lang.reflect.Type bound : ((TypeVariable<?>) type).getBounds()) {
        erasures.addAll(getErasures(bound));
      }
    }
    List<Class<?>> result = new ArrayList<>(erasures);
    result.removeIf(
        c -> erasures.stream().anyMatch(other -> !other.equals(c) && c.isAssignableFrom(other)));
    return result;
  }
}
