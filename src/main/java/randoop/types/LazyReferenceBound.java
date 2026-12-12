package randoop.types;

import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * A lazy representation of a type bound in which a type variable occurs. Similar in purpose to
 * {@link LazyParameterBound}, but this class uses {@link ReferenceType} as the bound instead of
 * {@code java.lang.reflect.Type}. Its methods that test bounds compare a type with the bound type
 * as an {@link EagerReferenceBound} would, except when the bound type is a type variable that the
 * substitution maps to no type or to a type variable.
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
   * be {@code argType} or any of its supertypes, if it is the type variable of this bound. If the
   * substitution replaced that type variable by another one, then {@code argType} is compared with
   * the replacement by {@link Subtyping#isSubtypeOrEqual(ReferenceType, ReferenceType,
   * Substitution)}, which chooses a type for the replacement only if the substitution makes it an
   * unknown (see {@link Substitution#isUnknown(ReferenceType)}).
   */
  @Override
  public boolean isUpperBound(Type argType, Substitution substitution) {
    if (argType.isVariable() && getBoundType().isVariable()) {
      // getUnknownTypeVariable returns null for a type-variable argType, but a replacement type
      // variable still stands for itself:  a type variable V extends Integer is not known to be a
      // subtype of a fixed replacement U extends Number.
      ReferenceType replacement = getBoundType().substitute(substitution);
      if (replacement.isVariable()
          && (!replacement.equals(getBoundType())
              || substitution.isFixed((TypeVariable) replacement))) {
        return Subtyping.isSubtypeOrEqual((ReferenceType) argType, replacement, substitution);
      }
    }
    TypeVariable unknown = getUnknownTypeVariable(argType, substitution);
    if (unknown != null) {
      if (!unknown.equals(getBoundType()) || substitution.isFixed(unknown)) {
        // The substitution replaced the type variable of this bound by another type variable,
        // such as a type parameter of another declaration.  As in
        // TypeVariable.variableBoundAllows, that type variable stands for itself, unless the
        // substitution makes it an unknown:  no supertype of argType is chosen for it.  A copy of
        // the type variable of this bound, with other bounds, is not such a replacement.
        // The type variable of this bound can itself be such a replacement, which the
        // substitution fixes:  LazyParameterBound instantiates the bound X, for the substitution
        // [X := U], as this bound U, and compares it with a substitution that fixes U.
        return Subtyping.isSubtypeOrEqual((ReferenceType) argType, unknown, substitution);
      }
      // The unknown type variable can be argType itself, one of its supertypes, or its lower
      // bound.  canBeSupertypeOf checks its bounds with the mappings of the substitution, because
      // they can mention type variables that the substitution instantiates.
      return unknown.canBeSupertypeOf((ReferenceType) argType, substitution);
    }
    return new EagerReferenceBound(getBoundType()).isUpperBound(argType, substitution);
  }

  /**
   * Returns the bound type after the given substitution is applied, if the bound type is a type
   * variable, the substitution maps it to no type or to a type variable, and {@code argType} is a
   * reference type that is not a type variable. Otherwise, returns null.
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
    ReferenceType boundType = getBoundType().substitute(substitution);
    return boundType.isVariable() ? (TypeVariable) boundType : null;
  }
}
