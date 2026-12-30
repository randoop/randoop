package randoop.types;

import java.util.HashSet;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;

/** Represents a type variable that is a type parameter. (See JLS, section 4.3.) */
public class ExplicitTypeVariable extends TypeVariable {

  /** The type parameter. */
  private final java.lang.reflect.TypeVariable<?> variable;

  /**
   * The type parameters for which {@link #substitute(Substitution)} is executing. A type parameter
   * can occur in its own bound, as {@code T} does in {@code T extends Comparable<? extends T>}.
   * When the substitution reaches such an occurrence, it does not apply the substitution to the
   * variable's bound again.
   */
  private static final Set<java.lang.reflect.TypeVariable<?>> substituteIsExecuting =
      new HashSet<>();

  /**
   * Create an {@code ExplicitTypeVariable} for the given type parameter.
   *
   * @param variable the type parameter
   * @param bound the upper bound on the parameter
   */
  /*package*/ ExplicitTypeVariable(
      java.lang.reflect.TypeVariable<?> variable, ParameterBound bound) {
    super(new EagerReferenceBound(JavaTypes.NULL_TYPE), bound);
    this.variable = variable;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Two type parameters are equal if they are the same declared type parameter, even if their
   * bounds differ. Substitution creates a copy of a type parameter whose bounds differ, such as by
   * having a lazy part resolved, and the copy stands for the same type parameter.
   *
   * @return true if the type parameters are the same declared type parameter, false otherwise
   */
  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof ExplicitTypeVariable)) {
      return false;
    }
    ExplicitTypeVariable t = (ExplicitTypeVariable) obj;
    return variable.equals(t.variable);
  }

  @Override
  public int hashCode() {
    return variable.hashCode();
  }

  @Override
  public String getFqName() {
    return variable.getName();
  }

  @Override
  public String getBinaryName() {
    return variable.getName();
  }

  @Override
  public String getSimpleName() {
    return this.getFqName();
  }

  /**
   * {@inheritDoc}
   *
   * <p>The ordering name of a type parameter is determined by its declaration, not by its bounds,
   * as {@link #equals(Object)} is: copies of a type parameter whose bounds differ are equal, so
   * they must have the same ordering name. {@link #toString()}, which the default ordering name is,
   * includes the bounds.
   */
  @Override
  /*package*/ String getOrderingName() {
    return variable.getName() + "/" + variable.getGenericDeclaration();
  }

  /**
   * Returns the reflection type variable that this type variable represents.
   *
   * @return the reflection type variable that this type variable represents
   */
  /*package*/ java.lang.reflect.TypeVariable<?> getReflectionTypeVariable() {
    return this.variable;
  }

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    return true;
  }

  /**
   * {@inheritDoc}
   *
   * <p>If the substitution maps this type variable to a type, the result is that type as it is. For
   * a type variable, it keeps its own bounds: for {@code <A, K extends A>}, {@code A := Number},
   * and {@code K := CAP}, where {@code CAP} is a capture variable with upper bound {@code Number &
   * Integer}, the result is {@code CAP}, not a copy of {@code CAP} with the upper bound {@code
   * Number} and the lower bound of {@code K}. If the substitution maps this type variable to a copy
   * of it with other bounds, the result is that copy, whose bounds are the ones that the
   * substitution intends. Otherwise, the substitution applies to the upper bound of this type
   * variable.
   */
  @Override
  public ReferenceType substitute(Substitution substitution) {
    ReferenceType type = getSubstitutedType(substitution);
    if (type != null) {
      return type;
    }
    // A capture variable already has the bounds that this variable's declaration implies, with the
    // substitution applied:  capture conversion makes its upper bound the greatest lower bound of
    // the wildcard's bound and this variable's substituted bound (JLS 5.1.10).  Copying it with
    // only this variable's substituted bound would drop the wildcard's bound.  For example, for
    // `C<B extends Comparable<B>, A extends B>` and `C<? extends Number, ?>`, the capture of A
    // would be bounded by a capture of B that is not bounded by Number.
    if (type instanceof CaptureTypeVariable) {
      return type;
    }
    // A type variable can occur in its own bound, directly as in `T extends Comparable<T>` or
    // through the bounds of other type variables.  Such an occurrence remains as it is.
    if (!substituteIsExecuting.add(variable)) {
      // This variable occurs in its own bound, which the substitution is already being applied to.
      // Applying the substitution to the bound again would not terminate.  If the enclosing call
      // creates a copy with new bounds, this occurrence in the copy's bound is this variable, not
      // the copy.
      return this;
    }
    try {
      ParameterBound upperBound = getUpperTypeBound().substitute(substitution);
      if (!sameType(upperBound, getUpperTypeBound())) {
        return new ExplicitTypeVariable(this.variable, upperBound);
      }
      return this;
    } finally {
      substituteIsExecuting.remove(variable);
    }
  }

  @Override
  public TypeVariable createCopyWithBounds(ParameterBound lowerBound, ParameterBound upperBound) {
    return new ExplicitTypeVariable(this.variable, upperBound);
  }
}
