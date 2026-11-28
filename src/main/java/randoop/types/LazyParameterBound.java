package randoop.types;

import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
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
      ReferenceType referenceType = substitution.get(boundType);
      if (referenceType != null) {
        return ReferenceBound.forTypeLazyIfGeneric(referenceType);
      }
      return this;
    }

    if (boundType instanceof ParameterizedType) {
      if (!instantiatesAny(boundType, substitution)) {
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

    if (boundType instanceof GenericArrayType) {
      if (!instantiatesAny(boundType, substitution)) {
        return this;
      }
      TypeArgument typeArgument = substitute(boundType, substitution);
      if (typeArgument == null) {
        return this;
      }
      ArrayType arrayType = (ArrayType) ((ReferenceArgument) typeArgument).getReferenceType();
      // If the element type is a type variable, a later substitution might map it to the null
      // type.  The LazyReferenceBound that forTypeLazyIfGeneric returns for a generic array type
      // leaves the bound unresolved in that case.
      return ReferenceBound.forTypeLazyIfGeneric(arrayType);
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
   * the result.
   *
   * @param type the reflection type
   * @param substitution the type substitution
   * @return the type argument that results from applying {@code substitution} to {@code type}, or
   *     null if any of the following holds:
   *     <ul>
   *       <li>{@code type} contains an array type whose component type {@code substitution} maps to
   *           the null type, or
   *       <li>{@code type} is not a type variable, parameterized type, class, generic array type,
   *           or wildcard.
   *     </ul>
   *     The first condition does not apply within the bound of a wildcard; such a bound remains
   *     lazy instead.
   */
  private static @Nullable TypeArgument substitute(
      java.lang.reflect.Type type, Substitution substitution) {
    if (type instanceof java.lang.reflect.TypeVariable) {
      ReferenceType referenceType = substitution.get(type);
      if (referenceType != null) {
        return TypeArgument.forType(referenceType);
      }
      return TypeArgument.forType(TypeVariable.forType(type));
    }

    if (type instanceof ParameterizedType) {
      ParameterizedType parameterizedType = (ParameterizedType) type;
      Class<?> rawType = (Class<?>) parameterizedType.getRawType();
      // As in ClassOrInterfaceType.forType, a parameterized owner type, such as Outer<String> in
      // Outer<String>.Inner<Integer>, becomes the enclosing type of the result.  The result retains
      // an owner type that is the generic form of its class, such as Outer<T>, so that a later
      // substitution for T applies to it.  Equality treats such an enclosing type like no enclosing
      // type.
      ClassOrInterfaceType enclosingType = null;
      java.lang.reflect.Type ownerType = parameterizedType.getOwnerType();
      if (ownerType instanceof ParameterizedType && !Modifier.isStatic(rawType.getModifiers())) {
        TypeArgument ownerArgument = substitute(ownerType, substitution);
        if (!(ownerArgument instanceof ReferenceArgument)) {
          return null;
        }
        enclosingType =
            (ClassOrInterfaceType) ((ReferenceArgument) ownerArgument).getReferenceType();
      }

      if (rawType.getTypeParameters().length == 0) {
        // A member class that declares no type parameters, such as Outer<String>.Inner.
        // ClassOrInterfaceType.forClass gives the generic form of the member class, whose
        // enclosing type is the generic form of the enclosing class.
        if (enclosingType == null || enclosingType.isGenericForm()) {
          return TypeArgument.forType(ClassOrInterfaceType.forClass(rawType));
        }
        // Do not use NonParameterizedType.forClass, which returns a shared cached object.
        NonParameterizedType result = new NonParameterizedType(rawType);
        result.enclosingType = enclosingType;
        return TypeArgument.forType(result);
      }

      java.lang.reflect.Type[] actualTypeArgs = parameterizedType.getActualTypeArguments();
      List<TypeArgument> argumentList = new ArrayList<>(actualTypeArgs.length);
      for (java.lang.reflect.Type parameter : actualTypeArgs) {
        TypeArgument typeArgument = substitute(parameter, substitution);
        if (typeArgument == null) {
          return null;
        }
        argumentList.add(typeArgument);
      }

      GenericClassType classType = GenericClassType.forClass(rawType);
      InstantiatedType instantiatedType = new InstantiatedType(classType, argumentList);
      if (enclosingType != null) {
        instantiatedType.enclosingType = enclosingType;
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
      // There is no array of the null type.
      if (componentType.equals(JavaTypes.NULL_TYPE)) {
        return null;
      }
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
          ReferenceType boundType = substitution.get(lowerBound);
          if (boundType != null) {
            bound = forType(boundType);
          } else {
            bound = new LazyParameterBound(lowerBound);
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
   * Returns true if {@code substitution} instantiates some type variable that occurs in {@code
   * type}.
   *
   * @param type a reflection type
   * @param substitution a type substitution
   * @return true if {@code substitution} instantiates a type variable that occurs in {@code type}
   */
  private static boolean instantiatesAny(java.lang.reflect.Type type, Substitution substitution) {
    if (type instanceof java.lang.reflect.TypeVariable) {
      return substitution.get(type) != null;
    }
    if (type instanceof ParameterizedType) {
      ParameterizedType parameterizedType = (ParameterizedType) type;
      for (java.lang.reflect.Type argType : parameterizedType.getActualTypeArguments()) {
        if (instantiatesAny(argType, substitution)) {
          return true;
        }
      }
      java.lang.reflect.Type ownerType = parameterizedType.getOwnerType();
      return ownerType != null && instantiatesAny(ownerType, substitution);
    }
    if (type instanceof GenericArrayType) {
      return instantiatesAny(((GenericArrayType) type).getGenericComponentType(), substitution);
    }
    if (type instanceof java.lang.reflect.WildcardType) {
      java.lang.reflect.WildcardType wt = (java.lang.reflect.WildcardType) type;
      for (java.lang.reflect.Type boundType : wt.getUpperBounds()) {
        if (instantiatesAny(boundType, substitution)) {
          return true;
        }
      }
      for (java.lang.reflect.Type boundType : wt.getLowerBounds()) {
        if (instantiatesAny(boundType, substitution)) {
          return true;
        }
      }
      return false;
    }
    return false;
  }

  @Override
  public List<TypeVariable> getTypeParameters() {
    return getTypeParameters(boundType);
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
      for (java.lang.reflect.Type argType : pt.getActualTypeArguments()) {
        variableList.addAll(getTypeParameters(argType));
      }
      java.lang.reflect.Type ownerType = pt.getOwnerType();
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

  @Override
  public boolean isLowerBound(Type argType, Substitution substitution) {
    ParameterBound b = this.substitute(substitution);
    if (b.equals(this)) {
      checkSubstitutionMapsAllTypeParameters(substitution);
      // The substitution maps an array component type to the null type, so no type satisfies it.
      return false;
    }
    return b.isLowerBound(argType, substitution);
  }

  /**
   * Throws an exception if the substitution does not map every type parameter of this bound. If the
   * substitution maps every type parameter but does not instantiate this bound, then it maps the
   * component type of an array type to the null type, for which there is no array type.
   *
   * @param substitution the substitution
   * @throws IllegalArgumentException if the substitution does not map a type parameter of this
   *     bound
   */
  private void checkSubstitutionMapsAllTypeParameters(Substitution substitution) {
    for (TypeVariable parameter : getTypeParameters()) {
      if (substitution.get(parameter) == null) {
        throw new IllegalArgumentException(
            "substitution " + substitution + " does not instantiate " + this);
      }
    }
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
   * applying the substitution to this generic bound is satisfied by the concrete type.
   */
  @Override
  public boolean isUpperBound(Type argType, Substitution substitution) {
    ParameterBound b = this.substitute(substitution);
    if (b.equals(this)) {
      checkSubstitutionMapsAllTypeParameters(substitution);
      // The substitution maps an array component type to the null type, so no type satisfies it.
      return false;
    }
    return b.isUpperBound(argType, substitution);
  }

  /*package*/
  @Override
  boolean isUpperBound(ParameterBound bound, Substitution substitution) {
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
