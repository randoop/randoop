package randoop.types;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.CollectionsPlume;

/**
 * Represents the type of a generic class. The type parameters are all type variables. Related to
 * concrete {@link InstantiatedType} by instantiating with a {@link Substitution}.
 */
public class GenericClassType extends ParameterizedType {

  /** The rawtype of the generic class. */
  private final Class<?> rawType;

  /**
   * The type parameters that the generic class declares, not including those of an enclosing class.
   * Null until first needed: computing them computes their bounds, which may refer to this class,
   * as in {@code Builder<T extends Builder<?>>}. Computing them in the constructor would recurse
   * infinitely for such a class.
   */
  private @MonotonicNonNull List<TypeVariable> directTypeParameters;

  /**
   * Creates a {@link GenericClassType} for the given raw type.
   *
   * <p>The type parameters are computed when they are first needed, not here. Computing the bound
   * of a type parameter can create this generic class type, as for {@code class Outer<T extends
   * Outer<?>.Inner>} or {@code class Node<T extends Node<?>>}. If this constructor computed the
   * type parameters, then {@link ParameterizedType#forClass(Class)} would recurse without end:
   * computing the bound of {@code T} would construct this type again, because the cache does not
   * yet contain it, and constructing it would compute the bound of {@code T} again, because {@link
   * TypeVariable#forType(java.lang.reflect.Type)} does not yet cache {@code T}.
   *
   * @param rawType the {@code Class} raw type
   */
  /*package*/ GenericClassType(Class<?> rawType) {
    super();
    this.rawType = rawType;
    Class<?> enclosingClass = rawType.getEnclosingClass();
    if (enclosingClass != null) {
      this.enclosingType = ClassOrInterfaceType.forClass(enclosingClass);
    }
  }

  /**
   * Returns the type parameters that this generic class declares, computing them if necessary.
   * Unlike {@link #getTypeParameters()}, the result omits the type parameters of enclosing classes.
   * For example, for {@code Outer<T>.Inner<U>}, the result is {@code [U]}.
   *
   * @return the type parameters that this generic class declares
   */
  /*package*/ List<TypeVariable> directTypeParameters() {
    if (directTypeParameters != null) {
      return directTypeParameters;
    }
    List<TypeVariable> result =
        CollectionsPlume.mapList(TypeVariable::forType, rawType.getTypeParameters());
    // Within the construction of a type variable, as for `class Node<T extends Node<?>>`, the
    // result can contain a type variable whose bound is not yet set.  If the construction fails,
    // that type variable is discarded.  So cache the result only once no construction is in
    // progress; a later call then returns the type variables that TypeVariable.forType published.
    if (!TypeVariable.isConstructionInProgress()) {
      directTypeParameters = result;
    }
    return result;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Checks that the rawtypes are the same. This is sufficient since the type parameters and
   * their bounds can be reconstructed from the Class object. Also, parameters can be distinct
   * depending on how this object is constructed.
   *
   * @return true if two generic classes have the same rawtype, false otherwise
   */
  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof GenericClassType)) {
      return false;
    }
    GenericClassType t = (GenericClassType) obj;
    return this.rawType.equals(t.rawType);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(rawType);
  }

  /**
   * Instantiates this generic class using the substitution to replace the type parameters.
   *
   * @param substitution the type substitution
   * @return a {@link ParameterizedType} instantiating this generic class by the given substitution
   */
  @Override
  public InstantiatedType substitute(Substitution substitution) {
    // A type parameter that the substitution does not map, or maps to itself, stays, but the
    // substitution applies to its bounds:  for Outer<A, B extends A> and A := Number, the result is
    // Outer<Number, B>, where B has the bound Number.
    List<TypeArgument> argumentList =
        CollectionsPlume.mapList(
            (TypeVariable variable) -> TypeArgument.forType(variable.substitute(substitution)),
            directTypeParameters());
    return (InstantiatedType)
        substitute(substitution, new InstantiatedType(new GenericClassType(rawType), argumentList));
  }

  /**
   * {@inheritDoc}
   *
   * <p>Returns this type: it has no wildcards, and neither has its enclosing type, which the
   * constructor sets to the type of the enclosing class.
   */
  @Override
  public GenericClassType applyCaptureConversion() {
    return this;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Note that this method uses {@code Class.getInterfaces()} and does not preserve the
   * relationship between the type parameters of a class and its interfaces, and should not be used
   * when finding supertypes of types represented as {@link InstantiatedType} objects.
   */
  @Override
  public List<ClassOrInterfaceType> getInterfaces() {
    return CollectionsPlume.mapList(ClassOrInterfaceType::forClass, rawType.getInterfaces());
  }

  /**
   * Returns the directly-implemented interface types for this generic class type, instantiated by
   * the given type {@link Substitution}.
   *
   * <p><i>This method is not public.</i> It is used when finding the interfaces of an {@link
   * InstantiatedType} using {@link InstantiatedType#getInterfaces()}, where it is important that
   * the relationship between type variables is preserved. The reflection method {@code
   * Class.getGenericInterfaces()} ensures the type variable objects are the same from a class to
   * its interfaces, which allows the use of the same substitution for both types.
   *
   * @param substitution the type substitution
   * @return the list of instantiated directly-implemented interface types of this type
   */
  /*package*/ List<ClassOrInterfaceType> getInterfaces(Substitution substitution) {
    return CollectionsPlume.mapList(
        (java.lang.reflect.Type type) ->
            substituteIntoSupertype(ClassOrInterfaceType.forType(type), substitution),
        rawType.getGenericInterfaces());
  }

  @Override
  public GenericClassType getGenericClassType() {
    return this;
  }

  /**
   * Returns this type, the generic form of its class, represented as an {@link InstantiatedType}:
   * its type arguments are the type parameters that this class declares, and its enclosing type is
   * that of this type. Unlike this type, whose {@link #getSuperclass()} and {@link
   * #getInterfaces()} are erased, the result has the supertypes that the class declares: for {@code
   * class Child<X> extends Parent<String>}, the superclass of the result is {@code Parent<String>}.
   *
   * @return this type, represented as an {@link InstantiatedType}
   */
  /*package*/ InstantiatedType toInstantiatedType() {
    InstantiatedType result = new InstantiatedType(this, getTypeArguments());
    result.setEnclosingType(enclosingType);
    return result;
  }

  /**
   * {@inheritDoc}
   *
   * <p>If {@code goalType} is an {@link InstantiatedType} of the class of this type, such as {@code
   * Outer<X>} for this type {@code Outer<T>}, then matches the type arguments of {@code goalType}
   * against those of this type, the type parameters of its class, as for the equivalent {@link
   * InstantiatedType} (see {@link #toInstantiatedType()}). The result maps {@code X} to {@code T}.
   * This type can be the enclosing type of a member class, as for {@code Outer<T>.Inner<Integer>},
   * because {@link ClassOrInterfaceType#setEnclosingType} represents an enclosing type that is the
   * generic form of its class as a {@link GenericClassType}.
   */
  @Override
  public @Nullable Substitution getInstantiatingSubstitution(ReferenceType goalType) {
    if (goalType instanceof InstantiatedType && goalType.runtimeClassIs(rawType)) {
      return toInstantiatedType().getInstantiatingSubstitution(goalType);
    }
    return super.getInstantiatingSubstitution(goalType);
  }

  /**
   * {@inheritDoc}
   *
   * <p>If {@code otherType} is an {@link InstantiatedType} of the class of this type, then compares
   * it with the equivalent {@link InstantiatedType} (see {@link #toInstantiatedType()}), as {@link
   * #getInstantiatingSubstitution} does. For example, {@code Outer<T>} is an instantiation of
   * {@code Outer<X>}.
   */
  @Override
  public boolean isInstantiationOf(ReferenceType otherType) {
    if (otherType instanceof InstantiatedType && otherType.runtimeClassIs(rawType)) {
      return toInstantiatedType().isInstantiationOf(otherType);
    }
    return super.isInstantiationOf(otherType);
  }

  @Override
  public Class<?> getRuntimeClass() {
    return rawType;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Note that this method uses {@code Class.getSuperclass()} and does not preserve the
   * relationship between the type parameters of a class and its superclass, and should not be used
   * when finding supertypes of types represented as {@link InstantiatedType} objects.
   */
  @Override
  public @Nullable ClassOrInterfaceType getSuperclass() {
    Class<?> superclass = rawType.getSuperclass();
    return superclass == null ? null : ClassOrInterfaceType.forClass(superclass);
  }

  /**
   * Returns the superclass type for this generic class type instantiated by the given type {@link
   * Substitution}.
   *
   * <p><i>This method is not public.</i> It is used when finding the superclass of an {@link
   * InstantiatedType} using {@link InstantiatedType#getSuperclass()}, where it is important that
   * the relationship between type variables is preserved. The reflection method {@code
   * Class.getGenericSuperclass()} ensures the type variable objects are the same from subclass to
   * superclass, which allows the use of the same substitution for both types.
   *
   * @param substitution the type substitution
   * @return the instantiated type
   */
  /*package*/ ClassOrInterfaceType getSuperclass(Substitution substitution) {
    java.lang.reflect.Type superclass = this.rawType.getGenericSuperclass();
    if (superclass == null) {
      return JavaTypes.OBJECT_TYPE;
    }
    return substituteIntoSupertype(ClassOrInterfaceType.forType(superclass), substitution);
  }

  /**
   * Returns the given declared supertype, with the given substitution applied. The substitution can
   * map a type parameter of the declaring class, or of a class that encloses it, to a wildcard, as
   * for the supertypes of {@code C<?>} or of {@code Outer<?>.Inner}. A type argument of the
   * supertype that is such a type parameter becomes the wildcard: for {@code C<X> extends
   * ArrayList<X>}, the superclass of {@code C<?>} is {@code ArrayList<?>}. A type argument that
   * mentions such a type parameter but is not one becomes a wildcard bounded by an upward
   * projection of the argument: for {@code C<X> extends ArrayList<List<X>>}, the superclass of
   * {@code C<?>} is {@code ArrayList<? extends List<?>>}, and for {@code C<X> extends
   * ArrayList<X[]>}, it is {@code ArrayList<? extends Object[]>}.
   *
   * <p>Substituting the wildcard into such a type argument would yield {@code ArrayList<?[]>},
   * which is not a type, or {@code ArrayList<List<?>>}, which is not a supertype of {@code C<?>}.
   * The supertypes of {@code C<?>} are those of its capture conversion {@code C<CAP>}, such as
   * {@code ArrayList<List<CAP>>}, which is a subtype of {@code ArrayList<? extends List<?>>} but
   * not of {@code ArrayList<List<?>>}.
   *
   * @param supertype a supertype of a class, as declared, such as {@code ArrayList<X[]>}
   * @param substitution a substitution for the type parameters of the class that declares {@code
   *     supertype} and of the classes that enclose it, which can map them to wildcards
   * @return {@code supertype} with {@code substitution} applied
   */
  /*package*/ static ClassOrInterfaceType substituteIntoSupertype(
      ClassOrInterfaceType supertype, Substitution substitution) {
    Set<TypeVariable> wildcardVariables = new HashSet<>();
    for (TypeVariable variable : substitution.keySet()) {
      if (substitution.get(variable) instanceof WildcardType) {
        wildcardVariables.add(variable);
      }
    }
    if (wildcardVariables.isEmpty()) {
      return supertype.substitute(substitution);
    }
    return projectUpward(supertype, substitution, wildcardVariables, new HashSet<>());
  }

  /**
   * Returns a supertype of the given type with the given substitution applied, where the
   * substitution maps each of the given type variables to a wildcard. The result is the type with
   * the substitution applied, except that each type argument, of the type or of an enclosing type,
   * that mentions one of the variables but is not one of them becomes a wildcard, as for {@link
   * #projectArgument}. For example, for {@code Map<X, List<X>>} and {@code [X := ?]}, returns
   * {@code Map<?, ? extends List<?>>}.
   *
   * <p>This approximates the upward projection of JLS section 4.10.5, applied to the type with the
   * substitution's wildcards captured. The approximation can be less precise; see {@link
   * #projectUpward(ReferenceType, Substitution, Set, Set)}.
   *
   * @param type a class or interface type
   * @param substitution a substitution that maps each of {@code variables} to a wildcard
   * @param variables type variables
   * @param boundsInProgress type variables whose declared bounds are being projected, as for {@link
   *     #projectUpward(ReferenceType, Substitution, Set, Set)}
   * @return a supertype of {@code type} with {@code substitution} applied
   */
  private static ClassOrInterfaceType projectUpward(
      ClassOrInterfaceType type,
      Substitution substitution,
      Set<TypeVariable> variables,
      Set<TypeVariable> boundsInProgress) {
    if (!mentionsAny(type, variables)) {
      return type.substitute(substitution);
    }
    ClassOrInterfaceType result;
    if (type instanceof InstantiatedType) {
      InstantiatedType instantiatedType = (InstantiatedType) type;
      List<TypeArgument> arguments = new ArrayList<>();
      for (TypeArgument argument : instantiatedType.getTypeArguments()) {
        arguments.add(projectArgument(argument, substitution, variables, boundsInProgress));
      }
      result = new InstantiatedType(instantiatedType.getGenericClassType(), arguments);
    } else if (type instanceof NonParameterizedType) {
      result = new NonParameterizedType(type.getRuntimeClass());
    } else {
      return type.substitute(substitution);
    }
    if (type.isMemberClass()) {
      result.setEnclosingType(
          projectUpward(type.enclosingType, substitution, variables, boundsInProgress));
    }
    return result;
  }

  /**
   * Returns a type argument that contains the given type argument with the given substitution
   * applied, where the substitution maps each of the given type variables to a wildcard. A type
   * argument that does not mention any of the variables is the argument with the substitution
   * applied. Otherwise, the result is a wildcard:
   *
   * <ul>
   *   <li>For one of the variables, the wildcard to which the substitution maps it, except that
   *       {@code ?} and {@code ? extends Object} become {@code ? extends B}, where {@code B} is the
   *       upward projection of the declared upper bound of the variable, unless {@code B} is {@code
   *       Object}. For example, for {@code Y}, where {@code Y extends X}, and {@code [X := ?
   *       extends Number, Y := ?]}, returns {@code ? extends Number}.
   *   <li>For a non-wildcard argument {@code A}, {@code ? extends A'}, where {@code A'} is the
   *       upward projection of {@code A}. For example, for {@code List<X>} and {@code [X := ?]},
   *       returns {@code ? extends List<?>}.
   *   <li>For {@code ? extends A}, {@code ? extends A'}.
   *   <li>For {@code ? super A}, {@code ? super A''}, where {@code A''} is the downward projection
   *       of {@code A}, or {@code ?} if there is none.
   * </ul>
   *
   * @param argument a type argument
   * @param substitution a substitution that maps each of {@code variables} to a wildcard
   * @param variables type variables
   * @param boundsInProgress type variables whose declared bounds are being projected, as for {@link
   *     #projectUpward(ReferenceType, Substitution, Set, Set)}
   * @return a type argument that contains {@code argument} with {@code substitution} applied
   */
  private static TypeArgument projectArgument(
      TypeArgument argument,
      Substitution substitution,
      Set<TypeVariable> variables,
      Set<TypeVariable> boundsInProgress) {
    if (!mentionsAny(argument, variables)) {
      return argument.substitute(substitution);
    }
    if (argument.isVariable()) {
      TypeVariable variable = (TypeVariable) ((ReferenceArgument) argument).getReferenceType();
      if (wildcardFor(variable, substitution).hasUpperBound()) {
        ReferenceType bound = projectUpward(variable, substitution, variables, boundsInProgress);
        if (!bound.isObject()) {
          return wildcardArgument(bound, true);
        }
      }
      return argument.substitute(substitution);
    }
    if (argument instanceof ReferenceArgument) {
      ReferenceType type = ((ReferenceArgument) argument).getReferenceType();
      return wildcardArgument(projectUpward(type, substitution, variables, boundsInProgress), true);
    }
    if (argument instanceof WildcardArgument) {
      WildcardType wildcard = ((WildcardArgument) argument).getWildcardType();
      ReferenceType bound = ReferenceBound.asReferenceType(wildcard.getTypeBound());
      if (bound != null) {
        if (wildcard.hasUpperBound()) {
          return wildcardArgument(
              projectUpward(bound, substitution, variables, boundsInProgress), true);
        }
        ReferenceType lowerBound = projectDownward(bound, substitution, variables);
        if (lowerBound != null) {
          return wildcardArgument(lowerBound, false);
        }
      }
    }
    return wildcardArgument(JavaTypes.OBJECT_TYPE, true);
  }

  /**
   * Returns the wildcard type argument with the given bound.
   *
   * @param bound the bound of the wildcard
   * @param isUpperBound true if {@code bound} is an upper bound, false if it is a lower bound
   * @return {@code ? extends bound} if {@code isUpperBound} is true, otherwise {@code ? super
   *     bound}
   */
  private static WildcardArgument wildcardArgument(ReferenceType bound, boolean isUpperBound) {
    return new WildcardArgument(new WildcardType(new EagerReferenceBound(bound), isUpperBound));
  }

  /**
   * Returns a supertype of the given type with the given substitution applied, where the
   * substitution maps each of the given type variables to a wildcard. This approximates the upward
   * projection of JLS section 4.10.5. One of the variables becomes the upper bound of its capture
   * variable: the bound of the wildcard if it is {@code ? extends B} for some {@code B} other than
   * {@code Object}; otherwise the upward projection of the declared upper bound of the variable.
   * For example, for {@code X[]} and {@code [X := ? extends Number]}, returns {@code Number[]}, and
   * for {@code Y[]}, where {@code Y extends X}, and {@code [X := ? extends Number, Y := ?]}, also
   * returns {@code Number[]}.
   *
   * <p>In place of the projection of a declared upper bound, the result contains {@code Object} if
   * the bound mentions a type variable that {@code substitution} does not map, or if projecting the
   * bound requires projecting the same bound again, as for the {@code X} in {@code X extends
   * Comparable<X[]>}.
   *
   * @param type a reference type
   * @param substitution a substitution that maps each of {@code variables} to a wildcard
   * @param variables type variables
   * @param boundsInProgress type variables whose declared bounds are being projected; the method
   *     adds to it and removes from it while it runs
   * @return a supertype of {@code type} with {@code substitution} applied
   */
  private static ReferenceType projectUpward(
      ReferenceType type,
      Substitution substitution,
      Set<TypeVariable> variables,
      Set<TypeVariable> boundsInProgress) {
    if (!mentionsAny(type, variables)) {
      return type.substitute(substitution);
    } else if (type instanceof TypeVariable) {
      TypeVariable variable = (TypeVariable) type;
      WildcardType wildcard = wildcardFor(variable, substitution);
      if (wildcard.hasUpperBound()) {
        ReferenceType bound = ReferenceBound.asReferenceType(wildcard.getTypeBound());
        if (bound != null && !bound.isObject()) {
          return bound;
        }
      }
      ReferenceType declaredBound = ReferenceBound.asReferenceType(variable.getUpperTypeBound());
      if (declaredBound == null
          || !substitution.keySet().containsAll(declaredBound.getTypeParameters())
          || !boundsInProgress.add(variable)) {
        return JavaTypes.OBJECT_TYPE;
      }
      ReferenceType result =
          projectUpward(declaredBound, substitution, variables, boundsInProgress);
      boundsInProgress.remove(variable);
      return result;
    } else if (type instanceof ArrayType) {
      ReferenceType componentType = (ReferenceType) ((ArrayType) type).getComponentType();
      return ArrayType.ofComponentType(
          projectUpward(componentType, substitution, variables, boundsInProgress));
    } else if (type instanceof ClassOrInterfaceType) {
      return projectUpward((ClassOrInterfaceType) type, substitution, variables, boundsInProgress);
    }
    return JavaTypes.OBJECT_TYPE;
  }

  /**
   * Returns the wildcard to which the given substitution maps the given type variable.
   *
   * @param variable a type variable that {@code substitution} maps to a wildcard
   * @param substitution a substitution
   * @return the wildcard to which {@code substitution} maps {@code variable}
   * @throws IllegalArgumentException if {@code substitution} does not map {@code variable} to a
   *     wildcard
   */
  private static WildcardType wildcardFor(TypeVariable variable, Substitution substitution) {
    ReferenceType wildcard = substitution.get(variable);
    if (!(wildcard instanceof WildcardType)) {
      throw new IllegalArgumentException(
          "substitution " + substitution + " maps " + variable + " to non-wildcard " + wildcard);
    }
    return (WildcardType) wildcard;
  }

  /**
   * Returns a subtype of the given type with the given substitution applied, where the substitution
   * maps each of the given type variables to a wildcard, or null if there is none. This
   * approximates the downward projection of JLS section 4.10.5: one of the variables becomes the
   * lower bound of its capture variable, which is {@code L} for the wildcard {@code ? super L}. For
   * example, for {@code X} and {@code [X := ? super Integer]}, returns {@code Integer}.
   *
   * @param type a reference type
   * @param substitution a substitution that maps each of {@code variables} to a wildcard
   * @param variables type variables
   * @return a subtype of {@code type} with {@code substitution} applied, or null
   */
  private static @Nullable ReferenceType projectDownward(
      ReferenceType type, Substitution substitution, Set<TypeVariable> variables) {
    if (!mentionsAny(type, variables)) {
      return type.substitute(substitution);
    } else if (type instanceof TypeVariable) {
      WildcardType wildcard = wildcardFor((TypeVariable) type, substitution);
      return wildcard.hasUpperBound()
          ? null
          : ReferenceBound.asReferenceType(wildcard.getTypeBound());
    }
    return null;
  }

  /**
   * Returns true if one of the given type variables occurs in the given type argument. Unlike
   * {@link TypeArgument#getTypeParameters()}, this does not consider the variables in the bounds of
   * a type variable that occurs in the argument. For example, for {@code C<X, Y extends X>}, the
   * argument {@code List<Y>} mentions {@code Y} but not {@code X}: substituting for {@code Y}
   * replaces the {@code X} in its bound.
   *
   * @param argument a type argument
   * @param variables type variables
   * @return true if one of {@code variables} occurs in {@code argument}
   */
  private static boolean mentionsAny(TypeArgument argument, Set<? extends TypeVariable> variables) {
    if (argument instanceof ReferenceArgument) {
      return mentionsAny(((ReferenceArgument) argument).getReferenceType(), variables);
    } else if (argument instanceof WildcardArgument) {
      return mentionsAny(((WildcardArgument) argument).getTypeBound(), variables);
    }
    return !Collections.disjoint(argument.getTypeParameters(), variables);
  }

  /**
   * Returns true if one of the given type variables occurs in the given bound, as for {@link
   * #mentionsAny(TypeArgument, Set)}.
   *
   * @param bound a type bound
   * @param variables type variables
   * @return true if one of {@code variables} occurs in {@code bound}
   */
  private static boolean mentionsAny(ParameterBound bound, Set<? extends TypeVariable> variables) {
    if (bound instanceof ReferenceBound) {
      return mentionsAny(((ReferenceBound) bound).getBoundType(), variables);
    } else if (bound instanceof IntersectionTypeBound) {
      for (ParameterBound member : ((IntersectionTypeBound) bound).getBounds()) {
        if (mentionsAny(member, variables)) {
          return true;
        }
      }
      return false;
    }
    // A LazyParameterBound collects the variables that occur in its type, not in their bounds.
    return !Collections.disjoint(bound.getTypeParameters(), variables);
  }

  /**
   * Returns true if one of the given type variables occurs in the given type, as for {@link
   * #mentionsAny(TypeArgument, Set)}: a type variable that occurs only in the bounds of a type
   * variable in {@code type} does not occur in {@code type}.
   *
   * @param type a reference type
   * @param variables type variables
   * @return true if one of {@code variables} occurs in {@code type}
   */
  public static boolean mentionsAny(ReferenceType type, Set<? extends TypeVariable> variables) {
    if (type instanceof TypeVariable) {
      return variables.contains(type);
    } else if (type instanceof ArrayType) {
      Type componentType = ((ArrayType) type).getComponentType();
      return componentType instanceof ReferenceType
          && mentionsAny((ReferenceType) componentType, variables);
    } else if (type instanceof ClassOrInterfaceType) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      if (classType instanceof InstantiatedType) {
        for (TypeArgument argument : ((InstantiatedType) classType).getTypeArguments()) {
          if (mentionsAny(argument, variables)) {
            return true;
          }
        }
      } else if (classType instanceof GenericClassType) {
        for (TypeVariable variable : ((GenericClassType) classType).directTypeParameters()) {
          if (variables.contains(variable)) {
            return true;
          }
        }
      }
      return classType.isMemberClass() && mentionsAny(classType.enclosingType, variables);
    }
    return !Collections.disjoint(type.getTypeParameters(), variables);
  }

  // TODO: When would one want to call this?  Should we move getTypeArguments from
  // ParameterizedType to InstantiatedType?
  @Override
  public List<TypeArgument> getTypeArguments() {
    return CollectionsPlume.mapList(TypeArgument::forType, directTypeParameters());
  }

  /**
   * Returns the list of type parameters of this generic class.
   *
   * @return the list of type parameters of this generic class
   */
  @Override
  public List<TypeVariable> getTypeParameters() {
    return CollectionsPlume.concatenate(super.getTypeParameters(), directTypeParameters());
  }

  /**
   * Returns this generic class type, instantiated by the given type arguments.
   *
   * @param typeArguments the type arguments, one per element of {@link #getTypeParameters()} and in
   *     the same order, so the arguments for the type parameters of enclosing classes come first.
   *     For example, for {@code Outer<T>.Inner<U>}, the arguments {@code String, Integer} yield
   *     {@code Outer<String>.Inner<Integer>}.
   * @return the type that is this type instantiated by the given type arguments
   * @throws IllegalArgumentException if the number of type arguments differs from the number of
   *     type parameters, or if a type argument is not within the bound of its type parameter
   * @see #substitute(Substitution)
   * @see #areWithinBounds(List)
   */
  public InstantiatedType instantiate(ReferenceType... typeArguments) {
    return instantiate(Arrays.asList(typeArguments));
  }

  /**
   * Returns this generic class type, instantiated by the given type arguments.
   *
   * @param typeArguments the type arguments, one per element of {@link #getTypeParameters()} and in
   *     the same order, so the arguments for the type parameters of enclosing classes come first.
   *     For example, for {@code Outer<T>.Inner<U>}, the arguments {@code [String, Integer]} yield
   *     {@code Outer<String>.Inner<Integer>}.
   * @return the type that is this type instantiated by the given type arguments
   * @throws IllegalArgumentException if the number of type arguments differs from the number of
   *     type parameters, or if a type argument is not within the bound of its type parameter
   * @see #substitute(Substitution)
   * @see #areWithinBounds(List)
   */
  public InstantiatedType instantiate(List<ReferenceType> typeArguments) {
    List<TypeVariable> typeParameters = this.getTypeParameters();
    Substitution substitution = new Substitution(typeParameters, typeArguments);
    int violation = indexOfBoundViolation(typeParameters, typeArguments, substitution);
    if (violation != -1) {
      throw new IllegalArgumentException(
          "type argument "
              + typeArguments.get(violation)
              + " does not match parameter bound "
              + typeParameters.get(violation).getUpperTypeBound());
    }
    return this.substitute(substitution);
  }

  /**
   * Returns true if each of the given type arguments is within the bound of its type parameter, so
   * that {@link #instantiate(List)} accepts them.
   *
   * @param typeArguments the type arguments, one per element of {@link #getTypeParameters()} and in
   *     the same order, as for {@link #instantiate(List)}
   * @return true if each type argument is within the bound of its type parameter
   * @throws IllegalArgumentException if the number of type arguments differs from the number of
   *     type parameters
   */
  public boolean areWithinBounds(List<ReferenceType> typeArguments) {
    List<TypeVariable> typeParameters = this.getTypeParameters();
    Substitution substitution = new Substitution(typeParameters, typeArguments);
    return indexOfBoundViolation(typeParameters, typeArguments, substitution) == -1;
  }

  /**
   * Returns the index of the first type argument that is not within the upper bound of its type
   * parameter, or -1 if every type argument is within its bound.
   *
   * @param typeParameters the type parameters of a generic class, as returned by {@link
   *     #getTypeParameters()}
   * @param typeArguments the type arguments, corresponding to {@code typeParameters}
   * @param substitution the substitution of {@code typeArguments} for {@code typeParameters}
   * @return the index of the first type argument that is not within its bound, or -1 if none
   */
  private static int indexOfBoundViolation(
      List<TypeVariable> typeParameters,
      List<ReferenceType> typeArguments,
      Substitution substitution) {
    // For a member class, the type parameters of the enclosing types precede those of this class,
    // such as [T, U] for Outer<T>.Inner<U>, so each type argument is checked against the type
    // parameter at the same index.
    for (int i = 0; i < typeParameters.size(); i++) {
      ParameterBound bound = typeParameters.get(i).getUpperTypeBound();
      if (!bound.isUpperBound(typeArguments.get(i), substitution)) {
        return i;
      }
    }
    return -1;
  }

  @Override
  public boolean isAbstract() {
    return Modifier.isAbstract(Modifier.classModifiers() & rawType.getModifiers());
  }

  @Override
  public boolean isGeneric(boolean ignoreWildcards) {
    return true;
  }

  @Override
  public boolean isInterface() {
    return rawType.isInterface();
  }

  @Override
  public boolean isStatic() {
    return Modifier.isStatic(rawType.getModifiers() & Modifier.classModifiers());
  }

  /**
   * {@inheritDoc}
   *
   * <p>Handles the specific cases of supertypes of a generic class {@code C<F1,...,Fn>} for which
   * the direct supertypes are:
   *
   * <ol>
   *   <li>the direct superclass,
   *   <li>the direct superinterfaces,
   *   <li>the type {@code Object}, and
   *   <li>the raw type {@code C}
   * </ol>
   */
  @Override
  public boolean isSubtypeOfOrEqualTo(Type otherType) {
    if (otherType == null) {
      throw new IllegalArgumentException("type must be non-null");
    }

    if (super.isSubtypeOfOrEqualTo(otherType)) {
      return true;
    }
    if (otherType.runtimeClassIs(this.getRuntimeClass())) {
      if (otherType.isRawtype()
          || (otherType instanceof ClassOrInterfaceType
              && ((ClassOrInterfaceType) otherType).isGenericForm())) {
        return true;
      }
      if (otherType instanceof InstantiatedType) {
        // C<F1,...,Fn> is a subtype of C<S1,...,Sn> if each Si contains Fi (JLS section 4.10.2).
        // For example, Outer<T> is a subtype of Outer<?>, but not of Outer<? extends Number> if T
        // is unbounded.
        InstantiatedType otherInstantiatedType = (InstantiatedType) otherType;
        List<TypeArgument> otherArguments = otherInstantiatedType.getTypeArguments();
        List<TypeArgument> thisArguments = this.getTypeArguments();
        assert otherArguments.size() == thisArguments.size();
        for (int i = 0; i < thisArguments.size(); i++) {
          if (!otherArguments.get(i).contains(thisArguments.get(i))) {
            return false;
          }
        }
        // For a member class, the enclosing types must be related too, as in
        // InstantiatedType.isSubtypeOfOrEqualTo.
        return !this.isMemberClass()
            || !otherInstantiatedType.isMemberClass()
            || this.enclosingType.isSubtypeOfOrEqualTo(otherInstantiatedType.enclosingType);
      }
    }
    return false;
  }

  /**
   * Returns the rawtype {@code Type} for this generic class. For a member class of a generic class,
   * such as {@code Inner} in {@code Outer<T>.Inner<U>}, the enclosing type of the result is the raw
   * type {@code Outer} (JLS section 4.8), as for the type that {@link
   * ClassOrInterfaceType#forType(java.lang.reflect.Type)} returns for the reflected raw type {@code
   * Outer.Inner}.
   *
   * @return the rawtype for this generic class
   */
  @Override
  public NonParameterizedType getRawtype() {
    return NonParameterizedType.forClass(rawType).getRawtype();
  }
}
