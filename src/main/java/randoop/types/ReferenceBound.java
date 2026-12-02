package randoop.types;

import java.util.Objects;
import org.checkerframework.checker.nullness.qual.Nullable;

/** Represents a bound on a type variable where the bound is a {@link ReferenceType}. */
public abstract class ReferenceBound extends ParameterBound {

  /** The type for this bound. */
  private final ReferenceType boundType;

  /**
   * Creates a {@link ReferenceBound} with the given bound type.
   *
   * @param boundType the {@link ReferenceType} of this bound
   */
  /*package*/ ReferenceBound(ReferenceType boundType) {
    super();
    this.boundType = boundType;
  }

  /**
   * Returns a bound whose type is the given type. The bound is a {@link LazyReferenceBound} if the
   * type contains a type variable, as in {@code Map<T, String>}. The bound is an {@link
   * EagerReferenceBound} otherwise. Other code also creates an {@link EagerReferenceBound} whose
   * type contains a type variable, so not every bound that contains a type variable is a {@link
   * LazyReferenceBound}.
   *
   * @param boundType a reference type
   * @return a bound whose type is {@code boundType}
   */
  static ReferenceBound forTypeLazyIfGeneric(ReferenceType boundType) {
    if (boundType.isGeneric()) {
      return new LazyReferenceBound(boundType);
    }
    return new EagerReferenceBound(boundType);
  }

  /**
   * Returns the {@link ReferenceType} bound of this type.
   *
   * @return the type for this bound
   */
  public ReferenceType getBoundType() {
    return boundType;
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof ReferenceBound)) {
      return false;
    }
    ReferenceBound bound = (ReferenceBound) obj;
    return this.boundType.equals(bound.boundType);
  }

  /**
   * {@inheritDoc}
   *
   * <p>A {@link LazyReferenceBound} can be part of a recursive type, through the bounds of a type
   * variable in the bound type. The hash code of a type variable does not depend on its bounds, so
   * computing the hash code of the bound type terminates. That is also consistent with {@link
   * #equals(Object)}: copies of a type variable are equal even when their bounds differ, so their
   * string representations, which include the bounds, can differ. All subclasses use this
   * implementation, so that equal bounds have equal hash codes regardless of their subclass.
   *
   * @return the hash code of the type of this bound
   */
  @Override
  public int hashCode() {
    return Objects.hashCode(boundType);
  }

  @Override
  public String toString() {
    return boundType.toString();
  }

  @Override
  public abstract ReferenceBound substitute(Substitution substitution);

  /*package*/
  @Override
  public boolean hasCaptureVariable() {
    return boundType.hasCaptureVariable();
  }

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    return boundType.isGeneric(ignoreWildcards);
  }

  @Override
  public boolean isObject() {
    return boundType.isObject();
  }

  @Override
  public boolean isVariable() {
    return boundType.isVariable();
  }

  /*package*/
  @Override
  boolean isUpperBound(ParameterBound bound, Substitution substitution) {
    // Mapping each type variable that the substitution does not replace to itself makes it an
    // unknown.
    Substitution completeSubstitution = substitution.extendWithIdentity(getTypeParameters());
    return bound.hasUpperBound(boundType.substitute(completeSubstitution), completeSubstitution);
  }

  /**
   * {@inheritDoc}
   *
   * <p>As specified, the substitution is applied to {@code lowerBound} but not to the type of this
   * bound, even if that type contains type variables, as in {@code T[]}. So, with {@code T :=
   * String}, the bound {@code String[]} is not a lower bound of {@code T[]}, but {@code T[]} is a
   * lower bound of {@code String[]}.
   *
   * <p>Each type variable in the type of this bound stands for itself, so the type of this bound
   * stands for every instantiation of them: {@code List<String>} is not a lower bound of {@code
   * List<T>}, but {@code List<T>} and {@code ArrayList<T>} are. If the type of this bound is a
   * capture variable, then {@code lowerBound} is compared with it as with a type, which accounts
   * for the lower bound of the capture variable, as for a capture of {@code ? super String}.
   * Otherwise, if the type of this bound contains type variables, returns true only if {@code
   * lowerBound} is the null type; or is an intersection, some member of which passes this test; or,
   * after the substitution is applied to it, is the type of this bound; or is an array type whose
   * element type is the null type and that is a subtype of the type of this bound, as {@code
   * NullType[]} is of {@code T[]}; or is a subtype of the type of this bound when each type
   * variable stands for itself, as {@code ArrayList<T>} is of {@code List<T>}.
   */
  @Override
  boolean hasLowerBound(ParameterBound lowerBound, Substitution substitution) {
    if (!boundType.isGeneric() || boundType instanceof CaptureTypeVariable) {
      // The substitution applies to lowerBound but not to this bound.
      return lowerBound.isLowerBound(boundType, substitution);
    }
    if (lowerBound.isNullType(substitution)) {
      return true;
    }
    if (lowerBound instanceof IntersectionTypeBound) {
      // An intersection is a subtype of a type if any of its members is, as AbstractList<T> &
      // Serializable is a subtype of List<T>.
      for (ParameterBound member : ((IntersectionTypeBound) lowerBound).getBounds()) {
        if (hasLowerBound(member, substitution)) {
          return true;
        }
      }
      return false;
    }
    // Compare enclosing types too, which InstantiatedType.equals ignores:  Outer<Integer>.Inner<X>
    // is not Outer<Number>.Inner<X>.
    if (lowerBound instanceof ReferenceBound
        && Subtyping.isIdentical(
            ((ReferenceBound) lowerBound).getBoundType().substitute(substitution), boundType)) {
      return true;
    }
    ParameterBound b = lowerBound.substitute(substitution);
    if (b instanceof LazyParameterBound) {
      // The substitution did not instantiate the lower bound.  Convert it, keeping each of its
      // remaining type variables, so that it can be compared with the type of this bound.
      b = ((LazyParameterBound) b).toReferenceBound();
    }
    if (!(b instanceof ReferenceBound)) {
      return false;
    }
    ReferenceType lowerType = ((ReferenceBound) b).getBoundType();
    // The null type is a subtype of every reference type, including a type variable, so array
    // covariance makes, for example, `NullType[]` a subtype of `T[]`.
    if (lowerType.isArray()
        && ((ArrayType) lowerType).getElementType().equals(JavaTypes.NULL_TYPE)
        && lowerType.isSubtypeOfOrEqualTo(boundType)) {
      return true;
    }
    // A subtype of the type of this bound in which each type variable stands for itself, such as
    // ArrayList<T> for List<T>, is a subtype of every instantiation of it.  The empty substitution
    // makes no type variable an unknown.
    return Subtyping.isSubtypeOrEqual(lowerType, boundType, Substitution.EMPTY);
  }

  @Override
  boolean hasUpperBound(ReferenceType upperBound, Substitution substitution) {
    return Subtyping.isSubtypeOrEqual(boundType, upperBound, substitution);
  }

  /**
   * Returns the type of the given bound, if it is a {@link ReferenceBound} or a {@link
   * LazyParameterBound} that can be converted to a {@link ReferenceBound}. Otherwise, returns null.
   *
   * @param bound a bound
   * @return the type of {@code bound}, or null
   */
  /*package*/ static @Nullable ReferenceType asReferenceType(ParameterBound bound) {
    if (bound instanceof LazyParameterBound) {
      ReferenceBound converted = ((LazyParameterBound) bound).toReferenceBound();
      return converted == null ? null : converted.getBoundType();
    }
    if (bound instanceof ReferenceBound) {
      return ((ReferenceBound) bound).getBoundType();
    }
    return null;
  }
}
