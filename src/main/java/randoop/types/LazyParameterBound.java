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
   * instead of reading this field.
   */
  private @Nullable List<TypeVariable> typeParameters = null;

  /**
   * The result of {@link #toReferenceBound()}, which may be null; meaningful only if {@link
   * #referenceBoundComputed} is true.
   */
  private @Nullable ReferenceBound referenceBound = null;

  /** True if {@link #referenceBound} has been computed. */
  private boolean referenceBoundComputed = false;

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
    if (boundType instanceof java.lang.reflect.TypeVariable) {
      if (substitution.isEmpty()) {
        return this;
      }
      ReferenceType referenceType = replacement(boundType, substitution);
      if (referenceType != null) {
        return ReferenceBound.forTypeLazyIfGeneric(referenceType);
      }
      ParameterBound result = substituteIntoBounds(boundType, substitution);
      return result != null ? result : this;
    }

    // A parameterized type includes a non-generic member class of a generic class, in whose owner
    // type a type variable can occur, as in Outer<K>.Inner.
    if (boundType instanceof ParameterizedType || boundType instanceof GenericArrayType) {
      // ParameterBound.forType creates an eager bound for a type that contains no type variable,
      // such as `List<String>[]` or `Outer<String>.Inner`, but a test can construct a
      // LazyParameterBound for such a type.  This method materializes such a bound even for an
      // empty substitution, so that isUpperBound and isLowerBound can compare the result with a
      // type.
      if (!getTypeParameterList().isEmpty()
          && (substitution.isEmpty() || !instantiatesAny(boundType, substitution))) {
        return this;
      }
      // Type variables that the substitution does not map to a type remain type variables, so a
      // partial substitution is preserved rather than discarded.
      TypeArgument typeArgument = substitute(boundType, substitution);
      if (!(typeArgument instanceof ReferenceArgument)) {
        return this;
      }
      return ReferenceBound.forTypeLazyIfGeneric(
          ((ReferenceArgument) typeArgument).getReferenceType());
    }

    // ParameterBound.forType creates a lazy bound for a wildcard, which this method cannot
    // materialize.  An empty substitution changes nothing, so it leaves such a bound unchanged.
    if (substitution.isEmpty()) {
      return this;
    }
    throw new RandoopBug(
        "lazy parameter bounds should be a type variable, parameterized type, or array type");
  }

  /**
   * Returns true if {@link #substitute(Substitution)} handles the type of this bound: a type
   * variable, a parameterized type, or a generic array type. It does not handle a wildcard, as
   * {@code ? extends Number}, which can be the type of a lazy bound but is not a type that a bound
   * can be converted to.
   *
   * @return true if {@link #substitute(Substitution)} handles the type of this bound
   */
  private boolean isSubstitutable() {
    return boundType instanceof java.lang.reflect.TypeVariable
        || boundType instanceof ParameterizedType
        || boundType instanceof GenericArrayType;
  }

  /**
   * Returns a {@link ReferenceBound} that represents the same type as this bound. Each type
   * variable that occurs in this bound remains a type variable in the result.
   *
   * @return a reference bound equivalent to this bound, or null if this bound is or contains a kind
   *     of type that {@link #substitute(Substitution)} does not handle, such as a wildcard
   */
  /*package*/ @Nullable ReferenceBound toReferenceBound() {
    if (!isSubstitutable()) {
      return null;
    }
    if (referenceBoundComputed) {
      return referenceBound;
    }
    List<TypeVariable> parameters = getTypeParameters();
    // Map each type variable to itself, so that the conversion does not change the type that this
    // bound represents.
    Substitution identity = new Substitution(parameters, new ArrayList<>(parameters));
    ParameterBound result = substitute(identity);
    referenceBound = result instanceof ReferenceBound ? (ReferenceBound) result : null;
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

    if (type instanceof ParameterizedType) {
      ClassOrInterfaceType classType =
          substituteParameterized((ParameterizedType) type, substitution);
      return classType == null ? null : TypeArgument.forType(classType);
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
        // The substitution maps a type variable component to a wildcard, as when a wildcard type
        // argument instantiates a supertype.  ArrayType.ofComponentType accepts a wildcard.
        // The result, such as `(? extends Object)[]`, is not a Java type, but ArrayType.substitute
        // builds the same array type for an eager bound.  Returning null instead would leave this
        // bound unchanged, which substituteWithUnknowns cannot compare.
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
   * Returns the class or interface type that results from applying {@code substitution} to {@code
   * type}. The result retains the owner type of a member class, which can supply type arguments, as
   * in {@code Outer<T>.Holder<Integer>} or {@code Outer<T>.Inner}.
   *
   * <p>A type variable that {@code substitution} does not map to a type remains a type variable in
   * the result.
   *
   * @param type a reflection parameterized type
   * @param substitution a type substitution
   * @return the type that results from applying {@code substitution} to {@code type}, or null under
   *     the conditions that {@link #substitute(java.lang.reflect.Type, Substitution)} describes
   */
  private static @Nullable ClassOrInterfaceType substituteParameterized(
      ParameterizedType type, Substitution substitution) {
    Class<?> rawType = (Class<?>) type.getRawType();
    // The enclosing type of the result, or null if the raw type is not a member class.
    ClassOrInterfaceType ownerClassType = null;
    // As ClassOrInterfaceType.forType does, preserve the owner type of a member class, as in
    // `Outer<String>.Middle<Integer>` or `Outer<String>.Inner`, with the substitution applied.
    // Otherwise, the result would not equal the same type converted from reflection.  For example,
    // substituting String for K in Outer<K>.Inner must give Outer<String>.Inner, which is the
    // conversion of a field of type Outer<String>.Inner, not a type without an owner type, which
    // would also be the result of substituting Integer for K.  This method also preserves an owner
    // type in declaration form, as in `Outer<X>.Middle<Integer>`, if the substitution changes it:
    // its type variables are type parameters of this type, and the substitution can instantiate
    // them or change their bounds.  This method, rather than ClassOrInterfaceType.forType, converts
    // the owner type, so that it treats type variables in the owner type as in type arguments:  for
    // `Outer<Y, X>.Inner` and `class Outer<Y, X extends Y>`, the substitution changes the bound of
    // `X` if it maps `Y` to `Number`, even if it maps `X` to itself.  By contrast,
    // GenericClassType.substitute would not apply the substitution to those bounds.  This method
    // also preserves an owner type that is a class, as in `NonGenericOuter.Inner<String>`, as
    // ParameterizedType.forType does.
    java.lang.reflect.Type ownerType = getConvertedOwnerType(type);
    if (ownerType instanceof ParameterizedType) {
      ParameterizedType owner = (ParameterizedType) ownerType;
      // Substituting into the owner type also substitutes into the bounds of the type variables in
      // it that the substitution does not map, as for B in Outer<A, B extends List<A>>.  So for
      // Outer<K, T extends Comparable<K>> and K := String, T has the bound Comparable<String>.
      // GenericClassType.substitute would keep the original T.
      ownerClassType = substituteParameterized(owner, substitution);
      if (ownerClassType == null) {
        return null;
      }
      // Compare the enclosing types of the owner too, which InstantiatedType.equals ignores:  for
      // Outer<A>.Middle<B>.Leaf<C>, substituting String for A changes only the enclosing type of
      // Middle<B>.
      if (ClassOrInterfaceType.isDeclarationForm(owner)
          && TypeVariable.areIdentical(ownerClassType, ClassOrInterfaceType.forType(owner))) {
        // The substitution leaves a declaration-form owner, such as Outer<A> where A is the type
        // parameter of Outer, unchanged.  Represent it by the declaration of the enclosing class,
        // as ClassOrInterfaceType.forType and ParameterizedType.forType do for the same type, so
        // that the two representations of the type are identical.  The comparison includes the
        // owner's own enclosing types, which InstantiatedType.equals ignores:  for O<A>.M<B>.I<U>,
        // substituting only A changes only the enclosing type of M<B>.  The comparison is sensitive
        // to the bounds of type variables:  the substitution can map a type parameter of the owner
        // to a copy with other bounds, which is equal to it but must be kept.
        if (rawType.getTypeParameters().length == 0) {
          return ClassOrInterfaceType.forType(type);
        }
        ownerClassType = ClassOrInterfaceType.forClass((Class<?>) owner.getRawType());
      }
    } else if (ownerType instanceof Class<?>) {
      // Match ParameterizedType.forType, which uses the declaration of a non-generic owner class,
      // as in Plain.Inner<T>, so that the result is a member class, like the conversion of the same
      // type from reflection.
      ownerClassType = ClassOrInterfaceType.forClass((Class<?>) ownerType);
    }

    if (rawType.getTypeParameters().length == 0) {
      if (!(ownerType instanceof ParameterizedType)) {
        // The owner type has no type arguments, so the type mentions no type variable.
        return ClassOrInterfaceType.forType(type);
      }
      // Do not use NonParameterizedType.forClass, which returns a shared cached object.
      NonParameterizedType result = new NonParameterizedType(rawType);
      result.setEnclosingType(ownerClassType);
      return result;
    }

    java.lang.reflect.Type[] actualTypeArgs = type.getActualTypeArguments();
    List<TypeArgument> argumentList = new ArrayList<>(actualTypeArgs.length);
    for (java.lang.reflect.Type parameter : actualTypeArgs) {
      TypeArgument typeArgument = substitute(parameter, substitution);
      if (typeArgument == null) {
        return null;
      }
      argumentList.add(typeArgument);
    }
    GenericClassType classType = GenericClassType.forClass(rawType);
    InstantiatedType result = new InstantiatedType(classType, argumentList);
    if (ownerClassType != null) {
      // setEnclosingType represents an owner type that is the generic form of its class, such as
      // Owner<T>, as the enclosing type that the InstantiatedType constructor gives the result.
      result.setEnclosingType(ownerClassType);
    }
    return result;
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
    if (typeParameters == null) {
      typeParameters = getTypeParameters(boundType);
    }
    return typeParameters;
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
      // The owner type of a member class, as in Outer<T>.Middle<Integer>, can contain type
      // variables too.  The type variables of the owner type come first, as in
      // ClassOrInterfaceType.
      ParameterizedType ownerType = getParameterizedMemberOwnerType(pt);
      if (ownerType != null) {
        variableList.addAll(getTypeParameters(ownerType));
      }
      for (java.lang.reflect.Type argType : pt.getActualTypeArguments()) {
        variableList.addAll(getTypeParameters(argType));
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
      // The bound has no type variable, so no substitution changes it.  Subtyping compares the
      // whole chain of enclosing types, as for O<String>.M<Integer>.I and O<Number>.M<Integer>.I.
      return argType.isReferenceType()
          && Subtyping.isSubtypeOrEqual(
              ReferenceType.forType(boundType), (ReferenceType) argType, Substitution.EMPTY);
    }
    // Apply the substitution to this bound, rather than comparing the converted bound with the
    // substitution.  Substituting into the converted bound would replace a type variable by a copy
    // of the replacement type variable with the substituted bounds of the original:  for `T[]` with
    // `T extends F`, `T := E`, and `F := Number`, where `E extends Integer`, it would compare E[]
    // with E bounded by Number rather than by Integer.
    ParameterBound b = substituteWithUnknowns(substitution);
    // As in isLowerBound(ParameterBound, Substitution), compare the instantiated bound without
    // applying the substitution to it again:  for `T[]` with `T := W` and `W := Integer`, the
    // comparison uses W[], not Integer[].
    return b != null && b.isLowerBound(argType, substitutionAfterMaterializing(b, substitution));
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
      // The bound has no type variable, so no substitution changes it.  As in isLowerBound,
      // Subtyping compares the whole chain of enclosing types.  If the owner type has a type
      // variable, as in Outer<K>.Inner, then the substitution is applied to it below.
      if (!argType.isReferenceType()) {
        return false;
      }
      ReferenceType candidate = (ReferenceType) argType;
      if (candidate instanceof GenericClassType) {
        // The supertypes of a GenericClassType are erased, so they lose the type arguments of the
        // owner type:  for Child<U> that extends Outer<String>.Inner, the superclass of the
        // GenericClassType is Outer<T>.Inner.  The equivalent InstantiatedType has the declared
        // supertypes, as EagerReferenceBound#isUpperBound also uses.
        candidate = ((GenericClassType) candidate).substitute(Substitution.EMPTY);
      }
      return Subtyping.isSubtypeOrEqual(
          candidate, ReferenceType.forType(boundType), Substitution.EMPTY);
    }
    ParameterBound b = substituteWithUnknowns(substitution);
    if (b == null) {
      return false;
    }
    // As in isLowerBound(ParameterBound, Substitution), compare the instantiated bound without
    // applying the substitution to it again; comparing b with the substitution would apply the
    // substitution to b again.  For the bound T[] and the substitution
    // [T := U, U := String], the instantiated bound is U[], not String[].
    Substitution comparison = substitutionAfterMaterializing(b, substitution);
    ReferenceType materializedType = ReferenceBound.asReferenceType(b);
    if (materializedType instanceof TypeVariable
        && substitution.isFixed((TypeVariable) materializedType)) {
      // A replacement variable stands for itself:  for the bound T and the substitution
      // [T := U, U := String], the instantiated bound is U, which no choice can make Integer.
      // Comparing the bound would choose a type for U, as for an unknown.  But a type below the
      // lower bound of the replacement, with the substitution applied to that lower bound, is below
      // the replacement:  for the capture CAP of `? super X` and the substitution
      // [T := CAP, X := String], String is within the bound T.  The lower bound of CAP itself is
      // X, which the comparison does not replace.
      if (!argType.isReferenceType()) {
        return false;
      }
      ReferenceType argReferenceType = (ReferenceType) argType;
      return Subtyping.isSubtypeOrEqual(argReferenceType, materializedType, comparison)
          || (!argReferenceType.isVariable()
              && TypeVariable.isBelowSubstitutedLowerBound(
                  argReferenceType, (TypeVariable) materializedType, substitution));
    }
    return b.isUpperBound(argType, comparison);
  }

  /**
   * Returns the substitution with which to compare {@code materialized}, the result of {@link
   * #substituteWithUnknowns(Substitution)}, with a type. It is the completed substitution (see
   * {@link #completeSubstitution(Substitution)}), so that each type variable of this bound that
   * {@code substitution} does not map stands for an unknown type. The substitution has already been
   * applied to {@code materialized}, so the result maps to itself each type variable that occurs in
   * it, other than in the bounds of a type variable: under {@code {T -> U, U -> String}}, the bound
   * {@code T[]} is {@code U[]}, and applying the substitution again would make it {@code String[]}.
   * The result still maps the other type variables, which the bounds of the type variables in
   * {@code materialized} can mention, as in {@link #isLowerBound(ParameterBound, Substitution)}.
   * Each type variable is an unknown for the result if and only if it is one for the completed
   * substitution; see {@link Substitution#withIdentityFor(java.util.Collection)}.
   *
   * @param materialized this bound, with {@code substitution} applied
   * @param substitution the substitution that was applied
   * @return the substitution with which to compare {@code materialized}
   */
  private Substitution substitutionAfterMaterializing(
      ParameterBound materialized, Substitution substitution) {
    return completeSubstitution(substitution).withIdentityFor(variablesOutsideBounds(materialized));
  }

  /**
   * Returns the substitution with which to compare the given instantiated bound, which is this
   * bound with {@link #substituteWithUnknowns(Substitution)} applied. The result maps to itself
   * each type variable in this bound that {@code substitution} does not map, as {@link
   * #substituteWithUnknowns(Substitution)} does, so that each such type variable that remains in
   * {@code instantiated} stands for an unknown type. The result also maps each type variable of
   * {@code instantiated} to itself, so that the comparison does not apply the substitution to it a
   * second time. Each type variable is an unknown for the result if and only if it is one for the
   * completed substitution; see {@link Substitution#withIdentityFor(java.util.Collection)}.
   *
   * <p>For example, for {@code Host<V, S>}, a method type parameter {@code U extends Box<T,
   * S>.Inner}, and the substitution {@code [T := V, V := String]}, the instantiated bound is {@code
   * Box<V, S>.Inner}. {@code V} stands for itself, but {@code S} is an unknown, because the
   * substitution instantiates its sibling {@code V}.
   *
   * @param substitution a type substitution
   * @param instantiated this bound with {@code substitution} applied
   * @return the substitution with which to compare {@code instantiated}
   */
  private Substitution comparisonSubstitution(
      Substitution substitution, ParameterBound instantiated) {
    return completeSubstitution(substitution).withIdentityFor(instantiated.getTypeParameters());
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
    // A bound that has no equivalent reference bound, such as a wildcard, is not one that
    // substituteWithUnknowns handles.
    if (!isSubstitutable()) {
      return false;
    }
    ParameterBound b = substituteWithUnknowns(substitution);
    // Compare the instantiated bound directly.  Calling b.isUpperBound would apply the
    // substitution again, which can change b, such as by substituting into the bounds of a type
    // variable that the substitution put in b.  As in isUpperBound(Type, Substitution), the
    // comparison maps each type variable of b to itself, so a type variable that the substitution
    // put in b stands for itself.  The comparison maps each type variable that the substitution
    // does not map to itself (see completeSubstitution), so that the type variable is an unknown,
    // even in b, where its bounds can differ:  for <X, U extends X, V extends Map<V, U>> and
    // X := String, b is Map<V, Ucopy>, where Ucopy extends String, and Map<V, String> must be
    // within it, with String chosen for U.
    return b instanceof ReferenceBound
        && bound.hasUpperBound(
            ((ReferenceBound) b).getBoundType(), comparisonSubstitution(substitution, b));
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
   * <p>Returns null if this bound is a kind of type that {@link #substitute(Substitution)} does not
   * handle, such as a wildcard. Also returns null if the result is still this bound, which happens
   * only if this bound contains such a kind of type; then this method also fails an assertion.
   * Comparing the unchanged bound would recurse forever. A bound that has no type variable, such as
   * the non-generic member class {@code Outer<String>.Inner}, is not lazy: {@link
   * ParameterBound#forType(Set, java.lang.reflect.Type)} converts it to an eager bound.
   *
   * @param substitution a type substitution
   * @return this bound with the substitution applied, or null
   */
  @Nullable ParameterBound substituteWithUnknowns(Substitution substitution) {
    if (!isSubstitutable()) {
      return null;
    }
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
   * converts this bound to. If this bound has no equivalent {@link ReferenceBound}, as for a
   * wildcard, returns true only if {@code upperBound} is {@code Object}, which is an upper bound of
   * every reference type, because the type of this bound cannot be determined without a
   * substitution for its type variables.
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
   * type, as in {@link #isUpperBound(Type, Substitution)}. Returns false if this bound has no
   * equivalent {@link ReferenceBound}, as for a wildcard.
   *
   * <p>The substitution is applied to this bound once. For example, with {@code T := U} and {@code
   * U := String}, the bound {@code T[]} becomes {@code U[]}, which is not a lower bound of {@code
   * String[]}.
   */
  @Override
  boolean isLowerBound(ParameterBound bound, Substitution substitution) {
    // A bound that has no equivalent reference bound, such as a wildcard, is not a lower bound.
    ParameterBound b = substituteWithUnknowns(substitution);
    // As in isUpperBound(ParameterBound, Substitution), compare the instantiated bound without
    // applying the substitution to it again.  A type variable in b that the substitution maps to
    // another type came from a replacement, such as U in Map<U, String> for the bound
    // Map<T, String> and the substitution [T := U, U := String]; it stands for itself in b.
    // Each type variable that occurs in b, other than in the bounds of a type variable, is mapped
    // to itself, even if the substitution maps it to a copy of it with other bounds.  The
    // comparison keeps the mappings for type variables that occur only in the bounds of the type
    // variables in b.
    return b != null
        && b.isLowerBound(
            bound, completeSubstitution(substitution).withIdentityFor(variablesOutsideBounds(b)));
  }

  /**
   * Returns the type variables that occur in the given bound, other than in the bounds of a type
   * variable. Mapping only them to themselves leaves the type variables in the bound unchanged, but
   * applies the substitution to their bounds: under {@code {T -> U, U -> String, X -> Integer}} for
   * {@code <X, T, U extends X>}, the bound {@code T} becomes {@code U}, which is mapped to itself,
   * and whose bound is {@code Integer}, so {@code U} is not a subtype of {@code String}.
   *
   * @param bound a bound to which a substitution has been applied
   * @return the type variables that occur in {@code bound}, other than in the bounds of a type
   *     variable; all the type variables of {@code bound} if it has no equivalent reference type
   */
  private static List<TypeVariable> variablesOutsideBounds(ParameterBound bound) {
    List<TypeVariable> variables = bound.getTypeParameters();
    ReferenceType boundType = ReferenceBound.asReferenceType(bound);
    if (boundType == null) {
      return variables;
    }
    List<TypeVariable> result = new ArrayList<>(variables.size());
    for (TypeVariable variable : variables) {
      if (occursOutsideBounds(variable, boundType)) {
        result.add(variable);
      }
    }
    return result;
  }

  /**
   * Returns true if the given type variable occurs in the given type other than in the bounds of a
   * type variable. For example, for {@code List<U>}, where {@code U extends X}, the result is true
   * for {@code U} but false for {@code X}.
   *
   * @param variable a type variable
   * @param type a reference type
   * @return true if {@code variable} occurs in {@code type} other than in the bounds of a type
   *     variable
   */
  private static boolean occursOutsideBounds(TypeVariable variable, ReferenceType type) {
    // A structural check, rather than a test of whether substituting for `variable` changes
    // `type`:  substitution can change the representation of a type without changing the type, as
    // it changes the generic-form owner type of Outer<A>.Inner from a GenericClassType to an
    // InstantiatedType, which are not equal.
    return GenericClassType.mentionsAny(type, Collections.singleton(variable));
  }

  /**
   * {@inheritDoc}
   *
   * <p>Returns true if {@code lowerBound} is the null type, which is a lower bound of every
   * reference type, even if this bound has no equivalent {@link ReferenceBound} as described below.
   *
   * <p>As for other bounds, the substitution is applied only to {@code lowerBound}, not to this
   * bound. {@code lowerBound} is compared with the {@link ReferenceBound} that {@link
   * #toReferenceBound()} converts this bound to, in which each type variable remains a type
   * variable that stands for itself. So a lower bound of it is the null type or a type that, after
   * the substitution, is a subtype of that bound's type with its type variables fixed, as {@link
   * ReferenceBound#hasLowerBound} determines. For example, for {@code <T, U extends T>}, {@code
   * U[]} is a lower bound of this bound {@code T[]}, but with {@code T := String}, {@code String[]}
   * is not known to be a subtype of {@code T[]}. Returns false if this bound has no equivalent
   * {@link ReferenceBound}, as for a wildcard.
   */
  @Override
  boolean hasLowerBound(ParameterBound lowerBound, Substitution substitution) {
    if (lowerBound.isNullType(substitution)) {
      return true;
    }
    ReferenceBound converted = toReferenceBound();
    return converted != null && converted.hasLowerBound(lowerBound, substitution);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Only a type variable can become the null type under a substitution, so this method returns
   * false for any other bound, including a wildcard, which {@link #substitute(Substitution)} does
   * not handle.
   */
  @Override
  boolean isNullType(Substitution substitution) {
    return isVariable() && super.isNullType(substitution);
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
