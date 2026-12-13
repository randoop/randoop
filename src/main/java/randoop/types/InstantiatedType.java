package randoop.types;

import java.lang.reflect.Modifier;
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
      // other types.  Converting it again would change its bounds in place, which would also
      // change every other type that contains it.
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
  public ClassOrInterfaceType getSuperclass() {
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
    for (TypeArgument argument : argumentList) {
      if (argument.hasWildcard()) {
        return true;
      }
    }
    return super.hasWildcard();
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

  @Override
  public boolean isAssignableFrom(Type otherType) {
    if (super.isAssignableFrom(otherType)) {
      return true;
    }

    // unchecked conversion
    return otherType.isRawtype() && otherType.runtimeClassIs(this.getRuntimeClass());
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
      return instantiationBindings((InstantiatedType) otherType) != null;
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
          // The substitution can be null though the enclosing type is an instantiation, as for an
          // enclosing type with a wildcard argument.  Then only the type arguments are checked.
          // That is sound only if the type arguments do not mention a type variable of the
          // enclosing type:  Outer<? extends Number>.Inner<String> is not an instantiation of
          // Outer<T>.Inner<T>, though String is an instantiation of T.
          if (enclosingSubstitution != null) {
            substitution = enclosingSubstitution;
          } else {
            List<TypeVariable> enclosingVariables = otherEnclosing.getTypeParameters();
            for (TypeArgument otherTypeArg : otherInstType.argumentList) {
              for (TypeVariable variable : otherTypeArg.getTypeParameters()) {
                if (enclosingVariables.contains(variable)) {
                  return null;
                }
              }
            }
          }
        }
      }
    }
    for (int i = 0; i < this.argumentList.size(); i++) {
      TypeArgument thisTypeArg = this.argumentList.get(i);
      TypeArgument otherTypeArg = otherInstType.argumentList.get(i);
      if (!thisTypeArg.isInstantiationOfTypeArgument(otherTypeArg)) {
        return null;
      }
      if (otherTypeArg.isGeneric()) {
        Substitution subst = thisTypeArg.getInstantiatingSubstitution(otherTypeArg);
        if (subst == null || !substitution.isConsistentWith(subst)) {
          return null;
        }
        substitution = substitution.extend(subst);
      }
    }
    return substitution;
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
        // Outer<X>.Base<? super Integer>.
        InstantiatedType uncaptured = this.getMatchingSupertype(goalClass);
        result = uncaptured == null ? null : uncaptured.getInstantiatingSubstitution(goalType);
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
    // which the code above delegates to this one.
    if (!bindingsSatisfyBounds(substitution)) {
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
   * Returns true if the given type arguments are the same: equal, or reference arguments whose
   * types are identical, as determined by {@link TypeVariable#areIdentical(ReferenceType,
   * ReferenceType)}. The latter accepts equivalent representations of a type, such as a {@link
   * GenericClassType} and the equivalent {@link InstantiatedType} (see {@link
   * GenericClassType#toInstantiatedType()}), which are not equal.
   *
   * @param argument1 a type argument
   * @param argument2 a type argument
   * @return true if the type arguments are the same
   */
  private static boolean isSameArgument(TypeArgument argument1, TypeArgument argument2) {
    if (argument1.equals(argument2)) {
      return true;
    }
    return argument1 instanceof ReferenceArgument
        && argument2 instanceof ReferenceArgument
        && TypeVariable.areIdentical(
            ((ReferenceArgument) argument1).getReferenceType(),
            ((ReferenceArgument) argument2).getReferenceType());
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
    if (otherType instanceof InstantiatedType) {
      InstantiatedType otherInstantiatedType = (InstantiatedType) otherType;

      // second clause: rawtype same and parameters S_i of otherType contains T_i of this
      if (otherType.runtimeClassIs(this.getRuntimeClass())) {
        // The enclosing type is part of the parameterization:  for example,
        // `Outer<String>.Inner<Integer>` is not a subtype of `Outer<Number>.Inner<Integer>`, and
        // `Outer<String>.Inner<Integer>` is not a subtype of `Outer<Long>.Inner<? extends Number>`.
        if (!this.enclosingTypeIsSubtypeOf(otherInstantiatedType)) {
          // As for the rawtype (see NonParameterizedType.isSubtypeOfOrEqualTo), a parameterized
          // type is a subtype of the generic form of its class, as Outer<String>.Inner<Integer> is
          // of Outer<T>.Inner<E>.
          return otherInstantiatedType.isGenericForm();
        }
        if (this.typeArgumentsAreContainedBy(otherInstantiatedType)) {
          return true;
        }
        // JLS 4.10.2:  a type with wildcard type arguments is a subtype of the types whose type
        // arguments contain the type arguments of its capture conversion.  Capture conversion
        // incorporates the bounds of the type parameters into the capture variables.
        // typeArgumentsAreContainedBy also compares the enclosing types, so a wildcard argument of
        // an enclosing type matters too:  for O<T extends Number>, the capture conversion of
        // O<?>.I<String> is O<CAP>.I<String>, where CAP extends Number, so it is a subtype of
        // O<? extends Number>.I<String>.
        if (this.hasWildcardArgument()
            && this.applyCaptureConversion().typeArgumentsAreContainedBy(otherInstantiatedType)) {
          return true;
        }
        // As for the rawtype (see NonParameterizedType.isSubtypeOfOrEqualTo), a parameterized type
        // is also a subtype of the generic form of its class.
        return otherInstantiatedType.isGenericForm();
      }

      // first clause, combined with the second:  the supertype with the same rawtype as otherType
      // is a subtype of otherType if the type arguments of otherType contain its type arguments,
      // as List<String> is a subtype of Collection<?> because Collection<String> is.
      // As in Subtyping.isSubtypeOrEqual, a type with wildcard arguments is captured before its
      // supertype is found:  if C<T> implements Supplier<List<T>>, then the supertype of C<?> is
      // Supplier<List<CAP>>, not Supplier<List<?>>, which substituting the wildcard would give.
      InstantiatedType source = this.hasWildcardArgument() ? this.applyCaptureConversion() : this;
      InstantiatedType superType =
          source.getMatchingSupertype(otherInstantiatedType.getGenericClassType());
      if (superType != null) {
        // getMatchingSupertype returns an instantiation of otherType's generic class, so the
        // recursive call uses the second clause above, which checks type-argument containment, and
        // does not recurse further.  For example, List<String> is a subtype of
        // Collection<? extends CharSequence> because its supertype Collection<String> is, and
        // Collection<Integer> is a subtype of Collection<? extends Number>.
        assert superType.runtimeClassIs(otherType.getRuntimeClass())
            : "superType " + superType + " does not match " + otherType;
        if (superType.isSubtypeOfOrEqualTo(otherType)) {
          return true;
        }
      }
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

    // wildcard clause
    if (this.hasWildcardArgument()) { // JLS 4.10.2
      // old note says this has to be tested first
      return this.applyCaptureConversion().isSubtypeOfOrEqualTo(otherType);
    }

    // The supertypes of a rawtype are erasures, so this is true for a parameterized `otherType`
    // only if `otherType` is the generic form of this type's class.
    return this.getRawtype().isSubtypeOfOrEqualTo(otherType);
  }

  /**
   * Returns true if the given enclosing type is a subtype of, or equal to, the other enclosing
   * type, which is of the same class. An enclosing type that declares no type parameters, such as
   * {@code Middle} in {@code Outer<String>.Middle.Inner<Integer>}, is compared through its own
   * enclosing type, so that, for example, {@code Outer<String>.Middle} is a subtype of {@code
   * Outer<?>.Middle} but not of {@code Outer<Long>.Middle}.
   *
   * @param enclosing an enclosing type
   * @param otherEnclosing an enclosing type of the same class as {@code enclosing}
   * @return true if {@code enclosing} is a subtype of, or equal to, {@code otherEnclosing}
   */
  private static boolean isEnclosingSubtype(
      ClassOrInterfaceType enclosing, ClassOrInterfaceType otherEnclosing) {
    if (enclosing instanceof NonParameterizedType
        && otherEnclosing instanceof NonParameterizedType
        && enclosing.runtimeClassIs(otherEnclosing.getRuntimeClass())
        && enclosing.isMemberClass()
        && otherEnclosing.isMemberClass()) {
      return isEnclosingSubtype(enclosing.enclosingType, otherEnclosing.enclosingType);
    }
    // An enclosing type in declaration form, such as Outer<T> in Outer<T>.Inner<String>, is a
    // GenericClassType, as setEnclosingType represents it, and
    // GenericClassType.isSubtypeOfOrEqualTo treats it as a raw type, which is a subtype of
    // Outer<? extends Number>.  Compare its type arguments instead, as for the InstantiatedType
    // Outer<T>.
    if (enclosing instanceof GenericClassType) {
      enclosing = ((GenericClassType) enclosing).toInstantiatedType();
    }
    return enclosing.isSubtypeOfOrEqualTo(otherEnclosing);
  }

  /**
   * Returns true if the enclosing type of this type is a subtype of the enclosing type of {@code
   * otherType}. As in {@link #equals}, a missing enclosing type is equivalent to the generic form
   * of the enclosing class, such as {@code Outer<T>}. So this method returns true if the enclosing
   * type of {@code otherType} is missing or is in generic form, and it treats a missing enclosing
   * type of this type as the generic form.
   *
   * @param otherType an instantiation of the same generic class as this type
   * @return true if the enclosing type of this type is a subtype of that of {@code otherType}
   */
  private boolean enclosingTypeIsSubtypeOf(InstantiatedType otherType) {
    ClassOrInterfaceType otherEnclosingType = otherType.constrainingEnclosingType();
    if (otherEnclosingType == null) {
      return true;
    }
    ClassOrInterfaceType thisEnclosingType = this.enclosingType;
    if (thisEnclosingType == null) {
      // otherType has an enclosing type, and it has the same class as this type, so this type's
      // class has an enclosing class.
      Class<?> enclosingClass = getRuntimeClass().getEnclosingClass();
      assert enclosingClass != null : "@AssumeAssertion(nullness): otherType has an enclosing type";
      thisEnclosingType = ClassOrInterfaceType.forClass(enclosingClass);
    }
    // If thisEnclosingType is in generic form, such as Outer<T>, its type arguments are its own
    // type parameters, so it is a subtype of otherEnclosingType if each type argument of
    // otherEnclosingType contains the corresponding type parameter, as for Outer<T> and Outer<?>.
    // Subtyping compares the type arguments of the enclosing types through a non-generic enclosing
    // level, as for O<String>.M.I<Integer> and O<? extends CharSequence>.M.I<Integer>, where M is a
    // member class of O<T> that declares no type parameters.
    // NonParameterizedType.isSubtypeOfOrEqualTo would compare O<String>.M and
    // O<? extends CharSequence>.M by equality.  isEnclosingSubtype compares a generic-form
    // enclosing type, such as Outer<T>, by its type arguments, and compares an enclosing type that
    // declares no type parameters, such as Middle in Outer<String>.Middle.Inner<Integer>, through
    // its own enclosing type.
    return Subtyping.isSubtypeOrEqual(thisEnclosingType, otherEnclosingType)
        || isEnclosingSubtype(thisEnclosingType, otherEnclosingType);
  }

  /**
   * Returns true if each type argument of {@code otherType} contains the corresponding type
   * argument of this type, including the type arguments of the enclosing types of member classes,
   * if both are recorded. {@code otherType} must be an instantiation of the same generic class as
   * this type.
   *
   * @param otherType an instantiation of the same generic class as this type
   * @return true if each type argument of {@code otherType} contains that of this type
   */
  @SuppressWarnings("ReferenceEquality") // a shared owner object contains itself
  private boolean typeArgumentsAreContainedBy(InstantiatedType otherType) {
    List<TypeArgument> otherTypeArguments = otherType.getTypeArguments();
    assert otherTypeArguments.size() == argumentList.size();
    for (int i = 0; i < argumentList.size(); i++) {
      if (!otherTypeArguments.get(i).contains(argumentList.get(i))) {
        return false;
      }
    }
    // For a member class of a generic class, Outer<String>.Inner<Integer> is not a subtype of
    // Outer<Number>.Inner<Integer>.  An enclosing class that declares no type parameters, as
    // Middle in Outer<String>.Middle.Inner<Integer>, is skipped, as in
    // Subtyping.argumentsContained.
    ClassOrInterfaceType enclosing = this;
    ClassOrInterfaceType otherEnclosing = otherType;
    // The two types have the same class, and so do their enclosing types.
    Class<?> runtimeClass = getRuntimeClass();
    while (runtimeClass.isMemberClass() && !Modifier.isStatic(runtimeClass.getModifiers())) {
      runtimeClass = runtimeClass.getDeclaringClass();
      assert runtimeClass != null
          : "@AssumeAssertion(nullness): a member class has a declaring class";
      // An owner contains itself.  Stopping here also avoids materializing a shared
      // GenericClassType
      // owner, whose type parameters can have bounds that name a class absent at run time.
      if (enclosing.enclosingType == otherEnclosing.enclosingType) {
        return true;
      }
      // An owner type in declaration form, as Outer<T> in Outer<T>.Inner<Integer>, has type
      // arguments too:  its own type parameters, which stand for themselves.  A missing enclosing
      // type is equivalent to the declaration form, as in equals.
      enclosing = declarationFormOwner(enclosing.enclosingType, runtimeClass);
      otherEnclosing = declarationFormOwner(otherEnclosing.enclosingType, runtimeClass);
      if (enclosing instanceof InstantiatedType && otherEnclosing instanceof InstantiatedType) {
        return ((InstantiatedType) enclosing)
            .typeArgumentsAreContainedBy((InstantiatedType) otherEnclosing);
      }
    }
    return true;
  }

  /**
   * Returns {@code enclosingType}, or the generic form of {@code enclosingClass} if {@code
   * enclosingType} is null. Returns a {@link GenericClassType} as an instantiated type whose type
   * arguments are its own type parameters, as {@code Outer<T>} for an owner type in declaration
   * form.
   *
   * @param enclosingType the enclosing type of a member class, or null if it is not recorded
   * @param enclosingClass the class of {@code enclosingType}
   * @return {@code enclosingType}, or the generic form of {@code enclosingClass}, as an {@link
   *     InstantiatedType} if it is generic
   */
  private static ClassOrInterfaceType declarationFormOwner(
      @Nullable ClassOrInterfaceType enclosingType, Class<?> enclosingClass) {
    ClassOrInterfaceType result =
        enclosingType != null ? enclosingType : ClassOrInterfaceType.forClass(enclosingClass);
    if (result instanceof GenericClassType) {
      GenericClassType genericClass = (GenericClassType) result;
      // The constructor gives the result the enclosing type of genericClass.
      return new InstantiatedType(genericClass, genericClass.getTypeArguments());
    }
    return result;
  }

  @Override
  public NonParameterizedType getRawtype() {
    return genericType.getRawtype();
  }
}
