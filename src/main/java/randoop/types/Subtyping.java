package randoop.types;

import java.lang.reflect.MalformedParameterizedTypeException;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Subtyping and type-argument containment (JLS sections 4.10 and 4.5.1) for reference types in
 * which some type variables stand for unknown types, as determined by {@link
 * Substitution#isUnknown(ReferenceType)}, and every other type variable stands for itself. With a
 * substitution that has no unknowns, these are the ordinary relations.
 *
 * <p>{@link ReferenceType#isSubtypeOfOrEqualTo(Type)} uses these relations, and additionally treats
 * a raw type, and every parameterized type of a class, as a subtype of the generic form of that
 * class (see {@link ClassOrInterfaceType#isGenericForm()}): for example, raw {@code List} and
 * {@code List<String>} are subtypes of {@code List<E>}, where {@code E} is the type parameter of
 * {@code List}, though not of {@code List<T>} for another type variable {@code T}. In these
 * relations, {@code E} stands for itself, as any other type variable does.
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
 * for the same type. An exception is an unknown that occurs more than once in type arguments, other
 * than wildcards, of the enclosing types of a member class that declares no type parameters: {@code
 * Outer<String, Integer>.Inner} is not a subtype of {@code Outer<X, X>.Inner}, nor {@code
 * Outer<List<String>, Integer>.Inner} of {@code Outer<List<X>, X>.Inner}.
 */
final class Subtyping {

  /**
   * The type variables whose upper bounds {@link #upperBoundCanBeSubtype} is comparing. Copies of a
   * type variable are equal, so a copy with other bounds counts as the type variable.
   */
  private static final Set<TypeVariable> upperBoundsInProgress = new HashSet<>();

  /**
   * The comparisons that {@link #isSubtypeOrEqual} is performing by comparing type arguments,
   * innermost last; see {@link #supertypeArgumentsContained}.
   */
  private static final List<SubtypeCheck> subtypeChecksInProgress = new ArrayList<>();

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
    // I<? super C>... and thus on whether C <: I<? super C>.  Such a repeated comparison of type
    // arguments does not establish the subtype relationship, so it fails; see
    // supertypeArgumentsContained.  As for any recursive bound, assume that any other repeated
    // query succeeds; the outer query checks everything else.
    List<SubtypeQuery> inProgress = activeQueries.get();
    int countedQueries = 0;
    for (SubtypeQuery query : inProgress) {
      if (query.isSameQuery(type, otherType, substitution)) {
        return !isComparingTypeArguments(type, otherType, substitution);
      }
      if (query.countsTowardDepth) {
        countedQueries++;
      }
    }
    // An expansive declaration can make a query depend on a chain of queries none of which repeats
    // an earlier one, because each step captures a wildcard and so creates new capture variables:
    // for `class C<T> implements I<I<? super C<? extends T>>>`, whether C<?> <: I<? super C<?>>
    // depends on whether C<?> <: I<? super C<? extends CAP1>>, which depends on whether
    // C<? extends CAP1> <: I<? super C<? extends CAP2>>, and so on, with a new capture variable at
    // each step.  Such a chain does not end, so give up once the queries are nested too deeply, and
    // conservatively report that the type is not a subtype.
    // A query that compares a type variable is not counted:  it replaces the type variable by its
    // bound, and a chain of type-variable bounds, such as `<T0 extends T1, ..., T59 extends
    // Number>`, is finite.  So such a chain is traversed to its end, however long it is.  An
    // endless chain of queries still contains endlessly many queries that are counted.
    // Likewise, a query whose types are structurally smaller than those of the query that issued
    // it is not counted, as when it compares a type argument with the bound of a wildcard:  a
    // chain of such queries is finite, so the comparison of List<List<...<String>...>> with
    // List<? extends List<? extends ...<Object>...>> reaches String <: Object, however deeply the
    // types are nested.  An expansive chain does not only shrink:  it repeatedly compares a type
    // with a supertype that is at least as large, and those queries are counted.
    // The sizes of the type objects that this query has measured, which a type can share, as in
    // Map<P, P>.  Reusing them makes measuring take time linear in the number of distinct objects.
    IdentityHashMap<ReferenceType, Long> sizes = new IdentityHashMap<>();
    long size = saturatingAdd(structuralSize(type, sizes), structuralSize(otherType, sizes));
    boolean countsTowardDepth =
        !(type.isVariable()
            || otherType.isVariable()
            || (!inProgress.isEmpty() && size < inProgress.get(inProgress.size() - 1).size));
    if (countsTowardDepth && countedQueries >= MAX_QUERY_DEPTH) {
      return false;
    }
    // A backstop for termination, which also bounds the depth of the Java stack.
    if (inProgress.size() >= MAX_TOTAL_QUERY_DEPTH) {
      return false;
    }
    inProgress.add(new SubtypeQuery(type, otherType, substitution, size, countsTowardDepth));
    try {
      return isSubtypeOrEqualUnchecked(type, otherType, substitution);
    } finally {
      inProgress.remove(inProgress.size() - 1);
    }
  }

  /**
   * Returns the structural size of the given type: the number of class, interface, array, and
   * wildcard types, and occurrences of type variables, in it, including in the bounds of wildcards
   * and in enclosing types. A type variable, including a capture variable, has size 1: its bounds
   * are not counted, so that the size of a type with a recursive bound is finite.
   *
   * <p>Each occurrence of a type object counts, even if a type contains the same object several
   * times, as in {@code Map<P, P>}. So the size can be exponential in the number of distinct
   * objects in the type; it saturates at {@link Long#MAX_VALUE}. {@code sizes} records the size of
   * each object that has been measured, so that it is measured once.
   *
   * @param type a type
   * @param sizes the sizes of the type objects measured so far, keyed by identity; modified by this
   *     method
   * @return the structural size of {@code type}
   */
  private static long structuralSize(
      ReferenceType type, IdentityHashMap<ReferenceType, Long> sizes) {
    Long cached = sizes.get(type);
    if (cached != null) {
      return cached;
    }
    long size;
    if (type instanceof ArrayType) {
      Type componentType = ((ArrayType) type).getComponentType();
      size =
          saturatingAdd(
              1,
              componentType.isReferenceType()
                  ? structuralSize((ReferenceType) componentType, sizes)
                  : 1);
    } else if (type instanceof WildcardType) {
      size = saturatingAdd(1, structuralSize(((WildcardType) type).getTypeBound(), sizes));
    } else if (type instanceof ClassOrInterfaceType) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      size = 1;
      for (TypeArgument argument : classType.getTypeArguments()) {
        if (argument instanceof ReferenceArgument) {
          size =
              saturatingAdd(
                  size, structuralSize(((ReferenceArgument) argument).getReferenceType(), sizes));
        } else if (argument instanceof WildcardArgument) {
          size =
              saturatingAdd(
                  size,
                  saturatingAdd(
                      1, structuralSize(((WildcardArgument) argument).getTypeBound(), sizes)));
        } else {
          size = saturatingAdd(size, 1);
        }
      }
      if (classType.isMemberClass()) {
        size = saturatingAdd(size, structuralSize(classType.enclosingType, sizes));
      }
    } else {
      size = 1;
    }
    sizes.put(type, size);
    return size;
  }

  /**
   * Returns the structural size of the type of the given bound; see {@link
   * #structuralSize(ReferenceType, IdentityHashMap)}. A bound that has no equivalent reference type
   * has size 1.
   *
   * @param bound a bound
   * @param sizes the sizes of the type objects measured so far, keyed by identity; modified by this
   *     method
   * @return the structural size of the type of {@code bound}
   */
  private static long structuralSize(
      ParameterBound bound, IdentityHashMap<ReferenceType, Long> sizes) {
    ReferenceType boundType = ReferenceBound.asReferenceType(bound);
    return boundType == null ? 1 : structuralSize(boundType, sizes);
  }

  /**
   * Returns the sum of the given non-negative numbers, or {@link Long#MAX_VALUE} if the sum
   * overflows.
   *
   * @param a a non-negative number
   * @param b a non-negative number
   * @return the sum of {@code a} and {@code b}, or {@link Long#MAX_VALUE} if it overflows
   */
  private static long saturatingAdd(long a, long b) {
    long sum = a + b;
    return sum < 0 ? Long.MAX_VALUE : sum;
  }

  /**
   * The greatest number of nested queries by {@link #isSubtypeOrEqual(ReferenceType, ReferenceType,
   * Substitution)}, not counting queries that compare a type variable or that are structurally
   * smaller than the query that issued them. A deeper query returns false. The types that Randoop
   * compares are nested much less deeply.
   */
  private static final int MAX_QUERY_DEPTH = 50;

  /**
   * The greatest number of nested queries by {@link #isSubtypeOrEqual(ReferenceType, ReferenceType,
   * Substitution)}, including those that compare a type variable. A deeper query returns false.
   */
  private static final int MAX_TOTAL_QUERY_DEPTH = 1000;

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
     * The sum of the structural sizes of the types; see {@link #structuralSize(ReferenceType,
     * IdentityHashMap)}.
     */
    final long size;

    /** True if this query counts toward {@link #MAX_QUERY_DEPTH}. */
    final boolean countsTowardDepth;

    /**
     * Creates a query.
     *
     * @param type the possible subtype
     * @param otherType the possible supertype
     * @param substitution the type substitution
     * @param size the sum of the structural sizes of {@code type} and {@code otherType}
     * @param countsTowardDepth true if this query counts toward {@link #MAX_QUERY_DEPTH}
     */
    SubtypeQuery(
        ReferenceType type,
        ReferenceType otherType,
        Substitution substitution,
        long size,
        boolean countsTowardDepth) {
      this.type = type;
      this.otherType = otherType;
      this.substitution = substitution;
      this.size = size;
      this.countsTowardDepth = countsTowardDepth;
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
    if (type instanceof ClassOrInterfaceType
        && otherType instanceof ClassOrInterfaceType
        && ((ClassOrInterfaceType) otherType).isOnlyTypeOfItsClass()) {
      // otherType, such as Runnable, constrains no type arguments, so the runtime classes decide.
      // This reads no type parameter of the class of `type`, whose bounds can name a class that is
      // absent at run time, as for `Job<T extends Missing> implements Runnable`.
      return otherType.getRuntimeClass().isAssignableFrom(type.getRuntimeClass());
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
        // The supertypes of a GenericClassType are erased, so use the ones that its class declares:
        // for Child<U> that extends Self<String>, a supertype of Child<U> is Self<String>, not the
        // generic class Self.  As below, the supertypes are those of the capture conversion.
        ClassOrInterfaceType classType = withDeclaredSupertypes((ClassOrInterfaceType) type);
        ClassOrInterfaceType capturedType = captureWildcardArguments(classType);
        Set<ClassOrInterfaceType> supertypes = capturedType.getSupertypesStrict();
        for (ClassOrInterfaceType supertype : supertypes) {
          if (satisfiesBound(supertype, unknown, substitution)) {
            return true;
          }
        }
        // The unknown can also be a wildcard widening C<?, ..., ?> of the type or of one of its
        // supertypes, which is also a supertype of the type.  It can be a choice for the unknown
        // when the type and its declared supertypes are not:  for `C<X> implements
        // Comparable<C<?>>`, C<?> satisfies the bound `K extends Comparable<K>`, though C<String>
        // does not.
        List<TypeVariable> allowedVariables = classType.getTypeParameters();
        Set<ReferenceType> widenings = new LinkedHashSet<>();
        TypeVariable.addWildcardWidening(classType, allowedVariables, widenings);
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
      // For a type of the goal's class, direct containment of its type arguments, including its
      // wildcards, suffices:  each wildcard contains the capture of a wildcard that it contains.
      // So Child<?, String> is a subtype of Child<?, ?> without capture conversion, which would
      // resolve the bounds of the type parameters of Child; a bound can name a class that is
      // absent at run time.  If direct containment fails, capture conversion is still needed,
      // because the capture of a wildcard has the bound of its type parameter:  for
      // `Bounded<N extends Number>`, Bounded<?> is a subtype of Bounded<? extends Number>.
      if (type instanceof InstantiatedType
          && type.runtimeClassIs(otherInstantiatedType.getRuntimeClass())
          && ((InstantiatedType) type).hasWildcardArgument()
          && supertypeArgumentsContained(
              type, (InstantiatedType) type, otherInstantiatedType, substitution)) {
        return true;
      }
      // A type with wildcard arguments is a subtype of whatever its capture is a subtype of (JLS
      // section 4.10.2).  Capture this type before finding its supertype:  for
      // `C<T> implements Comparable<List<T>>`, the supertype of C<?> is Comparable<List<CAP>>, not
      // Comparable<List<?>>, whose nested wildcard capture conversion would not convert.  The
      // supertype is captured too, because its declaration can have wildcard arguments.
      ClassOrInterfaceType capturedType =
          captureWildcardArguments(withDeclaredSupertypes((ClassOrInterfaceType) type));
      InstantiatedType supertype = findMatchingSupertype(capturedType, otherInstantiatedType);
      if (supertype == null) {
        return false;
      }
      supertype = supertype.applyCaptureConversion();
      return supertypeArgumentsContained(type, supertype, otherInstantiatedType, substitution);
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
      if (((ClassOrInterfaceType) type).isRawOrMemberOfRaw()) {
        // The supertypes of a raw type are erased (JLS section 4.8), so raw Sub, where Sub<U>
        // extends Outer<String>.Inner, is assignable to Outer<String>.Inner or Outer<?>.Inner only
        // by unchecked conversion.  But the erasure of a non-generic superclass, such as Bridge in
        // Sub<U> extends Bridge, has the superclass that Bridge declares, such as
        // Outer<String>.Inner.  As in ClassOrInterfaceType.isSubtypeOfOrEqualTo, use only a
        // superclass that erasure did not produce.  (A member class that declares no type
        // parameters, like otherType, is never raw, and it is a class, not an interface.)  The
        // same holds for a member class of a raw type, which is raw even if it declares no type
        // parameters, though isRawtype() is false for it:  for raw Owner.Child, where
        // Owner<X>.Child
        // extends Base<String>.Inner, the superclass is the erasure Base.Inner.  A raw type, or a
        // member class of one, has no wildcard arguments to capture.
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
            captureWildcardArguments(withDeclaredSupertypes((ClassOrInterfaceType) type));
        supertype = findSupertypeOfClass(capturedType, otherType.getRuntimeClass());
      }
      if (supertype == null) {
        return false;
      }
      // As for an InstantiatedType above, capture the wildcards, such as in Outer<? extends
      // Integer>.Inner, so that a wildcard of otherType can contain the capture variable.
      supertype = supertype.applyCaptureConversion();
      // Containment compares each type argument of the enclosing types separately, so it would
      // choose a type for each occurrence of an unknown separately.  An unknown that occurs more
      // than once in type arguments of the enclosing types, other than wildcards, must have a
      // single type:  Outer<String, Integer>.Inner is not a subtype of Outer<X, X>.Inner, nor
      // Outer<String, Integer, String>.Inner of Outer<X, X, ?>.Inner, nor
      // Outer<List<String>, Integer, Long>.Inner of Outer<List<X>, X, ?>.Inner.
      return hasConsistentOwnerBindings(supertype, (ClassOrInterfaceType) otherType, substitution)
          && supertypeArgumentsContained(
              type, supertype, (ClassOrInterfaceType) otherType, substitution);
    }
    return type.isSubtypeOfOrEqualTo(otherType);
  }

  /**
   * Returns the given type or the supertype of it that is an instantiation of the generic class of
   * {@code goalType}, or null if there is none.
   *
   * <p>Unlike {@link ClassOrInterfaceType#getMatchingSupertype(GenericClassType)}, this handles a
   * {@link GenericClassType} receiver, such as {@code Comparable<E>}, by searching the supertypes
   * of its identity instantiation (see {@link #withDeclaredSupertypes}). If its own generic class
   * is the goal, the result is that identity instantiation. The supertypes of a {@link
   * GenericClassType} itself are those of its raw class, which do not preserve the relationship
   * between its type parameters and theirs, and {@code getMatchingSupertype} fails on such a
   * supertype that is the generic goal class. Also, the result has the runtime class of {@code
   * goalType}. {@code getMatchingSupertype} can return a member class of another class, such as
   * {@code Outer<String>.A<Integer>} for {@code Outer<T>.B<X>}, because it compares only the
   * enclosing types of member classes.
   *
   * @param type a type
   * @param goalType a parameterized type
   * @return the supertype of {@code type}, or {@code type} itself, that instantiates the generic
   *     class of {@code goalType}, or null
   */
  private static @Nullable InstantiatedType findMatchingSupertype(
      ClassOrInterfaceType type, InstantiatedType goalType) {
    GenericClassType goalClass = goalType.getGenericClassType();
    ClassOrInterfaceType receiver = withDeclaredSupertypes(type);
    // For an InstantiatedType receiver whose generic class is the goal, this is the receiver.
    InstantiatedType result = receiver.getMatchingSupertype(goalClass);
    if (result == null || !result.getRuntimeClass().equals(goalType.getRuntimeClass())) {
      return null;
    }
    return result;
  }

  /**
   * Returns true if each type variable that occurs in a type argument of {@code otherType} or of
   * one of its enclosing types that is not a wildcard corresponds, at each of its occurrences in
   * such type arguments, to the same type in {@code type}. Such a type argument is invariant, so a
   * type variable within it, even nested within another type, must equal the corresponding part of
   * {@code type}. A type variable within a wildcard type argument is not considered, because
   * containment can choose another type for it. For example, the result is false for {@code
   * Outer<String, Integer, String>.Inner} and {@code Outer<X, X, ?>.Inner}, and for {@code
   * Outer<List<String>, Integer, Long>.Inner} and {@code Outer<List<X>, X, ?>.Inner}, but true for
   * {@code Outer<String, String, Integer>.Inner} and {@code Outer<X, X, ?>.Inner}, and for {@code
   * Outer<List<String>, String, Long>.Inner} and {@code Outer<List<X>, X, ?>.Inner}, where {@code
   * X} is an unknown.
   *
   * <p>Only unknowns are considered. A type variable that stands for itself contains only itself,
   * which containment checks at each of its occurrences, so it needs no check here: for example,
   * for a type variable {@code X} that is not an unknown and a copy {@code Xcopy} of it with other
   * bounds, containment alone decides whether {@code Outer<X, Xcopy, String>.Plain} is a subtype of
   * {@code Outer<X, X, ?>.Plain}.
   *
   * <p>A wildcard type argument of {@code type} binds no type variable, but it must contain the
   * corresponding invariant type argument of {@code otherType} under the bindings that the other
   * type arguments give: for an unknown {@code X}, the result is false for {@code Map<String, ?
   * extends Number>} and {@code Map<X, X>}, because {@code ? extends Number} does not contain
   * {@code String}, but true for {@code Map<String, ? extends CharSequence>} and {@code Map<X, X>}.
   *
   * @param type a type whose class is that of {@code otherType}; a wildcard type argument of it
   *     binds no type variable
   * @param otherType a member class, whose type variables are bound
   * @param substitution the type substitution, which determines the unknowns
   * @return true if the type arguments of {@code type} and its enclosing types give each unknown in
   *     an invariant type argument of {@code otherType} or its enclosing types a single type
   */
  private static boolean hasConsistentOwnerBindings(
      ClassOrInterfaceType type, ClassOrInterfaceType otherType, Substitution substitution) {
    return ownerBindings(type, otherType, substitution) != null;
  }

  /**
   * Returns the type in {@code type} that corresponds to each unknown in an invariant type argument
   * of {@code otherType} or of one of its enclosing types, or null if an unknown corresponds to two
   * different types, or if a wildcard type argument of {@code type} does not contain the
   * corresponding type argument of {@code otherType} under those bindings. See {@link
   * #hasConsistentOwnerBindings}.
   *
   * @param type a type whose class is that of {@code otherType}; a wildcard type argument of it
   *     binds no type variable
   * @param otherType a type, whose type variables are bound
   * @param substitution the type substitution, which determines the unknowns
   * @return the bindings of the unknowns of {@code otherType}, or null if they are inconsistent
   */
  private static @Nullable Map<TypeVariable, ReferenceType> ownerBindings(
      ClassOrInterfaceType type, ClassOrInterfaceType otherType, Substitution substitution) {
    Map<TypeVariable, ReferenceType> bindings = new LinkedHashMap<>();
    ClassOrInterfaceType current = type;
    ClassOrInterfaceType currentOther = otherType;
    while (current != null && currentOther != null) {
      List<TypeArgument> arguments = current.getTypeArguments();
      List<TypeArgument> otherArguments = currentOther.getTypeArguments();
      if (arguments.size() == otherArguments.size()) {
        for (int i = 0; i < arguments.size(); i++) {
          TypeArgument otherArgument = otherArguments.get(i);
          TypeArgument argument = arguments.get(i);
          if (otherArgument instanceof ReferenceArgument
              && argument instanceof ReferenceArgument
              && !addBindings(
                  ((ReferenceArgument) otherArgument).getReferenceType(),
                  ((ReferenceArgument) argument).getReferenceType(),
                  bindings,
                  substitution)) {
            return null;
          }
          // Containment compares a wildcard with the corresponding type argument of otherType by
          // subtyping, which chooses each occurrence of an unknown in it separately.  Record the
          // types that the invariant type arguments within the wildcard's bound require, in the
          // same bindings:  for List<? super Map<String, Integer>> and List<Map<X, X>>, X must be
          // both String and Integer.
          if (otherArgument instanceof ReferenceArgument
              && argument instanceof WildcardArgument
              && !addWildcardBoundBindings(
                  (WildcardArgument) argument,
                  ((ReferenceArgument) otherArgument).getReferenceType(),
                  bindings,
                  substitution)) {
            return null;
          }
        }
      }
      current = current.isMemberClass() ? current.enclosingType : null;
      currentOther = currentOther.isMemberClass() ? currentOther.enclosingType : null;
    }
    if (!hasCompatibleWildcardBounds(type, otherType, bindings, substitution)) {
      return null;
    }
    if (bindings.isEmpty()) {
      return bindings;
    }
    // Containment compares a wildcard of `type` with the corresponding type argument of
    // `otherType` separately, choosing the unknowns in it anew:  for Map<String, ? extends Number>
    // and Map<X, X>, it chooses Number for the X in the value.  Check the wildcards again, with
    // the unknowns bound as the invariant type arguments require.  A wildcard is not used to bind
    // an unknown:  its bound is not the type that the unknown must be.  A wildcard of `otherType`
    // is checked too:  for Map<String, ? extends Number> and Map<X, ? extends X>, containment
    // chooses Number for the X in `? extends X`, but X must be String.
    Substitution bindingSubstitution =
        new Substitution(new ArrayList<>(bindings.keySet()), new ArrayList<>(bindings.values()));
    current = type;
    currentOther = otherType;
    while (current != null && currentOther != null) {
      List<TypeArgument> arguments = current.getTypeArguments();
      List<TypeArgument> otherArguments = currentOther.getTypeArguments();
      if (arguments.size() == otherArguments.size()) {
        for (int i = 0; i < arguments.size(); i++) {
          TypeArgument otherArgument = otherArguments.get(i);
          TypeArgument argument = arguments.get(i);
          if (!(argument instanceof WildcardArgument)) {
            continue;
          }
          ReferenceType otherArgumentType =
              otherArgument instanceof ReferenceArgument
                  ? ((ReferenceArgument) otherArgument).getReferenceType()
                  : getBoundType((WildcardArgument) otherArgument);
          // mentionsAny treats a type variable as a leaf, but the bound of a capture variable can
          // mention a bound unknown, as for the supertype Pair<X, CAP> of the capture of
          // Child<X, ? extends X>, where Child<A, B> extends Pair<A, B> and CAP extends X.  For
          // Pair<String, ? extends Number>, X must be String, so CAP is not within Number.
          if (otherArgumentType == null
              || !(GenericClassType.mentionsAny(otherArgumentType, bindings.keySet())
                  || captureBoundsMention(otherArgumentType, bindings.keySet()))) {
            continue;
          }
          TypeArgument substituted = otherArgument.substitute(bindingSubstitution);
          // The unknowns that no invariant type argument binds can still be chosen:  for
          // Map<String, ? extends Map<Integer, Long>> and Map<X, Map<X, Y>>, no choice of Y makes
          // Map<String, Y> a subtype of Map<Integer, Long>, but one makes it a subtype of
          // Map<String, Long>.  canBeContained recognizes the unknowns in the contained argument.
          boolean isContained =
              hasUnknown(substituted, substitution)
                  ? canBeContained(argument, substituted, substitution)
                  : contains(argument, substituted, substitution);
          if (!isContained) {
            return null;
          }
        }
      }
      current = current.isMemberClass() ? current.enclosingType : null;
      currentOther = currentOther.isMemberClass() ? currentOther.enclosingType : null;
    }
    return bindings;
  }

  /**
   * Returns true if {@code type} contains a capture variable whose bounds mention one of the given
   * type variables. Substituting for those type variables changes the bounds of the capture
   * variable, though {@link GenericClassType#mentionsAny} does not examine them.
   *
   * @param type a type
   * @param variables type variables
   * @return true if the bounds of a capture variable in {@code type} mention one of {@code
   *     variables}
   */
  private static boolean captureBoundsMention(
      ReferenceType type, Set<? extends TypeVariable> variables) {
    // getTypeParameters includes the type variables in the bounds of the type variables in type.
    return mentionsCaptureVariable(type)
        && !Collections.disjoint(type.getTypeParameters(), variables);
  }

  /**
   * Returns true if {@code type} contains a capture variable, including one within the bound of a
   * wildcard type argument, as {@code CAP} is within {@code List<? extends CAP>} and {@code
   * List<List<? extends CAP>>}. {@link Type#hasCaptureVariable} does not examine the bounds of
   * wildcards.
   *
   * @param type a type
   * @return true if {@code type} contains a capture variable, including in the bound of a wildcard
   */
  private static boolean mentionsCaptureVariable(ReferenceType type) {
    if (type.hasCaptureVariable()) {
      return true;
    }
    if (type instanceof ArrayType) {
      Type componentType = ((ArrayType) type).getComponentType();
      return componentType instanceof ReferenceType
          && mentionsCaptureVariable((ReferenceType) componentType);
    }
    if (!(type instanceof ClassOrInterfaceType)) {
      return false;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    for (TypeArgument argument : classType.getTypeArguments()) {
      // A reference argument can contain a wildcard whose bound mentions a capture variable, as
      // List<? extends CAP> within List<List<? extends CAP>>.
      if (argument instanceof ReferenceArgument) {
        if (mentionsCaptureVariable(((ReferenceArgument) argument).getReferenceType())) {
          return true;
        }
        continue;
      }
      if (!(argument instanceof WildcardArgument)) {
        continue;
      }
      WildcardArgument wildcard = (WildcardArgument) argument;
      ReferenceType boundType = getBoundType(wildcard);
      if (boundType != null
          ? mentionsCaptureVariable(boundType)
          : wildcard.getTypeBound().hasCaptureVariable()) {
        return true;
      }
    }
    return classType.isMemberClass() && mentionsCaptureVariable(classType.enclosingType);
  }

  /**
   * Records in {@code bindings} the types that the unknowns in {@code otherArgumentType} must be
   * for {@code wildcard} to contain it, through the invariant type arguments of the bound of {@code
   * wildcard}. A wildcard {@code ? super B} contains {@code A} if {@code B} is a subtype of {@code
   * A}, and {@code ? extends B} contains {@code A} if {@code A} is a subtype of {@code B}. The
   * supertype of the subtype whose class is that of the supertype is compared with the supertype:
   * each of their type arguments that is not a wildcard is invariant, so an unknown in it must be
   * the corresponding type. For example, for {@code ? super Map<String, Integer>} and {@code Map<X,
   * X>}, the unknown {@code X} must be both {@code String} and {@code Integer}. Array types are
   * compared through their component types, as for {@code ? super Map<String, Integer>[]} and
   * {@code Map<X, X>[]}. A type argument that is a wildcard binds no unknown, and neither does a
   * type that is not a class or interface type or an array of one.
   *
   * @param wildcard a wildcard type argument
   * @param otherArgumentType the type argument that {@code wildcard} must contain, which can
   *     contain unknowns
   * @param bindings the types that correspond to the unknowns found so far; side-effected
   * @param substitution the type substitution, which determines the unknowns
   * @return false if an unknown corresponds to two types that are not identical
   */
  private static boolean addWildcardBoundBindings(
      WildcardArgument wildcard,
      ReferenceType otherArgumentType,
      Map<TypeVariable, ReferenceType> bindings,
      Substitution substitution) {
    ReferenceType boundType = getBoundType(wildcard);
    if (boundType == null || !hasUnknown(otherArgumentType, substitution)) {
      return true;
    }
    // True if otherArgumentType, which contains the unknowns, must be the subtype.
    boolean unknownsInSubtype = wildcard.hasUpperBound();
    ReferenceType subtype = unknownsInSubtype ? otherArgumentType : boundType;
    ReferenceType supertype = unknownsInSubtype ? boundType : otherArgumentType;
    // An array type of reference components is a subtype of another if its component type is a
    // subtype of the other's, so compare the component types:  for ? super Map<String, Integer>[]
    // and Map<X, X>[], X must be both String and Integer.
    while (subtype instanceof ArrayType && supertype instanceof ArrayType) {
      Type subtypeComponent = ((ArrayType) subtype).getComponentType();
      Type supertypeComponent = ((ArrayType) supertype).getComponentType();
      if (!(subtypeComponent instanceof ReferenceType
          && supertypeComponent instanceof ReferenceType)) {
        return true;
      }
      subtype = (ReferenceType) subtypeComponent;
      supertype = (ReferenceType) supertypeComponent;
    }
    if (!(subtype instanceof ClassOrInterfaceType && supertype instanceof InstantiatedType)) {
      return true;
    }
    InstantiatedType view;
    try {
      view = findMatchingSupertype((ClassOrInterfaceType) subtype, (InstantiatedType) supertype);
    } catch (TypeNotPresentException e) {
      // A generic signature names a class that is absent at run time.  Record no bindings; the
      // containment test decides.
      return true;
    }
    if (view == null) {
      return true;
    }
    ClassOrInterfaceType current = view;
    ClassOrInterfaceType currentSupertype = (ClassOrInterfaceType) supertype;
    while (current != null && currentSupertype != null) {
      List<TypeArgument> arguments = current.getTypeArguments();
      List<TypeArgument> supertypeArguments = currentSupertype.getTypeArguments();
      if (arguments.size() == supertypeArguments.size()) {
        for (int i = 0; i < arguments.size(); i++) {
          TypeArgument argument = arguments.get(i);
          TypeArgument supertypeArgument = supertypeArguments.get(i);
          if (!(argument instanceof ReferenceArgument
              && supertypeArgument instanceof ReferenceArgument)) {
            continue;
          }
          ReferenceType argumentType = ((ReferenceArgument) argument).getReferenceType();
          ReferenceType supertypeArgumentType =
              ((ReferenceArgument) supertypeArgument).getReferenceType();
          boolean consistent =
              unknownsInSubtype
                  ? addBindings(argumentType, supertypeArgumentType, bindings, substitution)
                  : addBindings(supertypeArgumentType, argumentType, bindings, substitution);
          if (!consistent) {
            return false;
          }
        }
      }
      current = current.isMemberClass() ? current.enclosingType : null;
      currentSupertype = currentSupertype.isMemberClass() ? currentSupertype.enclosingType : null;
    }
    return true;
  }

  /**
   * Returns true if, for each unknown that is a type argument of {@code otherType} or of one of its
   * enclosing types and that {@code bindings} does not bind, the wildcards of {@code type} that
   * correspond to its occurrences can all contain a single choice of it. Containment compares each
   * occurrence separately: for an unknown {@code X}, it chooses Integer for the first {@code X} in
   * {@code Box<X, X>} and Long for the second, to compare it with {@code Box<? super Integer, ?
   * extends Long>}, though no type is both a supertype of Integer and a subtype of Long. The result
   * is false if a lower bound of the wildcards, such as Integer, is not a subtype of an upper bound
   * of them, such as Long; it is true for {@code Box<? super Integer, ? extends Number>}, which
   * contains {@code Box<Integer, Integer>}. The result is also false if two upper bounds of the
   * wildcards are provably disjoint (see {@link #areDisjointUpperBounds}), as for {@code Box<?
   * extends String, ? extends Integer>}, even if there is no lower bound. A wildcard is not used to
   * bind an unknown: its bound is not the type that the unknown must be.
   *
   * @param type a type whose class is that of {@code otherType}
   * @param otherType a type, which can contain unknowns
   * @param bindings the types that the invariant type arguments require the unknowns to be
   * @param substitution the type substitution, which determines the unknowns
   * @return false if no single choice of some unknown is contained in each corresponding wildcard
   */
  private static boolean hasCompatibleWildcardBounds(
      ClassOrInterfaceType type,
      ClassOrInterfaceType otherType,
      Map<TypeVariable, ReferenceType> bindings,
      Substitution substitution) {
    // For each unknown, the bounds of the `? super` wildcards and of the `? extends` wildcards that
    // correspond to its occurrences.
    Map<TypeVariable, List<ReferenceType>> lowerBounds = new LinkedHashMap<>();
    Map<TypeVariable, List<ReferenceType>> upperBounds = new LinkedHashMap<>();
    ClassOrInterfaceType current = type;
    ClassOrInterfaceType currentOther = otherType;
    while (current != null && currentOther != null) {
      List<TypeArgument> arguments = current.getTypeArguments();
      List<TypeArgument> otherArguments = currentOther.getTypeArguments();
      if (arguments.size() == otherArguments.size()) {
        for (int i = 0; i < arguments.size(); i++) {
          TypeArgument otherArgument = otherArguments.get(i);
          TypeArgument argument = arguments.get(i);
          if (!(argument instanceof WildcardArgument)
              || !(otherArgument instanceof ReferenceArgument)) {
            continue;
          }
          ReferenceType otherArgumentType = ((ReferenceArgument) otherArgument).getReferenceType();
          if (!substitution.isUnknown(otherArgumentType)
              || bindings.containsKey((TypeVariable) otherArgumentType)) {
            continue;
          }
          WildcardArgument wildcard = (WildcardArgument) argument;
          ReferenceType boundType = getBoundType(wildcard);
          if (boundType == null || (wildcard.hasUpperBound() && boundType.isObject())) {
            continue;
          }
          (wildcard.hasUpperBound() ? upperBounds : lowerBounds)
              .computeIfAbsent((TypeVariable) otherArgumentType, k -> new ArrayList<>())
              .add(boundType);
        }
      }
      current = current.isMemberClass() ? current.enclosingType : null;
      currentOther = currentOther.isMemberClass() ? currentOther.enclosingType : null;
    }
    for (Map.Entry<TypeVariable, List<ReferenceType>> entry : lowerBounds.entrySet()) {
      List<ReferenceType> unknownUpperBounds = upperBounds.get(entry.getKey());
      if (unknownUpperBounds == null) {
        continue;
      }
      for (ReferenceType lowerBound : entry.getValue()) {
        for (ReferenceType upperBound : unknownUpperBounds) {
          if (!isSubtypeOrEqual(lowerBound, upperBound, substitution)) {
            return false;
          }
        }
      }
    }
    for (List<ReferenceType> unknownUpperBounds : upperBounds.values()) {
      for (int i = 0; i < unknownUpperBounds.size(); i++) {
        for (int j = i + 1; j < unknownUpperBounds.size(); j++) {
          if (areDisjointUpperBounds(unknownUpperBounds.get(i), unknownUpperBounds.get(j))) {
            return false;
          }
        }
      }
    }
    return true;
  }

  /**
   * Returns true if no type can be a subtype of both of the given types, judging by their classes
   * alone: neither class is a subclass of the other, and either both are classes rather than
   * interfaces, or one of them is a final class. Examples are String and Integer, and Integer and
   * Runnable. The result is false for String and CharSequence, and for Number and Comparable, since
   * Integer is a subtype of each. The result is false if either type is not a class or interface
   * type, such as a type variable or an array type.
   *
   * @param type1 a type
   * @param type2 a type
   * @return true if the classes of the types show that no type is a subtype of both
   */
  private static boolean areDisjointUpperBounds(ReferenceType type1, ReferenceType type2) {
    if (!(type1 instanceof ClassOrInterfaceType && type2 instanceof ClassOrInterfaceType)) {
      return false;
    }
    Class<?> class1 = type1.getRuntimeClass();
    Class<?> class2 = type2.getRuntimeClass();
    if (class1.isAssignableFrom(class2) || class2.isAssignableFrom(class1)) {
      return false;
    }
    if (!class1.isInterface() && !class2.isInterface()) {
      return true;
    }
    return Modifier.isFinal(class1.getModifiers()) || Modifier.isFinal(class2.getModifiers());
  }

  /**
   * Returns true if each unknown that occurs in a type argument, other than a wildcard, of the
   * supertype of {@code lowerType} whose class is that of {@code type}, or of one of its enclosing
   * types, corresponds at each of its occurrences in such type arguments to the same type in {@code
   * type}. Array types are compared by their component types. This is a necessary condition for a
   * single choice of each unknown to make {@code lowerType} a subtype of {@code type}, which {@link
   * #canBeSubtype} does not check, because it chooses each occurrence of an unknown separately: for
   * an unknown {@code X}, the result is false for {@code Map<X, X>} and {@code Map<String,
   * Integer>}, but true for {@code Map<X, X>} and {@code Map<String, String>}. If no such supertype
   * exists, the result is true, and the comparison is left to {@link #canBeSubtype}.
   *
   * <p>The result is also false if a wildcard type argument of {@code type} does not contain the
   * corresponding type argument of the supertype under those bindings (see {@link
   * #hasConsistentOwnerBindings}), or if an unknown's binding violates the unknown's bounds under
   * all of the bindings, as for siblings {@code <S, X, Y extends X>}, {@code Pair<X, Y>}, and
   * {@code Pair<String, Integer>}. The invariant type arguments within the bound of a wildcard type
   * argument of {@code type} bind the unknowns too, with the same bindings: the result is false for
   * {@code List<Map<X, X>>} and {@code List<? super Map<String, Integer>>}. A capture variable in
   * the supertype, whose bound can mention an unknown, is compared with the corresponding wildcard
   * under the bindings: the result is false for {@code Child<X, ? extends X>}, where {@code
   * Child<A, B>} extends {@code Pair<A, B>}, and {@code Pair<String, ? extends Number>}.
   *
   * @param lowerType the possible subtype, which can contain unknowns
   * @param type the possible supertype
   * @param substitution the type substitution, which determines the unknowns
   * @return false if an unknown in an invariant type argument of the matching supertype of {@code
   *     lowerType} must be two different types
   */
  /*package*/ static boolean hasConsistentBindings(
      ReferenceType lowerType, ReferenceType type, Substitution substitution) {
    if (lowerType.isArray() && type.isArray()) {
      Type componentType = ((ArrayType) lowerType).getComponentType();
      Type otherComponentType = ((ArrayType) type).getComponentType();
      return !(componentType instanceof ReferenceType
              && otherComponentType instanceof ReferenceType)
          || hasConsistentBindings(
              (ReferenceType) componentType, (ReferenceType) otherComponentType, substitution);
    }
    if (!(lowerType instanceof ClassOrInterfaceType && type instanceof ClassOrInterfaceType)) {
      return true;
    }
    if (((ClassOrInterfaceType) type).isOnlyTypeOfItsClass()) {
      // As in isSubtypeOrEqual, a type such as Runnable constrains no type arguments, so there is
      // nothing to bind.  Do not search the supertypes of lowerType, whose generic signatures can
      // name a class that is absent at run time, as for `Job<X> implements Supplier<Missing>`.
      return true;
    }
    // As in compoundCanBeSubtype, compare the generic form of a class as an InstantiatedType.
    if (type instanceof GenericClassType) {
      type = ((GenericClassType) type).toInstantiatedType();
    }
    if (lowerType instanceof GenericClassType) {
      lowerType = ((GenericClassType) lowerType).toInstantiatedType();
    }
    // Use the view of lowerType that compoundCanBeSubtype compares with `type`.  If lowerType is of
    // the class of `type`, compoundCanBeSubtype compares its wildcards directly, and captures it
    // only if that fails:  capture reads the declared bounds of the type parameters, which can
    // name a class that is absent at run time, as for MissingBoundPair<?, X> and
    // MissingBoundPair<?, ?>; and the capture of a wildcard whose bound contains an unknown, such
    // as
    // `? extends X`, hides that unknown from ownerBindings.  A declared bound can be needed, as for
    // Bounded<?> and Bounded<? extends Number>.
    ClassOrInterfaceType lowerClassType = (ClassOrInterfaceType) lowerType;
    ClassOrInterfaceType capturedType =
        !lowerClassType.hasWildcardArgument()
                || (type instanceof InstantiatedType
                    && lowerClassType.runtimeClassIs(type.getRuntimeClass())
                    && argumentsCanBeContained(
                        lowerClassType, (ClassOrInterfaceType) type, substitution))
            ? lowerClassType
            : captureWildcardArguments(lowerClassType);
    // As in compoundCanBeSubtype, search for the supertype of a parameterized class with
    // getMatchingSupertype, which reads only the supertypes on the way to it.  Enumerating all of
    // the supertypes of lowerType could read an unrelated generic signature that names a class
    // that is absent at run time:  for Child<X> that implements Supplier<X> and extends Bridge,
    // which implements Consumer<Missing>, the supertype Supplier<X> is a direct interface.
    ClassOrInterfaceType supertype =
        type instanceof InstantiatedType
            ? findMatchingSupertype(capturedType, (InstantiatedType) type)
            : findSupertypeOfClass(capturedType, type.getRuntimeClass());
    if (supertype == null) {
      return true;
    }
    Map<TypeVariable, ReferenceType> bindings =
        ownerBindings((ClassOrInterfaceType) type, supertype, substitution);
    if (bindings == null) {
      return false;
    }
    // canBeSubtype checks the bound of each unknown when it chooses that unknown, before the other
    // unknowns are chosen.  Check each bound again, with all of the bindings:  for siblings
    // <S, X, Y extends X> and the unknowns X and Y, Pair<X, Y> can be a subtype of
    // Pair<Number, Integer>, but not of Pair<String, Integer>, because Integer is not a String.
    // A binding to a type variable is not checked:  canBeInstantiatedBy expects a type that is
    // not a type variable.
    Substitution boundSubstitution = substitution;
    for (Map.Entry<TypeVariable, ReferenceType> binding : bindings.entrySet()) {
      boundSubstitution = boundSubstitution.withMapping(binding.getKey(), binding.getValue());
    }
    for (Map.Entry<TypeVariable, ReferenceType> binding : bindings.entrySet()) {
      ReferenceType boundType = binding.getValue();
      if (!boundType.isVariable()
          && !binding.getKey().canBeInstantiatedBy(boundType, boundSubstitution)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Records in {@code bindings} the type in {@code type} that corresponds to each unknown in {@code
   * pattern}, where {@code pattern} must equal {@code type} for some choice of its unknowns.
   * Compares the type arguments of the two types, including the bounds of wildcards of the same
   * kind, the enclosing types of member classes, and the component types of arrays. Parts whose
   * structure differs are skipped: containment rejects them.
   *
   * @param pattern a type, which can contain unknowns
   * @param type a type that must equal {@code pattern}
   * @param bindings the types that correspond to the unknowns found so far; side-effected
   * @param substitution the type substitution, which determines the unknowns
   * @return false if an unknown corresponds to two types that are not identical
   */
  private static boolean addBindings(
      ReferenceType pattern,
      ReferenceType type,
      Map<TypeVariable, ReferenceType> bindings,
      Substitution substitution) {
    if (pattern instanceof TypeVariable) {
      if (!substitution.isUnknown(pattern)) {
        // A type variable that stands for itself contains only itself, which containment checks.
        return true;
      }
      ReferenceType previous = bindings.putIfAbsent((TypeVariable) pattern, type);
      return previous == null || TypeVariable.areIdentical(previous, type);
    }
    if (pattern.isArray() && type.isArray()) {
      Type patternComponent = ((ArrayType) pattern).getComponentType();
      Type component = ((ArrayType) type).getComponentType();
      return !(patternComponent instanceof ReferenceType && component instanceof ReferenceType)
          || addBindings(
              (ReferenceType) patternComponent, (ReferenceType) component, bindings, substitution);
    }
    if (!(pattern instanceof ClassOrInterfaceType
        && type instanceof ClassOrInterfaceType
        && pattern.runtimeClassIs(type.getRuntimeClass()))) {
      return true;
    }
    ClassOrInterfaceType patternClass = (ClassOrInterfaceType) pattern;
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    List<TypeArgument> patternArguments = patternClass.getTypeArguments();
    List<TypeArgument> arguments = classType.getTypeArguments();
    if (patternArguments.size() == arguments.size()) {
      for (int i = 0; i < arguments.size(); i++) {
        TypeArgument patternArgument = patternArguments.get(i);
        TypeArgument argument = arguments.get(i);
        ReferenceType patternArgumentType = null;
        ReferenceType argumentType = null;
        if (patternArgument instanceof ReferenceArgument && argument instanceof ReferenceArgument) {
          patternArgumentType = ((ReferenceArgument) patternArgument).getReferenceType();
          argumentType = ((ReferenceArgument) argument).getReferenceType();
        } else if (patternArgument instanceof WildcardArgument
            && argument instanceof WildcardArgument
            && ((WildcardArgument) patternArgument).hasUpperBound()
                == ((WildcardArgument) argument).hasUpperBound()) {
          patternArgumentType = getBoundType((WildcardArgument) patternArgument);
          argumentType = getBoundType((WildcardArgument) argument);
        }
        if (patternArgumentType != null
            && argumentType != null
            && !addBindings(patternArgumentType, argumentType, bindings, substitution)) {
          return false;
        }
      }
    }
    if (patternClass.isMemberClass() && classType.isMemberClass()) {
      return addBindings(
          patternClass.enclosingType, classType.enclosingType, bindings, substitution);
    }
    return true;
  }

  /**
   * Returns true if each type argument of {@code otherType} contains the corresponding type
   * argument of {@code supertype}, as determined by {@link #argumentsContained}. This is the last
   * step of {@link #isSubtypeOrEqual} for {@code type} and {@code otherType}.
   *
   * <p>If {@link #isSubtypeOrEqual} is already comparing {@code type} with {@code otherType} under
   * {@code substitution}, then this comparison depends on itself, and this method returns false: a
   * comparison that only refers back to itself does not establish the subtype relationship (JLS
   * section 4.5.1 requires containment to be derivable), and javac rejects such a relationship. For
   * example, for {@code SuperCycleImpl implements SuperCycle<SuperCycle<? super SuperCycleImpl>>},
   * the comparison of {@code SuperCycleImpl} with {@code SuperCycle<? super SuperCycleImpl>}
   * compares the type argument {@code SuperCycle<? super SuperCycleImpl>} with the wildcard {@code
   * ? super SuperCycleImpl}, which repeats the original comparison, so {@code SuperCycleImpl} is
   * not a subtype of {@code SuperCycle<? super SuperCycleImpl>}. Returning false also ensures
   * termination.
   *
   * @param type the possible subtype
   * @param supertype the supertype of {@code type} whose class is that of {@code otherType}, to
   *     which capture conversion has been applied
   * @param otherType the possible supertype, which can contain unknowns
   * @param substitution the type substitution, which determines the unknowns
   * @return true if the type arguments of {@code otherType} contain those of {@code supertype};
   *     false if the comparison of {@code type} with {@code otherType} is already in progress
   */
  private static boolean supertypeArgumentsContained(
      ReferenceType type,
      ClassOrInterfaceType supertype,
      ClassOrInterfaceType otherType,
      Substitution substitution) {
    if (isComparingTypeArguments(type, otherType, substitution)) {
      return false;
    }
    subtypeChecksInProgress.add(new SubtypeCheck(type, otherType, substitution));
    try {
      return argumentsContained(supertype, otherType, substitution);
    } finally {
      subtypeChecksInProgress.remove(subtypeChecksInProgress.size() - 1);
    }
  }

  /**
   * Returns true if {@link #supertypeArgumentsContained} is already comparing the type arguments
   * for {@code type} and {@code otherType} under {@code substitution}.
   *
   * @param type the possible subtype
   * @param otherType the possible supertype, which can contain unknowns
   * @param substitution the type substitution, which determines the unknowns
   * @return true if the comparison of {@code type} with {@code otherType} by type arguments is in
   *     progress
   */
  private static boolean isComparingTypeArguments(
      ReferenceType type, ReferenceType otherType, Substitution substitution) {
    SubtypeCheck check = new SubtypeCheck(type, otherType, substitution);
    for (SubtypeCheck inProgress : subtypeChecksInProgress) {
      if (inProgress.isIdenticalTo(check)) {
        return true;
      }
    }
    return false;
  }

  /** A comparison that {@link #isSubtypeOrEqual} performs. */
  private static final class SubtypeCheck {
    /** The possible subtype. */
    private final ReferenceType type;

    /** The possible supertype, which can contain unknowns. */
    private final ReferenceType otherType;

    /** The type substitution, which determines the unknowns. */
    private final Substitution substitution;

    /**
     * Creates a comparison of {@code type} with {@code otherType}.
     *
     * @param type the possible subtype
     * @param otherType the possible supertype
     * @param substitution the type substitution, which determines the unknowns
     */
    SubtypeCheck(ReferenceType type, ReferenceType otherType, Substitution substitution) {
      this.type = type;
      this.otherType = otherType;
      this.substitution = substitution;
    }

    /**
     * Returns true if {@code other} compares the same types under an equal substitution. Types are
     * compared by {@link TypeVariable#areIdentical(ReferenceType, ReferenceType)}, because copies
     * of a type variable with other bounds are equal but not identical.
     *
     * @param other a comparison
     * @return true if {@code other} compares the same types as this under an equal substitution
     */
    boolean isIdenticalTo(SubtypeCheck other) {
      return TypeVariable.areIdentical(type, other.type)
          && TypeVariable.areIdentical(otherType, other.otherType)
          && substitution.equals(other.substitution);
    }
  }

  /**
   * Returns the given type, or for a {@link GenericClassType}, the equivalent {@link
   * InstantiatedType}. The supertypes of a {@link GenericClassType} are erased; those of the result
   * are the ones that its class declares: for {@code class Job<T> implements Supplier<String>}, the
   * result has the supertype {@code Supplier<String>}, not the erased {@code Supplier}. A {@link
   * GenericClassType} and its identity instantiation denote the same type, but only an {@link
   * InstantiatedType} has type arguments that can be compared. A raw type is not a {@link
   * GenericClassType}, so it remains distinct.
   *
   * @param type a class or interface type
   * @return {@code type}, with the supertypes that its class declares
   */
  private static ClassOrInterfaceType withDeclaredSupertypes(ClassOrInterfaceType type) {
    return type instanceof GenericClassType ? ((GenericClassType) type).toInstantiatedType() : type;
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
  /*package*/ static boolean hasNonRawOwner(ClassOrInterfaceType type) {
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
      // Only a superclass can be of class runtimeClass, which is not an interface.  Searching the
      // superclasses reads no interface of a type.  An interface can mention a type that is not on
      // the classpath, so that reading the interface throws TypeNotPresentException.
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
    // arguments of the enclosing type must also be contained.  As in ClassOrInterfaceType.equals, a
    // missing enclosing type is equivalent to the generic form of the enclosing class, such as
    // Outer<T>, whose type parameters stand for themselves.
    ClassOrInterfaceType enclosingType = enclosingTypeOrGenericForm(type);
    ClassOrInterfaceType otherEnclosingType = enclosingTypeOrGenericForm(otherType);
    if (enclosingType != null && otherEnclosingType != null) {
      return argumentsContained(enclosingType, otherEnclosingType, substitution);
    }
    return true;
  }

  /**
   * Returns the enclosing type of the given type if it is a member class. If it is a member class
   * (an inner class, which is not static) whose enclosing type is not recorded, returns the generic
   * form of the enclosing class, such as {@code Outer<T>}, which is equivalent to a missing
   * enclosing type, as in {@link ClassOrInterfaceType#equals}. Otherwise, returns null.
   *
   * @param type a class or interface type
   * @return the enclosing type of {@code type}, or the generic form of its enclosing class, or null
   *     if {@code type} is not a member class
   */
  private static @Nullable ClassOrInterfaceType enclosingTypeOrGenericForm(
      ClassOrInterfaceType type) {
    if (type.isMemberClass()) {
      return type.enclosingType;
    }
    if (type.isNestedClass()) {
      // A static nested class.
      return null;
    }
    Class<?> runtimeClass = type.getRuntimeClass();
    if (runtimeClass.isMemberClass() && !Modifier.isStatic(runtimeClass.getModifiers())) {
      Class<?> enclosingClass = runtimeClass.getDeclaringClass();
      assert enclosingClass != null
          : "@AssumeAssertion(nullness): a member class has a declaring class";
      return ClassOrInterfaceType.forClass(enclosingClass);
    }
    return null;
  }

  /**
   * Returns true if the type argument {@code otherArgument} contains {@code argument} (JLS section
   * 4.5.1). Conservatively returns false if reflection cannot read a declaration on which the
   * answer depends. For example, suppose that {@code Absent} is not on the classpath. For {@code
   * class C implements Tag<Absent>}, reflection cannot read the supertypes of {@code C}, so {@code
   * ? extends Comparable<String>} is not known to contain {@code C}.
   *
   * @param otherArgument the possibly containing type argument, which can contain unknowns
   * @param argument the possibly contained type argument
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code otherArgument} contains {@code argument}
   */
  static boolean contains(
      TypeArgument otherArgument, TypeArgument argument, Substitution substitution) {
    try {
      return containsReadable(otherArgument, argument, substitution);
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      return false;
    }
  }

  /**
   * Like {@link #contains}, but throws an exception if reflection cannot read a declaration on
   * which the answer depends.
   *
   * @param otherArgument the possibly containing type argument, which can contain unknowns
   * @param argument the possibly contained type argument
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code otherArgument} contains {@code argument}
   */
  private static boolean containsReadable(
      TypeArgument otherArgument, TypeArgument argument, Substitution substitution) {
    if (otherArgument instanceof ReferenceArgument) {
      // A type argument that is not a wildcard contains only the same type.
      return argument instanceof ReferenceArgument
          && isSameType(
              ((ReferenceArgument) argument).getReferenceType(),
              ((ReferenceArgument) otherArgument).getReferenceType(),
              substitution);
    }
    WildcardArgument wildcard = (WildcardArgument) otherArgument;
    ReferenceType boundType = getBoundType(wildcard);
    if (boundType == null) {
      return otherArgument.equals(argument);
    }
    if (wildcard.hasUpperBound() && boundType.isObject()) {
      // ? contains every type argument, even one whose bound cannot be determined.
      return true;
    }
    if (argument instanceof ReferenceArgument) {
      ReferenceType type = ((ReferenceArgument) argument).getReferenceType();
      if (wildcard.hasUpperBound()) {
        // ? extends B contains T if T <: B.
        return isSubtypeOrEqual(type, boundType, substitution);
      }
      // ? super B contains T if B <: T.
      return canBeSubtype(boundType, type, substitution);
    }
    WildcardArgument argumentWildcard = (WildcardArgument) argument;
    ReferenceType argumentBoundType = getBoundType(argumentWildcard);
    if (argumentBoundType == null) {
      return otherArgument.equals(argument);
    }
    if (wildcard.hasUpperBound()) {
      // ? extends B contains ? extends S if S <: B, and contains ? super S if B is Object.
      ReferenceType argumentUpperBound =
          argumentWildcard.hasUpperBound() ? argumentBoundType : JavaTypes.OBJECT_TYPE;
      return isSubtypeOrEqual(argumentUpperBound, boundType, substitution);
    }
    // ? super B contains ? super S if B <: S, and does not contain ? extends S.
    return !argumentWildcard.hasUpperBound()
        && canBeSubtype(boundType, argumentBoundType, substitution);
  }

  /**
   * Returns true if {@code lowerType}, which can be or contain unknowns, can be chosen to be a
   * subtype of, or equal to, {@code type}. Unlike {@link #isSubtypeOrEqual}, this recognizes the
   * unknowns in its first argument: for unknowns {@code X} and {@code Y}, {@code Pair<X, Y>} can be
   * a subtype of {@code Pair<? super Integer, ? extends Number>}. As documented for this class,
   * each occurrence of an unknown is chosen separately.
   *
   * @param lowerType the possible subtype, which can be or contain unknowns
   * @param type the possible supertype
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code lowerType} is, or can be chosen to be, a subtype of {@code type}
   */
  static boolean canBeSubtypeOrEqual(
      ReferenceType lowerType, ReferenceType type, Substitution substitution) {
    return canBeSubtype(lowerType, type, substitution);
  }

  /**
   * Returns true if {@code lowerType} is a subtype of, or equal to, {@code type}. If {@code
   * lowerType} is an unknown, returns true if some choice for it is a subtype of {@code type}:
   * {@code type} itself, the lower bound of {@code type} if it is a type variable, or the unknown's
   * upper bound. The result is also true if the unknown's upper bound is a subtype of {@code type},
   * since every choice for the unknown is. If the unknown's upper bound is an intersection, returns
   * true if some member of it is a subtype of {@code type}, since every type within the
   * intersection is. If {@code lowerType} contains unknowns, as {@code List<B>} does, compares its
   * components with those of {@code type}, or, if {@code type} is a type variable, with those of
   * the lower bound of {@code type}. If {@code lowerType} is a type variable that stands for
   * itself, but whose upper bound contains unknowns, also compares its upper bound with {@code
   * type}.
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
    // The substitution applies to the upper bound, as it does to each member of an intersection
    // below:  for `<X, T extends List<X>>` with X := String, T is a List<String>, which is not
    // known to be the fixed type List<X>, though the declared bound of T is List<X>.  A lazy
    // bound, which the substitution cannot always be applied to, is compared as it is.
    ParameterBound substitutedBound =
        unknownBound instanceof LazyParameterBound
            ? unknownBound
            : unknownBound.substitute(substitution);
    if (substitutedBound.hasUpperBound(type, substitution)) {
      return true;
    }
    if (unknownBound instanceof ReferenceBound) {
      return boundCanBeSubtype((ReferenceBound) unknownBound, type, unknown, substitution);
    }
    if (unknownBound instanceof IntersectionTypeBound) {
      // Every type within the intersection is a subtype of each member of it, so the unknown can
      // be a subtype of `type` if some member is.  For `B extends Number & Runnable`, B can be a
      // subtype of Runnable, such as a class that extends Number and implements Runnable, even
      // though no single member of the intersection is within the whole intersection.  As
      // documented for this class, this does not check that some type is within the intersection.
      for (ParameterBound member : ((IntersectionTypeBound) unknownBound).getBounds()) {
        if (member instanceof ReferenceBound
            && isSubtypeOrEqual(
                ((ReferenceBound) member).getBoundType().substitute(substitution),
                type,
                substitution)) {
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
   * Returns true if the given type argument contains an unknown.
   *
   * @param argument a type argument
   * @param substitution the type substitution, which determines the unknowns
   * @return true if {@code argument} contains an unknown
   */
  private static boolean hasUnknown(TypeArgument argument, Substitution substitution) {
    for (TypeVariable variable : argument.getTypeParameters()) {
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
      GenericClassType goalType = ((InstantiatedType) type).getGenericClassType();
      // As in isSubtypeOrEqual, compute the supertypes from the capture conversion.  It leaves the
      // unknowns, which are not wildcards, unchanged.  For `C<A, B> implements Pair<A, B[]>`, the
      // supertype of C<X, ? super String> is Pair<X, CAP[]>, where CAP super String, not
      // Pair<X, ? extends Object[]>.
      // If lowerType is of the goal class, it is its own matching supertype, and its wildcards
      // are compared directly with the type arguments of `type`; it is not captured, because the
      // capture of a wildcard whose bound contains an unknown, such as `? extends B`, would not
      // be compared as an unknown.
      ClassOrInterfaceType capturedType = (ClassOrInterfaceType) lowerType;
      if (!capturedType.runtimeClassIs(goalType.getRuntimeClass())) {
        capturedType = captureWildcardArguments(capturedType);
      }
      InstantiatedType supertype = findMatchingSupertype(capturedType, (InstantiatedType) type);
      if (supertype != null
          && argumentsCanBeContained(supertype, (ClassOrInterfaceType) type, substitution)) {
        return true;
      }
      // Capture conversion also hides an unknown in the bound of a wildcard that a supertype
      // forwards unchanged:  the supertype of ArrayList<? extends X> is List<CAP>, where CAP is a
      // type variable bounded by X that stands for itself, but the supertype of the type itself is
      // List<? extends X>, which can contain List<? extends String> by choosing String for X.
      // Without capture conversion, a wildcard in a compound type argument of a supertype, as in
      // Base<List<P>, Q>, becomes a wildcard bounded by an upward projection, as
      // GenericClassType#substituteIntoSupertype describes; the result is still a supertype.
      ClassOrInterfaceType uncapturedLowerType = (ClassOrInterfaceType) lowerType;
      if (!uncapturedLowerType.hasWildcardArgument()) {
        // Capture conversion changed nothing.
        return false;
      }
      if (uncapturedLowerType.runtimeClassIs(goalType.getRuntimeClass())) {
        // Capture conversion was not applied above.  Try it too, because the capture of a wildcard
        // has the declared bound of the type parameter, which the wildcard itself does not carry:
        // for `Bounded<N extends Number, V>` and an unknown X, Bounded<?, X> can be a subtype of
        // Bounded<? extends Number, String>, because the capture of `?` is bounded by Number.
        InstantiatedType capturedSupertype =
            findMatchingSupertype(
                captureWildcardArguments(uncapturedLowerType), (InstantiatedType) type);
        return capturedSupertype != null
            && argumentsCanBeContained(
                capturedSupertype, (ClassOrInterfaceType) type, substitution);
      }
      InstantiatedType uncapturedSupertype =
          findMatchingSupertype(uncapturedLowerType, (InstantiatedType) type);
      return uncapturedSupertype != null
          && argumentsCanBeContained(
              uncapturedSupertype, (ClassOrInterfaceType) type, substitution);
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
      // As in isSubtypeOrEqual, an unknown that occurs more than once in invariant type arguments
      // of the enclosing types must have a single type, though containment compares each type
      // argument separately:  O<X, X>.Plain cannot be a subtype of O<String, Integer>.Plain, but
      // it can be a subtype of O<String, String>.Plain.
      return supertype != null
          && hasConsistentOwnerBindings((ClassOrInterfaceType) type, supertype, substitution)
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
   * @param bound the upper bound of {@code unknown}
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
      // The substitution can map a type variable to a copy of it whose bounds have the
      // substitution applied, which is an unknown.  The type variable is the same type as that
      // copy, though the two are not identical, because their bounds differ:  for
      // `<X, U extends X, V extends Map<V, U>>` under X := String, V is the same type as its copy
      // whose bound is Map<V, U'>, where U' extends String.  Comparing V with the bound of the copy
      // would require U, which stands for itself, to be a subtype of String.
      if (type.isVariable()) {
        ReferenceType mapped = substitution.get((TypeVariable) type);
        if (mapped != null && isIdentical(mapped, otherType)) {
          return true;
        }
      }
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
    // A generic class declaration, such as List<E>, is the same type as its instantiation by its
    // own type parameters, which can be represented as an InstantiatedType, as an enclosing type
    // can be.  Compare both representations as InstantiatedTypes, by their type arguments, as
    // isSubtypeOrEqual does.  A raw type is a NonParameterizedType, so it remains distinct from the
    // generic form.
    ClassOrInterfaceType classType = withDeclaredSupertypes((ClassOrInterfaceType) type);
    ClassOrInterfaceType otherClassType = withDeclaredSupertypes((ClassOrInterfaceType) otherType);
    type = classType;
    otherType = otherClassType;
    // For a member class of a generic class, such as Outer<String>.Inner<Integer>, the enclosing
    // types must also be the same.  As in argumentsContained, a missing enclosing type is
    // equivalent to the generic form of the enclosing class, such as Outer<T>, so that the two
    // representations of Outer<T>.Inner<String> are the same type.
    ClassOrInterfaceType enclosingType = enclosingTypeOrGenericForm(classType);
    ClassOrInterfaceType otherEnclosingType = enclosingTypeOrGenericForm(otherClassType);
    if ((enclosingType == null) != (otherEnclosingType == null)) {
      return false;
    }
    if (enclosingType != null
        && otherEnclosingType != null
        && !isSameType(enclosingType, otherEnclosingType, substitution)) {
      return false;
    }
    // A raw type, such as List, is not the same type as its generic declaration, List<E>, though
    // both have the same runtime class.
    if (type.getClass() != otherType.getClass()) {
      return false;
    }
    if (!(type instanceof InstantiatedType)) {
      // A raw type, such as List, is not the same type as the generic form of its class, such as
      // List<E>, though both have the same runtime class.
      return type instanceof GenericClassType == otherType instanceof GenericClassType
          && classType.getRuntimeClass().equals(otherClassType.getRuntimeClass());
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
  static boolean satisfiesBound(
      ReferenceType type, TypeVariable unknown, Substitution substitution) {
    // Replacing the unknown by the type ensures termination, because there are fewer unknowns.
    return unknown
        .getUpperTypeBound()
        .isUpperBound(new EagerReferenceBound(type), substitution.withMapping(unknown, type));
  }
}
