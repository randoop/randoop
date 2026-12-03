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
   * The enclosing type. Non-null only if this is a nested type (either a member type or a nested
   * static type).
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

    // Each of these sets the enclosing type of a nested class before the type is cached.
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
      Class<?> rawType = (Class<?>) t.getRawType();
      // A member class with no type parameters of its own, such as Outer<E>.Inner, shows up as a
      // ParameterizedType whose owner type supplies the type arguments.
      if (rawType.getTypeParameters().length == 0) {
        return forNonGenericMemberClass(t);
      }
      // For a generic member class, such as Middle in Outer<String>.Middle<Integer>,
      // ParameterizedType.forType keeps the owner type, whose type arguments its own member
      // classes and supertypes may use.  It also sets the enclosing type of a member of a
      // non-generic class, such as NonGenericOuter.Base<String>, and supplies an enclosing type
      // for an owner type in declaration form, as in Outer<T>.Middle<Integer>.
      return ParameterizedType.forType(t);
    }

    if (type instanceof Class<?>) {
      Class<?> classType = (Class<?>) type;
      // if the type is generic, forcing the type to be a parameterized type can result in errors
      // because type parameters will be from the class declaration rather than the context of
      // the type in the code.  In this case, it is possible to have two distinct
      // java.lang.reflect.TypeVariables that represent the same type parameter.
      //
      // Reflection represents a member class of a raw type, such as RawOwner.Inner for a generic
      // class RawOwner<T>, by a Class object.  That member class is raw (JLS section 4.8), so its
      // enclosing type is the raw type RawOwner, not the declaration RawOwner<T>.
      return new NonParameterizedType(classType).getRawtype();
    }

    throw new IllegalArgumentException("Unable to create class type from type " + type);
  }

  /**
   * Returns the owner type of the given parameterized type, if the conversion of the type to a
   * {@link ClassOrInterfaceType} uses that owner type as the enclosing type. This is so if the type
   * is a member class (not a static nested class) that has an enclosing class and the owner type is
   * a parameterized type that is not the type that the declaration of the enclosing class denotes.
   * For example, the result for {@code Outer<String>.Inner} is {@code Outer<String>}. Otherwise,
   * returns null, and the conversion uses the enclosing type of the class declaration.
   *
   * <p>Unlike {@link ParameterBound#getParameterizedMemberOwnerType}, this returns null for an
   * owner type in declaration form, such as {@code Outer<T>} where {@code T} is the type parameter
   * of {@code Outer}, although that owner type mentions type variables.
   *
   * @param type a parameterized type
   * @return the owner type to use as the enclosing type, or null
   */
  /*package*/ static java.lang.reflect.@Nullable ParameterizedType getPreservedOwnerType(
      java.lang.reflect.ParameterizedType type) {
    java.lang.reflect.Type ownerType = type.getOwnerType();
    // If the type arguments of the owner type, and of its own owner types, are the type parameters
    // of the declarations of the enclosing classes, the class declaration gives the enclosing type.
    Class<?> rawType = (Class<?>) type.getRawType();
    if (ownerType instanceof java.lang.reflect.ParameterizedType
        && rawType.getEnclosingClass() != null
        && !java.lang.reflect.Modifier.isStatic(rawType.getModifiers())
        && !isDeclarationForm((java.lang.reflect.ParameterizedType) ownerType)) {
      return (java.lang.reflect.ParameterizedType) ownerType;
    }
    return null;
  }

  /**
   * Returns true if the given parameterized type is the type that its class declaration denotes:
   * its type arguments are the type parameters of its class, and, if it is a member class, the same
   * holds for its owner type. For example, this returns false for {@code Outer<String>.Middle},
   * where {@code Middle} declares no type parameters, though its own type arguments are the (empty)
   * type parameters of {@code Middle}.
   *
   * @param type a parameterized type
   * @return true if {@code type} is the type that its class declaration denotes
   */
  /*package*/ static boolean isDeclarationForm(java.lang.reflect.ParameterizedType type) {
    Class<?> rawType = (Class<?>) type.getRawType();
    if (!Arrays.equals(type.getActualTypeArguments(), rawType.getTypeParameters())) {
      return false;
    }
    java.lang.reflect.Type ownerType = type.getOwnerType();
    return !(ownerType instanceof java.lang.reflect.ParameterizedType)
        || java.lang.reflect.Modifier.isStatic(rawType.getModifiers())
        || isDeclarationForm((java.lang.reflect.ParameterizedType) ownerType);
  }

  /**
   * Returns the type for the given non-generic member class of a generic class, with the owner type
   * of the given parameterized type. The owner type gives the type arguments of the enclosing
   * class, as {@code Outer<String>} does for {@code Outer<String>.Inner}, so that {@code
   * Outer<String>.Inner} and {@code Outer<Integer>.Inner} are different types.
   *
   * <p>The owner type is preserved if it is parameterized and is not in declaration form (see
   * {@link #isDeclarationForm}). It can mention a type variable, as in {@code Outer<K>.Inner},
   * which a substitution instantiates; so code that converts bounds, such as {@link
   * ParameterBound#forType}, examines owner types. If the owner type is in declaration form, as for
   * {@code Inner} written within {@code Outer<T>}, then the result is the type that {@link
   * #forClass(Class)} returns, whose enclosing type is the generic class. If the class is not an
   * inner class, then the result is also the type that {@link #forClass(Class)} returns.
   *
   * @param type a parameterized type whose raw type is a non-generic member class
   * @return the type for the member class of {@code type} with the owner type of {@code type}
   */
  private static ClassOrInterfaceType forNonGenericMemberClass(
      java.lang.reflect.ParameterizedType type) {
    Class<?> memberClass = (Class<?>) type.getRawType();
    // If the type arguments of the owner type, and of its own owner types, are the type
    // parameters of the declarations of the enclosing classes, then the enclosing type that
    // forClass supplies from the declaration of the member class is correct, and
    // getPreservedOwnerType returns null.  Otherwise, the owner type is preserved.
    java.lang.reflect.ParameterizedType ownerType = getPreservedOwnerType(type);
    // Whether the owner type is in declaration form is determined, by getPreservedOwnerType,
    // from the reflection type, because converting it and calling isGenericForm() would create
    // the type parameters of its class.  That recurses without end if this type occurs in the
    // bound of one of them, as in `class Outer<T extends Comparable<Outer<?>.Inner>>`.
    if (ownerType == null) {
      // The result is the generic form of the member class.  Use forClass, whose enclosing type is
      // the GenericClassType, so that the result is equal to forClass(memberClass).
      return forClass(memberClass);
    }
    // Use the owner type rather than the enclosing class, because the owner type's type arguments
    // may differ from the enclosing class's type parameters.  For example, in
    // `<E> void m(Outer<E>.Inner inner)`, the owner type is `Outer<E>` where `E` is the method's
    // type parameter, not the type parameter declared by `Outer`.
    // Do not use NonParameterizedType.forClass, which returns a shared cached object.
    NonParameterizedType result = new NonParameterizedType(memberClass);
    result.enclosingType = forType(ownerType);
    return result;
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
    return Objects.equals(this.constrainingEnclosingType(), otherType.constrainingEnclosingType());
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(constrainingEnclosingType());
  }

  /**
   * Returns the enclosing type of this type, or null if this type is not a member class (an inner
   * class, which is not static), has no enclosing type, or has an enclosing type that is the
   * generic form of its class. Equality and hashing use this rather than the enclosing type itself.
   * The enclosing type of a static nested class places no constraint on the type, and neither does
   * a generic-form enclosing type, such as {@code NonGenericOuter} in {@code
   * NonGenericOuter.Inner<Integer>} or {@code Outer<T>} in {@code Outer<T>.Inner<String>}, where
   * {@code T} is the type parameter of {@code Outer}; such an enclosing type is equivalent to no
   * enclosing type. Different construction paths yield either representation: some omit a
   * generic-form enclosing type, but others keep it, such as {@link
   * #forType(java.lang.reflect.Type)} for an owner type in declaration form and {@link
   * GenericClassType#instantiate(ReferenceType...)}.
   *
   * @return the enclosing type of this type, or null if it does not constrain this type
   */
  private @Nullable ClassOrInterfaceType constrainingEnclosingType() {
    if (!isMemberClass() || enclosingType == null || enclosingType.isGenericForm()) {
      return null;
    }
    return enclosingType;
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
      type.enclosingType = enclosingType.substitute(substitution);
    }
    return type;
  }

  /**
   * Returns the result of applying the given substitution to the enclosing type of this type, if
   * this type is a member class. Otherwise, returns the enclosing type of this type, which is null
   * if this type is not nested. The result is the enclosing type itself if the substitution changes
   * nothing in it.
   *
   * <p>In particular, if the enclosing type is a {@link GenericClassType}, as for a reflected
   * {@code Outer<T>.Inner<String>}, and the substitution maps none of its type parameters to a
   * different type, then the result is that {@link GenericClassType}, rather than the equivalent
   * {@link InstantiatedType} {@code Outer<T>} that {@link GenericClassType#substitute} would
   * create. The two are not equal, so the substituted member type would not equal this one.
   *
   * @param substitution a substitution
   * @return the enclosing type of this type, with {@code substitution} applied if this type is a
   *     member class
   */
  /*package*/ final @Nullable ClassOrInterfaceType substituteEnclosingType(
      Substitution substitution) {
    if (!isMemberClass()) {
      return enclosingType;
    }
    ClassOrInterfaceType enclosing = enclosingType;
    if (enclosing instanceof GenericClassType
        && !mapsToOtherType(enclosing.getTypeParameters(), substitution)) {
      return enclosing;
    }
    return enclosing.substitute(substitution);
  }

  /**
   * Returns true if the given substitution maps some of the given type variables to a type other
   * than that type variable object itself. A copy of a type variable with other bounds is another
   * type.
   *
   * @param variables type variables
   * @param substitution a substitution
   * @return true if {@code substitution} maps some element of {@code variables} to another type
   */
  /*package*/ static boolean mapsToOtherType(
      List<TypeVariable> variables, Substitution substitution) {
    for (TypeVariable variable : variables) {
      ReferenceType type = substitution.get(variable);
      if (type != null && !sameType(type, variable)) {
        return true;
      }
    }
    return false;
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
      type.enclosingType = enclosingType.applyCaptureConversion();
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
    // The erased supertypes of a GenericClassType are GenericClassTypes, not InstantiatedTypes:
    // they would match goalType without supplying its type arguments, such as those of
    // Outer<Integer>.GenericInner<String> for a generic class that extends it.
    ClassOrInterfaceType declaring =
        this instanceof GenericClassType ? ((GenericClassType) this).toInstantiatedType() : this;
    if (goalType.isInterface()) {
      for (ClassOrInterfaceType interfaceType : declaring.getInterfaces()) {
        if (goalType.getRuntimeClass().isAssignableFrom(interfaceType.getRuntimeClass())) {
          // A member interface that declares no type parameters, of a parameterized type, is
          // parameterized but is not an InstantiatedType.
          if (interfaceType instanceof InstantiatedType) {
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

    ClassOrInterfaceType superclass = declaring.getSuperclass();
    if (superclass != null
        && !superclass.isObject()
        && goalType.getRuntimeClass().isAssignableFrom(superclass.getRuntimeClass())) {

      if (superclass.runtimeClassIs(goalType.getRuntimeClass())) {
        // A raw superclass, such as Box for `class RawChild extends Box`, is not an
        // InstantiatedType and does not instantiate the goal type.  Neither do its supertypes,
        // which are erased.
        return superclass instanceof InstantiatedType && superclass.isInstantiationOf(goalType)
            ? (InstantiatedType) superclass
            : null;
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
    // Only a class or interface type can be a supertype of this type.  For example, no
    // substitution makes String an instantiation of the array type T[].
    if (!(goalType instanceof ClassOrInterfaceType)) {
      return null;
    }
    ClassOrInterfaceType goalClassType = (ClassOrInterfaceType) goalType;

    // The supertype of this type that instantiates the goal type's class.  It is computed for a
    // generic class goal type, and for an instantiated goal type, such as Owner.Base<U>, whose type
    // arguments this type, such as a class Owner.Child that extends Owner.Base<String>, or the
    // generic class Owner.Sub<V> that extends Owner.Base<V>, does not bind directly.
    // (InstantiatedType#getInstantiatingSubstitution handles the type arguments of an
    // InstantiatedType receiver.)  The supertype is that of the capture conversion of a type whose
    // enclosing type has a wildcard argument, such as Outer<?>.Derived where Derived extends
    // Base<String>:  its supertype Outer<CAP>.Base<String> binds the type variable of the enclosing
    // goal type Outer<X> to CAP, but the supertype Outer<?>.Base<String> of Outer<?>.Derived binds
    // nothing.  The supertype is computed once, because each capture conversion creates new capture
    // variables:  the enclosing type matched below and the bindings from the supertype must come
    // from the same capture.
    boolean matchesSupertype =
        goalType instanceof GenericClassType
            || (goalType instanceof InstantiatedType
                && (this instanceof NonParameterizedType
                    || (this instanceof GenericClassType
                        && !this.runtimeClassIs(goalType.getRuntimeClass()))));
    InstantiatedType supertype = null;
    if (matchesSupertype) {
      ClassOrInterfaceType source =
          isMemberClass() && enclosingType.hasWildcardArgument() ? applyCaptureConversion() : this;
      // The supertypes of a GenericClassType are erased, so search those that its class declares;
      // see declaredForm.  For `class Child<X> extends Parent<String>`, the supertype of Child<X>
      // is Parent<String>, not the generic class Parent.
      supertype =
          source
              .declaredForm()
              .getMatchingSupertype(((ParameterizedType) goalType).getGenericClassType());
      // No supertype instantiates the goal type, as for a class that extends the raw type of the
      // goal type's class, or for a raw type such as Owner.Base, so no substitution binds the goal
      // type's type parameters.  But this type can be the goal type itself, such as List<E> for the
      // goal List<E>, which getMatchingSupertype does not consider, since it searches only strict
      // supertypes.  The type parameters of this type are those of the goal type, so they need no
      // substitution.
      if (supertype == null
          && !(goalType instanceof GenericClassType
              && this.runtimeClassIs(goalType.getRuntimeClass())
              && this.isGenericForm())) {
        return null;
      }
    }

    Substitution substitution = Substitution.EMPTY;
    // For a member class such as Outer<String>.Inner and a member class goal type such as
    // Outer<E>.Inner, the enclosing type of this type instantiates the enclosing type of the goal
    // type.  This type need not itself be a member class:  for a top-level class that extends
    // Outer<String>.Inner, the enclosing type of that supertype instantiates the goal's.  No
    // enclosing type is matched against a goal type that is not a member class.
    if (goalClassType.isMemberClass()) {
      ClassOrInterfaceType enclosingGoalType = goalClassType.enclosingType;
      // Matching enclosing types do not make unrelated member classes, such as
      // Outer<String>.Inner and Outer<E>.Other, unify.
      if (!goalClassType.getRuntimeClass().isAssignableFrom(this.getRuntimeClass())) {
        return null;
      }
      ClassOrInterfaceType thisEnclosingType =
          supertype == null
              ? getEnclosingTypeFor(goalClassType)
              : (supertype.isMemberClass() ? supertype.enclosingType : enclosingType);
      if (thisEnclosingType instanceof GenericClassType
          && thisEnclosingType.equals(enclosingGoalType)) {
        // The enclosing type is the generic form of the goal's enclosing class, as for
        // Outer<T>.Inner<String> and the goal Outer<T>.Inner<U>.  A generic type matches itself
        // and binds no type variable.  getInstantiatingSubstitution would fail, because
        // getMatchingSupertype searches only the strict supertypes of a GenericClassType.
        // InstantiatedType#getInstantiatingSubstitution rejects a binding, by a type argument,
        // of a type variable that this enclosing type fixes; see
        // getFixedEnclosingTypeParameters.
      } else if (enclosingGoalType.isGeneric() && thisEnclosingType != null) {
        substitution = thisEnclosingType.getInstantiatingSubstitution(enclosingGoalType);
        if (substitution == null) {
          return null;
        }
      } else if (enclosingGoalType.isParameterized()
          && thisEnclosingType != null
          && !thisEnclosingType.equals(enclosingGoalType)) {
        // No substitution instantiates a non-generic enclosing type:  the type arguments of the
        // enclosing goal type are fixed, as in Outer<String>.Inner<X>, so the enclosing type of
        // this type's view must match them exactly, as isInstantiationOf requires.  For example,
        // Outer<Integer>.Inner<String> does not instantiate Outer<String>.Inner<U>.  The
        // enclosing types of the enclosing types are compared too:
        // Outer<String>.Middle<Integer> is not Outer<Number>.Middle<Integer>.
        return null;
      }
    }

    if (supertype != null) {
      Substitution supertypeSubstitution;
      if (goalType instanceof GenericClassType) {
        // The type substitution of the supertype maps the type parameters of the goal type,
        // including those of its enclosing classes.  The enclosing type of the supertype can
        // differ from that of this type, as for Outer<String>.Sub that extends
        // Outer<Integer>.Inner; the substitution above is from the enclosing type of the
        // supertype, so it is consistent with the supertype's substitution.
        supertypeSubstitution = supertype.getTypeSubstitution();
      } else {
        // The supertype binds the type arguments of the instantiated goal type.  It is the
        // supertype whose enclosing type was matched above, so both bindings of a type variable
        // of the enclosing goal type are of the same capture of a wildcard, as for Outer<?>.Derived
        // and the goal Outer<X>.Base<U>, where Derived extends Base<String>.
        supertypeSubstitution = supertype.getInstantiatingSubstitution(goalType);
      }
      if (supertypeSubstitution == null || !substitution.isConsistentWith(supertypeSubstitution)) {
        return null;
      }
      substitution = substitution.extend(supertypeSubstitution);
    }
    return substitution;
  }

  /**
   * Returns the enclosing type of this type's view of the class of the given member class type. It
   * differs from this type's own enclosing type if a supertype is a member of another instantiation
   * of the enclosing class: if {@code Outer<T>.Derived<V>} extends {@code Outer<String>.Base<V>},
   * then for {@code Outer<Integer>.Derived<Long>} and the class of {@code Outer<T>.Base<U>}, the
   * result is {@code Outer<String>}. A supertype whose enclosing type is not given explicitly, as
   * when Derived extends {@code Base<V>}, has the enclosing type of this type.
   *
   * @param goalClassType a member class type whose class is that of this type or of a supertype
   * @return the enclosing type of this type's view of the class of {@code goalClassType}, or null
   *     if no supertype of this type is of that class
   */
  private @Nullable ClassOrInterfaceType getEnclosingTypeFor(ClassOrInterfaceType goalClassType) {
    if (this.runtimeClassIs(goalClassType.getRuntimeClass())) {
      return enclosingType;
    }
    for (ClassOrInterfaceType supertype : declaredForm().getSupertypesStrict()) {
      if (supertype.runtimeClassIs(goalClassType.getRuntimeClass())) {
        return supertype.isMemberClass() ? supertype.enclosingType : enclosingType;
      }
    }
    return null;
  }

  /**
   * Returns this type, or for a {@link GenericClassType}, the equivalent {@link InstantiatedType}.
   * The supertypes of a {@link GenericClassType} are erased; those of the result are the ones that
   * its class declares, as {@code Outer<String>.Inner} for {@code class Sub<U> extends
   * Outer<String>.Inner}.
   *
   * @return this type, with the supertypes that its class declares
   */
  private ClassOrInterfaceType declaredForm() {
    return this instanceof GenericClassType ? ((GenericClassType) this).toInstantiatedType() : this;
  }

  /**
   * Returns the type variables that a match of this type against the given goal type must leave
   * unchanged. These are the type variables of the enclosing type of {@code goalType}, if this
   * type's view of the goal type's class has the same enclosing type, as for {@code
   * Outer<T>.Inner<String>} and the goal {@code Outer<T>.Inner<U>}, or for {@code
   * Outer<T>.Middle.Inner<String>} and the goal {@code Outer<T>.Middle.Inner<U>}. {@link
   * #getInstantiatingSubstitution(ReferenceType)} matches such an enclosing type to itself, so a
   * type argument may not bind its type variables to another type: {@code Outer<T>.Inner<String>}
   * does not instantiate {@code Outer<T>.Inner<T>}. If the enclosing types differ, the result is
   * that of the same computation for the enclosing type of this type's view and the enclosing type
   * of {@code goalType}, so that an enclosing type further out can fix type variables too: {@code
   * Outer<T>.Middle<String>.Inner<String>} does not instantiate {@code
   * Outer<T>.Middle<U>.Inner<T>}. Otherwise, returns the empty list.
   *
   * @param goalType the goal type of a match
   * @return the type variables that the match must not map to another type
   */
  /*package*/ final List<TypeVariable> getFixedEnclosingTypeParameters(ReferenceType goalType) {
    if (!(goalType instanceof ClassOrInterfaceType)) {
      return Collections.emptyList();
    }
    ClassOrInterfaceType goalClassType = (ClassOrInterfaceType) goalType;
    if (!goalClassType.isMemberClass()
        || !goalClassType.getRuntimeClass().isAssignableFrom(this.getRuntimeClass())) {
      return Collections.emptyList();
    }
    ClassOrInterfaceType enclosingGoalType = goalClassType.enclosingType;
    ClassOrInterfaceType thisEnclosingType = getEnclosingTypeFor(goalClassType);
    if (thisEnclosingType == null) {
      return Collections.emptyList();
    }
    if (enclosingGoalType.equals(thisEnclosingType)) {
      return enclosingGoalType.getTypeParameters();
    }
    return thisEnclosingType.getFixedEnclosingTypeParameters(enclosingGoalType);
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
   * member class, then the enclosing type of this type must instantiate the enclosing type of
   * {@code otherType}.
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
      // Outer<String>.A and Outer<T>.B.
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
    return !isStatic() && isNestedClass();
  }

  /**
   * Returns the enclosing type of this member class, such as {@code Outer<String>} for {@code
   * Outer<String>.Inner}.
   *
   * @return the enclosing type of this type, or null if this type is not a member class
   */
  public @Nullable ClassOrInterfaceType getEnclosingType() {
    return isMemberClass() ? enclosingType : null;
  }

  /**
   * Returns the enclosing type of this type, if this type is a member class (an inner class, which
   * is not static). The type arguments of the enclosing type are part of this type, as in {@code
   * Outer<String>.Inner}.
   *
   * <p>A local class, which is declared in a method, is not a member of the class that declares
   * that method, so the result for it is null.
   *
   * @return the enclosing type of this member class, or null if this type is not a member class
   */
  public @Nullable ClassOrInterfaceType getEnclosingMemberType() {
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
    // Subtyping compares the type arguments of a parameterized type by containment, not equality:
    // Integer is a subtype of Comparable<? super Integer>.  The supertypes of a rawtype are
    // erasures, so Subtyping finds no parameterized supertype of a rawtype to compare.
    boolean comparesTypeArguments = otherRefType instanceof InstantiatedType;
    // For a member class that declares no type parameters, of a parameterized type, Subtyping
    // compares each enclosing type:  O<String>.Plain is a subtype of O<?>.Plain.
    boolean comparesEnclosingTypes =
        otherRefType instanceof NonParameterizedType && otherRefType.isParameterized();
    if ((comparesTypeArguments || comparesEnclosingTypes)
        && Subtyping.isSubtypeOrEqual(this, otherRefType, Substitution.EMPTY)) {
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

      if (iface.equals(otherInterface)) {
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

    // InstantiatedType.equals ignores enclosing types, so compare them too:  a class that
    // extends Outer<String>.Inner<Integer> is not a subclass of Outer<Number>.Inner<Integer>.
    if (isSameWithEnclosingTypes(this, otherClass)) {
      return true;
    }
    // The superclass of a GenericClassType is that of its erased class, which has lost the type
    // arguments of the declared superclass:  for Child<X> extends Parent<String>, it is the generic
    // class Parent, which is a subtype of Parent<? extends Number>.  The instantiation of the class
    // by its own type parameters has the declared superclass, Parent<String>.
    ClassOrInterfaceType declared =
        this instanceof GenericClassType ? ((GenericClassType) this).toInstantiatedType() : this;
    for (ClassOrInterfaceType current = declared.getSuperclass();
        current != null;
        current = current.getSuperclass()) {
      if (isSameWithEnclosingTypes(current, otherClass)) {
        return true;
      }
      // A strict superclass of the same class as otherClass can be a subtype of otherClass without
      // being equal to it, as Outer<String>.Inner is a subtype of Outer<T>.Inner and of
      // Outer<?>.Inner.  The recursive call does not recurse further, because the strict
      // superclasses of current are of other classes.  (This test is not applied to this type
      // itself, because isSubtypeOfOrEqualTo calls this method.)
      if (current.runtimeClassIs(otherClass.getRuntimeClass())) {
        return current.isSubtypeOfOrEqualTo(otherClass);
      }
    }
    return false;
  }

  /**
   * Returns true if the given types are equal, and so are their enclosing types at each level at
   * which both are member classes. {@link InstantiatedType#equals(Object)} does not compare
   * enclosing types, so it treats {@code Outer<String>.Inner<Integer>} and {@code
   * Outer<Number>.Inner<Integer>} as equal.
   *
   * <p>A type that is not a member class matches any enclosing type. A conversion of a reflection
   * type whose owner type is in declaration form, such as {@code Outer<T>.Inner<Integer>}, records
   * no enclosing type, but stands for the same class as one that does.
   *
   * @param type a type
   * @param otherType another type
   * @return true if the types are equal, including their enclosing types where both have one
   */
  /*package*/ static boolean isSameWithEnclosingTypes(
      ClassOrInterfaceType type, ClassOrInterfaceType otherType) {
    ClassOrInterfaceType current = type;
    ClassOrInterfaceType otherCurrent = otherType;
    if (!current.equals(otherCurrent)) {
      return false;
    }
    while (current.isMemberClass() && otherCurrent.isMemberClass()) {
      current = current.enclosingType;
      otherCurrent = otherCurrent.enclosingType;
      if (!current.equals(otherCurrent)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if, at each level at which both of the given types are member classes, the
   * enclosing type of {@code type} instantiates the enclosing type of {@code goalType}, as
   * determined by {@link #isInstantiationOf(ReferenceType)}. {@link
   * InstantiatedType#isInstantiationOf(ReferenceType)} compares only the type arguments of the
   * types themselves, not those of their enclosing types.
   *
   * @param type a type
   * @param goalType a type, which may be generic
   * @return true if each enclosing type of {@code type} instantiates the corresponding enclosing
   *     type of {@code goalType}
   */
  /*package*/ static boolean enclosingTypesInstantiate(
      ClassOrInterfaceType type, ClassOrInterfaceType goalType) {
    ClassOrInterfaceType current = type;
    ClassOrInterfaceType goalCurrent = goalType;
    while (current.isMemberClass() && goalCurrent.isMemberClass()) {
      current = current.enclosingType;
      goalCurrent = goalCurrent.enclosingType;
      if (!current.isInstantiationOf(goalCurrent)) {
        return false;
      }
    }
    return true;
  }

  /**
   * {@inheritDoc}
   *
   * <p>For a member class, this includes wildcards in the enclosing type, as in {@code
   * Outer<?>.Inner}.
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
