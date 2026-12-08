package randoop.types;

import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * A lazy representation of a type bound in which a type variable occurs. Similar in purpose to
 * {@link LazyParameterBound}, but this class uses {@link ReferenceType} as the bound instead of
 * {@code java.lang.reflect.Type}. Its methods that test bounds compare a type with the bound type
 * as an {@link EagerReferenceBound} would, except when the bound type is a type variable that the
 * substitution maps to no type or to a type variable.
 *
 * <p>Objects of this class are created by {@link
 * ReferenceBound#forTypeLazyIfGeneric(ReferenceType)} when the bound type contains a type variable.
 */
class LazyReferenceBound extends ReferenceBound {

  /**
   * Creates a bound for the given reference type.
   *
   * @param boundType the bound type
   */
  /*package*/ LazyReferenceBound(ReferenceType boundType) {
    super(boundType);
  }

  @Override
  public ReferenceBound substitute(Substitution substitution) {
    if (substitution.isEmpty()) {
      return this;
    }
    ReferenceType referenceType = getBoundType().substitute(substitution);
    if (Type.sameType(referenceType, getBoundType())) {
      return this;
    }
    return forTypeLazyIfGeneric(referenceType);
  }

  @Override
  public List<TypeVariable> getTypeParameters() {
    return getBoundType().getTypeParameters();
  }

  /**
   * {@inheritDoc}
   *
   * <p>The bound type can still contain type variables after the substitution is applied. It is
   * compared as an {@link EagerReferenceBound} would be, except as described in {@link
   * #getUnknownTypeVariable(Type, Substitution)}.
   */
  @Override
  public boolean isLowerBound(Type argType, Substitution substitution) {
    TypeVariable unknown = getUnknownTypeVariable(argType, substitution);
    if (unknown != null) {
      // The unknown type variable can be argType itself, or its upper bound.  Its bounds are
      // checked with the mappings of the substitution, because they can mention type variables
      // that it instantiates.
      return unknown.canBeSubtypeOf((ReferenceType) argType, substitution);
    }
    return new EagerReferenceBound(getBoundType()).isLowerBound(argType, substitution);
  }

  @Override
  public boolean isSubtypeOfOrEqualTo(ParameterBound bound) {
    if (bound instanceof ReferenceBound) {
      return getBoundType().isSubtypeOfOrEqualTo(((ReferenceBound) bound).getBoundType());
    }
    assert false : "not handling LazyReferenceBound subtype of other bound type";
    return false;
  }

  /**
   * {@inheritDoc}
   *
   * <p>The bound type can still contain type variables after the substitution is applied. It is
   * compared as an {@link EagerReferenceBound} would be, except as described in {@link
   * #getUnknownTypeVariable(Type, Substitution)}.
   */
  @Override
  public boolean isUpperBound(Type argType, Substitution substitution) {
    TypeVariable unknown = getUnknownTypeVariable(argType, substitution);
    if (unknown != null) {
      // The unknown type variable can be argType itself, one of its supertypes, or its lower
      // bound.  Its bounds are checked with the mappings of the substitution, because they can
      // mention type variables that it instantiates.
      return unknown.canBeSupertypeOf((ReferenceType) argType, substitution);
    }
    return new EagerReferenceBound(getBoundType()).isUpperBound(argType, substitution);
  }

  /**
   * Returns the bound type after the given substitution is applied, if the bound type is a type
   * variable, the substitution maps it to no type or to a type variable, and {@code argType} is a
   * reference type that is not a type variable. Otherwise, returns null.
   *
   * <p>The substitution does not determine the type that the returned type variable will be. This
   * class treats {@code argType} as within this bound if the type variable can be instantiated by
   * {@code argType}, with the other type variables instantiated as by the substitution, because
   * instantiating the type variable by {@code argType} would put {@code argType} within this bound.
   * For an upper bound, it also treats {@code argType} as within this bound if a supertype of
   * {@code argType} can instantiate the type variable, or if {@code argType} is a subtype of the
   * lower bound of the type variable; see {@link TypeVariable#canBeSupertypeOf}. For a lower bound,
   * it also treats {@code argType} as within this bound if the upper bound of the type variable is
   * a subtype of {@code argType}; see {@link TypeVariable#canBeSubtypeOf}. For a lower bound,
   * {@link EagerReferenceBound} instead compares {@code argType} only with the upper bound of the
   * type variable, so the two classes can differ. For example, for a type variable {@code U extends
   * Number} as a lower bound, {@link EagerReferenceBound} does not accept {@code Integer}, because
   * {@code Number} is not a subtype of {@code Integer}, but this class does, because {@code U} can
   * be {@code Integer}.
   *
   * @param argType a type to compare with this bound
   * @param substitution a type substitution
   * @return the bound type after substitution, if it is a type variable as described above;
   *     otherwise null
   */
  private @Nullable TypeVariable getUnknownTypeVariable(Type argType, Substitution substitution) {
    if (!getBoundType().isVariable() || !argType.isReferenceType() || argType.isVariable()) {
      return null;
    }
    ReferenceType boundType = getBoundType().substitute(substitution);
    return boundType.isVariable() ? (TypeVariable) boundType : null;
  }

  /**
   * {@inheritDoc}
   *
   * <p>If the type of this bound is a capture variable, compares {@code lowerBound} with it as an
   * {@link EagerReferenceBound} would, which accounts for the lower bound of the capture variable,
   * as for a capture of {@code ? super String}. Otherwise, returns true only if {@code lowerBound}
   * is the null type, the type of this bound itself (see {@link TypeVariable#areIdentical}), or a
   * type that is a subtype of the type of this bound whatever types instantiate its type variables,
   * as {@code U} is of {@code T} for {@code U extends T}, as {@code NullType[]} and {@code U[]} are
   * of {@code T[]}, and as {@code ArrayList<T>} is of {@code List<T>}. A type such as {@code
   * List<String>} is not a subtype of {@code List<T>} for every {@code T}, so it is not a lower
   * bound. A class or interface type is a lower bound of the generic form of a class, such as
   * {@code List<E>} for the type parameter {@code E} of {@code List}, only if its supertype of that
   * class is the generic form itself, as for {@code ArrayList<E>}; see {@link
   * #hasGenericFormAsSupertype}. An intersection is a lower bound if one of its components is. In
   * each case, the type of this bound is compared after the substitution is applied to it.
   */
  @Override
  boolean hasLowerBound(ParameterBound lowerBound, Substitution substitution) {
    return hasLowerBound(lowerBound, substitution, getBoundType().substitute(substitution));
  }

  /**
   * {@inheritDoc}
   *
   * <p>Compares as described in {@link #hasLowerBound(ParameterBound, Substitution)}.
   */
  @Override
  boolean hasLowerBound(
      ParameterBound lowerBound, Substitution substitution, ReferenceType substitutedType) {
    if (getBoundType() instanceof CaptureTypeVariable) {
      return super.hasLowerBound(lowerBound, substitution, substitutedType);
    }
    if (lowerBound.isNullType(substitution)) {
      return true;
    }
    if (lowerBound instanceof IntersectionTypeBound) {
      // An intersection is a subtype of each of its components, so it is a lower bound if one of
      // its components is, as `ArrayList<T> & Serializable` is of `List<T>`.
      for (ParameterBound component : ((IntersectionTypeBound) lowerBound).getBounds()) {
        if (hasLowerBound(component, substitution, substitutedType)) {
          return true;
        }
      }
      return false;
    }
    ParameterBound b;
    if (lowerBound instanceof LazyParameterBound) {
      // A lazy bound, such as `ArrayList<X>` in `Y extends ArrayList<X> & Serializable` for
      // `X extends Comparable<X>`, is unchanged by a substitution that instantiates none of its
      // type variables.  So, as in LazyParameterBound.hasLowerBound, materialize it with each type
      // variable that the substitution does not instantiate standing for itself.  A bound that
      // cannot be converted, such as a wildcard, is not one that substituteWithUnknowns handles.
      LazyParameterBound lazyBound = (LazyParameterBound) lowerBound;
      if (lazyBound.toReferenceBound() == null) {
        return false;
      }
      b = lazyBound.substituteWithUnknowns(substitution);
    } else {
      b = lowerBound.substitute(substitution);
    }
    if (!(b instanceof ReferenceBound)) {
      return false;
    }
    return isSubtypeForEveryInstantiation(((ReferenceBound) b).getBoundType(), substitutedType);
  }

  /**
   * Returns true if the first type is a subtype of the second whatever types instantiate the type
   * variables in them, as described in {@link #hasLowerBound(ParameterBound, Substitution)}. Array
   * types are compared by their component types, so {@code List<E>[]} is a subtype of itself, but
   * {@code List<String>[]} is not a subtype of {@code List<E>[]}.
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
    // subtype of the other's component type.  The component types are compared by the rules of
    // this method, so that the restriction below for a generic form applies to them too.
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
    // bound, which is compared by the same rules, so that `U extends List<String>` is not a lower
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
   * Returns true if the given type is a raw type or a member class of a raw type, as raw {@code O}
   * is for {@code O.Sub}.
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
}
