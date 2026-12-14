package randoop.types;

import java.util.List;

/** Predicate to check that a substitution instantiates type variables within their bounds. */
public class BoundsCheck {
  /** The type variables to check against. */
  private final List<TypeVariable> typeParameters;

  /**
   * Creates a {@link BoundsCheck} predicate for a given list of type parameters.
   *
   * @param typeParameters the list of type parameters to be checked by the predicate
   */
  public BoundsCheck(List<TypeVariable> typeParameters) {
    this.typeParameters = typeParameters;
  }

  /**
   * Returns true if {@code substitution} instantiates each type parameter to a type within the
   * parameter's bounds, after applying {@code substitution} to the bounds.
   *
   * <p>Requires that the substitution instantiate each type parameter of this object. It need not
   * instantiate the other type variables that occur in their bounds. Such a type variable that is
   * declared by the same declaration as a type parameter that the substitution instantiates, such
   * as a sibling type parameter, stands for an unknown type, which can be any type that satisfies
   * its own bounds. For example, for {@code <T extends Comparable<U>, U>}, a substitution that maps
   * {@code T} to {@code String} and does not map {@code U} satisfies the bound of {@code T}, because
   * {@code String} implements {@code Comparable<String>}. A client that instantiates those type
   * variables later should check the bounds again. By contrast, a type variable of an enclosing
   * declaration stands for itself (see {@link Substitution#isUnknown(ReferenceType)}): for a method
   * {@code <T extends List<E>>} of {@code Outer<E>}, a substitution that maps only {@code T} to
   * {@code List<String>} does not satisfy the bound of {@code T}, because {@code List<String>} is
   * not known to be a {@code List<E>}.
   *
   * @param substitution substitution for checking bounds
   * @return true if each type parameter's instantiation is within the bounds of the type parameter,
   *     after the bounds have been substituted
   * @throws IllegalArgumentException if the substitution does not instantiate a type parameter of
   *     this object
   */
  public boolean test(Substitution substitution) {
    // Check every mapping before any bound, so that a missing mapping is reported regardless of the
    // order of the type parameters.
    for (TypeVariable paramType : typeParameters) {
      if (substitution.get(paramType) == null) {
        throw new IllegalArgumentException(
            "substitution " + substitution + " does not instantiate " + paramType);
      }
    }
    for (TypeVariable paramType : typeParameters) {
      ReferenceType argType = substitution.get(paramType);
      assert argType != null : "@AssumeAssertion(nullness): checked above";
      if (!(paramType.getLowerTypeBound().isLowerBound(argType, substitution)
          && paramType.getUpperTypeBound().isUpperBound(argType, substitution))) {
        return false;
      }
    }
    return true;
  }
}
