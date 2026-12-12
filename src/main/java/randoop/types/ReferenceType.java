package randoop.types;

import java.util.ArrayList;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Represents a reference type defined in <a
 * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.3">JLS Section 4.3</a>
 *
 * <pre>
 *   ReferenceType:
 *     ClassOrInterfaceType
 *     TypeVariable
 *     ArrayType
 * </pre>
 *
 * This abstract type is used to mirror the grammar in the JLS.
 */
public abstract class ReferenceType extends Type {

  /** Creates a ReferenceType. */
  public ReferenceType() {
    super();
  }

  /**
   * Returns a {@code ReferenceType} object for the given {@code Class} object. Creates arrays,
   * classes, and interfaces. For arrays, calls {@link ArrayType#forClass(Class)}. For other
   * (class/interface) types, calls {@link ClassOrInterfaceType#forClass(Class)}.
   *
   * @param classType the {@code Class} object representing the type
   * @return the {@code ReferenceType} object for the given type
   */
  public static ReferenceType forClass(Class<?> classType) {
    if (classType.isPrimitive()) {
      throw new IllegalArgumentException("type must be a reference type");
    }

    if (classType.isArray()) {
      return ArrayType.forClass(classType);
    }

    return ClassOrInterfaceType.forClass(classType);
  }

  /**
   * Creates a {@code ReferenceType} for the given {@code java.lang.reflect.Type}. Specifically,
   * creates
   *
   * <ul>
   *   <li>an {@link ArrayType} if the reference is {@code GenericArrayType} or is a {@code Class}
   *       object representing an array.
   *   <li>a {@link TypeVariable}) if the reference is {@code java.lang.reflect.TypeVariable}.
   *   <li>a {@link ClassOrInterfaceType} if the reference is none of those.
   * </ul>
   *
   * @param type the type reference
   * @return the {@code ReferenceType} for the given {@code Type}
   */
  public static ReferenceType forType(java.lang.reflect.Type type) {
    if (type instanceof java.lang.reflect.GenericArrayType) {
      return ArrayType.forType(type);
    }

    if (type instanceof java.lang.reflect.TypeVariable) {
      return TypeVariable.forType(type);
    }

    if ((type instanceof Class<?>) && ((Class<?>) type).isArray()) {
      return ArrayType.forType(type);
    }

    return ClassOrInterfaceType.forType(type);
  }

  /**
   * Applies a substitution to a {@link ReferenceType}. If the type is parameterized then replaces
   * type variables that occur, otherwise returns this type.
   *
   * <p>This abstract method forces typing of substitutions applied to {@link ReferenceType} objects
   * without an explicit cast.
   *
   * <p>If the substitution changes nothing in this type, the result should be this type itself, so
   * that a caller can detect a change by comparing the result to this type with {@code ==}.
   * Comparing with {@code equals} would not detect a change to only the bounds of a type variable,
   * because copies of a type variable are equal even if their bounds differ. A result that is a new
   * object for the same type is correct, but makes callers create needless copies.
   *
   * @param substitution the type substitution
   * @return the type created by applying the substitution to this type
   */
  @Override
  public abstract ReferenceType substitute(Substitution substitution);

  @Override
  public ReferenceType applyCaptureConversion() {
    return this;
  }

  /**
   * Returns the list of type parameters for this type. Reference types that may have type
   * parameters include {@link ArrayType} (such as {@code E[]}), and subclasses of {@link
   * ParameterizedType}.
   *
   * @return the type parameters for this type; the caller must not modify the result
   */
  public List<TypeVariable> getTypeParameters() {
    return new ArrayList<>(0);
  }

  /**
   * {@inheritDoc}
   *
   * <p>For assignment to {@link ReferenceType}, checks for widening reference conversion when the
   * source type is also a reference type. See <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-5.html#jls-5.1.5">section JLS
   * 5.1.5</a> for details.
   */
  @Override
  public boolean isAssignableFrom(Type sourceType) {
    return super.isAssignableFrom(sourceType)
        || (sourceType.isReferenceType() && sourceType.isSubtypeOfOrEqualTo(this));
  }

  /**
   * Returns true if this type is a capture type variable as constructed by {@link
   * InstantiatedType#applyCaptureConversion()}. A capture type variable can only occur as a type
   * argument in an {@link InstantiatedType} constructed by {@link
   * InstantiatedType#applyCaptureConversion()}.
   *
   * @return true if this type is a capture type variable, false otherwise
   */
  public boolean isCaptureVariable() {
    return false;
  }

  /**
   * Returns true if this type is an instantiation of a more general type.
   *
   * <p>For a general {@link ReferenceType}, this is only true if the other type is the same, or the
   * other type is a type variable for which this type satisfies the bounds. Other cases are handled
   * by the overriding implementations {@link
   * ClassOrInterfaceType#isInstantiationOf(ReferenceType)}, {@link
   * InstantiatedType#isInstantiationOf(ReferenceType)}, and {@link
   * TypeVariable#isInstantiationOf(ReferenceType)}.
   *
   * @param otherType the general reference type
   * @return true if this type instantiates the other reference type, false otherwise
   */
  public boolean isInstantiationOf(ReferenceType otherType) {
    if (this.equals(otherType)) {
      return true;
    }
    if (otherType.isVariable()) {
      TypeVariable variable = (TypeVariable) otherType;
      return variable.canBeInstantiatedBy(this);
    }
    return false;
  }

  /**
   * Computes a substitution that can be applied to the type variables of the generic goal type to
   * instantiate operations of this type, possibly inherited from the goal type. The substitution
   * will unify this type or a supertype of this type with the given goal type.
   *
   * <p>If there is no unifying substitution, returns {@code null}.
   *
   * @param goalType the generic type for which a substitution is needed
   * @return a substitution unifying this type or a supertype of this type with the goal type
   */
  public @Nullable Substitution getInstantiatingSubstitution(ReferenceType goalType) {
    return getInstantiatingSubstitutionforTypeVariable(this, goalType);
  }

  /**
   * Static helper method that does the work of getInstantiatingSubstitution, if goalType is a type
   * variable.
   *
   * @param instantiatedType the first type
   * @param goalType the generic type for which a substitution is needed
   * @return a substitution unifying this first type or a supertype of the first type with the goal
   *     type
   */
  public static @Nullable Substitution getInstantiatingSubstitutionforTypeVariable(
      ReferenceType instantiatedType, ReferenceType goalType) {
    // InstantiatedType.equals ignores enclosing types, so Outer<String>.Inner<Integer> equals
    // Outer<X>.Inner<Integer>, also at any depth, as in List<Outer<X>.Inner<Integer>>.  The empty
    // substitution would not instantiate X.  Copies of a type variable with other bounds are equal
    // too, but one need not be within the bounds of the other.
    if (TypeVariable.areIdentical(instantiatedType, goalType)
        && !haveRefinedOwner(instantiatedType, goalType)) {
      return Substitution.EMPTY;
    }
    if (goalType.isVariable()) {
      TypeVariable variable = (TypeVariable) goalType;
      Substitution substitution = new Substitution(variable, instantiatedType);
      if (isOrCanBeLowerBound(variable.getLowerTypeBound(), instantiatedType, substitution)
          && variable.getUpperTypeBound().isUpperBound(instantiatedType, substitution)) {
        return substitution;
      }
      // A type variable that TypeVariable.isInstantiationOf accepts, by the same check.  The check
      // above can reject it:  for T extends Comparable<T> and <S extends Comparable<S>, U extends
      // S>, the upper bound of U accepts T by choosing T for S, but the check above compares T
      // with Comparable<S>, of which a type variable is not an instantiation.
      if (instantiatedType instanceof TypeVariable
          && variable.boundsAllowVariable((TypeVariable) instantiatedType, substitution)) {
        return substitution;
      }
    }
    return null;
  }

  /**
   * Returns true if the given types are member classes whose enclosing types are not identical, as
   * determined by {@link TypeVariable#areIdentical(ReferenceType, ReferenceType)}. Equality ignores
   * an enclosing type that is the generic form of its class, and treats a copy of a type parameter
   * with other bounds as the type parameter, so {@code Outer<Tcopy>.Inner} equals {@code
   * Outer<T>.Inner} even if the bound of {@code Tcopy} is narrower than that of {@code T}. Matching
   * such a type with the goal type must then bind {@code T} to {@code Tcopy}, rather than returning
   * the empty substitution, which would leave the original bound.
   *
   * <p>Also returns true if such member classes occur at corresponding places in the types: in
   * corresponding type arguments (including the bounds of wildcards) or array component types. For
   * example, {@code List<Outer<Tcopy>.Inner>} equals {@code List<Outer<T>.Inner>}, and matching
   * must bind {@code T} to {@code Tcopy} in that case too.
   *
   * @param type a type
   * @param goalType another type, equal to {@code type}
   * @return true if the types, or corresponding types within them, are member classes whose
   *     enclosing types are not identical
   */
  @SuppressWarnings("ReferenceEquality") // a shortcut for a type that shares structure with itself
  private static boolean haveRefinedOwner(ReferenceType type, ReferenceType goalType) {
    // Without this test, a type whose type arguments are a single shared object, such as Pair<P, P>
    // where P is Pair<Q, Q>, would be traversed once per path through it.
    if (type == goalType) {
      return false;
    }
    if (type instanceof ArrayType && goalType instanceof ArrayType) {
      Type componentType = ((ArrayType) type).getComponentType();
      Type goalComponentType = ((ArrayType) goalType).getComponentType();
      return componentType.isReferenceType()
          && goalComponentType.isReferenceType()
          && haveRefinedOwner((ReferenceType) componentType, (ReferenceType) goalComponentType);
    }
    if (!(type instanceof ClassOrInterfaceType && goalType instanceof ClassOrInterfaceType)) {
      return false;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    ClassOrInterfaceType goalClassType = (ClassOrInterfaceType) goalType;
    if (classType.isMemberClass()
        && goalClassType.isMemberClass()
        && !TypeVariable.areIdentical(classType.enclosingType, goalClassType.enclosingType)) {
      return true;
    }
    List<TypeArgument> arguments = classType.getTypeArguments();
    List<TypeArgument> goalArguments = goalClassType.getTypeArguments();
    if (arguments.size() != goalArguments.size()) {
      return false;
    }
    for (int i = 0; i < arguments.size(); i++) {
      ReferenceType argumentType = argumentType(arguments.get(i));
      ReferenceType goalArgumentType = argumentType(goalArguments.get(i));
      if (argumentType != null
          && goalArgumentType != null
          && haveRefinedOwner(argumentType, goalArgumentType)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the type of the given type argument, or the type of the bound of a wildcard, or null if
   * that bound is not a {@link ReferenceBound}. A {@link LazyParameterBound} comes from reflection,
   * so it contains no copy of a type variable with other bounds.
   *
   * @param argument a type argument
   * @return the type of {@code argument} or of its wildcard bound, or null
   */
  private static @Nullable ReferenceType argumentType(TypeArgument argument) {
    if (argument instanceof ReferenceArgument) {
      return ((ReferenceArgument) argument).getReferenceType();
    }
    if (argument instanceof WildcardArgument) {
      ParameterBound bound = ((WildcardArgument) argument).getTypeBound();
      return bound instanceof ReferenceBound ? ((ReferenceBound) bound).getBoundType() : null;
    }
    return null;
  }

  /**
   * Returns true if the given lower bound is a subtype of the given type, or if the lower bound is
   * a type variable that the substitution does not map and that can be instantiated by the given
   * type. For example, consider the capture variable of {@code ? super T} in {@code
   * Collections.sort(List<T>, Comparator<? super T>)}, before {@code T} is chosen. Its lower bound
   * {@code T} is not a subtype of {@code String}, but {@code T} can be chosen as {@code String}, so
   * {@code Comparator<String>} instantiates {@code Comparator<? super T>}.
   *
   * @param lowerBound a lower bound of a type variable
   * @param type the type that would instantiate the type variable
   * @param substitution the substitution that maps the type variable to {@code type}
   * @return true if {@code lowerBound} is, or can be chosen to be, a subtype of {@code type}
   */
  private static boolean isOrCanBeLowerBound(
      ParameterBound lowerBound, ReferenceType type, Substitution substitution) {
    if (lowerBound.isLowerBound(type, substitution)) {
      return true;
    }
    if (type.isVariable()) {
      return false;
    }
    ParameterBound substitutedBound = lowerBound.substitute(substitution);
    if (!(substitutedBound instanceof ReferenceBound)) {
      return false;
    }
    ReferenceType boundType = ((ReferenceBound) substitutedBound).getBoundType();
    return boundType.isVariable() && ((TypeVariable) boundType).canBeInstantiatedBy(type);
  }

  @Override
  public boolean isReferenceType() {
    return true;
  }

  /**
   * {@inheritDoc}
   *
   * <p>For {@link ReferenceType}, returns true if {@code otherType} is {@code Object}, or if {@code
   * otherType} is a type variable and this type is a subtype of the variable's lower bound, as
   * {@code String} is a subtype of a capture variable of {@code ? super String}.
   */
  @Override
  public boolean isSubtypeOfOrEqualTo(Type otherType) {
    if (otherType == null) {
      throw new IllegalArgumentException("isSubtypeOfOrEqualTo: argument may not be null");
    }

    if (super.isSubtypeOfOrEqualTo(otherType)) {
      return true;
    }

    if (otherType.isObject()) {
      return true;
    }

    if (otherType.isVariable()) {
      // The resolved lower bound is a ReferenceBound even if the lower bound is lazy, as for the
      // capture of `? super List<T>` where `T extends Comparable<T>`.
      ParameterBound lowerBound = ((TypeVariable) otherType).getResolvedLowerTypeBound();
      if (lowerBound instanceof ReferenceBound) {
        ReferenceType lowerBoundType = ((ReferenceBound) lowerBound).getBoundType();
        return !lowerBoundType.equals(JavaTypes.NULL_TYPE)
            && this.isSubtypeOfOrEqualTo(lowerBoundType);
      }
    }
    return false;
  }
}
