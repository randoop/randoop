package randoop.types;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;

/** Represents a wildcard type argument to a parameterized type. */
public class WildcardArgument extends TypeArgument {

  /** The wildcard type. */
  private final WildcardType argumentType;

  /**
   * The (wildcard type, type) pairs whose {@link #contains(TypeArgument)} check of a non-wildcard
   * argument is executing. The subtype test of the check can lead back to the same check. For
   * example, where {@code C<T>} implements {@code G<G<? super C<T>>>}, checking that {@code ? super
   * C<String>} contains {@code G<? super C<String>>} tests whether {@code C<String>} is a subtype
   * of {@code G<? super C<String>>}. That test compares the supertype {@code G<G<? super
   * C<String>>>} of {@code C<String>}, which repeats the check. As in {@link EagerReferenceBound},
   * the repeated check returns true: it succeeds if the rest of the original check succeeds.
   */
  private static final Set<List<Type>> containsChecksInProgress = new HashSet<>();

  /**
   * Creates a WildcardArgument.
   *
   * @param argumentType the wildcard type
   */
  /*package*/ WildcardArgument(WildcardType argumentType) {
    super();
    this.argumentType = argumentType;
  }

  /**
   * Creates a {@code WildcardArgument} from a {@code java.lang.reflect.Type}. A wildcard may have
   * either an upper or lower bound.
   *
   * @param type the {@code Type} object
   * @return the {@code WildcardArgument} created from the given {@code Type}
   */
  public static WildcardArgument forType(java.lang.reflect.Type type) {
    if (!(type instanceof java.lang.reflect.WildcardType)) {
      throw new IllegalArgumentException("Must be a wildcard type " + type);
    }
    java.lang.reflect.WildcardType wildcardType = (java.lang.reflect.WildcardType) type;

    return new WildcardArgument(WildcardType.forType(wildcardType));
  }

  /**
   * Creates a {@code WildcardArgument} from a {@link ReferenceType}, which must be a {@link
   * WildcardType}.
   *
   * @param argumentType the wildcard type
   * @return the {@code WildcardArgument} for the given wildcard type
   */
  public static WildcardArgument forType(ReferenceType argumentType) {
    assert argumentType instanceof WildcardType : "argument type must be wildcard type";
    return new WildcardArgument((WildcardType) argumentType);
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof WildcardArgument)) {
      return false;
    }
    WildcardArgument wildcardArgument = (WildcardArgument) obj;
    return this.argumentType.equals(wildcardArgument.argumentType);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(argumentType);
  }

  @Override
  public String getFqName() {
    return argumentType.getFqName();
  }

  @Override
  public String getBinaryName() {
    return argumentType.getBinaryName();
  }

  @Override
  /*package*/ String getOrderingName() {
    return argumentType.getOrderingName();
  }

  @Override
  public String toString() {
    return argumentType.toString();
  }

  @Override
  public WildcardArgument substitute(Substitution substitution) {
    WildcardType argType = this.argumentType.substitute(substitution);
    // Copies of a type variable are equal even if their bounds differ, so an equality test would
    // discard a change to the bounds of a type variable in the wildcard's bound.
    if (Type.sameType(argType, this.argumentType)) {
      return this;
    }
    return new WildcardArgument(argType);
  }

  /**
   * {@inheritDoc}
   *
   * <p>For a non-wildcard argument {@code R}, considers the cases (JLS section 4.5.1):
   *
   * <ul>
   *   <li>{@code ? extends B} (including {@code ?}) contains {@code R} if {@code R} is a subtype of
   *       {@code B}
   *   <li>{@code ? super B} contains {@code R} if {@code B} is a subtype of {@code R}
   * </ul>
   *
   * <p>For a wildcard argument, considers the cases:
   *
   * <ul>
   *   <li>{@code ? extends B} contains {@code ? extends S} if {@code S} is a subtype of {@code B}
   *   <li>{@code ?} (that is, {@code ? extends Object}) contains every wildcard, including {@code ?
   *       super S}
   *   <li>{@code ? super B} contains {@code ? super S} if {@code B} is a subtype of {@code S}
   *   <li>{@code ? super B} does not contain {@code ? extends S}, not even {@code ?}
   * </ul>
   *
   * <p>A bound that is a {@link LazyParameterBound}, such as {@code Comparable<T>} for {@code T
   * extends Comparable<T>}, is converted to the equivalent {@link ReferenceBound} before it is
   * compared.
   */
  @Override
  public boolean contains(TypeArgument argument) {
    if (argument.isWildcard()) {
      return Subtyping.contains(this, argument, Substitution.EMPTY);
    }
    ReferenceType otherType = ((ReferenceArgument) argument).getReferenceType();
    List<Type> check = Arrays.asList(argumentType, otherType);
    if (!containsChecksInProgress.add(check)) {
      // This check depends on itself, so assume it holds. Any other condition still holds or fails
      // on its own.
      return true;
    }
    try {
      // Subtyping compares the type arguments of enclosing types by containment, so that, for
      // example, `? extends Outer<?>.Plain` contains Outer<String>.Plain.
      return Subtyping.contains(this, argument, Substitution.EMPTY);
    } finally {
      containsChecksInProgress.remove(check);
    }
  }

  /**
   * Returns the wildcard type of this wildcard argument.
   *
   * @return the wildcard type of this wildcard argument
   */
  /*package*/ WildcardType getWildcardType() {
    return argumentType;
  }

  /**
   * Returns the type of the upper/lower bound of this wildcard argument.
   *
   * @return the type of the bound of this wildcard argument
   */
  public ParameterBound getTypeBound() {
    return argumentType.getTypeBound();
  }

  /**
   * {@inheritDoc}
   *
   * <p>Returns the type parameters of the bound of this wildcard argument
   */
  @Override
  public List<TypeVariable> getTypeParameters() {
    return argumentType.getTypeParameters();
  }

  /**
   * Returns true if this wildcard argument has an upper bound. (If not, then it has a lower bound.)
   *
   * @return true if this wildcard argument has an upper bound, false if it has a lower bound
   */
  public boolean hasUpperBound() {
    return argumentType.hasUpperBound();
  }

  @Override
  public boolean hasWildcard() {
    return true;
  }

  @Override
  public boolean hasCaptureVariable() {
    return false;
  }

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    return argumentType.isGeneric(ignoreWildcards);
  }

  /*package*/
  @Override
  boolean isInstantiationOfTypeArgument(TypeArgument otherArgument) {
    // Consistent with getInstantiatingSubstitution:  ? super String instantiates ? super T.  A
    // wildcard does not instantiate a capture variable, even the capture of an equal wildcard:  the
    // capture variable stands for one unknown type, and no substitution of a type for it yields a
    // wildcard.
    return getInstantiatingSubstitution(otherArgument) != null;
  }

  @Override
  public @Nullable Substitution getInstantiatingSubstitution(TypeArgument goalType) {
    // Not only `equals`, which ignores the bounds of type variables:  ? extends Outer<Tcopy>.Inner,
    // where Tcopy is a copy of T with other bounds, equals ? extends Outer<T>.Inner, but it
    // instantiates the latter only by binding T to Tcopy.
    if (this.equals(goalType)
        && TypeVariable.areIdentical(
            this.argumentType, ((WildcardArgument) goalType).argumentType)) {
      return Substitution.EMPTY;
    }

    if (goalType instanceof WildcardArgument) {
      return argumentType.getInstantiatingSubstitution(((WildcardArgument) goalType).argumentType);
    }

    // A wildcard does not instantiate a type variable, such as a capture variable; see
    // isInstantiationOfTypeArgument.
    return null;
  }

  @Override
  public boolean isWildcard() {
    return true;
  }

  @Override
  public boolean isVariable() {
    return false;
  }
}
