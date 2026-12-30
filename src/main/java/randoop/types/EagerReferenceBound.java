package randoop.types;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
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
   * check returns false, as {@link Subtyping} does for a subtype comparison that depends on itself:
   * a check that only refers back to itself does not establish the relationship, and javac rejects
   * {@code C} as a subtype of {@code G<? super C>}. Returning false also ensures termination.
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
    // Not `argType.isParameterized()`:  a member class with no type parameters of its own, such as
    // Outer<String>.Inner, is parameterized but is not an InstantiatedType, and neither is its
    // capture conversion.  The tests below handle it.
    if (argType instanceof InstantiatedType) {
      if (!(thisBoundType instanceof ClassOrInterfaceType)) {
        return false;
      }
      ReferenceType[] check = {thisBoundType, (ReferenceType) argType};
      if (isLowerBoundCheckInProgress(check)) {
        // This check depends on itself, which does not establish that it holds.
        return false;
      }
      lowerBoundChecksInProgress.add(check);
      try {
        InstantiatedType argClassType = ((InstantiatedType) argType).applyCaptureConversion();
        InstantiatedType boundSuperType =
            capturedMatchingSupertype(
                (ClassOrInterfaceType) thisBoundType, argClassType.getGenericClassType());
        if (boundSuperType == null) {
          return false;
        }
        // isInstantiationOf can bind every type variable in argType, but a type parameter in it
        // stands for itself, as in the member class case below:  List<String> is not a lower bound
        // of List<E>.  A capture variable of argType can still be bound.
        List<TypeVariable> rigid = explicitTypeVariables(argClassType);
        if (!((InstantiatedType) argType).hasWildcardArgument()) {
          // argType has no capture variable.  If matching argType with this bound binds a type
          // parameter of argType, then the unknowns of this bound can still make it argType:
          // for an unknown X, List<X> is a lower bound of List<F> by choosing F for X, and
          // Pair<X, List<?>> is a lower bound of Pair<String, List<?>> by choosing String for X.
          // The same holds for a member class, whose enclosing type is matched together with its
          // type arguments:  Outer<String>.Inner<X> is a lower bound of
          // Outer<String>.Inner<Integer> by choosing Integer for X.
          if (!(boundSuperType.isInstantiationOf(argClassType)
              && bindsOnlyToThemselves(boundSuperType, argClassType, rigid, false))) {
            return unknownsInstantiate(boundSuperType, argClassType, subst);
          }
          return !argType.hasWildcard()
              || Subtyping.isSubtypeOrEqual(
                  thisBoundType,
                  (ReferenceType) argType,
                  subst.withFixed(explicitTypeVariables((ReferenceType) argType)));
        }
        if (boundSuperType.isInstantiationOf(argClassType)) {
          if (!bindsOnlyToThemselves(boundSuperType, argClassType, rigid, true)) {
            return false;
          }
        } else if (!mentionsUnknown(thisBoundType, subst)) {
          return false;
        }
        // Capture conversion moves a type parameter in a wildcard bound of argType into the bound
        // of a capture variable, which matching can bind without binding the type parameter:
        // matching accepts List<Integer> for List<? extends F>.  So also compare by containment.
        // Containment decides alone if matching fails and this bound mentions an unknown, because
        // matching cannot choose a type for the unknown from the bound of a capture variable:
        // matching cannot choose Integer for an unknown X to make List<X> instantiate the capture
        // of List<? super Integer>.  If this bound mentions no unknown, then the failure of
        // matching is final; containment would compare it again, and, for an F-bounded type such
        // as C implements G<G<? super C>>, would not terminate.
        // As above, a type parameter in argType stands for itself, even if the substitution would
        // make it an unknown, as for sibling type parameters F and S and the substitution
        // [F := F, S := String].  A type variable of this bound stands for an unknown if the
        // substitution makes it one, as for X in List<X> and the argument type
        // List<? super Integer>.
        // An unknown in this bound can be chosen to be within a wildcard of either kind:  for an
        // unbounded unknown X, Pair<X, X> is a lower bound of
        // Pair<? super Integer, ? extends Number> by choosing Integer for X.  An unknown that
        // occurs more than once must be chosen once for all of its occurrences:  List<Map<X, X>>
        // is not a lower bound of List<? super Map<String, Integer>>.
        Substitution fixedSubst = subst.withFixed(explicitTypeVariables((ReferenceType) argType));
        if (!mentionsUnknown(thisBoundType, fixedSubst)) {
          return Subtyping.isSubtypeOrEqual(thisBoundType, (ReferenceType) argType, fixedSubst);
        }
        return unknownsCanBeChosen(thisBoundType, (ReferenceType) argType, fixedSubst);
      } finally {
        lowerBoundChecksInProgress.remove(lowerBoundChecksInProgress.size() - 1);
      }
    }
    // argType can be a member class of a parameterized type, such as `Outer<String>.Inner`, which
    // is parameterized but is not an InstantiatedType.
    if (isMemberOfParameterizedType(argType)) {
      if (!(thisBoundType instanceof ClassOrInterfaceType)) {
        return false;
      }
      // Compare the enclosing types by containment, as isSubtypeOfOrEqualTo does not, so that
      // `Outer<Integer>.Inner` is a lower bound for `Outer<? extends Number>.Inner`.  As in the
      // InstantiatedType case above, the type parameters in argType, which the substitution does
      // not apply to, stand for themselves, and a type variable of this bound stands for an
      // unknown if the substitution makes it one:  for sibling type parameters U and S and the
      // substitution [U := U, S := String], Outer<U>.Inner is a lower bound of
      // Outer<? super Integer>.Inner, by choosing Integer for U.
      return Subtyping.isSubtypeOrEqual(
          withDeclaredSupertypes(thisBoundType),
          (ReferenceType) argType,
          subst.withFixed(explicitTypeVariables((ReferenceType) argType)));
    }
    if (thisBoundType.isArray() && argType.isArray()) {
      Type boundElement = ((ArrayType) thisBoundType).getComponentType();
      Type argElement = ((ArrayType) argType).getComponentType();
      if ((boundElement instanceof ClassOrInterfaceType || boundElement.isArray())
          && argElement.isReferenceType()) {
        // Arrays of reference types are covariant, so compare the component types as this method
        // compares other types, so that an unknown in a compound component of this bound can be
        // chosen:  for an unknown T, the bound List<T>[] is a lower bound of List<String>[], as
        // List<T> is a lower bound of List<String>.
        return componentBound(thisBoundType)
            .isLowerBound(argElement, componentSubstitution(thisBoundType, subst));
      }
      // A component type of this bound can be an unknown, as T in the bound T[] when the
      // substitution instantiates a sibling of T.  isSubtypeOfOrEqualTo treats it as itself, but
      // the unknown can be any subtype of its upper bound:  for T extends Number, the bound T[] is
      // a lower bound of Integer[].
      Type boundComponent = thisBoundType;
      Type argComponent = argType;
      while (boundComponent.isArray() && argComponent.isArray()) {
        boundComponent = ((ArrayType) boundComponent).getComponentType();
        argComponent = ((ArrayType) argComponent).getComponentType();
      }
      if (boundComponent instanceof TypeVariable
          && argComponent.isReferenceType()
          && subst.isUnknown((TypeVariable) boundComponent)) {
        return ((TypeVariable) boundComponent).canBeSubtypeOf((ReferenceType) argComponent, subst);
      }
    }
    return thisBoundType.isSubtypeOfOrEqualTo(argType);
  }

  /**
   * Returns the supertype of the capture conversion of {@code type} that instantiates {@code
   * goalType}, with capture conversion applied to it too. As in {@link Subtyping}, {@code type} is
   * captured before its supertype is found: if {@code Nested<T>} extends {@code
   * ArrayList<List<T>>}, then the supertype of {@code Nested<?>} is {@code List<List<CAP>>}, not
   * {@code List<List<?>>}. The supertype is captured because its declaration can have wildcard
   * arguments.
   *
   * <p>A {@link GenericClassType} of the class of {@code goalType}, such as the component type of
   * {@code ArrayType.forClass(List[].class)}, is matched as its declared form, such as {@code
   * List<E>}, whose matching supertype for its own class is itself. For a strict supertype, {@link
   * ClassOrInterfaceType#getMatchingSupertype} already searches the supertypes that the class of a
   * {@link GenericClassType} declares; converting it to its declared form first would resolve the
   * bounds of its type parameters, which can name a class that is absent at run time, as for {@code
   * Job<T extends Missing> extends Parent<String>}. For the class of {@code goalType} itself, the
   * conversion is needed, and if such a bound cannot be read, the result is null. A raw type is a
   * {@link NonParameterizedType}, not a {@link GenericClassType}, so it does not match.
   *
   * @param type a type
   * @param goalType a generic class
   * @return the captured supertype of the captured {@code type} that instantiates {@code goalType},
   *     or null if there is none or a bound cannot be evaluated
   */
  private static @Nullable InstantiatedType capturedMatchingSupertype(
      ClassOrInterfaceType type, GenericClassType goalType) {
    try {
      if (type instanceof GenericClassType && type.runtimeClassIs(goalType.getRuntimeClass())) {
        // This reads the bounds of the type parameters, which can name an absent class.
        type = ((GenericClassType) type).toInstantiatedType();
      }
      InstantiatedType supertype = type.applyCaptureConversion().getMatchingSupertype(goalType);
      return supertype == null ? null : supertype.applyCaptureConversion();
    } catch (TypeNotPresentException | LazyParameterBound.LazyBoundException e) {
      return null;
    }
  }

  /**
   * Returns the given type, or its strict supertype, whose runtime class is the given class and
   * that is not a raw type or a member class of a raw type.
   *
   * <p>The supertypes of a raw type are erased (JLS section 4.8): for raw {@code Sub}, where {@code
   * Sub<U>} extends {@code Outer<String>.Inner}, the superclass is {@code Outer.Inner}, a member
   * class of raw {@code Outer}, which supplies no type arguments. Raw {@code Sub} is assignable to
   * a parameterization of such a type only by unchecked conversion. A raw type can still inherit a
   * parameterized supertype through a class that is not generic, whose supertypes are not erased:
   * raw {@code Child}, where {@code Child<X>} extends {@code Bridge} and {@code Bridge} extends
   * {@code Outer<String>.Inner}, has the supertype {@code Outer<String>.Inner}.
   *
   * @param type a class or interface type
   * @param c a class
   * @return {@code type} or a supertype of it whose runtime class is {@code c} and that is not raw
   *     or a member of a raw type, or null if there is none
   */
  private static @Nullable ClassOrInterfaceType supertypeOfClass(
      ClassOrInterfaceType type, Class<?> c) {
    if (type.runtimeClassIs(c) && !type.isRawOrMemberOfRaw()) {
      return type;
    }
    if (!c.isInterface()) {
      // Only a superclass can be of class c, which is not an interface.  Searching the superclasses
      // reads no interface of a type.  An interface can mention a type that is not on the
      // classpath, so that reading the interface throws TypeNotPresentException.
      for (ClassOrInterfaceType superclass = type.getSuperclass();
          superclass != null;
          superclass = superclass.getSuperclass()) {
        if (superclass.runtimeClassIs(c) && !superclass.isRawOrMemberOfRaw()) {
          return superclass;
        }
      }
      return null;
    }
    for (ClassOrInterfaceType supertype : type.getSupertypesStrict()) {
      if (supertype.runtimeClassIs(c) && !supertype.isRawOrMemberOfRaw()) {
        return supertype;
      }
    }
    return null;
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
    if (getBoundType().isVariable()) {
      // If the substitution replaces this bound, a type variable, by a type variable (a different
      // one, or a distinct copy of it), then that replacement is fixed:  it is not chosen to suit
      // argType.  For example, for `<S, T extends S>` with S := X, where X extends Number, Integer
      // is not known to be a subtype of X.  This is as in TypeVariable.variableBoundAllows.
      // But a type below the lower bound of the replacement, with the substitution applied to that
      // lower bound, is below the replacement, as in TypeVariable.variableBoundAllows:  for the
      // capture CAP of `? super X` and the substitution [T := CAP, X := Integer], Integer is within
      // the bound T.
      ReferenceType replacement = ((TypeVariable) getBoundType()).getSubstitutedType(subst);
      if (replacement != null && replacement.isVariable()) {
        if (!argType.isReferenceType()) {
          return false;
        }
        ReferenceType argReferenceType = (ReferenceType) argType;
        return Subtyping.isSubtypeOrEqual(argReferenceType, replacement, subst)
            || (!argReferenceType.isVariable()
                && TypeVariable.isBelowSubstitutedLowerBound(
                    argReferenceType, (TypeVariable) replacement, subst));
      }
    }
    if (thisBoundType.isVariable()) {
      if (!argType.isReferenceType()) {
        return false;
      }
      ReferenceType argReferenceType = (ReferenceType) argType;
      // This bound is a type variable, which the substitution does not replace:  the case above
      // handles a replacement by a type variable, including a copy of the type variable with other
      // bounds.  The result is also a copy if the substitution does not replace the type variable
      // but changes its bounds.  Mapping the type variable to itself makes it an unknown if it is a
      // type parameter of a declaration that the substitution instantiates, such as a sibling of
      // the type parameter whose bound this is.  A substitution that instantiates no type
      // parameter, such as an empty one or one that maps only a capture variable, does not say
      // which type variables are fixed, so the type variable is an unknown then too.  But under an
      // empty substitution, which instantiates nothing, a capture variable stands for one type:
      // the capture of `? super Number` is not known to be a supertype of String.
      TypeVariable thisBoundAsVariable = (TypeVariable) thisBoundType;
      if (subst.isFixed(thisBoundAsVariable)) {
        // The substitution replaces a type variable by `thisBoundAsVariable`, as when it maps K to
        // a type parameter T of another declaration.  No type is chosen for T:  argType must be a
        // subtype of T as it is.  This is as in TypeVariable.variableBoundAllows.
        return Subtyping.isSubtypeOrEqual(
            argReferenceType,
            subst.getReplacement(this.getBoundType(), thisBoundAsVariable),
            subst);
      }
      Substitution completeSubstitution = subst.extendWithIdentity(getTypeParameters());
      if (!((!subst.instantiatesTypeParameters()
              && !(subst.isEmpty() && thisBoundAsVariable instanceof CaptureTypeVariable))
          || completeSubstitution.isUnknown(thisBoundAsVariable))) {
        // `thisBoundAsVariable` stands for itself, such as a type parameter of an enclosing class.
        return Subtyping.isSubtypeOrEqual(argReferenceType, thisBoundType, completeSubstitution);
      }
      if (!argType.isVariable()) {
        // `thisBoundAsVariable` can be argType itself or one of its supertypes, as in
        // LazyReferenceBound.isUpperBound.  Checking argType against the upper bound of
        // `thisBoundAsVariable` instead would leave `thisBoundAsVariable` unknown within that
        // bound:  for `T extends Comparable<? super T>`, it would accept Comparable<String>,
        // which no choice of T is a supertype of.  The bounds of `thisBoundAsVariable` are
        // checked with the mappings of `subst`, because they can mention other type variables
        // that `subst` instantiates.
        return thisBoundAsVariable.canBeSupertypeOf(argReferenceType, subst);
      }
      if (!(thisBoundAsVariable instanceof ExplicitTypeVariable)) {
        // A capture variable stands for a particular type, which need not be its upper bound:  the
        // capture of `? super String` can be String.  So a type variable is within this bound only
        // if it is a subtype of the capture variable, as through its lower bound.
        return Subtyping.isSubtypeOrEqual(argReferenceType, thisBoundAsVariable, subst);
      }
      // `argType` is a type variable, so it is not tried as a choice for `thisBoundAsVariable`.
      // `argType` is within this bound if it is within the upper bound of `thisBoundAsVariable`,
      // which `thisBoundAsVariable` can be.
      return thisBoundAsVariable.getUpperTypeBound().isUpperBound(argType, subst);
    }
    // Not `thisBoundType.isParameterized()`:  a member class with no type parameters of its own,
    // such as Outer<String>.Inner, is parameterized but is not an InstantiatedType.  The tests
    // below handle it.
    if (thisBoundType instanceof InstantiatedType) {
      if (argType.isVariable()) {
        // A type variable is within this bound if its upper bound is, as for U extends
        // Comparable<String> and the bound Comparable<String>, or as for T extends Comparable<T>
        // and the bound Comparable<X>, where the substitution maps X to T.  Then T can instantiate
        // X.  A type variable whose upper bound is not such a subtype, such as an unbounded one, is
        // not within this bound.  But a type variable of this bound that the substitution neither
        // maps nor fixes can be bound by the comparison of each type in the upper bound below, as
        // for a type that is not a type variable:  with no substitution, U extends List<String> is
        // within the bound List<E>, as List<String> is.  Subtyping.isSubtypeOrEqual would treat E
        // as standing for itself.  That is correct if E is a type parameter of a class that
        // encloses the declaration whose type parameters the substitution instantiates, as for
        // `class Outer<E>` and its method `<T extends List<E>> void m()` with the substitution
        // [T := U]; see Substitution#canBeUnknown.
        if (!hasUnmappedVariable(thisBoundType, subst)
            && !Subtyping.isSubtypeOrEqual((ReferenceType) argType, thisBoundType, subst)) {
          return false;
        }
        // Subtyping.isSubtypeOrEqual does not require two occurrences of an unknown to stand for
        // the same type:  for an unknown X, it finds U extends Map<String, Integer> within the
        // bound Map<X, X>.  The type variable can be any type in its upper bound, so compare each
        // type in the upper bound as this method compares other types, which binds each unknown
        // once.  A type in the upper bound can be another type variable, as for U extends V where
        // V extends Map<String, Integer>, which this method compares in the same way.  The type
        // variable is within this bound if some type in its upper bound is.  The upper bound is
        // resolved, so that a lazy bound such as Map<String, List<U>> for U is compared too.
        ParameterBound argUpperBound = ((TypeVariable) argType).getResolvedUpperTypeBound();
        // A member of an intersection can itself be an intersection, as in the upper bound
        // (Base & Serializable) & Cloneable of a capture variable.  Each member within it is
        // compared separately, rather than being assumed to be within this bound.
        List<ParameterBound> members = new ArrayList<>();
        addIntersectionMembers(argUpperBound, members);
        for (ParameterBound member : members) {
          ReferenceType memberType = ReferenceBound.asReferenceType(member);
          if (memberType == null
              || !(memberType instanceof ClassOrInterfaceType || memberType.isVariable())) {
            // This type cannot be compared, so assume that it is the one within this bound.
            return true;
          }
          if (isUpperBound(memberType, subst)) {
            return true;
          }
        }
        return false;
      }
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
        InstantiatedType boundClassType =
            ((InstantiatedType) thisBoundType).applyCaptureConversion();
        InstantiatedType argSuperType =
            capturedMatchingSupertype(
                (ClassOrInterfaceType) argType, boundClassType.getGenericClassType());
        if (argSuperType == null) {
          return false;
        }
        // isInstantiationOf compares enclosing types too:  for the bound
        // Outer<String>.Inner<Integer>, Outer<Number>.Inner<Integer> is not within the bound.
        if (!argSuperType.isInstantiationOf(boundClassType)) {
          return false;
        }
        // isInstantiationOf can bind every type variable in this bound, but a type variable that
        // the substitution fixes stands for itself:  for the substitution [T := U, U := String],
        // the bound List<T> is List<U>, and List<Integer> is not within it.  As for a type variable
        // bound above, a type parameter in the bound that is not an unknown, such as a type
        // parameter of an enclosing class, stands for itself too (see fixedVariables):  for
        // `<T extends List<E>>` declared in `Outer<E>`, List<String> is not known to be a List<E>.
        // Likewise, a capture variable that the substitution put in the bound stands for itself:
        // for `<K, V extends List<K>>` with K mapped to the capture of `? super Number`,
        // List<Number> is not known to be List<CAP>.  Capture variables that capture conversion
        // creates from wildcards in the bound are not in the substitution, so they are still
        // matched against the argument's type arguments.  For a bound with a wildcard, the match
        // can fail because the wildcard is contained rather than matched, and the containment
        // check below decides.  For a bound with no wildcard, a failed match means
        // that the bindings together violate a bound, and no check below would catch that:  for
        // <F, Y extends F, T> and the substitution [T := F], the bound Pair<T, Y> is Pair<F, Y>,
        // and Pair<String, Integer> is not within it.
        if (!bindsOnlyToThemselves(
            argSuperType,
            boundClassType,
            fixedVariables(boundClassType, subst),
            thisBoundType.hasWildcard())) {
          return false;
        }
        // Capture conversion replaces a wildcard by a capture variable, which isInstantiationOf
        // binds to any type, so a fixed type variable in the bound of a wildcard is checked by
        // containment:  for the substitution [T := F], the bound List<? extends T> is
        // List<? extends F>, and List<Integer> is not within it.  A bound with no wildcard needs
        // no such check, and the check would treat a type variable that the substitution does not
        // map as standing for itself, though matching binds it:  for the substitution [T := F],
        // Pair<F, String> is within the bound Pair<T, X>.  The containment check maps each type
        // variable in the bound that the substitution does not map to itself, as fixedVariables
        // does, so that a type parameter that can be chosen is an unknown rather than standing for
        // itself:  for `<S, U, V extends Map<E, ? extends U>>` declared in `Host<E>`, with
        // [S := String], Map<E, Integer> is within the bound of V by choosing Integer for U.  The
        // fixed type variables, such as E, still stand for themselves.
        return !thisBoundType.hasWildcard()
            || fixedVariables(thisBoundType, subst).isEmpty()
            || Subtyping.isSubtypeOrEqual(
                (ReferenceType) argType,
                thisBoundType,
                subst.extendWithIdentity(thisBoundType.getTypeParameters()));
      } finally {
        upperBoundChecksInProgress.remove(check);
      }
    }
    // thisBoundType can be a member class of a parameterized type, such as `Outer<String>.Inner`,
    // which is parameterized but is not an InstantiatedType.
    if (isMemberOfParameterizedType(thisBoundType) && argType.isReferenceType()) {
      ReferenceType argReferenceType = withDeclaredSupertypes((ReferenceType) argType);
      if (!thisBoundType.getTypeParameters().isEmpty()
          && argReferenceType instanceof ClassOrInterfaceType) {
        // A type variable that remains in this bound stands for an unknown, as in the
        // InstantiatedType case above, unless it is fixed (see fixedVariables), as by the
        // substitution or as a type parameter of an enclosing class:  for the bound
        // Outer<X>.Inner, Outer<String>.Inner is within the bound.  So the supertype of argType is
        // matched with this bound, and the match must map each fixed type variable to itself.  A
        // type variable in the owner type of this bound that the substitution does not map can be
        // an unknown, such as a sibling of the type parameter whose bound this is, so containment
        // below compares with the substitution extended to map each type variable of this bound.
        // Matching binds each unknown once, so for the bound
        // Outer<X, X>.Inner, Outer<String, Integer>.Inner is not within the bound.
        // If matching fails, compare by containment, with each type variable that is not an
        // unknown standing for itself, because matching requires a wildcard in the owner type of
        // this bound to equal the argument's, which capture conversion has replaced:  for the bound
        // Outer<X, ?>.Inner, Outer<X, ?>.Inner is within the bound.  Containment does not require
        // two occurrences of an unknown to stand for the same type, so it is used only for a bound
        // that has a wildcard.
        // The search for a supertype of argType skips a raw type and a member class of a raw type,
        // whose supertypes are erased (JLS section 4.8); see supertypeOfClass.  If it finds none,
        // as for raw Sub, where Sub<U> extends Outer<String>.Inner, then Subtyping decides.
        // Checking the bindings checks the bounds of the type variables in the owner type, which
        // can mention this bound type and so repeat this check.
        UpperBoundCheck check = new UpperBoundCheck(thisBoundType, argType);
        if (!upperBoundChecksInProgress.add(check)) {
          // This check depends on itself, so assume it holds. Any other condition still holds or
          // fails on its own.
          return true;
        }
        try {
          Substitution completeSubstitution =
              subst.extendWithIdentity(thisBoundType.getTypeParameters());
          ClassOrInterfaceType argSuperType =
              supertypeOfClass(
                  ((ClassOrInterfaceType) argReferenceType).applyCaptureConversion(),
                  thisBoundType.getRuntimeClass());
          if (argSuperType == null) {
            return Subtyping.isSubtypeOrEqual(
                argReferenceType, thisBoundType, completeSubstitution);
          }
          Substitution match = argSuperType.getInstantiatingSubstitution(thisBoundType);
          if (match == null) {
            // Containment chooses each occurrence of an unknown separately, but an unknown that
            // occurs more than once must be chosen once:  for the bound Outer<X, X, ?>.Inner,
            // Outer<String, Integer, Object>.Inner is not within the bound.
            return thisBoundType.hasWildcard()
                && repeatedUnknownsCanBeChosenAbove(
                    argReferenceType, thisBoundType, completeSubstitution);
          }
          for (TypeVariable variable : fixedVariables(thisBoundType, subst)) {
            ReferenceType matched = match.get(variable);
            if (matched != null && !matched.equals(variable)) {
              return false;
            }
          }
          // The bounds are checked with the bindings that the check above validated.
          return ownerBindingsAreWithinBounds(match, subst);
        } finally {
          upperBoundChecksInProgress.remove(check);
        }
      }
      // Compare the enclosing types by containment, as isSubtypeOfOrEqualTo does not, so that
      // `Outer<Integer>.Inner` is within the upper bound `Outer<? extends Number>.Inner`.
      return Subtyping.isSubtypeOrEqual(argReferenceType, thisBoundType, subst);
    }
    if (thisBoundType.isArray() && argType.isArray()) {
      Type boundComponent = ((ArrayType) thisBoundType).getComponentType();
      Type argComponent = ((ArrayType) argType).getComponentType();
      if (argComponent.equals(JavaTypes.NULL_TYPE) && boundComponent.isReferenceType()) {
        // Arrays of reference types are covariant, and the null type is a subtype of every
        // reference type, so NullType[], which a substitution can produce from T[], is within
        // every bound whose component type is a reference type, such as List<String>[].
        return true;
      }
      if ((boundComponent instanceof ClassOrInterfaceType || boundComponent.isArray())
          && argComponent.isReferenceType()) {
        // Compare the component types as this method compares other types, so that a type
        // variable in a component of this bound is an unknown unless the substitution fixes it:
        // if the substitution maps T to E, the type parameter of List, then List<String>[] is not
        // within the bound List<T>[], as List<String> is not within the bound List<T>.  The
        // comparison of an array component compares its component in turn, so List<String>[][] is
        // not within the bound List<T>[][].  The substitution can also supply the array type, as
        // for the bound T and the substitution [T := List<E>[]], which fixes E:  List<String>[] is
        // not within that bound either.
        return componentBound(thisBoundType)
            .isUpperBound(argComponent, componentSubstitution(thisBoundType, subst));
      }
      // A component type of this bound can be an unknown, as T in the bound T[] when the
      // substitution instantiates a sibling of T.  isSubtypeOfOrEqualTo treats it as itself.
      return argType.isSubtypeOfOrEqualTo(thisBoundType)
          || Subtyping.isSubtypeOrEqual((ReferenceType) argType, thisBoundType, subst);
    }
    return argType.isSubtypeOfOrEqualTo(thisBoundType);
  }

  /**
   * Returns true if choosing types for the unknowns in {@code pattern} makes it {@code type}: that
   * is, if the substitution that makes {@code type} an instantiation of {@code pattern} maps each
   * type variable of {@code pattern} that {@code subst} does not make an unknown to itself, and
   * maps each unknown to a type within the bound of that unknown. For example, for an unknown
   * {@code T extends Comparable<T>}, {@code List<String>} is {@code List<T>} with {@code String}
   * for {@code T}, but {@code List<Object>} is not, because {@code Object} is not within the bound
   * of {@code T}.
   *
   * @param pattern a type that can contain unknowns
   * @param type a type to match with {@code pattern}
   * @param subst a substitution, which determines the unknowns
   * @return true if some choice of types for the unknowns in {@code pattern} makes it {@code type}
   */
  private static boolean unknownsInstantiate(
      InstantiatedType pattern, InstantiatedType type, Substitution subst) {
    if (!pattern.isGeneric()) {
      return false;
    }
    Substitution match = type.getInstantiatingSubstitution(pattern);
    // Matching skips an occurrence of a type variable that already equals the corresponding part
    // of `type`, so the match can make `pattern` differ from `type`:  matching Pair<X, X> with
    // Pair<X, String> binds X to String, which makes Pair<X, X> Pair<String, String>.
    if (match == null || !pattern.substitute(match).equals(type)) {
      return false;
    }
    // Each bound is checked with all of the bindings of the match, so that a type variable in it
    // that the match binds stands for its binding:  for unknowns X and Y extends X, Map<X, Y> is
    // not Map<String, Integer>, because Integer is not a subtype of String.  A type variable that
    // the match does not bind keeps its meaning under `subst`.
    Substitution context = subst;
    for (TypeVariable variable : pattern.getTypeParameters()) {
      ReferenceType matched = match.get(variable);
      if (matched == null || matched.equals(variable)) {
        continue;
      }
      if (!subst.isUnknown(variable)) {
        return false;
      }
      context = context.withMapping(variable, matched);
    }
    for (TypeVariable variable : pattern.getTypeParameters()) {
      ReferenceType matched = match.get(variable);
      if (matched != null
          && !matched.equals(variable)
          && !Subtyping.satisfiesBound(matched, variable, context)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if the given type mentions a type variable that stands for an unknown type, as
   * determined by {@link Substitution#isUnknown(ReferenceType)}.
   *
   * @param type a type
   * @param subst a substitution, which determines the unknowns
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
   * The largest number of choices of types for the repeated unknowns that {@link
   * #unknownsCanBeChosen} tries.
   */
  private static final int MAX_CHOICES = 1000;

  /**
   * Returns true if the unknowns in {@code lowerType} can be chosen so that it is a subtype of, or
   * equal to, {@code type}. Each unknown that occurs more than once in {@code lowerType} is chosen
   * once for all of its occurrences, from the types in {@code type} and their supertypes and the
   * types in its upper bound (see {@link #candidateChoices}): for an unknown {@code X}, {@code
   * List<Map<X, X>>} is a subtype of {@code List<? super Map<String, String>>}, by choosing {@code
   * String} for {@code X}, but not of {@code List<? super Map<String, Integer>>}. So is each
   * unknown that occurs in {@code lowerType} and whose upper bound mentions another unknown that
   * occurs in {@code lowerType}, and each unknown that occurs in {@code lowerType} and in the upper
   * bound of such an unknown, so that the bound is checked with the type chosen for it. A choice
   * for one of these unknowns that fails with the other unknowns chosen separately for each
   * occurrence is discarded first. If too many combinations of the remaining choices remain, then
   * the result is true, because each remaining choice is consistent with {@code type} on its own.
   *
   * @param lowerType the possible subtype, which contains unknowns
   * @param type the possible supertype
   * @param subst a substitution, which determines the unknowns
   * @return true if the unknowns in {@code lowerType} can be chosen to make it a subtype of {@code
   *     type}
   */
  @SuppressWarnings("PMD.ForLoopCanBeForeach") // the loop body adds to the list
  private static boolean unknownsCanBeChosen(
      ReferenceType lowerType, ReferenceType type, Substitution subst) {
    // Each occurrence of an unknown, chosen separately, must be within `type`.
    if (!Subtyping.canBeSubtypeOrEqual(lowerType, type, subst)) {
      return false;
    }
    // The unknowns that occur in lowerType.
    List<TypeVariable> occurring = new ArrayList<>();
    for (TypeVariable variable : lowerType.getTypeParameters()) {
      if (subst.isUnknown(variable) && countOccurrences(lowerType, variable) > 0) {
        occurring.add(variable);
      }
    }
    // An unknown is chosen once for all of its occurrences if it occurs more than once, or if its
    // upper bound mentions another unknown that occurs, so that the bound is checked with the type
    // chosen for that unknown:  for unknowns X and Y extends X, Pair<X, Y> is not a subtype of
    // Pair<? extends String, ? super Integer>, though each occurrence, chosen separately, is
    // within its type argument.
    List<TypeVariable> repeated = new ArrayList<>();
    for (TypeVariable variable : occurring) {
      if (countOccurrences(lowerType, variable) > 1
          || mentionsOtherOf(
              variable.getUpperTypeBound().getTypeParameters(), variable, occurring)) {
        repeated.add(variable);
      }
    }
    if (repeated.isEmpty()) {
      return true;
    }
    // An unknown in the bound of a chosen unknown must be chosen together with it, so that the
    // bound is checked with the type that the comparison uses for that unknown:  for unknowns
    // X extends Y and Y, List<P<X, X, Y>> is not a subtype of
    // List<? super P<Integer, Integer, String>>, because X must be Integer and Y must be String.
    // This cannot be a foreach loop, because the body adds elements to `repeated`.
    for (int i = 0; i < repeated.size(); i++) {
      for (TypeVariable variable : repeated.get(i).getUpperTypeBound().getTypeParameters()) {
        if (!repeated.contains(variable)
            && subst.isUnknown(variable)
            && countOccurrences(lowerType, variable) > 0) {
          repeated.add(variable);
        }
      }
    }
    List<ReferenceType> candidates = candidateChoices(type, repeated, subst);
    // Before trying combinations, discard each choice for an unknown that fails even when the other
    // unknowns are chosen separately for each occurrence:  for List<Eight<X, X, ...>> and
    // List<? super Eight<String, Integer, ...>>, no choice for X remains.  Such a choice is part of
    // no valid combination.
    List<List<ReferenceType>> choices = new ArrayList<>(repeated.size());
    double combinations = 1;
    for (TypeVariable variable : repeated) {
      List<ReferenceType> viable = new ArrayList<>();
      for (ReferenceType candidate : candidates) {
        ReferenceType partlyChosen = lowerType.substitute(new Substitution(variable, candidate));
        if (Subtyping.canBeSubtypeOrEqual(partlyChosen, type, subst)) {
          viable.add(candidate);
        }
      }
      if (viable.isEmpty()) {
        return false;
      }
      choices.add(viable);
      combinations *= viable.size();
    }
    if (combinations > MAX_CHOICES) {
      // Too many combinations remain to try them all.  Each remaining choice is consistent with
      // `type` on its own, so assume that some combination is too, rather than reject a type that
      // might be valid.
      return true;
    }
    // indices[i] is the index in choices.get(i) of the choice for repeated.get(i).
    int[] indices = new int[repeated.size()];
    while (true) {
      List<ReferenceType> chosen = new ArrayList<>(indices.length);
      for (int i = 0; i < indices.length; i++) {
        chosen.add(choices.get(i).get(indices[i]));
      }
      if (isValidChoice(lowerType, type, repeated, chosen, subst)) {
        return true;
      }
      int i = 0;
      while (i < indices.length && ++indices[i] == choices.get(i).size()) {
        indices[i] = 0;
        i++;
      }
      if (i == indices.length) {
        return false;
      }
    }
  }

  /**
   * Returns true if {@code type} is a subtype of, or equal to, {@code upperType} by containment,
   * with each unknown that occurs more than once in {@code upperType} chosen once for all of its
   * occurrences, from the types that {@link #candidateChoices} returns for {@code type}. For an
   * unknown {@code X}, {@code Outer<String, String, Object>.Inner} is a subtype of {@code Outer<X,
   * X, ?>.Inner}, by choosing {@code String} for {@code X}, but {@code Outer<String, Integer,
   * Object>.Inner} is not. A choice for one unknown that fails with the other unknowns chosen
   * separately for each occurrence is discarded first; if no choice for some unknown remains, the
   * result is false. If too many combinations of the remaining choices remain, then the occurrences
   * are chosen separately, as by {@link Subtyping#isSubtypeOrEqual}.
   *
   * @param type the possible subtype
   * @param upperType the possible supertype, which contains unknowns
   * @param subst a substitution, which determines the unknowns
   * @return true if the unknowns in {@code upperType} can be chosen to make {@code type} a subtype
   *     of it
   */
  private static boolean repeatedUnknownsCanBeChosenAbove(
      ReferenceType type, ReferenceType upperType, Substitution subst) {
    // Each occurrence of an unknown, chosen separately, must be above `type`.
    if (!Subtyping.isSubtypeOrEqual(type, upperType, subst)) {
      return false;
    }
    List<TypeVariable> repeated = new ArrayList<>();
    for (TypeVariable variable : upperType.getTypeParameters()) {
      if (subst.isUnknown(variable) && countOccurrences(upperType, variable) > 1) {
        repeated.add(variable);
      }
    }
    if (repeated.isEmpty()) {
      return true;
    }
    List<ReferenceType> candidates = candidateChoices(type, repeated, subst);
    // As in unknownsCanBeChosen, before trying combinations, discard each choice for an unknown
    // that fails even when the other unknowns are chosen separately for each occurrence:  for
    // Outer<X, X, Y, Y, ...>.Inner and Outer<String, Integer, String, String, ...>.Inner, no choice
    // for X remains, however many candidates there are.  Such a choice is part of no valid
    // combination.
    List<List<ReferenceType>> choices = new ArrayList<>(repeated.size());
    double combinations = 1;
    for (TypeVariable variable : repeated) {
      List<ReferenceType> viable = new ArrayList<>();
      for (ReferenceType candidate : candidates) {
        ReferenceType partlyChosen = upperType.substitute(new Substitution(variable, candidate));
        if (Subtyping.isSubtypeOrEqual(type, partlyChosen, subst)) {
          viable.add(candidate);
        }
      }
      if (viable.isEmpty()) {
        return false;
      }
      choices.add(viable);
      combinations *= viable.size();
    }
    if (combinations > MAX_CHOICES) {
      // Too many combinations remain to try them all.  This is not a confirmed choice, but each
      // remaining choice is consistent with `type` on its own, so, as documented, the occurrences
      // are chosen separately, rather than rejecting a type that might be valid.
      return true;
    }
    // indices[i] is the index in choices.get(i) of the choice for repeated.get(i).
    int[] indices = new int[repeated.size()];
    while (true) {
      List<ReferenceType> chosen = new ArrayList<>(indices.length);
      for (int i = 0; i < indices.length; i++) {
        chosen.add(choices.get(i).get(indices[i]));
      }
      Substitution context = subst;
      for (int i = 0; i < repeated.size(); i++) {
        context = context.withMapping(repeated.get(i), chosen.get(i));
      }
      boolean withinBounds = true;
      for (int i = 0; i < repeated.size() && withinBounds; i++) {
        withinBounds = Subtyping.satisfiesBound(chosen.get(i), repeated.get(i), context);
      }
      if (withinBounds
          && Subtyping.isSubtypeOrEqual(
              type, upperType.substitute(new Substitution(repeated, chosen)), subst)) {
        return true;
      }
      int i = 0;
      while (i < indices.length && ++indices[i] == choices.get(i).size()) {
        indices[i] = 0;
        i++;
      }
      if (i == indices.length) {
        return false;
      }
    }
  }

  /**
   * Returns true if {@code variables} contains an element of {@code candidates} other than {@code
   * variable}.
   *
   * @param variables type variables, such as those in the bound of {@code variable}
   * @param variable a type variable
   * @param candidates type variables
   * @return true if some element of {@code candidates} other than {@code variable} is in {@code
   *     variables}
   */
  private static boolean mentionsOtherOf(
      List<TypeVariable> variables, TypeVariable variable, List<TypeVariable> candidates) {
    for (TypeVariable candidate : candidates) {
      if (!candidate.equals(variable) && variables.contains(candidate)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if choosing the given types for the given unknowns satisfies their bounds and
   * makes {@code lowerType} a subtype of, or equal to, {@code type}, for some choice of its other
   * unknowns.
   *
   * @param lowerType the possible subtype, which contains unknowns
   * @param type the possible supertype
   * @param unknowns unknowns in {@code lowerType}
   * @param chosen the types chosen for {@code unknowns}, in the same order
   * @param subst a substitution, which determines the unknowns
   * @return true if the choice makes {@code lowerType} a subtype of {@code type}
   */
  private static boolean isValidChoice(
      ReferenceType lowerType,
      ReferenceType type,
      List<TypeVariable> unknowns,
      List<ReferenceType> chosen,
      Substitution subst) {
    Substitution context = subst;
    for (int i = 0; i < unknowns.size(); i++) {
      context = context.withMapping(unknowns.get(i), chosen.get(i));
    }
    for (int i = 0; i < unknowns.size(); i++) {
      if (!Subtyping.satisfiesBound(chosen.get(i), unknowns.get(i), context)) {
        return false;
      }
    }
    ReferenceType chosenLowerType = lowerType.substitute(new Substitution(unknowns, chosen));
    return Subtyping.canBeSubtypeOrEqual(chosenLowerType, type, subst);
  }

  /**
   * Returns the types that {@link #unknownsCanBeChosen} tries as choices for an unknown: the
   * reference types in {@code type}, including {@code type} itself and the bounds of wildcards,
   * their supertypes, and {@code Object}; and the types in the upper bound of each of the given
   * unknowns, with the substitution applied, that have no type variables. The latter can be choices
   * when {@code type} does not constrain the unknown: for an unknown {@code X extends Number},
   * {@code Pair<X, X>} is a subtype of {@code Pair<?, ?>} by choosing {@code Number} for {@code X}.
   *
   * @param type a type
   * @param unknowns the unknowns for which choices are made
   * @param subst a substitution, which determines the unknowns
   * @return the types to try as choices for an unknown
   */
  private static List<ReferenceType> candidateChoices(
      ReferenceType type, List<TypeVariable> unknowns, Substitution subst) {
    Set<ReferenceType> result = new LinkedHashSet<>();
    addCandidateChoices(type, result);
    for (TypeVariable unknown : unknowns) {
      for (ParameterBound member : unknown.getUpperTypeBound().getMembers()) {
        ReferenceType memberType = ReferenceBound.asReferenceType(member.substitute(subst));
        if (memberType != null && !memberType.isGeneric()) {
          result.add(memberType);
        }
      }
    }
    result.add(JavaTypes.OBJECT_TYPE);
    return new ArrayList<>(result);
  }

  /**
   * Adds to {@code result} the reference types in {@code type}, including {@code type} itself and
   * the bounds of wildcards, and their supertypes. The supertypes of an array type include {@code
   * Cloneable} and {@code Serializable}, which can be the only choice within the bound of an
   * unknown that is a supertype of two unrelated array types.
   *
   * @param type a type
   * @param result the set to which to add the types
   */
  private static void addCandidateChoices(Type type, Set<ReferenceType> result) {
    if (!(type instanceof ReferenceType) || !result.add((ReferenceType) type)) {
      return;
    }
    if (type instanceof ArrayType) {
      result.add(JavaTypes.CLONEABLE_TYPE);
      result.add(JavaTypes.SERIALIZABLE_TYPE);
      // Arrays are covariant, so for a reference component type C, the supertypes include S[] for
      // each supertype S of C, such as Object[] for Integer[] and Long[]; a primitive array has no
      // such supertypes.  Object[] can be the only choice within the bound of an unknown that is a
      // supertype of two unrelated array types and a subtype of Cloneable and Serializable.
      try {
        result.addAll(TypeVariable.strictSupertypes((ReferenceType) type));
      } catch (TypeNotPresentException | LazyParameterBound.LazyBoundException e) {
        // A supertype mentions a class that is absent at run time, or a bound that cannot be
        // evaluated.  Try the other choices.
      }
      addCandidateChoices(((ArrayType) type).getComponentType(), result);
      return;
    }
    if (!(type instanceof ClassOrInterfaceType)) {
      return;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    for (TypeArgument argument : classType.getTypeArguments()) {
      if (argument instanceof ReferenceArgument) {
        addCandidateChoices(((ReferenceArgument) argument).getReferenceType(), result);
      } else if (argument instanceof WildcardArgument) {
        ReferenceType boundType =
            ReferenceBound.asReferenceType(((WildcardArgument) argument).getTypeBound());
        if (boundType != null) {
          addCandidateChoices(boundType, result);
        }
      }
    }
    if (classType.isMemberClass()) {
      addCandidateChoices(classType.enclosingType, result);
    }
    try {
      result.addAll(classType.getSupertypesStrict());
    } catch (TypeNotPresentException | LazyParameterBound.LazyBoundException e) {
      // A supertype mentions a class that is absent at run time, or a bound that cannot be
      // evaluated.  Try the other choices.
    }
  }

  /**
   * Adds to {@code result} the members of the given bound: the bound itself if it is not an
   * intersection, and otherwise the members of each of its members, so that no element of {@code
   * result} is an intersection.
   *
   * @param bound a bound
   * @param result the list to which to add the members of {@code bound}
   */
  private static void addIntersectionMembers(ParameterBound bound, List<ParameterBound> result) {
    if (bound instanceof IntersectionTypeBound) {
      for (ParameterBound member : ((IntersectionTypeBound) bound).getBounds()) {
        addIntersectionMembers(member, result);
      }
    } else {
      result.add(bound);
    }
  }

  /**
   * Returns true if some type variable that stands for an unknown type, as determined by {@link
   * Substitution#isUnknown(ReferenceType)}, occurs more than once in the given type, not counting
   * occurrences in the bounds of type variables.
   *
   * @param type a type
   * @param subst a substitution, which determines the unknowns
   * @return true if an unknown occurs more than once in {@code type}
   */
  /*package*/ static boolean hasRepeatedUnknown(ReferenceType type, Substitution subst) {
    for (TypeVariable variable : type.getTypeParameters()) {
      if (subst.isUnknown(variable) && countOccurrences(type, variable) > 1) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the number of occurrences of {@code variable} in {@code type}, not counting those in
   * the bounds of type variables.
   *
   * @param type a type
   * @param variable a type variable
   * @return the number of occurrences of {@code variable} in {@code type}
   */
  private static int countOccurrences(Type type, TypeVariable variable) {
    if (type instanceof TypeVariable) {
      return type.equals(variable) ? 1 : 0;
    }
    if (type instanceof ArrayType) {
      return countOccurrences(((ArrayType) type).getComponentType(), variable);
    }
    if (!(type instanceof ClassOrInterfaceType)) {
      return 0;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    int count = 0;
    for (TypeArgument argument : classType.getTypeArguments()) {
      if (argument instanceof ReferenceArgument) {
        count += countOccurrences(((ReferenceArgument) argument).getReferenceType(), variable);
      } else if (argument instanceof WildcardArgument) {
        ReferenceType boundType =
            ReferenceBound.asReferenceType(((WildcardArgument) argument).getTypeBound());
        if (boundType != null) {
          count += countOccurrences(boundType, variable);
        } else if (argument.getTypeParameters().contains(variable)) {
          count++;
        }
      }
    }
    if (classType.isMemberClass()) {
      count += countOccurrences(classType.enclosingType, variable);
    }
    return count;
  }

  /**
   * Returns a bound whose type is the component type of the array type of this bound, after
   * substitution. If the type of this bound is itself an array type, then the result's type is the
   * component type before substitution, so that comparing the result with a substitution applies
   * the substitution once. Otherwise, the substitution supplied the array type, as for the bound
   * {@code T} and the substitution {@code [T := List<E>[]]}, and the result's type is the component
   * type after substitution; see {@link #componentSubstitution}.
   *
   * @param thisBoundType the type of this bound after substitution, an array type
   * @return a bound whose type is the component type of {@code thisBoundType}, possibly before
   *     substitution
   */
  private EagerReferenceBound componentBound(ReferenceType thisBoundType) {
    ReferenceType boundType = getBoundType().isArray() ? getBoundType() : thisBoundType;
    return new EagerReferenceBound((ReferenceType) ((ArrayType) boundType).getComponentType());
  }

  /**
   * Returns the substitution with which to compare the result of {@link
   * #componentBound(ReferenceType)}. If the type of this bound is an array type, it is {@code
   * subst}. Otherwise, the substitution has already been applied to the component type, so the
   * result maps to itself each type variable that {@code subst} maps and that occurs in the
   * component type, other than in the bounds of a type variable; see {@link
   * Substitution#withIdentityFor}. For the substitution {@code [T := List<U>[], U := String]}, the
   * component type is {@code List<U>}, not {@code List<String>}.
   *
   * @param thisBoundType the type of this bound after substitution, an array type
   * @param subst the substitution that was applied to the type of this bound
   * @return the substitution with which to compare the component bound
   */
  private Substitution componentSubstitution(ReferenceType thisBoundType, Substitution subst) {
    if (getBoundType().isArray()) {
      return subst;
    }
    ReferenceType componentType = (ReferenceType) ((ArrayType) thisBoundType).getComponentType();
    return subst.withIdentityFor(ReferenceBound.occurringMappedVariables(componentType, subst));
  }

  /**
   * Returns the type parameters (not capture variables) in the given type.
   *
   * @param type a type
   * @return the type variables in {@code type} that are {@link ExplicitTypeVariable}s
   */
  private static List<TypeVariable> explicitTypeVariables(ReferenceType type) {
    List<TypeVariable> result = new ArrayList<>();
    for (TypeVariable variable : type.getTypeParameters()) {
      if (variable instanceof ExplicitTypeVariable) {
        result.add(variable);
      }
    }
    return result;
  }

  /**
   * Returns true if the given type mentions a type parameter (not a capture variable) that the
   * given substitution neither maps nor fixes (see {@link Substitution#isFixed(TypeVariable)}), and
   * that can stand for an unknown type (see {@link Substitution#canBeUnknown(TypeVariable)}).
   * Matching the type with another can bind such a type parameter.
   *
   * @param type a type
   * @param subst a substitution
   * @return true if {@code type} mentions a type parameter that {@code subst} neither maps nor
   *     fixes, and that can stand for an unknown type
   */
  private static boolean hasUnmappedVariable(ReferenceType type, Substitution subst) {
    for (TypeVariable variable : type.getTypeParameters()) {
      if (variable instanceof ExplicitTypeVariable
          && subst.get(variable) == null
          && !subst.isFixed(variable)
          && subst.canBeUnknown(variable)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the type variables in the given type that stand for themselves rather than for unknown
   * types: those that the given substitution fixes (see {@link
   * Substitution#isFixed(TypeVariable)}), such as a type variable that the substitution put in the
   * type, and, if the substitution instantiates some type parameter, the type parameters that are
   * not unknowns, as determined by {@link Substitution#isUnknown(ReferenceType)} with the
   * substitution extended to map each type variable in the type, such as a type parameter of an
   * enclosing class. A type parameter of the latter kind that occurs only in the bounds of a type
   * variable in the type is not in the result: as E does in {@code Map<U, U>} for {@code U extends
   * List<E>}, it does not make the type stand for a fixed type, because the comparison of the
   * unknown with its bound handles it. A substitution that instantiates no type parameter, such as
   * an empty one, does not say which type parameters are fixed, so it fixes none of the latter
   * kind.
   *
   * @param type a type, to which {@code subst} has been applied
   * @param subst the substitution that was applied to the type
   * @return the type variables in {@code type} that stand for themselves
   */
  private static List<TypeVariable> fixedVariables(ReferenceType type, Substitution subst) {
    List<TypeVariable> result = new ArrayList<>();
    List<TypeVariable> variables = type.getTypeParameters();
    Substitution completeSubstitution = subst.extendWithIdentity(variables);
    for (TypeVariable variable : variables) {
      if (subst.isFixed(variable)
          || (variable instanceof ExplicitTypeVariable
              && subst.instantiatesTypeParameters()
              && !completeSubstitution.isUnknown(variable)
              && GenericClassType.mentionsAny(type, Collections.singleton(variable)))) {
        result.add(variable);
      }
    }
    return result;
  }

  /**
   * Returns true if the substitution that makes {@code type} an instantiation of {@code pattern}
   * maps each of the given type variables to itself, or does not map it. The caller has determined
   * that {@code type} is an instantiation of {@code pattern}. If no such substitution is found,
   * returns {@code resultIfNoMatch}, even if {@code rigid} is empty. No substitution is found when
   * a wildcard argument is contained rather than matched, or when the bindings of the type
   * arguments, each of which is within the bound of its type variable, together violate a bound:
   * {@code Pair<String, Integer>} is not an instantiation of {@code Pair<F, Y>}, where {@code Y
   * extends F}.
   *
   * @param type a type that is an instantiation of {@code pattern}
   * @param pattern a type that can contain type variables
   * @param rigid type variables in {@code pattern} that stand for themselves
   * @param resultIfNoMatch the result if no substitution makes {@code type} an instantiation of
   *     {@code pattern}
   * @return true if the instantiation binds each of {@code rigid} only to itself
   */
  private static boolean bindsOnlyToThemselves(
      ReferenceType type,
      ReferenceType pattern,
      List<TypeVariable> rigid,
      boolean resultIfNoMatch) {
    // The match is computed even if `rigid` is empty, because a failed match can mean that the
    // bindings together violate a bound:  for unknowns X and Y extends X, Map<String, Integer> is
    // an instantiation of Map<X, Y> argument by argument, but not as a whole.  A pattern with no
    // type variables binds none.
    if (rigid.isEmpty() && !pattern.isGeneric()) {
      return true;
    }
    Substitution match = type.getInstantiatingSubstitution(pattern);
    if (match == null) {
      return resultIfNoMatch;
    }
    for (TypeVariable variable : rigid) {
      ReferenceType matched = match.get(variable);
      if (matched != null && !matched.equals(variable)) {
        return false;
      }
    }
    return true;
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
   * Returns true if each type that a type gives to a type variable of a bound type, as {@code
   * bindings} records, can instantiate that type variable, when the other type variables are
   * instantiated as by {@code subst} and by the other such types.
   *
   * <p>{@link ClassOrInterfaceType#isInstantiationOf(ReferenceType)} checks the bounds of such a
   * type variable without the caller's substitution, so it treats the type variables in those
   * bounds as unknown. For example, for {@code <L, K extends L, V extends Outer<K>.Inner>}, if the
   * substitution maps {@code L} to {@code String}, then {@code Outer<Integer>.Inner} instantiates
   * {@code Outer<K>.Inner}, but {@code Integer} cannot instantiate {@code K}.
   *
   * <p>A type variable that the substitution does not map, or maps to itself (as determined by
   * {@link Substitution#mapsToItself}), stands for an unknown type, so the type that the type gives
   * to it chooses that type. For example, for {@code <L, K extends L, V extends Outer<L, K>.Inner>}
   * and a substitution that maps {@code L} to itself, {@code Outer<String, Integer>.Inner} chooses
   * {@code String} for {@code L}, so {@code Integer} cannot instantiate {@code K}. A mapping of a
   * type variable to a distinct copy of it with other bounds fixes the type variable to that copy,
   * as in {@link Substitution#isUnknown}. The result is false if the type gives a type variable a
   * type other than the one that the substitution maps it to.
   *
   * <p>A type variable that the substitution puts in place of a different type variable (see {@link
   * Substitution#isFixed}) is fixed: no type is chosen for it, so the result is false if the type
   * gives it any type other than itself. The other type variables are still chosen and checked
   * jointly: for {@code <A, L, K extends L, V extends Outer<A, L, K>.Inner>} and a substitution
   * that maps {@code A} to a type variable {@code T}, {@code Outer<T, String, Integer>.Inner}
   * chooses {@code String} for {@code L}, so {@code Integer} cannot instantiate {@code K}.
   *
   * @param bindings the substitution that makes a type an instantiation of a bound type, after
   *     substitution, that mentions type variables in its owner type; for each type variable of the
   *     bound type, it gives the type that the type gives to that type variable
   * @param subst a substitution for the other type variables
   * @return true if the type variables of the bound type can be instantiated as {@code bindings}
   *     instantiates them
   */
  private static boolean ownerBindingsAreWithinBounds(Substitution bindings, Substitution subst) {
    Substitution context = subst;
    for (TypeVariable variable : bindings.keySet()) {
      ReferenceType bindingType = bindings.get(variable);
      if (bindingType == null) {
        continue;
      }
      if (subst.isFixed(variable)) {
        // Not equals, which ignores bounds:  a copy of the fixed type variable with other bounds,
        // such as T bounded by Number for an unbounded T, is not the fixed type variable.
        if (!TypeVariable.areIdentical(variable, bindingType)) {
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
