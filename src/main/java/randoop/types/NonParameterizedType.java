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
      result.setEnclosingType(enclosing);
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
    result.setEnclosingType(convertedEnclosingType);
    return result;
  }

  /**
   * {@inheritDoc}
   *
   * <p>The interfaces of a raw type, or of a member class of a raw type, such as {@code
   * Outer.ListOfT} for raw {@code Outer}, are erased (JLS section 4.8).
   */
  @Override
  public List<ClassOrInterfaceType> getInterfaces() {
    if (this.isRawtype()) {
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
   * Returns the type for a supertype that a class declares, given by reflection. A supertype that
   * reflection gives as a {@link Class} is a raw type, or is a member class of a raw type, as
   * {@code Outer.Inner} is in {@code class Child extends Outer.Inner}, where {@code Outer} is
   * generic. The enclosing type of the result is then the raw type {@code Outer}, rather than the
   * generic form {@code Outer<T>} that {@link ClassOrInterfaceType#forType(java.lang.reflect.Type)}
   * gives it, so that the supertypes of the result are erased.
   *
   * @param type a declared supertype of a class, as reflection gives it
   * @return the type for {@code type}
   */
  private static ClassOrInterfaceType forDeclaredSupertype(java.lang.reflect.Type type) {
    ClassOrInterfaceType result = forType(type);
    return type instanceof Class<?> ? result.getRawtype() : result;
  }

  /**
   * Returns the Randoop type for a direct supertype of this type's class. For a member class, such
   * as {@code Outer<String>.Inner}, the supertype is instantiated by the type arguments of the
   * enclosing types. A type argument that is a wildcard, as in {@code Outer<?>.Inner}, is
   * substituted as by {@link GenericClassType#substituteIntoSupertype}: for {@code Inner extends
   * ArrayList<T[]>}, the superclass of {@code Outer<?>.Inner} is {@code ArrayList<? extends
   * Object[]>}. If the substitution for the enclosing types maps each type variable to itself, as
   * for the generic form {@code Outer<T>.Inner}, the result is the type that {@link
   * #forDeclaredSupertype} returns, without substitution. The test is not {@link #isGenericForm()},
   * which is also true if the enclosing type has a copy of {@code T} with other bounds; the
   * substitution must put that copy in the result.
   *
   * @param supertype a direct supertype of this type's class, from {@code getGenericSuperclass()}
   *     or {@code getGenericInterfaces()}
   * @param substitution the result of {@link #getEnclosingTypeSubstitution()}
   * @return the Randoop type for {@code supertype}
   */
  private ClassOrInterfaceType forSupertype(
      java.lang.reflect.Type supertype, Substitution substitution) {
    ClassOrInterfaceType result = forDeclaredSupertype(supertype);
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
    // A local or anonymous class is not a member of the raw type of its enclosing class, though
    // isMemberClass() is true for one that is not in a static context.
    if (this.isMemberClass() && runtimeType.isMemberClass()) {
      // Special case: non-parameterized member classes can still carry type variables from
      // their enclosing type. Rawifying only the member class is not enough.
      ClassOrInterfaceType enclosing = enclosingType;
      // The raw type of a ParameterizedType enclosing type, such as Middle in
      // Outer<T>.Middle<U>.Inner, is NonParameterizedType.forClass, whose own enclosing type is the
      // generic class Outer<T>.  Taking the raw type of that again erases the enclosing types at
      // every level, giving Outer.Middle.Inner.  The raw type of a NonParameterizedType enclosing
      // type already has erased enclosing types at every level, so a second call would only
      // traverse them again, which would double the work at each level of nesting.
      NonParameterizedType rawEnclosingType = enclosing.getRawtype();
      if (enclosing instanceof ParameterizedType) {
        rawEnclosingType = rawEnclosingType.getRawtype();
      }
      if (!enclosing.equals(rawEnclosingType)) {
        NonParameterizedType rawType = new NonParameterizedType(runtimeType);
        rawType.setEnclosingType(rawEnclosingType);
        return rawType;
      }
    }
    return this;
  }

  /**
   * Returns the list of rawtypes for the direct interfaces for this type. These are the erasures of
   * the direct interfaces (JLS section 4.8): a member interface of a generic class is a member of
   * the raw type of that class.
   *
   * @return the list of rawtypes for the direct interfaces of this type
   */
  private List<ClassOrInterfaceType> getRawTypeInterfaces() {
    return CollectionsPlume.mapList(
        (Class<?> c) -> NonParameterizedType.forClass(c).getRawtype(), runtimeType.getInterfaces());
  }

  @Pure
  @Override
  public Class<?> getRuntimeClass() {
    return runtimeType;
  }

  /**
   * {@inheritDoc}
   *
   * <p>The superclass of a raw type, or of a member class of a raw type, such as {@code
   * Outer.ListOfT} for raw {@code Outer}, is erased (JLS section 4.8). The erasure of a member
   * class of a generic class, such as {@code Outer.Inner}, has the raw type {@code Outer} as its
   * enclosing type.
   */
  @Override
  public @Nullable ClassOrInterfaceType getSuperclass() {
    if (this.isRawtype()) {
      // The superclass of a raw type is the erasure of its declared superclass (JLS section 4.8).
      // If that is a member class of a generic class, such as Outer<String>.Inner, then the erasure
      // is a member of the raw type Outer, whose supertypes are erased too.
      Class<?> superclass = this.runtimeType.getSuperclass();
      if (superclass == null) {
        return null;
      }
      // The superclass of a raw type is erased.  For a member class, such as Inner in
      // `class Sub<U> extends Outer<String>.Inner`, the erasure has a raw enclosing type, Outer.
      // forClass gives it the generic form Outer<T> instead, which Outer<?> contains, so raw Sub
      // would be a subtype of Outer<?>.Inner.  getRawtype() erases the enclosing types.
      return forClass(superclass).getRawtype();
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
   *
   * <p>Also returns true if this type is a member of a parameterized type and an unchecked
   * conversion applies. For example, {@code Outer<String>.Inner} is assignable from raw {@code
   * Outer.Inner}, and from {@code Sub} if {@code class Sub extends Outer.Inner}.
   */
  @Override
  public boolean isAssignableFrom(Type sourceType) {
    // check identity and reference widening
    if (super.isAssignableFrom(sourceType)) {
      return true;
    }

    // unchecked conversion
    if (this.isParameterized()
        && sourceType instanceof ClassOrInterfaceType
        && ((ClassOrInterfaceType) sourceType).hasRawSupertype(this.getRuntimeClass())) {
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

  /**
   * {@inheritDoc}
   *
   * <p>A class that declares type parameters is raw. So is a member class (not a static nested
   * class) of a raw type, such as {@code Inner} in raw {@code Outer}, which {@link #getRawtype()}
   * returns for {@code Outer<T>.Inner} (JLS section 4.8). The supertypes of a raw type are erased.
   * A local or anonymous class is not a member class, so it is not raw because its enclosing class
   * is.
   */
  @Override
  public boolean isRawtype() {
    return runtimeType.getTypeParameters().length > 0
        || (isMemberClass() && runtimeType.isMemberClass() && enclosingType.isRawtype());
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
   * <p>A supertype of this type that is a parameterized type, such as {@code Supplier<String>} for
   * a class that implements {@code Supplier<String>}, is compared to {@code otherType} by
   * containment of type arguments, so the class is a subtype of {@code Supplier<?>}.
   *
   * <p>A member class with no type parameters of its own is a subtype of a member class of the same
   * class whose enclosing type is a supertype of this type's enclosing type; that is, the enclosing
   * types are related by containment of their type arguments. For example, {@code
   * Outer<String>.Inner} is a subtype of {@code Outer<? extends CharSequence>.Inner}, but not of
   * {@code Outer<Long>.Inner}; and {@code Outer<Integer>.Inner} is a subtype of {@code Outer<?
   * extends Number>.Inner}, but not of {@code Outer<String>.Inner}. Likewise, a supertype of this
   * type that is a member class of another class is compared by the subtyping of enclosing types.
   */
  @Override
  public boolean isSubtypeOfOrEqualTo(Type otherType) {
    if (super.isSubtypeOfOrEqualTo(otherType)) {
      return true;
    }
    // A member class of a raw type, such as `Outer.Inner` for raw `Outer`, is raw (JLS section
    // 4.8), though isRawtype() is false for it if it declares no type parameters.  Its supertypes
    // are erased, so they are not compared by containment of type arguments.
    boolean isRawOrMemberOfRaw = isRawOrMemberOfRaw();
    if (!isRawOrMemberOfRaw && otherType instanceof InstantiatedType) {
      // The superclass and interface search in super.isSubtypeOfOrEqualTo compares parameterized
      // supertypes by equality.
      InstantiatedType superType =
          getMatchingSupertype(((InstantiatedType) otherType).getGenericClassType());
      if (superType != null && superType.isSubtypeOfOrEqualTo(otherType)) {
        return true;
      }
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
    // The raw type of a class, which is its erasure, is a supertype of every type of that class
    // (JLS section 4.10.2).  So is a member class of a raw type, such as Outer.Middle.Inner, which
    // is the erasure of Outer<T>.Middle<U>.Inner.  Comparing the enclosing types below would
    // compare Outer<T>.Middle<U> with raw Outer.Middle, which InstantiatedType.isSubtypeOfOrEqualTo
    // does not recognize as a supertype, because the raw type of Outer<T>.Middle<U> keeps the
    // enclosing type Outer<T>.
    if (otherClassType.isRawOrMemberOfRaw()) {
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
