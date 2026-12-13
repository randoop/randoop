package randoop.types;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Represents a bound on a type variable where the bound is a {@link ReferenceType} that can be used
 * directly. Contrast with {@link LazyReferenceBound}.
 */
class EagerReferenceBound extends ReferenceBound {

  /**
   * The (bound type, argument type) pairs whose {@link #isLowerBound(Type, Substitution)} check of
   * a parameterized argument type is executing. The check captures the argument type, and a capture
   * variable's lower bound can lead back to the same check. For example, checking that {@code C} is
   * a lower bound of {@code G<? super C>}, where {@code C} implements {@code G<G<? super C>>},
   * checks that {@code G<? super C>} is within the bounds of the capture variable of {@code ? super
   * C}, which checks that {@code C} is a lower bound of {@code G<? super C>} again. The repeated
   * check returns true: it succeeds if the rest of the original check succeeds.
   *
   * <p>Checks are compared by {@link TypeVariable#areIdentical(ReferenceType, ReferenceType)},
   * which compares types structurally, so that a check repeated on rebuilt types is found, but
   * which also compares the bounds of type variables. A check of types with a copy of a type
   * variable whose bounds differ is not a repetition: for example, {@code C<Ts>}, where {@code Ts}
   * is a copy of {@code T} with another upper bound, can be a lower bound of a type that {@code
   * C<T>} is not. Because {@code areIdentical} does not agree with {@code hashCode}, this is a list
   * that is searched linearly; its length is the depth of nesting of the checks.
   */
  private static final List<ReferenceType[]> lowerBoundChecksInProgress = new ArrayList<>();

  /**
   * The upper-bound checks of a parameterized bound that are executing. The check captures the
   * bound, and a capture variable's upper bound can be the bound itself, as for {@code T extends
   * Builder<?>} in {@code Builder<T extends Builder<?>>}. Checking that the argument instantiates
   * the capture variable then repeats the same check. The repeated check returns true: it succeeds
   * if the rest of the original check succeeds. Likewise, a check that an argument is within a
   * member class of a parameterized type, such as {@code Outer<K>.Inner}, checks the bounds of
   * {@code K}, which can mention the bound again.
   *
   * <p>Checks are compared by {@code equals}, which ignores the bounds of a type variable. They
   * cannot be compared by identity: when a bound mentions a type variable, as in {@code D<T, S
   * extends D<T, ?>>}, each repetition of a check has a new bound object, so a check compared by
   * identity would never repeat.
   */
  private static final Set<UpperBoundCheck> upperBoundChecksInProgress = new HashSet<>();

  /**
   * A check, by {@link #isUpperBound(Type, Substitution)}, that an argument type is within a
   * parameterized bound type or a member class of a parameterized type. Two checks are equal if
   * their bound types are equal and their argument types are equal.
   */
  private static final class UpperBoundCheck {

    /** The bound type, after substitution. */
    private final ReferenceType boundType;

    /** The argument type that must be within {@link #boundType}. */
    private final Type argType;

    /**
     * Creates a check that an argument type is within a bound type.
     *
     * @param boundType a bound type, after substitution
     * @param argType the argument type that must be within the bound type
     */
    UpperBoundCheck(ReferenceType boundType, Type argType) {
      this.boundType = boundType;
      this.argType = argType;
    }

    @Override
    public boolean equals(@Nullable Object object) {
      if (this == object) {
        return true;
      }
      if (!(object instanceof UpperBoundCheck)) {
        return false;
      }
      UpperBoundCheck other = (UpperBoundCheck) object;
      return boundType.equals(other.boundType) && argType.equals(other.argType);
    }

    @Override
    public int hashCode() {
      return Objects.hash(boundType, argType);
    }

    @Override
    public String toString() {
      return String.format("UpperBoundCheck{boundType=%s, argType=%s}", boundType, argType);
    }
  }

  /**
   * Creates a bound for the given reference type.
   *
   * @param boundType the reference boundType
   */
  /*package*/ EagerReferenceBound(ReferenceType boundType) {
    super(boundType);
  }

  @Override
  public EagerReferenceBound substitute(Substitution substitution) {
    ReferenceType referenceType = getBoundType().substitute(substitution);
    if (Type.sameType(referenceType, getBoundType())) {
      return this;
    }
    return new EagerReferenceBound(referenceType);
  }

  @Override
  public List<TypeVariable> getTypeParameters() {
    return getBoundType().getTypeParameters();
  }

  @Override
  public boolean isLowerBound(Type argType, Substitution subst) {
    ReferenceType thisBoundType = this.getBoundType().substitute(subst);
    if (thisBoundType.equals(JavaTypes.NULL_TYPE)) {
      return true;
    }
    if (thisBoundType.isVariable()) {
      return thisBoundType.isSubtypeOfOrEqualTo(argType);
    }
    // A member class that declares no type parameters, of a parameterized type, such as
    // Outer<String>.Inner, is parameterized but is not an InstantiatedType, and neither is its
    // capture conversion.  It is compared by a subtype test, which compares the enclosing types by
    // containment, as isSubtypeOfOrEqualTo does not, so that `Outer<Integer>.Inner` is a lower
    // bound for `Outer<? extends Number>.Inner`.  The substitution has already been applied to this
    // bound, and it does not apply to argType, whose type variables stand for themselves.
    if (isMemberOfParameterizedType(argType)) {
      if (!(thisBoundType instanceof ClassOrInterfaceType)) {
        return false;
      }
      return Subtyping.isSubtypeOrEqual(
          withDeclaredSupertypes(thisBoundType), (ReferenceType) argType, Substitution.EMPTY);
    }
    if (argType instanceof InstantiatedType) {
      if (!(thisBoundType instanceof ClassOrInterfaceType)) {
        return false;
      }
      ReferenceType[] check = {thisBoundType, (ReferenceType) argType};
      if (isLowerBoundCheckInProgress(check)) {
        // This check depends on itself, so assume it holds. Any other condition still holds or
        // fails on its own.
        return true;
      }
      lowerBoundChecksInProgress.add(check);
      try {
        InstantiatedType argClassType = ((InstantiatedType) argType).applyCaptureConversion();
        InstantiatedType boundSuperType =
            ((ClassOrInterfaceType) thisBoundType)
                .getMatchingSupertype(argClassType.getGenericClassType());
        if (boundSuperType == null) {
          return false;
        }
        boundSuperType = boundSuperType.applyCaptureConversion();
        return boundSuperType.isInstantiationOf(argClassType);
      } finally {
        lowerBoundChecksInProgress.remove(lowerBoundChecksInProgress.size() - 1);
      }
    }
    return thisBoundType.isSubtypeOfOrEqualTo(argType);
  }

  /**
   * Returns true if a check that is identical to the given one, as determined by {@link
   * TypeVariable#areIdentical(ReferenceType, ReferenceType)}, is in {@link
   * #lowerBoundChecksInProgress}.
   *
   * @param check a (bound type, argument type) pair
   * @return true if an identical check is executing
   */
  private static boolean isLowerBoundCheckInProgress(ReferenceType[] check) {
    for (ReferenceType[] inProgress : lowerBoundChecksInProgress) {
      if (TypeVariable.areIdentical(inProgress[0], check[0])
          && TypeVariable.areIdentical(inProgress[1], check[1])) {
        return true;
      }
    }
    return false;
  }

  @Override
  public boolean isSubtypeOfOrEqualTo(ParameterBound bound) {
    if (bound instanceof ReferenceBound) {
      return this.getBoundType().isSubtypeOfOrEqualTo(((ReferenceBound) bound).getBoundType());
    }
    // TODO: change this into an unconditional exception.
    assert false : "not handling EagerReferenceBound subtype of other bound type";
    return false;
  }

  @Override
  public boolean isUpperBound(Type argType, Substitution subst) {
    ReferenceType thisBoundType = this.getBoundType().substitute(subst);
    if (thisBoundType.equals(JavaTypes.OBJECT_TYPE)) {
      return true;
    }
    if (thisBoundType.isVariable() || argType.isVariable()) {
      if (!argType.isReferenceType()) {
        return false;
      }
      ReferenceType argReferenceType = (ReferenceType) argType;
      // Test whether the substitution replaces the type variable, rather than whether the result
      // equals it:  a copy of the type variable with other bounds is equal to it, but if the
      // substitution maps the type variable to the copy, the copy stands for itself.  The result is
      // also a copy if the substitution does not replace the type variable but changes its bounds.
      if (thisBoundType.isVariable()
          && getBoundType().isVariable()
          && ((TypeVariable) getBoundType()).getSubstitutedType(subst) == null) {
        // This bound is a type variable, which the substitution does not replace.  Mapping it to
        // itself makes it an unknown if it is a type parameter of a declaration that the
        // substitution instantiates, such as a sibling of the type parameter whose bound this is.
        // A substitution that instantiates no type parameter, such as an empty one or one that maps
        // only a capture variable, does not say which type variables are fixed, so the type
        // variable is an unknown then too, unless the substitution replaces a type variable by it,
        // as when it maps K to a type parameter T of another declaration:  then no type is chosen
        // for T, and argType must be a subtype of T as it is, as in
        // TypeVariable.variableBoundAllows.  And under an empty substitution, which instantiates
        // nothing, a capture variable stands for one type:  the capture of `? super Number` is not
        // known to be a supertype of String.
        TypeVariable thisBoundAsVariable = (TypeVariable) thisBoundType;
        Substitution completeSubstitution = subst.extendWithIdentity(getTypeParameters());
        if (((!subst.instantiatesTypeParameters()
                    && !(subst.isEmpty() && thisBoundAsVariable instanceof CaptureTypeVariable))
                || completeSubstitution.isUnknown(thisBoundAsVariable))
            && !subst.isReplacementVariable(thisBoundAsVariable)) {
          // `thisBoundAsVariable` can be argType itself or one of its supertypes, as in
          // LazyReferenceBound.isUpperBound.  Checking argType against the upper bound of
          // `thisBoundAsVariable` instead would leave `thisBoundAsVariable` unknown within that
          // bound:  for `T extends Comparable<? super T>`, it would accept Comparable<String>,
          // which no choice of T is a supertype of.  The bounds of `thisBoundAsVariable` are
          // checked with the mappings of `subst`, because they can mention other type variables
          // that `subst` instantiates.
          return thisBoundAsVariable.canBeSupertypeOf(argReferenceType, subst);
        }
        // `thisBoundAsVariable` stands for itself, such as a type parameter of an enclosing class.
        return Subtyping.isSubtypeOrEqual(argReferenceType, thisBoundType, completeSubstitution);
      }
      // A type variable that the substitution put in the bound stands for itself.  A type variable
      // argument satisfies this bound if its own upper bound does.  If the substitution replaces
      // this bound by a different type variable, the comparison uses the type variable that the
      // substitution supplies, with its own bounds; see Substitution.getReplacement.  Otherwise,
      // this is isUpperBound(new EagerReferenceBound(argReferenceType), subst).
      Substitution completeSubstitution = subst.extendWithIdentity(getTypeParameters());
      ReferenceType boundType = getBoundType().substitute(completeSubstitution);
      if (boundType.isVariable()) {
        boundType = subst.getReplacement(getBoundType(), (TypeVariable) boundType);
      }
      return new EagerReferenceBound(argReferenceType)
          .hasUpperBound(boundType, completeSubstitution);
    }
    if (thisBoundType instanceof InstantiatedType) {
      if (!(argType instanceof ClassOrInterfaceType)) {
        return false;
      }
      UpperBoundCheck check = new UpperBoundCheck(thisBoundType, argType);
      if (!upperBoundChecksInProgress.add(check)) {
        // This check depends on itself, so assume it holds. Any other condition still holds or
        // fails on its own.
        return true;
      }
      try {
        // As for a type variable bound above, a type parameter in the bound that is fixed, such as
        // a type parameter of an enclosing class, stands for itself:  for `<T extends List<E>>`
        // declared in `Outer<E>`, List<String> is not known to be a List<E>.  The comparison below
        // would accept String as an instantiation of E.  Likewise, a type variable that the
        // substitution put in the bound stands for itself, even if the substitution maps only
        // capture variables:  for `List<CAP>` with `CAP := List<E>`, List<String> is not known to
        // be a List<E>; and for `<K, V extends List<K>>` with K mapped to the capture of
        // `? super Number`, List<Number> is not known to be List<CAP>.  Capture variables that the
        // comparison below creates from wildcards in the bound are not in the substitution, so they
        // are still matched against the argument's type arguments.
        Substitution completeSubstitution =
            subst.extendWithIdentity(thisBoundType.getTypeParameters());
        if (hasFixedTypeVariable(thisBoundType, subst, completeSubstitution, true)) {
          return Subtyping.isSubtypeOrEqual(
              (ReferenceType) argType, thisBoundType, completeSubstitution);
        }
        InstantiatedType boundClassType =
            ((InstantiatedType) thisBoundType).applyCaptureConversion();
        InstantiatedType argSuperType =
            ((ClassOrInterfaceType) argType)
                .getMatchingSupertype(boundClassType.getGenericClassType());
        if (argSuperType == null) {
          return false;
        }
        argSuperType = argSuperType.applyCaptureConversion();
        return argSuperType.isInstantiationOf(boundClassType);
      } finally {
        upperBoundChecksInProgress.remove(check);
      }
    }
    // True if Subtyping.isSubtypeOrEqual found argType within this bound, which mentions unknowns.
    boolean isSubtypeForSomeUnknowns = false;
    // thisBoundType can be a member class of a parameterized type, such as `Outer<String>.Inner`.
    if (isMemberOfParameterizedType(thisBoundType) && argType.isReferenceType()) {
      // A member class that declares no type parameters, of a parameterized type, such as
      // Outer<U>.Inner.  A type variable in its enclosing type can be an unknown, such as a sibling
      // of the type parameter whose bound this is, so compare the enclosing types by containment as
      // Subtyping does, so that `Outer<Integer>.Inner` is within the upper bound
      // `Outer<? extends Number>.Inner`.  ReferenceType.isSubtypeOfOrEqualTo would compare them
      // with equals.
      Substitution completeSubstitution =
          subst.extendWithIdentity(thisBoundType.getTypeParameters());
      if (Subtyping.isSubtypeOrEqual(
          withDeclaredSupertypes((ReferenceType) argType), thisBoundType, completeSubstitution)) {
        if (!mentionsUnknown(thisBoundType, completeSubstitution)) {
          return true;
        }
        // Subtyping.isSubtypeOrEqual does not require two occurrences of an unknown, or an unknown
        // and another unknown whose bound mentions it, to stand for consistent types:  for
        // <L, K extends L, V extends Outer<L, K>.Inner>, it accepts Outer<String, Integer>.Inner,
        // choosing String for L and Integer for K.  So check the bindings jointly, below.
        isSubtypeForSomeUnknowns = true;
      }
      // As for an InstantiatedType above, a type variable in the bound that is fixed, such as a
      // type parameter of an enclosing class, stands for itself, so the comparison below, which
      // would treat it as an unknown, does not apply.  Then the result of
      // Subtyping.isSubtypeOrEqual stands.  A type variable that the substitution put in the
      // bound, as E in Outer<E>.Inner for Outer<CAP>.Inner with CAP := E, also stands for itself,
      // but the comparison below keeps it fixed while it chooses the other type variables in the
      // owner type.
      if (hasFixedTypeVariable(thisBoundType, subst, completeSubstitution, false)) {
        return isSubtypeForSomeUnknowns;
      }
    } else if (argType.isSubtypeOfOrEqualTo(thisBoundType)) {
      return true;
    }
    // The owner type of such a member class can contain type variables that the substitution does
    // not instantiate, as in Outer<K>.Inner.  As for an InstantiatedType above, such a type
    // variable stands for an unknown type, so argType is within this bound if a supertype of it
    // instantiates thisBoundType, as Outer<String>.Inner instantiates Outer<K>.Inner.  But a type
    // variable that the substitution put in place of another, as T for K when it maps K to T, is
    // fixed, not unknown; ownerBindingsAreWithinBounds requires argType to give it itself, while
    // the other type variables in the owner type can still be chosen.
    if (thisBoundType instanceof NonParameterizedType
        && thisBoundType.isGeneric()
        && argType instanceof ClassOrInterfaceType) {
      ClassOrInterfaceType argClassType = (ClassOrInterfaceType) argType;
      if (argClassType instanceof GenericClassType) {
        // The supertypes of a GenericClassType are erased.  Those of its InstantiatedType form are
        // the ones that its class declares, as Outer<String>.Inner for `class Sub<U> extends
        // Outer<String>.Inner`.
        argClassType = ((GenericClassType) argClassType).toInstantiatedType();
      }
      // Checking the bindings checks the bounds of the type variables in the owner type, which can
      // mention this bound type and so repeat this check.
      UpperBoundCheck check = new UpperBoundCheck(thisBoundType, argType);
      if (!upperBoundChecksInProgress.add(check)) {
        // This check depends on itself, so assume it holds. Any other condition still holds or
        // fails on its own.
        return true;
      }
      // True if a supertype of argType instantiates thisBoundType, so that its bindings can be
      // checked.
      boolean isInstantiation = false;
      try {
        for (ClassOrInterfaceType supertype : argClassType.getSupertypesInclusive()) {
          // The supertypes of a raw type are erased (JLS section 4.8):  for raw Sub, where Sub<U>
          // extends Outer<String>.Inner, the superclass is Outer.Inner, a member class of raw
          // Outer, which supplies no type argument for K in Outer<K>.Inner.  Raw Sub is assignable
          // to such a type only by unchecked conversion.  A raw type can still inherit a
          // parameterized supertype through a class that is not generic, whose supertypes are not
          // erased:  raw Child, where Child<X> extends Bridge and Bridge extends
          // Outer<String>.Inner, has the supertype Outer<String>.Inner.
          if (supertype.isRawOrMemberOfRaw()) {
            continue;
          }
          if (supertype.runtimeClassIs(thisBoundType.getRuntimeClass())
              && supertype.isInstantiationOf(thisBoundType)) {
            isInstantiation = true;
            if (ownerBindingsAreWithinBounds(supertype, thisBoundType, subst)) {
              return true;
            }
          }
        }
      } finally {
        upperBoundChecksInProgress.remove(check);
      }
      // If no supertype instantiates thisBoundType, as when argType is within it only by
      // containment, as Outer<Integer>.Inner is within Outer<? extends L>.Inner, then there are no
      // bindings to check, and the result of Subtyping.isSubtypeOrEqual stands.
      return isSubtypeForSomeUnknowns && !isInstantiation;
    }
    return isSubtypeForSomeUnknowns;
  }

  /**
   * Returns true if the given type mentions a type variable that stands for an unknown type, as
   * determined by {@link Substitution#isUnknown(ReferenceType)}.
   *
   * @param type a type
   * @param subst the type substitution, which determines the unknowns
   * @return true if {@code type} mentions an unknown
   */
  private static boolean mentionsUnknown(ReferenceType type, Substitution subst) {
    for (TypeVariable variable : type.getTypeParameters()) {
      if (subst.isUnknown(variable)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns a type equal to the given type whose supertypes are its declared supertypes. The
   * supertypes of a {@link GenericClassType} are those of its erased class, which lose the type
   * arguments of the enclosing types in the declared supertypes: for {@code Child<U> extends
   * Outer<String>.Inner}, the superclass would be {@code Outer<T>.Inner}. The instantiation of the
   * class by its own type parameters has the declared supertypes.
   *
   * @param type a type
   * @return the instantiation of {@code type} by its own type parameters, if {@code type} is a
   *     {@link GenericClassType}; otherwise {@code type}
   */
  private static ReferenceType withDeclaredSupertypes(ReferenceType type) {
    if (type instanceof GenericClassType) {
      return ((GenericClassType) type).substitute(Substitution.EMPTY);
    }
    return type;
  }

  /**
   * Returns true if the given type contains a type variable that stands for itself rather than for
   * an unknown type. That is a type variable that the substitution put in the type (a replacement
   * variable; see {@link Substitution#isReplacementVariable}), if {@code
   * includeReplacementVariables} is true, or, if the substitution instantiates some type parameter,
   * a type parameter that is neither an unknown, as determined by {@link
   * Substitution#isUnknown(ReferenceType)}, nor a replacement variable. Any other capture variable
   * is not considered, nor is a type variable that occurs only in the bounds of a type variable in
   * the type.
   *
   * @param type a type, to which {@code substitution} has been applied
   * @param substitution the substitution that was applied to the type
   * @param completeSubstitution {@code substitution}, extended to map each type variable in {@code
   *     type}
   * @param includeReplacementVariables true if a replacement variable counts as a type variable
   *     that stands for itself
   * @return true if {@code type} contains a type variable that stands for itself
   */
  private static boolean hasFixedTypeVariable(
      ReferenceType type,
      Substitution substitution,
      Substitution completeSubstitution,
      boolean includeReplacementVariables) {
    for (TypeVariable variable : type.getTypeParameters()) {
      // getTypeParameters also returns the type variables in the bounds of each type variable in
      // `type`.  A type variable that occurs only in the bound of an unknown, as E does in
      // Map<U, U> for `U extends List<E>`, does not make `type` stand for a fixed type:  the
      // comparison of the unknown with its bound handles it.
      if (!GenericClassType.mentionsAny(type, Collections.singleton(variable))) {
        continue;
      }
      if (substitution.isReplacementVariable(variable)) {
        // A type variable that the substitution put in the type stands for itself, even if the
        // substitution maps only a capture variable:  for {CAP := E}, List<String> is not known to
        // be List<E>.
        if (includeReplacementVariables) {
          return true;
        }
        continue;
      }
      // A substitution that instantiates no type parameter, such as an empty one, does not say
      // which type parameters are fixed, so it fixes none.
      if (variable instanceof ExplicitTypeVariable
          && substitution.instantiatesTypeParameters()
          && !completeSubstitution.isUnknown(variable)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if the given type is a member class that declares no type parameters, of a
   * parameterized type, such as {@code Outer<String>.Inner}. Such a type is parameterized, but is
   * not an {@link InstantiatedType}.
   *
   * @param type a type
   * @return true if {@code type} is a non-generic member class of a parameterized type
   */
  private static boolean isMemberOfParameterizedType(Type type) {
    return type instanceof NonParameterizedType && type.isParameterized();
  }

  /**
   * Returns true if each type that {@code type} gives to a type variable of {@code boundType} can
   * instantiate that type variable, when the other type variables are instantiated as by {@code
   * subst} and by the other such types.
   *
   * <p>{@link ClassOrInterfaceType#isInstantiationOf(ReferenceType)} checks the bounds of such a
   * type variable without the caller's substitution, so it treats the type variables in those
   * bounds as unknown. For example, for {@code <L, K extends L, V extends Outer<K>.Inner>}, if the
   * substitution maps {@code L} to {@code String}, then {@code Outer<Integer>.Inner} instantiates
   * {@code Outer<K>.Inner}, but {@code Integer} cannot instantiate {@code K}.
   *
   * <p>A type variable that the substitution does not map, or maps to itself (as determined by
   * {@link Substitution#mapsToItself}), stands for an unknown type, so the type that {@code type}
   * gives to it chooses that type. For example, for {@code <L, K extends L, V extends Outer<L,
   * K>.Inner>} and a substitution that maps {@code L} to itself, {@code Outer<String,
   * Integer>.Inner} chooses {@code String} for {@code L}, so {@code Integer} cannot instantiate
   * {@code K}. A mapping of a type variable to a distinct copy of it with other bounds fixes the
   * type variable to that copy, as in {@link Substitution#isUnknown}. The result is false if {@code
   * type} gives a type variable a type other than the one that the substitution maps it to.
   *
   * <p>A type variable that the substitution puts in place of a different type variable (see {@link
   * Substitution#isReplacementVariable}) is fixed: no type is chosen for it, so the result is false
   * if {@code type} gives it any type other than itself. The other type variables are still chosen
   * and checked jointly: for {@code <A, L, K extends L, V extends Outer<A, L, K>.Inner>} and a
   * substitution that maps {@code A} to a type variable {@code T}, {@code Outer<T, String,
   * Integer>.Inner} chooses {@code String} for {@code L}, so {@code Integer} cannot instantiate
   * {@code K}.
   *
   * @param type a type that instantiates {@code boundType}
   * @param boundType a bound type, after substitution, that mentions type variables in its owner
   *     type
   * @param subst a substitution for the other type variables
   * @return true if the type variables of {@code boundType} can be instantiated as {@code type}
   *     instantiates them
   */
  private static boolean ownerBindingsAreWithinBounds(
      ClassOrInterfaceType type, ReferenceType boundType, Substitution subst) {
    Substitution bindings = type.getInstantiatingSubstitution(boundType);
    if (bindings == null) {
      // The caller has found that `type` instantiates `boundType`, but there are no bindings to
      // check against `subst`.  Rather than accept bindings that might violate the bounds, reject
      // the type.
      return false;
    }
    Substitution context = subst;
    for (TypeVariable variable : bindings.keySet()) {
      ReferenceType bindingType = bindings.get(variable);
      if (bindingType == null) {
        continue;
      }
      if (subst.isReplacementVariable(variable)) {
        if (!variable.equals(bindingType)) {
          return false;
        }
        // The binding is the variable itself, which the loop below accepts.
        continue;
      }
      ReferenceType substType = subst.get(variable);
      if (substType == null || subst.mapsToItself(variable)) {
        // The substitution does not determine the type variable, which the binding chooses.
        context = context.withMapping(variable, bindingType);
      } else if (!TypeVariable.areIdentical(substType, bindingType)) {
        return false;
      }
    }
    for (TypeVariable variable : bindings.keySet()) {
      ReferenceType bindingType = bindings.get(variable);
      if (bindingType == null) {
        continue;
      }
      if (bindingType.isVariable()) {
        if (!variable.equals(bindingType)
            && !isWithinGroundUpperBounds((TypeVariable) bindingType, variable, context)) {
          return false;
        }
      } else if (!variable.canBeInstantiatedBy(bindingType, context)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if {@code typeVariable} is a subtype of each type in the upper bound of {@code
   * boundedVariable}, after {@code context} is applied, that has no type variables.
   *
   * <p>A type variable that a type gives to a bounded variable, as {@code Outer<U>.Inner} gives
   * {@code U} to {@code K} in {@code Outer<K>.Inner}, stands for a type that is known only to be
   * within its own bounds, so it is within the upper bound of the bounded variable only if it is a
   * subtype of that bound whatever it is. For example, for {@code K extends L} where the
   * substitution maps {@code L} to {@code String}, {@code U extends Number} is not within the bound
   * of {@code K}. This method does not compare the type variable with a type in the bound that
   * still has type variables after substitution, such as {@code Comparable<U>} for {@code K extends
   * Comparable<K>}: it treats the type variable as within such a type, because {@link
   * ClassOrInterfaceType#isInstantiationOf(ReferenceType)} has already compared the bounds with the
   * type variables in them unknown, and a comparison here could recur through the bounds or reject
   * a type variable that is within them.
   *
   * @param typeVariable a type variable that a type gives to {@code boundedVariable}
   * @param boundedVariable a type variable of a bound type
   * @param context a substitution for the type variables, including {@code boundedVariable}
   * @return true if {@code typeVariable} is a subtype of each type in the upper bound of {@code
   *     boundedVariable} that has no type variables after substitution
   */
  private static boolean isWithinGroundUpperBounds(
      TypeVariable typeVariable, TypeVariable boundedVariable, Substitution context) {
    ParameterBound upperBound = boundedVariable.getUpperTypeBound().substitute(context);
    List<ParameterBound> members =
        upperBound instanceof IntersectionTypeBound
            ? ((IntersectionTypeBound) upperBound).getBounds()
            : Collections.singletonList(upperBound);
    for (ParameterBound member : members) {
      if (member instanceof ReferenceBound) {
        ReferenceType memberType = ((ReferenceBound) member).getBoundType();
        if (!memberType.isGeneric() && !typeVariable.isSubtypeOfOrEqualTo(memberType)) {
          return false;
        }
      }
    }
    return true;
  }
}
