package randoop.types;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

/**
 * Represents an array type as defined in JLS, Section 4.3.
 *
 * <pre>
 *   ArrayType:
 *     PrimitiveType [ ] { [ ] }
 *     ClassOrInterfaceType [ ] { [ ] }
 *     TypeVariable [ ] { [ ] }
 * </pre>
 *
 * The type preceding the rightmost set of brackets is the <i>component</i> type, while the type
 * preceding the brackets is the <i>element</i> type. An array may have components of any type.
 */
public final class ArrayType extends ReferenceType {

  /** The type of components in this array. */
  private final Type componentType;

  /** The runtime type for this array. */
  private final Class<?> runtimeClass;

  /**
   * Creates an {@code ArrayType} with the given component type and runtime class.
   *
   * @param componentType the component type
   * @param runtimeClass the runtime class
   */
  private ArrayType(Type componentType, Class<?> runtimeClass) {
    super();
    this.componentType = componentType;
    this.runtimeClass = runtimeClass;
  }

  /**
   * Creates an array type for the given {@code java.lang.reflect.Class} object.
   *
   * @param arrayClass the {@code Class} object for array type
   * @return the {@code ArrayType} for the given class object
   */
  public static ArrayType forClass(Class<?> arrayClass) {
    if (!arrayClass.isArray()) {
      throw new IllegalArgumentException("type must be an array");
    }

    Type componentType = Type.forClass(arrayClass.getComponentType());
    return new ArrayType(componentType, arrayClass);
  }

  /**
   * Creates an {@code ArrayType} from a {@code java.lang.reflect.Type} reference. First checks
   * whether reference has type {@code java.lang.reflect.GenericArrayType}, and if so performs the
   * conversion. If the reference is to a {@code Class} object, then delegates to {@link
   * #forClass(Class)}.
   *
   * @param type the {@link java.lang.reflect.Type} reference
   * @return the {@code Type} for the array type
   */
  public static ArrayType forType(java.lang.reflect.Type type) {
    if (type instanceof java.lang.reflect.GenericArrayType) {
      java.lang.reflect.GenericArrayType arrayType = (java.lang.reflect.GenericArrayType) type;
      Type componentType = Type.forType(arrayType.getGenericComponentType());
      return ofComponentType(componentType);
    }

    if ((type instanceof Class<?>) && ((Class<?>) type).isArray()) {
      @SuppressWarnings("nullness:argument") // isArray() => getComponentType() != null
      @NonNull Type componentType = Type.forType(((Class<?>) type).getComponentType());
      return ofComponentType(componentType);
    }

    throw new IllegalArgumentException("type " + type + " must be an array type");
  }

  /**
   * Creates an {@code ArrayType} for the given component type. If the component type is a type
   * variable, a wildcard, or the null type, then creates a type with an {@link Object} array as the
   * rawtype. An array type whose component type is the null type, which Java has no syntax for, can
   * result from a substitution that maps the component type of an array type to the null type. It
   * is a subtype of every array type whose component type is a reference type, and no other array
   * type is a subtype of it.
   *
   * @param componentType the component type
   * @return an {@code ArrayType} with the given component type
   */
  public static ArrayType ofComponentType(Type componentType) {
    // A wildcard has no run-time class, any more than a type variable does.  A wildcard can be the
    // component type when a supertype is instantiated by a type argument that is a wildcard, as for
    // the superclass Parent<T[]> of Outer<?>.Inner<String>, where Outer<T>.Inner<U> extends
    // Parent<T[]>.
    if (componentType instanceof ParameterType || componentType.equals(JavaTypes.NULL_TYPE)) {
      return new ArrayType(componentType, Array.newInstance(Object.class, 0).getClass());
    }
    return new ArrayType(
        componentType, Array.newInstance(componentType.getRuntimeClass(), 0).getClass());
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof ArrayType)) {
      return false;
    }
    ArrayType t = (ArrayType) obj;
    return componentType.equals(t.componentType) && runtimeClass.equals(t.runtimeClass);
  }

  @Override
  public int hashCode() {
    return Objects.hash(componentType, runtimeClass);
  }

  @Override
  public ArrayType substitute(Substitution substitution) {
    Type type = componentType.substitute(substitution);
    if (!sameType(type, componentType)) {
      return ofComponentType(type);
    } else {
      return this;
    }
  }

  /**
   * Returns the component type of this array type.
   *
   * @return the component type of this array type
   */
  public Type getComponentType() {
    return componentType;
  }

  /**
   * Returns the element type of this array type. If the component type of this array type is not an
   * array type, the element type is the component type. Otherwise, the element type is the element
   * type of the component type.
   *
   * @return the element type of this array type
   */
  public Type getElementType() {
    if (componentType.isArray()) {
      return ((ArrayType) componentType).getElementType();
    }
    return componentType;
  }

  @Override
  public String getFqName() {
    return componentType.getFqName() + "[]";
  }

  @Override
  public String getBinaryName() {
    return componentType.getBinaryName() + "[]";
  }

  @Override
  /*package*/ String getOrderingName() {
    return componentType.getOrderingName() + "[]";
  }

  @Override
  public String getSimpleName() {
    return componentType.getSimpleName() + "[]";
  }

  @Override
  @Pure
  public Class<?> getRuntimeClass() {
    return runtimeClass;
  }

  @Override
  public List<TypeVariable> getTypeParameters() {
    if (componentType.isReferenceType()) {
      return ((ReferenceType) componentType).getTypeParameters();
    } else {
      // There are usually few type parameters.
      return new ArrayList<>(2);
    }
  }

  @Override
  public boolean isArray() {
    return true;
  }

  /**
   * {@inheritDoc}
   *
   * <p>For an array type, check for assignability by reference widening. If not otherwise
   * assignable, check for unchecked conversion, which occurs when this type is {@code
   * C<T1,...,Tk>[]} and other type is {@code C[]} (i.e., the component type is the rawtype {@code
   * C}).
   */
  @Override
  public boolean isAssignableFrom(Type otherType) {
    if (super.isAssignableFrom(otherType)) {
      return true;
    }

    if (otherType.isArray() && this.componentType.isParameterized()) {
      Type otherElementType = ((ArrayType) otherType).componentType;
      return otherElementType.isRawtype()
          && otherElementType.runtimeClassIs(this.componentType.getRuntimeClass());
    }

    return false;
  }

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    return componentType.isGeneric(ignoreWildcards);
  }

  /**
   * {@inheritDoc}
   *
   * <p>This array type also instantiates an array type whose component type its own component type
   * instantiates, as {@code String[]} instantiates {@code U[]} if {@code String} is within the
   * bounds of {@code U}.
   */
  @Override
  public boolean isInstantiationOf(ReferenceType otherType) {
    if (super.isInstantiationOf(otherType)) {
      return true;
    }
    if (!(otherType instanceof ArrayType)) {
      return false;
    }
    Type otherComponentType = ((ArrayType) otherType).componentType;
    return componentType.isReferenceType()
        && otherComponentType.isReferenceType()
        && ((ReferenceType) componentType).isInstantiationOf((ReferenceType) otherComponentType);
  }

  /**
   * {@inheritDoc}
   *
   * <p>For a goal type that is an array type, returns the substitution that unifies the component
   * types, as {@code [U := String]} for this type {@code String[]} and the goal type {@code U[]}.
   */
  @Override
  public @Nullable Substitution getInstantiatingSubstitution(ReferenceType goalType) {
    Substitution substitution = super.getInstantiatingSubstitution(goalType);
    if (substitution != null || !(goalType instanceof ArrayType)) {
      return substitution;
    }
    Type goalComponentType = ((ArrayType) goalType).componentType;
    if (!(componentType.isReferenceType() && goalComponentType.isReferenceType())) {
      return null;
    }
    return ((ReferenceType) componentType)
        .getInstantiatingSubstitution((ReferenceType) goalComponentType);
  }

  /**
   * {@inheritDoc}
   *
   * <p>This method specifically uses the definition in <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.10.3">section 4.10.2
   * of JLS for JavaSE 8</a>.
   */
  @Override
  public boolean isSubtypeOfOrEqualTo(Type otherType) {
    if (super.isSubtypeOfOrEqualTo(otherType)) {
      return true;
    }

    if (otherType.equals(JavaTypes.CLONEABLE_TYPE)) {
      return true;
    }

    if (otherType.equals(JavaTypes.SERIALIZABLE_TYPE)) {
      return true;
    }

    if (otherType.isArray() && componentType.isReferenceType()) {
      ArrayType otherArrayType = (ArrayType) otherType;
      return otherArrayType.componentType.isReferenceType()
          && this.componentType.isSubtypeOfOrEqualTo(otherArrayType.componentType);
    }

    return false;
  }

  @Override
  public Type getRawtype() {
    if (!componentType.isGeneric()) {
      return this;
    }
    return new ArrayType(componentType.getRawtype(), runtimeClass);
  }

  @Override
  public boolean hasWildcard() {
    return componentType.hasWildcard();
  }

  @Override
  public boolean hasCaptureVariable() {
    return componentType.hasCaptureVariable();
  }

  /**
   * Returns true if this array type has a parameterized element type.
   *
   * @return true if the element type is parameterized; false otherwise
   */
  public boolean hasParameterizedElementType() {
    return getElementType().isParameterized();
  }

  /**
   * Returns the non-parameterized form for this array type. For instance, converts {@code
   * List<String>[]} to {@code List[]}, {@code List<String>[][]} to {@code List[][]}, and {@code
   * int[]} to {@code int[]}.
   *
   * @return the non-parameterized form of this array type
   */
  public ArrayType getRawTypeArray() {
    Type rawElementType;
    if (this.componentType.isArray()) {
      rawElementType = ((ArrayType) componentType).getRawTypeArray();
    } else if (this.componentType.isClassOrInterfaceType()) {
      rawElementType = ((ClassOrInterfaceType) componentType).getRawtype();
    } else {
      return this;
    }
    return ofComponentType(rawElementType);
  }

  /**
   * Returns the number of dimensions of this array type. For instance, {@code int[]} has 1
   * dimension and {@code String[][]} has 2.
   *
   * @return the number of dimensions of this array type
   */
  public int getDimensions() {
    int dimensions = 1;
    if (componentType.isArray()) {
      dimensions += ((ArrayType) componentType).getDimensions();
    }
    return dimensions;
  }
}
