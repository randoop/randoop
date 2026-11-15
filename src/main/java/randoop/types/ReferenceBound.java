package randoop.types;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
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
   * type contains a type variable, as in {@code Map<T, String>}, because the bounds of that type
   * variable might refer back to the type. The bound is an {@link EagerReferenceBound} otherwise.
   * Other code also creates an {@link EagerReferenceBound} whose type contains a type variable, so
   * not every bound that contains a type variable is a {@link LazyReferenceBound}.
   *
   * @param boundType a reference type
   * @return a bound whose type is {@code boundType}
   */
  /*package*/ static EagerReferenceBound forTypeLazyIfGeneric(ReferenceType boundType) {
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

  /*package*/
  @Override
  boolean isUpperBound(ParameterBound bound, Substitution substitution) {
    if (bound instanceof ReferenceBound && !((ReferenceBound) bound).getBoundType().isVariable()) {
      // Compare the type of the bound as isUpperBound(Type, Substitution) does.  It chooses one
      // type for each unknown, so Map<String, Integer> is not within Map<K, K>, and it finds a
      // supertype of the type that the unknown can be, as Carrier<? extends CharSequence> for
      // `<K extends Comparable<K>, V extends K>` and a subtype StringCarrier of it.  The
      // comparison below would compare each occurrence of an unknown separately and would consider
      // only the declared supertypes.  A type variable is compared as itself, below, so that an
      // unknown can be that type variable.
      return isUpperBound(((ReferenceBound) bound).getBoundType(), substitution);
    }
    // Mapping each type variable that the substitution does not replace to itself makes it an
    // unknown.
    Substitution completeSubstitution = substitution.extendWithIdentity(getTypeParameters());
    return bound.hasUpperBound(boundType.substitute(completeSubstitution), completeSubstitution);
  }

  /**
   * {@inheritDoc}
   *
   * <p>The substitution is applied only to {@code lowerBound}. A type variable in this bound, which
   * an eager bound can also contain, as in {@code T[]} or {@code List<T>}, stands for itself. So,
   * with {@code T := String}, the bound {@code String[]} is not a lower bound of {@code T[]}, but
   * {@code T[]} is a lower bound of {@code String[]}. The null type is a lower bound of every
   * bound, and an intersection is a lower bound if any of its members is. Only a {@link
   * LazyReferenceBound} whose type is a type variable is compared by {@link
   * ParameterBound#isLowerBound(Type, Substitution)}, which lets that type variable be chosen.
   *
   * <p>Each type variable in the type of this bound stands for itself, so the type of this bound
   * stands for every instantiation of them: {@code List<String>} is not a lower bound of {@code
   * List<T>}, though {@link EagerReferenceBound#isLowerBound(Type, Substitution)} would accept it,
   * because {@code List<String>} is an instantiation of {@code List<T>}; but {@code List<T>} and
   * {@code ArrayList<T>} are. If the type of this bound is a capture variable, then {@code
   * lowerBound} is compared with it as with a type, which accounts for the lower bound of the
   * capture variable, as for a capture of {@code ? super String}. Otherwise, if the type of this
   * bound contains type variables, it is compared as by {@link #hasLowerBoundWithFixedVariables}.
   * The comparison includes enclosing types, so {@code Outer<Integer>.Inner<T>} is not a lower
   * bound of {@code Outer<Number>.Inner<T>}.
   *
   * <p>The result depends on the type of this bound, not on whether this bound is lazy or eager. In
   * either case, an intersection, such as {@code List<T> & Serializable}, is a lower bound if one
   * of its components is.
   */
  /*package*/
  @Override
  boolean hasLowerBound(ParameterBound lowerBound, Substitution substitution) {
    if (lowerBound instanceof IntersectionTypeBound) {
      // An intersection is a subtype of each of its components, so it is a lower bound if one of
      // its components is, as `ArrayList<T> & Serializable` is of `List<T>`.  This method compares
      // each component itself, because IntersectionTypeBound.isLowerBound(Type, Substitution) would
      // apply the substitution twice to a lazy component.  Comparing each component by this method
      // also keeps this bound fixed:  `List<String> & Serializable` is not a lower bound of
      // `List<T>`, though `List<String>` is an instantiation of `List<T>`.  This test precedes the
      // test for the null type, which would substitute into every component, including one, such
      // as a lazy wildcard, that cannot be substituted into; the recursive call tests whether a
      // component is the null type, and the loop stops at the first component that is a lower
      // bound.
      for (ParameterBound component : ((IntersectionTypeBound) lowerBound).getBounds()) {
        if (hasLowerBound(component, substitution)) {
          return true;
        }
      }
      return false;
    }
    if (lowerBound.isNullType(substitution)) {
      return true;
    }
    if (lowerBound instanceof LazyParameterBound) {
      // LazyParameterBound.isLowerBound(ParameterBound, Substitution) materializes the lazy bound
      // and compares the result with this bound, so that the substitution is applied once.
      // LazyParameterBound.isLowerBound(Type, Substitution) would apply it twice:  under
      // {T -> U, U -> String}, it would compare `String[]` rather than `U[]` for the bound `T[]`.
      // Materializing replaces a type variable by the type variable that the substitution maps it
      // to, which keeps its own bounds:  under {X -> Number, T -> U} for
      // `<X, T extends X, U extends Integer>`, the bound `T[]` is `U[]` for `U extends Integer`.
      // A bound that has no equivalent reference bound, such as a wildcard, is not a lower bound.
      return lowerBound.isLowerBound(this, substitution);
    }
    if (!boundType.isGeneric() && lowerBound instanceof ReferenceBound) {
      // A lower bound that is an unknown of the substitution can be chosen to be a subtype of this
      // bound, within its own bounds:  for `<V, W>` with W := Integer and V unknown, V is a lower
      // bound of String.  This bound has no type variables, so none of them is mistaken for an
      // unknown.  isSubtypeOfFixed, below, treats the unknown as fixed; it still applies if
      // canBeSubtypeOf fails, as for an unknown `V extends Comparable<V>` and the bound Object:
      // canBeSubtypeOf skips the member Comparable<V> because it mentions V.
      ReferenceType lowerType = ((ReferenceBound) lowerBound).getBoundType();
      if (substitution.isUnknown(lowerType)
          && ((TypeVariable) lowerType).canBeSubtypeOf(boundType, substitution)) {
        return true;
      }
      // Likewise, the unknowns in a compound lower bound can be chosen:  for sibling type
      // parameters S and U and the substitution [S := Integer, U := U], List<U> is a lower bound
      // of List<String> by choosing String for U.  This bound has no type variables, so the
      // choice binds none of them, as it would for the bound List<T>, of which List<String> is not
      // a lower bound.  A type variable that the substitution put in the lower bound is fixed, so
      // it is not chosen.  canBeSubtype chooses each occurrence of an unknown separately, so
      // hasConsistentBindings checks that an unknown that occurs more than once in invariant type
      // arguments has a single choice:  for siblings S and X and [S := Integer, X := X], Map<X, X>
      // is a lower bound of Map<String, String> but not of Map<String, Integer>.
      ParameterBound substitutedLower = lowerBound.substitute(substitution);
      if (substitutedLower instanceof ReferenceBound) {
        ReferenceType substitutedLowerType = ((ReferenceBound) substitutedLower).getBoundType();
        if (!substitutedLowerType.isVariable()
            && Subtyping.hasUnknown(substitutedLowerType, substitution)
            && Subtyping.canBeSubtype(substitutedLowerType, boundType, substitution)
            && Subtyping.hasConsistentBindings(substitutedLowerType, boundType, substitution)) {
          return true;
        }
      }
    }
    // lowerBound.isLowerBound(Type, Substitution) would treat the type variables of this bound as
    // instantiable, accepting List<String> for List<T>.
    return hasLowerBoundWithFixedVariables(lowerBound, substitution);
  }

  /**
   * Returns true if {@code lowerBound}, after the substitution is applied to it, is a lower bound
   * of the type of this bound, in which each type variable stands for itself.
   *
   * <p>Returns true if {@code lowerBound} is the null type, or if, after the substitution is
   * applied to it, it is a subtype of the type of this bound (see {@link
   * Subtyping#isSubtypeOrEqual}). Examples are {@code List<T>} itself, {@code ArrayList<T>[]} for
   * {@code List<T>[]}, and {@code NullType[]} for {@code T[]}. A lower bound that the substitution
   * does not instantiate is compared with its remaining type variables standing for themselves. An
   * intersection is a lower bound if any of its members is. The type of this bound stands for every
   * instantiation of its type variables; a type such as {@code List<String>} is not a subtype of
   * each instantiation of {@code List<T>}, but {@code List<T>} itself is.
   *
   * @param lowerBound the possible lower bound
   * @param substitution the type substitution to apply to {@code lowerBound}
   * @return true if {@code lowerBound} is a lower bound of the type of this bound, with its type
   *     variables fixed
   */
  final boolean hasLowerBoundWithFixedVariables(
      ParameterBound lowerBound, Substitution substitution) {
    if (lowerBound.isNullType(substitution)) {
      return true;
    }
    ParameterBound substituted = lowerBound.substitute(substitution);
    // A type is a subtype of itself, as is a copy of it with identical bounds.
    if (substituted instanceof ReferenceBound
        && TypeVariable.areIdentical(((ReferenceBound) substituted).getBoundType(), boundType)) {
      return true;
    }
    // Apply the substitution to the bounds of each type variable in substituted that the
    // substitution does not map and that a replacement put there, as
    // LazyParameterBound.completeSubstitution does for an upper bound.  Under
    // {T -> U, X -> ArrayList<E>} for <X, T, U extends X>, the bound T is U, whose bound is
    // ArrayList<E>, so it is a subtype of List<E>.  A type variable that the substitution maps,
    // such as U under {T -> U, U -> String}, stays as it is, because substituted is already the
    // result of applying the substitution.  So does a type variable that occurs in lowerBound
    // itself, whose bounds the substitution has already been applied to:  under
    // {X -> Y, Y -> String} for <X, Y, U extends List<X>>, the bound U is a copy of U whose bound
    // is List<Y>, and applying the substitution again would make it List<String>.  A type variable
    // that occurs in lowerBound only in the bounds of a type variable that the substitution
    // replaces is not such a type variable, because its occurrence is gone:  under
    // {T -> U, V -> String, X -> ArrayList<E>} for <X, U extends X, T, V extends U>, the bound
    // Map<T, V> is Map<U, String>, whose U came from the replacement of T.
    List<TypeVariable> lowerBoundVariables = lowerBound.getTypeParameters();
    Set<TypeVariable> replacementVariables = new HashSet<>();
    for (TypeVariable variable : lowerBoundVariables) {
      ReferenceType replacement = variable.getSubstitutedType(substitution);
      if (replacement != null) {
        replacementVariables.addAll(replacement.getTypeParameters());
      }
    }
    replacementVariables.removeAll(survivingVariables(lowerBound, substitution));
    Substitution boundSubstitution = Substitution.EMPTY;
    for (TypeVariable variable : substituted.getTypeParameters()) {
      if (substitution.get(variable) == null && replacementVariables.contains(variable)) {
        boundSubstitution =
            boundSubstitution.withMapping(variable, variable.substitute(substitution));
      }
    }
    substituted = substituted.substitute(boundSubstitution);
    // The substitution applies to lowerBound but not to this bound.  An eager bound can contain
    // type variables, as in T[], where T is not recursive; they stand for themselves.  So
    // ArrayList<T> is a subtype of List<T> but List<String> is not, and isInstantiationOf does not
    // bind the type variables of this bound.  For target T with T := Number, Integer is not known
    // to be a subtype of T.  Subtyping.isSubtypeOrEqual compares enclosing types too, which
    // InstantiatedType.equals ignores:  Outer<Integer>.Inner<X> is not Outer<Number>.Inner<X>.  The
    // null type is a subtype of every reference type, including a type variable, so array
    // covariance makes, for example, `NullType[]` a subtype of `T[]`.  Subtyping does not treat a
    // type as a subtype of the generic form of its class, as `isSubtypeOfOrEqualTo` does; for
    // example, List<String>[] is not a subtype of each instantiation of List<E>[].
    // A lazy bound whose type is compound, such as ArrayList<T>, is compared as an eager one:  the
    // type variables of this bound are fixed, so they must not be inferred.  Only a lazy bound
    // whose type is a type variable is compared by isLowerBound, which lets the variable be chosen.
    // But a type variable that the substitution replaces by a fixed type variable is not chosen:
    // for <X, T, U extends Collection<X>> under {T -> U}, the fixed U is not necessarily a subtype
    // of List<X>, though choosing List<X> for U would satisfy its bound.  Nor is a type variable
    // that the substitution replaces by a type that is not a type variable:  for T := List<String>,
    // the substituted bound List<String> is not a subtype of the fixed List<E>, though the search
    // would choose String for E.
    if (lowerBound instanceof LazyReferenceBound
        && ((LazyReferenceBound) lowerBound).getBoundType().isVariable()
        && !hasFixedVariableReplacement(
            (TypeVariable) ((LazyReferenceBound) lowerBound).getBoundType(), substitution)
        && !hasNonVariableReplacement(
            (TypeVariable) ((LazyReferenceBound) lowerBound).getBoundType(), substitution)
        && lowerBound.isLowerBound(boundType, substitution)) {
      return true;
    }
    // If no choice of the type variable is found, the type variable can still be a subtype of this
    // bound whatever it is chosen to be:  that is, as a fixed type variable, within its bounds.
    // For `V extends Comparable<V>`, the search finds no choice of V below Object, because it skips
    // the member Comparable<V>, which mentions V; but every choice of V is a subtype of Object.
    return isSubtypeOfFixed(substituted, boundType);
  }

  /**
   * Returns true if the given substitution replaces the given type variable by a different type
   * variable that is fixed, that is, not an unknown of the substitution. An identity mapping and a
   * replacement by an unknown are not fixed replacements.
   *
   * @param variable a type variable
   * @param substitution a substitution
   * @return true if {@code substitution} replaces {@code variable} by a fixed type variable
   */
  private static boolean hasFixedVariableReplacement(
      TypeVariable variable, Substitution substitution) {
    ReferenceType replacement = substitution.get(variable);
    return replacement != null
        && replacement.isVariable()
        && !substitution.mapsToItself(variable)
        && !substitution.isUnknown(variable)
        && !substitution.isUnknown(replacement);
  }

  /**
   * Returns true if the given substitution replaces the given type variable by a type that is not a
   * type variable, such as {@code List<String>}. No type is chosen for such a type variable.
   *
   * @param variable a type variable
   * @param substitution a substitution
   * @return true if {@code substitution} replaces {@code variable} by a type that is not a type
   *     variable
   */
  private static boolean hasNonVariableReplacement(
      TypeVariable variable, Substitution substitution) {
    ReferenceType replacement = substitution.get(variable);
    return replacement != null && !replacement.isVariable();
  }

  /**
   * Returns true if the type of the given bound is a subtype of, or equal to, the given type, in
   * which every type variable stands for itself. An intersection bound is a subtype of the type if
   * any of its members is. A {@link LazyParameterBound} is converted to the equivalent {@link
   * ReferenceBound}.
   *
   * @param bound a bound, to which a substitution has already been applied
   * @param type a type whose type variables stand for themselves
   * @return true if the type of {@code bound} is a subtype of, or equal to, {@code type}
   */
  static boolean isSubtypeOfFixed(ParameterBound bound, ReferenceType type) {
    if (bound instanceof LazyParameterBound) {
      ReferenceBound converted = ((LazyParameterBound) bound).toReferenceBound();
      return converted != null && isSubtypeOfFixed(converted, type);
    }
    if (bound instanceof IntersectionTypeBound) {
      for (ParameterBound member : ((IntersectionTypeBound) bound).getBounds()) {
        if (isSubtypeOfFixed(member, type)) {
          return true;
        }
      }
      return false;
    }
    if (bound instanceof ReferenceBound) {
      // A substitution with no unknowns makes each type variable stand for itself.
      return Subtyping.isSubtypeOrEqual(
          ((ReferenceBound) bound).getBoundType(), type, Substitution.EMPTY);
    }
    return false;
  }

  /**
   * {@inheritDoc}
   *
   * <p>An unknown that occurs more than once in {@code upperBound} must stand for the same type at
   * each occurrence. {@link Subtyping#isSubtypeOrEqual} chooses each occurrence separately, so if
   * the type of this bound is a type variable, then the types in its upper bound are also compared
   * as {@link EagerReferenceBound#isUpperBound(Type, Substitution)} compares them, which chooses
   * each unknown once: for an unknown {@code U}, a type variable {@code W extends Map<String,
   * Integer>} does not have the upper bound {@code Map<U, U>}, but {@code W extends Map<String,
   * String>} does. That comparison applies the substitution to {@code upperBound} again, so it maps
   * the type variables of {@code upperBound} to themselves.
   */
  @Override
  boolean hasUpperBound(ReferenceType upperBound, Substitution substitution) {
    ReferenceType type = boundType;
    if (type instanceof GenericClassType) {
      // As in Subtyping.isSubtypeOrEqual, a target that is the only type of its class, such as
      // Object or another non-generic class, constrains no type arguments, so the runtime classes
      // decide.  Deciding it before the conversion below avoids resolving the bounds of the type
      // parameters of the class, which can name a class that is absent at run time, as for
      // `MissingBoundChild<X extends Missing>`.
      if (upperBound instanceof ClassOrInterfaceType
          && ((ClassOrInterfaceType) upperBound).isOnlyTypeOfItsClass()) {
        return upperBound.getRuntimeClass().isAssignableFrom(type.getRuntimeClass());
      }
      // The supertypes of a GenericClassType are erased, so they lose the type arguments of the
      // owner type:  for Child<U> that extends Outer<String>.Inner, the superclass of the
      // GenericClassType is Outer<T>.Inner.  The equivalent InstantiatedType has the declared
      // supertypes, as LazyParameterBound#isUpperBound(Type, Substitution) also uses.
      type = ((GenericClassType) type).substitute(Substitution.EMPTY);
    }
    // Only the type variables in upperBound can stand for unknown types.  A type variable that
    // occurs only in this bound stands for itself, even if the substitution would make it an
    // unknown:  for sibling type parameters U and S and the substitution [U := U, S := Integer],
    // List<? super String> is not an upper bound of List<? super U>, though containment, through
    // the lower bound U of the capture of `? super U`, could choose String for U.
    List<TypeVariable> candidateVariables = new ArrayList<>(type.getTypeParameters());
    candidateVariables.removeAll(upperBound.getTypeParameters());
    Substitution fixedSubstitution = substitution.withFixed(candidateVariables);
    if (!Subtyping.isSubtypeOrEqual(type, upperBound, fixedSubstitution)) {
      return false;
    }
    if (boundType.isVariable()
        && upperBound instanceof InstantiatedType
        && EagerReferenceBound.hasRepeatedUnknown(upperBound, substitution)) {
      return new EagerReferenceBound(upperBound)
          .isUpperBound(
              boundType, fixedSubstitution.withIdentityFor(upperBound.getTypeParameters()));
    }
    return true;
  }

  /**
   * Returns the type variables of the given bound whose occurrences remain after the substitution
   * is applied to it, with the substitution applied to their bounds: those that occur in the bound
   * other than in the bounds of a type variable, and those in the bounds of such a type variable
   * that the substitution does not replace, transitively. A type variable that occurs only in the
   * bounds of a type variable that the substitution replaces is not in the result. If the bound has
   * no equivalent reference type, the result is all the type variables of the bound.
   *
   * @param bound a bound
   * @param substitution a substitution
   * @return the type variables of {@code bound} whose occurrences remain after {@code substitution}
   *     is applied to it
   */
  private static Set<TypeVariable> survivingVariables(
      ParameterBound bound, Substitution substitution) {
    Set<TypeVariable> result = new HashSet<>();
    addSurvivingVariables(bound, substitution, result, new ArrayList<>());
    return result;
  }

  /**
   * Adds {@code variable} to {@code expanded} unless {@code expanded} already contains a type
   * variable that is identical to it, as determined by {@link TypeVariable#isIdenticalTo}. Unlike
   * {@code Set.add}, this distinguishes copies of a type variable with other bounds, which are
   * equal; but a copy whose bounds are identical, as a recursive bound can produce, is not added
   * again.
   *
   * @param expanded the type variables whose bounds have been examined; modified by this method
   * @param variable a type variable
   * @return true if {@code variable} was added
   */
  private static boolean addIfNew(List<TypeVariable> expanded, TypeVariable variable) {
    for (TypeVariable other : expanded) {
      if (other.isIdenticalTo(variable)) {
        return false;
      }
    }
    expanded.add(variable);
    return true;
  }

  /**
   * Adds to {@code result} the type variables of the given bound whose occurrences remain after the
   * substitution is applied to it; see {@link #survivingVariables}.
   *
   * @param bound a bound
   * @param substitution a substitution
   * @param result the set to which to add the type variables
   * @param expanded the type variables whose bounds have been examined; modified by this method
   */
  private static void addSurvivingVariables(
      ParameterBound bound,
      Substitution substitution,
      Set<TypeVariable> result,
      List<TypeVariable> expanded) {
    if (bound instanceof IntersectionTypeBound) {
      for (ParameterBound member : ((IntersectionTypeBound) bound).getBounds()) {
        addSurvivingVariables(member, substitution, result, expanded);
      }
      return;
    }
    ReferenceType type = asReferenceType(bound);
    if (type == null) {
      result.addAll(bound.getTypeParameters());
      return;
    }
    addSurvivingVariables(type, substitution, result, expanded);
  }

  /**
   * Adds to {@code result} the type variables of the given type whose occurrences remain after the
   * substitution is applied to it; see {@link #survivingVariables}.
   *
   * @param type a type
   * @param substitution a substitution
   * @param result the set to which to add the type variables
   * @param expanded the type variables whose bounds have been examined; modified by this method
   */
  private static void addSurvivingVariables(
      Type type, Substitution substitution, Set<TypeVariable> result, List<TypeVariable> expanded) {
    if (type instanceof TypeVariable) {
      TypeVariable variable = (TypeVariable) type;
      result.add(variable);
      // The bounds of a type variable that the substitution replaces do not remain.  Those of each
      // other type variable are examined once, so that a recursive bound such as
      // `T extends Comparable<T>` is not examined without end.  Copies of a type variable with
      // other bounds are equal, but each copy's bounds are examined:  the bound of one copy can
      // mention a type variable that the bound of another does not.
      if (variable.getSubstitutedType(substitution) == null && addIfNew(expanded, variable)) {
        addSurvivingVariables(variable.getLowerTypeBound(), substitution, result, expanded);
        addSurvivingVariables(variable.getUpperTypeBound(), substitution, result, expanded);
      }
    } else if (type instanceof ArrayType) {
      addSurvivingVariables(((ArrayType) type).getComponentType(), substitution, result, expanded);
    } else if (type instanceof ClassOrInterfaceType) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      for (TypeArgument argument : classType.getTypeArguments()) {
        if (argument instanceof ReferenceArgument) {
          addSurvivingVariables(
              ((ReferenceArgument) argument).getReferenceType(), substitution, result, expanded);
        } else if (argument instanceof WildcardArgument) {
          addSurvivingVariables(
              ((WildcardArgument) argument).getTypeBound(), substitution, result, expanded);
        } else {
          result.addAll(argument.getTypeParameters());
        }
      }
      if (classType.isMemberClass()) {
        addSurvivingVariables(classType.enclosingType, substitution, result, expanded);
      }
    }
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
  /*package*/ static List<TypeVariable> occurringMappedVariables(
      ReferenceType type, Substitution substitution) {
    List<TypeVariable> result = new ArrayList<>();
    for (TypeVariable variable : type.getTypeParameters()) {
      // A structural check, which does not follow the bounds of type variables.  A test of whether
      // substituting for `variable` changes `type` could report a change of representation, as of
      // the generic-form owner type of Outer<A>.Inner, as an occurrence.
      if (substitution.get(variable) != null
          && GenericClassType.mentionsAny(type, Collections.singleton(variable))) {
        result.add(variable);
      }
    }
    return result;
  }

  /**
   * Returns the type of the given bound, if it is a {@link ReferenceBound} or a {@link
   * LazyParameterBound} that can be converted to a {@link ReferenceBound}, in which each type
   * variable remains a type variable. Otherwise, returns null.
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
