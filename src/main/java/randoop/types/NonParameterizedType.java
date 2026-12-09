package randoop.types;

import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;
import org.plumelib.util.CollectionsPlume;

/**
 * {@code NonParameterizedType} represents a non-parameterized class, interface, enum, or the
 * rawtype of a generic class. It is a wrapper for a {@link Class} object, which is a runtime
 * representation of a type.
 */
public class NonParameterizedType extends ClassOrInterfaceType {

  /** The runtime class of this simple type. */
  private final Class<?> runtimeType;

  /** A cache of all NonParameterizedTypes that have been created. */
  private static final Map<Class<?>, NonParameterizedType> cache = new HashMap<>();

  /**
   * Create a {@link NonParameterizedType} object for the runtime class.
   *
   * @param runtimeType the runtime class for the type
   * @return a NonParameterizedType for the argument
   */
  public static NonParameterizedType forClass(Class<?> runtimeType) {
    // This cannot be
    //   return cache.computeIfAbsent(runtimeType, NonParameterizedType::new);
    // because NonParameterizedType::new side-effects `cache`.  It does so by calling
    // ClassOrInterfaceType.forClass which may call back into NonParameterizedType.

    NonParameterizedType cached = cache.get(runtimeType);
    if (cached == null) {
      cached = new NonParameterizedType(runtimeType);
      cache.put(runtimeType, cached);
    }
    return cached;
  }

  /**
   * Create a {@link NonParameterizedType} object for the runtime class.
   *
   * @param runtimeType the runtime class for the type
   */
  public NonParameterizedType(Class<?> runtimeType) {
    super();
    assert !runtimeType.isPrimitive() : "must be reference type, got " + runtimeType.getName();
    this.runtimeType = runtimeType;
    Class<?> enclosingClass = runtimeType.getEnclosingClass();
    if (enclosingClass != null) {
      this.enclosingType = ClassOrInterfaceType.forClass(enclosingClass);
    }
  }

  /**
   * {@inheritDoc}
   *
   * @return true if the runtime types are the same, false otherwise
   */
  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof NonParameterizedType)) {
      return false;
    }
    NonParameterizedType other = (NonParameterizedType) obj;
    return super.equals(obj) && this.runtimeType.equals(other.runtimeType);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(runtimeType);
  }

  @Override
  public NonParameterizedType substitute(Substitution substitution) {
    ClassOrInterfaceType enclosing = substituteEnclosingType(substitution);
    if (sameType(enclosing, enclosingType)) {
      return this;
    }
    NonParameterizedType result = new NonParameterizedType(this.runtimeType);
    if (isMemberClass()) {
      result.enclosingType = enclosing;
    }
    return result;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Does not side-effect this type, which can be shared: for example, {@link #forClass} caches
   * it, and {@link #substitute} can return it. If capture conversion changes the enclosing type of
   * this member class, then the result is a new type.
   */
  @Override
  public NonParameterizedType applyCaptureConversion() {
    if (!isMemberClass()) {
      return this;
    }
    ClassOrInterfaceType convertedEnclosingType = enclosingType.applyCaptureConversion();
    if (sameType(convertedEnclosingType, enclosingType)) {
      return this;
    }
    // Convert into a new object, so that this type, such as Outer<?>.Inner, retains its wildcard.
    NonParameterizedType result = new NonParameterizedType(this.runtimeType);
    result.enclosingType = convertedEnclosingType;
    return result;
  }

  @Override
  public List<ClassOrInterfaceType> getInterfaces() {
    if (this.isRawOrMemberOfRaw()) {
      return this.getRawTypeInterfaces();
    }
    return getGenericInterfaces();
  }

  /**
   * Returns the list of direct interfaces for this class. For a member class, such as {@code
   * Outer<Integer>.Inner}, this method instantiates the interfaces by the type arguments of the
   * enclosing types.
   *
   * @return the list of direct interfaces for this class or interface type
   */
  private List<ClassOrInterfaceType> getGenericInterfaces() {
    // Compute the substitution once, rather than once per interface.
    Substitution substitution = getEnclosingTypeSubstitution();
    return CollectionsPlume.mapList(
        (java.lang.reflect.Type supertype) -> forSupertype(supertype, substitution),
        runtimeType.getGenericInterfaces());
  }

  /**
   * Returns the Randoop type for a direct supertype of this type's class. For a member class, such
   * as {@code Outer<String>.Inner}, the supertype is instantiated by the type arguments of the
   * enclosing types. A type argument that is a wildcard, as in {@code Outer<?>.Inner}, is
   * substituted as by {@link GenericClassType#substituteIntoSupertype}: for {@code Inner extends
   * ArrayList<T[]>}, the superclass of {@code Outer<?>.Inner} is {@code ArrayList<? extends
   * Object[]>}. If the substitution for the enclosing types maps each type variable to itself, as
   * for the generic form {@code Outer<T>.Inner}, the result is the type that {@link
   * ClassOrInterfaceType#forType} returns: substituting would change only the representation of the
   * generic-form enclosing type, making the result unequal to the canonical type. The test is not
   * {@link #isGenericForm()}, which is also true if the enclosing type has a copy of {@code T} with
   * other bounds; the substitution must put that copy in the result.
   *
   * @param supertype a direct supertype of this type's class, from {@code getGenericSuperclass()}
   *     or {@code getGenericInterfaces()}
   * @param substitution the result of {@link #getEnclosingTypeSubstitution()}
   * @return the Randoop type for {@code supertype}
   */
  private ClassOrInterfaceType forSupertype(
      java.lang.reflect.Type supertype, Substitution substitution) {
    ClassOrInterfaceType result = forType(supertype);
    if (!isMemberClass() || enclosingType == null) {
      return result;
    }
    if (substitution.mapsEveryVariableToItself()) {
      return result;
    }
    return GenericClassType.substituteIntoSupertype(result, substitution);
  }

  @Override
  public NonParameterizedType getRawtype() {
    if (this.isMemberClass()) {
      // Special case: non-parameterized member classes can still carry type variables from
      // their enclosing type. Rawifying only the member class is not enough.
      NonParameterizedType rawEnclosingType = enclosingType.getRawtype();
      if (!enclosingType.equals(rawEnclosingType)) {
        NonParameterizedType rawType = new NonParameterizedType(runtimeType);
        rawType.enclosingType = rawEnclosingType;
        return rawType;
      }
    }
    return this;
  }

  /**
   * Returns true if this type is a raw type (JLS section 4.8), whose supertypes are the erasures of
   * the declared supertypes. That is, this type is the rawtype of a generic class, or it is a
   * member class of a raw type, such as raw {@code Outer.Inner} for {@code class Outer<T> { class
   * Inner extends ArrayList<T> {} }}. {@link #isRawtype()} is false for raw {@code Outer.Inner},
   * because {@code Inner} has no type parameters of its own. A local or anonymous class is not a
   * member class, so its supertypes are not erased even if its enclosing class is raw.
   *
   * @return true if this type is the rawtype of a generic class or a member class of a raw type
   */
  private boolean isRawOrMemberOfRaw() {
    if (isRawtype()) {
      return true;
    }
    ClassOrInterfaceType enclosing = getEnclosingType();
    return enclosing instanceof NonParameterizedType
        && ((NonParameterizedType) enclosing).isRawOrMemberOfRaw();
  }

  /**
   * Returns the list of rawtypes for the direct interfaces for this type.
   *
   * @return the list of rawtypes for the direct interfaces of this type
   */
  private List<ClassOrInterfaceType> getRawTypeInterfaces() {
    return CollectionsPlume.mapList(NonParameterizedType::forClass, runtimeType.getInterfaces());
  }

  @Pure
  @Override
  public Class<?> getRuntimeClass() {
    return runtimeType;
  }

  @Override
  public @Nullable ClassOrInterfaceType getSuperclass() {
    if (this.isRawOrMemberOfRaw()) {
      Class<?> superclass = this.runtimeType.getSuperclass();
      // forClass gives a member class its generic enclosing type, as in Outer<T>.Parent, so
      // getRawtype() is needed to erase it to raw Outer.Parent.
      return superclass == null ? null : forClass(superclass).getRawtype();
    } else {
      java.lang.reflect.Type supertype = this.runtimeType.getGenericSuperclass();
      return supertype == null ? null : forSupertype(supertype, getEnclosingTypeSubstitution());
    }
  }

  @Override
  public boolean isAbstract() {
    return Modifier.isAbstract(Modifier.classModifiers() & runtimeType.getModifiers());
  }

  /**
   * {@inheritDoc}
   *
   * <p>Specifically checks for <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-5.html#jls-5.1.7">boxing
   * conversion (section 5.1.7)</a>
   */
  @Override
  public boolean isAssignableFrom(Type sourceType) {
    // check identity and reference widening
    if (super.isAssignableFrom(sourceType)) {
      return true;
    }

    // otherwise, check for boxing conversion
    return sourceType.isPrimitive()
        && !sourceType.isVoid() // JLS doesn't say so, void is primitive
        && this.isAssignableFrom(((PrimitiveType) sourceType).toBoxedPrimitive());
  }

  @Override
  public boolean isBoxedPrimitive() {
    return PrimitiveTypes.isBoxedPrimitive(this.getRuntimeClass());
  }

  @Override
  public boolean isEnum() {
    // Return true if the run-time type is an enum type or is an enum constant.
    if (runtimeType.isEnum()) {
      return true;
    }
    // An enum constant is represented (by the javac compiler) as a subclass of an enum type.
    Class<?> superClass = getRuntimeClass().getSuperclass();
    return superClass != null && superClass.isEnum();
  }

  /**
   * {@inheritDoc}
   *
   * <p>For a {@link NonParameterizedType}, if this type instantiates the {@code otherType}, which
   * is a {@link ClassOrInterfaceType} by {@link
   * ClassOrInterfaceType#isInstantiationOf(ReferenceType)} also checks that runtime classes are
   * equal. This allows for proper matching of member classes that are of {@link
   * NonParameterizedType}: {@code Outer<String>.Plain} instantiates {@code Outer<T>.Plain} but not
   * {@code Outer<T>.Generic<U>}, though its enclosing type instantiates that of each.
   */
  @Override
  public boolean isInstantiationOf(ReferenceType otherType) {
    boolean instantiationOf = super.isInstantiationOf(otherType);
    if ((otherType instanceof ClassOrInterfaceType)) {
      return instantiationOf && this.runtimeClassIs(otherType.getRuntimeClass());
    }
    return instantiationOf;
  }

  @Override
  public boolean isGenericForm() {
    return !isRawtype() && super.isGenericForm();
  }

  @Override
  public boolean isInterface() {
    return runtimeType.isInterface();
  }

  @Override
  public boolean isRawtype() {
    return runtimeType.getTypeParameters().length > 0;
  }

  @Override
  public boolean isStatic() {
    return Modifier.isStatic(runtimeType.getModifiers() & Modifier.classModifiers());
  }

  /**
   * {@inheritDoc}
   *
   * <p>Also returns true if {@code otherType} is the generic form of this type's class (see {@link
   * ClassOrInterfaceType#isGenericForm()}). For example, raw {@code List} is a subtype of {@code
   * List<E>}, and {@code Outer<String>.Inner} is a subtype of {@code Outer<T>.Inner}. This is not a
   * JLS subtyping rule. Raw {@code List} is not a subtype of any other parameterized type, such as
   * {@code List<T>} for a type variable {@code T}; it is assignable to such a parameterized type
   * only by unchecked conversion.
   *
   * <p>A member class with no type parameters of its own is a subtype of a member class of the same
   * class whose enclosing type is a supertype of this type's enclosing type; that is, the enclosing
   * types are related by containment of their type arguments. For example, {@code
   * Outer<String>.Inner} is a subtype of {@code Outer<? extends CharSequence>.Inner}, but not of
   * {@code Outer<Long>.Inner}; and {@code Outer<Integer>.Inner} is a subtype of {@code Outer<?
   * extends Number>.Inner}, but not of {@code Outer<String>.Inner}.
   */
  @Override
  public boolean isSubtypeOfOrEqualTo(Type otherType) {
    if (super.isSubtypeOfOrEqualTo(otherType)) {
      return true;
    }
    if (!(otherType instanceof ClassOrInterfaceType)) {
      return false;
    }
    ClassOrInterfaceType otherClassType = (ClassOrInterfaceType) otherType;
    if (!otherType.runtimeClassIs(runtimeType)) {
      // super.isSubtypeOfOrEqualTo has searched the superclasses of this type, including one of the
      // class of a member class otherType, as for `class Child extends Outer<String>.Inner` and
      // Outer<?>.Inner; see ClassOrInterfaceType.isSubclassOf.
      return false;
    }
    if (otherClassType.isGenericForm()) {
      return true;
    }
    // As in InstantiatedType.isSubtypeOfOrEqualTo, the enclosing types are of the same class, so
    // subtyping between them is containment of their type arguments.  An InstantiatedType of this
    // class, such as Outer<String>.GenericInner<Integer>, is not a supertype of a rawtype.
    if (this.isRawtype()
        || !(otherClassType instanceof NonParameterizedType
            && this.isMemberClass()
            && otherClassType.isMemberClass())) {
      return false;
    }
    ClassOrInterfaceType enclosing = this.enclosingType;
    ClassOrInterfaceType otherEnclosing = otherClassType.enclosingType;
    if (enclosing instanceof GenericClassType) {
      // GenericClassType.isSubtypeOfOrEqualTo accepts any instantiation of its class whose type
      // arguments are all wildcards, without checking the wildcard bounds.  The generic form
      // Outer<T> must contain T in each wildcard, so that Outer<T>.Inner is a subtype of
      // Outer<? extends Number>.Inner only if the bound of T is a subtype of Number.
      enclosing = ((GenericClassType) enclosing).toInstantiatedType();
    }
    return enclosing.isSubtypeOfOrEqualTo(otherEnclosing);
  }

  /**
   * If this type is a boxed primitive, unboxes this type and returns the primitive type.
   *
   * @return the primitive type if this is a boxed primitive
   * @throws IllegalArgumentException if this is not a boxed primitive type
   */
  public PrimitiveType toPrimitive() {
    if (this.isBoxedPrimitive()) {
      Class<?> primitiveClass = PrimitiveTypes.toUnboxedType(this.getRuntimeClass());
      return PrimitiveType.forClass(primitiveClass);
    }
    throw new IllegalArgumentException("Type must be boxed primitive");
  }
}
