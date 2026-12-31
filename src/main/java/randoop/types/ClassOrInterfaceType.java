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

    // Each of these sets the enclosing type of the result before caching it.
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
      if (rawType.getTypeParameters().length > 0) {
        // ParameterizedType.forType gives the result an enclosing type for the owner type, such as
        // Outer<E> in Outer<E>.Inner<String>.  For a generic member class, such as Middle in
        // Outer<String>.Middle<Integer>, ParameterizedType.forType keeps the owner type, whose type
        // arguments its own member classes and supertypes can use.  It also supplies an enclosing
        // type for an owner type in declaration form, as in Outer<T>.Middle<Integer>.  Converting
        // the owner type here as well would convert each owner in a chain of generic member
        // classes repeatedly.
        return ParameterizedType.forType(t);
      }
      // A member class with no type parameters of its own, such as Outer<String>.Inner, shows up
      // as a ParameterizedType whose owner type supplies the type arguments.  Its enclosing type is
      // the owner type, Outer<String>, rather than the generic form Outer<T> that forClass would
      // give it.
      return forNonGenericMemberClass(t);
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
    // Comparing only the type arguments of the immediate owner would not suffice:  in
    // Outer<String>.Middle.Inner, the owner Middle has no type arguments.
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
   * Returns true if {@code type} is the type that its class declaration denotes: its type arguments
   * are the type parameters of its class, and, if it is a member class, the same holds for its
   * owner type. For example, this returns false for {@code Outer<String>.Middle}, where {@code
   * Middle} declares no type parameters, though its own type arguments are the (empty) type
   * parameters of {@code Middle}.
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
   * Returns the type for the raw type of {@code type}, a non-generic member class of a generic
   * class, with the owner type of {@code type}. The owner type gives the type arguments of the
   * enclosing class, as {@code Outer<String>} does for {@code Outer<String>.Inner}, so that {@code
   * Outer<String>.Inner} and {@code Outer<Integer>.Inner} are different types.
   *
   * <p>The result keeps the owner type if the owner type is parameterized and is not in declaration
   * form (see {@link #isDeclarationForm}). It can mention a type variable, as in {@code
   * Outer<K>.Inner}, which a substitution instantiates; so code that converts bounds, such as
   * {@link ParameterBound#forType}, examines owner types. If the owner type is in declaration form,
   * as for {@code Inner} written within {@code Outer<T>}, then the result is the type that {@link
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
    // getPreservedOwnerType returns null.  Otherwise, this method keeps the owner type.
    java.lang.reflect.ParameterizedType ownerType = getPreservedOwnerType(type);
    // getPreservedOwnerType determines whether the owner type is in declaration form from the
    // reflection type, because converting the owner type and calling isGenericForm() would create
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
    // Convert the complete owner chain, because the type arguments can be on an owner that is
    // several levels out, as in Outer<String>.Mid.Inner.
    result.setEnclosingType(forType(ownerType));
    return result;
  }

  /**
   * Sets the enclosing type of this type to {@code enclosingType}, but to the {@link
   * GenericClassType} of its class if {@code enclosingType} is an {@link InstantiatedType} that is
   * the generic form of its class, with the declared bounds. An example is {@code Outer<T>}, whose
   * type argument is the type parameter of {@code Outer}, as {@link ClassOrInterfaceType#forType}
   * and substitution can create. The {@link GenericClassType} is the enclosing type that the
   * constructors set, so that the generic form has a single representation. {@link
   * #isGenericForm()} treats a copy of a type parameter with other bounds as the type parameter,
   * but such a copy distinguishes the type, so this method keeps an enclosing type that contains
   * one, such as {@code Outer<Tcopy>} where {@code Tcopy} is a copy of {@code T} whose upper bound
   * is {@code String}.
   *
   * @param enclosingType an enclosing type for this type, or null if this type is not nested
   */
  /*package*/ final void setEnclosingType(@Nullable ClassOrInterfaceType enclosingType) {
    if (enclosingType instanceof InstantiatedType && enclosingType.isGenericForm()) {
      GenericClassType genericForm = GenericClassType.forClass(enclosingType.getRuntimeClass());
      if (TypeVariable.areIdentical(enclosingType, genericForm)) {
        enclosingType = genericForm;
      }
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
  /*package*/ @Nullable ClassOrInterfaceType constrainingEnclosingType() {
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
      type.setEnclosingType(substituteEnclosingType(substitution));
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
    // A local variable keeps the Nullness Checker's refinement across the call to mapsToOtherType.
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
    if (this.isMemberClass()) {
      return enclosingType.getBinaryName() + "$" + this.getSimpleName();
    }
    return getRuntimeClass().getName();
  }

  /**
   * {@inheritDoc}
   *
   * <p>Like {@link #getBinaryName()}, but includes the enclosing type only if it constrains this
   * type, as {@link #equals} does. A "/" precedes the simple name after an enclosing type. No
   * binary name contains a "/", so the result differs from that of the same class with no
   * constraining enclosing type even when the enclosing type is raw, and from the binary name of a
   * top-level class whose package name is the name of the enclosing class. For example, the
   * ordering name of the rawtype of {@code Outer<String>.Inner}, whose enclosing type is the raw
   * type {@code Outer}, is {@code Outer/Inner}; that of {@code Outer<T>.Inner} is {@code
   * Outer$Inner}; and that of a top-level class {@code Inner} in a package {@code Outer} is {@code
   * Outer.Inner}.
   */
  @Override
  /*package*/ String getOrderingName() {
    ClassOrInterfaceType enclosing = constrainingEnclosingType();
    if (enclosing == null) {
      return getRuntimeClass().getName();
    }
    return enclosing.getOrderingName() + "/" + this.getSimpleName();
  }

  @Override
  public String getUnqualifiedBinaryName() {
    String prefix = "";
    if (this.isNestedClass()) {
      // The type parameters of the enclosing classes are not in scope in a static nested class.
      ClassOrInterfaceType enclosing = enclosingType;
      if (this.isStatic()) {
        enclosing = enclosing.getRawtype();
      }
      prefix = enclosing.getUnqualifiedBinaryName() + "$";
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
   * Returns null if there is no such type, as when a supertype of this type is the raw type of the
   * goal type's class.
   *
   * <p>Performs a depth-first search of the supertype relation for this type. If the goal type is
   * an interface, then searches the interfaces of this type first.
   *
   * <p>If this type is a member class whose enclosing type has a wildcard type argument, as in
   * {@code Outer<? extends Number>.Inner}, the search starts from this type with capture conversion
   * applied to its enclosing type. Otherwise, a supertype such as {@code ArrayList<T>}, for {@code
   * class Inner extends ArrayList<T>} declared in {@code Outer<T>}, would keep the type parameter
   * {@code T} of {@code Outer} rather than the capture of {@code ? extends Number}.
   *
   * <p>For a {@link GenericClassType}, whose {@link #getSuperclass()} and {@link #getInterfaces()}
   * are erased, searches the supertypes that its class declares, as {@code
   * Outer<String>.Inner<Integer>} for {@code class Child<X> extends Outer<String>.Inner<Integer>}.
   *
   * @param goalType the generic class type
   * @return the instantiated type matching the goal type, or null
   */
  @SuppressWarnings("ReferenceEquality") // test whether capture conversion created a new type
  public @Nullable InstantiatedType getMatchingSupertype(GenericClassType goalType) {
    if (isMemberClass() && enclosingType.hasWildcardArgument()) {
      ClassOrInterfaceType captured = withCapturedEnclosingType();
      if (captured != this) {
        return captured.getMatchingSupertype(goalType);
      }
    }
    return getMatchingSupertypeWithoutCapture(goalType);
  }

  /**
   * Like {@link #getMatchingSupertype(GenericClassType)}, but does not apply capture conversion to
   * the enclosing type of this type. A wildcard type argument of the enclosing type is substituted
   * into the supertypes as {@link GenericClassType#substituteIntoSupertype} does: for {@code
   * Outer<T>.Child extends Pair<T, String>}, the supertype of {@code Outer<?>.Child} of the class
   * of {@code Pair} is {@code Pair<?, String>}, rather than {@code Pair<CAP, String>}. That
   * supertype matches a goal type that has the same wildcard, such as {@code Pair<?, X>}, which a
   * capture variable does not match. The supertypes of the supertypes of this type are found as by
   * {@link #getMatchingSupertype(GenericClassType)}.
   *
   * @param goalType the generic class type
   * @return the instantiated type matching the goal type, or null
   */
  /*package*/ @Nullable InstantiatedType getMatchingSupertypeWithoutCapture(
      GenericClassType goalType) {
    // A supertype that is not an InstantiatedType, such as the raw or generic form of the goal
    // type's class (as for a raw type whose class extends the goal type's class), does not
    // instantiate the goal type.
    // GenericClassType.getInterfaces() and GenericClassType.getSuperclass() return the erased
    // forms of the supertypes, which are GenericClassTypes, not InstantiatedTypes:  they would
    // match goalType without supplying its type arguments, and they lose type arguments such as
    // those of Outer<Integer>.GenericInner<String> for a generic class that extends it.
    GenericClassType genericThis =
        this instanceof GenericClassType ? (GenericClassType) this : null;
    // Reading the generic interfaces of a class reads all of their signatures, and one that names a
    // class that is absent at run time throws TypeNotPresentException.  The erased direct
    // interfaces show whether any of them leads to the goal type; if none does, only the
    // superclass can, as for Child extends Base implements Consumer<Missing>, where Base
    // implements Supplier<String>, and the goal type Supplier<T>.
    if (goalType.isInterface() && hasDirectInterfaceAssignableTo(goalType.getRuntimeClass())) {
      try {
        List<ClassOrInterfaceType> interfaces =
            genericThis != null
                ? genericThis.getInterfaces(Substitution.EMPTY)
                : this.getInterfaces();
        for (ClassOrInterfaceType interfaceType : interfaces) {
          if (goalType.getRuntimeClass().isAssignableFrom(interfaceType.getRuntimeClass())) {
            // A non-generic member interface of a parameterized type, such as Outer<String>.Iface,
            // is parameterized but is not an InstantiatedType.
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
      } catch (TypeNotPresentException e) {
        // A direct interface leads to the goal type, but a signature that the search reads names a
        // class that is absent at run time:  that of another direct interface, as for Child extends
        // Base implements Supplier<String>, Consumer<Missing>, or that of a superinterface, as for
        // Child extends Base implements Broken, where Broken extends Supplier<String>,
        // Consumer<Missing>.  In both, Base implements Supplier<String>.  The superclass can still
        // lead to the goal type.
        InstantiatedType result = getMatchingSupertypeOfSuperclass(goalType, genericThis);
        if (result != null) {
          return result;
        }
        throw e;
      }
    }

    return getMatchingSupertypeOfSuperclass(goalType, genericThis);
  }

  /**
   * Returns the supertype of the superclass of this type that matches the given generic class type,
   * as {@link #getMatchingSupertypeWithoutCapture} finds it, or null if there is none.
   *
   * @param goalType the generic class type
   * @param genericThis this type, if it is a {@link GenericClassType}, or null
   * @return the instantiated type matching the goal type that the superclass leads to, or null
   */
  private @Nullable InstantiatedType getMatchingSupertypeOfSuperclass(
      GenericClassType goalType, @Nullable GenericClassType genericThis) {
    ClassOrInterfaceType superclass =
        genericThis != null ? genericThis.getSuperclass(Substitution.EMPTY) : this.getSuperclass();
    if (superclass != null
        && !superclass.isObject()
        && goalType.getRuntimeClass().isAssignableFrom(superclass.getRuntimeClass())) {

      if (superclass.runtimeClassIs(goalType.getRuntimeClass())) {
        // A raw superclass, such as Box for `class RawChild extends Box`, is not an
        // InstantiatedType and does not instantiate the goal type.  Neither do its supertypes,
        // which are erased.  The same holds for raw `Plain.Base` for `class Sub extends
        // Plain.Base`, where `Plain` is not generic:  a raw type supplies no type arguments.
        // Likewise, a non-generic member class of a parameterized type, such as
        // Outer<String>.Inner, is parameterized but is not an InstantiatedType.  Such a type
        // supplies no type arguments.
        return superclass instanceof InstantiatedType && superclass.isInstantiationOf(goalType)
            ? (InstantiatedType) superclass
            : null;
      }

      return superclass.getMatchingSupertype(goalType);
    }

    return null;
  }

  /**
   * Returns true if a direct superinterface of this type's class, as erased, is the given class or
   * a subtype of it. This reads no generic signature.
   *
   * @param c a class
   * @return true if a direct superinterface of this type's class is assignable to {@code c}
   */
  private boolean hasDirectInterfaceAssignableTo(Class<?> c) {
    for (Class<?> iface : getRuntimeClass().getInterfaces()) {
      if (c.isAssignableFrom(iface)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns this type, but with capture conversion applied to its enclosing type, if this type is a
   * member class. Unlike {@link #applyCaptureConversion()}, does not convert the type arguments of
   * this type itself. Returns this type if it is not a member class, or if it is neither an {@link
   * InstantiatedType} nor a {@link NonParameterizedType}.
   *
   * @return this type with capture conversion applied to its enclosing type
   */
  private ClassOrInterfaceType withCapturedEnclosingType() {
    if (!isMemberClass()) {
      return this;
    }
    ClassOrInterfaceType enclosing = enclosingType;
    if (this instanceof NonParameterizedType) {
      // A NonParameterizedType has no type arguments of its own to convert.
      return applyCaptureConversion();
    }
    if (this instanceof InstantiatedType) {
      InstantiatedType instantiatedType = (InstantiatedType) this;
      InstantiatedType result =
          new InstantiatedType(
              instantiatedType.getGenericClassType(), instantiatedType.getTypeArguments());
      result.setEnclosingType(enclosing.applyCaptureConversion());
      return result;
    }
    return this;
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
    if (!goalType.isGeneric()) {
      return substitutionForNonGenericGoal(goalType);
    }

    // Only a class or interface type can be a supertype of this type.  For example, no
    // substitution makes String an instantiation of the array type T[].
    if (!(goalType instanceof ClassOrInterfaceType)) {
      return null;
    }
    ClassOrInterfaceType goalClassType = (ClassOrInterfaceType) goalType;

    // The supertypes of a type whose enclosing type has a wildcard argument are those of its
    // capture conversion, such as Outer<?>.Derived where Derived extends Base<String>:  its
    // supertype Outer<CAP>.Base<String> binds the type variable of the enclosing goal type Outer<X>
    // to CAP, but the supertype Outer<?>.Base<String> of Outer<?>.Derived binds nothing.  Each
    // capture conversion creates new capture variables, so the supertype is computed only once:
    // the enclosing type matched below and the bindings from the supertype must come from the same
    // capture.  A goal type of this type's class that is neither a GenericClassType nor a
    // NonParameterizedType is matched against this type itself, not against a supertype, so the
    // capture is not needed:  Outer<?>.Inner<String> instantiates Outer<?>.Inner<Z> by matching the
    // wildcard owners directly.  Capturing would also resolve the bounds of the type parameters of
    // the enclosing class, which can name a class that is absent at run time.
    boolean sameClassGoal =
        goalType.runtimeClassIs(this.getRuntimeClass())
            && !(goalType instanceof GenericClassType)
            && !(goalType instanceof NonParameterizedType);
    boolean captured = isMemberClass() && enclosingType.hasWildcardArgument() && !sameClassGoal;
    if (captured
        && goalType instanceof NonParameterizedType
        && goalType.runtimeClassIs(this.getRuntimeClass())) {
      // A goal type that is a member class of this type's class that declares no type parameters,
      // such as Outer<?, X>.Plain for Outer<?, String>.Plain, is matched against this type itself.
      // Match the wildcard owners directly first, as for a goal type of this type's class above:
      // capturing would resolve the bounds of the type parameters of the enclosing class, which can
      // name a class that is absent at run time.  A capture variable does not match a wildcard of
      // the goal type, so if the direct match succeeds, then the match of the capture fails.  The
      // capture is still needed if the goal type binds a type variable to the wildcard itself, as
      // Outer<T>.Plain does.
      Substitution direct = getInstantiatingSubstitutionFrom(goalClassType, this);
      return direct != null
          ? direct
          : getInstantiatingSubstitutionFrom(goalClassType, applyCaptureConversion());
    }
    Substitution result =
        getInstantiatingSubstitutionFrom(goalClassType, captured ? applyCaptureConversion() : this);
    if (result == null && captured) {
      // A supertype that carries a wildcard argument unchanged matches a goal type with that
      // wildcard, which a capture variable does not match, as in
      // InstantiatedType.getInstantiatingSubstitution:  for Outer<T>.Derived that extends
      // Target<String>.Base<T>, the superclass of Outer<?>.Derived is Target<String>.Base<?>, which
      // binds X to String in Target<X>.Base<?>.  Likewise, Outer<String, ?>.Plain instantiates
      // Outer<X, ?>.Plain, and Outer<?>.Child, where Child extends Base<String>, instantiates
      // Outer<?>.Base<U>.
      result = getInstantiatingSubstitutionFrom(goalClassType, this);
    }
    if (result == null && !captured && !sameClassGoal && hasWildcardArgument()) {
      // Then match the supertypes of the capture conversion of this type, which has a wildcard
      // argument of its own.  Substituting a wildcard into a supertype can create an invalid type:
      // for `class Child<U> extends Owner.Base<U[]>`, the superclass of Child<?> would be an array
      // of a wildcard, but that of its capture conversion is Owner.Base<CAP[]>.
      result = getInstantiatingSubstitutionFrom(goalClassType, applyCaptureConversion());
    }
    return result;
  }

  /**
   * Returns the substitution that makes this type, or a supertype of it, an instantiation of the
   * given goal type, using the supertypes of {@code source}. Does the work of {@link
   * #getInstantiatingSubstitution(ReferenceType)}, after the case in which the goal type is a type
   * variable.
   *
   * @param goalType a generic class or interface type
   * @param source this type, or its capture conversion, whose supertypes are matched with {@code
   *     goalType}
   * @return a substitution that makes this type or a supertype of it an instantiation of {@code
   *     goalType}, or null if there is none
   */
  private @Nullable Substitution getInstantiatingSubstitutionFrom(
      ClassOrInterfaceType goalType, ClassOrInterfaceType source) {
    // This type, or a supertype, whose class is the goal type's class; or null if there is none.
    ClassOrInterfaceType matchingType;
    if (goalType instanceof GenericClassType) {
      if (source instanceof InstantiatedType
          && source.isMemberClass()
          && goalType.runtimeClassIs(source.getRuntimeClass())) {
        // Use this type, whose enclosing type gives the substitution below, if it is an
        // instantiation of the goal type's class.  Finding the supertype would apply capture
        // conversion to a wildcard in the enclosing type, as for
        // Outer<? extends Number>.Child<String>, where `class Child<V> extends Base<V>` is declared
        // in Outer<T>.  The enclosing-type and type-argument bindings both come from this type, so
        // they use the same capture variables.
        matchingType = source;
      } else {
        // source is already captured, or it is this type, whose enclosing type is not to be
        // captured; see getInstantiatingSubstitution.
        matchingType = source.getMatchingSupertypeWithoutCapture((GenericClassType) goalType);
      }
      if (matchingType == null && goalType.runtimeClassIs(this.getRuntimeClass())) {
        // This type is the goal type's class itself, in generic form or as a rawtype.
        matchingType = this;
      }
      // Otherwise, if matchingType is null, no supertype instantiates the goal type, as for a class
      // that extends the raw type of the goal type's class, so no substitution binds the goal
      // type's type parameters.
    } else if (goalType instanceof NonParameterizedType) {
      // The goal type is a member class of a generic class, such as Outer<E>.Inner; a
      // NonParameterizedType is generic only if it is such a type.  A member class is not an
      // interface, so only a superclass can match it.  The superclass of the capture conversion
      // supplies the type arguments of the enclosing type:  for Outer<?>.Derived, where Derived
      // extends Base, the superclass Outer<CAP>.Base binds T to CAP in Outer<T>.Base.
      matchingType = source.getSuperclassOfClass(goalType.getRuntimeClass());
    } else if (goalType.runtimeClassIs(this.getRuntimeClass())) {
      if (goalType instanceof InstantiatedType && this instanceof NonParameterizedType) {
        // This type is raw, as raw Plain.Base is for the goal type Plain.Base<X>, or raw
        // Owner.Base for the goal type Owner.Base<U>.  A raw type supplies no type arguments, so it
        // would leave the type arguments of the goal type unbound.  (A NonParameterizedType of the
        // goal type's class, which is generic, is raw.)
        return null;
      }
      // InstantiatedType.getInstantiatingSubstitution matches the type arguments of an
      // InstantiatedType goal type of this type's class.
      matchingType = this;
    } else if (goalType.isMemberClass()) {
      // The goal type is a parameterized member class, such as Outer<E>.Inner<F>, and this type's
      // class may be a strict subclass of the goal type's class, possibly a member of a different
      // class or not a member class at all, as for B.Sub or C that extends
      // A<String>.Base<Integer>.  The enclosing type of this type, if any, is unrelated to that of
      // the goal type, so match the goal type against the superclass of this type whose class is
      // the goal type's class.  A member class is not an interface, so only a superclass can match
      // it.  Matching the goal type against the superclass as a whole lets its own type
      // arguments, as well as those of its enclosing type, bind the type variables of the goal
      // type:  for Child extends Outer<Integer>.Parent<String> and Outer<X>.Parent<Y>, Y is bound
      // to String.  The superclass is also computed only once, so that both parts of the match
      // use the same capture variables of any wildcard in the enclosing type of this type.
      ClassOrInterfaceType supertype = source.getSuperclassOfClass(goalType.getRuntimeClass());
      if (!(supertype instanceof InstantiatedType)) {
        // There is no such superclass, or it is raw, as for Child extends Outer.Parent.  A raw
        // superclass supplies no type arguments for those of the goal type, such as
        // Outer<X>.Parent<Y>, so it does not instantiate the goal type, although its enclosing
        // type can match that of the goal type.
        return null;
      }
      return supertype.getInstantiatingSubstitution(goalType);
    } else if (goalType instanceof InstantiatedType) {
      // The goal type is an instantiation of another class that is not a member class, such as
      // Base<U> for a class Child that extends Base<String>, or for the generic class Sub<V> that
      // extends Base<V>.  (InstantiatedType#getInstantiatingSubstitution handles an
      // InstantiatedType receiver.)  Match the goal type against the supertype of this type whose
      // class is the goal type's class, whose type arguments bind those of the goal type.  A raw
      // supertype, which getMatchingSupertype does not return, does not instantiate the goal type.
      // As above, the lookup does not capture the enclosing type of source:  for
      // Outer<T>.Child extends Pair<T, String>, the uncaptured retry in
      // getInstantiatingSubstitution finds the supertype Pair<?, String> of Outer<?>.Child, which
      // binds X to String in Pair<?, X>.
      InstantiatedType supertype =
          source.getMatchingSupertypeWithoutCapture(
              ((InstantiatedType) goalType).getGenericClassType());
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
    if (matchingType.isMemberClass() && goalType.isMemberClass()) {
      ClassOrInterfaceType matchingEnclosingType = matchingType.enclosingType;
      ClassOrInterfaceType enclosingGoalType = goalType.enclosingType;
      if (enclosingGoalType.isGeneric()) {
        substitution = matchingEnclosingType.getInstantiatingSubstitution(enclosingGoalType);
        if (substitution == null) {
          return null;
        }
      } else if (!Subtyping.isIdentical(matchingEnclosingType, enclosingGoalType)) {
        // No substitution instantiates a non-generic enclosing type:  an enclosing type with no
        // type variables binds none, so it must match exactly, as isInstantiationOf requires.  For
        // example, Outer<Integer>.Inner2<Long> does not instantiate Outer<String>.Inner2<U>, nor
        // Outer<? extends Number>.Inner2<U>, even though Outer<Integer> is a subtype of
        // Outer<? extends Number>.  Subtyping.isIdentical also compares the enclosing types of the
        // enclosing types, which InstantiatedType.equals does not:  Outer<String>.Middle<Integer>
        // is not Outer<Number>.Middle<Integer>.
        return null;
      }
    }

    if (goalType instanceof GenericClassType && matchingType instanceof InstantiatedType) {
      // The type substitution of the matching type maps the type parameters of the goal type,
      // including those of its enclosing classes.  The enclosing type of the matching type can
      // differ from that of this type, as for Outer<String>.Sub that extends Outer<Integer>.Inner,
      // so the enclosing type of this type does not contribute to the substitution.  The
      // substitution above is from the enclosing type of the matching type, so it is consistent
      // with the matching type's substitution.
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
   * Returns the empty substitution if this type or a supertype of it is identical to {@code
   * goalType}, which is not generic; otherwise returns null. No substitution makes a type, or a
   * supertype of it, a different non-generic type. For example, for {@code Child extends
   * Outer<String>.Inner}, the result is the empty substitution for the goal type {@code
   * Outer<String>.Inner}, and null for the goal type {@code Outer<Long>.Inner}.
   *
   * @param goalType a type that is not generic
   * @return the empty substitution if this type or a supertype of it is {@code goalType}, or null
   */
  /*package*/ @Nullable Substitution substitutionForNonGenericGoal(ReferenceType goalType) {
    // getInstantiatingSubstitutionforTypeVariable returns the empty substitution if this type is
    // identical to goalType, but that comparison does not examine the supertypes of this type.
    if (!(goalType instanceof ClassOrInterfaceType)
        || !goalType.getRuntimeClass().isAssignableFrom(this.getRuntimeClass())) {
      return null;
    }
    // GenericClassType.getSuperclass() and GenericClassType.getInterfaces() are erased, so they
    // would lose the type arguments of a declared supertype such as Outer<String>.Inner.  The
    // equivalent InstantiatedType has the supertypes that the class declares.
    ClassOrInterfaceType receiver =
        this instanceof GenericClassType ? ((GenericClassType) this).toInstantiatedType() : this;
    for (ClassOrInterfaceType supertype : receiver.getSupertypesInclusive()) {
      // Subtyping.isIdentical compares the enclosing types, which InstantiatedType.equals does not.
      if (Subtyping.isIdentical(supertype, goalType)) {
        return Substitution.EMPTY;
      }
    }
    return null;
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
   * Returns the enclosing type of this type's view of the class of the given member class type. It
   * differs from this type's own enclosing type if a superclass is a member of another
   * instantiation of the enclosing class: if {@code Outer<T>.Derived<V>} extends {@code
   * Outer<String>.Base<V>}, then for {@code Outer<Integer>.Derived<Long>} and the class of {@code
   * Outer<T>.Base<U>}, the result is {@code Outer<String>}. A superclass whose enclosing type is
   * not given explicitly, as when Derived extends {@code Base<V>}, has the enclosing type of this
   * type.
   *
   * @param goalClassType a member class type whose class is that of this type or of a superclass
   * @return the enclosing type of this type's view of the class of {@code goalClassType}, or null
   *     if no superclass of this type is of that class
   */
  private @Nullable ClassOrInterfaceType getEnclosingTypeFor(ClassOrInterfaceType goalClassType) {
    // A member class is not an interface, so only a superclass can be of its class.
    ClassOrInterfaceType view = getSuperclassOfClass(goalClassType.getRuntimeClass());
    if (view == null) {
      return null;
    }
    return view.isMemberClass() ? view.enclosingType : enclosingType;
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
   * Outer<T>.Middle<U>.Inner<T>}. The result then also contains each type variable of the enclosing
   * type of {@code goalType} that matching the enclosing types leaves unbound, because it is
   * matched with itself: {@code Outer<A, String>.Inner<Integer>} does not instantiate {@code
   * Outer<A, Y>.Inner<A>}. Otherwise, returns the empty list.
   *
   * <p>The enclosing types are the same if they are identical, as determined by {@link
   * TypeVariable#areIdentical(ReferenceType, ReferenceType)}, not merely equal: for {@code
   * Outer<Acopy>.Inner<Integer>} and the goal {@code Outer<A>.Inner<Y>}, where {@code Acopy} is a
   * copy of {@code A} with other bounds, matching the enclosing types binds {@code A} to {@code
   * Acopy}, so {@code A} is not fixed.
   *
   * @param goalType the goal type of a match
   * @return the type variables that the match must not map to another type
   */
  /*package*/ final List<TypeVariable> getFixedEnclosingTypeParameters(ReferenceType goalType) {
    return getFixedEnclosingTypeParameters(goalType, null);
  }

  /**
   * Returns the type variables that a match of this type against the given goal type must leave
   * unchanged, as {@link #getFixedEnclosingTypeParameters(ReferenceType)} does, but using the given
   * match of the enclosing types, if it is non-null, rather than matching them again. Matching the
   * enclosing types again at each level of nesting would take time exponential in the depth of
   * nesting.
   *
   * <p>A type variable of an enclosing type of {@code goalType} is fixed if {@code enclosingMatch}
   * does not map it. The match of an enclosing type extends the match of its own enclosing type,
   * and it maps a type variable that the latter leaves unbound only to itself, because such a type
   * variable is fixed in that match; so {@code enclosingMatch} also serves for the enclosing types
   * further out.
   *
   * @param goalType the goal type of a match
   * @param enclosingMatch the substitution that makes the enclosing type of this type's view of the
   *     goal type's class an instantiation of the enclosing type of {@code goalType}, or null to
   *     compute it
   * @return the type variables that the match must not map to another type
   */
  /*package*/ final List<TypeVariable> getFixedEnclosingTypeParameters(
      ReferenceType goalType, @Nullable Substitution enclosingMatch) {
    if (!(goalType instanceof ClassOrInterfaceType)) {
      return new ArrayList<>(0);
    }
    ClassOrInterfaceType goalClassType = (ClassOrInterfaceType) goalType;
    if (!goalClassType.isMemberClass()
        || !goalClassType.getRuntimeClass().isAssignableFrom(this.getRuntimeClass())) {
      return new ArrayList<>(0);
    }
    ClassOrInterfaceType enclosingGoalType = goalClassType.enclosingType;
    ClassOrInterfaceType thisEnclosingType = getEnclosingTypeFor(goalClassType);
    if (enclosingGoalType == null || thisEnclosingType == null) {
      return new ArrayList<>(0);
    }
    // Not `equals`, which ignores the bounds of type variables:  an enclosing type that differs
    // from the goal's only in the bounds of a type variable binds that type variable.
    if (TypeVariable.areIdentical(enclosingGoalType, thisEnclosingType)) {
      return enclosingGoalType.getTypeParameters();
    }
    Substitution match = null;
    if (enclosingGoalType.isGeneric()) {
      match =
          enclosingMatch != null
              ? enclosingMatch
              : thisEnclosingType.getInstantiatingSubstitution(enclosingGoalType);
    }
    List<TypeVariable> result =
        new ArrayList<>(
            thisEnclosingType.getFixedEnclosingTypeParameters(enclosingGoalType, match));
    // Matching the enclosing types binds no type variable that is matched with itself, as A in
    // Outer<A, String> and Outer<A, Y>.  Such a type variable is fixed, too:  otherwise,
    // Outer<A, String>.Inner<Integer> would instantiate Outer<A, Y>.Inner<A>, by binding A to
    // Integer, which would make the enclosing type of the goal Outer<Integer, String>.
    if (match != null) {
      for (TypeVariable variable : enclosingGoalType.getTypeParameters()) {
        if (match.get(variable) == null && !result.contains(variable)) {
          result.add(variable);
        }
      }
    }
    return result;
  }

  /**
   * Returns this type, or the direct or indirect superclass of this type, whose class is the given
   * class, unless erasure produced it. Returns null if there is no such type, or if a raw type in
   * the superclass chain erased it.
   *
   * <p>The direct supertypes of a raw type are erased (JLS section 4.8). The erasure of a class
   * that is generic, or that is a member class of a generic class, is raw, so its own supertypes
   * are erased too. The erasure of any other class is the class itself, whose supertypes are the
   * ones that it declares. For example, if {@code Sub<U> extends Outer<String>.Inner}, then the
   * superclass of raw {@code Sub} is the erasure {@code Outer.Inner}, so the result for raw {@code
   * Sub} and {@code Inner} is null. But if {@code Sub<U> extends Bridge} and {@code Bridge extends
   * Outer<String>.Inner}, then the superclass of raw {@code Sub} is {@code Bridge}, whose
   * superclass is {@code Outer<String>.Inner}, which is the result. A raw superclass that a class
   * declares, as in {@code Child extends Sub} for generic {@code Sub}, is not produced by erasure,
   * so the result for {@code Child} and {@code Sub} is raw {@code Sub}. That holds even for raw
   * {@code GenericChild}, where {@code GenericChild<X> extends Sub}: the erasure of raw {@code Sub}
   * is itself.
   *
   * <p>As in {@code getSuperclassOfClass}, the superclass of a {@link GenericClassType} that is not
   * the erasure of a supertype of a raw type is the one that its class declares, with its type
   * arguments.
   *
   * @param c a class
   * @return this type or its superclass whose class is {@code c}, or null if there is none or a raw
   *     type erased it
   */
  /*package*/ final @Nullable ClassOrInterfaceType getUnerasedSuperclassOfClass(Class<?> c) {
    if (!c.isAssignableFrom(this.getRuntimeClass())) {
      return null;
    }
    ClassOrInterfaceType t = this;
    // True if the supertypes of t are erased.  They are erased for a member class of a raw type
    // too, even if the member class declares no type parameters, as for raw Outer.Child where
    // Outer<T>.Child extends Outer<T>.Parent.  As in the loop below, isRawtype() would be false
    // for such a type.
    boolean erased = t.isRawOrMemberOfRaw();
    // True if erasure produced t:  it is the erasure of a supertype of a raw type, and that erasure
    // differs from the supertype.  A raw type that a class declares as its superclass, as in
    // `Child extends Base` for generic Base, is not produced by erasure, though its own supertypes
    // are erased.
    boolean producedByErasure = false;
    while (t != null && !t.runtimeClassIs(c)) {
      ClassOrInterfaceType superclass =
          !erased && t instanceof GenericClassType
              ? ((GenericClassType) t).getSuperclass(Substitution.EMPTY)
              : t.getSuperclass();
      if (superclass != null) {
        boolean superclassIsGeneric = hasGenericDeclaration(superclass.getRuntimeClass());
        // The erasure of a declared superclass that is already raw, as in `GenericChild<X>
        // extends Sub` for generic Sub, is that superclass itself.
        producedByErasure =
            erased
                && superclassIsGeneric
                && !(t.getRuntimeClass().getGenericSuperclass() instanceof Class<?>);
        // The supertypes of a raw superclass are erased, whether or not erasure produced it.
        erased = erased ? superclassIsGeneric : superclass.isRawOrMemberOfRaw();
      }
      t = superclass;
    }
    return producedByErasure ? null : t;
  }

  /**
   * Returns true if the given class, or a class that encloses it as a member class (not a static
   * nested class), declares type parameters. The erasure of a type of such a class is raw.
   *
   * @param c a class
   * @return true if {@code c} or a class that encloses it as a member class is generic
   */
  private static boolean hasGenericDeclaration(Class<?> c) {
    for (Class<?> k = c; k != null; k = k.getEnclosingClass()) {
      if (k.getTypeParameters().length > 0) {
        return true;
      }
      if (!k.isMemberClass() || java.lang.reflect.Modifier.isStatic(k.getModifiers())) {
        return false;
      }
    }
    return false;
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
   * Returns true if this type or one of its supertypes is the raw type of {@code c}. For example,
   * if {@code class Sub extends Outer} for a generic class {@code Outer}, then {@code Sub} has the
   * raw supertype {@code Outer}.
   *
   * <p>Every supertype of a raw type is erased (JLS section 4.8), even a supertype of a non-generic
   * supertype. For example, if {@code class Sub<X> extends Mid} and {@code class Mid extends
   * Outer<String>}, then raw {@code Sub} has the raw supertype {@code Outer}. The result of {@link
   * #getSupertypesInclusive()} is erased only up to the first non-generic supertype.
   *
   * @param c a class or interface
   * @return true if this type or one of its supertypes is the raw type of {@code c}; false if there
   *     is no such type, if {@code c} is neither generic nor an inner class of a generic class, or
   *     if none was found because a class that a supertype's declaration names is absent at run
   *     time
   */
  public boolean hasRawSupertype(Class<?> c) {
    if (!c.isAssignableFrom(this.getRuntimeClass()) || !forClass(c).isGeneric()) {
      return false;
    }
    // This does not call getSupertypesInclusive(), which reads the declarations of all supertypes.
    // Reading a declaration throws TypeNotPresentException if it names a class that is absent at
    // run time.  So, test each type before reading its declaration, and read only the declarations
    // that can lead to c.
    Set<ClassOrInterfaceType> visited = new LinkedHashSet<>();
    Queue<ClassOrInterfaceType> worklist = new ArrayDeque<>();
    worklist.add(this);
    while (!worklist.isEmpty()) {
      ClassOrInterfaceType t = worklist.remove();
      if (!c.isAssignableFrom(t.getRuntimeClass()) || !visited.add(t)) {
        continue;
      }
      if (t.isRawtype()) {
        return true;
      }
      // GenericClassType.getSuperclass() and GenericClassType.getInterfaces() return the generic
      // forms of the supertypes, such as Base<E> for `class G<T> extends Base`.  Use the supertypes
      // that the class declares, such as raw Base.
      GenericClassType genericType = t instanceof GenericClassType ? (GenericClassType) t : null;
      try {
        ClassOrInterfaceType superclass =
            genericType != null ? genericType.getSuperclass(Substitution.EMPTY) : t.getSuperclass();
        if (superclass != null) {
          worklist.add(superclass);
        }
      } catch (TypeNotPresentException e) {
        // Another supertype might lead to a raw type.
      }
      if (c.isInterface()) {
        try {
          worklist.addAll(
              genericType != null
                  ? genericType.getInterfaces(Substitution.EMPTY)
                  : t.getInterfaces());
        } catch (TypeNotPresentException e) {
          // Another supertype might lead to a raw type.
        }
      }
    }
    return false;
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
    if (this.isMemberClass() && (otherType instanceof ClassOrInterfaceType)) {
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
    return !isStatic() && isNestedClass();
  }

  /**
   * Returns the enclosing type of this member class, such as {@code Outer<String>} for {@code
   * Outer<String>.Inner}. Returns null for a local or anonymous class, which has an enclosing class
   * but is not a member of it.
   *
   * @return the enclosing type of this type, or null if this type is not a member class
   */
  @Pure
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

  /**
   * Returns true if this type is the only type of its class: it is a {@link NonParameterizedType}
   * that is not raw, and if it is a member class, the same holds for its enclosing type. Examples
   * are {@code String} and {@code Host.Inner}, where neither {@code Host} nor {@code Inner} is
   * generic. Then a type is a subtype of this type if and only if its class is a subclass of this
   * type's class. Unlike a test of the declarations of the enclosing classes, this examines only
   * the representation of this type, so it reads no generic signature.
   *
   * @return true if this type is the only type of its class
   */
  /*package*/ final boolean isOnlyTypeOfItsClass() {
    ClassOrInterfaceType type = this;
    while (true) {
      if (!(type instanceof NonParameterizedType) || type.isRawtype()) {
        return false;
      }
      if (!type.isMemberClass()) {
        return true;
      }
      type = type.enclosingType;
    }
  }

  /**
   * Returns true if this type is a raw type or a member class of a raw type, as {@code Outer.Inner}
   * is for raw {@code Outer}. A member class of a raw type is raw (JLS section 4.8). The supertypes
   * of such a type are erased. A local or anonymous class is not a member class, so its supertypes
   * are not erased even if its enclosing class is raw.
   *
   * @return true if this type or one of its enclosing types is a raw type
   */
  /*package*/ final boolean isRawOrMemberOfRaw() {
    ClassOrInterfaceType type = this;
    while (type != null) {
      if (type.isRawtype()) {
        return true;
      }
      type = type.getEnclosingType();
    }
    return false;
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
    // Subtyping, in which the type parameter T of Outer<T>.Parent stands for itself, would reject
    // raw Outer.Child as a subtype of the generic form Outer<T>.Parent.  But this method treats a
    // raw type as a subtype of the generic form of its class.
    if (isRawSubclassOfGenericForm(otherRefType)) {
      return true;
    }
    // Subtyping compares the type arguments of a parameterized type by containment, not equality:
    // Integer is a subtype of Comparable<? super Integer>.  The supertypes of a rawtype are
    // erasures, so Subtyping finds no parameterized supertype of a rawtype to compare.
    boolean comparesTypeArguments = otherRefType instanceof InstantiatedType;
    // For a member class that declares no type parameters, of a parameterized type, such as
    // Outer<? extends Number>.Inner, the type arguments of the enclosing types are compared by
    // containment, not equality:  O<String>.Plain is a subtype of O<?>.Plain, and
    // Outer<? extends Number> contains Outer<Integer>.  The supertype search below compares
    // enclosing types by equality instead, so Subtyping's result is final.  Subtyping compares
    // each enclosing type.  Its own test selects the types to dispatch there; Subtyping would call
    // this method again for a type that it does not compare that way, such as a member of a raw
    // type.  A member class of a raw type, whose owner chain reaches a raw type before any
    // parameterized type, is raw (JLS section 4.8), so the supertype search handles it.
    boolean comparesEnclosingTypes =
        otherRefType instanceof NonParameterizedType
            && otherRefType.isParameterized()
            && Subtyping.hasNonRawOwner(otherRefType);
    // Subtyping compares a GenericClassType as the equivalent InstantiatedType, whose type
    // arguments are the type parameters of the class.  Creating them resolves their bounds, which
    // can name a class that is absent at run time, as for MissingBoundChild<X extends MissingArg>
    // extends PlainParent<String>.  For a goal type of another class, the search of the declared
    // supertypes below suffices:  it compares the supertype of the goal type's class with the goal
    // type by containment, and it does not resolve the bounds of the type parameters of this type.
    boolean otherClassOfGeneric =
        this instanceof GenericClassType && !otherRefType.runtimeClassIs(getRuntimeClass());
    // The runtime classes are compared first:  no type of an unrelated class is a subtype, and
    // Subtyping would read the type parameters of this type's class, whose bounds can name a class
    // that is absent at run time.
    // True if Subtyping has rejected otherRefType.  The search of the declared supertypes below
    // then only reports compatibility that Subtyping does not, such as for a raw type.
    boolean subtypingRejected = false;
    if ((comparesTypeArguments || comparesEnclosingTypes) && !otherClassOfGeneric) {
      boolean result =
          otherRefType.getRuntimeClass().isAssignableFrom(this.getRuntimeClass())
              && Subtyping.isSubtypeOrEqual(this, otherRefType, Substitution.EMPTY);
      if (result || comparesEnclosingTypes) {
        return result;
      }
      subtypingRejected = true;
    }
    // For a member class that declares no type parameters, such as Outer<?>.Inner, compare this
    // type's supertype of that class by containment of the enclosing type, as
    // NonParameterizedType.isSubtypeOfOrEqualTo does.  The supertype search below compares with
    // equals, so it would not report that a subclass of Outer<String>.Inner is a subtype of
    // Outer<?>.Inner.  A member class is not an interface, so the supertype is a superclass.  A
    // superclass that erasure produced is excluded:  raw Sub, where Sub<U> extends
    // Outer<String>.Inner, has the erased superclass Outer.Inner, so raw Sub is assignable to
    // Outer<?>.Inner only by unchecked conversion.  But if Sub<U> extends Bridge, which extends
    // Outer<String>.Inner, then raw Sub is a subtype of Outer<?>.Inner.  The superclass of a
    // GenericClassType, such as Sub<U>, has the type arguments that its class declares.
    if (otherRefType instanceof NonParameterizedType
        && otherRefType.isMemberClass()
        && !this.runtimeClassIs(otherRefType.getRuntimeClass())
        && otherRefType.getRuntimeClass().isAssignableFrom(this.getRuntimeClass())) {
      ClassOrInterfaceType supertype = getUnerasedSuperclassOfClass(otherRefType.getRuntimeClass());
      if (supertype != null && supertype.isSubtypeOfOrEqualTo(otherRefType)) {
        return true;
      }
    }
    try {
      if (otherRefType.isInterface()) {
        return this.isSubinterfaceOf(otherRefType);
      } else {
        return this.isSubclassOf(otherRefType);
      }
    } catch (TypeNotPresentException e) {
      // The search read a signature that names a class that is absent at run time, as for Child
      // extends Base implements Broken, where Broken extends Supplier<String>, Consumer<Missing>,
      // and Base implements Supplier<String>.  Subtyping found the supertype through Base and
      // rejected otherRefType, such as Supplier<Object>; keep its result.
      if (subtypingRejected) {
        return false;
      }
      throw e;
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

    // As in getMatchingSupertype, use the supertypes with the type arguments that the class
    // declares.  GenericClassType.getInterfaces() and GenericClassType.getSuperclass() return their
    // erased forms:  for FixedTag<X> implements Tag<String>, the generic form Tag<E> rather than
    // Tag<String>, which would wrongly be a subtype of Tag<? extends E>.
    GenericClassType genericThis =
        this instanceof GenericClassType ? (GenericClassType) this : null;
    ClassOrInterfaceType superclass =
        genericThis != null ? genericThis.getSuperclass(Substitution.EMPTY) : this.getSuperclass();
    if (superclass != null && !superclass.isObject()) {
      if (superclass.isSubinterfaceOf(otherInterface)) {
        return true;
      }
    }

    // As in getMatchingSupertype, read the generic interfaces only if one of them can lead to
    // otherInterface.  Reading them can throw TypeNotPresentException.
    if (!hasDirectInterfaceAssignableTo(otherInterface.getRuntimeClass())) {
      return false;
    }
    List<ClassOrInterfaceType> interfaces =
        genericThis != null ? genericThis.getInterfaces(Substitution.EMPTY) : getInterfaces();
    for (ClassOrInterfaceType iface : interfaces) { // directly implemented interfaces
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
      if (iface.runtimeClassIs(otherInterface.getRuntimeClass())) {
        if (iface.isSubtypeOfOrEqualTo(otherInterface)) {
          return true;
        }
        // The strict superinterfaces of iface are of other classes, so none of them is a subtype of
        // otherInterface.
        continue;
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
   * Returns true if this type is raw or a member class of a raw type, {@code otherType} is the
   * generic form of a member class of a parameterized type, such as {@code Outer<T>.Parent}, and
   * the class of {@code otherType} is a strict superclass of the class of this type. For example,
   * this returns true for raw {@code Outer.Child}, where {@code Outer<T>.Child extends
   * Outer<T>.Parent}.
   *
   * <p>The superclass of such a raw type is erased (JLS section 4.8), so it is raw {@code
   * Outer.Parent}, which is a subtype of the generic form {@code Outer<T>.Parent}; see {@link
   * NonParameterizedType#isSubtypeOfOrEqualTo(Type)}. That method treats every type of a class, raw
   * or not, as a subtype of the generic form of the class, so this holds however far up the
   * superclass chain the class of {@code otherType} is.
   *
   * @param otherType a possible supertype
   * @return true if this type is a raw subclass of the generic form {@code otherType}
   */
  private boolean isRawSubclassOfGenericForm(ClassOrInterfaceType otherType) {
    return otherType instanceof NonParameterizedType
        && otherType.isMemberClass()
        && !otherType.isInterface()
        && !this.runtimeClassIs(otherType.getRuntimeClass())
        && otherType.getRuntimeClass().isAssignableFrom(this.getRuntimeClass())
        && Subtyping.hasNonRawOwner(otherType)
        && otherType.isGenericForm()
        && this.isRawOrMemberOfRaw();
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

    // These tests read no generic signature, which can name a class that is absent at run time.
    if (!otherClass.getRuntimeClass().isAssignableFrom(this.getRuntimeClass())) {
      return false;
    }
    if (isRawSubclassOfGenericForm(otherClass)) {
      return true;
    }
    if (otherClass.isOnlyTypeOfItsClass()) {
      // Every type of a subclass of the class is a subtype of otherClass, as for Host.Inner where
      // Host is not generic.  Reading the generic superclass of this type could fail if it names a
      // class that is absent at run time.
      return true;
    }

    if (this.equals(otherClass)) {
      return true;
    }
    // The superclass of a GenericClassType is that of its erased class, which has lost the type
    // arguments of the declared superclass:  for Child<X> extends Parent<String>, it is the generic
    // class Parent, which is a subtype of Parent<? extends Number>.  The declared superclass is
    // Parent<String>.  Reading it does not compute the type parameters of this type, whose bounds
    // can name a class that is absent at run time.  If otherClass is also a GenericClassType whose
    // enclosing type does not constrain it, then the erased superclass, which reads no generic
    // signature, matches it:  the declared superclass would supply type arguments that otherClass
    // does not constrain, and reading it throws TypeNotPresentException if it names a class that
    // is absent at run time.
    boolean useDeclaredSuperclass =
        this instanceof GenericClassType
            && !(otherClass instanceof GenericClassType
                && otherClass.constrainingEnclosingType() == null);
    ClassOrInterfaceType declaredSuperclass =
        useDeclaredSuperclass
            ? ((GenericClassType) this).getSuperclass(Substitution.EMPTY)
            : this.getSuperclass();
    for (ClassOrInterfaceType current = declaredSuperclass;
        current != null;
        current = current.getSuperclass()) {
      if (current.equals(otherClass)) {
        return true;
      }
      // A strict superclass of the same class as otherClass can be a subtype of otherClass without
      // being equal to it, as Outer<String>.Inner is a subtype of Outer<T>.Inner and of
      // Outer<?>.Inner.  The recursive call does not recurse further, because the strict
      // superclasses of current are of other classes.  (This test is not applied to this type
      // itself, because isSubtypeOfOrEqualTo calls this method.)  A superclass that erasure
      // produced is excluded:  raw Sub, where Sub<U> extends Outer<String>.Inner, has the erased
      // superclass Outer.Inner, so raw Sub is assignable to Outer<?>.Inner only by unchecked
      // conversion.  But the erasure of a non-generic class, such as Bridge in Sub<U> extends
      // Bridge, has the superclass that the class declares; see getUnerasedSuperclassOfClass.
      if (current.runtimeClassIs(otherClass.getRuntimeClass())) {
        // Not `current`, which lacks the type arguments of the superclass of a generic-form type:
        // for GSub<X> extends Outer<String>.Base<Integer>, it is the generic form Outer<T>.Base<U>.
        ClassOrInterfaceType superclass =
            getUnerasedSuperclassOfClass(otherClass.getRuntimeClass());
        return superclass != null && superclass.isSubtypeOfOrEqualTo(otherClass);
      }
    }
    return false;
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

  /**
   * Returns the type arguments of this type, followed by those of its enclosing types, if this type
   * is a member class. For example, for {@code Outer<String>.Inner<Integer>}, the result is {@code
   * [Integer, String]}, and for {@code Outer<String>.Inner}, where {@code Inner} declares no type
   * parameters, the result is {@code [String]}.
   *
   * @return the type arguments of this type and of the types that enclose it as a member class
   */
  public List<TypeArgument> getTypeArgumentsWithEnclosing() {
    List<TypeArgument> result = new ArrayList<>(getTypeArguments());
    ClassOrInterfaceType enclosing = getEnclosingType();
    if (enclosing != null) {
      result.addAll(enclosing.getTypeArgumentsWithEnclosing());
    }
    return result;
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
