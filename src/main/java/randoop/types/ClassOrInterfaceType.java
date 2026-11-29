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

    // Each of these sets the enclosing type of the result before caching it.  Setting it here,
    // after the result is cached and visible to other threads, would be a data race.
    if (classType.getTypeParameters().length > 0) {
      return ParameterizedType.forClass(classType);
    } else {
      return NonParameterizedType.forClass(classType);
    }
  }

  /**
   * Creates a {@code ClassOrInterfaceType} object for a given {@code java.lang.reflect.Type}
   * reference. If type is a {@code java.lang.reflect.ParameterizedType}, then calls {@link
   * ParameterizedType#forType(java.lang.reflect.Type)}. Otherwise, if type is a {@code Class}
   * object, calls {@link #forClass(Class)}.
   *
   * @param type the type reference
   * @return the {@code ClassOrInterfaceType} object for the given type
   */
  public static ClassOrInterfaceType forType(java.lang.reflect.Type type) {

    if (type instanceof java.lang.reflect.ParameterizedType) {
      java.lang.reflect.ParameterizedType t = (java.lang.reflect.ParameterizedType) type;
      Class<?> rawType = (Class<?>) t.getRawType();
      // If the type arguments of the owner type, and of its own owner types, are the type
      // parameters of the declarations of the enclosing classes, then the enclosing type from the
      // declaration of the member class is correct, and getPreservedOwnerType returns null.
      // Otherwise, the owner type is preserved.
      java.lang.reflect.ParameterizedType ownerType = getPreservedOwnerType(t);
      // A member class with no type parameters of its own, such as Outer<E>.Inner, shows up as a
      // ParameterizedType whose owner type supplies the type arguments.
      if (rawType.getTypeParameters().length == 0) {
        if (ownerType != null) {
          // Use the owner type rather than the enclosing class, because the owner type's type
          // arguments may differ from the enclosing class's type parameters.  For example, in
          // `<E> void m(Outer<E>.Inner inner)`, the owner type is `Outer<E>` where `E` is the
          // method's type parameter, not the type parameter declared by `Outer`.
          // Do not use NonParameterizedType.forClass, which returns a shared cached object.
          NonParameterizedType result = new NonParameterizedType(rawType);
          result.enclosingType = forType(ownerType);
          return result;
        }
        return forClass(rawType);
      }
      // For a generic member class, such as Middle in Outer<String>.Middle<Integer>,
      // ParameterizedType.forType keeps the owner type, whose type arguments its own member
      // classes and supertypes may use.  It also supplies an enclosing type for an owner type in
      // declaration form, as in Outer<T>.Middle<Integer>.
      return ParameterizedType.forType(t);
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
   * Returns the owner type of the given parameterized type, if the conversion of the type to a
   * {@link ClassOrInterfaceType} uses that owner type as the enclosing type. This is so if the type
   * is a member class (not a static nested class) and the owner type is a parameterized type that
   * is not the type that the declaration of the enclosing class denotes. For example, the result
   * for {@code Outer<String>.Inner} is {@code Outer<String>}. Otherwise, returns null, and the
   * conversion uses the enclosing type of the class declaration.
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
    if (ownerType instanceof java.lang.reflect.ParameterizedType
        && !java.lang.reflect.Modifier.isStatic(((Class<?>) type.getRawType()).getModifiers())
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
    ClassOrInterfaceType enclosingThis = this.enclosingType;
    ClassOrInterfaceType enclosingOther = otherType.enclosingType;
    return Objects.equals(enclosingThis, enclosingOther);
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
      type.enclosingType = substituteEnclosingType(substitution);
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
   * <p>If this type is a member class whose enclosing type has a wildcard type argument, as in
   * {@code Outer<? extends Number>.Inner}, the search starts from this type with capture conversion
   * applied to its enclosing type. Otherwise, a supertype such as {@code ArrayList<T>}, for {@code
   * class Inner extends ArrayList<T>} declared in {@code Outer<T>}, would keep the type parameter
   * {@code T} of {@code Outer} rather than the capture of {@code ? extends Number}.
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
    if (goalType.isInterface()) {
      for (ClassOrInterfaceType interfaceType : this.getInterfaces()) {
        if (goalType.getRuntimeClass().isAssignableFrom(interfaceType.getRuntimeClass())) {
          // A member class of a parameterized type, such as Outer<String>.Inner, is parameterized
          // but is not an InstantiatedType.
          if (interfaceType instanceof InstantiatedType) {
            InstantiatedType type = (InstantiatedType) interfaceType;
            if (type.runtimeClassIs(goalType.getRuntimeClass())
                && type.isInstantiationOf(goalType)) {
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

    ClassOrInterfaceType superclass = this.getSuperclass();
    if (superclass != null
        && !superclass.isObject()
        && goalType.getRuntimeClass().isAssignableFrom(superclass.getRuntimeClass())) {

      // isInstantiationOf can be true for a member class of another class, if the enclosing types
      // match, so also check the class.
      if (superclass.runtimeClassIs(goalType.getRuntimeClass())) {
        // A raw superclass, as for `class Child extends Parent`, does not instantiate the goal.
        return superclass instanceof InstantiatedType && superclass.isInstantiationOf(goalType)
            ? (InstantiatedType) superclass
            : null;
      }

      return superclass.getMatchingSupertype(goalType);
    }

    return null;
  }

  /**
   * Returns this type, but with capture conversion applied to its enclosing type, if this type is a
   * member class. Unlike {@link #applyCaptureConversion()}, does not convert the type arguments of
   * this type itself. Returns this type if it is not a member class, or if it is neither an {@link
   * InstantiatedType} nor a {@link NonParameterizedType}.
   *
   * <p>The capture conversion of the enclosing type is the one that {@link #getSuperclass()} and
   * {@link #getInterfaces()} use (see {@link #getCapturedEnclosingType(ClassOrInterfaceType)}), so
   * the supertypes found through the result have the same capture variables as those found through
   * this type.
   *
   * @return this type with capture conversion applied to its enclosing type
   */
  @SuppressWarnings("ReferenceEquality") // test whether capture conversion created a new type
  private ClassOrInterfaceType withCapturedEnclosingType() {
    if (!isMemberClass()) {
      return this;
    }
    ClassOrInterfaceType capturedEnclosingType = getCapturedEnclosingType(enclosingType);
    if (capturedEnclosingType == enclosingType) {
      return this;
    }
    if (this instanceof NonParameterizedType) {
      // A NonParameterizedType has no type arguments of its own to convert.
      NonParameterizedType result = new NonParameterizedType(getRuntimeClass());
      result.enclosingType = capturedEnclosingType;
      return result;
    }
    if (this instanceof InstantiatedType) {
      InstantiatedType instantiatedType = (InstantiatedType) this;
      InstantiatedType result =
          new InstantiatedType(
              instantiatedType.getGenericClassType(), instantiatedType.getTypeArguments());
      result.enclosingType = capturedEnclosingType;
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
      // getInstantiatingSubstitutionforTypeVariable returned the empty substitution if the types
      // are identical.  No substitution instantiates a different non-generic type, such as
      // Outer<Long>.Inner for Outer<String>.Inner.
      return null;
    }

    Substitution substitution = new Substitution();
    // True if this type or one of its supertypes matches the goal type.  If neither does, then no
    // substitution unifies them.
    boolean matched =
        goalType instanceof ClassOrInterfaceType && goalType.runtimeClassIs(this.getRuntimeClass());
    // The view of the goal type's class from this type, if the goal type is a member class.
    ClassOrInterfaceType thisView = null;
    // For a member class goal type such as Outer<E>.Inner, the enclosing type of this type, or of
    // its supertype whose class is the goal's class, instantiates the enclosing type of the goal
    // type.  For example, it is Outer<String> for Outer<String>.Inner, and also for
    // Outer<Integer>.Child that extends Outer<String>.Inner.  This type need not itself be a member
    // class:  for a top-level class that extends Outer<String>.Inner, the enclosing type of that
    // supertype instantiates the goal's.  An enclosing type is not matched against a goal type that
    // is not a member class, such as a type variable.
    if (goalType instanceof ClassOrInterfaceType
        && ((ClassOrInterfaceType) goalType).isMemberClass()) {
      ClassOrInterfaceType goalClassType = (ClassOrInterfaceType) goalType;
      ClassOrInterfaceType enclosingGoalType = goalClassType.enclosingType;
      // Matching enclosing types do not make unrelated member classes, such as
      // Outer<String>.Inner and Outer<E>.Other, unify.
      if (!goalClassType.getRuntimeClass().isAssignableFrom(this.getRuntimeClass())) {
        return null;
      }
      ClassOrInterfaceType memberSupertype =
          this.getMemberSupertype(goalClassType.getRuntimeClass());
      if (memberSupertype == null) {
        return null;
      }
      matched = true;
      thisView = memberSupertype;
      // If this type is a proper subclass of the goal type, as Other.Derived is of
      // Outer<String>.Base<X> when Derived extends Outer<String>.Base<Integer>, then the supertype
      // of this type that is of the goal type's class, rather than this type, instantiates the goal
      // type.  For a generic class goal type, the matching supertype, below, determines the
      // substitution of the goal's own type arguments.
      if (!sameType(memberSupertype, this) && !(goalType instanceof GenericClassType)) {
        // A raw supertype, as for `Derived<D> extends Owner.Base` (raw), binds none of the type
        // arguments of an instantiated goal type such as Owner.Base<X>.  The delegated call would
        // see the same class and return a substitution that does not bind X.
        if (memberSupertype.isRawtype() && goalType instanceof InstantiatedType) {
          return null;
        }
        return memberSupertype.getInstantiatingSubstitution(goalType);
      }
      if (memberSupertype.isMemberClass()) {
        ClassOrInterfaceType thisEnclosingType = memberSupertype.enclosingType;
        if (enclosingGoalType.isGeneric()) {
          substitution = thisEnclosingType.getInstantiatingSubstitution(enclosingGoalType);
          if (substitution == null) {
            return null;
          }
        } else if (enclosingGoalType.isParameterized()
            && !Subtyping.isIdentical(thisEnclosingType, enclosingGoalType)) {
          // No substitution instantiates a non-generic enclosing type, such as Outer<Long>, by a
          // different type, such as Outer<String>:  the type arguments of the enclosing goal type
          // are fixed, as in Outer<String>.Inner<X>, and the enclosing type of the matching
          // supertype does not match them, as in Outer<Integer>.Inner<String>.
          return null;
        }
      }
    }

    if (goalType instanceof GenericClassType) {
      // Reuse the view of the goal type's class found above, if any.  Computing it again would
      // capture the wildcards of an enclosing type again, as for Outer<?>.Child, giving capture
      // variables that are not consistent with those in the substitution found above.
      InstantiatedType supertype =
          thisView instanceof InstantiatedType
              ? (InstantiatedType) thisView
              : this.getMatchingSupertype((GenericClassType) goalType);
      if (supertype == null) {
        // A proper subclass of the goal's class whose supertype is raw, as for
        // `class RawChild extends Base`, does not instantiate Base<T>.  Returning the (possibly
        // empty) substitution would report success without binding the goal's type parameters.
        if (!this.runtimeClassIs(goalType.getRuntimeClass())) {
          return null;
        }
      } else {
        matched = true;
        Substitution supertypeSubstitution = supertype.getTypeSubstitution();
        if (supertypeSubstitution == null
            || !substitution.isConsistentWith(supertypeSubstitution)) {
          return null;
        }
        substitution = substitution.extend(supertypeSubstitution);
      }
    }
    return matched ? substitution : null;
  }

  /**
   * Returns this type, or the supertype of this type, whose runtime class is the given class. In a
   * supertype of a member class, such as {@code Outer<Integer>.Inner} for {@code
   * Outer<Integer>.Child} where {@code class Child extends Inner} is declared in {@code Outer<T>},
   * the type arguments of this type's enclosing types replace the type parameters of the enclosing
   * classes; {@link #getSuperclass()} and {@link #getInterfaces()} perform that replacement.
   *
   * @param runtimeClass a class
   * @return this type or its supertype whose runtime class is {@code runtimeClass}, or null if
   *     there is none
   */
  private @Nullable ClassOrInterfaceType getMemberSupertype(Class<?> runtimeClass) {
    if (this.runtimeClassIs(runtimeClass)) {
      return this;
    }
    return getSupertypeOfClass(runtimeClass);
  }

  /**
   * Returns the strict supertype of this type whose runtime class is the given class.
   *
   * @param runtimeClass a class
   * @return the strict supertype of this type whose runtime class is {@code runtimeClass}, or null
   *     if there is none
   */
  private @Nullable ClassOrInterfaceType getSupertypeOfClass(Class<?> runtimeClass) {
    // The supertypes of a type with wildcard type arguments of its own are those of its capture
    // conversion.  Substituting a wildcard into a supertype can create an invalid type:  for
    // `class Child<U> extends Owner.Base<U[]>`, the superclass of Child<?> would be an array of a
    // wildcard.  The wildcards of an enclosing type are already captured by getSuperclass() and
    // getInterfaces(); see getSupertypeSubstitution().
    ClassOrInterfaceType start;
    if (this instanceof GenericClassType) {
      // The supertypes of a GenericClassType are erased, as for raw Derived, so the search starts
      // from its identity instantiation, whose supertypes are as declared:  for `Derived<D> extends
      // Owner<String>.Base`, the supertype is Owner<String>.Base rather than Owner<T>.Base.
      GenericClassType genericType = (GenericClassType) this;
      InstantiatedType identity = new InstantiatedType(genericType, genericType.getTypeArguments());
      identity.enclosingType = genericType.enclosingType;
      start = identity;
    } else if (hasOwnWildcardArgument()) {
      start = applyCaptureConversion();
    } else {
      start = this;
    }
    // Unlike getSupertypesStrict, this does not compute the supertypes of the result.
    Set<ClassOrInterfaceType> visited = new LinkedHashSet<>();
    Queue<ClassOrInterfaceType> worklist = new ArrayDeque<>(start.getImmediateSupertypes());
    while (!worklist.isEmpty()) {
      ClassOrInterfaceType supertype = worklist.remove();
      if (supertype.runtimeClassIs(runtimeClass)) {
        return supertype;
      }
      if (visited.add(supertype)) {
        worklist.addAll(supertype.getImmediateSupertypes());
      }
    }
    return null;
  }

  /**
   * Returns true if some type argument of this type itself, not of an enclosing type, is a
   * wildcard.
   *
   * @return true if some type argument of this type itself is a wildcard
   */
  private boolean hasOwnWildcardArgument() {
    for (TypeArgument argument : getTypeArguments()) {
      if (argument.isWildcard()) {
        return true;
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
    return isNestedClass() && !isStatic();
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
    // A member class that declares no type parameters, of a parameterized type, such as
    // Outer<? extends Number>.Inner:  its enclosing type can contain the enclosing type of a
    // supertype of this type, as Outer<? extends Number> contains Outer<Integer>.  The supertype
    // search below compares enclosing types by equality instead.  A raw type is excluded:  its
    // supertypes are erased, so raw Sub, where Sub<U> extends Outer<String>.Inner, has the
    // supertype Outer<T>.Inner, but raw Sub is assignable to Outer<?>.Inner only by unchecked
    // conversion.
    if (!this.isRawtype()
        && otherType instanceof NonParameterizedType
        && otherType.isParameterized()) {
      return Subtyping.isSubtypeOrEqual(this, (ReferenceType) otherType);
    }
    ClassOrInterfaceType otherRefType = (ClassOrInterfaceType) otherType;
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

    if (this.equals(otherClass)) {
      return true;
    }
    for (ClassOrInterfaceType current = this.getSuperclass();
        current != null;
        current = current.getSuperclass()) {
      if (current.equals(otherClass)) {
        return true;
      }
      // A strict superclass of this type whose class is that of a member class otherClass can be a
      // subtype of otherClass without being equal to it, because their enclosing types can differ:
      // for example, Outer<String>.Inner is a subtype of Outer<T>.Inner and of
      // Outer<? extends CharSequence>.Inner.  (This test is not applied to this type itself,
      // because isSubtypeOfOrEqualTo calls this method.)
      if (otherClass.isMemberClass() && current.runtimeClassIs(otherClass.getRuntimeClass())) {
        return current.isSubtypeOfOrEqualTo(otherClass);
      }
    }
    return false;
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

  /**
   * Returns the substitution that maps the type parameters of this type's class, and of the classes
   * that enclose it as a member class, to the corresponding type arguments of this type. For
   * example, for {@code Outer<String>.Inner<Integer>}, where {@code Inner<U>} is a member class of
   * {@code Outer<T>}, the result maps {@code T} to {@code String} and {@code U} to {@code Integer}.
   * The result omits the type parameters of a generic form, such as {@code Outer<T>}. A wildcard
   * type argument is mapped as in {@link InstantiatedType#getReferenceArguments()}.
   *
   * @return the substitution that maps the type parameters of this type's class and of its
   *     enclosing classes to the type arguments of this type
   */
  /*package*/ Substitution getReferenceArgumentSubstitution() {
    if (this.isMemberClass()) {
      return enclosingType.getReferenceArgumentSubstitution();
    }
    return new Substitution();
  }

  /**
   * Returns the substitution to apply to the declared supertypes of this type's class. It is like
   * {@link #getReferenceArgumentSubstitution()}, but it maps the type parameters of the enclosing
   * classes to the type arguments of the capture conversion of the enclosing type, because the
   * supertypes of a type with wildcard arguments are those of its capture conversion. For example,
   * for {@code Outer<? extends Number>.Inner}, where {@code Inner} is a member class of {@code
   * Outer<T>}, the result maps {@code T} to a capture variable whose upper bound is {@code Number}.
   *
   * @return the substitution to apply to the declared supertypes of this type's class
   */
  /*package*/ Substitution getSupertypeSubstitution() {
    if (this.isMemberClass()) {
      return getCapturedEnclosingType(enclosingType).getReferenceArgumentSubstitution();
    }
    return new Substitution();
  }

  /**
   * The capture conversion of the enclosing type, together with the enclosing type that it was
   * computed for; null if not yet computed. Use {@link
   * #getCapturedEnclosingType(ClassOrInterfaceType)} instead of reading this field.
   */
  private volatile @Nullable CapturedEnclosingType capturedEnclosingType = null;

  /** The capture conversion of an enclosing type. Immutable, so it can be shared across threads. */
  private static final class CapturedEnclosingType {
    /** The enclosing type. */
    final ClassOrInterfaceType enclosing;

    /** The capture conversion of {@link #enclosing}. */
    final ClassOrInterfaceType captured;

    /**
     * Creates a CapturedEnclosingType.
     *
     * @param enclosing an enclosing type
     * @param captured the capture conversion of {@code enclosing}
     */
    CapturedEnclosingType(ClassOrInterfaceType enclosing, ClassOrInterfaceType captured) {
      this.enclosing = enclosing;
      this.captured = captured;
    }
  }

  /**
   * Returns the capture conversion of the given enclosing type of this type. Each call for the same
   * enclosing type returns the same result, so that the supertypes of this type that are found
   * through different paths, such as through the superclass and through an interface, share the
   * same capture variables and can be recognized as the same type. This holds even if several
   * threads make the first call concurrently.
   *
   * @param enclosing the enclosing type of this type
   * @return the capture conversion of {@code enclosing}
   */
  @SuppressWarnings("ReferenceEquality") // the cached result is for the same enclosing type object
  private ClassOrInterfaceType getCapturedEnclosingType(ClassOrInterfaceType enclosing) {
    CapturedEnclosingType cached = capturedEnclosingType;
    if (cached != null && cached.enclosing == enclosing) {
      return cached.captured;
    }
    synchronized (this) {
      // Another thread may have published the capture while this one waited.
      cached = capturedEnclosingType;
      if (cached == null || cached.enclosing != enclosing) {
        cached = new CapturedEnclosingType(enclosing, enclosing.applyCaptureConversion());
        capturedEnclosingType = cached;
      }
      return cached.captured;
    }
  }

  @Override
  public boolean isClassOrInterfaceType() {
    return true;
  }
}
