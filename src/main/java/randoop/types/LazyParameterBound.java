package randoop.types;

import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.HashSet;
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
    if (substitution.isEmpty()) {
      return this;
    }
    if (boundType instanceof java.lang.reflect.TypeVariable) {
      ReferenceType referenceType = replacement(boundType, substitution);
      if (referenceType != null) {
        return ReferenceBound.forTypeLazyIfGeneric(referenceType);
      }
      if (!instantiatesAny(boundType, substitution)) {
        return this;
      }
      // The substitution changes the bounds of the type variable.
      return ReferenceBound.forTypeLazyIfGeneric(
          TypeVariable.forType(boundType).substitute(substitution));
    }

    // A parameterized type includes a non-generic member class of a generic class, in whose owner
    // type a type variable can occur, as in Outer<K>.Inner.
    if (boundType instanceof ParameterizedType || boundType instanceof GenericArrayType) {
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
    List<TypeVariable> parameters = getTypeParameters();
    // Map each type variable to itself, so that the conversion does not change the type that this
    // bound represents.  This calls the static substitute() method directly, rather than the
    // instance method, because the instance method returns this bound unchanged if the
    // substitution is empty or instantiates no type variable, as for a generic array type
    // such as `List<String>[]` that contains no type variable.
    Substitution identity = new Substitution(parameters, new ArrayList<>(parameters));
    TypeArgument typeArgument = substitute(boundType, identity);
    if (!(typeArgument instanceof ReferenceArgument)) {
      return null;
    }
    return ReferenceBound.forTypeLazyIfGeneric(
        ((ReferenceArgument) typeArgument).getReferenceType());
  }

  /**
   * Applies a substitution to a reflection type that occurs as an actual argument of a
   * parameterized type bound, to create a type argument to a {@link
   * randoop.types.ParameterizedType}.
   *
   * <p>A type variable that {@code substitution} does not map to a type remains a type variable in
   * the result, with {@code substitution} applied to its bounds.
   *
   * @param type the reflection type
   * @param substitution the type substitution
   * @return the type argument that results from applying {@code substitution} to {@code type}, or
   *     null if {@code type} is not a type variable, parameterized type (including a non-generic
   *     member class of a generic class), class, generic array type, or wildcard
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
      // A non-generic member class of a generic class, as in Outer<X>.Inner, has no type
      // arguments of its own, and GenericClassType.forClass rejects its raw type.  Apply the
      // substitution to the owner type:  with X := String, the result's enclosing type is
      // Outer<String>, so the result is not equal to Outer<Integer>.Inner.  The result is
      // unchanged if the owner type has no type variable.
      ParameterizedType memberType = (ParameterizedType) type;
      java.lang.reflect.Type ownerType = memberType.getOwnerType();
      if (!(ownerType instanceof ParameterizedType)) {
        return TypeArgument.forType(type);
      }
      TypeArgument ownerArgument = substitute(ownerType, substitution);
      if (!(ownerArgument instanceof ReferenceArgument)) {
        return null;
      }
      ReferenceType owner = ((ReferenceArgument) ownerArgument).getReferenceType();
      if (!(owner instanceof ClassOrInterfaceType)) {
        return null;
      }
      return TypeArgument.forType(
          ClassOrInterfaceType.forMemberClass(
              (Class<?>) memberType.getRawType(), (ClassOrInterfaceType) owner));
    }

    if (type instanceof ParameterizedType) {
      java.lang.reflect.Type[] actualTypeArgs = ((ParameterizedType) type).getActualTypeArguments();
      List<TypeArgument> argumentList = new ArrayList<>(actualTypeArgs.length);
      for (java.lang.reflect.Type parameter : actualTypeArgs) {
        TypeArgument typeArgument = substitute(parameter, substitution);
        if (typeArgument == null) {
          return null;
        }
        argumentList.add(typeArgument);
      }

      Class<?> rawType = (Class<?>) ((ParameterizedType) type).getRawType();
      GenericClassType classType = GenericClassType.forClass(rawType);
      InstantiatedType instantiatedType = new InstantiatedType(classType, argumentList);
      // For a member class, keep the owner type, with the substitution applied, as
      // ParameterizedType.forType does.  Otherwise, the result would not equal the same type
      // converted from reflection, such as Outer<String>.Inner<Integer>.
      java.lang.reflect.Type ownerType = ((ParameterizedType) type).getOwnerType();
      if (ownerType != null && rawType.getEnclosingClass() != null && !classType.isStatic()) {
        ClassOrInterfaceType enclosing;
        if (ownerType instanceof Class) {
          enclosing = ClassOrInterfaceType.forType(ownerType);
        } else {
          TypeArgument ownerArgument = substitute(ownerType, substitution);
          if (!(ownerArgument instanceof ReferenceArgument)) {
            return null;
          }
          enclosing = (ClassOrInterfaceType) ((ReferenceArgument) ownerArgument).getReferenceType();
        }
        instantiatedType.enclosingType = enclosing;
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
      if (!(componentArgument instanceof ReferenceArgument)) {
        return null;
      }
      ReferenceType componentType = ((ReferenceArgument) componentArgument).getReferenceType();
      return TypeArgument.forType(ArrayType.ofComponentType(componentType));
    }

    if (type instanceof java.lang.reflect.WildcardType) {
      final java.lang.reflect.WildcardType wildcardType = (java.lang.reflect.WildcardType) type;
      java.lang.reflect.Type[] lowerBounds = wildcardType.getLowerBounds();
      if (lowerBounds.length > 0) {
        assert lowerBounds.length == 1 : "a wildcard is defined by the JLS to only have one bound";
        java.lang.reflect.Type lowerBound = lowerBounds[0];
        ParameterBound bound;
        if (lowerBound instanceof java.lang.reflect.TypeVariable) {
          ReferenceType boundType = replacement(lowerBound, substitution);
          if (boundType != null) {
            bound = forType(boundType);
          } else {
            // The substitution can still change the bounds of the type variable.
            bound = new LazyParameterBound(lowerBound).substitute(substitution);
          }
        } else {
          bound = forType(new HashSet<>(0), lowerBound).substitute(substitution);
        }

        return new WildcardArgument(new WildcardType(bound, false));
      }
      // a wildcard always has an upper bound
      assert wildcardType.getUpperBounds().length == 1
          : "a wildcard is defined by the JLS to only have one bound";
      ParameterBound bound = forTypes(new HashSet<>(0), wildcardType.getUpperBounds());
      bound = bound.substitute(substitution);
      return new WildcardArgument(new WildcardType(bound, true));
    }

    return null;
  }

  /**
   * Returns the type that the given substitution maps the given type variable to, or null if the
   * substitution does not map it or maps it to itself. A type variable that the substitution maps
   * to itself must still have the substitution applied to its bounds, by {@link
   * TypeVariable#substitute(Substitution)}.
   *
   * @param variable a reflection type variable
   * @param substitution a type substitution
   * @return the type that {@code substitution} maps {@code variable} to, or null if it does not map
   *     {@code variable} or maps it to itself
   */
  private static @Nullable ReferenceType replacement(
      java.lang.reflect.Type variable, Substitution substitution) {
    if (substitution.get(variable) == null) {
      return null;
    }
    return TypeVariable.forType(variable).getSubstitutedType(substitution);
  }

  /**
   * Returns true if {@code substitution} instantiates some type variable that occurs in {@code
   * type}, or in the bounds of a type variable that occurs in {@code type}, transitively.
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
   * type}, or in the bounds of a type variable that occurs in {@code type}, transitively. Does not
   * examine the bounds of the type variables in {@code visited}.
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
    if (type instanceof ParameterizedType) {
      java.lang.reflect.Type ownerType = ((ParameterizedType) type).getOwnerType();
      if (ownerType != null && instantiatesAny(ownerType, substitution, visited)) {
        return true;
      }
      for (java.lang.reflect.Type argType : ((ParameterizedType) type).getActualTypeArguments()) {
        if (instantiatesAny(argType, substitution, visited)) {
          return true;
        }
      }
      return false;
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
    } else if (type instanceof ParameterizedType) {
      ParameterizedType pt = (ParameterizedType) type;
      // The type variables of an owner type, as in Outer<K>.Inner, occur in the converted type.
      java.lang.reflect.Type ownerType = pt.getOwnerType();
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
    if (isMemberClassWithoutTypeVariable()) {
      // The bound, as in Outer<String>.Inner, has no type variable, so no substitution changes it.
      // Its enclosing type is the owner type, such as Outer<String>.
      return ReferenceType.forType(boundType).isSubtypeOfOrEqualTo(argType);
    }
    ParameterBound b = substituteWithUnknowns(substitution);
    return b != null && b.isLowerBound(argType, substitution);
  }

  @Override
  public boolean isObject() {
    return false;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Supported only if this bound is a non-generic member class of a generic class that has no
   * type variable, as in {@code Outer<String>.Inner}; see {@link
   * #isMemberClassWithoutTypeVariable()}. If the argument is also a {@code LazyParameterBound}, then
   * it must be such a member class as well; it is converted in the same way, so that its owner type
   * is compared.
   *
   * @throws LazyBoundException if this bound, or an argument that is a {@code LazyParameterBound},
   *     is not such a member class
   */
  @Override
  public boolean isSubtypeOfOrEqualTo(ParameterBound boundType) {
    ReferenceBound converted = memberClassReferenceBound();
    if (converted == null) {
      throw new LazyBoundException();
    }
    if (boundType instanceof LazyParameterBound) {
      // Without conversion, the argument would reach EagerReferenceBound.isSubtypeOfOrEqualTo,
      // which handles only a ReferenceBound.
      ReferenceBound convertedOther = ((LazyParameterBound) boundType).memberClassReferenceBound();
      if (convertedOther == null) {
        throw new LazyBoundException();
      }
      return converted.isSubtypeOfOrEqualTo(convertedOther);
    }
    return converted.isSubtypeOfOrEqualTo(boundType);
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
    if (isMemberClassWithoutTypeVariable()) {
      // The bound, as in Outer<String>.Inner, has no type variable, so no substitution changes it.
      // Its enclosing type is the owner type, such as Outer<String>.  If the owner type has a type
      // variable, as in Outer<K>.Inner, then the substitution is applied to it below.
      return argType.isSubtypeOfOrEqualTo(ReferenceType.forType(boundType));
    }
    ParameterBound b = substituteWithUnknowns(substitution);
    return b != null && b.isUpperBound(argType, substitution);
  }

  /**
   * Returns true if this bound is a non-generic member class of a generic class that has no type
   * variable, as in {@code Outer<String>.Inner}. No substitution changes such a bound. By contrast,
   * the owner type of {@code Outer<X>.Inner} has a type variable.
   *
   * @return true if this bound is a non-generic member class of a generic class, with no type
   *     variable
   */
  /*package*/ boolean isMemberClassWithoutTypeVariable() {
    return isNonGenericMemberClass(boundType) && getTypeParameterList().isEmpty();
  }

  /**
   * Returns the {@link ReferenceBound} for this bound, if this bound is a non-generic member class
   * of a generic class that has no type variable, as in {@code Outer<String>.Inner}. No
   * substitution changes such a bound, so it can be compared as a reference bound, whose type keeps
   * the owner type, such as {@code Outer<String>}.
   *
   * @return the reference bound for this bound, or null if this bound is not a non-generic member
   *     class without a type variable
   */
  private @Nullable ReferenceBound memberClassReferenceBound() {
    if (!isMemberClassWithoutTypeVariable()) {
      return null;
    }
    ReferenceBound converted = toReferenceBound();
    // A bound with no type variable converts to an eager bound, so comparing it does not recurse
    // back to this bound.
    assert !(converted instanceof LazyReferenceBound)
        : "member class bound " + this + " converted to lazy bound " + converted;
    return converted;
  }

  /**
   * Returns this bound with the given substitution applied, after the substitution is extended to
   * map to itself each type variable in this bound that it does not map. Each such type variable
   * stands for an unknown type in the result.
   *
   * <p>Returns null if the result is still this bound, which happens if this bound is a non-generic
   * member class of a generic class with no type variable, as in {@code Outer<String>.Inner}, which
   * no substitution changes. Otherwise, the result is still this bound only for a kind of type that
   * {@link #substitute(Substitution)} does not handle; then this method also fails an assertion.
   * Comparing the unchanged bound would recurse forever.
   *
   * @param substitution a type substitution
   * @return this bound with the substitution applied, or null
   */
  @Nullable ParameterBound substituteWithUnknowns(Substitution substitution) {
    Substitution completeSubstitution = substitution.extendWithIdentity(getTypeParameterList());
    ParameterBound b = this.substitute(completeSubstitution);
    if (b.equals(this)) {
      assert isNonGenericMemberClass(boundType)
          : "substitution " + completeSubstitution + " does not instantiate " + this;
      return null;
    }
    return b;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Supported only if this bound is a non-generic member class of a generic class that has no
   * type variable, as in {@code Outer<String>.Inner}; see {@link
   * #isMemberClassWithoutTypeVariable()}. The owner type is compared, so this bound is not an upper
   * bound of {@code Outer<Integer>.Inner}.
   *
   * @throws LazyBoundException if this bound is not such a member class
   */
  /*package*/
  @Override
  boolean isUpperBound(ParameterBound bound, Substitution substitution) {
    ReferenceBound converted = memberClassReferenceBound();
    if (converted != null) {
      return converted.isUpperBound(bound, substitution);
    }
    throw new LazyBoundException();
    // assert false : " not quite sure what to do with lazy type bound";
    // return false;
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
