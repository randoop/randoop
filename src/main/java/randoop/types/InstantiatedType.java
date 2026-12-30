package randoop.types;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.CollectionsPlume;

/**
 * Represents a parameterized type as a generic class instantiated with type arguments (possibly
 * wildcard type arguments).
 *
 * <p>Note that {@link java.lang.reflect.ParameterizedType} is an interface that can represent
 * either a parameterized type in the sense meant here, or a generic class. Conversion to this type
 * from {@link java.lang.reflect.Type} interfaces is handled by {@link
 * Type#forType(java.lang.reflect.Type)}.
 */
public class InstantiatedType extends ParameterizedType {

  /** The generic class for this type. Its enclosing type is instantiated (or is not generic). */
  private final GenericClassType genericType;

  /** The type arguments for this class. */
  private final List<TypeArgument> argumentList;

  /**
   * Create a parameterized type from the generic class type.
   *
   * @param genericType the generic class type
   * @param argumentList the list of type arguments
   * @throws IllegalArgumentException if either argument is null
   */
  /*package*/ InstantiatedType(GenericClassType genericType, List<TypeArgument> argumentList) {
    super();
    if (genericType == null) {
      throw new IllegalArgumentException("instantiated type must be non-null");
    }

    this.genericType = genericType;
    this.argumentList = argumentList;
    // The caller replaces this generic-form enclosing type, such as Outer<T>, if the type has a
    // different one, such as Outer<String>.
    this.enclosingType = genericType.enclosingType;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Test if the given object is equal to this parameterized type. Two parameterized types are
   * equal if they have the same raw type, the same type arguments, and the same enclosing type.
   */
  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof InstantiatedType)) {
      return false;
    }
    InstantiatedType other = (InstantiatedType) obj;
    // super.equals compares the enclosing types, as for Outer<String>.Inner<Integer>.
    return genericType.equals(other.getGenericClassType())
        && argumentList.equals(other.argumentList)
        && super.equals(obj);
  }

  @Override
  public int hashCode() {
    return Objects.hash(genericType, argumentList, super.hashCode());
  }

  @Override
  public InstantiatedType substitute(Substitution substitution) {
    List<TypeArgument> argumentList =
        CollectionsPlume.mapList(
            (TypeArgument argument) -> argument.substitute(substitution), this.argumentList);
    ClassOrInterfaceType enclosing = substituteEnclosingType(substitution);
    if (sameType(enclosing, enclosingType) && sameElements(argumentList, this.argumentList)) {
      return this;
    }
    InstantiatedType result = new InstantiatedType(genericType, argumentList);
    if (isMemberClass()) {
      result.setEnclosingType(enclosing);
    }
    return result;
  }

  /**
   * Constructs a capture conversion for this type. If this type has wildcard type arguments, then
   * introduces {@link CaptureTypeVariable} for each wildcard as described in the JLS, section
   * 5.1.10, <a
   * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-5.html#jls-5.1.10">Capture
   * Conversion</a>. A type argument that is not a wildcard is unchanged, even if it contains a
   * wildcard: for example, the capture conversion of {@code List<List<?>>} is {@code
   * List<List<?>>}.
   *
   * <p>Based on algorithm in Mads Torgerson <i>et al.</i> "<a
   * href="https://www.jot.fm/issues/issue_2004_12/article5.pdf">Adding Wildcards to the Java
   * Programming Language</a>", Journal of Object Technology, 3 (December 2004) 11, 97-116. Special
   * Issue: OOPS track at SAC 2004.
   *
   * <p>Converts only the wildcards that are type arguments of this type or of an enclosing type,
   * not those nested within type arguments or within wildcard bounds. If {@link
   * #hasWildcardArgument()} is false, then returns this type.
   *
   * @return the capture conversion type for this type
   */
  @Override
  public InstantiatedType applyCaptureConversion() {

    if (!this.hasWildcardArgument()) {
      return this;
    }

    // Convert the enclosing type first, so that the bounds of the capture variables of this type
    // use its type arguments.  For example, for Outer<T>.Inner<U extends T>, the capture variable
    // of the wildcard in Outer<Number>.Inner<?> has upper bound Number, and the one in
    // Outer<?>.Inner<?> has as its upper bound the capture variable of the enclosing type.
    ClassOrInterfaceType convertedEnclosingType =
        isMemberClass() ? enclosingType.applyCaptureConversion() : null;

    List<ReferenceType> convertedTypeList = new ArrayList<>(argumentList.size());
    for (TypeArgument argument : argumentList) {
      if (argument.isWildcard()) {
        convertedTypeList.add(new CaptureTypeVariable((WildcardArgument) argument));
      } else {
        convertedTypeList.add(((ReferenceArgument) argument).getReferenceType());
      }
    }

    // Pair the type arguments with the type parameters that this class declares, not including
    // those of an enclosing class, which the converted enclosing type instantiates.  The type
    // parameters of genericType also include those of the enclosing classes if genericType has an
    // enclosing type, as the cached object from ClassOrInterfaceType.forClass does.  The type
    // parameters of the enclosing classes, which can occur in the bounds of those of this class,
    // as in Outer<T>.Inner<U extends T>, are mapped to the type arguments of the enclosing type
    // with capture conversion applied.  For example, the bound of the capture variable for
    // Outer<String>.Inner<?> is String.
    List<TypeVariable> typeParameters = genericType.directTypeParameters();
    Substitution substitution = new Substitution(typeParameters, convertedTypeList);
    if (convertedEnclosingType != null) {
      substitution = convertedEnclosingType.getTypeArgumentSubstitution().extend(substitution);
    }
    for (int i = 0; i < convertedTypeList.size(); i++) {
      // Set the bounds only of the capture variables that this conversion created.  A type argument
      // that is not a wildcard can be a capture variable from an earlier conversion, as in
      // Map<?, CAP>, or as in Outer<?>.Inner<CAP>, which this conversion captures because of the
      // wildcard in the enclosing type; its bounds are already set, and it can be shared with
      // other types.  Converting it again would change its bounds in place, adding another member
      // to its upper bound, which would also change every other type that contains it.
      if (argumentList.get(i).isWildcard()) {
        CaptureTypeVariable captureVariable = (CaptureTypeVariable) convertedTypeList.get(i);
        captureVariable.convert(typeParameters.get(i), substitution);
      }
    }

    List<TypeArgument> convertedArgumentList =
        CollectionsPlume.mapList(TypeArgument::forType, convertedTypeList);

    InstantiatedType result = new InstantiatedType(genericType, convertedArgumentList);
    // Use the enclosing type that was converted above, rather than converting it again, which
    // would create different capture variables than those in the bounds of the converted
    // arguments.
    if (convertedEnclosingType != null) {
      result.setEnclosingType(convertedEnclosingType);
    }
    return result;
  }

  /**
   * Constructs the list of interfaces for this parameterized type.
   *
   * <p>See the implementation note for {@link #getSuperclass()}.
   *
   * @return list of directly-implemented interfaces for this parameterized type
   */
  @Override
  public List<ClassOrInterfaceType> getInterfaces() {
    return genericType.getInterfaces(getTypeArgumentSubstitution());
  }

  /**
   * {@inheritDoc}
   *
   * <p>The result maps the type parameters that this class declares to the type arguments of this
   * type, and those of the enclosing classes to the type arguments of the enclosing type, as for
   * {@code Outer<String>.Inner<Integer>}.
   */
  @Override
  /*package*/ Substitution getTypeArgumentSubstitution() {
    return getEnclosingTypeSubstitution()
        .extend(genericType.directTypeParameters(), getReferenceArguments());
  }

  @Override
  public GenericClassType getGenericClassType() {
    return genericType.getGenericClassType();
  }

  /**
   * {@inheritDoc}
   *
   * <p>An instantiated type may have a wildcard, and so must perform capture conversion before
   * doing supertype search.
   */
  @Override
  public InstantiatedType getMatchingSupertype(GenericClassType goalType) {
    /*
    if (this.hasWildcard()) {
      return this.applyCaptureConversion().getMatchingSupertype(goalType);
    }
    */
    if (this.isInstantiationOf(goalType)) {
      return this;
    }
    return super.getMatchingSupertype(goalType);
  }

  @Override
  /*package*/ @Nullable InstantiatedType getMatchingSupertypeWithoutCapture(
      GenericClassType goalType) {
    if (this.isInstantiationOf(goalType)) {
      return this;
    }
    return super.getMatchingSupertypeWithoutCapture(goalType);
  }

  /**
   * Returns the list of reference type arguments of this type if there are no wildcards.
   *
   * @return the list of reference types that are arguments to this type
   */
  /*package*/ List<ReferenceType> getReferenceArguments() {
    return CollectionsPlume.mapList(
        (TypeArgument argument) ->
            argument.isWildcard()
                ? ((WildcardArgument) argument).getWildcardType()
                : ((ReferenceArgument) argument).getReferenceType(),
        argumentList);
  }

  @Override
  public Class<?> getRuntimeClass() {
    return genericType.getRuntimeClass();
  }

  /**
   * Constructs the superclass type for this parameterized type.
   *
   * <p>Implementation note: we can think of an {@link InstantiatedType} {@code A<T1,...,Tk>} as
   * being represented as a generic class {@code A<F1,...,Fk>} with a substitution {@code [ Fi :=
   * Ti]} for all of the type parameters {@code Fi}. So, when we compute a superclass, we first find
   * the supertype of the generic class {@code B<F1,...,Fk>}, and then apply the substitution {@code
   * [ Fi := Ti]} using the method {@link GenericClassType#getSuperclass(Substitution)}. For a
   * member class, such as {@code Outer<String>.Inner<Integer>}, the substitution also maps the type
   * parameters of the enclosing classes to the type arguments of the enclosing types of this type.
   *
   * @return the superclass type for this parameterized type
   */
  @Override
  public @Nullable ClassOrInterfaceType getSuperclass() {
    return this.getGenericClassType().getSuperclass(getTypeArgumentSubstitution());
  }

  /**
   * Returns the type arguments for this type.
   *
   * @return the list of type arguments
   */
  @Override
  public List<TypeArgument> getTypeArguments() {
    return argumentList;
  }

  @Override
  public List<TypeVariable> getTypeParameters() {
    Set<TypeVariable> paramSet = new LinkedHashSet<>(super.getTypeParameters());
    for (TypeArgument argument : argumentList) {
      List<TypeVariable> params = argument.getTypeParameters();
      paramSet.addAll(params);
    }
    return new ArrayList<>(paramSet);
  }

  /**
   * Returns the substitution that maps each type parameter of the generic class to the
   * corresponding type argument of this type. If the generic class is a member class, the
   * substitution also maps each type parameter of each enclosing class to the corresponding type
   * argument of the enclosing type, as for {@link #getTypeArgumentSubstitution()}. For example, for
   * {@code Outer<String>.Inner<Integer>}, where {@code Inner<U>} is a member class of {@code
   * Outer<T>}, the result maps {@code T} to {@code String} and {@code U} to {@code Integer}. For an
   * enclosing type that is the generic form of its class, as {@code Outer<T>} is for {@code
   * Outer<T>.Inner<Integer>}, the result maps each type parameter of that class to itself. Returns
   * null if any of those type arguments is a wildcard.
   *
   * @return the substitution from the type parameters of the generic class and of its enclosing
   *     classes to the type arguments of this type and of its enclosing types, or null if any of
   *     those type arguments is a wildcard
   */
  public @Nullable Substitution getTypeSubstitution() {
    if (hasWildcardArgument()) {
      return null;
    }
    Substitution substitution = getTypeArgumentSubstitution();
    // getTypeArgumentSubstitution has no entries for an enclosing type that is a GenericClassType,
    // which setEnclosingType uses to represent the generic form of its class.
    ClassOrInterfaceType enclosing = isMemberClass() ? enclosingType : null;
    while (enclosing != null) {
      if (enclosing instanceof GenericClassType) {
        List<TypeVariable> parameters = ((GenericClassType) enclosing).directTypeParameters();
        substitution = substitution.extend(parameters, new ArrayList<ReferenceType>(parameters));
      }
      enclosing = enclosing.isMemberClass() ? enclosing.enclosingType : null;
    }
    return substitution;
  }

  @Override
  public boolean hasWildcard() {
    if (super.hasWildcard()) { // an enclosing type has a wildcard
      return true;
    }
    for (TypeArgument argument : argumentList) {
      if (argument.hasWildcard()) {
        return true;
      }
    }
    return false;
  }

  @Override
  public boolean hasWildcardArgument() {
    return super.hasWildcardArgument() || hasOwnWildcardArgument();
  }

  /**
   * Returns true if a type argument of this type is a wildcard, not counting the type arguments of
   * its enclosing type. For example, returns true for {@code Outer<String>.Inner<?>} and false for
   * {@code Outer<?>.Inner<String>}.
   *
   * @return true if a type argument of this type, not of its enclosing type, is a wildcard
   */
  private boolean hasOwnWildcardArgument() {
    for (TypeArgument argument : argumentList) {
      if (argument.isWildcard()) {
        return true;
      }
    }
    return false;
  }

  @Override
  public boolean hasCaptureVariable() {
    if (super.hasCaptureVariable()) { // an enclosing type has a capture variable
      return true;
    }
    for (TypeArgument argument : argumentList) {
      if (argument.hasCaptureVariable()) {
        return true;
      }
    }
    // The enclosing type can have a capture variable, as in the capture of Outer<?>.Inner<Integer>.
    return super.hasCaptureVariable();
  }

  @Override
  public boolean isAbstract() {
    return genericType.isAbstract();
  }

  /**
   * {@inheritDoc}
   *
   * <p>Also returns true if an unchecked conversion applies, possibly after a widening reference
   * conversion (JLS section 5.2). For example, {@code Outer<String>} is assignable from raw {@code
   * Outer}, and from {@code Sub} if {@code class Sub extends Outer}.
   */
  @Override
  public boolean isAssignableFrom(Type otherType) {
    if (super.isAssignableFrom(otherType)) {
      return true;
    }

    // unchecked conversion
    return otherType instanceof ClassOrInterfaceType
        && ((ClassOrInterfaceType) otherType).hasRawSupertype(this.getRuntimeClass());
  }

  /**
   * {@inheritDoc}
   *
   * <p>Compares each type argument with the reflection object for the corresponding type parameter
   * of the class, so this method does not create the type parameters or compute their bounds. So,
   * {@link #equals(Object)} and {@link #hashCode()}, which call this method on an enclosing type,
   * can run while those bounds are being computed, as for {@code Outer<String>.Inner<Integer>} in
   * {@code class Outer<T extends Comparable<Outer<String>.Inner<Integer>>>}. So can {@link
   * ClassOrInterfaceType#setEnclosingType}, which also calls this method on an enclosing type, as
   * for {@code Outer<?>.Inner} in {@code class Outer<T extends Comparable<Outer<?>.Inner>>}. Like
   * {@link ExplicitTypeVariable#equals(Object)}, this method treats a copy of a type parameter
   * whose bounds differ as the type parameter.
   */
  @Override
  public boolean isGenericForm() {
    java.lang.reflect.TypeVariable<?>[] typeParameters = getRuntimeClass().getTypeParameters();
    if (argumentList.size() != typeParameters.length) {
      return false;
    }
    for (int i = 0; i < typeParameters.length; i++) {
      TypeArgument argument = argumentList.get(i);
      if (!(argument instanceof ReferenceArgument)) {
        return false;
      }
      ReferenceType argumentType = ((ReferenceArgument) argument).getReferenceType();
      if (!(argumentType instanceof ExplicitTypeVariable)
          || !((ExplicitTypeVariable) argumentType)
              .getReflectionTypeVariable()
              .equals(typeParameters[i])) {
        return false;
      }
    }
    return super.isGenericForm();
  }

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    if (super.isGeneric(ignoreWildcards)) { // enclosing type is generic
      return true;
    }
    for (TypeArgument argument : argumentList) {
      if (argument.isGeneric(ignoreWildcards)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if this type is an instantiation of the given instantiated type. This is only
   * possible if this type is {@code A<T1,...,Tk>} where all {@code Ti} are instantiated by ground
   * types (i.e., does not have type variables), the other type is {@code A<S1,...,Sk>}, and each
   * {@code Ti} matches {@code Si} for {@code i = 1,...,k} as follows:
   *
   * <ol>
   *   <li>If {@code Si} is the variable {@code X} with lower bound {@code L} and upper bound {@code
   *       U}, then {@code Ti} is a supertype of {@code L} and a subtype of {@code U}
   *   <li>{@code Si} is identical to {@code Ti}
   * </ol>
   *
   * <p>Furthermore, the matches are consistent: if a variable occurs in several {@code Si}, the
   * corresponding {@code Ti} bind it to the same type. For example, {@code Map<String, Integer>} is
   * not an instantiation of {@code Map<X, X>}, but {@code Map<String, String>} is.
   *
   * @param otherType the other {@link InstantiatedType}
   * @return true if this type is an instantiation of the other type, false otherwise
   * @see ReferenceType#isInstantiationOf(ReferenceType)
   */
  @Override
  public boolean isInstantiationOf(ReferenceType otherType) {
    if (!(otherType instanceof InstantiatedType) && super.isInstantiationOf(otherType)) {
      return true;
    }
    // 3 cases:  otherType is InstantiatedType, GenericClassType, or something else.
    // Recall that ParameterizedType's two subtypes are InstantiatedType and GenericClassType.

    if (otherType instanceof InstantiatedType) {
      InstantiatedType otherInstType = (InstantiatedType) otherType;
      Substitution substitution = instantiationBindings(otherInstType);
      if (substitution == null) {
        return false;
      }
      // As in getInstantiatingSubstitution, a type argument may not bind a type variable that a
      // generic-form enclosing type fixes:  Outer<T>.Inner<String> does not instantiate
      // Outer<T>.Inner<T>.
      List<TypeVariable> fixedEnclosingTypeParameters =
          getFixedEnclosingTypeParameters(otherInstType);
      if (mapsToOtherType(fixedEnclosingTypeParameters, substitution)) {
        return false;
      }
      // Also as in getInstantiatingSubstitution, each type argument is matched separately, so check
      // the bounds again, with all of the bindings:  for <A>, the member class Pair<P, Q>, and
      // <X extends A, Y extends X>, Outer<CharSequence>.Pair<String, StringBuilder> does not
      // instantiate Outer<A>.Pair<X, Y>, because StringBuilder is not a String.  A type variable
      // that the enclosing type fixes stands for itself in the bounds of the type variables that
      // the match binds, though the match does not map it:  for <A, X extends A>,
      // Outer<A>.Box<String> does not instantiate Outer<A>.Box<X>, because String is not known to
      // be a subtype of A.  Matching the type argument alone accepts String for X by choosing a
      // supertype of String for A.
      return bindingsSatisfyBounds(substitution.withFixed(fixedEnclosingTypeParameters));
    } else if (otherType instanceof GenericClassType) {
      GenericClassType otherGenClass = (GenericClassType) otherType;
      if (!this.getGenericClassType().equals(otherGenClass)) {
        return false;
      }
      // TODO: Ensure that a substitution exists.
      // This implementation incorrectly returns true for
      // isInstantiationOf("foo(Integer, String)", "foo(T,T)").
      return true;
    } else {
      // otherType is not a ParameterizedType (not an InstantiatedType or GenericClassType)
      if (super.isInstantiationOf(otherType)) {
        return true;
      }
      return false;
    }
  }

  /**
   * Returns the bindings of the type variables of the given type that make this type an
   * instantiation of it, as {@link #isInstantiationOf(ReferenceType)} defines it, or null if this
   * type is not an instantiation of it. The bindings from the enclosing type and from the type
   * arguments must be consistent: {@code Map<String, Integer>} is not an instantiation of {@code
   * Map<X, X>}, and {@code Outer<String, Integer>.Inner<Integer>} is not an instantiation of {@code
   * Outer<X, ?>.Inner<X>}. A type argument {@code ?} binds no type variable.
   *
   * @param otherInstType the other {@link InstantiatedType}
   * @return the bindings, or null if this type is not an instantiation of {@code otherInstType}
   */
  private @Nullable Substitution instantiationBindings(InstantiatedType otherInstType) {
    if (!this.getGenericClassType().equals(otherInstType.getGenericClassType())) {
      return null;
    }
    // The substitution that the enclosing type and the type arguments so far induce.
    Substitution substitution = Substitution.EMPTY;
    // For a member class, such as Outer<String>.Inner<Integer>, the enclosing type must also be
    // an instantiation.
    if (this.isMemberClass() && otherInstType.isMemberClass()) {
      // An enclosing type in declaration form, such as Outer<A, B> in Outer<A, B>.Inner<A>, can be
      // a GenericClassType in one type and an InstantiatedType in the other.  Comparing both as
      // InstantiatedTypes binds A even if the other enclosing type has a wildcard argument, as
      // Outer<String, ?> does.
      // Read both enclosing types before calling asInstantiatedType, which can invalidate the
      // Nullness Checker's knowledge that otherInstType.enclosingType is non-null.
      ClassOrInterfaceType thisEnclosingType = this.enclosingType;
      ClassOrInterfaceType otherEnclosingType = otherInstType.enclosingType;
      ClassOrInterfaceType thisEnclosing = asInstantiatedType(thisEnclosingType);
      ClassOrInterfaceType otherEnclosing = asInstantiatedType(otherEnclosingType);
      if (thisEnclosing instanceof InstantiatedType && otherEnclosing instanceof InstantiatedType) {
        // Unlike getInstantiatingSubstitution, this keeps the bindings of the other type arguments
        // of an enclosing type that has a wildcard argument, as Outer<X, ?> does.
        Substitution enclosingSubstitution =
            ((InstantiatedType) thisEnclosing)
                .instantiationBindings((InstantiatedType) otherEnclosing);
        if (enclosingSubstitution == null) {
          return null;
        }
        substitution = enclosingSubstitution;
      } else {
        if (!thisEnclosing.isInstantiationOf(otherEnclosing)) {
          return null;
        }
        if (otherEnclosing.isGeneric()) {
          Substitution enclosingSubstitution =
              thisEnclosing.getInstantiatingSubstitution(otherEnclosing);
          if (enclosingSubstitution == null) {
            // isInstantiationOf does not compare the bindings of the type arguments with one
            // another, so it accepts Outer<X, Y>.Middle as an instantiation of Outer<X, X>.Middle.
            return null;
          }
          substitution = enclosingSubstitution;
        }
      }
    }
    Substitution enclosingSubstitution = substitution;
    // For each type argument, the substitution that its own match produced, or null if the goal's
    // type argument has no type variables.
    List<@Nullable Substitution> argumentSubstitutions = new ArrayList<>(this.argumentList.size());
    for (int i = 0; i < this.argumentList.size(); i++) {
      TypeArgument thisTypeArg = this.argumentList.get(i);
      TypeArgument otherTypeArg = otherInstType.argumentList.get(i);
      Substitution contextSubst = null;
      if (!thisTypeArg.isInstantiationOfTypeArgument(otherTypeArg)) {
        contextSubst =
            argumentSubstitutionInContext(thisTypeArg, otherTypeArg, enclosingSubstitution);
        if (contextSubst == null) {
          return null;
        }
      }
      if (otherTypeArg.isGeneric()) {
        Substitution subst =
            contextSubst != null
                ? contextSubst
                : thisTypeArg.getInstantiatingSubstitution(otherTypeArg);
        if (subst == null || !substitution.isConsistentWith(subst)) {
          return null;
        }
        argumentSubstitutions.add(subst);
        substitution = substitution.extend(subst);
      } else {
        argumentSubstitutions.add(null);
      }
    }
    // As in getInstantiatingSubstitution, a type argument that matched without binding a type
    // variable must still match after another type argument binds it:  for <A>, the member class
    // Pair<P, Q>, and <X extends A>, Outer<CharSequence>.Pair<X, String> does not instantiate
    // Outer<A>.Pair<X, X>, though X matches X and String matches X, because [X := String] makes
    // the goal's first type argument String.
    for (int i = 0; i < this.argumentList.size(); i++) {
      Substitution argumentSubstitution = argumentSubstitutions.get(i);
      if (argumentSubstitution == null) {
        continue;
      }
      TypeArgument otherTypeArg = otherInstType.argumentList.get(i);
      if (bindsOtherVariable(otherTypeArg.getTypeParameters(), argumentSubstitution, substitution)
          && !isSameArgument(this.argumentList.get(i), otherTypeArg.substitute(substitution))) {
        return null;
      }
    }
    // Likewise, the enclosing type of the goal type must still match after a type argument binds
    // a type variable in it:  Outer<X>.Inner<String> does not instantiate Outer<X>.Inner<X>.
    if (this.isMemberClass() && otherInstType.isMemberClass()) {
      ClassOrInterfaceType thisEnclosingType = this.enclosingType;
      ClassOrInterfaceType goalEnclosingType = otherInstType.enclosingType;
      if (bindsOtherVariable(
              goalEnclosingType.getTypeParameters(), enclosingSubstitution, substitution)
          && !TypeVariable.areIdentical(
              thisEnclosingType, goalEnclosingType.substitute(substitution))) {
        return null;
      }
    }
    return substitution;
  }

  /**
   * Returns the substitution that makes {@code argument} an instantiation of {@code goalArgument},
   * a type variable, when the type variables in the bounds of {@code goalArgument} are instantiated
   * as {@code enclosingSubstitution}, the match of the enclosing types, maps them. Returns null if
   * {@code goalArgument} is not a type variable, if {@code enclosingSubstitution} is empty, or if
   * {@code argument} is not within those bounds. Matching the type argument alone does not use the
   * bindings of the enclosing types: for {@code <A>} of the enclosing class and {@code <X extends
   * A>}, {@code Outer<CharSequence>.Box<String>} instantiates {@code Outer<A>.Box<X>}, because the
   * match of the enclosing types binds {@code A} to {@code CharSequence}; but {@code String} alone
   * does not instantiate {@code X}, because {@code String} is not known to be a subtype of {@code
   * A}.
   *
   * @param argument a type argument of this type
   * @param goalArgument the corresponding type argument of the goal type
   * @param enclosingSubstitution the substitution that the match of the enclosing types produced
   * @return the substitution that maps {@code goalArgument} to {@code argument}, or null
   */
  private static @Nullable Substitution argumentSubstitutionInContext(
      TypeArgument argument, TypeArgument goalArgument, Substitution enclosingSubstitution) {
    if (enclosingSubstitution.isEmpty()
        || !(argument instanceof ReferenceArgument)
        || !(goalArgument instanceof ReferenceArgument)) {
      return null;
    }
    ReferenceType goalType = ((ReferenceArgument) goalArgument).getReferenceType();
    if (!(goalType instanceof TypeVariable)) {
      return null;
    }
    return ReferenceType.getInstantiatingSubstitutionInContext(
        ((ReferenceArgument) argument).getReferenceType(),
        (TypeVariable) goalType,
        enclosingSubstitution);
  }

  /**
   * Returns the {@link InstantiatedType} form of {@code type} if it is a {@link GenericClassType},
   * such as {@code Outer<T>} for the generic class {@code Outer}; otherwise returns {@code type}.
   *
   * @param type a type
   * @return {@code type}, as an {@link InstantiatedType} if it is a {@link GenericClassType}
   */
  private static ClassOrInterfaceType asInstantiatedType(ClassOrInterfaceType type) {
    return type instanceof GenericClassType ? ((GenericClassType) type).toInstantiatedType() : type;
  }

  @Override
  public @Nullable Substitution getInstantiatingSubstitution(ReferenceType goalType) {
    Substitution superResult = getInstantiatingSubstitutionforTypeVariable(this, goalType);
    if (superResult != null) {
      return superResult;
    }
    if (!goalType.isGeneric()) {
      return substitutionForNonGenericGoal(goalType);
    }
    if (goalType instanceof InstantiatedType
        && !this.getGenericClassType()
            .equals(((InstantiatedType) goalType).getGenericClassType())) {
      // The goal type is of another generic class, as for Child<Long> that extends
      // Outer<Integer>.Parent<String> and the goal type Outer<X>.Parent<Y>, or for
      // HashMap<String, String> and Map<T, Integer>.  Match the goal type against the supertype of
      // this type of the goal type's generic class, whose type arguments bind those of the goal
      // type.  A raw supertype, which getMatchingSupertype does not return, does not instantiate
      // the goal type.  The supertypes of a type with wildcard arguments are those of its capture
      // conversion:  for Child<?>, where Child<U> extends Outer<String>.Parent<U[]>, the supertype
      // is Outer<String>.Parent<CAP[]>, not Outer<String>.Parent<?[]>, which is not a type.
      GenericClassType goalClass = ((InstantiatedType) goalType).getGenericClassType();
      InstantiatedType source = this.hasWildcardArgument() ? this.applyCaptureConversion() : this;
      InstantiatedType supertype = source.getMatchingSupertype(goalClass);
      Substitution result =
          supertype == null ? null : supertype.getInstantiatingSubstitution(goalType);
      if (result == null && this.hasWildcardArgument()) {
        // A supertype that carries a wildcard argument unchanged matches a goal type with that
        // wildcard, which a capture variable does not match:  for Child<S> that extends
        // Outer<String>.Base<S>, the supertype of Child<? super Integer> is
        // Outer<String>.Base<? super Integer>, which binds X to String in
        // Outer<X>.Base<? super Integer>.  getMatchingSupertype captures a wildcard argument of
        // the enclosing type of this type, but not one of this type:  for Outer<T>.Derived<S> that
        // extends Base<S>, the supertype of Outer<?>.Derived<? super Integer> is
        // Outer<CAP>.Base<? super Integer>, which binds X to CAP in Outer<X>.Base<? super Integer>.
        InstantiatedType ownerCaptured = this.getMatchingSupertype(goalClass);
        result =
            ownerCaptured == null ? null : ownerCaptured.getInstantiatingSubstitution(goalType);
        if (result == null && this.isMemberClass() && enclosingType.hasWildcardArgument()) {
          // Likewise, a supertype that carries a wildcard argument of the enclosing type unchanged
          // matches a goal type with that wildcard, which a capture variable does not match:  for
          // Outer<T>.Child<S> that extends Pair<T, String>, the supertype of
          // Outer<?>.Child<? super Integer> that does not capture the enclosing type is
          // Pair<?, String>, which binds X to String in Pair<?, X>.
          InstantiatedType uncaptured = this.getMatchingSupertypeWithoutCapture(goalClass);
          result = uncaptured == null ? null : uncaptured.getInstantiatingSubstitution(goalType);
        }
      }
      return result;
    }
    Substitution substitution = super.getInstantiatingSubstitution(goalType);
    if (substitution == null) {
      // For example, the enclosing type of this member class does not match that of `goalType`.
      return null;
    }
    // For any other goal type, such as a GenericClassType or a member class of a superclass of this
    // type's class, super.getInstantiatingSubstitution has matched the goal type against this type
    // or a supertype of this type.
    if (!(goalType instanceof InstantiatedType)) {
      return substitution;
    }
    InstantiatedType otherInstType = (InstantiatedType) goalType;
    // The substitution that the match of the enclosing types produced.
    Substitution enclosingSubstitution = substitution;
    // For each type argument, the substitution that its own match produced, or null if the goal's
    // type argument has no type variables.
    List<@Nullable Substitution> argumentSubstitutions = new ArrayList<>(this.argumentList.size());
    for (int i = 0; i < this.argumentList.size(); i++) {
      TypeArgument thisTArg = this.argumentList.get(i);
      TypeArgument otherTArg = otherInstType.argumentList.get(i);
      if (!otherTArg.isGeneric()) {
        // A type argument with no type variables binds none, so it must match exactly.
        if (!thisTArg.equals(otherTArg)) {
          return null;
        }
        argumentSubstitutions.add(null);
        continue;
      }
      // A type argument is invariant, so it must instantiate the goal's type argument, as in
      // isInstantiationOf.  getInstantiatingSubstitution also matches a strict subtype, as it
      // matches Outer<String>.GenericSub<Integer> against Outer<String>.GenericInner<U>, but
      // List<Outer<String>.GenericSub<Integer>> does not instantiate
      // List<Outer<String>.GenericInner<U>>.
      Substitution subst = thisTArg.getInstantiatingSubstitution(otherTArg);
      if (subst == null) {
        subst = argumentSubstitutionInContext(thisTArg, otherTArg, enclosingSubstitution);
      }
      // A type variable can occur more than once, as in Map<X, X> or Outer<T>.Inner<T>; its
      // bindings must agree.  The substitutions conflict if they map a type variable to different
      // types, as for Pair<String, Integer> and Pair<K, K>, or as for an enclosing type and a type
      // argument that map a type variable differently, as for Outer<String>.Inner<Integer> and
      // Outer<U>.Inner<U>.  Then this type does not instantiate goalType.
      if (subst == null || !substitution.isConsistentWith(subst)) {
        return null;
      }
      // If applying `subst` to the goal's type argument yields this type's argument, then this
      // type's argument instantiates it.  Only otherwise is isInstantiationOfTypeArgument called:
      // it computes the substitution again for each nested type argument, so calling it for every
      // type argument would take time exponential in the depth of nesting, as for
      // List<List<...<String>>> and List<List<...<T>>>.
      if (!thisTArg.equals(otherTArg.substitute(subst))
          && !thisTArg.isInstantiationOfTypeArgument(otherTArg)) {
        return null;
      }
      argumentSubstitutions.add(subst);
      substitution = substitution.extend(subst);
    }
    // A type argument may not bind a type variable that a generic-form enclosing type fixes, as for
    // Outer<T>.GenericInner<String> and Outer<T>.GenericInner<T>:  the substitution would change
    // the enclosing type of goalType to Outer<String>.  The match of the enclosing types above is
    // reused, rather than computed again, which would take time exponential in the depth of
    // nesting.
    List<TypeVariable> fixedEnclosingTypeParameters =
        getFixedEnclosingTypeParameters(goalType, enclosingSubstitution);
    if (mapsToOtherType(fixedEnclosingTypeParameters, substitution)) {
      return null;
    }
    // A type argument that matched without binding a type variable, as X matches X, must still
    // match after another type argument binds that type variable:  Pair<X, String> does not
    // instantiate Pair<X, X>, though X matches X and String matches X, because the substitution
    // [X := String] makes the goal type Pair<String, String>.  This holds even if the type
    // argument bound other type variables:  Pair<Map<X, Integer>, String> does not instantiate
    // Pair<Map<X, Y>, X>, because [X := String, Y := Integer] makes the goal's first type argument
    // Map<String, Integer>.
    for (int i = 0; i < this.argumentList.size(); i++) {
      Substitution argumentSubstitution = argumentSubstitutions.get(i);
      if (argumentSubstitution == null) {
        continue;
      }
      TypeArgument otherTArg = otherInstType.argumentList.get(i);
      if (!bindsOtherVariable(otherTArg.getTypeParameters(), argumentSubstitution, substitution)) {
        continue;
      }
      TypeArgument thisTArg = this.argumentList.get(i);
      TypeArgument substituted = otherTArg.substitute(substitution);
      // The type variables that remain in the substituted goal argument are fixed:  each came from
      // a replacement, or is a goal type variable that nothing bound, which matched itself.  So the
      // substituted goal argument must be the same as this type's argument.  Matching them again
      // could bind a type variable that the returned substitution does not contain:  for
      // Pair<List<X>, Y> and Pair<List<X>, X>, the substitution [X := Y] makes the goal's first
      // type argument List<Y>, which List<X> instantiates only by binding Y to X.
      if (!isSameArgument(thisTArg, substituted)) {
        return null;
      }
    }
    // Likewise, the enclosing type of the goal type must still match after a type argument binds
    // a type variable in it:  Outer<X>.Inner<String> does not instantiate Outer<X>.Inner<X>, though
    // the enclosing types are equal, because [X := String] makes the goal's enclosing type
    // Outer<String>.
    if (this.isMemberClass() && otherInstType.isMemberClass()) {
      ClassOrInterfaceType thisEnclosingType = this.enclosingType;
      ClassOrInterfaceType goalEnclosingType = otherInstType.enclosingType;
      if (bindsOtherVariable(
          goalEnclosingType.getTypeParameters(), enclosingSubstitution, substitution)) {
        ClassOrInterfaceType substituted = goalEnclosingType.substitute(substitution);
        // As for the type arguments above, the type variables in the substituted enclosing type are
        // fixed, so it must be the same as this type's enclosing type.
        if (!TypeVariable.areIdentical(thisEnclosingType, substituted)) {
          return null;
        }
      }
    }
    // Each type argument is matched separately, so the bound of a type variable is checked before
    // the type variables in it are bound:  for Pair<String, Integer> and the goal type Pair<X, Y>,
    // where Y extends X, Integer is within the bound of Y if X can be Integer.  Check the bounds
    // again, with all of the bindings.  This also checks a match of a supertype of another class,
    // which the code above delegates to this one.  A type variable that the enclosing type fixes
    // stands for itself in the check, even though the substitution does not map it:  for
    // <A, X extends A>, Outer<A>.Box<String> does not instantiate Outer<A>.Box<X>, because String
    // is not known to be a subtype of A.
    if (!bindingsSatisfyBounds(substitution.withFixed(fixedEnclosingTypeParameters))) {
      return null;
    }
    return substitution;
  }

  /**
   * Returns true if {@code substitution} maps, to a type other than itself, one of the type
   * variables of a part of a goal type, such as a type argument or the enclosing type, that {@code
   * partSubstitution}, the match of that part alone, does not map. Then applying {@code
   * substitution} to that part can change it after its match.
   *
   * @param variables the type variables of a part of a goal type
   * @param partSubstitution the substitution that the match of that part produced
   * @param substitution the substitution that the match of the whole goal type produced
   * @return true if {@code substitution} binds one of {@code variables} that {@code
   *     partSubstitution} does not
   */
  private static boolean bindsOtherVariable(
      List<TypeVariable> variables, Substitution partSubstitution, Substitution substitution) {
    for (TypeVariable variable : variables) {
      if (partSubstitution.get(variable) != null) {
        continue;
      }
      ReferenceType type = substitution.get(variable);
      if (type != null && !sameType(type, variable)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if the given type arguments are the same, as determined by {@link
   * TypeVariable#areIdentical(TypeArgument, TypeArgument)}. That accepts equivalent representations
   * of a type, such as a {@link GenericClassType} and the equivalent {@link InstantiatedType} (see
   * {@link GenericClassType#toInstantiatedType()}), which are not equal. Unlike {@code equals}, it
   * distinguishes copies of a type variable with other bounds: for {@code <X, Y extends X>} and
   * {@code [X := String]}, the substituted goal argument {@code Y} is a copy whose bound is {@code
   * String}, which is not the same as {@code Y extends X}, because the substitution changes the
   * bound of the goal's {@code Y}.
   *
   * @param argument1 a type argument
   * @param argument2 a type argument
   * @return true if the type arguments are the same
   */
  private static boolean isSameArgument(TypeArgument argument1, TypeArgument argument2) {
    return TypeVariable.areIdentical(argument1, argument2);
  }

  /**
   * Returns true if each type variable that the given substitution maps to a type can be
   * instantiated by that type, with the other type variables instantiated as the substitution maps
   * them. A type variable in a replacement type, such as {@code T} in {@code List<T>}, stands for
   * itself: for {@code Pair<X, Y>} where {@code Y extends X}, the mapping {@code {X -> String, Y ->
   * List<T>}} violates the bound of {@code Y}.
   *
   * @param substitution a substitution
   * @return true if each type variable that {@code substitution} maps to a type is within its
   *     bounds under {@code substitution}
   */
  private static boolean bindingsSatisfyBounds(Substitution substitution) {
    for (TypeVariable variable : substitution.keySet()) {
      ReferenceType type = substitution.get(variable);
      if (type != null && !variable.canBeInstantiatedBy(type, substitution)) {
        return false;
      }
    }
    return true;
  }

  @Override
  public boolean isInterface() {
    return genericType.isInterface();
  }

  @Override
  public boolean isParameterized() {
    return true;
  }

  /**
   * Determines if this type is recursive in the sense that the type is the bound of its type
   * argument. So, should have a single type argument that is a subtype of this type.
   *
   * @return true if the type argument is a subtype of this type, false otherwise
   */
  public boolean isRecursiveType() {
    if (this.argumentList.size() > 1 || this.argumentList.get(0).hasWildcard()) {
      return false;
    }
    ReferenceType argType = ((ReferenceArgument) this.argumentList.get(0)).getReferenceType();
    return argType.isSubtypeOfOrEqualTo(this);
  }

  @Override
  public boolean isStatic() {
    return genericType.isStatic();
  }

  /**
   * {@inheritDoc}
   *
   * <p>Handles specific cases of supertypes of a parameterized type {@code C<T1,...,Tn>}
   * instantiating the generic type {@code C<F1,...,Fn>} by substitution &theta;{@code
   * =[F1:=T1,...,Fn:=Tn]} for which direct supertypes are:
   *
   * <ol>
   *   <li>{@code D<U1}&theta;{@code ,...,Uk}&theta;{@code >} where {@code D<U1,...,Uk>} is a
   *       supertype of {@code C<F1,...,Fn>}.
   *   <li>{@code C<S1,...,Sn>} where Si <i>contains</i> Ti (JLS section 4.5.1).
   *   <li>The rawtype {@code C}.
   *   <li>{@code Object} if generic form is interface with no interfaces as supertypes.
   * </ol>
   *
   * <p>In addition, as for the rawtype, this type is a subtype of the generic form of its class,
   * such as {@code List<E>} or {@code Outer<T>.Inner<U>} where {@code E}, {@code T}, and {@code U}
   * are the type parameters of their classes. Java has no such rule, and it makes this relation not
   * transitive. For example, {@code Outer<String>.Inner<Integer>} is a subtype of the generic form
   * {@code Outer<T>.Inner<U>}, which is a subtype of {@code Outer<T>.Inner<?>} because {@code ?}
   * contains {@code U}; but {@code Outer<String>.Inner<Integer>} is not a subtype of {@code
   * Outer<T>.Inner<?>}, because {@code Outer<String>} is not a subtype of {@code Outer<T>}.
   * Likewise, {@code List<String>} is a subtype of {@code List<E>}, which is a subtype of {@code
   * List<? extends E>}, but {@code List<String>} is not a subtype of {@code List<? extends E>}.
   */
  @Override
  public boolean isSubtypeOfOrEqualTo(Type otherType) {
    // first and second clauses
    if (otherType instanceof InstantiatedType) {
      InstantiatedType otherInstantiatedType = (InstantiatedType) otherType;
      if (Subtyping.isSubtypeOrEqual(this, otherInstantiatedType, Substitution.EMPTY)) {
        return true;
      }
      // As for the rawtype (see NonParameterizedType.isSubtypeOfOrEqualTo), a parameterized type
      // is also a subtype of the generic form of its class, and of the generic form of the class
      // of each of its parameterized supertypes.
      if (otherInstantiatedType.isGenericForm()
          && (otherType.runtimeClassIs(this.getRuntimeClass())
              || this.getMatchingSupertype(otherInstantiatedType.getGenericClassType()) != null)) {
        return true;
      }
      // No other rule below applies to another instantiation of the same class.
      if (otherType.runtimeClassIs(this.getRuntimeClass())) {
        return false;
      }
    }

    // Every reference type is a subtype of Object.  Test it before capture conversion, which
    // resolves the bounds of the type parameters of the class; a bound can name a class that is
    // absent at run time, as for `Job<T extends Missing>` and the type Job<?>.
    if (otherType.isObject()) {
      return true;
    }

    // wildcard clause
    if (this.hasWildcardArgument()) { // JLS 4.10.2
      // As for Object, a type that is the only type of its class, such as a non-generic class,
      // constrains no type arguments, so it is a supertype of this type exactly if its class is a
      // superclass or superinterface of this type's class.  Test it before capture conversion, for
      // the same reason:  MissingBoundChild<?>, where
      // `MissingBoundChild<X extends Missing> extends Plain`, is a subtype of Plain.
      if (otherType instanceof ClassOrInterfaceType
          && ((ClassOrInterfaceType) otherType).isOnlyTypeOfItsClass()) {
        return otherType.getRuntimeClass().isAssignableFrom(this.getRuntimeClass());
      }
      // A type with wildcard arguments is a subtype of whatever its capture is a subtype of.  The
      // supertypes of this type itself would have wildcards as nested type arguments:  for
      // `Nested<T> extends ArrayList<List<T>>`, the superclass of `Nested<?>` would be
      // `ArrayList<List<?>>`, but `Nested<?>` is not a subtype of `List<List<?>>`.
      return this.applyCaptureConversion().isSubtypeOfOrEqualTo(otherType);
    }

    // otherType can be a member class of a parameterized type, such as `Outer<String>.Inner`, which
    // is parameterized through its enclosing type but is not an InstantiatedType, so the clauses
    // above do not apply to it.  ClassOrInterfaceType.isSubtypeOfOrEqualTo compares the supertype
    // of this type that is of that class with `otherType` by containment of the enclosing types.
    // For example, a generic subclass of `Outer<Integer>.Inner` is a subtype of
    // `Outer<? extends Number>.Inner`, but not of `Outer<Long>.Inner`.  A member interface is
    // static, so it has no parameterized enclosing type to compare.
    if (super.isSubtypeOfOrEqualTo(otherType)) {
      return true;
    }

    // The superclass check above compares types for equality, so it does not find a supertype of
    // the same member class whose enclosing type is contained in that of `otherType`:  for
    // `class Sub<U> extends Outer<String>.Inner`, Sub<Integer> is a subtype of Outer<?>.Inner but
    // not of Outer<Integer>.Inner.  NonParameterizedType.isSubtypeOfOrEqualTo compares the
    // enclosing types of two types of the same member class.
    if (otherType instanceof NonParameterizedType
        && ((NonParameterizedType) otherType).isMemberClass()
        && !otherType.runtimeClassIs(this.getRuntimeClass())
        && otherType.getRuntimeClass().isAssignableFrom(this.getRuntimeClass())) {
      for (ClassOrInterfaceType supertype : this.getSupertypesStrict()) {
        if (supertype.runtimeClassIs(otherType.getRuntimeClass())
            && supertype.isSubtypeOfOrEqualTo(otherType)) {
          return true;
        }
      }
    }

    // The supertypes of a rawtype are erasures, so this is true for a parameterized `otherType`
    // only if `otherType` is the generic form of this type's class.
    return this.getRawtype().isSubtypeOfOrEqualTo(otherType);
  }

  @Override
  public NonParameterizedType getRawtype() {
    return genericType.getRawtype();
  }
}
