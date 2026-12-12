package randoop.types;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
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
   * Otherwise, if the type of this bound contains type variables, it is compared as by {@link
   * #hasLowerBoundWithFixedVariables}.
   *
   * <p>The result depends on the type of this bound, not on whether this bound is lazy or eager. In
   * either case, an intersection is a lower bound if one of its components is.
   */
  @Override
  boolean hasLowerBound(ParameterBound lowerBound, Substitution substitution) {
    if (lowerBound instanceof IntersectionTypeBound) {
      // An intersection is a subtype of each of its components, so it is a lower bound if one of
      // its components is, as `ArrayList<T> & Serializable` is of `List<T>`.  This method compares
      // each component itself, because IntersectionTypeBound.isLowerBound(Type, Substitution) would
      // apply the substitution twice to a lazy component.  The components are compared before the
      // null-type test, which would substitute into every component, including one, such as a lazy
      // wildcard, that cannot be substituted into; each component's own comparison tests whether
      // it is the null type.
      for (ParameterBound component : ((IntersectionTypeBound) lowerBound).getBounds()) {
        if (hasLowerBound(component, substitution)) {
          return true;
        }
      }
      return false;
    }
    if (lowerBound.isNullType(substitution)) {
      return true;
    }
    if (lowerBound instanceof LazyParameterBound) {
      // LazyParameterBound.isLowerBound(ParameterBound, Substitution) materializes the lazy bound
      // and compares the result with this bound, so that the substitution is applied once.
      // LazyParameterBound.isLowerBound(Type, Substitution) would apply it twice:  under
      // {T -> U, U -> String}, it would compare `String[]` rather than `U[]` for the bound `T[]`.
      // Materializing replaces a type variable by the type variable that the substitution maps it
      // to, which keeps its own bounds:  under {X -> Number, T -> U} for
      // `<X, T extends X, U extends Integer>`, the bound `T[]` is `U[]` for `U extends Integer`.
      // A bound that has no equivalent reference bound, such as a wildcard, is not a lower bound.
      return lowerBound.isLowerBound(this, substitution);
    }
    if (!boundType.isGeneric() || boundType instanceof CaptureTypeVariable) {
      // The substitution applies to lowerBound but not to this bound.
      return lowerBound.isLowerBound(boundType, substitution);
    }
    // lowerBound.isLowerBound(Type, Substitution) would treat the type variables of this bound as
    // instantiable, accepting List<String> for List<T>.
    return hasLowerBoundWithFixedVariables(lowerBound, substitution);
  }

  /**
   * Returns true if {@code lowerBound}, after the substitution is applied to it, is a lower bound
   * of the type of this bound, in which each type variable stands for itself.
   *
   * <p>Returns true if {@code lowerBound} is the null type, or if, after the substitution is
   * applied to it, it is a subtype of the type of this bound (see {@link
   * Subtyping#isSubtypeOrEqual}). Examples are {@code List<T>} itself, {@code ArrayList<T>[]} for
   * {@code List<T>[]}, and {@code NullType[]} for {@code T[]}. A lower bound that the substitution
   * does not instantiate is compared with its remaining type variables standing for themselves. An
   * intersection is a lower bound if any of its members is. The type of this bound stands for every
   * instantiation of its type variables; a type such as {@code List<String>} is not a subtype of
   * each instantiation of {@code List<T>}, but {@code List<T>} itself is.
   *
   * @param lowerBound the possible lower bound
   * @param substitution the type substitution to apply to {@code lowerBound}
   * @return true if {@code lowerBound} is a lower bound of the type of this bound, with its type
   *     variables fixed
   */
  final boolean hasLowerBoundWithFixedVariables(
      ParameterBound lowerBound, Substitution substitution) {
    if (lowerBound.isNullType(substitution)) {
      return true;
    }
    // Subtyping.isIdentical compares enclosing types too:  Outer<Integer>.Inner<X> is not
    // Outer<Number>.Inner<X>.
    if (lowerBound instanceof ReferenceBound
        && Subtyping.isIdentical(
            ((ReferenceBound) lowerBound).getBoundType().substitute(substitution), boundType)) {
      return true;
    }
    ParameterBound b = lowerBound.substitute(substitution);
    if (b instanceof IntersectionTypeBound) {
      // An intersection is a subtype of each of its members, such as List<T> & Serializable of
      // List<T>.  The substitution has already been applied to the members.
      for (ParameterBound member : ((IntersectionTypeBound) b).getBounds()) {
        if (hasLowerBoundWithFixedVariables(member, Substitution.EMPTY)) {
          return true;
        }
      }
      return false;
    }
    ReferenceType lowerType = asReferenceType(b);
    if (lowerType == null) {
      return false;
    }
    // Apply the substitution to the bounds of each type variable in lowerType that the substitution
    // does not map and that a replacement put there, as LazyParameterBound.completeSubstitution
    // does for an upper bound.  Under {T -> U, X -> ArrayList<E>} for <X, T, U extends X>, the
    // bound T is U, whose bound is ArrayList<E>, so it is a subtype of List<E>.  A type variable
    // that the substitution maps, such as U under {T -> U, U -> String}, stays as it is, because
    // lowerType is already the result of applying the substitution.  So does a type variable that
    // occurs in lowerBound itself, whose bounds the substitution has already been applied to:
    // under {X -> Y, Y -> String} for <X, Y, U extends List<X>>, the bound U is a copy of U whose
    // bound is List<Y>, and applying the substitution again would make it List<String>.
    List<TypeVariable> lowerBoundVariables = lowerBound.getTypeParameters();
    Set<TypeVariable> replacementVariables = new HashSet<>();
    for (TypeVariable variable : lowerBoundVariables) {
      ReferenceType replacement = variable.getSubstitutedType(substitution);
      if (replacement != null) {
        replacementVariables.addAll(replacement.getTypeParameters());
      }
    }
    replacementVariables.removeAll(lowerBoundVariables);
    Substitution boundSubstitution = Substitution.EMPTY;
    for (TypeVariable variable : lowerType.getTypeParameters()) {
      if (substitution.get(variable) == null && replacementVariables.contains(variable)) {
        boundSubstitution =
            boundSubstitution.withMapping(variable, variable.substitute(substitution));
      }
    }
    lowerType = lowerType.substitute(boundSubstitution);
    // A substitution with no unknowns makes each type variable stand for itself, so that
    // ArrayList<T> is a subtype of List<T> but List<String> is not, and isInstantiationOf does not
    // bind the type variables of this bound.  The null type is a subtype of every reference type,
    // including a type variable, so array covariance makes, for example, `NullType[]` a subtype of
    // `T[]`.  Subtyping does not treat a type as a subtype of the generic form of its class, as
    // `isSubtypeOfOrEqualTo` does; for example, List<String>[] is not a subtype of each
    // instantiation of List<E>[].
    return Subtyping.isSubtypeOrEqual(lowerType, boundType, Substitution.EMPTY);
  }

  @Override
  boolean hasUpperBound(ReferenceType upperBound, Substitution substitution) {
    ReferenceType type = boundType;
    if (type instanceof GenericClassType) {
      // The supertypes of a GenericClassType are erased, so they lose the type arguments of the
      // owner type:  for Child<U> that extends Outer<String>.Inner, the superclass of the
      // GenericClassType is Outer<T>.Inner.  The equivalent InstantiatedType has the declared
      // supertypes, as LazyParameterBound#isUpperBound(Type, Substitution) also uses.
      type = ((GenericClassType) type).substitute(Substitution.EMPTY);
    }
    // Only the type variables in upperBound can stand for unknown types.  A type variable that
    // occurs only in this bound stands for itself, even if the substitution would make it an
    // unknown:  for sibling type parameters U and S and the substitution [U := U, S := Integer],
    // List<? super String> is not an upper bound of List<? super U>, though containment, through
    // the lower bound U of the capture of `? super U`, could choose String for U.
    List<TypeVariable> candidateVariables = new ArrayList<>(type.getTypeParameters());
    candidateVariables.removeAll(upperBound.getTypeParameters());
    return Subtyping.isSubtypeOrEqual(type, upperBound, substitution.withFixed(candidateVariables));
  }

  /**
   * Returns the type variables that {@code substitution} maps and that occur in {@code type} other
   * than in the bounds of a type variable. For example, for {@code List<U>}, where {@code U extends
   * X}, and a substitution that maps both {@code U} and {@code X}, the result is {@code [U]}. By
   * contrast, {@link ReferenceType#getTypeParameters()} also returns the type variables in the
   * bounds, such as {@code X}.
   *
   * @param type a reference type
   * @param substitution a type substitution
   * @return the type variables that {@code substitution} maps and that occur in {@code type} other
   *     than in the bounds of a type variable
   */
  /*package*/ static List<TypeVariable> occurringMappedVariables(
      ReferenceType type, Substitution substitution) {
    List<TypeVariable> result = new ArrayList<>();
    for (TypeVariable variable : type.getTypeParameters()) {
      // A structural check, which does not follow the bounds of type variables.  A test of whether
      // substituting for `variable` changes `type` could report a change of representation, as of
      // the generic-form owner type of Outer<A>.Inner, as an occurrence.
      if (substitution.get(variable) != null
          && GenericClassType.mentionsAny(type, Collections.singleton(variable))) {
        result.add(variable);
      }
    }
    return result;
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
