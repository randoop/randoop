package randoop.types;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;
import org.plumelib.util.StringsPlume;

/**
 * Represents a class or interface type as defined in JLS Section 4.3.
 *
 * <p>This abstract class corresponds to this grammar production in the JLS:
 *
 * <pre>
 *   ClassOrInterfaceType:
 *     ClassType
 *     InterfaceType
 * </pre>
 *
 * InterfaceType is syntactically the same as ClassType. Therefore, {@code ClassType} and {@code
 * InterfaceType} do not exist as subclasses of this class. Rather, the subclasses of this type
 * distinguish between types with parameters ({@link ParameterizedType}), and types without ({@link
 * NonParameterizedType}).
 */
public abstract class ClassOrInterfaceType extends ReferenceType {

  /** Set to true to enable debug output to standard out. */
  private static boolean debug = false;

  /**
   * The enclosing type. Non-null if and only if this is a nested type (either a member type or a
   * nested static type). Each constructor of a subclass sets it to the type of the enclosing class,
   * as {@link #forClass} returns it. For a generic enclosing class, that is the generic form of the
   * enclosing class, such as {@code Outer<T>} for {@code Outer<T>.Inner}. Other code replaces it by
   * a type with type arguments, such as {@code Outer<String>}. So each type has a single
   * representation, and {@link #equals} can compare the enclosing types. Code other than those
   * constructors sets it with {@link #setEnclosingType}.
   */
  protected @Nullable ClassOrInterfaceType enclosingType = null;

  /** Creates a ClassOrInterfaceType. */
  public ClassOrInterfaceType() {
    super();
  }

  /**
   * Translates a {@code Class} object that represents a class or interface into a {@code
   * ClassOrInterfaceType} object. If the object has parameters, then delegates to {@link
   * ParameterizedType#forClass(Class)}. Otherwise, creates a {@link NonParameterizedType} object
   * from the given object.
   *
   * @param classType the class type to translate
   * @return the {@code ClassOrInterfaceType} object created from the given class type
   */
  public static ClassOrInterfaceType forClass(Class<?> classType) {
    if (classType.isArray() || classType.isPrimitive()) {
      throw new IllegalArgumentException("type must be a class or interface, got " + classType);
    }

    if (classType.getTypeParameters().length > 0) {
      return ParameterizedType.forClass(classType);
    } else {
      return NonParameterizedType.forClass(classType);
    }
  }

  /**
   * Creates a {@code ClassOrInterfaceType} object for a given {@code java.lang.reflect.Type}
   * reference. If type is a {@code java.lang.reflect.ParameterizedType}, then calls {@link
   * ParameterizedType#forType(java.lang.reflect.Type)}; but for a non-generic member class of a
   * generic class, as in {@code Outer<String>.Inner}, creates a {@link NonParameterizedType} whose
   * enclosing type is the owner type unless the owner type is in declaration form (see {@link
   * #isDeclarationForm}). Otherwise, if type is a {@code Class} object, creates a {@link
   * NonParameterizedType}.
   *
   * @param type the type reference
   * @return the {@code ClassOrInterfaceType} object for the given type
   */
  public static ClassOrInterfaceType forType(java.lang.reflect.Type type) {

    if (type instanceof java.lang.reflect.ParameterizedType) {
      java.lang.reflect.ParameterizedType t = (java.lang.reflect.ParameterizedType) type;
      // A member class with no type parameters of its own, such as Outer<String>.Inner, shows up
      // as a ParameterizedType whose owner type supplies the type arguments.  Its enclosing type is
      // the owner type, Outer<String>, rather than the generic form Outer<T> that forClass would
      // give it.
      Class<?> rawType = (Class<?>) t.getRawType();
      if (rawType.getTypeParameters().length > 0) {
        // ParameterizedType.forType converts the owner type, such as Outer<E> in
        // Outer<E>.Inner<String>, to the enclosing type of the result.
        return ParameterizedType.forType(t);
      }
      // The enclosing type of the result, converted from the owner type, such as Outer<E> in
      // Outer<E>.Inner or Outer<E>.Middle<String> in Outer<E>.Middle<String>.Inner.  It is null if
      // the owner type supplies no type arguments or is the generic form of its class.  Use the
      // owner type rather than the enclosing class, because the owner type's type arguments may
      // differ from the enclosing class's type parameters.  For example, in
      // `<E> void m(Outer<E>.Inner inner)`, the owner type is `Outer<E>` where `E` is the method's
      // type parameter, not the type parameter declared by `Outer`.
      ClassOrInterfaceType ownerClassType = null;
      java.lang.reflect.ParameterizedType ownerType = convertedOwnerType(t);
      if (ownerType != null) {
        ownerClassType = forType(ownerType);
      }
      if (ownerClassType == null) {
        // The result is the generic form of the member class.  Use forClass, whose enclosing type
        // is the GenericClassType, so that the result is equal to forClass(rawType).
        return forClass(rawType);
      }
      return forMemberClass(rawType, ownerClassType);
    }

    if (type instanceof Class<?>) {
      Class<?> classType = (Class<?>) type;
      // if the type is generic, forcing the type to be a parameterized type can result in errors
      // because type parameters will be from the class declaration rather than the context of
      // the type in the code.  In this case, it is possible to have two distinct
      // java.lang.reflect.TypeVariables that represent the same type parameter.
      //
      return new NonParameterizedType(classType);
    }

    throw new IllegalArgumentException("Unable to create class type from type " + type);
  }

  /**
   * Returns true if the given type is the form of its class that the class declaration denotes: the
   * type arguments of the type and of each of its owner types are the type parameters declared by
   * the corresponding class. For example, {@code Outer<T>.Middle} is, where {@code T} is the type
   * parameter declared by {@code Outer}, but {@code Outer<U>.Middle} and {@code Outer<String>} are
   * not.
   *
   * @param type a parameterized type
   * @return true if {@code type} and its owner types have their declared type parameters as type
   *     arguments
   */
  private static boolean isDeclarationForm(java.lang.reflect.ParameterizedType type) {
    if (!Arrays.equals(
        type.getActualTypeArguments(), ((Class<?>) type.getRawType()).getTypeParameters())) {
      return false;
    }
    java.lang.reflect.Type ownerType = type.getOwnerType();
    return !(ownerType instanceof java.lang.reflect.ParameterizedType)
        || isDeclarationForm((java.lang.reflect.ParameterizedType) ownerType);
  }

  /**
   * Returns the owner type of the given parameterized type that {@link #forType} converts to the
   * enclosing type of its result. That is the owner type of a member class (not a static nested
   * class) if the owner type is parameterized and is not in declaration form (see {@link
   * #isDeclarationForm}), as {@code Outer<String>} is for {@code Outer<String>.Inner} and for
   * {@code Outer<String>.GenericInner<Integer>}.
   *
   * <p>The owner types must be checked transitively: in {@code Outer<U>.Middle.Inner}, the owner
   * type {@code Outer<U>.Middle} has no type arguments of its own, but {@code Outer<U>} does.
   *
   * @param type a parameterized type
   * @return the owner type that {@link #forType} converts for {@code type}, or null if there is
   *     none
   */
  /*package*/ static java.lang.reflect.@Nullable ParameterizedType convertedOwnerType(
      java.lang.reflect.ParameterizedType type) {
    Class<?> rawType = (Class<?>) type.getRawType();
    java.lang.reflect.Type ownerType = type.getOwnerType();
    // Whether the owner type is in declaration form is determined from the reflection type,
    // because converting it and calling isGenericForm() would create the type parameters of its
    // class.  That recurses without end if this type occurs in the bound of one of them, as in
    // `class Outer<T extends Comparable<Outer<?>.Inner>>`.
    if (ownerType instanceof java.lang.reflect.ParameterizedType
        && !java.lang.reflect.Modifier.isStatic(rawType.getModifiers())
        && !isDeclarationForm((java.lang.reflect.ParameterizedType) ownerType)) {
      return (java.lang.reflect.ParameterizedType) ownerType;
    }
    return null;
  }

  /**
   * Returns the owner type of the given parameterized type that determines the enclosing type of
   * the result of {@link #forType}: the owner type of a member class (not a static nested class),
   * if the owner type is parameterized, as {@code Outer<String>} is for {@code Outer<String>.Inner}
   * and for {@code Outer<String>.GenericInner<Integer>}. It includes the owner types returned by
   * {@link #convertedOwnerType}, and also an owner type in declaration form, such as {@code
   * Outer<T>} for {@code Outer<T>.Inner} or for {@code Outer<T>.GenericInner<String>}. The
   * conversion converts such an owner type to the enclosing type of its result, so the type
   * variables in it are type variables of the result.
   *
   * @param type a parameterized type
   * @return the owner type that determines the enclosing type of the conversion of {@code type}, or
   *     null if there is none
   */
  /*package*/ static java.lang.reflect.@Nullable ParameterizedType enclosingOwnerType(
      java.lang.reflect.ParameterizedType type) {
    Class<?> rawType = (Class<?>) type.getRawType();
    java.lang.reflect.Type ownerType = type.getOwnerType();
    if (ownerType instanceof java.lang.reflect.ParameterizedType
        && !java.lang.reflect.Modifier.isStatic(rawType.getModifiers())) {
      return (java.lang.reflect.ParameterizedType) ownerType;
    }
    return null;
  }

  /**
   * Returns the type of the given member class, which has no type parameters of its own, with the
   * given enclosing type, as {@code Outer<String>.Inner} for {@code Inner} and {@code
   * Outer<String>}.
   *
   * @param memberClass a member class that has no type parameters
   * @param enclosingType the enclosing type of the result
   * @return the type of {@code memberClass} whose enclosing type is {@code enclosingType}
   */
  /*package*/ static NonParameterizedType forMemberClass(
      Class<?> memberClass, ClassOrInterfaceType enclosingType) {
    // Do not use NonParameterizedType.forClass, which returns a shared cached object.
    NonParameterizedType result = new NonParameterizedType(memberClass);
    result.setEnclosingType(enclosingType);
    return result;
  }

  /**
   * Sets the enclosing type of this type to {@code enclosingType}, but to the {@link
   * GenericClassType} of its class if {@code enclosingType} is an {@link InstantiatedType} that is
   * the generic form of its class. An example is {@code Outer<T>}, whose type argument is the type
   * parameter of {@code Outer}, as {@link ClassOrInterfaceType#forType} and substitution can
   * create. The {@link GenericClassType} is the enclosing type that the constructors set, so that
   * the generic form has a single representation.
   *
   * @param enclosingType the enclosing type of this type, or null if this type is not nested
   */
  /*package*/ final void setEnclosingType(@Nullable ClassOrInterfaceType enclosingType) {
    if (enclosingType instanceof InstantiatedType && enclosingType.isGenericForm()) {
      enclosingType = GenericClassType.forClass(enclosingType.getRuntimeClass());
    }
    this.enclosingType = enclosingType;
  }

  // This implementation is for an abstract class; subclasses do the real work.
  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof ClassOrInterfaceType)) {
      return false;
    }
    ClassOrInterfaceType otherType = (ClassOrInterfaceType) obj;
    return Objects.equals(this.enclosingType, otherType.enclosingType);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(enclosingType);
  }

  /**
   * {@inheritDoc}
   *
   * <p>This abstract method allows substitutions to be applied to {@link ClassOrInterfaceType}
   * objects without casting.
   */
  @Override
  public abstract ClassOrInterfaceType substitute(Substitution substitution);

  /**
   * Applies the substitution to the enclosing type of this type and adds the result as the
   * enclosing class of the given type.
   *
   * @param substitution the substitution to apply to the enclosing type
   * @param type the type to which resulting enclosing type is to be added; will be side-effected
   * @return the type with enclosing type added if needed
   */
  /*package*/ final ClassOrInterfaceType substitute(
      Substitution substitution, ClassOrInterfaceType type) {
    if (this.isMemberClass()) {
      type.setEnclosingType(enclosingType.substitute(substitution));
    }
    return type;
  }

  /**
   * Returns the result of applying the given substitution to the enclosing type of this type, if
   * this type is a member class. Otherwise, returns the enclosing type of this type, which is null
   * if this type is not nested. The result is the enclosing type itself if the substitution changes
   * nothing in it.
   *
   * @param substitution a substitution
   * @return the enclosing type of this type, with {@code substitution} applied if this type is a
   *     member class
   */
  /*package*/ final @Nullable ClassOrInterfaceType substituteEnclosingType(
      Substitution substitution) {
    return isMemberClass() ? enclosingType.substitute(substitution) : enclosingType;
  }

  /**
   * Returns the substitution that maps the type parameters of the classes that enclose this member
   * class to the type arguments of the enclosing types of this type. For example, for {@code
   * Outer<Integer>.Inner<String>}, where {@code Outer} declares type parameter {@code T}, the
   * result maps {@code T} to {@code Integer}. For {@code Outer<? extends Number>.Inner}, the result
   * maps {@code T} to the wildcard {@code ? extends Number}. The result is empty if this type is
   * not a member class.
   *
   * <p>Applying the result to a supertype that {@code Class.getGenericSuperclass()} or {@code
   * Class.getGenericInterfaces()} returns for this type's class, with {@link
   * GenericClassType#substituteIntoSupertype}, instantiates the uses of those type parameters in
   * the supertype, including in its enclosing type.
   *
   * @return the substitution for the type parameters of the classes that enclose this type's class
   */
  /*package*/ final Substitution getEnclosingTypeSubstitution() {
    if (!isMemberClass()) {
      return Substitution.EMPTY;
    }
    return enclosingType.getTypeArgumentSubstitution();
  }

  /**
   * Returns the substitution that maps the type parameters of this type's class, and of the classes
   * that enclose it, to the type arguments of this type and of its enclosing types. For example,
   * for {@code Outer<Integer>.Inner<String>}, where {@code Outer} declares type parameter {@code T}
   * and {@code Inner} declares type parameter {@code I}, the result maps {@code T} to {@code
   * Integer} and {@code I} to {@code String}.
   *
   * @return the substitution for the type parameters of this type's class and its enclosing classes
   */
  /*package*/ Substitution getTypeArgumentSubstitution() {
    return getEnclosingTypeSubstitution();
  }

  @Override
  public abstract ClassOrInterfaceType applyCaptureConversion();

  /**
   * Applies capture conversion to the enclosing type of this type and adds the result as the
   * enclosing class of the given type.
   *
   * @param type this type with capture conversion applied; will be side-effected
   * @return the type with converted enclosing type
   */
  /*package*/ final ClassOrInterfaceType applyCaptureConversion(ClassOrInterfaceType type) {
    if (this.isMemberClass()) {
      type.setEnclosingType(enclosingType.applyCaptureConversion());
    }
    return type;
  }

  /**
   * Returns the name of this class type. Does not include package, enclosing classes, or type
   * arguments.
   *
   * @return the name of this class
   */
  @Override
  public String getSimpleName() {
    return getRuntimeClass().getSimpleName();
  }

  @Override
  public @Nullable String getCanonicalName() {
    return getRuntimeClass().getCanonicalName();
  }

  @Override
  public @Nullable String getFqName() {
    if (this.isNestedClass()) {
      if (this.isStatic()) {
        return enclosingType.getCanonicalName() + "." + this.getSimpleName();
      }
      return enclosingType.getFqName() + "." + this.getSimpleName();
    }
    return this.getCanonicalName();
  }

  @Override
  public String getBinaryName() {
    if (this.isNestedClass()) {
      if (this.isStatic()) {
        // HACK
        return enclosingType.getBinaryName().replaceAll("<[^<]*>$", "")
            + "$"
            + this.getSimpleName();
      }
      return enclosingType.getBinaryName() + "$" + this.getSimpleName();
    }
    return getRuntimeClass().getName();
  }

  @Override
  public String getUnqualifiedBinaryName() {
    String prefix = "";
    if (this.isNestedClass()) {
      prefix = enclosingType.getUnqualifiedBinaryName() + "$";
    }
    return prefix + this.getSimpleName();
  }

  /**
   * Returns the interface types directly implemented by this class or interface type. Preserves the
   * order in the reflection method {@link Class#getGenericInterfaces()}. If no interfaces are
   * implemented, then returns the empty list.
   *
   * @return the list of interfaces directly implemented by this type
   */
  public abstract List<ClassOrInterfaceType> getInterfaces();

  /**
   * Returns the package of the runtime class of this type.
   *
   * @return the package of the runtime class of this type, or null if there is none
   */
  public @Nullable Package getPackage() {
    Class<?> c = getRuntimeClass();
    if (c == null) {
      throw new IllegalArgumentException("Class " + this.toString() + " has no runtime class");
    }
    return c.getPackage();
  }

  /**
   * Returns the package part of a type name, including the final period. Returns the empty string
   * for a type in the unnamed package.
   *
   * @return the package part of a type name, or ""
   */
  /*package*/ String getPackagePrefix() {
    Package pkg = getPackage();
    if (pkg == null) {
      return "";
    } else {
      return pkg.getName() + ".";
    }
  }

  /**
   * Returns the non-parameterized form of this class type.
   *
   * @return the non-parameterized form of this class type
   */
  @Override
  public abstract NonParameterizedType getRawtype();

  /**
   * Finds the parameterized type that is a supertype of this class that also matches the given
   * generic class. For example, if {@code class C<T> implements Comparator<T>} and {@code class A
   * extends C<String>}, then when applied to {@code A}, this method would return {@code C<String>}
   * when given {@code C<T>}, and {@code Comparator<String>} when given {@code Comparator<E>}.
   * Returns null if there is no such type.
   *
   * <p>Performs a depth-first search of the supertype relation for this type. If the goal type is
   * an interface, then searches the interfaces of this type first.
   *
   * <p>For a {@link GenericClassType}, whose {@link #getSuperclass()} and {@link #getInterfaces()}
   * are erased, searches the supertypes that its class declares, as {@code
   * Outer<String>.Inner<Integer>} for {@code class Child<X> extends Outer<String>.Inner<Integer>}.
   *
   * @param goalType the generic class type
   * @return the instantiated type matching the goal type, or null
   */
  public @Nullable InstantiatedType getMatchingSupertype(GenericClassType goalType) {
    // GenericClassType.getInterfaces() and GenericClassType.getSuperclass() return the erased
    // forms of the supertypes, which are GenericClassTypes, not InstantiatedTypes:  they would
    // match goalType without supplying its type arguments, and they lose type arguments such as
    // those of Outer<Integer>.GenericInner<String> for a generic class that extends it.
    GenericClassType genericThis =
        this instanceof GenericClassType ? (GenericClassType) this : null;
    if (goalType.isInterface()) {
      List<ClassOrInterfaceType> interfaces =
          genericThis != null
              ? genericThis.getInterfaces(Substitution.EMPTY)
              : this.getInterfaces();
      for (ClassOrInterfaceType interfaceType : interfaces) {
        if (goalType.getRuntimeClass().isAssignableFrom(interfaceType.getRuntimeClass())) {
          if (interfaceType.isParameterized()) {
            InstantiatedType type = (InstantiatedType) interfaceType;
            if (type.isInstantiationOf(goalType)) {
              return (InstantiatedType) interfaceType;
            }
            InstantiatedType result = type.getMatchingSupertype(goalType);
            if (result != null) {
              return result;
            }
          } else {
            return interfaceType.getMatchingSupertype(goalType);
          }
        }
      }
    }

    ClassOrInterfaceType superclass =
        genericThis != null ? genericThis.getSuperclass(Substitution.EMPTY) : this.getSuperclass();
    if (superclass != null
        && !superclass.isObject()
        && goalType.getRuntimeClass().isAssignableFrom(superclass.getRuntimeClass())) {

      if (superclass.isInstantiationOf(goalType)) {
        return (InstantiatedType) superclass;
      }

      return superclass.getMatchingSupertype(goalType);
    }

    return null;
  }

  @Override
  public @Nullable Substitution getInstantiatingSubstitution(ReferenceType goalType) {
    Substitution superResult = getInstantiatingSubstitutionforTypeVariable(this, goalType);
    if (superResult != null) {
      return superResult;
    }
    if (goalType.isVariable()) {
      // The bounds of the type variable reject this type.
      return null;
    }

    assert goalType.isGeneric() : "goal type must be generic";

    if (!(goalType instanceof ClassOrInterfaceType)) {
      return null;
    }
    ClassOrInterfaceType goalClassType = (ClassOrInterfaceType) goalType;
    // This type, or a supertype, whose class is the goal type's class; or null if there is none.
    ClassOrInterfaceType matchingType;
    if (goalType instanceof GenericClassType) {
      matchingType = getMatchingSupertype((GenericClassType) goalType);
      if (matchingType == null && goalType.runtimeClassIs(this.getRuntimeClass())) {
        // This type is the goal type's class itself, in generic form or as a rawtype.
        matchingType = this;
      }
    } else if (goalType instanceof NonParameterizedType) {
      // The goal type is a member class of a generic class, such as Outer<E>.Inner; a
      // NonParameterizedType is generic only if it is such a type.  A member class is not an
      // interface, so only a superclass can match it.
      matchingType = getSuperclassOfClass(goalType.getRuntimeClass());
    } else if (goalType.runtimeClassIs(this.getRuntimeClass())) {
      // InstantiatedType.getInstantiatingSubstitution matches the type arguments of an
      // InstantiatedType goal type of this type's class.
      matchingType = this;
    } else if (goalClassType.isMemberClass()) {
      // The goal type is a parameterized member class, such as Outer<E>.Inner<F>, and this type's
      // class may be a strict subclass of the goal type's class, possibly a member of a different
      // class or not a member class at all, as for B.Sub or C that extends
      // A<String>.Base<Integer>.  The enclosing type of this type, if any, is unrelated to that of
      // the goal type, so match the goal type against the superclass of this type whose class is
      // the goal type's class.  A member class is not an interface, so only a superclass can match
      // it.
      ClassOrInterfaceType supertype = getSuperclassOfClass(goalType.getRuntimeClass());
      return supertype == null ? null : supertype.getInstantiatingSubstitution(goalType);
    } else {
      matchingType = null;
    }
    if (matchingType == null) {
      return null;
    }

    Substitution substitution = Substitution.EMPTY;
    // For a member class such as Outer<String>.Inner and a member class goal type such as
    // Outer<E>.Inner, the enclosing type of the matching type instantiates the enclosing type of
    // the goal type.  If this type's class is a strict subclass of the goal type's class, such as
    // Sub that extends Outer<String>.Inner, then the matching type is the superclass
    // Outer<String>.Inner, and the enclosing type of this type, if any, is unrelated.
    if (matchingType.isMemberClass() && goalClassType.isMemberClass()) {
      ClassOrInterfaceType matchingEnclosingType = matchingType.enclosingType;
      ClassOrInterfaceType enclosingGoalType = goalClassType.enclosingType;
      if (enclosingGoalType.isGeneric()) {
        substitution = matchingEnclosingType.getInstantiatingSubstitution(enclosingGoalType);
        if (substitution == null) {
          return null;
        }
      } else if (!matchingEnclosingType.equals(enclosingGoalType)) {
        // An enclosing type with no type variables binds none, so it must match exactly, as
        // isInstantiationOf requires.  For example, Outer<Integer>.Inner<String> does not
        // instantiate Outer<String>.Inner<U>, nor Outer<? extends Number>.Inner<U>, even though
        // Outer<Integer> is a subtype of Outer<? extends Number>.
        return null;
      }
    }

    if (goalType instanceof GenericClassType && matchingType instanceof InstantiatedType) {
      // The type substitution of the matching type maps the type parameters of the goal type,
      // including those of its enclosing classes.  The enclosing type of the matching type can
      // differ from that of this type, as for Outer<String>.Sub that extends Outer<Integer>.Inner,
      // so the enclosing type of this type does not contribute to the substitution.
      Substitution typeArgumentSubstitution =
          ((InstantiatedType) matchingType).getTypeSubstitution();
      if (typeArgumentSubstitution == null
          || !substitution.isConsistentWith(typeArgumentSubstitution)) {
        return null;
      }
      substitution = substitution.extend(typeArgumentSubstitution);
    }
    return substitution;
  }

  /**
   * Returns this type, or the direct or indirect superclass of this type, whose class is the given
   * class.
   *
   * @param c a class
   * @return this type or its superclass whose class is {@code c}, or null if there is none
   */
  private @Nullable ClassOrInterfaceType getSuperclassOfClass(Class<?> c) {
    if (!c.isAssignableFrom(this.getRuntimeClass())) {
      return null;
    }
    ClassOrInterfaceType t = this;
    while (t != null) {
      if (t.runtimeClassIs(c)) {
        return t;
      }
      // As in getMatchingSupertype, use the superclass with its type arguments.
      t =
          t instanceof GenericClassType
              ? ((GenericClassType) t).getSuperclass(Substitution.EMPTY)
              : t.getSuperclass();
    }
    return null;
  }

  /**
   * Returns the type for the superclass for this class. Returns null if this type has no superclass
   * (it is the Object type or an interface type).
   *
   * @return the superclass of this type, or null
   */
  public abstract @Nullable ClassOrInterfaceType getSuperclass();

  /**
   * Returns the immediate supertypes of this type.
   *
   * @return the immediate supertypes of this type
   */
  @SuppressWarnings("MixedMutabilityReturnType")
  public List<ClassOrInterfaceType> getImmediateSupertypes() {
    if (this.isObject()) {
      return Collections.emptyList();
    }
    ClassOrInterfaceType superclass = this.getSuperclass();
    List<ClassOrInterfaceType> interfaces = this.getInterfaces();
    List<ClassOrInterfaceType> supertypes = new ArrayList<>(interfaces.size() + 1);
    if (superclass != null) {
      supertypes.add(superclass);
    }
    supertypes.addAll(interfaces);
    return supertypes;
  }

  /**
   * Returns a set of all of the strict supertypes of this type. The result contains no duplicates
   * and does not contain this type itself.
   *
   * @return the set of all supertypes of this type
   */
  public Set<ClassOrInterfaceType> getSupertypesStrict() {
    return getSupertypes(false);
  }

  /**
   * Returns a set containing this type and all its supertypes. The result contains no duplicates.
   *
   * @return this type and all its supertypes
   */
  public Set<ClassOrInterfaceType> getSupertypesInclusive() {
    return getSupertypes(true);
  }

  /**
   * Returns a set containing the supertypes of this type. If {@code includeSelf} is true, the set
   * also contains this type itself; otherwise it contains only the strict supertypes. The set
   * contains no duplicates.
   *
   * @param includeSelf if true, the result contains this type as well as all supertypes
   * @return the set of all supertypes of this type
   */
  public Set<ClassOrInterfaceType> getSupertypes(boolean includeSelf) {
    Set<ClassOrInterfaceType> result = new LinkedHashSet<>();
    Queue<ClassOrInterfaceType> worklist = new ArrayDeque<>();
    worklist.add(this);
    while (!worklist.isEmpty()) {
      ClassOrInterfaceType t = worklist.remove();
      if (result.add(t)) {
        // An interface may be added to the worklist multiple times, but it will only appear
        // once in the result.  It doesn't seem worthwhile to test, here, whether the interface
        // has already been seen, since adding it to the result set does that same test.
        // Processing interfaces before classes does reduce duplication within the worklist.
        worklist.addAll(t.getInterfaces());
        ClassOrInterfaceType superclass = t.getSuperclass();
        if (superclass != null) {
          worklist.add(superclass);
        }
      }
    }
    if (!includeSelf) {
      result.remove(this);
    }
    return result;
  }

  /**
   * Returns true if this class is abstract.
   *
   * @return true if this class is abstract, false otherwise
   */
  public abstract boolean isAbstract();

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    return this.isMemberClass() && enclosingType.isGeneric(ignoreWildcards);
  }

  /**
   * {@inheritDoc}
   *
   * <p>For a {@link ClassOrInterfaceType} that is a member class, if {@code otherType} is also a
   * member class, then this type and {@code otherType} must have the same runtime class, and the
   * enclosing type of this type must instantiate the enclosing type of {@code otherType}.
   */
  @Override
  public boolean isInstantiationOf(ReferenceType otherType) {
    if (super.isInstantiationOf(otherType)) {
      return true;
    }
    if (this.isNestedClass() && (otherType instanceof ClassOrInterfaceType)) {
      ClassOrInterfaceType thisEnclosingType = this.enclosingType;
      ClassOrInterfaceType otherClassType = (ClassOrInterfaceType) otherType;
      ClassOrInterfaceType otherEnclosingType = otherClassType.enclosingType;
      // Both must be the same nested class, such as Outer<String>.A and Outer<T>.A, not
      // Outer<String>.A and Outer<T>.B:  matching enclosing types do not make unrelated member
      // classes, such as Container.Other and Container.Generic<T>, instantiations of one another.
      // TODO: For a member class with type parameters of its own, this does not check them.
      return otherEnclosingType != null
          && otherClassType.runtimeClassIs(this.getRuntimeClass())
          && thisEnclosingType.isInstantiationOf(otherEnclosingType);
    }
    return false;
  }

  /**
   * Returns true if this class is a nested class.
   *
   * @return true iff this class is a nested class
   */
  @Pure
  @EnsuresNonNullIf(expression = "enclosingType", result = true)
  public final boolean isNestedClass() {
    return enclosingType != null;
  }

  /**
   * Returns true if this class is a member of another class. (See <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-8.html#jls-8.5">JLS section
   * 8.5</a>).
   *
   * @return true if this class is a member class, false otherwise
   */
  @Pure
  @EnsuresNonNullIf(expression = "enclosingType", result = true)
  public final boolean isMemberClass() {
    return isNestedClass() && !isStatic();
  }

  /**
   * Returns the enclosing type of this member class, such as {@code Outer<String>} for {@code
   * Outer<String>.Inner}. Returns null for a local or anonymous class, which has an enclosing class
   * but is not a member of it.
   *
   * @return the enclosing type of this type, or null if this type is not a member class
   */
  public @Nullable ClassOrInterfaceType getEnclosingType() {
    return isMemberClass() && getRuntimeClass().isMemberClass() ? enclosingType : null;
  }

  /**
   * Returns true if this type is the generic form of its class: the type that the class declaration
   * denotes, in which the type arguments of the class and of its enclosing types are their own type
   * parameters. Examples are {@code List<E>}, {@code Outer<T>.Inner}, and {@code String}. Raw
   * {@code List} and {@code List<T>} for a type variable {@code T} other than the type parameter of
   * {@code List} are not generic forms.
   *
   * @return true if this type is the generic form of its class
   */
  public boolean isGenericForm() {
    return !isMemberClass() || enclosingType.isGenericForm();
  }

  @Override
  @EnsuresNonNullIf(expression = "enclosingType", result = true)
  public boolean isParameterized() {
    return this.isMemberClass() && enclosingType.isParameterized();
  }

  /**
   * Returns true if this class is static.
   *
   * @return true if this class is static, false otherwise
   */
  public abstract boolean isStatic();

  /**
   * Returns true if this type is a subtype of the given type according to transitive closure of
   * definition of the <i>direct supertype</i> relation in <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.10.2">section 4.10.2
   * of JLS for JavaSE 8</a>.
   *
   * <p>Returns true if {@code otherType} is the same type as this type.
   *
   * @param otherType the possible supertype
   * @return true if this type is a subtype of the given type, false otherwise
   * @see #isAssignableFrom(Type)
   * @see ParameterizedType#isSubtypeOfOrEqualTo(Type)
   */
  @Override
  public boolean isSubtypeOfOrEqualTo(Type otherType) {
    // TODO: Cache and look up results, for efficiency?
    if (debug) {
      System.out.printf(
          "isSubtypeOfOrEqualTo(%s, %s) [%s, %s]%n",
          this, otherType, this.getClass(), otherType.getClass());
    }

    // This handles Object, this type itself, and a type variable whose lower bound is a supertype
    // of this type.
    if (super.isSubtypeOfOrEqualTo(otherType)) {
      return true;
    }

    if (!(otherType instanceof ClassOrInterfaceType)) {
      return false;
    }
    ClassOrInterfaceType otherRefType = (ClassOrInterfaceType) otherType;
    if (this.isMemberSubtypeByEnclosingType(otherRefType)) {
      return true;
    }
    if (otherRefType.isInterface()) {
      return this.isSubinterfaceOf(otherRefType);
    } else {
      return this.isSubclassOf(otherRefType);
    }
  }

  /**
   * Returns true if this type is a subtype of the given interface.
   *
   * <p>The receiver type may be a class or an interface.
   *
   * @param otherInterface an interface that might be a supertype of this
   * @return true if this type implements the given interface, false otherwise
   */
  public boolean isSubinterfaceOf(ClassOrInterfaceType otherInterface) {
    if (debug) {
      System.out.printf(
          "isSubinterfaceOf(%s, %s) [%s, %s]%n",
          this, otherInterface, this.getClass(), otherInterface.getClass());
    }

    assert otherInterface.isInterface();

    ClassOrInterfaceType superclass = this.getSuperclass();
    if (superclass != null) {
      if (superclass.isSubinterfaceOf(otherInterface)) {
        return true;
      }
    }

    for (ClassOrInterfaceType iface : getInterfaces()) { // directly implemented interfaces
      if (debug) {
        System.out.printf("  iface: %s%n", StringsPlume.toStringAndClass(iface));
      }

      if (iface.equals(otherInterface) || iface.isMemberSubtypeByEnclosingType(otherInterface)) {
        return true;
      }
      // An interface of the same class as otherInterface can be a subtype of otherInterface without
      // being equal to it, as Collection<String> is a subtype of Collection<? extends
      // CharSequence>.  The call does not recurse back here for an InstantiatedType iface, and for
      // a NonParameterizedType iface it examines only the strict superinterfaces of iface, which
      // are of other classes.
      if (iface.runtimeClassIs(otherInterface.getRuntimeClass())
          && iface.isSubtypeOfOrEqualTo(otherInterface)) {
        return true;
      }
      // TODO: Use iteration rather than recursion, for efficiency?
      if (iface.isSubinterfaceOf(otherInterface)) {
        if (debug) {
          System.out.printf(
              "isSubinterfaceOf(%s, %s) [%s, %s] => true%n",
              this, otherInterface, this.getClass(), otherInterface.getClass());
        }
        return true;
      }
    }

    if (debug) {
      System.out.printf(
          "isSubinterfaceOf(%s, %s) [%s, %s] => false%n",
          this, otherInterface, this.getClass(), otherInterface.getClass());
    }
    return false;
  }

  /**
   * Returns true if this type is a strict subclass of the given class.
   *
   * @param otherClass the possible supertype
   * @return true if this type is a subclass of the given type, false otherwise
   */
  public boolean isSubclassOf(ClassOrInterfaceType otherClass) {
    if (debug) {
      System.out.printf(
          "isSubclassOf(%s, %s) [%s, %s]%n",
          this, otherClass, this.getClass(), otherClass.getClass());
    }

    assert !otherClass.isInterface();
    if (this.isInterface()) {
      return false;
    }

    if (otherClass.isObject()) {
      return true;
    }

    if (this.equals(otherClass) || this.isMemberSubtypeByEnclosingType(otherClass)) {
      return true;
    }
    for (ClassOrInterfaceType current = this.getSuperclass();
        current != null;
        current = current.getSuperclass()) {
      if (current.equals(otherClass) || current.isMemberSubtypeByEnclosingType(otherClass)) {
        return true;
      }
      // A strict superclass of the same class as otherClass can be a subtype of otherClass without
      // being equal to it, as Outer<String>.Inner is a subtype of Outer<T>.Inner and of
      // Outer<?>.Inner.  The recursive call does not recurse further, because the strict
      // superclasses of current are of other classes.  (This test is not applied to this type
      // itself, because isSubtypeOfOrEqualTo calls this method.)
      if (current.runtimeClassIs(otherClass.getRuntimeClass())) {
        // Not `current`, which lacks the type arguments of the superclass of a generic-form type:
        // for GSub<X> extends Outer<String>.Base<Integer>, it is the generic form Outer<T>.Base<U>.
        ClassOrInterfaceType superclass = getSuperclassOfClass(otherClass.getRuntimeClass());
        return superclass != null && superclass.isSubtypeOfOrEqualTo(otherClass);
      }
    }
    return false;
  }

  /**
   * Returns true if this type and {@code otherType} are the same non-generic member class, and the
   * enclosing type of this type is a subtype of that of {@code otherType}. For example, {@code
   * Outer<Integer>.Inner} is a subtype of {@code Outer<? extends Number>.Inner}, but not of {@code
   * Outer<String>.Inner}. Such a member class has no type arguments of its own, so it is the
   * enclosing types that must be compared, by subtyping rather than by equality.
   *
   * <p>If this type is the generic form of its class, such as {@code Outer<T>.Inner}, then it is a
   * subtype of {@code otherType} if every type argument of the enclosing types of {@code otherType}
   * is the unbounded wildcard {@code ?}, as in {@code Outer<?>.Inner}, or if those type arguments
   * contain the type parameters, as {@code Outer<? extends Number>.Inner} does if the bound of
   * {@code T} is a subtype of {@code Number}. The generic form represents both the type that the
   * class declaration denotes and the supertype of a rawtype, as of raw {@code Sub} for {@code
   * class Sub<U> extends Outer<String>.Inner}. A rawtype is not a subtype of a parameterized type
   * other than the generic form (see {@link NonParameterizedType#isSubtypeOfOrEqualTo}), but it
   * converts without an unchecked warning to one whose type arguments are all {@code ?} (JLS
   * section 5.1.9), and the declaration form is a subtype of such a type.
   *
   * @param otherType the possible supertype
   * @return true if this type and {@code otherType} are the same non-generic member class and the
   *     enclosing type of this type is a subtype of that of {@code otherType}
   */
  private boolean isMemberSubtypeByEnclosingType(ClassOrInterfaceType otherType) {
    if (!(this instanceof NonParameterizedType
        && otherType instanceof NonParameterizedType
        && !this.isRawtype()
        && !otherType.isRawtype()
        && this.runtimeClassIs(otherType.getRuntimeClass())
        && this.isMemberClass()
        && otherType.isMemberClass())) {
      return false;
    }
    // isMemberClass ensures that the enclosing types are non-null.  The Nullness Checker does not
    // know that they are still non-null after a call to a method that is not @Pure, such as
    // runtimeClassIs or isGenericForm, so those are called before isMemberClass or after the
    // enclosing types are read.
    ClassOrInterfaceType thisEnclosingType = this.enclosingType;
    ClassOrInterfaceType otherEnclosingType = otherType.enclosingType;
    if (this.isGenericForm() && hasOnlyUnboundedWildcardArguments(otherEnclosingType)) {
      return true;
    }
    if (thisEnclosingType instanceof GenericClassType) {
      // GenericClassType.isSubtypeOfOrEqualTo accepts any instantiation of its class whose type
      // arguments are all wildcards, without checking the wildcard bounds.  The generic form
      // Outer<T> must contain T in each wildcard, so that Outer<T>.Inner is a subtype of
      // Outer<? extends Number>.Inner only if the bound of T is a subtype of Number.
      thisEnclosingType = ((GenericClassType) thisEnclosingType).toInstantiatedType();
    }
    return thisEnclosingType.isSubtypeOfOrEqualTo(otherEnclosingType);
  }

  /**
   * Returns true if every type argument of the given type, and of the types that enclose it as a
   * member class, is the unbounded wildcard {@code ?}, as for {@code Outer<?>} and {@code
   * Outer<?>.Middle}. A rawtype, such as the raw {@code GenericMiddle} that encloses the rawtype of
   * {@code Outer<T>.GenericMiddle<M>.Inner}, has no type arguments, and erases the type arguments
   * of the types that enclose it (JLS section 4.8), so the check stops there.
   *
   * @param type a class or interface type
   * @return true if every type argument of {@code type} and of its enclosing types is {@code ?}
   */
  private static boolean hasOnlyUnboundedWildcardArguments(ClassOrInterfaceType type) {
    for (TypeArgument argument : type.getTypeArguments()) {
      if (!TypeVariable.isUnboundedWildcard(argument)) {
        return false;
      }
    }
    return type.isRawtype()
        || !type.isMemberClass()
        || hasOnlyUnboundedWildcardArguments(type.enclosingType);
  }

  /**
   * {@inheritDoc}
   *
   * <p>A member class has a wildcard if its enclosing type does, as {@code Outer<?>.Inner} does.
   */
  @Override
  public boolean hasWildcard() {
    return isMemberClass() && enclosingType.hasWildcard();
  }

  /**
   * Returns true if some type argument of this type, or of an enclosing type, is a wildcard. These
   * are the wildcards that {@link #applyCaptureConversion()} converts. Unlike {@link
   * #hasWildcard()}, does not look within type arguments.
   *
   * @return true if some type argument of this type or of an enclosing type is a wildcard
   */
  public boolean hasWildcardArgument() {
    return isMemberClass() && enclosingType.hasWildcardArgument();
  }

  /**
   * {@inheritDoc}
   *
   * <p>A member class has a capture variable if its enclosing type does, as the capture conversion
   * of {@code Outer<?>.Inner} does.
   */
  @Override
  public boolean hasCaptureVariable() {
    return isMemberClass() && enclosingType.hasCaptureVariable();
  }

  /**
   * Returns the type arguments for this type.
   *
   * @return the list of type arguments
   */
  public List<TypeArgument> getTypeArguments() {
    return new ArrayList<>(0);
  }

  @Override
  public List<TypeVariable> getTypeParameters() {
    if (this.isMemberClass()) {
      return enclosingType.getTypeParameters();
    }
    return new ArrayList<>(0);
  }

  @Override
  public boolean isClassOrInterfaceType() {
    return true;
  }
}
