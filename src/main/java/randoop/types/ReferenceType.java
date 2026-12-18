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
    // The types must be identical, including the enclosing types of member classes at any depth,
    // as in List<Outer<X>.Inner<Integer>>.  InstantiatedType.equals ignores enclosing types, so
    // Outer<String>.Inner<Integer> equals Outer<X>.Inner<Integer>, but the empty substitution would
    // not instantiate X.  Otherwise the substitution for a generic goal type must map X, which
    // argument matching does.  Copies of a type variable with different bounds are equal, but not
    // identical; one need not be within the bounds of the other.  TypeVariable.areIdentical
    // compares the enclosing types of member classes, and it treats the two representations of the
    // generic form of a class, a GenericClassType and its identity instantiation, as identical,
    // also as the component type of an array type such as List<E>[].  It compares enclosing types
    // structurally, so it distinguishes an owner that contains a copy of a type parameter with
    // other bounds, as in Outer<Tcopy>.Inner, at the top level or within a type argument, as in
    // List<Outer<Tcopy>.Inner>.
    if (TypeVariable.areIdentical(instantiatedType, goalType)) {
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
   * Returns the substitution that maps {@code variable} to {@code type}, if {@code type} is within
   * the bounds of {@code variable} when the type variables in those bounds are instantiated as
   * {@code context} maps them; otherwise returns null. For example, for {@code <A, X extends A>}
   * and the context {@code [A := CharSequence]}, the result for {@code X} and {@code String} is
   * {@code [X := String]}.
   *
   * @param type the type that would instantiate {@code variable}
   * @param variable a type variable
   * @param context a substitution that maps type variables in the bounds of {@code variable}
   * @return the substitution that maps {@code variable} to {@code type}, or null
   */
  /*package*/ static @Nullable Substitution getInstantiatingSubstitutionInContext(
      ReferenceType type, TypeVariable variable, Substitution context) {
    Substitution substitution = context.withMapping(variable, type);
    if (isOrCanBeLowerBound(variable.getLowerTypeBound(), type, substitution)
        && variable.getUpperTypeBound().isUpperBound(type, substitution)) {
      return new Substitution(variable, type);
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
