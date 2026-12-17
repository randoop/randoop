package randoop.types;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;

/** An abstract class representing type variables. */
public abstract class TypeVariable extends ParameterType {

  /**
   * The checks by {@link #canBeInstantiatedBy(ReferenceType, Substitution)} that are in progress,
   * outermost first.
   */
  private static final List<InstantiationCheck> instantiationChecks = new ArrayList<>();

  /**
   * The lower-bound checks by {@link #canBeSupertypeOf(ReferenceType, Substitution)} that are in
   * progress, outermost first. The substitution of each is the context of the call.
   */
  private static final List<InstantiationCheck> supertypeChecks = new ArrayList<>();

  /**
   * The comparisons by {@link #isIdenticalTo(TypeVariable)} that are in progress, outermost first.
   * Each element is a pair of the receiver and the argument, compared by object identity.
   */
  private static final List<TypeVariable[]> identityChecks = new ArrayList<>();

  /**
   * A check of whether a type variable can be instantiated by a type, with the other type variables
   * instantiated as by a substitution. Also used for a check of whether a type variable can be a
   * supertype of a type; then the substitution is the context of the check.
   */
  private static final class InstantiationCheck {
    /** The type variable. */
    final TypeVariable variable;

    /** The type that might instantiate the variable. */
    final ReferenceType type;

    /** The substitution for all the type variables, including {@code variable}. */
    final Substitution substitution;

    /**
     * Creates a check of whether a type variable can be instantiated by a type.
     *
     * @param variable a type variable
     * @param type the type that might instantiate the variable
     * @param substitution the substitution for all the type variables, including {@code variable}
     */
    InstantiationCheck(TypeVariable variable, ReferenceType type, Substitution substitution) {
      this.variable = variable;
      this.type = type;
      this.substitution = substitution;
    }

    /**
     * Returns true if this check asks the same question as the given one: the type variables are
     * identical, including their bounds, and the types and substitutions are equal.
     *
     * @param variable a type variable
     * @param type the type that might instantiate the variable
     * @param substitution the substitution for all the type variables, including {@code variable}
     * @return true if this check asks the same question as the given one
     */
    boolean isSameCheck(TypeVariable variable, ReferenceType type, Substitution substitution) {
      return this.type.equals(type)
          && this.substitution.equals(substitution)
          && this.variable.isIdenticalTo(variable);
    }
  }

  /**
   * The type variable that {@link #forType(java.lang.reflect.Type)} returns for each type
   * parameter, with the bounds that the type parameter declares.
   *
   * <p>Reusing these objects keeps finite the structure that {@link #isIdenticalTo(TypeVariable)}
   * compares: {@link LazyParameterBound#getTypeParameters()} returns the type variables of its
   * bound by calling {@link #forType(java.lang.reflect.Type)}, so creating new objects there would
   * create new bounds to compare, without end, for bounds such as {@code <V extends Map<W, A>, W
   * extends List<V>, A extends V>}.
   */
  private static final Map<java.lang.reflect.TypeVariable<?>, TypeVariable> declaredTypeVariables =
      new HashMap<>();

  /**
   * The type variables that {@link #forType(java.lang.reflect.Type)} is creating, which are not yet
   * in {@link #declaredTypeVariables}. The bounds of some of them are not yet computed. They are
   * put in {@link #declaredTypeVariables} when the outermost call finishes.
   */
  private static final Map<java.lang.reflect.TypeVariable<?>, TypeVariable>
      typeVariablesInConstruction = new HashMap<>();

  /**
   * Returns true if {@link #forType(java.lang.reflect.Type)} is creating a type variable, so that
   * some type variable that it returns can have a bound that is not yet set. Such a type variable
   * is discarded if the creation fails, so it should not be cached.
   *
   * @return true if {@link #forType(java.lang.reflect.Type)} is creating a type variable
   */
  /*package*/ static boolean isConstructionInProgress() {
    return !typeVariablesInConstruction.isEmpty();
  }

  /**
   * The upper bound of this variable, with references to type variables resolved; null if not yet
   * computed. Use {@link #getResolvedUpperTypeBound()} instead of reading this field.
   */
  private @Nullable ParameterBound resolvedUpperBound = null;

  /**
   * The lower bound of this variable, with references to type variables resolved; null if not yet
   * computed. Use {@link #getResolvedLowerTypeBound()} instead of reading this field.
   */
  private @Nullable ParameterBound resolvedLowerBound = null;

  /**
   * Creates a type variable with {@link NullReferenceType} as the lower bound, and the {@code
   * Object} type as upper bound.
   */
  /*package*/ TypeVariable() {
    super();
  }

  /**
   * Creates a type variable with the given type bounds. Assumes the bounds are consistent and does
   * not check for the subtype relationship.
   *
   * @param lowerBound the lower type bound on this variable
   * @param upperBound the upper type bound on this variable
   */
  /*package*/ TypeVariable(ParameterBound lowerBound, ParameterBound upperBound) {
    super(lowerBound, upperBound);
  }

  /**
   * Creates a {@code TypeVariable} object for a given {@code java.lang.reflect.Type} reference,
   * which must be a {@code java.lang.reflect.TypeVariable}.
   *
   * @param type the type reference
   * @return the {@code TypeVariable} for the given type
   */
  public static TypeVariable forType(java.lang.reflect.Type type) {
    if (!(type instanceof java.lang.reflect.TypeVariable<?>)) {
      throw new IllegalArgumentException("type must be a type variable, got " + type);
    }
    java.lang.reflect.TypeVariable<?> v = (java.lang.reflect.TypeVariable) type;
    TypeVariable result = declaredTypeVariables.get(v);
    if (result != null) {
      return result;
    }
    // Computing the bound can call this method for the same type variable, through an eager bound
    // that is an instantiation of the class that declares it, as in `class Node<T extends
    // Node<?>>`:  converting `Node<?>` creates the GenericClassType for Node, which needs T.  Such
    // a call returns the type variable whose bound is being computed.  Likewise, a call for a type
    // variable whose construction finished within the outermost construction returns it.
    result = typeVariablesInConstruction.get(v);
    if (result != null) {
      return result;
    }
    boolean isOutermost = typeVariablesInConstruction.isEmpty();
    Set<java.lang.reflect.TypeVariable<?>> variableSet = new HashSet<>(1);
    variableSet.add(v);
    // The bound is set after it is computed.  Until then, the bound is Object.
    result = new ExplicitTypeVariable(v, new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    typeVariablesInConstruction.put(v, result);
    boolean succeeded = false;
    try {
      // Computing the bound can call this method for other type variables, so this method does not
      // use Map.computeIfAbsent, which forbids such a recursive update.
      result.setUpperBound(ParameterBound.forTypes(variableSet, v.getBounds()));
      succeeded = true;
    } finally {
      if (!succeeded) {
        typeVariablesInConstruction.remove(v);
      }
      if (isOutermost) {
        // A type variable constructed within this construction can have a bound that refers to a
        // type variable whose bound is not yet set, as for `A<T extends B<?>>` and `B<U extends
        // A<?>>`, where constructing T constructs U, whose bound refers to T.  So none of them is
        // published until the outermost construction finishes, when all their bounds are set.
        if (succeeded) {
          declaredTypeVariables.putAll(typeVariablesInConstruction);
        }
        typeVariablesInConstruction.clear();
      }
    }
    return result;
  }

  @Override
  public ReferenceType substitute(Substitution substitution) {
    ReferenceType type = substitution.get(this);
    if (type != null) {
      return type;
    }
    return this;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Returns false, since an uninstantiated type variable may not be assigned to.
   */
  @Override
  public boolean isAssignableFrom(Type sourceType) {
    return false;
  }

  /**
   * {@inheritDoc}
   *
   * <p>A copy of a type variable with other bounds is equal to it, but is an instantiation of it
   * only if the copy is within the bounds of the type variable. For example, for {@code <X, Y
   * extends List<X>>}, the copy of {@code Y} whose bound is {@code List<Integer>} is not an
   * instantiation of the copy whose bound is {@code List<String>}.
   */
  @SuppressWarnings("ReferenceEquality") // fast path for the same object
  @Override
  public boolean isInstantiationOf(ReferenceType otherType) {
    if (this == otherType) {
      return true;
    }
    if (otherType.isVariable() && this.equals(otherType)) {
      // ReferenceType.isInstantiationOf would accept a copy because it is equal.
      TypeVariable otherVariable = (TypeVariable) otherType;
      return isIdenticalTo(otherVariable) || isWithinBoundsOf(otherVariable);
    }

    if (super.isInstantiationOf(otherType)) {
      return true;
    }

    if (otherType.isVariable()) {
      return isWithinBoundsOf((TypeVariable) otherType);
    }

    return false;
  }

  /**
   * Returns true if this type variable is within the bounds of the given type variable.
   *
   * @param otherVariable a type variable
   * @return true if this type variable is within the bounds of {@code otherVariable}
   */
  private boolean isWithinBoundsOf(TypeVariable otherVariable) {
    return otherVariable.boundsAllowVariable(this, otherVariable.getSubstitution(this));
  }

  /**
   * Returns true if the bounds of this type variable allow the given type variable to instantiate
   * it. This is the check that {@link #isInstantiationOf(ReferenceType)} makes for a type variable
   * that might instantiate another; {@link
   * ReferenceType#getInstantiatingSubstitutionforTypeVariable} makes it too, so that it returns a
   * substitution whenever that check succeeds.
   *
   * <p>The given type variable is compared as itself, not by its bound, so that an unknown in the
   * bound of this type variable can be the given type variable. For example, for {@code T extends
   * Comparable<T>} and {@code <S extends Comparable<S>, U extends S>}, {@code T} can instantiate
   * {@code U} by choosing {@code T} for {@code S}.
   *
   * @param variable a type variable that might instantiate this one
   * @param substitution the substitution of {@code variable} for this type variable
   * @return true if the bounds of this type variable allow {@code variable} to instantiate it
   */
  /*package*/ boolean boundsAllowVariable(TypeVariable variable, Substitution substitution) {
    return getUpperTypeBound().isUpperBound(new EagerReferenceBound(variable), substitution)
        && getLowerTypeBound().isLowerBound(variable.getResolvedLowerTypeBound(), substitution);
  }

  @Override
  public boolean isSubtypeOfOrEqualTo(Type otherType) {
    if (super.isSubtypeOfOrEqualTo(otherType)) {
      return true;
    }
    // A type variable is a subtype of any supertype of its upper bound, in which the type variable
    // stands for itself.  For example, `W extends Comparable<W>` is a subtype of `Comparable<W>`.
    return otherType.isReferenceType()
        && Subtyping.isSubtypeOrEqual(this, (ReferenceType) otherType);
  }

  /**
   * Returns the upper bound of this variable, with each type variable in its lazy parts substituted
   * for itself. For example, the bound of {@code T extends Comparable<T>} is a {@link
   * LazyParameterBound}; the result is a {@link ReferenceBound} whose type, {@code Comparable<T>},
   * can be compared with other types.
   *
   * @return the upper bound of this variable, with references to type variables resolved
   */
  ParameterBound getResolvedUpperTypeBound() {
    ParameterBound result = resolvedUpperBound;
    if (result == null) {
      result = resolveBound(getUpperTypeBound());
      resolvedUpperBound = result;
    }
    return result;
  }

  /**
   * Returns the lower bound of this variable, with each type variable in its lazy parts substituted
   * for itself.
   *
   * @return the lower bound of this variable, with references to type variables resolved
   * @see #getResolvedUpperTypeBound()
   */
  ParameterBound getResolvedLowerTypeBound() {
    ParameterBound result = resolvedLowerBound;
    if (result == null) {
      result = resolveBound(getLowerTypeBound());
      resolvedLowerBound = result;
    }
    return result;
  }

  /**
   * Returns the given bound of this variable, with each type variable in its lazy parts substituted
   * for itself.
   *
   * <p>Each member of an intersection bound is resolved with its own identity substitution. The
   * members can contain copies of one type variable with different bounds, such as {@code
   * List<Xcopy>} and a lazy {@code Comparable<X>}. A substitution shared by the members would map
   * {@code X} to whichever copy came first, and would give the other member a type variable with
   * bounds that it does not have.
   *
   * @param bound the lower or upper bound of this variable
   * @return {@code bound}, with its lazy parts resolved
   */
  @SuppressWarnings("ReferenceEquality") // an equal copy of a type variable can have other bounds
  private ParameterBound resolveBound(ParameterBound bound) {
    if (bound instanceof IntersectionTypeBound) {
      List<ParameterBound> members = ((IntersectionTypeBound) bound).getBounds();
      List<ParameterBound> resolvedMembers = new ArrayList<>(members.size());
      boolean changed = false;
      for (ParameterBound member : members) {
        ParameterBound resolvedMember = resolveBound(member);
        resolvedMembers.add(resolvedMember);
        changed |= resolvedMember != member;
      }
      return changed ? new IntersectionTypeBound(resolvedMembers) : bound;
    }
    return bound.substitute(getIdentitySubstitution(bound));
  }

  /**
   * Returns a substitution of each type variable in the given bound of this variable, and of this
   * variable, for itself. Applying it to the bound resolves the bound's lazy parts.
   *
   * <p>The substitution is built from the given bound alone, not from both bounds of this variable.
   * The other bound can contain a copy of a type variable with other bounds, such as a copy of
   * {@code Y} with bound {@code String} in the lower bound of a capture variable whose upper bound
   * mentions the original {@code Y}. A copy is equal to the original, so a substitution built from
   * both bounds would map {@code Y} to whichever came first, and could give the resolved bound a
   * type variable with bounds that the bound does not have.
   *
   * @param bound the lower or upper bound of this variable
   * @return a substitution that replaces this variable and each type variable in {@code bound} with
   *     itself
   */
  private Substitution getIdentitySubstitution(ParameterBound bound) {
    // A copy of a type variable equals the original, so it is not a separate entry.  This variable
    // comes first, for a self-reference such as T in `T extends Comparable<T>`.
    Set<TypeVariable> variables = new LinkedHashSet<>();
    variables.add(this);
    variables.addAll(bound.getTypeParameters());
    List<TypeVariable> parameters = new ArrayList<>(variables);
    return new Substitution(parameters, new ArrayList<ReferenceType>(parameters));
  }

  /**
   * Returns true if the type of the given bound is a subtype of the given type. An intersection
   * bound is a subtype of the type if any of its members is.
   *
   * <p>This method compares the bound type as written, without substituting for the type variables
   * in it. So, a variable {@code E} whose bound is {@code Enum<E>} is a subtype of {@code Enum<E>}.
   * Substituting {@code otherType} for {@code E} would instead compare {@code Enum<Enum<E>>} with
   * {@code Enum<E>}.
   *
   * <p>A {@link LazyParameterBound}, which can mention type variables other than the bounded one
   * (as in {@code T extends Comparable<U>}), is converted to the equivalent {@link ReferenceBound},
   * in which every type variable remains a type variable.
   *
   * @param upperBound an upper bound of a type variable
   * @param otherType the possible supertype
   * @return true if the type of {@code upperBound} is a subtype of {@code otherType}
   */
  private static boolean isSubtypeOfOrEqualTo(ParameterBound upperBound, Type otherType) {
    if (upperBound instanceof LazyParameterBound) {
      ReferenceBound converted = ((LazyParameterBound) upperBound).toReferenceBound();
      return converted != null && isSubtypeOfOrEqualTo(converted, otherType);
    }
    if (upperBound instanceof ReferenceBound) {
      return ((ReferenceBound) upperBound).getBoundType().isSubtypeOfOrEqualTo(otherType);
    }
    if (upperBound instanceof IntersectionTypeBound) {
      for (ParameterBound member : ((IntersectionTypeBound) upperBound).getBounds()) {
        if (isSubtypeOfOrEqualTo(member, otherType)) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Returns a substitution of the given {@link ReferenceType} for this variable.
   *
   * @param otherType a replacement type
   * @return a substitution that replaces this variable with {@code otherType}
   */
  private Substitution getSubstitution(ReferenceType otherType) {
    return new Substitution(this, otherType);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Also discards the cached resolved bounds of this variable.
   */
  @Override
  void setUpperBound(ParameterBound upperBound) {
    super.setUpperBound(upperBound);
    resolvedUpperBound = null;
    resolvedLowerBound = null;
  }

  @Override
  void setLowerBound(ParameterBound lowerBound) {
    super.setLowerBound(lowerBound);
    resolvedUpperBound = null;
    resolvedLowerBound = null;
  }

  @Override
  public boolean isVariable() {
    return true;
  }

  /**
   * Returns true if this {@link TypeVariable} can be instantiated by the {@link ReferenceType}.
   * Does not require that all bounds of this variable be instantiated.
   *
   * <p>A type variable in the bounds that is not instantiated stands for an unknown type, as in
   * {@link LazyParameterBound#isUpperBound(Type, Substitution)}, and each occurrence of it is
   * checked separately. So the result can be true even if no single type for that type variable
   * satisfies every occurrence. For example, for {@code <S extends Map<T, T>, T>}, {@code S} can be
   * instantiated by a class that implements {@code Map<A, B>}. A client that instantiates all the
   * type variables should check the bounds again with all of them instantiated, as {@link
   * randoop.reflection.TypeInstantiator} does.
   *
   * @param otherType the possibly instantiating type, not a variable
   * @return true if the given type can instantiate this variable, false otherwise
   */
  /*package*/ boolean canBeInstantiatedBy(ReferenceType otherType) {
    return canBeInstantiatedBy(otherType, Substitution.EMPTY);
  }

  /**
   * Returns true if this {@link TypeVariable} can be instantiated by the {@link ReferenceType},
   * when the other type variables are instantiated as by the given substitution. Like {@link
   * #canBeInstantiatedBy(ReferenceType)}, but checks this variable's bounds with the mappings of
   * {@code context} for the type variables in them, rather than treating all of those type
   * variables as unknown.
   *
   * @param otherType the possibly instantiating type, not a variable
   * @param context a substitution for other type variables; any mapping of this variable in it is
   *     ignored
   * @return true if the given type can instantiate this variable, false otherwise
   */
  boolean canBeInstantiatedBy(ReferenceType otherType, Substitution context) {
    Substitution substitution = context.withMapping(this, otherType);
    // Checking a bound can check the same instantiation again, through mutually recursive bounds.
    // As for any recursive bound, assume that the inner check succeeds.  Only an inner check of
    // the same question can be assumed to succeed:  a check with other bounds or another
    // substitution can fail when this one does not.
    for (InstantiationCheck check : instantiationChecks) {
      if (check.isSameCheck(this, otherType, substitution)) {
        return true;
      }
    }
    instantiationChecks.add(new InstantiationCheck(this, otherType, substitution));
    try {
      return canBeInstantiatedByUnchecked(otherType, substitution);
    } finally {
      instantiationChecks.remove(instantiationChecks.size() - 1);
    }
  }

  /**
   * Returns true if this {@link TypeVariable} can be instantiated by the {@link ReferenceType}.
   * Does not guard against recursion; see {@link #canBeInstantiatedBy(ReferenceType,
   * Substitution)}.
   *
   * @param otherType a possibly instantiating type, not a variable
   * @param substitution a substitution for the other type variables, which maps this variable to
   *     {@code otherType}
   * @return true if the given type can instantiate this variable, false otherwise
   */
  private boolean canBeInstantiatedByUnchecked(ReferenceType otherType, Substitution substitution) {
    if (getLowerTypeBound().isVariable()) {
      if (!variableBoundAllows(getLowerTypeBound(), false, substitution, otherType)) {
        return false;
      }
    } else {
      if (!getLowerTypeBound().isLowerBound(otherType, substitution)) {
        return false;
      }
    }
    if (getUpperTypeBound().isVariable()) {
      if (!variableBoundAllows(getUpperTypeBound(), true, substitution, otherType)) {
        return false;
      }
    } else {
      if (!getUpperTypeBound().isUpperBound(otherType, substitution)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if the given type is within the given bound of this variable, where the bound is a
   * type variable. If the substitution instantiates that type variable with a type that is not a
   * variable, the instantiated bound is compared with the given type. If the substitution replaces
   * that type variable by a type variable that does not stand for an unknown type, even a distinct
   * copy of it, such as a type parameter {@code X} of another declaration, then that replacement is
   * fixed and stands for itself, and the given type must be a subtype (for an upper bound) or
   * supertype (for a lower bound) of it; for an upper bound, a subtype of the lower bound of the
   * replacement, with the substitution applied to that lower bound, is also within the bound. So is
   * a bound that the substitution puts in place of another type variable, which is fixed; see
   * {@link Substitution#isFixed}. The bound is also compared with the given type if that type
   * variable is fixed rather than unknown, as determined by {@link
   * Substitution#isUnknown(ReferenceType)}. Otherwise, that type variable stands for an unknown
   * type: for an upper bound, the given type is within it if that type variable can be a supertype
   * of the given type, as determined by {@link #canBeSupertypeOf}; for a lower bound, if that type
   * variable can be a subtype of the given type, as determined by {@link #canBeSubtypeOf}. For
   * example, for the capture of {@code ? super Y}, where {@code Y extends List<X>}, {@code Object}
   * is within the lower bound, though it cannot instantiate {@code Y}.
   *
   * @param bound a bound of this variable that is a type variable
   * @param isUpperBound true if {@code bound} is the upper bound of this variable, false if it is
   *     the lower bound
   * @param substitution the substitution of {@code otherType} for this variable
   * @param otherType the possibly instantiating type, not a variable
   * @return true if {@code otherType} is within {@code bound}
   */
  private boolean variableBoundAllows(
      ParameterBound bound,
      boolean isUpperBound,
      Substitution substitution,
      ReferenceType otherType) {
    // If the substitution replaces the bound's type variable by a type variable, as for
    // `<S, T extends S>` with S := X, then X is fixed:  it is not chosen to suit otherType.  For
    // example, with `X extends Number`, Integer is not known to be a subtype of X.  This holds
    // also for a distinct copy of the bound's type variable, with other bounds, which equals it;
    // getSubstitutedType returns null if the substitution maps the type variable to itself.  A
    // replacement that stands for an unknown type can still be chosen, so it is handled below.
    // But a type below the lower bound of the replacement is below it, and as in the case below in
    // which the substitution instantiates the type variable of the bound, a type variable that
    // occurs only in the bounds of the replacement keeps its mapping:  for <X, T, U extends T> and
    // the substitution [T := CAP, X := Integer], where CAP is the capture of `? super X`, Integer
    // is below CAP.
    TypeVariable boundVariable = null;
    if (bound instanceof ReferenceBound) {
      boundVariable = (TypeVariable) ((ReferenceBound) bound).getBoundType();
    } else if (bound instanceof LazyParameterBound) {
      boundVariable = bound.getTypeParameters().get(0);
    }
    ReferenceType replacement =
        boundVariable == null ? null : boundVariable.getSubstitutedType(substitution);
    if (replacement != null && replacement.isVariable() && !substitution.isUnknown(replacement)) {
      if (isUpperBound) {
        return Subtyping.isSubtypeOrEqual(otherType, replacement, substitution)
            || isBelowSubstitutedLowerBound(otherType, (TypeVariable) replacement, substitution);
      }
      return Subtyping.isSubtypeOrEqual(replacement, otherType, substitution);
    }
    ParameterBound substituted = bound.substitute(substitution);
    TypeVariable variable;
    if (substituted instanceof ReferenceBound
        && ((ReferenceBound) substituted).getBoundType().isVariable()) {
      variable = (TypeVariable) ((ReferenceBound) substituted).getBoundType();
      List<TypeVariable> boundVariables = bound.getTypeParameters();
      if ((!boundVariables.isEmpty() && !variable.equals(boundVariables.get(0)))
          || substitution.isFixed(variable)) {
        // The substitution replaces the bound by a different type variable, such as a type
        // parameter of another declaration, or the bound is a type variable that the substitution
        // puts in place of another, as T is when the substitution maps K to T.  No value is chosen
        // for that type variable:  otherType must be within the bound as it is, as in
        // EagerReferenceBound.isUpperBound.  (Subtyping treats the type variable as an unknown if
        // the substitution makes it one.)  The comparison uses the type variable that the
        // substitution supplies, with its own bounds.
        if (!boundVariables.isEmpty()) {
          variable = substitution.getReplacement(boundVariables.get(0), variable);
        }
        return isUpperBound
            ? Subtyping.isSubtypeOrEqual(otherType, variable, substitution)
            : Subtyping.isSubtypeOrEqual(variable, otherType, substitution);
      }
    } else if (substituted instanceof LazyParameterBound) {
      // The substitution does not instantiate the type variable.
      variable = substituted.getTypeParameters().get(0);
    } else {
      // The substitution instantiates the type variable, so the bound is a known type.  Compare it
      // without applying the substitution to it again, as LazyParameterBound does:  for the
      // substitution [T := List<U>, U := String], the bound T is List<U>, not List<String>.  Only
      // the type variables that occur in the bound, other than in the bounds of a type variable,
      // are mapped to themselves.  A type variable that occurs only in such a bound keeps its
      // mapping, which determines that bound:  for <X, U extends X> and the substitution
      // [T := List<U>, X := Integer], U in the bound List<U> is bounded by Integer.
      Substitution once = substitution.withIdentityFor(variablesOutsideBounds(substituted));
      return isUpperBound
          ? substituted.isUpperBound(otherType, once)
          : substituted.isLowerBound(otherType, once);
    }
    if (substitution.isFixed(variable)) {
      // The type variable of the bound stands for itself:  it occurs in the type that the
      // substitution maps a different type variable to, as T does for [X := T], or
      // Substitution#withFixed fixed it.  No type can be chosen for it:  for
      // <T extends Number, U extends T> and T fixed, Integer is not known to be a subtype of T,
      // though it would be if T were Integer.
      return isUpperBound
          ? Subtyping.isSubtypeOrEqual(otherType, variable, substitution)
          : Subtyping.isSubtypeOrEqual(variable, otherType, substitution);
    }
    // As in EagerReferenceBound.isUpperBound, a type variable stands for an unknown type only if it
    // is not fixed.  A fixed type variable, such as one that the substitution put in the bound or a
    // type parameter of an enclosing class, stands for itself:  for `<K, V extends K>` with `K`
    // mapped to a type variable `U`, `String` is not known to be a subtype of `U`.
    Substitution completeSubstitution =
        substitution.extendWithIdentity(Collections.singletonList(variable));
    if (substitution.instantiatesTypeParameters() && !completeSubstitution.isUnknown(variable)) {
      // Compare with `bound`, not with `variable`, which is `bound` after substitution, so that the
      // comparison applies the substitution exactly once.  Applying it to `variable` too would
      // replace a type variable that the substitution put in the bound:  for `<K, V extends K, W>`
      // with `K := W` and `W := Object`, it would compare `String` with Object, not with W.
      return isUpperBound
          ? bound.isUpperBound(otherType, substitution)
          : bound.isLowerBound(otherType, substitution);
    }
    return isUpperBound
        ? variable.canBeSupertypeOf(otherType, substitution)
        : variable.canBeSubtypeOf(otherType, substitution);
  }

  /**
   * Returns true if {@code type} is a subtype of, or equal to, the lower bound of {@code variable},
   * with the substitution applied to that lower bound. Returns false if that lower bound is the
   * null type or has no equivalent type, or if that lower bound, under the same substitution, is
   * not within the upper bound of {@code variable}. As in {@link #variableBoundAllows}, the
   * substitution is applied to the lower bound once: the comparison maps to itself each type
   * variable that occurs in the substituted lower bound, other than in the bounds of a type
   * variable.
   *
   * <p>{@link EagerReferenceBound#isUpperBound(Type, Substitution)} and {@link
   * LazyParameterBound#isUpperBound(Type, Substitution)} use this method too, so that a bound that
   * the substitution replaces by a fixed type variable accepts the same types as {@link
   * #canBeInstantiatedBy}: for the capture {@code CAP} of {@code ? super X} and the substitution
   * {@code [T := CAP, X := Integer]}, each accepts {@code Integer} for the bound {@code T}, and
   * rejects {@code String}.
   *
   * @param type a type, not a variable
   * @param variable a type variable that stands for itself, such as a capture variable
   * @param substitution a substitution for the type variables in the lower bound of {@code
   *     variable}
   * @return true if {@code type} is a subtype of the substituted lower bound of {@code variable}
   */
  /*package*/ static boolean isBelowSubstitutedLowerBound(
      ReferenceType type, TypeVariable variable, Substitution substitution) {
    ParameterBound lowerBound = variable.getLowerTypeBound().substitute(substitution);
    ReferenceType lowerType = ReferenceBound.asReferenceType(lowerBound);
    if (lowerType == null || lowerType.equals(JavaTypes.NULL_TYPE)) {
      return false;
    }
    Substitution once = substitution.withIdentityFor(variablesOutsideBounds(lowerBound));
    if (!Subtyping.isSubtypeOrEqual(type, lowerType, once)) {
      return false;
    }
    // The substituted lower bound must itself be a possible instantiation of the variable, under
    // the same substitution:  for the capture of `? super X` in `BoundedBox<K, ? super X>`, whose
    // upper bound is K, the substitution [X := Integer, K := String] gives no type that is both
    // above Integer and below String.
    return variable.canBeInstantiatedBy(lowerType, substitution);
  }

  /**
   * Returns the type variables that occur in the given bound other than in the bounds of a type
   * variable. For example, for {@code List<U>}, where {@code U extends X}, the result contains
   * {@code U} but not {@code X}. If the bound has no equivalent reference type, as for an
   * intersection, returns all the type variables of the bound.
   *
   * @param bound a bound
   * @return the type variables that occur in {@code bound}, other than in the bounds of a type
   *     variable
   */
  private static List<TypeVariable> variablesOutsideBounds(ParameterBound bound) {
    List<TypeVariable> variables = bound.getTypeParameters();
    ReferenceType boundType = ReferenceBound.asReferenceType(bound);
    if (boundType == null) {
      return variables;
    }
    List<TypeVariable> result = new ArrayList<>(variables.size());
    for (TypeVariable variable : variables) {
      if (GenericClassType.mentionsAny(boundType, Collections.singleton(variable))) {
        result.add(variable);
      }
    }
    return result;
  }

  /**
   * Returns true if some instantiation of this type variable can be a subtype of the given type,
   * when the other type variables are instantiated as by the given substitution. That is the case
   * if {@code otherType} can instantiate this variable; if the upper bound of this variable is a
   * subtype of {@code otherType}, since every instantiation of this variable is a subtype of its
   * upper bound; or if the lower bound of this variable is a subtype of {@code otherType} and can
   * instantiate this variable.
   *
   * <p>The upper bound is a subtype of {@code otherType} if it (or, if it is an intersection, some
   * member of it), with the substitution applied, is, and {@code otherType} mentions no type
   * variable; or if it is a lower bound of {@code otherType}, with the type variables in it that
   * the substitution does not instantiate standing for unknown types. A type variable in {@code
   * otherType} stands for itself, so {@code List<String>} is not a subtype of {@code List<E>}. For
   * an intersection upper bound, each member is considered separately, since this variable is a
   * subtype of each member. Neither is considered for a member that contains this variable, as in
   * {@code T extends Comparable<T>}, because the member is then not a type that this variable can
   * be; nor if the lower bound of this variable is not a subtype of the upper bound, or cannot be a
   * subtype of {@code otherType}. So the result can be false even if some other subtype of {@code
   * otherType} can instantiate this variable.
   *
   * <p>For example, for {@code U extends Integer}, {@code U} can be a subtype of {@code Number},
   * though {@code Number} cannot instantiate {@code U}, because {@code U} can be {@code Integer};
   * and for {@code B extends Number & Runnable}, {@code B} can be a subtype of {@code Runnable}.
   * For a capture variable {@code A} with upper bound {@code Comparable<A> & D}, where {@code D} is
   * a subclass of {@code C}, {@code A} can be a subtype of {@code C}, because {@code A} is a
   * subtype of {@code D}. Like {@link Subtyping}, this does not check that some type is within an
   * intersection bound.
   *
   * @param otherType a type, not a variable
   * @param context a substitution for other type variables
   * @return true if some instantiation of this variable can be a subtype of {@code otherType}
   */
  boolean canBeSubtypeOf(ReferenceType otherType, Substitution context) {
    if (canBeInstantiatedBy(otherType, context)) {
      return true;
    }
    // A member of an intersection upper bound that mentions this variable, such as Comparable<A>
    // in Comparable<A> & D, does not prevent another member, such as D, from establishing that
    // this variable is a subtype of otherType.
    for (ParameterBound member : getUpperTypeBound().getMembers()) {
      if (!member.getTypeParameters().contains(this)
          && ((!otherType.isGeneric(/* ignoreWildcards= */ true)
                  && isSubtypeOfOrEqualTo(member.substitute(context), otherType))
              || member.isLowerBound(otherType, context))
          && upperBoundIsAboveLowerBound(context)
          && lowerBoundCanBeSubtypeOf(otherType, context)) {
        return true;
      }
    }
    ParameterBound lowerBound = getLowerTypeBound().substitute(context);
    if (!(lowerBound instanceof ReferenceBound)) {
      return false;
    }
    ReferenceType lowerBoundType = ((ReferenceBound) lowerBound).getBoundType();
    // A generic type, such as Comparable<T>, or the null type cannot instantiate this variable.
    // The bound comparison keeps the type variables of otherType fixed, so List<String> is not a
    // subtype of List<E>.
    return !lowerBoundType.isGeneric()
        && !lowerBoundType.equals(JavaTypes.NULL_TYPE)
        && new EagerReferenceBound(lowerBoundType).isLowerBound(otherType, context)
        && canBeInstantiatedBy(lowerBoundType, context);
  }

  /**
   * Returns true unless the lower bound of this variable is a type, not a type variable, that
   * cannot be a subtype of the given type, when the other type variables are instantiated as by the
   * given substitution. Every instantiation of this variable is a supertype of its lower bound, so
   * no instantiation is a subtype of {@code otherType} unless the lower bound can be. For example,
   * a capture variable with lower bound {@code List<String>} and upper bound {@code List<X>}, for
   * an unknown {@code X}, cannot be a subtype of {@code List<Integer>}, though its upper bound can
   * be, by choosing {@code Integer} for {@code X}.
   *
   * @param otherType a type, not a variable
   * @param context a substitution for other type variables
   * @return false if the lower bound of this variable is a type that cannot be a subtype of {@code
   *     otherType}
   */
  private boolean lowerBoundCanBeSubtypeOf(ReferenceType otherType, Substitution context) {
    ParameterBound lowerBound = substitutedLowerBound(context);
    if (!(lowerBound instanceof ReferenceBound)) {
      return true;
    }
    ReferenceType lowerType = ((ReferenceBound) lowerBound).getBoundType();
    if (lowerType.isVariable() || lowerType instanceof NullReferenceType) {
      return true;
    }
    // The context has already been applied to the lower bound.  As in variableBoundAllows, map the
    // type variables that occur in it to themselves, so that isLowerBound does not apply the
    // context again:  for [T := U, U := String], the lower bound ArrayList<T> is ArrayList<U>, not
    // ArrayList<String>.
    return new EagerReferenceBound(lowerType)
        .isLowerBound(otherType, context.withIdentityFor(variablesOutsideBounds(lowerBound)));
  }

  /**
   * Returns true unless the lower bound of this variable is a type, not a type variable, that is
   * not a subtype of the upper bound of this variable, when the other type variables are
   * instantiated as by the given substitution. If the lower bound is not a subtype of the upper
   * bound, then the upper bound cannot instantiate this variable. For example, a capture variable
   * with lower bound {@code String} and upper bound {@code K} cannot be instantiated by {@code K}
   * if {@code K} is {@code Integer}.
   *
   * @param context a substitution for other type variables
   * @return false if the lower bound of this variable is a type that is not within its upper bound
   */
  private boolean upperBoundIsAboveLowerBound(Substitution context) {
    ParameterBound lowerBound = substitutedLowerBound(context);
    if (!(lowerBound instanceof ReferenceBound)) {
      return true;
    }
    ReferenceType lowerType = ((ReferenceBound) lowerBound).getBoundType();
    if (lowerType.isVariable() || lowerType instanceof NullReferenceType) {
      return true;
    }
    return getUpperTypeBound().isUpperBound(lowerType, context);
  }

  /**
   * Returns true if some instantiation of this type variable can be a supertype of the given type,
   * when the other type variables are instantiated as by the given substitution. The instantiations
   * that this considers are the lower bound of this variable, which is a supertype of every subtype
   * of it, if it is within the upper bound of this variable; {@code otherType} itself; each type in
   * the upper bound of this variable, with the substitution applied, that is a supertype of {@code
   * otherType} and has no type variables, such as {@code Tag<?>} for {@code Tag<Integer>}; and each
   * of the strict supertypes of {@code otherType} that {@link #strictSupertypes(ReferenceType)}
   * returns, such as {@code Object}. For example, for {@code <S extends Comparable<S>, U extends
   * S>}, if class {@code Sub} extends {@code Base}, which implements {@code Comparable<Base>}, then
   * {@code S} can be a supertype of {@code Sub}, with {@code Base} for {@code S}; and for {@code <T
   * extends Comparable<T>, V extends T>}, {@code java.sql.Date} can instantiate {@code V}, because
   * {@code java.util.Date} can instantiate {@code T}. The instantiations also include the
   * supertypes of {@code otherType} that its supertypes imply for this variable, as determined by
   * {@link #upperBoundWitnesses(ReferenceType)}. For example, for {@code <K extends Comparable<K>,
   * V extends K>}, if {@code Carrier<X>} extends {@code Comparable<Carrier<? extends
   * CharSequence>>}, then a class that implements {@code Carrier<String>} can instantiate {@code
   * V}, because {@code Carrier<? extends CharSequence>} can instantiate {@code K}. Each
   * instantiation other than the lower bound is checked as by {@link
   * #canBeInstantiatedBy(ReferenceType, Substitution)}. The result can be false if only a supertype
   * of {@code otherType} that is not among these, such as an intersection type, can instantiate
   * this variable.
   *
   * @param otherType a type, not a variable
   * @param context a substitution for other type variables
   * @return true if some instantiation of this variable can be a supertype of {@code otherType}
   */
  boolean canBeSupertypeOf(ReferenceType otherType, Substitution context) {
    // Checking the lower bound can check the same question again, if the lower bound is a type
    // variable that leads back to this one.  Such an inner check gives no evidence that this
    // variable can be a supertype of otherType, so it is false; the outer check tries the other
    // possibilities.
    for (InstantiationCheck check : supertypeChecks) {
      if (check.isSameCheck(this, otherType, context)) {
        return false;
      }
    }
    supertypeChecks.add(new InstantiationCheck(this, otherType, context));
    boolean lowerBoundAllows;
    try {
      lowerBoundAllows = getLowerTypeBound().isUpperBound(otherType, context);
    } finally {
      supertypeChecks.remove(supertypeChecks.size() - 1);
    }
    if ((lowerBoundAllows && lowerBoundCanInstantiate(context))
        || canBeInstantiatedBy(otherType, context)) {
      return true;
    }
    // A type in the upper bound of this variable can be a supertype of otherType that is not a
    // declared supertype, as Tag<?> is of Tag<Integer>, and Tag<? extends CharSequence> is of a
    // class that implements Tag<StringBuilder>.
    for (ReferenceType boundType : getUpperBoundTypes(getUpperTypeBound())) {
      ReferenceType witness = boundType.substitute(context);
      if (!witness.isVariable()
          && !witness.isGeneric(/* ignoreWildcards= */ true)
          && (otherType instanceof ClassOrInterfaceType
              ? isSupertypeOrEqual(witness, (ClassOrInterfaceType) otherType)
              : otherType.isSubtypeOfOrEqualTo(witness))
          && canBeInstantiatedBy(witness, context)) {
        return true;
      }
    }
    for (ReferenceType supertype : strictSupertypes(otherType)) {
      if (canBeInstantiatedBy(supertype, context)) {
        return true;
      }
    }
    for (ReferenceType witness : upperBoundWitnesses(otherType)) {
      if (canBeInstantiatedBy(witness, context)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the supertypes of the given type that its supertypes imply for this variable. For each
   * member of the upper bound of this variable that is a parameterized type, such as {@code
   * Comparable<K>} for {@code K extends Comparable<K>}, the result contains each type argument of
   * the supertype of {@code otherType} with the same generic class, such as {@code Carrier<?
   * extends CharSequence>} in {@code Comparable<Carrier<? extends CharSequence>>}, whose
   * corresponding type argument in the member is this variable, if that type argument is a
   * supertype of {@code otherType}.
   *
   * @param otherType a type, not a variable
   * @return the type arguments of the supertypes of {@code otherType} that correspond to this
   *     variable in its upper bound and that are supertypes of {@code otherType}
   */
  private List<ReferenceType> upperBoundWitnesses(ReferenceType otherType) {
    List<ReferenceType> result = new ArrayList<>();
    if (!(otherType instanceof ClassOrInterfaceType)) {
      return result;
    }
    // The supertypes of a GenericClassType are erased, so use the declared ones.
    ClassOrInterfaceType source =
        otherType instanceof GenericClassType
            ? ((GenericClassType) otherType).toInstantiatedType()
            : (ClassOrInterfaceType) otherType;
    for (ReferenceType boundType : getUpperBoundTypes(getUpperTypeBound())) {
      if (!(boundType instanceof InstantiatedType)) {
        continue;
      }
      InstantiatedType pattern = (InstantiatedType) boundType;
      InstantiatedType supertype = source.getMatchingSupertype(pattern.getGenericClassType());
      if (supertype == null) {
        continue;
      }
      List<TypeArgument> patternArguments = pattern.getTypeArguments();
      List<TypeArgument> arguments = supertype.getTypeArguments();
      for (int i = 0; i < patternArguments.size(); i++) {
        TypeArgument patternArgument = patternArguments.get(i);
        TypeArgument argument = arguments.get(i);
        if (patternArgument instanceof ReferenceArgument
            && equals(((ReferenceArgument) patternArgument).getReferenceType())
            && argument instanceof ReferenceArgument) {
          ReferenceType witness = ((ReferenceArgument) argument).getReferenceType();
          if (!result.contains(witness) && isSupertypeOrEqual(witness, source)) {
            result.add(witness);
          }
        }
      }
    }
    return result;
  }

  /**
   * Returns true if the first type is a supertype of, or equal to, the second type. The type
   * arguments of a parameterized supertype are compared by containment, so {@code Carrier<? extends
   * CharSequence>} is a supertype of a class that implements {@code Carrier<String>}.
   *
   * @param supertype a possible supertype of {@code type}
   * @param type a class or interface type
   * @return true if {@code supertype} is a supertype of, or equal to, {@code type}
   */
  private static boolean isSupertypeOrEqual(ReferenceType supertype, ClassOrInterfaceType type) {
    if (type.isSubtypeOfOrEqualTo(supertype)) {
      return true;
    }
    // For a type that is not an InstantiatedType, ClassOrInterfaceType.isSubtypeOfOrEqualTo
    // compares a parameterized supertype by equality, not by containment of its type arguments.
    // InstantiatedType.isSubtypeOfOrEqualTo compares by containment.
    if (supertype instanceof InstantiatedType) {
      InstantiatedType matching =
          type.getMatchingSupertype(((InstantiatedType) supertype).getGenericClassType());
      return matching != null && matching.isSubtypeOfOrEqualTo(supertype);
    }
    return false;
  }

  /**
   * Returns true unless the lower bound of this variable is a type, not a type variable, that
   * cannot instantiate this variable when the other type variables are instantiated as by the given
   * substitution. For example, a capture variable with lower bound {@code String} and upper bound
   * {@code K} cannot be instantiated by {@code String} if {@code K} is {@code Integer}, so no type
   * can instantiate it.
   *
   * @param context a substitution for other type variables
   * @return false if the lower bound of this variable is a type that cannot instantiate it
   */
  private boolean lowerBoundCanInstantiate(Substitution context) {
    ParameterBound lowerBound = substitutedLowerBound(context);
    if (!(lowerBound instanceof ReferenceBound)) {
      return true;
    }
    ReferenceType lowerType = ((ReferenceBound) lowerBound).getBoundType();
    if (lowerType.isVariable() || lowerType instanceof NullReferenceType) {
      return true;
    }
    return canBeInstantiatedBy(lowerType, context);
  }

  /**
   * Returns the lower bound of this variable, with the given substitution applied, as a {@link
   * ReferenceBound} if the bound has a type. Substituting materializes a lazy lower bound that has
   * a type, such as the non-generic member class {@code Outer<String>.Inner}. A lazy lower bound
   * that {@code context} does not change, such as {@code List<T>} for a substitution that does not
   * map {@code T}, is converted to a {@link ReferenceBound} too, so that a caller checks it.
   *
   * @param context a substitution for other type variables
   * @return the lower bound of this variable, with {@code context} applied, as a {@link
   *     ReferenceBound} if it has an equivalent one
   */
  private ParameterBound substitutedLowerBound(Substitution context) {
    ParameterBound lowerBound = getLowerTypeBound().substitute(context);
    if (lowerBound instanceof LazyParameterBound) {
      ReferenceBound converted = ((LazyParameterBound) lowerBound).toReferenceBound();
      if (converted != null) {
        return converted;
      }
    }
    return lowerBound;
  }

  /**
   * Returns strict supertypes of the given type, including {@code Object}, for {@link
   * #canBeSupertypeOf(ReferenceType, Substitution)}:
   *
   * <ul>
   *   <li>For a class or interface type, its strict supertypes, as computed by {@link
   *       ClassOrInterfaceType#getSupertypesStrict()}, and {@code Object}, which that method omits
   *       for an interface. For the type and each of those supertypes that is a parameterized type
   *       {@code C<T1, ..., Tn>}, also {@code C<?, ..., ?>}. Other wildcard-widened types, such as
   *       {@code C<? extends T1>}, are omitted.
   *   <li>For an array type {@code C[]}, {@code Object}, {@code Cloneable}, {@code Serializable};
   *       if {@code C} is a reference type other than {@code Object}, {@code Object[]}; and, if
   *       {@code C} is a reference type, {@code S[]} for each strict supertype {@code S} of {@code
   *       C} that this method returns. For example, the result for {@code String[]} includes {@code
   *       Object[]} and {@code CharSequence[]}, and the result for {@code U[]}, for {@code U
   *       extends Number}, includes {@code Number[]} and {@code Object[]}.
   *   <li>For a type variable, the types in its upper bound and their strict supertypes, and {@code
   *       Object}.
   *   <li>For any other type, {@code Object}.
   * </ul>
   *
   * <p>A supertype of a class or interface type that mentions a type variable that the class or
   * interface type does not is omitted. The supertypes of a GenericClassType are computed as
   * declared, as {@code Parent<String>} for {@code Child<X> extends Parent<String>}, so they
   * mention only its type variables, but this guards against any supertype that does not preserve
   * the relationship between the type parameters. A supertype that mentions only the type variables
   * of the type, such as {@code List<E>} for {@code ArrayList<E>}, is a supertype of the type. For
   * a class or interface type with a wildcard argument, the supertypes are those of its capture
   * conversion, so the supertypes that mention a capture variable are omitted; but the widening
   * {@code C<?, ..., ?>} of such a supertype {@code C<CAP>} is included.
   *
   * @param type a reference type
   * @return strict supertypes of {@code type}
   */
  /*package*/ static Set<ReferenceType> strictSupertypes(ReferenceType type) {
    Set<ReferenceType> result = new LinkedHashSet<>();
    if (type instanceof ClassOrInterfaceType) {
      List<TypeVariable> typeParameters = type.getTypeParameters();
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      // The type to widen to C<?, ..., ?>.  For a GenericClassType, it is the equivalent
      // InstantiatedType, since addWildcardWidening widens only an InstantiatedType.  For a type
      // with a wildcard argument, it is the type itself, whose enclosing type has no capture
      // variable.
      ClassOrInterfaceType typeToWiden = classType;
      if (classType instanceof GenericClassType) {
        // The supertypes of a GenericClassType are those of its raw class, as in Parent<P> for
        // `Child<X> extends Parent<String>`.  The supertypes of the equivalent InstantiatedType,
        // whose type arguments are the class's own type parameters, are as declared, as in
        // Parent<String>.
        InstantiatedType instantiated = ((GenericClassType) classType).toInstantiatedType();
        classType = instantiated;
        typeToWiden = instantiated;
      } else if (classType.hasWildcardArgument()) {
        // As in Subtyping, compute the supertypes from the capture conversion.  Substituting a
        // wildcard into a supertype can create an invalid type:  for `class C<T> implements
        // Box<T[]>`, the supertype of C<?> would be an array of a wildcard.  A supertype that
        // mentions a capture variable is not a supertype of `type` itself; the test below skips it.
        classType = classType.applyCaptureConversion();
      }
      addWildcardWidening(typeToWiden, typeParameters, result);
      for (ClassOrInterfaceType supertype : classType.getSupertypesStrict()) {
        if (typeParameters.containsAll(supertype.getTypeParameters())) {
          result.add(supertype);
        }
        // A supertype that mentions a capture variable, such as Parent<CAP> for Child<?>, is
        // omitted, but its widening Parent<?> is a supertype.
        addWildcardWidening(supertype, typeParameters, result);
      }
    } else if (type instanceof ArrayType) {
      result.add(JavaTypes.OBJECT_TYPE);
      result.add(JavaTypes.CLONEABLE_TYPE);
      result.add(JavaTypes.SERIALIZABLE_TYPE);
      Type componentType = ((ArrayType) type).getComponentType();
      if (componentType.isReferenceType() && !componentType.isObject()) {
        // Object[] is a supertype even if the component type is a type variable or an interface.
        ArrayType objectArray = ArrayType.ofComponentType(JavaTypes.OBJECT_TYPE);
        result.add(objectArray);
        // Arrays are covariant:  S[] is a subtype of T[] if S is a subtype of T.
        for (ReferenceType componentSupertype : strictSupertypes((ReferenceType) componentType)) {
          result.add(ArrayType.ofComponentType(componentSupertype));
        }
      }
    } else if (type instanceof TypeVariable) {
      ParameterBound upperBound = ((TypeVariable) type).getUpperTypeBound();
      for (ReferenceType boundType : getUpperBoundTypes(upperBound)) {
        result.add(boundType);
        result.addAll(strictSupertypes(boundType));
      }
    }
    result.add(JavaTypes.OBJECT_TYPE);
    result.remove(type);
    return result;
  }

  /**
   * If the given type is a parameterized type {@code C<T1, ..., Tn>} whose type arguments are not
   * all {@code ?}, adds {@code C<?, ..., ?>}, which is a supertype of it, to the given set. For
   * example, for {@code C<X> implements Comparable<C<?>>}, {@code C<?>} is a supertype of {@code
   * C<String>} that is comparable to itself, though {@code C<String>} is not.
   *
   * <p>Does not add the widened type if it mentions a type variable that is not in {@code
   * allowedVariables}, as its enclosing type can.
   *
   * @param type a reference type
   * @param allowedVariables the type variables that the widened type may mention
   * @param result the set to which to add the widened type; side-effected
   */
  /*package-private*/ static void addWildcardWidening(
      ReferenceType type, List<TypeVariable> allowedVariables, Set<ReferenceType> result) {
    InstantiatedType widened = wildcardWidening(type);
    if (widened != null && allowedVariables.containsAll(widened.getTypeParameters())) {
      result.add(widened);
    }
  }

  /**
   * If the given type is a parameterized type {@code C<T1, ..., Tn>} whose type arguments are not
   * all {@code ?}, returns {@code C<?, ..., ?>}, which is a supertype of it, with the same
   * enclosing type. Otherwise, returns null.
   *
   * @param type a reference type
   * @return {@code C<?, ..., ?>} if {@code type} is a parameterized type {@code C<T1, ..., Tn>}
   *     whose type arguments are not all {@code ?}, or null
   */
  /*package*/ static @Nullable InstantiatedType wildcardWidening(ReferenceType type) {
    if (!(type instanceof InstantiatedType)) {
      return null;
    }
    InstantiatedType instantiatedType = (InstantiatedType) type;
    List<TypeArgument> wildcards = new ArrayList<>();
    boolean changed = false;
    for (TypeArgument argument : instantiatedType.getTypeArguments()) {
      if (!isUnboundedWildcard(argument)) {
        changed = true;
      }
      wildcards.add(
          new WildcardArgument(
              new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true)));
    }
    if (!changed) {
      return null;
    }
    InstantiatedType widened =
        new InstantiatedType(instantiatedType.getGenericClassType(), wildcards);
    if (instantiatedType.isMemberClass()) {
      widened.setEnclosingType(instantiatedType.enclosingType);
    }
    return widened;
  }

  /**
   * Returns true if the given type argument is the unbounded wildcard {@code ?}.
   *
   * @param argument a type argument
   * @return true if {@code argument} is {@code ?}
   */
  private static boolean isUnboundedWildcard(TypeArgument argument) {
    if (!(argument instanceof WildcardArgument)) {
      return false;
    }
    WildcardArgument wildcard = (WildcardArgument) argument;
    if (!wildcard.hasUpperBound()) {
      return false;
    }
    ReferenceType boundType = ReferenceBound.asReferenceType(wildcard.getTypeBound());
    return boundType != null && boundType.isObject();
  }

  /**
   * Returns the types in the given upper bound of a type variable: the type of a {@link
   * ReferenceBound}, the equivalent type of a {@link LazyParameterBound}, or the types of the
   * members of an {@link IntersectionTypeBound}.
   *
   * @param upperBound an upper bound of a type variable
   * @return the types in {@code upperBound}
   */
  private static List<ReferenceType> getUpperBoundTypes(ParameterBound upperBound) {
    List<ReferenceType> result = new ArrayList<>();
    if (upperBound instanceof LazyParameterBound) {
      ReferenceBound converted = ((LazyParameterBound) upperBound).toReferenceBound();
      if (converted != null) {
        result.add(converted.getBoundType());
      }
    } else if (upperBound instanceof ReferenceBound) {
      result.add(((ReferenceBound) upperBound).getBoundType());
    } else if (upperBound instanceof IntersectionTypeBound) {
      for (ParameterBound member : ((IntersectionTypeBound) upperBound).getBounds()) {
        result.addAll(getUpperBoundTypes(member));
      }
    }
    return result;
  }

  /**
   * Returns true if this type variable and the given one are the same type variable with identical
   * bounds. Unlike {@link #equals(Object)}, which treats copies of a type variable as equal even if
   * their bounds differ, this compares the bounds, including the bounds of the type variables in
   * them. This applies to capture variables too, whose bounds can refer to the capture variable
   * itself; a comparison that recurs to the same pair of type variables is assumed to succeed.
   *
   * @param other a type variable
   * @return true if {@code other} is this type variable with identical bounds
   */
  @SuppressWarnings("ReferenceEquality") // fast path; pairs are compared by identity
  boolean isIdenticalTo(TypeVariable other) {
    if (this == other) {
      return true;
    }
    if (!this.equals(other)) {
      return false;
    }
    // The bounds of a type variable, such as a capture variable, can refer to the type variable
    // itself, so the comparison of the bounds can compare the same pair of type variables again.
    // As for a recursive bound in canBeInstantiatedBy, assume that the inner comparison succeeds:
    // any difference is found by the comparison of the other parts of the bounds.
    for (TypeVariable[] pair : identityChecks) {
      if (pair[0] == this && pair[1] == other) {
        return true;
      }
    }
    identityChecks.add(new TypeVariable[] {this, other});
    try {
      return areIdentical(getLowerTypeBound(), other.getLowerTypeBound())
          && areIdentical(getUpperTypeBound(), other.getUpperTypeBound());
    } finally {
      identityChecks.remove(identityChecks.size() - 1);
    }
  }

  /**
   * Returns true if the given types are equal and the type variables in them are identical, as
   * determined by {@link #isIdenticalTo(TypeVariable)}. The types are compared structurally, so
   * that the type variables at corresponding positions are compared: for {@code Pair<Y, Y>} and
   * {@code Pair<Y, Y'>}, where {@code Y'} is a copy of {@code Y} with another bound, the result is
   * false. The enclosing types of member classes are compared too.
   *
   * <p>This compares the types structurally, occurrence by occurrence. Comparing the lists returned
   * by {@link ReferenceType#getTypeParameters()} would not suffice: those lists contain only one of
   * several copies of a type variable, because the copies are equal. So, for copies {@code XS} and
   * {@code XI} of a type variable {@code X} with other bounds, they would not distinguish {@code
   * Map<X, XS>} from {@code Map<X, XI>}.
   *
   * <p>Class, interface, array, and wildcard types are compared structurally rather than first by
   * {@link Object#equals(Object)}, so that a wildcard bound that is a {@link LazyParameterBound} is
   * identical to the {@link ReferenceBound} that it converts to, as {@link
   * #areIdentical(ParameterBound, ParameterBound)} determines. {@code equals} distinguishes the two
   * representations of a wildcard bound, as in {@code List<? extends Comparable<T>>}, or as in
   * {@code List<? extends Outer<String>.Inner>} before and after a substitution.
   *
   * <p>The generic form of a class can be a {@link GenericClassType} or an equivalent {@link
   * InstantiatedType}, and a generic-form enclosing type can be present or omitted; see {@link
   * ClassOrInterfaceType#isGenericForm()}. Such equivalent representations are identical if the
   * type variables in them are.
   *
   * @param type1 a type
   * @param type2 a type
   * @return true if the types are equal and the type variables in them are identical
   */
  @SuppressWarnings("ReferenceEquality") // fast path for the same object
  static boolean areIdentical(ReferenceType type1, ReferenceType type2) {
    if (type1 == type2) {
      return true;
    }
    if (type1 instanceof TypeVariable && type2 instanceof TypeVariable) {
      return ((TypeVariable) type1).isIdenticalTo((TypeVariable) type2);
    }
    if (type1 instanceof ArrayType && type2 instanceof ArrayType) {
      Type component1 = ((ArrayType) type1).getComponentType();
      Type component2 = ((ArrayType) type2).getComponentType();
      if (component1.isReferenceType() && component2.isReferenceType()) {
        return areIdentical((ReferenceType) component1, (ReferenceType) component2);
      }
      return component1.equals(component2);
    }
    if (type1 instanceof ClassOrInterfaceType && type2 instanceof ClassOrInterfaceType) {
      return areIdentical((ClassOrInterfaceType) type1, (ClassOrInterfaceType) type2);
    }
    if (type1 instanceof WildcardType && type2 instanceof WildcardType) {
      WildcardType wildcard1 = (WildcardType) type1;
      WildcardType wildcard2 = (WildcardType) type2;
      return wildcard1.hasUpperBound() == wildcard2.hasUpperBound()
          && areIdentical(wildcard1.getLowerTypeBound(), wildcard2.getLowerTypeBound())
          && areIdentical(wildcard1.getUpperTypeBound(), wildcard2.getUpperTypeBound());
    }
    return type1.equals(type2)
        && areIdentical(type1.getTypeParameters(), type2.getTypeParameters());
  }

  /**
   * Returns true if the given lists of types have the same length and their corresponding elements
   * are identical, as determined by {@link #areIdentical(ReferenceType, ReferenceType)} for
   * reference types and by {@link Object#equals(Object)} for other types. Unlike {@link
   * List#equals(Object)}, this distinguishes copies of a type variable with other bounds.
   *
   * @param types1 a list of types
   * @param types2 a list of types
   * @return true if the lists have identical elements
   */
  public static boolean areIdenticalTypes(List<Type> types1, List<Type> types2) {
    if (types1.size() != types2.size()) {
      return false;
    }
    for (int i = 0; i < types1.size(); i++) {
      Type type1 = types1.get(i);
      Type type2 = types2.get(i);
      if (type1.isReferenceType() && type2.isReferenceType()) {
        if (!areIdentical((ReferenceType) type1, (ReferenceType) type2)) {
          return false;
        }
      } else if (!type1.equals(type2)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns the enclosing type of the given type that {@link #areIdentical(ReferenceType,
   * ReferenceType)} compares, or null if there is none. An enclosing type of an {@link
   * InstantiatedType} that is the generic form of its class, as {@code NonGenericOuter} for {@code
   * NonGenericOuter.Inner<Integer>}, does not distinguish the type, so the result is null for it.
   * The enclosing type must then also be structurally identical to the declaration of its class, as
   * determined by {@link #isIdenticalToDeclaration}. An enclosing type can be equal to the generic
   * form of its class but contain a copy of a type parameter with other bounds, as {@code Outer<K,
   * T extends List<String>>} for {@code Outer<K, T extends List<K>>}; such an enclosing type
   * distinguishes the type.
   *
   * @param type a class or interface type
   * @return the enclosing type of {@code type} that distinguishes it, or null
   */
  private static @Nullable ClassOrInterfaceType getComparedEnclosingType(
      ClassOrInterfaceType type) {
    if (!type.isMemberClass()) {
      return null;
    }
    ClassOrInterfaceType enclosingType = type.enclosingType;
    if (type instanceof InstantiatedType
        && enclosingType.isGenericForm()
        && isIdenticalToDeclaration(enclosingType)) {
      return null;
    }
    return enclosingType;
  }

  /**
   * Returns true if the type arguments of the given type, and of its enclosing types, are identical
   * to those of the declaration of its class, as determined by {@link #areIdentical(TypeArgument,
   * TypeArgument)}.
   *
   * @param type a class or interface type that is the generic form of its class
   * @return true if the type arguments of {@code type} and its enclosing types are identical to the
   *     type parameters of their classes
   */
  private static boolean isIdenticalToDeclaration(ClassOrInterfaceType type) {
    List<TypeArgument> arguments = type.getTypeArguments();
    List<TypeArgument> declaredArguments =
        ClassOrInterfaceType.forClass(type.getRuntimeClass()).getTypeArguments();
    if (arguments.size() != declaredArguments.size()) {
      return false;
    }
    for (int i = 0; i < arguments.size(); i++) {
      if (!areIdentical(arguments.get(i), declaredArguments.get(i))) {
        return false;
      }
    }
    return !type.isMemberClass() || isIdenticalToDeclaration(type.enclosingType);
  }

  /**
   * Returns true if the given class or interface types are equal and the type variables in them are
   * identical, as determined by {@link #isIdenticalTo(TypeVariable)}.
   *
   * <p>The generic form of a class can be represented by a {@link GenericClassType} or by an {@link
   * InstantiatedType} whose type arguments are the class's own type parameters. For example, {@link
   * ClassOrInterfaceType#forClass} returns {@code Outer<T>} as a {@link GenericClassType}, but
   * {@link GenericClassType#instantiate} returns it as an {@link InstantiatedType}. {@code equals}
   * distinguishes these representations, so this method compares a {@link GenericClassType} as an
   * {@link InstantiatedType}. ({@link ClassOrInterfaceType#setEnclosingType} calls this method to
   * represent each generic-form enclosing type as a {@link GenericClassType}.) This method compares
   * the enclosing types of member classes with this method rather than with {@code equals}, so that
   * it compares the bounds of the type variables in them: copies of a type variable with other
   * bounds are not identical.
   *
   * @param type1 a class or interface type
   * @param type2 a class or interface type
   * @return true if the types are equal and the type variables in them are identical
   */
  private static boolean areIdentical(ClassOrInterfaceType type1, ClassOrInterfaceType type2) {
    ClassOrInterfaceType classType1 =
        type1 instanceof GenericClassType ? ((GenericClassType) type1).toInstantiatedType() : type1;
    ClassOrInterfaceType classType2 =
        type2 instanceof GenericClassType ? ((GenericClassType) type2).toInstantiatedType() : type2;
    // For example, raw Outer and Outer<T> are not identical.
    if (classType1.getClass() != classType2.getClass()
        || !classType1.getRuntimeClass().equals(classType2.getRuntimeClass())) {
      return false;
    }
    // InstantiatedType.equals does not compare enclosing types.
    ClassOrInterfaceType enclosing1 = getComparedEnclosingType(classType1);
    ClassOrInterfaceType enclosing2 = getComparedEnclosingType(classType2);
    if (enclosing1 == null || enclosing2 == null) {
      if (enclosing1 != null || enclosing2 != null) {
        return false;
      }
    } else if (!areIdentical(enclosing1, enclosing2)) {
      return false;
    }
    List<TypeArgument> arguments1 = classType1.getTypeArguments();
    List<TypeArgument> arguments2 = classType2.getTypeArguments();
    if (arguments1.size() != arguments2.size()) {
      return false;
    }
    for (int i = 0; i < arguments1.size(); i++) {
      if (!areIdentical(arguments1.get(i), arguments2.get(i))) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if the given type arguments are equal and the type variables in them are
   * identical, as determined by {@link #areIdentical(ReferenceType, ReferenceType)}.
   *
   * @param argument1 a type argument
   * @param argument2 a type argument
   * @return true if the type arguments are equal and the type variables in them are identical
   */
  /*package*/ static boolean areIdentical(TypeArgument argument1, TypeArgument argument2) {
    if (argument1 instanceof ReferenceArgument && argument2 instanceof ReferenceArgument) {
      return areIdentical(
          ((ReferenceArgument) argument1).getReferenceType(),
          ((ReferenceArgument) argument2).getReferenceType());
    }
    if (argument1 instanceof WildcardArgument && argument2 instanceof WildcardArgument) {
      WildcardArgument wildcard1 = (WildcardArgument) argument1;
      WildcardArgument wildcard2 = (WildcardArgument) argument2;
      return wildcard1.hasUpperBound() == wildcard2.hasUpperBound()
          && areIdentical(wildcard1.getTypeBound(), wildcard2.getTypeBound());
    }
    return argument1.equals(argument2);
  }

  /**
   * Returns true if the given bounds represent the same type and the type variables in them are
   * identical, as determined by {@link #isIdenticalTo(TypeVariable)}.
   *
   * @param bound1 a bound
   * @param bound2 a bound
   * @return true if the bounds represent the same type and the type variables in them are identical
   */
  @SuppressWarnings("ReferenceEquality") // fast path for the same object
  static boolean areIdentical(ParameterBound bound1, ParameterBound bound2) {
    if (bound1 == bound2) {
      return true;
    }
    if (bound1 instanceof LazyParameterBound && bound2 instanceof LazyParameterBound) {
      // The type variables in each are created from the same reflection type.
      return bound1.equals(bound2);
    }
    if (bound1 instanceof LazyParameterBound) {
      ParameterBound converted = ((LazyParameterBound) bound1).toReferenceBound();
      return converted != null && areIdentical(converted, bound2);
    }
    if (bound2 instanceof LazyParameterBound) {
      ParameterBound converted = ((LazyParameterBound) bound2).toReferenceBound();
      return converted != null && areIdentical(bound1, converted);
    }
    // As in areIdentical(ReferenceType, ReferenceType), compare the bounds structurally, rather
    // than comparing their getTypeParameters(), which contain only one of several copies of a type
    // variable.  Do not first compare the bounds with equals():  a wildcard bound nested in the
    // bound type can be a LazyParameterBound in one and the equivalent ReferenceBound in the other,
    // and equals() distinguishes representations of the generic form of a class that
    // areIdentical(ClassOrInterfaceType, ClassOrInterfaceType) treats as the same.  The members of
    // intersection bounds are compared by this method, so that a lazy member can be identical to an
    // eager one.
    if (bound1 instanceof ReferenceBound && bound2 instanceof ReferenceBound) {
      return areIdentical(
          ((ReferenceBound) bound1).getBoundType(), ((ReferenceBound) bound2).getBoundType());
    }
    if (bound1 instanceof IntersectionTypeBound && bound2 instanceof IntersectionTypeBound) {
      List<ParameterBound> members1 = ((IntersectionTypeBound) bound1).getBounds();
      List<ParameterBound> members2 = ((IntersectionTypeBound) bound2).getBounds();
      if (members1.size() != members2.size()) {
        return false;
      }
      for (int i = 0; i < members1.size(); i++) {
        if (!areIdentical(members1.get(i), members2.get(i))) {
          return false;
        }
      }
      return true;
    }
    return bound1.equals(bound2)
        && areIdentical(bound1.getTypeParameters(), bound2.getTypeParameters());
  }

  /**
   * Returns true if the given lists have the same length and their corresponding elements are
   * identical, as determined by {@link #isIdenticalTo(TypeVariable)}.
   *
   * @param variables1 a list of type variables
   * @param variables2 a list of type variables
   * @return true if the lists have identical elements
   */
  private static boolean areIdentical(
      List<TypeVariable> variables1, List<TypeVariable> variables2) {
    if (variables1.size() != variables2.size()) {
      return false;
    }
    for (int i = 0; i < variables1.size(); i++) {
      if (!variables1.get(i).isIdenticalTo(variables2.get(i))) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns the type that the given substitution maps this type variable to, or null if the
   * substitution does not map this type variable or maps it to itself, as determined by {@link
   * Substitution#mapsToItself(TypeVariable)}.
   *
   * <p>When the substitution maps this type variable to itself, the substitution's key can be a
   * copy of this type variable with other bounds. Returning null keeps this copy and its bounds,
   * rather than the substitution's copy. When the substitution maps this type variable to a copy of
   * it with other bounds, the result is that copy.
   *
   * @param substitution a substitution
   * @return the type that {@code substitution} maps this type variable to, or null if {@code
   *     substitution} does not map this type variable or maps it to itself
   */
  /*package*/ @Nullable ReferenceType getSubstitutedType(Substitution substitution) {
    ReferenceType type = substitution.get(this);
    if (type != null && substitution.mapsToItself(this)) {
      return null;
    }
    return type;
  }

  /**
   * Returns the type parameters in this type: this variable, followed by the type variables in its
   * bounds.
   *
   * <p>This variable comes first so that it, rather than a copy of it with other bounds that occurs
   * in its bounds, represents it in the result. Copies of a type variable are equal, so the result
   * contains only one of them.
   *
   * @return this variable and the type variables in its bounds
   */
  @Override
  public List<TypeVariable> getTypeParameters() {
    Set<TypeVariable> parameters = new LinkedHashSet<>();
    parameters.add(this);
    parameters.addAll(super.getTypeParameters());
    return new ArrayList<>(parameters);
  }

  /**
   * Returns a copy of this type variable, but with the given bounds. An implementation may ignore
   * {@code lowerBound} if its kind of type variable has a fixed lower bound.
   *
   * @param lowerBound the lower bound for the new type variable
   * @param upperBound the upper bound for the new type variable
   * @return a copy of this type variable with the given bounds
   */
  public abstract TypeVariable createCopyWithBounds(
      ParameterBound lowerBound, ParameterBound upperBound);

  @Override
  public Type getRawtype() {
    return JavaTypes.OBJECT_TYPE;
  }

  @Override
  public String toString() {
    ParameterBound lowerBound = getLowerTypeBound();
    ParameterBound upperBound = getUpperTypeBound();
    StringBuilder result = new StringBuilder(getSimpleName());
    if (!(lowerBound instanceof ReferenceBound
        && ((ReferenceBound) lowerBound).getBoundType() instanceof NullReferenceType)) {
      result.append(" super ").append(lowerBound);
    }
    if (!(upperBound instanceof ReferenceBound
        && ((ReferenceBound) upperBound).getBoundType().isObject())) {
      result.append(" extends ").append(upperBound);
    }
    return result.toString();
  }
}
