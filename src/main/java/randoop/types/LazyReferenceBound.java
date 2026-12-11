package randoop.types;

import java.util.Collections;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * A lazy representation of a type bound in which a type variable occurs. Similar in purpose to
 * {@link LazyParameterBound}, but this class uses {@link ReferenceType} as the bound instead of
 * {@code java.lang.reflect.Type}. Its methods that test bounds compare a type with the bound type
 * as an {@link EagerReferenceBound} would, except when the bound type is a type variable that the
 * substitution does not replace by another type.
 *
 * <p>Objects of this class are created by {@link
 * ReferenceBound#forTypeLazyIfGeneric(ReferenceType)} when the bound type contains a type variable.
 */
class LazyReferenceBound extends ReferenceBound {

  /**
   * Creates a bound for the given reference type.
   *
   * @param boundType the bound type
   */
  /*package*/ LazyReferenceBound(ReferenceType boundType) {
    super(boundType);
  }

  @Override
  public ReferenceBound substitute(Substitution substitution) {
    if (substitution.isEmpty()) {
      return this;
    }
    ReferenceType referenceType = getBoundType().substitute(substitution);
    if (Type.sameType(referenceType, getBoundType())) {
      return this;
    }
    return forTypeLazyIfGeneric(referenceType);
  }

  @Override
  public List<TypeVariable> getTypeParameters() {
    return getBoundType().getTypeParameters();
  }

  /**
   * {@inheritDoc}
   *
   * <p>The bound type can still contain type variables after the substitution is applied. It is
   * compared as an {@link EagerReferenceBound} would be, except as described in {@link
   * #getUnknownTypeVariable(Type, Substitution)}.
   */
  @Override
  public boolean isLowerBound(Type argType, Substitution substitution) {
    TypeVariable unknown = getUnknownTypeVariable(argType, substitution);
    if (unknown != null) {
      // The unknown type variable can be argType itself, or its upper bound.  canBeSubtypeOf
      // checks its bounds with the mappings of the substitution, because they can mention type
      // variables that the substitution instantiates.
      return unknown.canBeSubtypeOf((ReferenceType) argType, substitution);
    }
    if (argType.isReferenceType() && substitution.instantiatesTypeParameters()) {
      // The bound type can contain unknowns, such as U in Outer<U>.Inner, where U is a sibling of
      // a type parameter that the substitution instantiates.  The bound is a lower bound if some
      // choice for the unknowns makes it one:  for `U extends Number`, Outer<U>.Inner is a lower
      // bound of Outer<Integer>.Inner, but not of Outer<String>.Inner.
      Substitution completeSubstitution = substitution.extendWithIdentity(getTypeParameters());
      ReferenceType boundType = getBoundType().substitute(completeSubstitution);
      if (Subtyping.hasUnknown(boundType, completeSubstitution)) {
        return Subtyping.canBeSubtype(boundType, (ReferenceType) argType, completeSubstitution);
      }
    }
    return new EagerReferenceBound(getBoundType()).isLowerBound(argType, substitution);
  }

  @Override
  public boolean isSubtypeOfOrEqualTo(ParameterBound bound) {
    if (bound instanceof ReferenceBound) {
      return getBoundType().isSubtypeOfOrEqualTo(((ReferenceBound) bound).getBoundType());
    }
    assert false : "not handling LazyReferenceBound subtype of other bound type";
    return false;
  }

  /**
   * {@inheritDoc}
   *
   * <p>The bound type can still contain type variables after the substitution is applied. It is
   * compared as an {@link EagerReferenceBound} would be, except as described in {@link
   * #getUnknownTypeVariable(Type, Substitution)}. For an upper bound, the unknown type variable can
   * be {@code argType} or any of its supertypes.
   */
  @Override
  public boolean isUpperBound(Type argType, Substitution substitution) {
    TypeVariable unknown = getUnknownTypeVariable(argType, substitution);
    if (unknown != null) {
      // The unknown type variable can be argType itself, one of its supertypes, or its lower
      // bound.  canBeSupertypeOf checks its bounds with the mappings of the substitution, because
      // they can mention type variables that the substitution instantiates.
      return unknown.canBeSupertypeOf((ReferenceType) argType, substitution);
    }
    return new EagerReferenceBound(getBoundType()).isUpperBound(argType, substitution);
  }

  /**
   * Returns the bound type after the given substitution is applied, if the bound type is a type
   * variable, the substitution maps it to no type or to itself (as determined by {@link
   * Substitution#mapsToItself(TypeVariable)}), and {@code argType} is a reference type that is not
   * a type variable. Otherwise, returns null. A type variable that the substitution replaces the
   * bound type with stands for itself, as in {@link EagerReferenceBound}: for {@code K} mapped to
   * {@code U}, {@code String} is not known to be a subtype of {@code U}.
   *
   * <p>The substitution does not determine the type that the returned type variable will be. This
   * class treats {@code argType} as within this bound if the type variable can be instantiated by
   * {@code argType}, with the other type variables instantiated as by the substitution, because
   * instantiating the type variable by {@code argType} would put {@code argType} within this bound.
   * For an upper bound, it also treats {@code argType} as within this bound if a supertype of
   * {@code argType} can instantiate the type variable, or if {@code argType} is a subtype of the
   * lower bound of the type variable; see {@link TypeVariable#canBeSupertypeOf}. For a lower bound,
   * it also treats {@code argType} as within this bound if the upper bound of the type variable is
   * a subtype of {@code argType}; see {@link TypeVariable#canBeSubtypeOf}. For a lower bound,
   * {@link EagerReferenceBound} instead compares {@code argType} only with the upper bound of the
   * type variable, so the two classes can differ. For example, for a type variable {@code U extends
   * Number} as a lower bound, {@link EagerReferenceBound} does not accept {@code Integer}, because
   * {@code Number} is not a subtype of {@code Integer}, but this class does, because {@code U} can
   * be {@code Integer}.
   *
   * @param argType a type to compare with this bound
   * @param substitution a type substitution
   * @return the bound type after substitution, if it is a type variable as described above;
   *     otherwise null
   */
  private @Nullable TypeVariable getUnknownTypeVariable(Type argType, Substitution substitution) {
    if (!getBoundType().isVariable() || !argType.isReferenceType() || argType.isVariable()) {
      return null;
    }
    // A type variable that the substitution puts in place of the bound type, including a copy of
    // the bound type with other bounds, stands for itself, as in EagerReferenceBound.
    if (((TypeVariable) getBoundType()).getSubstitutedType(substitution) != null) {
      return null;
    }
    ReferenceType boundType = getBoundType().substitute(substitution);
    if (!boundType.isVariable()) {
      return null;
    }
    TypeVariable variable = (TypeVariable) boundType;
    // As in EagerReferenceBound, a type variable that is a type parameter of a declaration that the
    // substitution does not instantiate, such as a type parameter of an enclosing class, stands for
    // itself, if the substitution instantiates some type parameter.
    if (substitution.instantiatesTypeParameters()
        && !substitution
            .extendWithIdentity(Collections.singletonList(variable))
            .isUnknown(variable)) {
      return null;
    }
    return variable;
  }
}
