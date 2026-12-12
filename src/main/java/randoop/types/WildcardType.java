package randoop.types;

import java.util.HashSet;
import java.util.Objects;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Represents a wildcard type, which occurs as a type argument to a parameterized type.
 *
 * <p>A wildcard may have either an upper or lower bound as defined in <a
 * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.5.1">JLS Section
 * 4.5.1</a>.
 *
 * <pre>
 *   ? [ extends ReferenceType ]
 *   ? [ super ReferenceType ]
 * </pre>
 *
 * @see WildcardArgument
 */
class WildcardType extends ParameterType {

  /** True if this wildcard has an upper bound ({@code extends}), false if a lower bound. */
  private final boolean hasUpperBound;

  /** Do not create a wildcard type without a bound. */
  private WildcardType() {
    super();
    //  do not create object
    this.hasUpperBound = false;
  }

  /**
   * Creates a wildcard type with the given bound.
   *
   * @param bound the bound of the wildcard type
   * @param hasUpperBound true if {@code bound} is an upper bound, false if it is a lower bound
   */
  /*package*/
  @SuppressWarnings("PMD.ConstructorCallsOverridableMethod")
  WildcardType(ParameterBound bound, boolean hasUpperBound) {
    super();
    this.hasUpperBound = hasUpperBound;
    if (hasUpperBound) {
      this.setUpperBound(bound);
    } else {
      this.setLowerBound(bound);
    }
  }

  /**
   * Creates a wildcard type from a given reflection type. Assumes that the bounds array has a
   * single element as defined in <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.5.1">JLS Section
   * 4.5.1</a>.
   *
   * @param type the {@code java.lang.reflect.WildcardType} object
   * @return a {@link WildcardType} with the bounds from the given reflection type
   */
  public static WildcardType forType(java.lang.reflect.WildcardType type) {
    // Note: every wildcard has an upper bound, so need to check lower first
    java.lang.reflect.Type[] lowerBounds = type.getLowerBounds();
    if (lowerBounds.length > 0) {
      assert lowerBounds.length == 1 : "a wildcard is defined by the JLS to only have one bound";
      return new WildcardType(ParameterBound.forTypes(new HashSet<>(0), lowerBounds), false);
    }
    java.lang.reflect.Type[] upperBounds = type.getUpperBounds();
    if (upperBounds.length > 0) {
      assert upperBounds.length == 1 : "a wildcard is defined by the JLS to only have one bound";
      return new WildcardType(ParameterBound.forTypes(new HashSet<>(0), upperBounds), true);
    }
    throw new IllegalArgumentException("A wildcard must have either upper or lower bounds");
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof WildcardType)) {
      return false;
    }
    WildcardType otherType = (WildcardType) obj;
    return otherType.hasUpperBound == this.hasUpperBound && super.equals(otherType);
  }

  @Override
  public int hashCode() {
    return Objects.hash(hasUpperBound, super.hashCode());
  }

  @Override
  public String toString() {
    if (hasUpperBound) {
      if (this.getUpperTypeBound().isObject()) {
        return "?";
      }
      return "? extends " + this.getUpperTypeBound().toString();
    }
    return "? super " + this.getLowerTypeBound().toString();
  }

  @Override
  public String getFqName() {
    if (hasUpperBound) {
      if (this.getUpperTypeBound().isObject()) {
        return "?";
      }
      return "? extends " + fqName(this.getUpperTypeBound());
    }
    return "? super " + fqName(this.getLowerTypeBound());
  }

  /**
   * Returns the fully-qualified name of the given bound, such as {@code
   * java.util.Map.Entry<java.lang.String,java.lang.Integer>}. A member class in it is written
   * {@code Map.Entry}, not {@code Map$Entry} as in its binary name.
   *
   * @param bound a bound of a wildcard
   * @return the fully-qualified name of {@code bound}, or its binary name if it has no
   *     fully-qualified name (as for a local class)
   */
  private static String fqName(ParameterBound bound) {
    if (bound instanceof ReferenceBound) {
      String result = ((ReferenceBound) bound).getBoundType().getFqName();
      if (result != null) {
        return result;
      }
    }
    // A LazyParameterBound holds a java.lang.reflect.Type, which has no fully-qualified name.
    return bound.toString();
  }

  @Override
  public String getBinaryName() {
    if (hasUpperBound) {
      if (this.getUpperTypeBound().isObject()) {
        return "?";
      }
      return "? extends " + this.getUpperTypeBound().toString();
    }
    return "? super " + this.getLowerTypeBound().toString();
  }

  @Override
  public String getSimpleName() {
    return toString();
  }

  /**
   * Returns the bound of this -- either the upper or lower bound.
   *
   * @return the bound of this -- either the upper or lower bound
   */
  public ParameterBound getTypeBound() {
    if (hasUpperBound) {
      return getUpperTypeBound();
    }
    return getLowerTypeBound();
  }

  @Override
  public WildcardType substitute(Substitution substitution) {
    ParameterBound bound = getTypeBound().substitute(substitution);
    if (sameType(bound, this.getTypeBound())) {
      return this;
    }
    return new WildcardType(bound, hasUpperBound);
  }

  /**
   * Returns true if this wildcard contains {@code otherType}, as defined in <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.5.1">JLS section
   * 4.5.1</a>:
   *
   * <ul>
   *   <li>{@code ? extends T} contains {@code ? extends S} if {@code S} is a subtype of {@code T}.
   *       This includes {@code ?}, which is {@code ? extends Object}.
   *   <li>{@code ? extends Object}, which is {@code ?}, contains every wildcard, including {@code ?
   *       super S}
   *   <li>{@code ? super T} contains {@code ? super S} if {@code T} is a subtype of {@code S}
   * </ul>
   *
   * A wildcard {@code ? super T} does not contain any wildcard with an upper bound, not even {@code
   * ?} or {@code ? extends Object}, which can stand for a type that is not a supertype of {@code
   * T}: JLS section 4.5.1 states that {@code ? super T} is contained by {@code ?}, not the reverse.
   * For example, {@code Comparator<?>} is not a subtype of {@code Comparator<? super String>}.
   *
   * <p>A {@link LazyParameterBound}, such as {@code Comparable<T>} in {@code ? extends
   * Comparable<T>}, cannot be compared directly, so it is converted to the equivalent {@link
   * ReferenceBound} before the bounds are compared. If a bound cannot be converted to a single
   * reference type, this method checks only the cases that do not require subtyping: {@code ?}
   * contains every wildcard, and every wildcard contains itself. Otherwise it conservatively
   * returns false.
   *
   * @param otherType a wildcard to check for
   * @return true if this wildcard contains the other wildcard, false otherwise
   */
  public boolean contains(WildcardType otherType) {
    if (this.hasUpperBound && this.getUpperTypeBound().isObject()) {
      return true;
    }
    if (this.hasUpperBound == otherType.hasUpperBound
        && this.getTypeBound().equals(otherType.getTypeBound())) {
      return true;
    }
    ReferenceType thisBound = ReferenceBound.asReferenceType(this.getTypeBound());
    if (thisBound == null) {
      return false;
    }
    // `?`, which is `? extends Object`, contains every wildcard, including every `? super S`.
    if (this.hasUpperBound && thisBound.isObject()) {
      return true;
    }
    if (this.hasUpperBound != otherType.hasUpperBound) {
      return false;
    }
    ReferenceType otherBound = ReferenceBound.asReferenceType(otherType.getTypeBound());
    if (otherBound == null) {
      return false;
    }
    if (this.hasUpperBound) {
      return isSubtypeOfOrEqualTo(otherBound, thisBound);
    } else {
      return isSubtypeOfOrEqualTo(thisBound, otherBound);
    }
  }

  /**
   * Returns true if {@code type} is a subtype of, or equal to, {@code otherType}. Besides {@link
   * ReferenceType#isSubtypeOfOrEqualTo(Type)}, uses {@link Subtyping}, which compares the type
   * arguments of enclosing types by containment: {@code Outer<String>.Plain} is a subtype of {@code
   * Outer<?>.Plain}.
   *
   * @param type the type of a wildcard bound, or a type that a wildcard may contain
   * @param otherType the type of a wildcard bound, or a type that a wildcard may contain
   * @return true if {@code type} is a subtype of, or equal to, {@code otherType}
   */
  private static boolean isSubtypeOfOrEqualTo(ReferenceType type, ReferenceType otherType) {
    return type.isSubtypeOfOrEqualTo(otherType)
        || Subtyping.isSubtypeOrEqual(type, otherType, Substitution.EMPTY);
  }

  /**
   * Returns true if this wildcard contains {@code type}, as defined in <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.5.1">JLS section
   * 4.5.1</a>: {@code ? extends T} contains the subtypes of {@code T}, and {@code ? super T}
   * contains the supertypes of {@code T}.
   *
   * <p>A {@link LazyParameterBound} is converted to the equivalent {@link ReferenceBound}. Returns
   * false if the bound of this wildcard is not a single reference type.
   *
   * @param type a type to check for
   * @return true if this wildcard contains the type, false otherwise
   */
  public boolean containsType(ReferenceType type) {
    ReferenceType boundType = ReferenceBound.asReferenceType(getTypeBound());
    if (boundType == null) {
      return false;
    }
    // Subtyping compares the type arguments of enclosing types by containment, so that, for
    // example, `? extends Outer<?>.Plain` contains Outer<String>.Plain.
    if (hasUpperBound) {
      return boundType.isObject() || isSubtypeOfOrEqualTo(type, boundType);
    } else {
      return isSubtypeOfOrEqualTo(boundType, type);
    }
  }

  /**
   * {@inheritDoc}
   *
   * <p>This wildcard instantiates a wildcard of the same kind, upper or lower bounded, if the bound
   * type of this wildcard instantiates the bound type of the other. For example, {@code ? super
   * String} instantiates {@code ? super T} by the substitution that maps {@code T} to {@code
   * String}.
   */
  @Override
  public @Nullable Substitution getInstantiatingSubstitution(ReferenceType goalType) {
    if (goalType instanceof WildcardType) {
      WildcardType goalWildcard = (WildcardType) goalType;
      if (this.hasUpperBound == goalWildcard.hasUpperBound
          && this.getTypeBound() instanceof ReferenceBound
          && goalWildcard.getTypeBound() instanceof ReferenceBound) {
        ReferenceType boundType = ((ReferenceBound) this.getTypeBound()).getBoundType();
        ReferenceType goalBoundType = ((ReferenceBound) goalWildcard.getTypeBound()).getBoundType();
        if (!goalBoundType.isGeneric()) {
          return boundType.equals(goalBoundType) ? Substitution.EMPTY : null;
        }
        return boundType.getInstantiatingSubstitution(goalBoundType);
      }
    }
    return super.getInstantiatingSubstitution(goalType);
  }

  @Override
  public boolean hasWildcard() {
    return true;
  }

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    return getTypeBound().isGeneric(ignoreWildcards);
  }

  /**
   * Returns true if this wildcard has an upper bound.
   *
   * @return true if this wildcard has an upper bound
   */
  /*package*/ boolean hasUpperBound() {
    return hasUpperBound;
  }
}
