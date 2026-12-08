package randoop.types;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.checkerframework.checker.nullness.qual.Nullable;

/** Represents a bound on a type variable where the bound is a {@link ReferenceType}. */
public abstract class ReferenceBound extends ParameterBound {

  /** The type for this bound. */
  private final ReferenceType boundType;

  /**
   * Creates a {@link ReferenceBound} with the given bound type.
   *
   * @param boundType the {@link ReferenceType} of this bound
   */
  /*package*/ ReferenceBound(ReferenceType boundType) {
    super();
    this.boundType = boundType;
  }

  /**
   * Returns a bound whose type is the given type. The bound is a {@link LazyReferenceBound} if the
   * type contains a type variable, as in {@code Map<T, String>}. The bound is an {@link
   * EagerReferenceBound} otherwise. Other code also creates an {@link EagerReferenceBound} whose
   * type contains a type variable, so not every bound that contains a type variable is a {@link
   * LazyReferenceBound}.
   *
   * @param boundType a reference type
   * @return a bound whose type is {@code boundType}
   */
  static ReferenceBound forTypeLazyIfGeneric(ReferenceType boundType) {
    if (boundType.isGeneric()) {
      return new LazyReferenceBound(boundType);
    }
    return new EagerReferenceBound(boundType);
  }

  /**
   * Returns the {@link ReferenceType} bound of this type.
   *
   * @return the type for this bound
   */
  public ReferenceType getBoundType() {
    return boundType;
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof ReferenceBound)) {
      return false;
    }
    ReferenceBound bound = (ReferenceBound) obj;
    return this.boundType.equals(bound.boundType);
  }

  /**
   * {@inheritDoc}
   *
   * <p>A {@link LazyReferenceBound} can be part of a recursive type, through the bounds of a type
   * variable in the bound type. The hash code of a type variable does not depend on its bounds, so
   * computing the hash code of the bound type terminates. That is also consistent with {@link
   * #equals(Object)}: copies of a type variable are equal even when their bounds differ, so their
   * string representations, which include the bounds, can differ. All subclasses use this
   * implementation, so that equal bounds have equal hash codes regardless of their subclass.
   *
   * @return the hash code of the type of this bound
   */
  @Override
  public int hashCode() {
    return Objects.hashCode(boundType);
  }

  @Override
  public String toString() {
    return boundType.toString();
  }

  @Override
  public abstract ReferenceBound substitute(Substitution substitution);

  /**
   * {@inheritDoc}
   *
   * <p>A reference bound is within this bound if its type is, as determined by {@link
   * #isUpperBound(Type, Substitution)}. An intersection bound is within this bound if one of its
   * components is, since the intersection is a subtype of each of its components. A {@link
   * LazyParameterBound} is compared after the substitution is applied to it; a type variable in it
   * that the substitution does not instantiate stands for an unknown type. Returns false for any
   * other kind of bound.
   */
  /*package*/
  @Override
  boolean isUpperBound(ParameterBound bound, Substitution substitution) {
    if (bound instanceof ReferenceBound) {
      // An eager bound can also contain type variables, as in T[], where T is not recursive.
      return isUpperBound(
          ((ReferenceBound) bound).getBoundType().substitute(substitution), substitution);
    }
    if (bound instanceof IntersectionTypeBound) {
      for (ParameterBound component : ((IntersectionTypeBound) bound).getBounds()) {
        if (isUpperBound(component, substitution)) {
          return true;
        }
      }
      return false;
    }
    if (bound instanceof LazyParameterBound) {
      // The substitution has already been applied to the type, so do not apply it again by
      // calling isUpperBound(ParameterBound, Substitution).
      // A bound that has no equivalent reference bound, such as a wildcard, is not within this
      // bound.
      ParameterBound converted = ((LazyParameterBound) bound).substituteWithUnknowns(substitution);
      return converted instanceof ReferenceBound
          && isUpperBound(((ReferenceBound) converted).getBoundType(), substitution);
    }
    return false;
  }

  /*package*/
  @Override
  public boolean hasCaptureVariable() {
    return boundType.hasCaptureVariable();
  }

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    return boundType.isGeneric(ignoreWildcards);
  }

  @Override
  public boolean isObject() {
    return boundType.isObject();
  }

  @Override
  public boolean isVariable() {
    return boundType.isVariable();
  }

  /**
   * {@inheritDoc}
   *
   * <p>Applies the substitution to the type of this bound and compares {@code lowerBound} with the
   * result as {@link #hasLowerBound(ParameterBound, Substitution, ReferenceType)} does.
   */
  @Override
  boolean hasLowerBound(ParameterBound lowerBound, Substitution substitution) {
    // An eager bound can also contain type variables, as in T[], where T is not recursive.
    return hasLowerBound(lowerBound, substitution, boundType.substitute(substitution));
  }

  /**
   * Returns true if {@code lowerBound}, after applying the substitution to it, is a lower bound on
   * {@code substitutedType}, which is the type of this bound with the substitution already applied.
   * {@link #hasLowerBound(ParameterBound, Substitution)} applies the substitution to the type of
   * this bound and then calls this method. A caller that has already applied the substitution, as
   * {@link LazyParameterBound} does, calls this method to avoid applying the substitution twice.
   *
   * <p>The result depends on the type of this bound, not on whether this bound is lazy or eager. If
   * the type of this bound contains a type variable and is not a capture variable, then this method
   * returns true only if {@code lowerBound} is the null type, {@code substitutedType} itself (see
   * {@link TypeVariable#areIdentical}), or a type that is a subtype of {@code substitutedType}
   * whatever types instantiate their type variables, as {@code U} is of {@code T} for {@code U
   * extends T}, as {@code NullType[]} and {@code U[]} are of {@code T[]}, and as {@code
   * ArrayList<T>} is of {@code List<T>}. A type such as {@code List<String>} is not a subtype of
   * {@code List<T>} for every {@code T}, so it is not a lower bound. A class or interface type is a
   * lower bound of the generic form of a class, such as {@code List<E>} for the type parameter
   * {@code E} of {@code List}, only if its supertype of that class is the generic form itself, as
   * for {@code ArrayList<E>}; see {@link #hasGenericFormAsSupertype}.
   *
   * <p>Otherwise, as for a type with no type variables or for a capture variable, this method
   * compares {@code lowerBound} with {@code substitutedType} by {@link
   * ParameterBound#isLowerBound(Type, Substitution)}. That method accounts for the lower bound of a
   * capture variable, as for a capture of {@code ? super String}, and a type variable of {@code
   * lowerBound} that the substitution does not instantiate stands for an unknown type there.
   *
   * <p>In either case, an intersection is a lower bound if one of its components is.
   *
   * @param lowerBound a possible lower bound
   * @param substitution a type substitution to apply to {@code lowerBound}
   * @param substitutedType the type of this bound, with {@code substitution} already applied
   * @return true if {@code lowerBound} is a lower bound on {@code substitutedType}
   */
  /*package*/ boolean hasLowerBound(
      ParameterBound lowerBound, Substitution substitution, ReferenceType substitutedType) {
    if (lowerBound.isNullType(substitution)) {
      return true;
    }
    if (lowerBound instanceof IntersectionTypeBound) {
      // An intersection is a subtype of each of its components, so it is a lower bound if one of
      // its components is, as `ArrayList<T> & Serializable` is of `List<T>`.  This method compares
      // each component itself, because IntersectionTypeBound.isLowerBound(Type, Substitution) would
      // apply the substitution twice to a lazy component.
      for (ParameterBound component : ((IntersectionTypeBound) lowerBound).getBounds()) {
        if (hasLowerBound(component, substitution, substitutedType)) {
          return true;
        }
      }
      return false;
    }
    boolean forEveryInstantiation =
        !(boundType instanceof CaptureTypeVariable) && !boundType.getTypeParameters().isEmpty();
    if (lowerBound instanceof LazyParameterBound) {
      // Materialize the lazy bound, with each type variable that the substitution does not
      // instantiate standing for itself, and do not apply the substitution to the result again.
      // LazyParameterBound.isLowerBound(Type, Substitution) would apply it twice:  under
      // {T -> U, U -> String}, it would compare `String[]` rather than `U[]` for the bound `T[]`.
      // Materializing replaces a type variable by the type variable that the substitution maps it
      // to, which keeps its own bounds:  under {X -> Number, T -> U} for
      // `<X, T extends X, U extends Integer>`, the bound `T[]` is `U[]` for `U extends Integer`.
      // By contrast, substituting into the equivalent reference bound would give `U` the
      // substituted bound of `T`, `Number`.  A bound that has no equivalent reference bound, such
      // as
      // a wildcard, is not a lower bound.
      ParameterBound materialized =
          ((LazyParameterBound) lowerBound).substituteWithUnknowns(substitution);
      if (!(materialized instanceof ReferenceBound)) {
        return false;
      }
      ReferenceType materializedType = ((ReferenceBound) materialized).getBoundType();
      if (forEveryInstantiation) {
        return isSubtypeForEveryInstantiation(materializedType, substitutedType);
      }
      // The comparison applies the substitution to the bounds of the type variables in
      // `materializedType`, which can mention type variables that the substitution instantiates,
      // but not to those type variables themselves:  under {T -> U, U -> String, X -> Integer} for
      // `<X, T, U extends X>`, the bound `T` is `U`, which is not a subtype of `String`, because
      // its bound is `Integer`.
      return materialized.isLowerBound(
          substitutedType,
          substitution.withoutMappings(occurringMappedVariables(materializedType, substitution)));
    }
    if (!forEveryInstantiation) {
      return lowerBound.isLowerBound(substitutedType, substitution);
    }
    ParameterBound b = lowerBound.substitute(substitution);
    return b instanceof ReferenceBound
        && isSubtypeForEveryInstantiation(((ReferenceBound) b).getBoundType(), substitutedType);
  }

  /**
   * Returns the type variables that {@code substitution} maps and that occur in {@code type} other
   * than in the bounds of a type variable. For example, for {@code List<U>}, where {@code U extends
   * X}, and a substitution that maps both {@code U} and {@code X}, the result is {@code [U]}. By
   * contrast, {@link ReferenceType#getTypeParameters()} also returns the type variables in the
   * bounds, such as {@code X}.
   *
   * @param type a reference type
   * @param substitution a type substitution
   * @return the type variables that {@code substitution} maps and that occur in {@code type} other
   *     than in the bounds of a type variable
   */
  private static List<TypeVariable> occurringMappedVariables(
      ReferenceType type, Substitution substitution) {
    List<TypeVariable> result = new ArrayList<>();
    for (TypeVariable variable : type.getTypeParameters()) {
      // Equality of types ignores the bounds of a type variable, so replacing `variable` changes
      // `type` only if `variable` occurs in it other than in such a bound.
      if (substitution.get(variable) != null
          && !type.substitute(new Substitution(variable, JavaTypes.NULL_TYPE)).equals(type)) {
        result.add(variable);
      }
    }
    return result;
  }

  /**
   * Returns true if {@code lowerType} is a subtype of {@code boundType} whatever types instantiate
   * the type variables in them, as described in {@link #hasLowerBound(ParameterBound, Substitution,
   * ReferenceType)}. For two array types, this method compares their component types, so {@code
   * List<E>[]} is a subtype of itself, but {@code List<String>[]} is not a subtype of {@code
   * List<E>[]}.
   *
   * @param lowerType a possible subtype of {@code boundType}
   * @param boundType a type
   * @return true if {@code lowerType} is a subtype of {@code boundType} whatever types instantiate
   *     the type variables in them
   */
  private static boolean isSubtypeForEveryInstantiation(
      ReferenceType lowerType, ReferenceType boundType) {
    // A type is a subtype of itself.
    if (TypeVariable.areIdentical(lowerType, boundType)) {
      return true;
    }
    // Arrays are covariant, so an array type is a subtype of another if its component type is a
    // subtype of the other's component type.  This method compares the component types by its own
    // rules, so that the restriction below for a generic form applies to them too.
    if (lowerType instanceof ArrayType && boundType instanceof ArrayType) {
      Type lowerComponent = ((ArrayType) lowerType).getComponentType();
      Type boundComponent = ((ArrayType) boundType).getComponentType();
      if (lowerComponent.isReferenceType() && boundComponent.isReferenceType()) {
        return isSubtypeForEveryInstantiation(
            (ReferenceType) lowerComponent, (ReferenceType) boundComponent);
      }
      return lowerType.isSubtypeOfOrEqualTo(boundType);
    }
    // isSubtypeOfOrEqualTo treats every instantiation of a class as a subtype of the class's
    // generic form, such as `List<String>` of `List<E>`, which does not hold for every type that
    // instantiates `E`.  It does the same for the supertypes of a type, such as `List<String>` of
    // `ArrayList<String>`.  So, a class or interface type is a lower bound of a generic form only
    // if its supertype of the generic form's class is the generic form itself, as `List<E>` is of
    // `ArrayList<E>`.  A class that has no type variables, such as `Object`, is also its own
    // generic form, but ordinary subtyping holds for it, as for raw `List` and `Object`.
    if (isGenericForm(boundType) && lowerType instanceof ClassOrInterfaceType) {
      return hasGenericFormAsSupertype(
          (ClassOrInterfaceType) lowerType, (ClassOrInterfaceType) boundType);
    }
    // A type variable is a subtype of a generic form, or of an array of one, only through its upper
    // bound, which this method compares by the same rules, so that `U extends List<String>` is not
    // a lower
    // bound of `List<E>`, but `U extends ArrayList<E>` is, and `U extends List<String>[]` is not a
    // lower bound of `List<E>[]`.
    if (lowerType.isVariable() && isGenericFormOrArrayOfOne(boundType)) {
      return isUpperBoundSubtypeForEveryInstantiation(
          ((TypeVariable) lowerType).getUpperTypeBound(), boundType);
    }
    // Subtyping that holds with the type variables standing for themselves holds for every type
    // that instantiates them.  A type variable is a subtype of its upper bound, so `U` is a subtype
    // of `T` for `U extends T`, whatever type instantiates `T`.  The null type is a subtype of
    // every reference type, including a type variable, so `NullType[]` is a subtype of `T[]`.  A
    // declared supertype makes `ArrayList<T>` a subtype of `List<T>`.
    return lowerType.isSubtypeOfOrEqualTo(boundType);
  }

  /**
   * Returns true if {@code type} is the generic form of a generic class, such as {@code List<E>}
   * for the type parameter {@code E} of {@code List}, or {@code O<T>.Base} for a member class
   * {@code Base} of {@code class O<T>}. Returns false for a class that has no type variables, such
   * as {@code Object}, which is its own generic form.
   *
   * @param type a reference type
   * @return true if {@code type} is the generic form of a generic class
   */
  private static boolean isGenericForm(ReferenceType type) {
    return type instanceof ClassOrInterfaceType
        && ((ClassOrInterfaceType) type).isGenericForm()
        && type.isGeneric();
  }

  /**
   * Returns true if {@code type} is the generic form of a generic class (see {@link
   * #isGenericForm}), or an array whose innermost component type is, as {@code List<E>[][]} is.
   *
   * @param type a reference type
   * @return true if {@code type} is a generic form or an array of one
   */
  private static boolean isGenericFormOrArrayOfOne(ReferenceType type) {
    ReferenceType t = type;
    while (t instanceof ArrayType) {
      Type component = ((ArrayType) t).getComponentType();
      if (!component.isReferenceType()) {
        return false;
      }
      t = (ReferenceType) component;
    }
    return isGenericForm(t);
  }

  /**
   * Returns true if {@code upperBound}, the upper bound of a type variable, is a subtype of {@code
   * boundType} whatever types instantiate the type variables in them, as {@link
   * #isSubtypeForEveryInstantiation} determines. An intersection is a subtype if one of its
   * components is, including a component that is itself an intersection, as the upper bound {@code
   * (O<T>.Base & Serializable) & Cloneable} of a capture variable is.
   *
   * @param upperBound the upper bound of a type variable
   * @param boundType a type
   * @return true if {@code upperBound} is a subtype of {@code boundType} whatever types instantiate
   *     the type variables in them
   */
  private static boolean isUpperBoundSubtypeForEveryInstantiation(
      ParameterBound upperBound, ReferenceType boundType) {
    if (upperBound instanceof IntersectionTypeBound) {
      for (ParameterBound component : ((IntersectionTypeBound) upperBound).getBounds()) {
        if (isUpperBoundSubtypeForEveryInstantiation(component, boundType)) {
          return true;
        }
      }
      return false;
    }
    ReferenceType upperType = ReferenceBound.asReferenceType(upperBound);
    return upperType != null && isSubtypeForEveryInstantiation(upperType, boundType);
  }

  /**
   * Returns true if the supertype of {@code type} whose class is the class of {@code genericForm}
   * is {@code genericForm} itself (see {@link TypeVariable#areIdentical}), as for {@code
   * ArrayList<E>} and {@code List<E>}, where {@code E} is the type parameter of {@code List}. Then
   * {@code type} is a subtype of {@code genericForm} whatever types instantiate its type variables.
   * Returns false for a type of the class of {@code genericForm} other than {@code genericForm}
   * itself, such as {@code List<String>}, and for a supertype with other type arguments, as for
   * {@code ArrayList<String>}.
   *
   * <p>{@code genericForm} can be a member class that has no type parameters of its own, as {@code
   * O<T>.Base} for {@code class O<T> { class Base {} class Sub extends Base {} }}. Then the result
   * is true for {@code O<T>.Sub}, whose superclass is {@code O<T>.Base}, but false for {@code
   * O<String>.Sub} and {@code O<String>.Base}. The result is false for a raw type and for a member
   * class of a raw type, whose supertypes are erased.
   *
   * @param type a class or interface type
   * @param genericForm the generic form of a class (see {@link
   *     ClassOrInterfaceType#isGenericForm()})
   * @return true if the supertype of {@code type} of the class of {@code genericForm} is {@code
   *     genericForm}
   */
  private static boolean hasGenericFormAsSupertype(
      ClassOrInterfaceType type, ClassOrInterfaceType genericForm) {
    if (TypeVariable.areIdentical(type, genericForm)) {
      return true;
    }
    if (type.runtimeClassIs(genericForm.getRuntimeClass())) {
      return false;
    }
    if (genericForm instanceof ParameterizedType) {
      InstantiatedType supertype =
          type.getMatchingSupertype(((ParameterizedType) genericForm).getGenericClassType());
      return supertype != null && TypeVariable.areIdentical(supertype, genericForm);
    }
    // The supertypes of a GenericClassType are erased.  Those of its InstantiatedType form are the
    // ones that its class declares.
    ClassOrInterfaceType searched =
        type instanceof GenericClassType ? ((GenericClassType) type).toInstantiatedType() : type;
    if (isRawOrMemberOfRaw(searched)) {
      return false;
    }
    for (ClassOrInterfaceType supertype : searched.getSupertypesStrict()) {
      if (supertype.runtimeClassIs(genericForm.getRuntimeClass())) {
        return TypeVariable.areIdentical(supertype, genericForm);
      }
    }
    return false;
  }

  /**
   * Returns true if {@code type} is a raw type or a member class of a raw type, as raw {@code O} is
   * for {@code O.Sub}.
   *
   * @param type a class or interface type
   * @return true if {@code type} or one of its enclosing types is a raw type
   */
  private static boolean isRawOrMemberOfRaw(ClassOrInterfaceType type) {
    ClassOrInterfaceType t = type;
    while (t != null) {
      if (t.isRawtype()) {
        return true;
      }
      t = t.isMemberClass() ? t.enclosingType : null;
    }
    return false;
  }

  /**
   * Returns the type of the given bound, if it is a {@link ReferenceBound} or a {@link
   * LazyParameterBound} that can be converted to a {@link ReferenceBound}. Otherwise, returns null.
   *
   * @param bound a bound
   * @return the type of {@code bound}, or null
   */
  /*package*/ static @Nullable ReferenceType asReferenceType(ParameterBound bound) {
    if (bound instanceof LazyParameterBound) {
      ReferenceBound converted = ((LazyParameterBound) bound).toReferenceBound();
      return converted == null ? null : converted.getBoundType();
    }
    if (bound instanceof ReferenceBound) {
      return ((ReferenceBound) bound).getBoundType();
    }
    return null;
  }
}
