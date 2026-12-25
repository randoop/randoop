package randoop.types;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.StringsPlume;

/**
 * Represents an intersection type bound on a type parameter in a class, interface, method or
 * constructor (see <a
 * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.4">JLS section
 * 4.4</a>). Alternatively, in capture conversion, it may also represent the greatest lower bound of
 * two upper bounds ( <a
 * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-5.html#jls-5.1.10">JLS section
 * 5.1.10</a>).
 *
 * <p>Java requires that an intersection type bound consist of class and interface types, with at
 * most one class, and if there is a class it appears in the conjunction term first. This class
 * preserves the order of the types. In a capture conversion, if both types are classes, one must be
 * a subclass of the other.
 */
class IntersectionTypeBound extends ParameterBound {

  /** The list of type bounds for the intersection bound. */
  private final List<ParameterBound> boundList;

  /**
   * Create an intersection type bound from the list of type bounds.
   *
   * @param boundList the list of type bounds
   */
  /*package*/ IntersectionTypeBound(List<ParameterBound> boundList) {
    super();
    if (boundList == null) {
      throw new IllegalArgumentException("bounds list may not be null");
    }

    this.boundList = boundList;
  }

  /**
   * Returns the member bounds of this intersection bound. The result must not be modified.
   *
   * @return the member bounds of this intersection bound
   */
  /*package*/ List<ParameterBound> getBounds() {
    return Collections.unmodifiableList(boundList);
  }

  /**
   * {@inheritDoc}
   *
   * @return the member bounds of this intersection bound
   */
  @Override
  public List<ParameterBound> getMembers() {
    return boundList;
  }

  // XXX could be relaxed: only require that the first argument be first, if it is a class (rest can
  // be reordered)
  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof IntersectionTypeBound)) {
      return false;
    }
    IntersectionTypeBound b = (IntersectionTypeBound) obj;
    return this.boundList.equals(b.boundList);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(boundList);
  }

  @Override
  public String toString() {
    return StringsPlume.join(" & ", boundList);
  }

  /**
   * {@inheritDoc}
   *
   * @return this bound with the substitution applied to all member bounds
   */
  @Override
  public IntersectionTypeBound substitute(Substitution substitution) {
    List<ParameterBound> bounds =
        CollectionsPlume.mapList(
            (ParameterBound bound) -> bound.substitute(substitution), this.boundList);
    if (Type.sameElements(bounds, this.boundList)) {
      return this;
    }
    return new IntersectionTypeBound(bounds);
  }

  /**
   * {@inheritDoc}
   *
   * @return the list of type variables occurring in all of the type bounds of this intersection
   *     bound
   */
  @Override
  public List<TypeVariable> getTypeParameters() {
    List<TypeVariable> paramList = new ArrayList<>(boundList.size());
    for (ParameterBound b : boundList) {
      paramList.addAll(b.getTypeParameters());
    }
    return paramList;
  }

  /*package*/
  @Override
  public boolean hasCaptureVariable() {
    for (ParameterBound b : boundList) {
      if (b.hasCaptureVariable()) {
        return true;
      }
    }
    return false;
  }

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    for (ParameterBound b : boundList) {
      if (b.isGeneric(ignoreWildcards)) {
        return true;
      }
    }
    return false;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Specifically, this method checks that some member bound of this object is a subtype of the
   * argument type. An intersection type is a subtype of every supertype of each of its members.
   */
  @Override
  public boolean isLowerBound(Type otherType, Substitution subst) {
    for (ParameterBound b : boundList) {
      if (b.isLowerBound(otherType, subst)) {
        return true;
      }
    }
    return false;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Returns true if some member bound of this object is a lower bound on the type of {@code
   * bound}, as {@link #isLowerBound(Type, Substitution)} does for a type. If {@code bound} is
   * itself an intersection, returns true if each of its members has some member bound of this
   * object as a lower bound, possibly a different one for each: for example, {@code Number &
   * Runnable} is a lower bound of {@code Serializable & Runnable}.
   */
  @Override
  /*package*/ boolean isLowerBound(ParameterBound bound, Substitution substitution) {
    if (bound instanceof IntersectionTypeBound) {
      for (ParameterBound target : ((IntersectionTypeBound) bound).getBounds()) {
        if (!isLowerBound(target, substitution)) {
          return false;
        }
      }
      return true;
    }
    for (ParameterBound b : boundList) {
      if (b.isLowerBound(bound, substitution)) {
        return true;
      }
    }
    return false;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Determines whether all types in this bound are {@code Object}.
   */
  @Override
  public boolean isObject() {
    for (ParameterBound b : boundList) {
      if (!b.isObject()) {
        return false;
      }
    }
    return true;
  }

  /**
   * {@inheritDoc}
   *
   * <p>This method should never be tested for {@link IntersectionTypeBound}. Will fail if
   * assertions are enabled.
   *
   * @return false, always
   */
  @Override
  public boolean isSubtypeOfOrEqualTo(ParameterBound boundType) {
    assert false : "IntersectionTypeBound: isSubtypeOfOrEqualTo is not implemented";
    return false;
  }

  /**
   * {@inheritDoc}
   *
   * @return true if the argument type satisfies all of the bounds in this intersection type bound
   */
  @Override
  public boolean isUpperBound(Type argType, Substitution subst) {
    for (ParameterBound b : boundList) {
      if (!b.isUpperBound(argType, subst)) {
        return false;
      }
    }
    return true;
  }

  /**
   * {@inheritDoc}
   *
   * @return true if the argument bound has all of the member bounds of this object as an upper
   *     bound
   */
  /*package*/
  @Override
  boolean isUpperBound(ParameterBound bound, Substitution substitution) {
    for (ParameterBound b : boundList) {
      if (!b.isUpperBound(bound, substitution)) {
        return false;
      }
    }
    return true;
  }

  /**
   * {@inheritDoc}
   *
   * @return true if the given bound is a lower bound on all of the member bounds of this object
   */
  @Override
  boolean hasLowerBound(ParameterBound lowerBound, Substitution substitution) {
    for (ParameterBound b : boundList) {
      if (!b.hasLowerBound(lowerBound, substitution)) {
        return false;
      }
    }
    return true;
  }

  /**
   * {@inheritDoc}
   *
   * @return true if the given type is an upper bound on some member bound of this object
   */
  @Override
  boolean hasUpperBound(ReferenceType upperBound, Substitution substitution) {
    for (ParameterBound b : boundList) {
      if (b.hasUpperBound(upperBound, substitution)) {
        return true;
      }
    }
    return false;
  }
}
