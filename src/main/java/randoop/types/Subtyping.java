package randoop.types;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Subtyping and type-argument containment (JLS sections 4.10 and 4.5.1) for reference types in
 * which some type variables stand for unknown types, as determined by {@link
 * Substitution#isUnknown(ReferenceType)}, and every other type variable stands for itself. With a
 * substitution that has no unknowns, these are the ordinary relations.
 *
 * <p>These relations differ from {@link ReferenceType#isSubtypeOfOrEqualTo(Type)}, which treats a
 * raw type, and every parameterized type of a class, as a subtype of the generic form of that
 * class: for example, raw {@code List} and {@code List<String>} are subtypes of {@code List<E>},
 * where {@code E} is the type parameter of {@code List}, though not of {@code List<T>} for another
 * type variable {@code T}. Here, {@code E} stands for itself, as any other type variable does.
 *
 * <p>These relations also differ from {@link ParameterBound#isUpperBound(Type, Substitution)},
 * which, unless the bound or the argument is a type variable, compares the bound with the argument
 * by instantiating the bound, and so treats as an unknown every type variable in the bound that
 * does not stand for itself. A type variable stands for itself if the substitution put it in the
 * bound, or if the substitution instantiates some type parameter and the type variable is not an
 * unknown, as determined by {@link Substitution#isUnknown(ReferenceType)}, such as a type parameter
 * of an enclosing class.
 *
 * <p>These relations are approximate: they do not require two occurrences of an unknown to stand
 * for the same type.
 */
final class Subtyping {

  /**
   * The type variables whose upper bounds {@link #upperBoundCanBeSubtype} is comparing. Copies of a
   * type variable are equal, so a copy with other bounds counts as the type variable.
   */
  private static final Set<TypeVariable> upperBoundsInProgress = new HashSet<>();

  /**
   * The (type, otherType, substitution) lists of the checks by {@link #isSubtypeOrEqual} of a
   * parameterized supertype that are executing. Such a check can repeat itself: for {@code C<T>
   * implements G<G<? super C<T>>>}, checking that {@code C<String>} is a subtype of {@code G<?
   * super C<String>>} checks that {@code G<? super C<String>>} contains {@code G<? super
   * C<String>>}, which checks that {@code C<String>} is a subtype of {@code G<? super C<String>>}.
   * The repeated check returns true: it succeeds if the rest of the original check succeeds.
   */
  private static final Set<List<Object>> subtypeChecksInProgress = new HashSet<>();

  /** Do not instantiate. */
  private Subtyping() {
    throw new Error("Do not instantiate");
  }

  /**
   * Returns true if {@code type} is a subtype of, or equal to, {@code otherType}. Every type
   * variable stands for itself.
   *
   * @param type the possible subtype
   * @param otherType the possible supertype
   * @return true if {@code type} is a subtype of, or equal to, {@code otherType}
   */
  static boolean isSubtypeOrEqual(ReferenceType type, ReferenceType otherType) {
    return isSubtypeOrEqual(type, otherType, Substitution.EMPTY);
  }

  /**
   * Returns true if {@code type} is a subtype of, or equal to, {@code otherType}.
   *
   * @param type the possible subtype
   * @param otherType the possible supertype, which can contain unknowns
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code type} is a subtype of, or equal to, {@code otherType}
   */
  static boolean isSubtypeOrEqual(
      ReferenceType type, ReferenceType otherType, Substitution substitution) {
    // A cyclic declaration can make a query depend on itself:  for `class C implements
    // I<I<? super C>>`, whether C <: I<? super C> depends on whether I<? super C> contains
    // I<? super C>... and thus on whether C <: I<? super C>.  As for any recursive bound, assume
    // that the repeated query succeeds; the outer query checks everything else.
    List<SubtypeQuery> inProgress = activeQueries.get();
    for (SubtypeQuery query : inProgress) {
      if (query.isSameQuery(type, otherType, substitution)) {
        return true;
      }
    }
    // An expansive declaration can make a query depend on a chain of queries none of which repeats
    // an earlier one, because each step captures a wildcard and so creates new capture variables:
    // for `class C<T> implements I<I<? super C<? extends T>>>`, whether C<?> <: I<? super C<?>>
    // depends on whether C<?> <: I<? super C<? extends CAP1>>, which depends on whether
    // C<? extends CAP1> <: I<? super C<? extends CAP2>>, and so on, with a new capture variable at
    // each step.  Such a chain does not end, so give up once the queries are nested too deeply, and
    // conservatively report that the type is not a subtype.
    if (inProgress.size() >= MAX_QUERY_DEPTH) {
      return false;
    }
    inProgress.add(new SubtypeQuery(type, otherType, substitution));
    try {
      return isSubtypeOrEqualUnchecked(type, otherType, substitution);
    } finally {
      inProgress.remove(inProgress.size() - 1);
    }
  }

  /**
   * The greatest number of nested queries by {@link #isSubtypeOrEqual(ReferenceType, ReferenceType,
   * Substitution)}. A deeper query returns false. The types that Randoop compares are nested much
   * less deeply.
   */
  private static final int MAX_QUERY_DEPTH = 50;

  /** The queries by {@link #isSubtypeOrEqual} that are in progress in the current thread. */
  @SuppressWarnings("nullness:type.argument") // withInitial: get() never returns null
  private static final ThreadLocal<List<SubtypeQuery>> activeQueries =
      ThreadLocal.withInitial(ArrayList::new);

  /** A query by {@link #isSubtypeOrEqual(ReferenceType, ReferenceType, Substitution)}. */
  private static final class SubtypeQuery {
    /** The possible subtype. */
    final ReferenceType type;

    /** The possible supertype. */
    final ReferenceType otherType;

    /** The type substitution. */
    final Substitution substitution;

    /**
     * Creates a query.
     *
     * @param type the possible subtype
     * @param otherType the possible supertype
     * @param substitution the type substitution
     */
    SubtypeQuery(ReferenceType type, ReferenceType otherType, Substitution substitution) {
      this.type = type;
      this.otherType = otherType;
      this.substitution = substitution;
    }

    /**
     * Returns true if this query asks the same question as the given one. The substitutions must
     * map the same type variables to identical types, and must agree on which type variables they
     * map to themselves. {@link Substitution#equals(Object)} does not suffice: a substitution that
     * maps a type variable to itself, which can make it an unknown, is equal to one that maps it to
     * a copy of it with other bounds, which fixes it (see {@link
     * Substitution#isUnknown(ReferenceType)}).
     *
     * @param type the possible subtype
     * @param otherType the possible supertype
     * @param substitution the type substitution
     * @return true if this query asks the same question as the given one
     */
    boolean isSameQuery(ReferenceType type, ReferenceType otherType, Substitution substitution) {
      // Equal substitutions have the same keys, so consistency means that they map each key to an
      // identical type, and agree on whether they map it to itself.
      return this.substitution.equals(substitution)
          && this.substitution.isConsistentWith(substitution)
          && TypeVariable.areIdentical(this.type, type)
          && TypeVariable.areIdentical(this.otherType, otherType);
    }
  }

  /**
   * Returns true if {@code type} is a subtype of, or equal to, {@code otherType}. Does not guard
   * against recursion; see {@link #isSubtypeOrEqual(ReferenceType, ReferenceType, Substitution)}.
   *
   * @param type the possible subtype
   * @param otherType the possible supertype, which may contain unknowns
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code type} is a subtype of, or equal to, {@code otherType}
   */
  private static boolean isSubtypeOrEqualUnchecked(
      ReferenceType type, ReferenceType otherType, Substitution substitution) {
    if (isIdentical(type, otherType) || otherType.isObject()) {
      return true;
    }
    // The null type is a subtype of every reference type (JLS section 4.10.2).
    if (type.equals(JavaTypes.NULL_TYPE)) {
      return true;
    }
    if (type instanceof GenericClassType) {
      // Compare the generic form of a class as an InstantiatedType, whose supertypes are the ones
      // that its class declares.  The strict supertypes of a GenericClassType are the generic
      // forms of their classes:  for `class Child<X> extends Parent<String>`, the superclass of the
      // GenericClassType is Parent<P>, where P is the type parameter of Parent, not Parent<String>.
      // Likewise, getMatchingSupertype, below, searches only the strict supertypes of a
      // GenericClassType, so List<E> would not be a subtype of List<?>.  A raw type is a
      // NonParameterizedType, not a GenericClassType, so it remains distinct from the generic form.
      type = ((GenericClassType) type).toInstantiatedType();
    }
    if (substitution.isUnknown(otherType)) {
      TypeVariable unknown = (TypeVariable) otherType;
      // The unknown can be the type or any of its supertypes.
      if (satisfiesBound(type, unknown, substitution)) {
        return true;
      }
      if (type instanceof ClassOrInterfaceType) {
        // As below, the supertypes are those of the capture conversion.
        ClassOrInterfaceType capturedType = captureWildcardArguments((ClassOrInterfaceType) type);
        Set<ClassOrInterfaceType> supertypes = capturedType.getSupertypesStrict();
        for (ClassOrInterfaceType supertype : supertypes) {
          if (satisfiesBound(supertype, unknown, substitution)) {
            return true;
          }
        }
        // The unknown can also be a wildcard widening C<?, ..., ?> of the type or of one of its
        // supertypes.  For `C<X> implements Comparable<C<?>>`, C<?> satisfies the bound
        // `K extends Comparable<K>`, though C<String> does not.
        List<TypeVariable> allowedVariables = type.getTypeParameters();
        Set<ReferenceType> widenings = new LinkedHashSet<>();
        TypeVariable.addWildcardWidening(type, allowedVariables, widenings);
        for (ClassOrInterfaceType supertype : supertypes) {
          TypeVariable.addWildcardWidening(supertype, allowedVariables, widenings);
        }
        for (ReferenceType widening : widenings) {
          if (satisfiesBound(widening, unknown, substitution)) {
            return true;
          }
        }
        return false;
      }
      if (!type.isVariable()) {
        return false;
      }
      // Try the supertypes of the type variable, below.
    }
    if (type.isVariable()) {
      // An upper bound of a type variable's upper bound is an upper bound of the type variable.
      ParameterBound upperBound = ((TypeVariable) type).getResolvedUpperTypeBound();
      if (upperBound.hasUpperBound(otherType, substitution)) {
        return true;
      }
      // Otherwise, a type variable is a subtype only of a type variable whose lower bound it is a
      // subtype of, as for T and a capture of `? super T`.
      if (!otherType.isVariable()) {
        return false;
      }
    }
    if (otherType.isVariable()) {
      // A type variable that stands for itself is a supertype of its lower bound.
      ParameterBound lowerBound = ((TypeVariable) otherType).getResolvedLowerTypeBound();
      if (!(lowerBound instanceof ReferenceBound)) {
        return false;
      }
      ReferenceType lowerBoundType = ((ReferenceBound) lowerBound).getBoundType();
      return !lowerBoundType.equals(JavaTypes.NULL_TYPE)
          && isSubtypeOrEqual(type, lowerBoundType, substitution);
    }
    if (otherType instanceof GenericClassType) {
      // The generic form of a class, such as List<E>, can be represented as a GenericClassType or
      // as an InstantiatedType.  Compare it as an InstantiatedType, whose type arguments are
      // compared by containment, as for any other parameterized type.  type.isSubtypeOfOrEqualTo,
      // below, would treat every parameterized type of the class, such as List<String>, as a
      // subtype of the generic form; but here, E stands for itself, as any other type variable
      // that is not an unknown does.  (A GenericClassType that equals otherType is identical to it,
      // as tested above.)
      otherType = ((GenericClassType) otherType).toInstantiatedType();
    }
    if (type.isArray() && otherType.isArray()) {
      Type componentType = ((ArrayType) type).getComponentType();
      Type otherComponentType = ((ArrayType) otherType).getComponentType();
      if (componentType.isReferenceType() && otherComponentType.isReferenceType()) {
        return isSubtypeOrEqual(
            (ReferenceType) componentType, (ReferenceType) otherComponentType, substitution);
      }
      return componentType.equals(otherComponentType);
    }
    if (otherType instanceof InstantiatedType && type instanceof ClassOrInterfaceType) {
      InstantiatedType otherInstantiatedType = (InstantiatedType) otherType;
      // A type with wildcard arguments is a subtype of whatever its capture is a subtype of (JLS
      // section 4.10.2).  Capture this type before finding its supertype:  for
      // `C<T> implements Comparable<List<T>>`, the supertype of C<?> is Comparable<List<CAP>>, not
      // Comparable<List<?>>, whose nested wildcard capture conversion would not convert.
      List<Object> check = Arrays.asList(type, otherType, substitution);
      if (!subtypeChecksInProgress.add(check)) {
        // This check depends on itself, so assume it holds. Any other condition still holds or
        // fails on its own.
        return true;
      }
      try {
        ClassOrInterfaceType capturedType = captureWildcardArguments((ClassOrInterfaceType) type);
        InstantiatedType supertype = findMatchingSupertype(capturedType, otherInstantiatedType);
        if (supertype == null) {
          return false;
        }
        supertype = supertype.applyCaptureConversion();
        return argumentsContained(supertype, otherInstantiatedType, substitution);
      } finally {
        subtypeChecksInProgress.remove(check);
      }
    }
    if (otherType instanceof NonParameterizedType
        && hasNonRawOwner((NonParameterizedType) otherType)
        && type instanceof ClassOrInterfaceType) {
      // A member class that declares no type parameters, of a parameterized type, such as
      // Outer<String>.Inner.  isSubtypeOfOrEqualTo would cast it to InstantiatedType, which it is
      // not, so compare the enclosing types here.  This includes a member class of the generic
      // form of a class, such as Outer<T>.Inner, whose enclosing type can be a GenericClassType;
      // isSubtypeOfOrEqualTo would treat every Outer<...>.Inner as a subtype of it, but here, T
      // stands for itself.
      ClassOrInterfaceType supertype;
      if (type.isRawtype()) {
        // The supertypes of a raw type are erased (JLS section 4.8), so raw Sub, where Sub<U>
        // extends Outer<String>.Inner, is assignable to Outer<String>.Inner or Outer<?>.Inner only
        // by unchecked conversion.  But the erasure of a non-generic superclass, such as Bridge in
        // Sub<U> extends Bridge, has the superclass that Bridge declares, such as
        // Outer<String>.Inner.  As in ClassOrInterfaceType.isSubtypeOfOrEqualTo, use only a
        // superclass that erasure did not produce.  (A member class that declares no type
        // parameters, like otherType, is never raw, and it is a class, not an interface.)  A raw
        // type has no wildcard arguments to capture.
        supertype =
            ((ClassOrInterfaceType) type).getUnerasedSuperclassOfClass(otherType.getRuntimeClass());
      } else {
        // As above, capture this type before finding its supertype.  For
        // `Child<N extends Number> extends Outer<N>.Inner`, the supertype of Child<?> is
        // Outer<CAP>.Inner, where CAP extends Number, not Outer<?>.Inner, whose capture would lose
        // the bound of N.
        // As in findMatchingSupertype, search the supertypes of the identity instantiation of a
        // GenericClassType, whose own supertypes are those of its raw class:  for `Child<U> extends
        // Outer<Integer>.Inner`, they would contain Outer<T>.Inner rather than
        // Outer<Integer>.Inner.
        ClassOrInterfaceType capturedType =
            captureWildcardArguments(identityInstantiation((ClassOrInterfaceType) type));
        supertype = findSupertypeOfClass(capturedType, otherType.getRuntimeClass());
      }
      if (supertype == null) {
        return false;
      }
      // As for an InstantiatedType above, capture the wildcards, such as in Outer<? extends
      // Integer>.Inner, so that a wildcard of otherType can contain the capture variable.
      supertype = supertype.applyCaptureConversion();
      return argumentsContained(supertype, (ClassOrInterfaceType) otherType, substitution);
    }
    return type.isSubtypeOfOrEqualTo(otherType);
  }

  /**
   * Returns the given type or the supertype of it that is an instantiation of the generic class of
   * {@code goalType}, or null if there is none.
   *
   * <p>Unlike {@link ClassOrInterfaceType#getMatchingSupertype(GenericClassType)}, this handles a
   * {@link GenericClassType} receiver, such as {@code Comparable<E>}, by searching the supertypes
   * of its identity instantiation. If its own generic class is the goal, the result is that
   * identity instantiation. The supertypes of a {@link GenericClassType} itself are those of its
   * raw class, which do not preserve the relationship between its type parameters and theirs, and
   * {@code getMatchingSupertype} fails on such a supertype that is the generic goal class. Also,
   * the result has the runtime class of {@code goalType}. {@code getMatchingSupertype} can return a
   * member class of another class, such as {@code Outer<String>.A<Integer>} for {@code
   * Outer<T>.B<X>}, because it compares only the enclosing types of member classes.
   *
   * @param type a type
   * @param goalType a parameterized type
   * @return the supertype of {@code type}, or {@code type} itself, that instantiates the generic
   *     class of {@code goalType}, or null
   */
  private static @Nullable InstantiatedType findMatchingSupertype(
      ClassOrInterfaceType type, InstantiatedType goalType) {
    GenericClassType goalClass = goalType.getGenericClassType();
    ClassOrInterfaceType receiver = identityInstantiation(type);
    // For an InstantiatedType receiver whose generic class is the goal, this is the receiver.
    InstantiatedType result = receiver.getMatchingSupertype(goalClass);
    if (result == null || !result.getRuntimeClass().equals(goalType.getRuntimeClass())) {
      return null;
    }
    return result;
  }

  /**
   * Returns the identity instantiation of the given type, if it is a {@link GenericClassType}, such
   * as {@code Outer<T>} as an {@link InstantiatedType} whose type argument is {@code T}. Otherwise,
   * returns the type itself. A {@link GenericClassType} and its identity instantiation denote the
   * same type, but only an {@link InstantiatedType} has type arguments that can be compared. A raw
   * type is not a {@link GenericClassType}, so it remains distinct.
   *
   * @param type a type
   * @return the identity instantiation of {@code type}, or {@code type} itself
   */
  private static ClassOrInterfaceType identityInstantiation(ClassOrInterfaceType type) {
    if (!(type instanceof GenericClassType)) {
      return type;
    }
    GenericClassType genericType = (GenericClassType) type;
    InstantiatedType result = new InstantiatedType(genericType, genericType.getTypeArguments());
    result.enclosingType = genericType.enclosingType;
    return result;
  }

  /**
   * Returns the capture conversion of the given type, if it has a wildcard type argument, or the
   * type itself otherwise. The supertypes of a type are computed from its capture conversion,
   * because substituting a wildcard into a supertype can create an invalid type: for {@code class
   * C<T> implements Box<T[]>}, the supertype of {@code C<?>} would be an array of a wildcard.
   *
   * @param type a type
   * @return the capture conversion of {@code type}
   */
  private static ClassOrInterfaceType captureWildcardArguments(ClassOrInterfaceType type) {
    if (!type.hasWildcardArgument()) {
      return type;
    }
    return type.applyCaptureConversion();
  }

  /**
   * Returns true if {@code type} is a member class, and some type in its chain of enclosing types
   * is a {@link ParameterizedType}: an instantiated type, such as {@code Outer<String>} in {@code
   * Outer<String>.Inner}, or the generic form of a class, such as {@code Outer<T>} in {@code
   * Outer<T>.Inner}. Returns false for a member class of a raw type, such as {@code Inner} in raw
   * {@code Outer}.
   *
   * @param type a class or interface type
   * @return true if an enclosing type of {@code type} is parameterized or generic
   */
  static boolean hasNonRawOwner(ClassOrInterfaceType type) {
    ClassOrInterfaceType current = type;
    while (current.isMemberClass()) {
      current = current.enclosingType;
      if (current instanceof ParameterizedType) {
        return true;
      }
      if (current.isRawtype()) {
        // The member classes of a raw type are raw (JLS section 4.8).
        return false;
      }
    }
    return false;
  }

  /**
   * Returns the given type or the supertype of it whose runtime class is the given class.
   *
   * <p>If neither {@code type} nor the given class is an interface, searches only the superclasses
   * of {@code type}. Reading the generic interfaces of a class can fail, with a {@code
   * TypeNotPresentException}, if a type in them is not on the class path, though only the
   * superclass is needed.
   *
   * @param type a type
   * @param runtimeClass a class
   * @return {@code type} or its supertype whose runtime class is {@code runtimeClass}, or null if
   *     there is none
   */
  private static @Nullable ClassOrInterfaceType findSupertypeOfClass(
      ClassOrInterfaceType type, Class<?> runtimeClass) {
    if (type.runtimeClassIs(runtimeClass)) {
      return type;
    }
    if (!runtimeClass.isInterface() && !type.isInterface()) {
      if (!runtimeClass.isAssignableFrom(type.getRuntimeClass())) {
        return null;
      }
      // As in ClassOrInterfaceType.getUnerasedSuperclassOfClass, use the declared superclass of a
      // generic class type, whose own getSuperclass() is erased.
      for (ClassOrInterfaceType t =
              type instanceof GenericClassType
                  ? ((GenericClassType) type).getSuperclass(Substitution.EMPTY)
                  : type.getSuperclass();
          t != null;
          t =
              t instanceof GenericClassType
                  ? ((GenericClassType) t).getSuperclass(Substitution.EMPTY)
                  : t.getSuperclass()) {
        if (t.runtimeClassIs(runtimeClass)) {
          return t;
        }
      }
      return null;
    }
    for (ClassOrInterfaceType supertype : type.getSupertypesStrict()) {
      if (supertype.runtimeClassIs(runtimeClass)) {
        return supertype;
      }
    }
    return null;
  }

  /**
   * Returns true if each type argument of {@code otherType} contains the corresponding type
   * argument of {@code type}, including the type arguments of the enclosing types of member
   * classes. The two types must be instantiations of the same generic class.
   *
   * @param type a type, to which capture conversion has been applied
   * @param otherType a type, which can contain unknowns
   * @param substitution the type substitution, which determines the unknowns
   * @return true if the type arguments of {@code otherType} contain those of {@code type}
   */
  private static boolean argumentsContained(
      ClassOrInterfaceType type, ClassOrInterfaceType otherType, Substitution substitution) {
    // An enclosing type can be a GenericClassType, such as Outer in Outer<E>.Inner<Integer>, or
    // an owner type in declaration form, such as Outer<T> in Outer<T>.Middle<String>.Leaf.  Its
    // type arguments are its type parameters, such as E, which contain only themselves unless
    // they are unknowns:  Outer<Integer> is not contained by Outer<T>.
    if (otherType instanceof ParameterizedType) {
      if (!(type instanceof ParameterizedType)) {
        return false;
      }
      List<TypeArgument> typeArguments = type.getTypeArguments();
      List<TypeArgument> otherTypeArguments = otherType.getTypeArguments();
      if (typeArguments.size() != otherTypeArguments.size()) {
        return false;
      }
      for (int i = 0; i < typeArguments.size(); i++) {
        if (!contains(otherTypeArguments.get(i), typeArguments.get(i), substitution)) {
          return false;
        }
      }
    }
    // For a member class of a generic class, such as Outer<String>.Inner<Integer>, the type
    // arguments of the enclosing type must also be contained.
    if (type.isMemberClass() && otherType.isMemberClass()) {
      return argumentsContained(type.enclosingType, otherType.enclosingType, substitution);
    }
    return true;
  }

  /**
   * Returns true if the type argument {@code otherArgument} contains {@code argument} (JLS section
   * 4.5.1).
   *
   * @param otherArgument the possibly containing type argument, which can contain unknowns
   * @param argument the possibly contained type argument
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code otherArgument} contains {@code argument}
   */
  static boolean contains(
      TypeArgument otherArgument, TypeArgument argument, Substitution substitution) {
    if (!(argument instanceof ReferenceArgument)) {
      // Callers in this class apply capture conversion first, so they do not reach this case.  A
      // type argument nested within another one, as in List<? extends Integer>, is compared by
      // isSameType, which requires identical wildcards.
      return otherArgument instanceof WildcardArgument
          && argument instanceof WildcardArgument
          && wildcardContains(
              (WildcardArgument) otherArgument, (WildcardArgument) argument, substitution);
    }
    ReferenceType type = ((ReferenceArgument) argument).getReferenceType();
    if (otherArgument instanceof ReferenceArgument) {
      return isSameType(type, ((ReferenceArgument) otherArgument).getReferenceType(), substitution);
    }
    WildcardArgument wildcard = (WildcardArgument) otherArgument;
    ReferenceType boundType = getBoundType(wildcard);
    if (boundType == null) {
      return false;
    }
    if (wildcard.hasUpperBound()) {
      // ? extends B contains T if T <: B.
      return isSubtypeOrEqual(type, boundType, substitution);
    }
    // ? super B contains T if B <: T.
    return canBeSubtype(boundType, type, substitution);
  }

  /**
   * Returns true if the wildcard {@code otherWildcard} contains the wildcard {@code wildcard} (JLS
   * section 4.5.1): {@code ? extends S} contains {@code ? extends T} if {@code T <: S}; {@code ?
   * super S} contains {@code ? super T} if {@code S <: T}; and {@code ?}, which is {@code ? extends
   * Object}, contains every wildcard.
   *
   * @param otherWildcard the possibly containing wildcard, whose bound may contain unknowns
   * @param wildcard the possibly contained wildcard
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code otherWildcard} contains {@code wildcard}
   */
  private static boolean wildcardContains(
      WildcardArgument otherWildcard, WildcardArgument wildcard, Substitution substitution) {
    if (isSameWildcard(wildcard, otherWildcard, substitution)) {
      return true;
    }
    ReferenceType otherBoundType = getBoundType(otherWildcard);
    ReferenceType boundType = getBoundType(wildcard);
    if (otherBoundType == null || boundType == null) {
      return false;
    }
    if (otherWildcard.hasUpperBound()) {
      if (otherBoundType.isObject()) {
        return true;
      }
      return wildcard.hasUpperBound() && isSubtypeOrEqual(boundType, otherBoundType, substitution);
    }
    return !wildcard.hasUpperBound() && canBeSubtype(otherBoundType, boundType, substitution);
  }

  /**
   * Returns true if {@code lowerType} is a subtype of, or equal to, {@code type}. If {@code
   * lowerType} is an unknown, returns true if some choice for it is a subtype of {@code type}:
   * {@code type} itself, the lower bound of {@code type} if it is a type variable, or the unknown's
   * upper bound or a member of it, if it is an intersection. The result is also true if the
   * unknown's upper bound is an intersection that has a member that is a subtype of {@code type},
   * since every choice for the unknown is a subtype of that member. If {@code lowerType} contains
   * unknowns, as {@code List<B>} does, compares its components with those of {@code type}, or, if
   * {@code type} is a type variable, with those of the lower bound of {@code type}. If {@code
   * lowerType} is a type variable that stands for itself, but whose upper bound contains unknowns,
   * also compares its upper bound with {@code type}.
   *
   * @param lowerType the possible subtype, which can be or contain unknowns
   * @param type the possible supertype
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code lowerType} is, or can be chosen to be, a subtype of {@code type}
   */
  /*package*/ static boolean canBeSubtype(
      ReferenceType lowerType, ReferenceType type, Substitution substitution) {
    if (!substitution.isUnknown(lowerType)) {
      if (isSubtypeOrEqual(lowerType, type, substitution)) {
        return true;
      }
      // isSubtypeOrEqual recognizes unknowns only in its second argument.
      if (!hasUnknown(lowerType, substitution)) {
        return false;
      }
      // compoundCanBeSubtype also compares lowerType with the lower bound of a type variable type,
      // such as the capture CAP of `? super List<String>`:  List<X> can be a subtype of CAP by
      // choosing String for X.  The upper bound of `type` is no such evidence.
      if (compoundCanBeSubtype(lowerType, type, substitution)) {
        return true;
      }
      // A type variable that stands for itself, but whose upper bound contains unknowns, is a
      // subtype of whatever a choice of its upper bound is a subtype of.  For Z extends List<X>,
      // where X is an unknown, Z can be a subtype of List<String> by choosing String for X, which
      // isSubtypeOrEqual cannot do, because it recognizes unknowns only in its second argument.
      return lowerType.isVariable()
          && upperBoundCanBeSubtype((TypeVariable) lowerType, type, substitution);
    }
    TypeVariable unknown = (TypeVariable) lowerType;
    if (satisfiesBound(type, unknown, substitution)) {
      return true;
    }
    if (type.isVariable()) {
      ParameterBound lowerBound = ((TypeVariable) type).getResolvedLowerTypeBound();
      if (lowerBound instanceof ReferenceBound) {
        ReferenceType lowerBoundType = ((ReferenceBound) lowerBound).getBoundType();
        if (!lowerBoundType.equals(JavaTypes.NULL_TYPE)
            && satisfiesBound(lowerBoundType, unknown, substitution)) {
          return true;
        }
      }
    }
    // Try the unknown's upper bound, or each member of an intersection upper bound.
    ParameterBound unknownBound = unknown.getResolvedUpperTypeBound();
    // Every choice for the unknown is a subtype of its upper bound, and of every member of an
    // intersection upper bound.  For `B extends Number & Runnable`, B is a subtype of Runnable,
    // though Runnable, which is not a Number, cannot be B.  For `B extends Comparable<B>`, B is a
    // subtype of Comparable<?>, though neither Comparable<?> nor Comparable<B> can be B.
    if (unknownBound.hasUpperBound(type, substitution)) {
      return true;
    }
    if (unknownBound instanceof ReferenceBound) {
      return boundCanBeSubtype((ReferenceBound) unknownBound, type, unknown, substitution);
    }
    if (unknownBound instanceof IntersectionTypeBound) {
      // Each member of the intersection is a candidate.  For `B extends Number & Serializable`,
      // B can be Number, which is a subtype of Serializable.
      for (ParameterBound member : ((IntersectionTypeBound) unknownBound).getBounds()) {
        if (member instanceof ReferenceBound
            && boundCanBeSubtype((ReferenceBound) member, type, unknown, substitution)) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Returns true if a type in the upper bound of {@code variable}, a type variable that stands for
   * itself, can be chosen to be a subtype of, or equal to, {@code type}, as determined by {@link
   * #canBeSubtype}. Then {@code variable} is a subtype of {@code type} for that choice of the
   * unknowns in its upper bound.
   *
   * @param variable a type variable that is not an unknown
   * @param type the possible supertype
   * @param substitution the type substitution, which determines the unknowns
   * @return true if a type in the upper bound of {@code variable} can be chosen to be a subtype of
   *     {@code type}
   */
  private static boolean upperBoundCanBeSubtype(
      TypeVariable variable, ReferenceType type, Substitution substitution) {
    // An upper bound can mention the type variable itself, as in Z extends Comparable<Z>, so the
    // comparison of the upper bound can reach the same type variable again.  The repeated
    // comparison fails, which leaves the result to the rest of the original comparison.
    if (!upperBoundsInProgress.add(variable)) {
      return false;
    }
    try {
      ParameterBound upperBound = variable.getResolvedUpperTypeBound();
      List<ParameterBound> members =
          upperBound instanceof IntersectionTypeBound
              ? ((IntersectionTypeBound) upperBound).getBounds()
              : Collections.singletonList(upperBound);
      for (ParameterBound member : members) {
        ReferenceType memberType = ReferenceBound.asReferenceType(member);
        if (memberType != null
            && !memberType.isObject()
            && canBeSubtype(memberType, type, substitution)) {
          return true;
        }
      }
      return false;
    } finally {
      upperBoundsInProgress.remove(variable);
    }
  }

  /**
   * Returns true if the given type contains an unknown.
   *
   * @param type a type
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code type} contains an unknown
   */
  /*package*/ static boolean hasUnknown(ReferenceType type, Substitution substitution) {
    for (TypeVariable variable : type.getTypeParameters()) {
      if (substitution.isUnknown(variable)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if {@code lowerType}, an array or class type that contains unknowns, can be chosen
   * to be a subtype of, or equal to, {@code type}, by comparing their component types or type
   * arguments, including the type arguments of the enclosing types of member classes. If {@code
   * type} is a type variable, such as the capture of {@code ? super List<String>}, compares {@code
   * lowerType} with the lower bound of {@code type}, which is a subtype of {@code type}.
   *
   * @param lowerType the possible subtype, which contains unknowns but is not an unknown
   * @param type the possible supertype
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code lowerType} can be chosen to be a subtype of {@code type}
   */
  private static boolean compoundCanBeSubtype(
      ReferenceType lowerType, ReferenceType type, Substitution substitution) {
    if (type.isVariable()) {
      // As in isSubtypeOrEqual, a type variable is a supertype of its lower bound.  For the capture
      // of `? super List<String>`, List<U> can be a subtype of it, by choosing String for U.
      ParameterBound lowerBound = ((TypeVariable) type).getResolvedLowerTypeBound();
      if (!(lowerBound instanceof ReferenceBound)) {
        return false;
      }
      ReferenceType lowerBoundType = ((ReferenceBound) lowerBound).getBoundType();
      return !lowerBoundType.equals(JavaTypes.NULL_TYPE)
          && canBeSubtype(lowerType, lowerBoundType, substitution);
    }
    if (lowerType.isArray() && type.isArray()) {
      Type componentType = ((ArrayType) lowerType).getComponentType();
      Type otherComponentType = ((ArrayType) type).getComponentType();
      if (componentType.isReferenceType() && otherComponentType.isReferenceType()) {
        return canBeSubtype(
            (ReferenceType) componentType, (ReferenceType) otherComponentType, substitution);
      }
      return componentType.equals(otherComponentType);
    }
    // As in isSubtypeOrEqual, compare the generic form of a class as an InstantiatedType, so that
    // both representations of it give the same result, and so that the supertypes of lowerType
    // are the ones that its class declares.
    if (type instanceof GenericClassType) {
      type = ((GenericClassType) type).toInstantiatedType();
    }
    if (lowerType instanceof GenericClassType) {
      lowerType = ((GenericClassType) lowerType).toInstantiatedType();
    }
    if (type instanceof InstantiatedType && lowerType instanceof ClassOrInterfaceType) {
      // As in isSubtypeOrEqual, compute the supertypes from the capture conversion.  It leaves the
      // unknowns, which are not wildcards, unchanged.  For `C<A, B> implements Pair<A, B[]>`, the
      // supertype of C<X, ? super String> is Pair<X, CAP[]>, where CAP super String, not
      // Pair<X, ? extends Object[]>.
      ClassOrInterfaceType capturedType =
          captureWildcardArguments((ClassOrInterfaceType) lowerType);
      InstantiatedType supertype = findMatchingSupertype(capturedType, (InstantiatedType) type);
      return supertype != null
          && argumentsCanBeContained(supertype, (ClassOrInterfaceType) type, substitution);
    }
    if (type instanceof NonParameterizedType
        && hasNonRawOwner((NonParameterizedType) type)
        && lowerType instanceof ClassOrInterfaceType) {
      // A member class that declares no type parameters, of a parameterized type, such as
      // Outer<U>.Inner, as in isSubtypeOrEqual.  Its type arguments are those of its enclosing
      // types, so compare the enclosing types.  As isSubtypeOrEqual does, capture lowerType first.
      ClassOrInterfaceType capturedType =
          captureWildcardArguments((ClassOrInterfaceType) lowerType);
      ClassOrInterfaceType supertype = findSupertypeOfClass(capturedType, type.getRuntimeClass());
      return supertype != null
          && argumentsCanBeContained(supertype, (ClassOrInterfaceType) type, substitution);
    }
    return false;
  }

  /**
   * Returns true if each type argument of {@code type} can contain the corresponding type argument
   * of {@code lowerType}, including the type arguments of the enclosing types of member classes.
   * This is {@link #argumentsContained}, but with the unknowns in the contained type arguments. The
   * two types must be instantiations of the same generic class.
   *
   * @param lowerType a type, which can contain unknowns
   * @param type a type
   * @param substitution the type substitution, which determines the unknowns
   * @return true if the type arguments of {@code type} can contain those of {@code lowerType}
   */
  private static boolean argumentsCanBeContained(
      ClassOrInterfaceType lowerType, ClassOrInterfaceType type, Substitution substitution) {
    // As in argumentsContained, a GenericClassType enclosing type is compared by its type
    // parameters.
    if (type instanceof ParameterizedType) {
      if (!(lowerType instanceof ParameterizedType)) {
        return false;
      }
      List<TypeArgument> lowerTypeArguments = lowerType.getTypeArguments();
      List<TypeArgument> typeArguments = type.getTypeArguments();
      if (lowerTypeArguments.size() != typeArguments.size()) {
        return false;
      }
      for (int i = 0; i < typeArguments.size(); i++) {
        if (!canBeContained(typeArguments.get(i), lowerTypeArguments.get(i), substitution)) {
          return false;
        }
      }
    }
    if (lowerType.isMemberClass() && type.isMemberClass()) {
      return argumentsCanBeContained(lowerType.enclosingType, type.enclosingType, substitution);
    }
    return true;
  }

  /**
   * Returns true if the type argument {@code argument} can contain {@code lowerArgument}, which can
   * contain unknowns (JLS section 4.5.1).
   *
   * @param argument the possibly containing type argument
   * @param lowerArgument the possibly contained type argument, which can contain unknowns
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code argument} can contain {@code lowerArgument}
   */
  private static boolean canBeContained(
      TypeArgument argument, TypeArgument lowerArgument, Substitution substitution) {
    if (argument instanceof ReferenceArgument) {
      // A type argument that is a type contains only the same type.
      return lowerArgument instanceof ReferenceArgument
          ? isSameType(
              ((ReferenceArgument) argument).getReferenceType(),
              ((ReferenceArgument) lowerArgument).getReferenceType(),
              substitution)
          : lowerArgument instanceof WildcardArgument
              && isSameWildcard(argument, (WildcardArgument) lowerArgument, substitution);
    }
    WildcardArgument wildcard = (WildcardArgument) argument;
    ReferenceType boundType = getBoundType(wildcard);
    if (boundType == null) {
      return false;
    }
    if (wildcard.hasUpperBound() && boundType.isObject()) {
      return true;
    }
    ReferenceType lowerArgumentType;
    if (lowerArgument instanceof ReferenceArgument) {
      lowerArgumentType = ((ReferenceArgument) lowerArgument).getReferenceType();
    } else {
      // ? extends L is contained by ? extends B if L <: B, and ? super L by ? super B if B <: L.
      WildcardArgument lowerWildcard = (WildcardArgument) lowerArgument;
      ReferenceType lowerBoundType = getBoundType(lowerWildcard);
      if (lowerWildcard.hasUpperBound() != wildcard.hasUpperBound() || lowerBoundType == null) {
        return false;
      }
      lowerArgumentType = lowerBoundType;
    }
    if (wildcard.hasUpperBound()) {
      // ? extends B contains T if T <: B.
      return canBeSubtype(lowerArgumentType, boundType, substitution);
    }
    // ? super B contains T if B <: T.
    return isSubtypeOrEqual(boundType, lowerArgumentType, substitution);
  }

  /**
   * Returns true if the type of the given bound of an unknown is a subtype of, or equal to, {@code
   * type}, and the unknown can be that type.
   *
   * @param bound an upper bound, or a member of an intersection upper bound, of {@code unknown}
   * @param type the possible supertype
   * @param unknown a type variable that stands for an unknown type
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code unknown} can be the type of {@code bound}, which is a subtype of {@code
   *     type}
   */
  private static boolean boundCanBeSubtype(
      ReferenceBound bound, ReferenceType type, TypeVariable unknown, Substitution substitution) {
    ReferenceType boundType = bound.getBoundType().substitute(substitution);
    return isSubtypeOrEqual(boundType, type, substitution)
        && satisfiesBound(boundType, unknown, substitution);
  }

  /**
   * Returns true if {@code type} is the same type as {@code otherType}.
   *
   * @param type a type
   * @param otherType a type, which can contain unknowns
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code type} is the same type as {@code otherType}
   */
  private static boolean isSameType(
      ReferenceType type, ReferenceType otherType, Substitution substitution) {
    if (isIdentical(type, otherType)) {
      return true;
    }
    if (substitution.isUnknown(otherType)) {
      return satisfiesBound(type, (TypeVariable) otherType, substitution);
    }
    if (type.isArray() && otherType.isArray()) {
      Type componentType = ((ArrayType) type).getComponentType();
      Type otherComponentType = ((ArrayType) otherType).getComponentType();
      if (componentType.isReferenceType() && otherComponentType.isReferenceType()) {
        return isSameType(
            (ReferenceType) componentType, (ReferenceType) otherComponentType, substitution);
      }
      return componentType.equals(otherComponentType);
    }
    if (!(type instanceof ClassOrInterfaceType && otherType instanceof ClassOrInterfaceType)) {
      return false;
    }
    // A GenericClassType, such as List<E>, is the same type as its identity instantiation, but not
    // as the raw type List.
    ClassOrInterfaceType classType = identityInstantiation((ClassOrInterfaceType) type);
    ClassOrInterfaceType otherClassType = identityInstantiation((ClassOrInterfaceType) otherType);
    type = classType;
    otherType = otherClassType;
    // For a member class of a generic class, such as Outer<String>.Inner<Integer>, the enclosing
    // types must also be the same.
    if (classType.isMemberClass() != otherClassType.isMemberClass()) {
      return false;
    }
    if (classType.isMemberClass()
        && otherClassType.isMemberClass()
        && !isSameType(classType.enclosingType, otherClassType.enclosingType, substitution)) {
      return false;
    }
    if (type instanceof InstantiatedType != otherType instanceof InstantiatedType) {
      return false;
    }
    if (!(type instanceof InstantiatedType)) {
      return classType.getRuntimeClass().equals(otherClassType.getRuntimeClass());
    }
    InstantiatedType instantiatedType = (InstantiatedType) type;
    InstantiatedType otherInstantiatedType = (InstantiatedType) otherType;
    if (!instantiatedType
        .getGenericClassType()
        .equals(otherInstantiatedType.getGenericClassType())) {
      return false;
    }
    List<TypeArgument> typeArguments = instantiatedType.getTypeArguments();
    List<TypeArgument> otherTypeArguments = otherInstantiatedType.getTypeArguments();
    for (int i = 0; i < typeArguments.size(); i++) {
      TypeArgument otherTypeArgument = otherTypeArguments.get(i);
      boolean same =
          otherTypeArgument instanceof WildcardArgument
              ? isSameWildcard(
                  typeArguments.get(i), (WildcardArgument) otherTypeArgument, substitution)
              : contains(otherTypeArgument, typeArguments.get(i), substitution);
      if (!same) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if {@code argument} is the same wildcard as {@code otherWildcard}: that is, both
   * are upper-bounded or both are lower-bounded, and their bounds are the same type.
   *
   * @param argument a type argument
   * @param otherWildcard a wildcard, whose bound can contain unknowns
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code argument} is the same wildcard as {@code otherWildcard}
   */
  private static boolean isSameWildcard(
      TypeArgument argument, WildcardArgument otherWildcard, Substitution substitution) {
    if (isIdentical(argument, otherWildcard)) {
      return true;
    }
    if (!(argument instanceof WildcardArgument)) {
      return false;
    }
    WildcardArgument wildcard = (WildcardArgument) argument;
    if (wildcard.hasUpperBound() != otherWildcard.hasUpperBound()) {
      return false;
    }
    ReferenceType boundType = getBoundType(wildcard);
    ReferenceType otherBoundType = getBoundType(otherWildcard);
    return boundType != null
        && otherBoundType != null
        && isSameType(boundType, otherBoundType, substitution);
  }

  /**
   * Returns the type of the bound of the given wildcard, or null if the bound is neither a {@link
   * ReferenceBound} nor a {@link LazyParameterBound} that can be converted to one. A lazy bound,
   * such as {@code Comparable<T>} in {@code ? extends Comparable<T>}, is converted so that it can
   * be compared with types.
   *
   * @param wildcard a wildcard type argument
   * @return the type of the bound of {@code wildcard}, or null
   */
  private static @Nullable ReferenceType getBoundType(WildcardArgument wildcard) {
    ParameterBound bound = wildcard.getTypeBound();
    if (bound instanceof LazyParameterBound) {
      bound = ((LazyParameterBound) bound).toReferenceBound();
    }
    return bound instanceof ReferenceBound ? ((ReferenceBound) bound).getBoundType() : null;
  }

  /**
   * Returns true if the two types are equal, including the enclosing types of member classes at any
   * depth, and type variables in corresponding positions are identical, including their bounds (see
   * {@link TypeVariable#isIdenticalTo(TypeVariable)}). {@link Object#equals(Object)} treats copies
   * of a type variable with different bounds as equal.
   *
   * @param type a type
   * @param otherType another type
   * @return true if the types are equal, including their enclosing types
   */
  @SuppressWarnings("ReferenceEquality") // a shortcut for a type that shares structure with itself
  /*package*/ static boolean isIdentical(ReferenceType type, ReferenceType otherType) {
    // Without this test, a type whose type arguments are a single shared object, such as
    // Pair<P, P> where P is Pair<Q, Q>, would be traversed once per path through it.
    if (type == otherType) {
      return true;
    }
    if (!type.equals(otherType)) {
      return false;
    }
    if (type.isArray() && otherType.isArray()) {
      Type componentType = ((ArrayType) type).getComponentType();
      Type otherComponentType = ((ArrayType) otherType).getComponentType();
      return !(componentType.isReferenceType() && otherComponentType.isReferenceType())
          || isIdentical((ReferenceType) componentType, (ReferenceType) otherComponentType);
    }
    if (type instanceof TypeVariable && otherType instanceof TypeVariable) {
      return ((TypeVariable) type).isIdenticalTo((TypeVariable) otherType);
    }
    if (!(type instanceof ClassOrInterfaceType && otherType instanceof ClassOrInterfaceType)) {
      return true;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    ClassOrInterfaceType otherClassType = (ClassOrInterfaceType) otherType;
    if (classType.isMemberClass() != otherClassType.isMemberClass()) {
      return false;
    }
    if (classType.isMemberClass()
        && otherClassType.isMemberClass()
        && !isIdentical(classType.enclosingType, otherClassType.enclosingType)) {
      return false;
    }
    if (type instanceof InstantiatedType && otherType instanceof InstantiatedType) {
      List<TypeArgument> typeArguments = ((InstantiatedType) type).getTypeArguments();
      List<TypeArgument> otherTypeArguments = ((InstantiatedType) otherType).getTypeArguments();
      for (int i = 0; i < typeArguments.size(); i++) {
        if (!isIdentical(typeArguments.get(i), otherTypeArguments.get(i))) {
          return false;
        }
      }
    }
    return true;
  }

  /**
   * Returns true if the two type arguments are equal, including the enclosing types of member
   * classes at any depth; see {@link #isIdentical(ReferenceType, ReferenceType)}.
   *
   * @param argument a type argument
   * @param otherArgument another type argument
   * @return true if the type arguments are equal, including their enclosing types
   */
  @SuppressWarnings("ReferenceEquality") // a shortcut, as in isIdentical(ReferenceType, ...)
  private static boolean isIdentical(TypeArgument argument, TypeArgument otherArgument) {
    if (argument == otherArgument) {
      return true;
    }
    if (!argument.equals(otherArgument)) {
      return false;
    }
    if (argument instanceof ReferenceArgument && otherArgument instanceof ReferenceArgument) {
      return isIdentical(
          ((ReferenceArgument) argument).getReferenceType(),
          ((ReferenceArgument) otherArgument).getReferenceType());
    }
    if (argument instanceof WildcardArgument && otherArgument instanceof WildcardArgument) {
      ParameterBound bound = ((WildcardArgument) argument).getTypeBound();
      ParameterBound otherBound = ((WildcardArgument) otherArgument).getTypeBound();
      if (bound instanceof ReferenceBound && otherBound instanceof ReferenceBound) {
        return isIdentical(
            ((ReferenceBound) bound).getBoundType(), ((ReferenceBound) otherBound).getBoundType());
      }
    }
    return true;
  }

  /**
   * Returns true if the unknown type that {@code unknown} stands for can be {@code type}: that is,
   * if {@code type} satisfies the upper bound of {@code unknown}.
   *
   * @param type the type
   * @param unknown a type variable that stands for an unknown type
   * @param substitution the type substitution, which maps {@code unknown} to itself
   * @return true if {@code type} satisfies the upper bound of {@code unknown}
   */
  private static boolean satisfiesBound(
      ReferenceType type, TypeVariable unknown, Substitution substitution) {
    // Replacing the unknown by the type ensures termination, because there are fewer unknowns.
    return unknown
        .getUpperTypeBound()
        .isUpperBound(new EagerReferenceBound(type), substitution.withMapping(unknown, type));
  }
}
