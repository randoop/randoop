package randoop.types;

import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.main.RandoopBug;

/**
 * A lazy representation of a type bound in which a type variable occurs. Prevents type recognition
 * from having to deal with recursive type bounds. All methods that need to evaluate the bound are
 * provided with a substitution for the variable for which this object is a bound.
 */
class LazyParameterBound extends ParameterBound {

  /** The type for this bound. */
  private final java.lang.reflect.Type boundType;

  /**
   * The type variables in this bound; null if not yet computed. Use {@link #getTypeParameterList()}
   * instead of reading this field. Volatile so that a thread that reads a non-null value also sees
   * the contents of the list, because a bound can be shared among threads.
   */
  private volatile @Nullable List<TypeVariable> typeParameters = null;

  /**
   * The result of {@link #toReferenceBound()}, which may be null; meaningful only if {@link
   * #referenceBoundComputed} is true.
   */
  private @Nullable ReferenceBound referenceBound = null;

  /** True if {@link #referenceBound} has been computed. */
  // Volatile so that a thread that reads true also sees the value of referenceBound, which is
  // written before this field.
  private volatile boolean referenceBoundComputed = false;

  /**
   * Creates a {@code LazyParameterBound} from the given rawtype and type parameters.
   *
   * @param boundType the reflection type for this bound
   */
  /*package*/ LazyParameterBound(java.lang.reflect.Type boundType) {
    super();
    this.boundType = boundType;
  }

  /**
   * {@inheritDoc}
   *
   * @return true if argument is a {@code LazyParameterBound}, and the rawtype and parameters are
   *     identical, false otherwise
   */
  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof LazyParameterBound)) {
      return false;
    }
    LazyParameterBound b = (LazyParameterBound) obj;
    return this.boundType.equals(b.boundType);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(boundType);
  }

  @Override
  public String toString() {
    return boundType.toString();
  }

  @Override
  public ParameterBound substitute(Substitution substitution) {
    if (boundType instanceof GenericArrayType || isNonGenericMemberClass(boundType)) {
      // A generic array type, such as `List<String>[]`, or a non-generic member class, such as
      // `Outer<String>.Inner`, need not contain a type variable.  Such a bound is materialized even
      // by an empty substitution, so that it can be compared with types.
      if (!getTypeParameterList().isEmpty() && !instantiatesAny(boundType, substitution)) {
        return this;
      }
      TypeArgument typeArgument = substitute(boundType, substitution);
      if (typeArgument == null) {
        return this;
      }
      return ReferenceBound.forTypeLazyIfGeneric(
          ((ReferenceArgument) typeArgument).getReferenceType());
    }
    if (substitution.isEmpty()) {
      return this;
    }
    if (boundType instanceof java.lang.reflect.TypeVariable) {
      ReferenceType referenceType = replacement(boundType, substitution);
      if (referenceType != null) {
        return ReferenceBound.forTypeLazyIfGeneric(referenceType);
      }
      ParameterBound result = substituteIntoBounds(boundType, substitution);
      return result != null ? result : this;
    }

    if (boundType instanceof ParameterizedType) {
      if (!instantiatesAny(boundType, substitution)) {
        return this;
      }
      // Type variables that the substitution does not map to a type remain type variables, so a
      // partial substitution is preserved rather than discarded.
      TypeArgument typeArgument = substitute(boundType, substitution);
      if (typeArgument == null) {
        return this;
      }
      return ReferenceBound.forTypeLazyIfGeneric(
          ((ReferenceArgument) typeArgument).getReferenceType());
    }

    throw new RandoopBug(
        "lazy parameter bounds should be a type variable, parameterized type, or array type");
  }

  /**
   * Returns a {@link ReferenceBound} that represents the same type as this bound. Each type
   * variable that occurs in this bound remains a type variable in the result.
   *
   * @return a reference bound equivalent to this bound, or null if this bound contains a kind of
   *     type that {@link #substitute(Substitution)} does not handle
   */
  @Nullable ReferenceBound toReferenceBound() {
    if (referenceBoundComputed) {
      return referenceBound;
    }
    List<TypeVariable> parameters = getTypeParameters();
    // Map each type variable to itself, so that the conversion does not change the type that this
    // bound represents.  This calls the static substitute() method directly, rather than the
    // instance method, because the instance method can return this bound unchanged, as when the
    // substitution instantiates no type variable.
    Substitution identity = new Substitution(parameters, new ArrayList<>(parameters));
    TypeArgument typeArgument = substitute(boundType, identity);
    referenceBound =
        typeArgument instanceof ReferenceArgument
            ? ReferenceBound.forTypeLazyIfGeneric(
                ((ReferenceArgument) typeArgument).getReferenceType())
            : null;
    referenceBoundComputed = true;
    return referenceBound;
  }

  /**
   * Applies a substitution to a reflection type that occurs as an actual argument of a
   * parameterized type bound, to create a type argument to a {@link
   * randoop.types.ParameterizedType}.
   *
   * <p>A type variable that {@code substitution} does not map to a type remains a type variable in
   * the result, with {@code substitution} applied to its bounds. So does a type variable that
   * {@code substitution} maps to itself, but with {@code substitution} applied to the bounds of the
   * type that it maps the variable to. Otherwise, the result is the type that {@code substitution}
   * maps the type variable to. See {@link #replacement}.
   *
   * @param type the reflection type
   * @param substitution the type substitution
   * @return the type argument that results from applying {@code substitution} to {@code type}, or
   *     null if {@code type} is not a type variable, parameterized type (including a non-generic
   *     member class of a generic class), class, generic array type, or wildcard, or is a member
   *     class whose owner type cannot be converted
   */
  private static @Nullable TypeArgument substitute(
      java.lang.reflect.Type type, Substitution substitution) {
    if (type instanceof java.lang.reflect.TypeVariable) {
      ReferenceType referenceType = replacement(type, substitution);
      if (referenceType != null) {
        return TypeArgument.forType(referenceType);
      }
      return TypeArgument.forType(TypeVariable.forType(type).substitute(substitution));
    }

    if (isNonGenericMemberClass(type)) {
      // A member class that declares no type parameters, as in Outer<T>.Inner, gets its type
      // arguments from its owner type, which GenericClassType.forClass would not accept.
      return substituteNonGenericMemberClass((ParameterizedType) type, substitution);
    }

    if (type instanceof ParameterizedType) {
      ParameterizedType parameterizedType = (ParameterizedType) type;
      java.lang.reflect.Type[] actualTypeArgs = parameterizedType.getActualTypeArguments();
      List<TypeArgument> argumentList = new ArrayList<>(actualTypeArgs.length);
      for (java.lang.reflect.Type parameter : actualTypeArgs) {
        TypeArgument typeArgument = substitute(parameter, substitution);
        if (typeArgument == null) {
          return null;
        }
        argumentList.add(typeArgument);
      }

      GenericClassType classType =
          GenericClassType.forClass((Class<?>) parameterizedType.getRawType());
      InstantiatedType instantiatedType = new InstantiatedType(classType, argumentList);
      // For a member class such as Outer<String>.Middle<Integer>, keep the owner type, as
      // ParameterizedType.forType does.
      ParameterizedType preservedOwner =
          ClassOrInterfaceType.getPreservedOwnerType(parameterizedType);
      // An owner in declaration form, such as Outer<A> where A is the type parameter of Outer, is
      // not preserved by ParameterizedType.forType.  But the substitution can change it, as when it
      // maps A to String or changes the bounds of A, and then the substituted owner must be kept.
      java.lang.reflect.Type reflectiveOwner = parameterizedType.getOwnerType();
      boolean isDeclarationFormOwner =
          preservedOwner == null
              && reflectiveOwner instanceof ParameterizedType
              && !java.lang.reflect.Modifier.isStatic(
                  ((Class<?>) parameterizedType.getRawType()).getModifiers());
      ParameterizedType owner =
          isDeclarationFormOwner ? (ParameterizedType) reflectiveOwner : preservedOwner;
      if (owner != null) {
        TypeArgument ownerArgument = substitute(owner, substitution);
        if (!(ownerArgument instanceof ReferenceArgument)) {
          return null;
        }
        ReferenceType ownerType = ((ReferenceArgument) ownerArgument).getReferenceType();
        if (!(ownerType instanceof ClassOrInterfaceType)) {
          return null;
        }
        // Compare the enclosing types of the owner too, which InstantiatedType.equals ignores:  for
        // Outer<A>.Middle<B>.Leaf<C>, substituting String for A changes only the enclosing type of
        // Middle<B>.
        if (isDeclarationFormOwner
            && TypeVariable.areIdentical(ownerType, ClassOrInterfaceType.forType(owner))) {
          // The substitution leaves a declaration-form owner unchanged.  Represent it as
          // ParameterizedType.forType does, by the declaration of the enclosing class.  The
          // comparison is sensitive to the bounds of type variables:  the substitution can map a
          // type parameter of the owner to a copy with other bounds, which is equal to it but must
          // be kept.
          instantiatedType.enclosingType =
              ClassOrInterfaceType.forClass((Class<?>) owner.getRawType());
        } else {
          instantiatedType.enclosingType = (ClassOrInterfaceType) ownerType;
        }
      } else if (reflectiveOwner instanceof Class<?>
          && !java.lang.reflect.Modifier.isStatic(
              ((Class<?>) parameterizedType.getRawType()).getModifiers())) {
        // For a member class of a non-generic class, such as Plain.Inner<T>, the owner type is a
        // Class.  Use it as the enclosing type, as ParameterizedType.forType does, so that the
        // result is a member class, like the conversion of the same type from reflection.
        instantiatedType.enclosingType = ClassOrInterfaceType.forClass((Class<?>) reflectiveOwner);
      }
      return TypeArgument.forType(instantiatedType);
    }

    if (type instanceof Class) {
      // This call converts an array class such as String[] to an ArrayType.  By contrast,
      // ClassOrInterfaceType.forType would convert it to a NonParameterizedType.
      return TypeArgument.forType(type);
    }

    if (type instanceof GenericArrayType) {
      TypeArgument componentArgument =
          substitute(((GenericArrayType) type).getGenericComponentType(), substitution);
      ReferenceType componentType;
      if (componentArgument instanceof ReferenceArgument) {
        componentType = ((ReferenceArgument) componentArgument).getReferenceType();
      } else if (componentArgument instanceof WildcardArgument) {
        // The substitution maps a type variable component to a wildcard, as when a supertype is
        // instantiated by a wildcard type argument.  ArrayType.ofComponentType accepts a wildcard.
        componentType = ((WildcardArgument) componentArgument).getWildcardType();
      } else {
        return null;
      }
      return TypeArgument.forType(ArrayType.ofComponentType(componentType));
    }

    if (type instanceof java.lang.reflect.WildcardType) {
      final java.lang.reflect.WildcardType wildcardType = (java.lang.reflect.WildcardType) type;
      java.lang.reflect.Type[] lowerBounds = wildcardType.getLowerBounds();
      if (lowerBounds.length > 0) {
        assert lowerBounds.length == 1 : "a wildcard is defined by the JLS to only have one bound";
        ParameterBound bound = substituteWildcardBound(lowerBounds[0], substitution);
        return new WildcardArgument(new WildcardType(bound, false));
      }
      // a wildcard always has an upper bound
      java.lang.reflect.Type[] upperBounds = wildcardType.getUpperBounds();
      assert upperBounds.length == 1 : "a wildcard is defined by the JLS to only have one bound";
      ParameterBound bound = substituteWildcardBound(upperBounds[0], substitution);
      return new WildcardArgument(new WildcardType(bound, true));
    }

    return null;
  }

  /**
   * Applies a substitution to a non-generic member class of a generic class, as in {@code
   * Outer<T>.Inner}, by applying it to the owner type, which supplies the type arguments.
   *
   * @param type a reflection type that is a non-generic member class of a generic class; see {@link
   *     ParameterBound#isNonGenericMemberClass}
   * @param substitution the type substitution
   * @return the type argument that results from applying {@code substitution} to {@code type}, or
   *     null if {@link #substitute(java.lang.reflect.Type, Substitution)} cannot convert the owner
   *     type to a class or interface type
   */
  private static @Nullable TypeArgument substituteNonGenericMemberClass(
      ParameterizedType type, Substitution substitution) {
    // Unlike ClassOrInterfaceType.getPreservedOwnerType, this returns an owner type in declaration
    // form too, such as Outer<A> for Outer's own A, so that the substitution applies to it.
    ParameterizedType owner = getParameterizedMemberOwnerType(type);
    if (owner == null) {
      // The owner type has no type arguments, so the type mentions no type variable.
      return TypeArgument.forType(ClassOrInterfaceType.forType(type));
    }
    // ClassOrInterfaceType.forType preserves the owner type, such as `Outer<String>`, whose type
    // arguments the substitution may change.  The owner type is converted here, rather than by
    // ClassOrInterfaceType.forType, so that type variables in it are treated as in type arguments.
    // An owner in declaration form, such as Outer<K, T> where K and T are the type parameters of
    // Outer, is converted reflectively too, as for a generic member class.  The reflective
    // conversion applies the substitution to the bounds of a type variable that it does not map, or
    // that it maps to itself, so that for Outer<K, T extends Comparable<K>> and K := String, T has
    // the bound Comparable<String>.  GenericClassType.substitute would keep the original T.
    TypeArgument ownerArgument = substitute(owner, substitution);
    if (!(ownerArgument instanceof ReferenceArgument)) {
      return null;
    }
    ReferenceType ownerType = ((ReferenceArgument) ownerArgument).getReferenceType();
    if (!(ownerType instanceof ClassOrInterfaceType)) {
      return null;
    }
    if (ClassOrInterfaceType.isDeclarationForm(owner)
        && TypeVariable.areIdentical(ownerType, ClassOrInterfaceType.forType(owner))) {
      // The substitution leaves a declaration-form owner, such as Outer<A>, unchanged.  Keep the
      // declaration, as ClassOrInterfaceType.forType does for the same type, so that the two
      // representations of the type are identical.  The comparison is sensitive to the bounds of
      // type variables:  the substitution can map a type variable to a copy with other bounds,
      // which must be kept.
      return TypeArgument.forType(ClassOrInterfaceType.forType(type));
    }
    // Do not use NonParameterizedType.forClass, which returns a shared cached object.
    NonParameterizedType result = new NonParameterizedType((Class<?>) type.getRawType());
    result.enclosingType = (ClassOrInterfaceType) ownerType;
    return TypeArgument.forType(result);
  }

  /**
   * Applies a substitution to the bound of a wildcard that occurs in a type argument of a
   * parameterized type bound, as in {@code Comparable<? extends T>}.
   *
   * <p>A bound that is a type variable that {@code substitution} maps becomes the type that {@link
   * #replacement} returns for it. In particular, a type variable that {@code substitution} maps to
   * itself remains the same object, rather than becoming a new copy, unless {@code substitution}
   * changes its bounds: comparisons such as {@link TypeVariable#isIdenticalTo(TypeVariable)} recur
   * through bounds such as {@code T extends Comparable<? extends T>} and terminate only if they
   * reach the same objects again.
   *
   * @param boundType the reflection type of a wildcard's upper or lower bound
   * @param substitution a type substitution
   * @return the bound with {@code substitution} applied
   */
  private static ParameterBound substituteWildcardBound(
      java.lang.reflect.Type boundType, Substitution substitution) {
    if (boundType instanceof java.lang.reflect.TypeVariable) {
      // Null if the substitution does not map the variable.  If the substitution maps the variable
      // to itself, the replacement has the substitution applied to its bounds, as for `U extends
      // Map<K, List<U>>` when the substitution also maps K.
      ReferenceType replacement = replacement(boundType, substitution);
      if (replacement != null) {
        return forType(replacement);
      }
      // As for a type variable that is a type argument, the substitution can still change the
      // bounds of the type variable, as for `V extends U` when it maps U.
      return new LazyParameterBound(boundType).substitute(substitution);
    }
    return forType(new HashSet<>(0), boundType).substitute(substitution);
  }

  /**
   * Returns the result of applying the given substitution to the given type variable, or null if
   * the substitution does not map the type variable.
   *
   * <p>If the substitution maps the type variable to another type, the result is that type. If the
   * substitution maps the type variable to itself, the substitution is applied to the bounds of the
   * type that it maps the variable to, not to the declared bounds of {@code variable}: that type is
   * a copy of the variable that carries its own bounds, which can differ from the declared bounds,
   * for example because a substitution was already applied to them. If the substitution changes
   * nothing in those bounds, as for a substitution that maps every type variable to itself, the
   * result is the type that the substitution maps the variable to, not a new copy of the variable:
   * comparisons such as {@link TypeVariable#isIdenticalTo(TypeVariable)} recur through bounds such
   * as {@code E extends Enum<E>} and terminate only if they reach the same objects again. Applying
   * the substitution would not give the same object, because it rebuilds a bound such as {@code
   * Enum<E>} that contains a type variable; so this method applies it only if {@link
   * #changesBounds} says that the substitution changes the bounds.
   *
   * @param variable a reflection type variable
   * @param substitution a type substitution
   * @return the result of applying {@code substitution} to {@code variable}, or null if {@code
   *     substitution} does not map {@code variable}
   */
  private static @Nullable ReferenceType replacement(
      java.lang.reflect.Type variable, Substitution substitution) {
    ReferenceType type = substitution.get(variable);
    if (type == null) {
      return null;
    }
    if (substitution.mapsToItself(TypeVariable.forType(variable))
        && changesBounds(
            (TypeVariable) type,
            substitution,
            Collections.newSetFromMap(new IdentityHashMap<>()))) {
      // The substitution maps the copy to itself, so this applies the substitution to the copy's
      // bounds.
      return type.substitute(substitution);
    }
    return type;
  }

  /**
   * Returns true if the given substitution maps, to a type other than itself, some type variable
   * that occurs in the bounds of the given type variable, or in the bounds of a type variable that
   * occurs in them, transitively. For a type variable that the substitution maps to itself, this
   * examines both its own bounds and those of the copy of it that the substitution maps it to,
   * which can differ. Does not examine the bounds of the type variables in {@code visited}.
   *
   * @param variable a type variable
   * @param substitution a type substitution
   * @param visited the type variables whose bounds have been examined, compared by identity,
   *     because copies of a type variable are equal but can have different bounds; modified by this
   *     method
   * @return true if applying {@code substitution} to {@code variable} can change its bounds
   */
  private static boolean changesBounds(
      TypeVariable variable, Substitution substitution, Set<TypeVariable> visited) {
    if (!visited.add(variable)) {
      return false;
    }
    for (ParameterBound bound :
        Arrays.asList(variable.getLowerTypeBound(), variable.getUpperTypeBound())) {
      for (TypeVariable variableInBound : bound.getTypeParameters()) {
        ReferenceType type = substitution.get(variableInBound);
        if (type != null && !substitution.mapsToItself(variableInBound)) {
          return true;
        }
        if (changesBounds(variableInBound, substitution, visited)) {
          return true;
        }
        if (type != null && changesBounds((TypeVariable) type, substitution, visited)) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Returns the bound that results from applying the given substitution to the bounds of the given
   * type variable, which the substitution does not map. The type variable remains a type variable
   * in the result.
   *
   * @param variable a reflection type variable that {@code substitution} does not map
   * @param substitution a type substitution
   * @return the bound that results from applying {@code substitution} to the bounds of {@code
   *     variable}, or null if {@code substitution} instantiates no type variable in those bounds
   */
  private static @Nullable ParameterBound substituteIntoBounds(
      java.lang.reflect.Type variable, Substitution substitution) {
    if (!instantiatesAny(variable, substitution)) {
      return null;
    }
    return ReferenceBound.forTypeLazyIfGeneric(
        TypeVariable.forType(variable).substitute(substitution));
  }

  /**
   * Returns true if {@code substitution} instantiates some type variable that occurs in {@code
   * type}, or in the bounds of a type variable that occurs in {@code type}, transitively. A type
   * variable that {@code substitution} maps to itself counts as instantiated.
   *
   * @param type a reflection type
   * @param substitution a type substitution
   * @return true if {@code substitution} instantiates a type variable that occurs in {@code type}
   *     or in the bounds of the type variables in it
   */
  private static boolean instantiatesAny(java.lang.reflect.Type type, Substitution substitution) {
    return instantiatesAny(type, substitution, new HashSet<>());
  }

  /**
   * Returns true if {@code substitution} instantiates some type variable that occurs in {@code
   * type}, or in the bounds of a type variable that occurs in {@code type}, transitively. A type
   * variable that {@code substitution} maps to itself counts as instantiated. Does not examine the
   * bounds of the type variables in {@code visited}.
   *
   * @param type a reflection type
   * @param substitution a type substitution
   * @param visited the type variables whose bounds have been examined; modified by this method
   * @return true if {@code substitution} instantiates a type variable that occurs in {@code type}
   *     or in the bounds of the type variables in it
   */
  private static boolean instantiatesAny(
      java.lang.reflect.Type type,
      Substitution substitution,
      Set<java.lang.reflect.TypeVariable<?>> visited) {
    if (type instanceof java.lang.reflect.TypeVariable) {
      if (substitution.get(type) != null) {
        return true;
      }
      java.lang.reflect.TypeVariable<?> variable = (java.lang.reflect.TypeVariable<?>) type;
      if (!visited.add(variable)) {
        return false;
      }
      for (java.lang.reflect.Type boundType : variable.getBounds()) {
        if (instantiatesAny(boundType, substitution, visited)) {
          return true;
        }
      }
      return false;
    }
    if (isNonGenericMemberClass(type)) {
      java.lang.reflect.Type owner = ((ParameterizedType) type).getOwnerType();
      return owner != null && instantiatesAny(owner, substitution, visited);
    }
    if (type instanceof ParameterizedType) {
      for (java.lang.reflect.Type argType : ((ParameterizedType) type).getActualTypeArguments()) {
        if (instantiatesAny(argType, substitution, visited)) {
          return true;
        }
      }
      ParameterizedType ownerType = getParameterizedMemberOwnerType((ParameterizedType) type);
      return ownerType != null && instantiatesAny(ownerType, substitution, visited);
    }
    if (type instanceof GenericArrayType) {
      return instantiatesAny(
          ((GenericArrayType) type).getGenericComponentType(), substitution, visited);
    }
    if (type instanceof java.lang.reflect.WildcardType) {
      java.lang.reflect.WildcardType wt = (java.lang.reflect.WildcardType) type;
      for (java.lang.reflect.Type boundType : wt.getUpperBounds()) {
        if (instantiatesAny(boundType, substitution, visited)) {
          return true;
        }
      }
      for (java.lang.reflect.Type boundType : wt.getLowerBounds()) {
        if (instantiatesAny(boundType, substitution, visited)) {
          return true;
        }
      }
      return false;
    }
    return false;
  }

  @Override
  public List<TypeVariable> getTypeParameters() {
    return new ArrayList<>(getTypeParameterList());
  }

  /**
   * Returns the type variables in this bound. The result must not be modified.
   *
   * @return the type variables in this bound
   */
  private List<TypeVariable> getTypeParameterList() {
    List<TypeVariable> result = typeParameters;
    if (result == null) {
      result = getTypeParameters(boundType);
      typeParameters = result;
    }
    return result;
  }

  /**
   * Collects the type parameters from the given reflection {@code Type} object.
   *
   * @param type the {@code Type} reference
   * @return the list of type variables in the given type
   */
  private static List<TypeVariable> getTypeParameters(java.lang.reflect.Type type) {
    List<TypeVariable> variableList = new ArrayList<>();
    if (type instanceof java.lang.reflect.TypeVariable) {
      variableList.add(TypeVariable.forType(type));
    } else if (isNonGenericMemberClass(type)) {
      // The type arguments of a member class that declares no type parameters are those of its
      // owner type.
      java.lang.reflect.Type owner = ((ParameterizedType) type).getOwnerType();
      if (owner != null) {
        variableList.addAll(getTypeParameters(owner));
      }
    } else if (type instanceof ParameterizedType) {
      ParameterizedType pt = (ParameterizedType) type;
      for (java.lang.reflect.Type argType : pt.getActualTypeArguments()) {
        variableList.addAll(getTypeParameters(argType));
      }
      // The owner type of a member class, as in Outer<T>.Middle<Integer>, can contain type
      // variables too.
      ParameterizedType ownerType = getParameterizedMemberOwnerType(pt);
      if (ownerType != null) {
        variableList.addAll(getTypeParameters(ownerType));
      }
    } else if (type instanceof GenericArrayType) {
      variableList.addAll(getTypeParameters(((GenericArrayType) type).getGenericComponentType()));
    } else if (type instanceof java.lang.reflect.WildcardType) {
      java.lang.reflect.WildcardType wt = (java.lang.reflect.WildcardType) type;
      for (java.lang.reflect.Type boundType : wt.getUpperBounds()) {
        variableList.addAll(getTypeParameters(boundType));
      }
      for (java.lang.reflect.Type boundType : wt.getLowerBounds()) {
        variableList.addAll(getTypeParameters(boundType));
      }
    }
    return variableList;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Returns false, because the bound is a {@code java.lang.reflect.Type}, which cannot contain a
   * capture variable.
   */
  @Override
  public boolean hasCaptureVariable() {
    return false;
  }

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    return true;
  }

  /**
   * {@inheritDoc}
   *
   * <p>A type variable in this bound that the substitution does not replace stands for an unknown
   * type, as in {@link #isUpperBound(Type, Substitution)}.
   */
  @Override
  public boolean isLowerBound(Type argType, Substitution substitution) {
    if (isNonGenericMemberClass(boundType) && getTypeParameterList().isEmpty()) {
      // The bound has no type variable, so no substitution changes it.  Its enclosing type is the
      // owner type, such as Outer<String>.  Compare it as an eager bound does, which compares the
      // enclosing types by containment.
      return new EagerReferenceBound(ReferenceType.forType(boundType))
          .isLowerBound(argType, substitution);
    }
    // Apply the substitution to this bound, rather than comparing the converted bound with the
    // substitution.  Substituting into the converted bound would replace a type variable by a copy
    // of the replacement type variable with the substituted bounds of the original:  for `T[]` with
    // `T extends F`, `T := E`, and `F := Number`, where `E extends Integer`, it would compare E[]
    // with E bounded by Number rather than by Integer.  As in isUpperBound(Type, Substitution), the
    // comparison does not apply the substitution again to a type variable that the substitution put
    // in the bound:  for `T[]` with `T := W` and `W := Integer`, it compares W[], not Integer[].
    ParameterBound b = substituteWithUnknowns(substitution);
    return b != null && b.isLowerBound(argType, withoutReplacingTypeVariablesOf(b, substitution));
  }

  @Override
  public boolean isObject() {
    return false;
  }

  @Override
  public boolean isSubtypeOfOrEqualTo(ParameterBound boundType) {
    throw new LazyBoundException();
    // assert false : "LazyParameterBound.isSubtypeOfOrEqualTo is not implemented";
    // return false;
  }

  /**
   * {@inheritDoc}
   *
   * <p>This generic type bound is satisfied by a concrete type if the concrete type formed by
   * applying the substitution to this generic bound is satisfied by the concrete type. A type
   * variable in this bound that the substitution does not replace stands for an unknown type, which
   * may be any type that satisfies its bound.
   */
  @Override
  public boolean isUpperBound(Type argType, Substitution substitution) {
    if (isNonGenericMemberClass(boundType) && getTypeParameterList().isEmpty()) {
      // The bound has no type variable, so no substitution changes it.  Its enclosing type is the
      // owner type, such as Outer<String>.  If the owner type has a type variable, as in
      // Outer<K>.Inner, then the substitution is applied to it below.  Compare it as an eager
      // bound does, which compares the enclosing types by containment.
      return new EagerReferenceBound(ReferenceType.forType(boundType))
          .isUpperBound(argType, substitution);
    }
    ParameterBound b = substituteWithUnknowns(substitution);
    // Comparing b with the substitution would apply the substitution to b again.
    return b != null && b.isUpperBound(argType, withoutReplacingTypeVariablesOf(b, substitution));
  }

  /**
   * Returns a substitution that is like the given one, but that maps to itself each type variable
   * that occurs in {@code bound} and that the given substitution does not map to itself, as
   * determined by {@link Substitution#mapsToItself(TypeVariable)}. The given substitution has
   * already been applied to {@code bound}, so each such type variable came from a type that the
   * substitution maps another type variable to; applying the result to {@code bound} does not
   * substitute for it again. For example, for {@code [T := U, U := Integer]}, the bound {@code T[]}
   * becomes {@code U[]}, and {@code U} in it stands for itself, not for {@code Integer}. The other
   * mappings remain available for comparisons, such as for the bounds of type variables.
   *
   * <p>Does not examine the bounds of the type variables in {@code bound}.
   *
   * @param bound a bound to which {@code substitution} has been applied
   * @param substitution a type substitution
   * @return a substitution that does not replace the type variables in {@code bound}
   */
  private static Substitution withoutReplacingTypeVariablesOf(
      ParameterBound bound, Substitution substitution) {
    // A bound that contains a type variable is a LazyReferenceBound, whose getTypeParameters()
    // does not examine the bounds of the type variables.  See ReferenceBound.forTypeLazyIfGeneric.
    if (!(bound instanceof LazyReferenceBound)) {
      return substitution;
    }
    Substitution result = substitution;
    for (TypeVariable variable : bound.getTypeParameters()) {
      ReferenceType replacement = result.get(variable);
      // Only a mapping of the type variable to itself is kept.  A mapping to a copy of the type
      // variable with other bounds, which is equal to it, would replace the type variable in the
      // bound, which can be another copy, by that copy:  for `T := U1` and `U := U2`, the bound
      // `T[]` is `U1[]`, which must not become `U2[]`.
      if (replacement != null && !result.mapsToItself(variable)) {
        result = result.withMapping(variable, variable);
      }
    }
    return result;
  }

  /**
   * {@inheritDoc}
   *
   * <p>A type variable in this bound that the substitution does not replace stands for an unknown
   * type, as in {@link #isUpperBound(Type, Substitution)}.
   */
  /*package*/
  @Override
  boolean isUpperBound(ParameterBound bound, Substitution substitution) {
    Substitution completeSubstitution = completeSubstitution(substitution);
    ParameterBound b = substituteCompleted(completeSubstitution);
    // Compare the instantiated bound directly.  Calling b.isUpperBound would apply the
    // substitution again, which can change b, such as by substituting into the bounds of a type
    // variable that the substitution put in b.  As in isUpperBound(Type, Substitution), a type
    // variable that the substitution put in b stands for itself.
    return b instanceof ReferenceBound
        && bound.hasUpperBound(
            ((ReferenceBound) b).getBoundType(),
            withoutReplacingTypeVariablesOf(b, completeSubstitution));
  }

  /**
   * Returns the given substitution, extended to map to itself each type variable in this bound that
   * it does not map. Such a type variable then stands for an unknown type when the substituted
   * bound is compared with a type.
   *
   * @param substitution a type substitution
   * @return a substitution that maps every type variable in this bound
   */
  private Substitution completeSubstitution(Substitution substitution) {
    return substitution.extendWithIdentity(getTypeParameterList());
  }

  /**
   * Returns this bound with the given substitution applied, after the substitution is extended to
   * map each unmapped type variable. An unmapped type variable is one that is in this bound but
   * that the substitution does not map. The extended substitution maps each unmapped type variable
   * to itself, and applying it applies the substitution to the bounds of such a type variable (see
   * {@link #replacement}).
   *
   * <p>Each unmapped type variable stands for an unknown type in the result. Its bounds reflect the
   * substitution, so that a comparison with the result checks it under the mappings of the type
   * variables in its bounds. For example, for {@code <X, U extends X, V extends Map<V, U>>} and a
   * substitution that maps {@code X} to {@code String}, the bound of {@code U} in the result is
   * {@code String}.
   *
   * <p>Returns null if the result is still this bound, which happens only for a kind of type that
   * {@link #substitute(Substitution)} does not handle; then this method also fails an assertion.
   * Comparing the unchanged bound would recurse forever. A bound that has no type variable, such as
   * the non-generic member class {@code Outer<String>.Inner}, is not lazy: {@link
   * ParameterBound#forType(Set, java.lang.reflect.Type)} converts it to an eager bound.
   *
   * @param substitution a type substitution
   * @return this bound with the substitution applied, or null
   */
  @Nullable ParameterBound substituteWithUnknowns(Substitution substitution) {
    // The extended substitution maps each unmapped type variable to itself, rather than to a copy
    // with the substituted bounds:  a mapping to a copy with other bounds would make the type
    // variable stand for itself rather than for an unknown type (see Substitution#isUnknown).
    // replacement() applies the substitution to the bounds of a type variable that is mapped to
    // itself.
    return substituteCompleted(completeSubstitution(substitution));
  }

  /**
   * Returns this bound with the given substitution applied, which {@link #completeSubstitution} has
   * extended to map every type variable in this bound. See {@link
   * #substituteWithUnknowns(Substitution)}.
   *
   * @param completeSubstitution a substitution returned by {@link #completeSubstitution}
   * @return this bound with the substitution applied, or null if the result is still this bound
   */
  private @Nullable ParameterBound substituteCompleted(Substitution completeSubstitution) {
    ParameterBound b = this.substitute(completeSubstitution);
    boolean unchanged = b.equals(this);
    assert !unchanged : "substitution " + completeSubstitution + " does not instantiate " + this;
    return unchanged ? null : b;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Compares {@code upperBound} with the {@link ReferenceBound} that {@link #toReferenceBound()}
   * converts this bound to. If this bound cannot be converted, returns true only if {@code
   * upperBound} is {@code Object}, which is an upper bound of every reference type, because the
   * type of this bound cannot be determined without a substitution for its type variables.
   */
  @Override
  boolean hasUpperBound(ReferenceType upperBound, Substitution substitution) {
    ReferenceBound converted = toReferenceBound();
    if (converted != null) {
      return converted.hasUpperBound(upperBound, substitution);
    }
    return upperBound.isObject();
  }

  /**
   * {@inheritDoc}
   *
   * <p>A type variable in this bound that the substitution does not replace stands for an unknown
   * type, as in {@link #isUpperBound(Type, Substitution)}.
   *
   * <p>The substitution is applied to this bound once. For example, with {@code T := U} and {@code
   * U := String}, the bound {@code T[]} becomes {@code U[]}, which is not a lower bound of {@code
   * String[]}.
   */
  @Override
  boolean isLowerBound(ParameterBound bound, Substitution substitution) {
    // A bound that cannot be converted, such as a wildcard, is not one that substituteWithUnknowns
    // handles.
    if (toReferenceBound() == null) {
      return false;
    }
    ParameterBound b = substituteWithUnknowns(substitution);
    // As in isUpperBound(Type, Substitution), comparing b with the substitution would apply the
    // substitution to b again:  for `T[]` with `T := E` and `E := Integer`, it would compare
    // Integer[], not E[].
    return b != null && b.isLowerBound(bound, withoutReplacingTypeVariablesOf(b, substitution));
  }

  /**
   * {@inheritDoc}
   *
   * <p>Returns true if {@code lowerBound} is the null type, which is a lower bound of every
   * reference type, even if this bound cannot be converted as described below.
   *
   * <p>As for other bounds, the substitution is applied only to {@code lowerBound}, not to this
   * bound. {@code lowerBound} is compared with the {@link ReferenceBound} that {@link
   * #toReferenceBound()} converts this bound to, in which each type variable remains a type
   * variable. That bound stands for every instantiation of its type variables, so only the null
   * type and that bound's own type are lower bounds of it; see {@link
   * LazyReferenceBound#hasLowerBound}. For example, for this bound {@code T[]} with {@code T :=
   * String}, {@code String[]} is not known to be a subtype of {@code T[]}. Returns false if this
   * bound cannot be converted.
   */
  @Override
  boolean hasLowerBound(ParameterBound lowerBound, Substitution substitution) {
    if (lowerBound.isNullType(substitution)) {
      return true;
    }
    ReferenceBound converted = toReferenceBound();
    return converted != null && converted.hasLowerBound(lowerBound, substitution);
  }

  @Override
  public boolean isVariable() {
    return boundType instanceof java.lang.reflect.TypeVariable;
  }

  /** There was an attempt to perform an operation, such as a subtype test, on a lazy bound. */
  /*package*/ static class LazyBoundException extends RuntimeException {
    /** Creates a new LazyBoundException. */
    public LazyBoundException() {
      super();
    }

    /** ID for serializing this class. */
    private static final long serialVersionUID = 20190508;
  }
}
