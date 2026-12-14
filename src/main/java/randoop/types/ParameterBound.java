package randoop.types;

import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.CollectionsPlume;

/**
 * Represents a type bound on a type variable or wildcard occurring as a type parameter of a generic
 * class, interface, method or constructor.
 *
 * <p>Type bounds for explicitly defined type variables of generic declarations are defined in <a
 * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-8.html#jls-8.1.2">JLS section
 * 8.1.2</a> as
 *
 * <pre>
 *   TypeBound:
 *     extends TypeVariable
 *     extends ClassOrInterfaceType [ &amp; InterfaceType ]
 * </pre>
 *
 * Type bounds for wildcards may be any reference type, which includes type variables, so the {@link
 * ParameterBound} class hierarchy is simplified to use these {@link ReferenceType} objects as
 * bounds. Intersection types (which include the greatest lower bound construction used in capture
 * conversion) are explicitly represented. And, recursive type bounds are avoided by holding as a
 * {@link LazyParameterBound} any {@code java.lang.reflect.Type} that has a type variable that would
 * make the bound recursive.
 *
 * <p>Type parameters only have upper bounds, but variables introduced by capture conversion can
 * have lower bounds. This class and its subclasses can represent both, with the default lower bound
 * being {@link JavaTypes#NULL_TYPE}, and the default upper bound being {@link
 * JavaTypes#OBJECT_TYPE}.
 *
 * @see EagerReferenceBound
 * @see IntersectionTypeBound
 * @see LazyParameterBound
 */
public abstract class ParameterBound {

  /** Creates a ParameterBound. */
  public ParameterBound() {}

  /**
   * Constructs a parameter bound given a {@link ReferenceType}.
   *
   * @param type the {@link ReferenceType}
   * @return a {@link EagerReferenceBound} with the given type
   */
  public static ParameterBound forType(ReferenceType type) {
    return new EagerReferenceBound(type);
  }

  /**
   * Creates a bound from the array of bounds of a {@code java.lang.reflect.TypeVariable}.
   *
   * <p>The bounds of a type parameter are restricted, but those of a wildcard may be any reference
   * type. See <a href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-8.html#jls-8.1.2">JLS
   * section 8.1.2</a>.
   *
   * @param variableSet the set of variables affected by this bound
   * @param bounds the type bounds
   * @return the {@code ParameterBound} for the given types
   */
  /*package*/ static ParameterBound forTypes(
      Set<java.lang.reflect.TypeVariable<?>> variableSet, java.lang.reflect.Type[] bounds) {
    if (bounds == null) {
      throw new IllegalArgumentException("bounds must be non-null");
    }

    if (bounds.length == 1) {
      return forType(variableSet, bounds[0]);
    } else {
      List<ParameterBound> boundList =
          CollectionsPlume.mapList(
              (java.lang.reflect.Type type) -> forType(variableSet, type), bounds);
      return new IntersectionTypeBound(boundList);
    }
  }

  /**
   * Returns a {@code ParameterBound} for a single {@code java.lang.reflect.Type}. The result is an
   * eager bound if the type is a type variable, or if it is a class, parameterized type, or generic
   * array type that has no type variable in the sense of {@link #hasTypeVariable}. Otherwise, the
   * result is a {@link LazyParameterBound}.
   *
   * <p>A non-generic member class of a generic class, as in {@code Outer<String>.Inner}, and a
   * generic array type of such a class, as in {@code Outer<String>.Inner[]}, follow the same rule.
   * The conversion of such a class to a {@link ReferenceType}, by {@link
   * ClassOrInterfaceType#forType}, is a non-parameterized type that keeps the owner type, such as
   * {@code Outer<String>}, as the conversion of any argument type does. An eager bound compares
   * such a class with an argument type by the subtype relation, so the bound and argument types are
   * compared consistently.
   *
   * <p>The owner type can have a type variable, as in {@code Outer<K>.Inner}. If that type variable
   * requires a lazy bound, then the result is a {@link LazyParameterBound}, which applies the
   * substitution to the owner type and then compares the class with an argument type by subtyping.
   * Otherwise, the result is an eager bound, which also applies the substitution to the owner type.
   *
   * @param variableSet the set of type variables bound by this type
   * @param type the type for type bound
   * @return a type bound that ensures the given type is satisfied as an upper bound
   */
  /*package*/ static ParameterBound forType(
      Set<java.lang.reflect.TypeVariable<?>> variableSet, java.lang.reflect.Type type) {
    if (isTypeVariable(type)) {
      return new EagerReferenceBound(TypeVariable.forType(type));
    }
    if (!(type instanceof Class<?>
        || type instanceof java.lang.reflect.ParameterizedType
        || type instanceof java.lang.reflect.GenericArrayType)) {
      return new LazyParameterBound(type);
    }
    if (hasTypeVariable(type, variableSet)) {
      return new LazyParameterBound(type);
    }
    // ReferenceType.forType uses ClassOrInterfaceType.forType.  Not ParameterizedType.forType,
    // which cannot convert a member class with no type parameters of its own, such as
    // Outer<String>.Inner.
    return new EagerReferenceBound(ReferenceType.forType(type));
  }

  /**
   * Returns true if the given (reflection) type is a non-generic member class of a generic class,
   * as in {@code Outer<String>.Inner}. Reflection represents such a type as a parameterized type
   * whose raw type has no type parameters.
   *
   * @param type a reflection type
   * @return true if {@code type} is a non-generic member class of a generic class
   */
  /*package*/ static boolean isNonGenericMemberClass(java.lang.reflect.Type type) {
    return type instanceof java.lang.reflect.ParameterizedType
        && ((Class<?>) ((java.lang.reflect.ParameterizedType) type).getRawType())
                .getTypeParameters()
                .length
            == 0;
  }

  /**
   * Returns the owner type of {@code type}, if {@link
   * ParameterizedType#forType(java.lang.reflect.Type)} uses it as the enclosing type of the result:
   * that is, if the class has an enclosing class and is not static. The owner type is a
   * parameterized type, as {@code Outer<T>} is for {@code Outer<T>.Inner<String>}, or a class, as
   * {@code NonGenericOuter} is for {@code NonGenericOuter.Inner<String>}. Otherwise, returns null.
   *
   * @param type a reflection parameterized type
   * @return the owner type of {@code type} that its conversion uses, or null
   */
  /*package*/ static java.lang.reflect.@Nullable Type getConvertedOwnerType(
      java.lang.reflect.ParameterizedType type) {
    java.lang.reflect.Type ownerType = type.getOwnerType();
    Class<?> rawType = (Class<?>) type.getRawType();
    if (ownerType != null
        && rawType.getEnclosingClass() != null
        && !Modifier.isStatic(rawType.getModifiers())) {
      return ownerType;
    }
    return null;
  }

  /**
   * Applies the given substitution to this type bound by replacing type variables.
   *
   * <p>If the substitution changes nothing in this bound, the result should be this bound itself,
   * so that a caller can detect a change by comparing the result to this bound with {@code ==}.
   * Comparing with {@code equals} would not detect a change to only the bounds of a type variable,
   * because copies of a type variable are equal even if their bounds differ. A result that is a new
   * object for the same bound is correct, but makes callers create needless copies.
   *
   * @param substitution the type substitution
   * @return this bound with the type after the substitution has been applied
   */
  public abstract ParameterBound substitute(Substitution substitution);

  /**
   * Returns the members of this bound: the member bounds of an intersection bound, or a list
   * containing only this bound otherwise. The result must not be modified.
   *
   * @return the members of this bound
   */
  public List<ParameterBound> getMembers() {
    return Collections.singletonList(this);
  }

  /**
   * Returns any type parameters in the type of this bound.
   *
   * @return the list of {@code TypeVariable} objects in this bound
   */
  public abstract List<TypeVariable> getTypeParameters();

  /**
   * Returns true if the given (reflection) type has a type variable that requires a lazy bound.
   * Such a type variable is a member of {@code variableSet}, or a type variable whose bound has
   * such a type variable. Either would make an eager bound recursive.
   *
   * <p>This method examines the owner type of an inner class (see {@link
   * #getParameterizedMemberOwnerType}), because the conversion of a reflection type to a {@link
   * ReferenceType} can preserve the owner type, as in {@code Outer<String>} for {@code
   * Outer<String>.Inner<Integer>}. The owner type can mention a type variable, as in {@code
   * Outer<T>.Holder<Integer>} or {@code Outer<T>.Inner}, including in declaration form. An eager
   * bound {@code Comparable<Outer<T>.Inner>} or {@code Outer<T>.GenericInner<String>} for {@code T}
   * would be recursive: converting such an owner type eagerly can recursively convert a type
   * variable that is being converted. For example, in {@code class Outer<T extends Comparable<?
   * extends Outer<T>.Inner[]>>}, an eager bound for {@code T} would convert {@code Outer<T>}, and
   * so {@code T}, again.
   *
   * @param type a reflection type
   * @param variableSet the type variables bound by the type
   * @return true if the type has a type variable that requires a lazy bound
   */
  private static boolean hasTypeVariable(
      java.lang.reflect.Type type, Set<java.lang.reflect.TypeVariable<?>> variableSet) {
    if (isTypeVariable(type)) {
      java.lang.reflect.TypeVariable<?> variable = (java.lang.reflect.TypeVariable) type;
      if (variableSet.contains(variable)) {
        return true;
      }
      Set<java.lang.reflect.TypeVariable<?>> recursiveSet = new HashSet<>(variableSet);
      recursiveSet.add(variable);
      for (java.lang.reflect.Type boundType : variable.getBounds()) {
        if (hasTypeVariable(boundType, recursiveSet)) {
          return true;
        }
      }
    }
    if (isNonGenericMemberClass(type)) {
      java.lang.reflect.Type owner = ((java.lang.reflect.ParameterizedType) type).getOwnerType();
      return owner != null && hasTypeVariable(owner, variableSet);
    }
    if (type instanceof java.lang.reflect.ParameterizedType) {
      java.lang.reflect.ParameterizedType pt = (java.lang.reflect.ParameterizedType) type;
      for (java.lang.reflect.Type argType : pt.getActualTypeArguments()) {
        if (hasTypeVariable(argType, variableSet)) {
          return true;
        }
      }
      java.lang.reflect.ParameterizedType ownerType = getParameterizedMemberOwnerType(pt);
      if (ownerType != null && hasTypeVariable(ownerType, variableSet)) {
        return true;
      }
    }
    if (type instanceof java.lang.reflect.GenericArrayType) {
      return hasTypeVariable(
          ((java.lang.reflect.GenericArrayType) type).getGenericComponentType(), variableSet);
    }
    if (type instanceof java.lang.reflect.WildcardType) {
      java.lang.reflect.WildcardType wt = (java.lang.reflect.WildcardType) type;
      for (java.lang.reflect.Type boundType : wt.getUpperBounds()) {
        if (hasTypeVariable(boundType, variableSet)) {
          return true;
        }
      }
      for (java.lang.reflect.Type boundType : wt.getLowerBounds()) {
        if (hasTypeVariable(boundType, variableSet)) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Returns the owner type of {@code type}, if the owner type is a parameterized type and {@code
   * type} is an inner class (a non-static member class). The type arguments of such an owner type
   * are part of {@code type}, as in {@code Outer<String>.Inner}, and {@link
   * ClassOrInterfaceType#forType(java.lang.reflect.Type)} preserves the owner type unless it is in
   * declaration form.
   *
   * <p>The result includes an owner type in declaration form, such as {@code Outer<T>} where {@code
   * T} is the type parameter of {@code Outer}, because it mentions type variables. By contrast,
   * {@link ClassOrInterfaceType#getPreservedOwnerType} returns null for such an owner type, because
   * the conversion to a {@link ClassOrInterfaceType} uses the enclosing type of the class
   * declaration instead.
   *
   * @param type a parameterized type
   * @return the parameterized owner type of {@code type}, or null if {@code type} is not an inner
   *     class of a parameterized type
   */
  /*package*/ static java.lang.reflect.@Nullable ParameterizedType getParameterizedMemberOwnerType(
      java.lang.reflect.ParameterizedType type) {
    java.lang.reflect.Type ownerType = type.getOwnerType();
    Class<?> rawType = (Class<?>) type.getRawType();
    if (ownerType instanceof java.lang.reflect.ParameterizedType
        && rawType.getEnclosingClass() != null
        && !Modifier.isStatic(rawType.getModifiers())) {
      return (java.lang.reflect.ParameterizedType) ownerType;
    }
    return null;
  }

  /**
   * Returns true if the type is a type variable.
   *
   * @param type the type to test
   * @return true if the type is a type variable, false otherwise
   */
  /*package*/ static boolean isTypeVariable(java.lang.reflect.Type type) {
    return type instanceof java.lang.reflect.TypeVariable;
  }

  /**
   * Returns true if the type of this bound has a capture variable.
   *
   * @return true iff this bound has a capture variable
   */
  /*package*/ abstract boolean hasCaptureVariable();

  /**
   * Returns true if the type of this bound is generic.
   *
   * @return true, if this bound type is generic, and false otherwise
   */
  /*package*/ final boolean isGeneric() {
    return isGeneric(false);
  }

  /**
   * Returns true if the type of this bound is generic.
   *
   * @param ignoreWildcards if true, ignore wildcards; that is, treat wildcards as not making the
   *     operation generic
   * @return true, if this bound type is generic, and false otherwise
   */
  public abstract boolean isGeneric(boolean ignoreWildcards);

  /**
   * Returns true if this bound is a lower bound of the given argument type.
   *
   * @param argType the concrete argument type
   * @param subst the substitution
   * @return true if this bound is a subtype of the given type
   */
  public abstract boolean isLowerBound(Type argType, Substitution subst);

  /**
   * Returns true if this bound, after applying the substitution to it, is a lower bound on the type
   * of the given bound. The substitution is not applied to the given bound, even if it is a {@link
   * LazyParameterBound}; see {@link #hasLowerBound}.
   *
   * @param bound the other bound
   * @param substitution the type substitution to apply to this bound
   * @return true iff this bound is a lower bound on the type of the given bound
   */
  /*package*/ boolean isLowerBound(ParameterBound bound, Substitution substitution) {
    return bound.hasLowerBound(this, substitution);
  }

  /**
   * Returns true if the given bound, after applying the substitution to it, is a lower bound on the
   * type of this bound. The substitution is applied only to {@code lowerBound}, not to this bound,
   * even if this bound is a {@link LazyParameterBound}: {@link LazyParameterBound#hasLowerBound}
   * compares {@code lowerBound} with the conversion of this bound in which each type variable
   * stands for itself. For example, with {@code T := String}, the bound {@code String[]} is not a
   * lower bound of the lazy bound {@code T[]}, but the lazy bound {@code T[]} is a lower bound of
   * the bound {@code String[]}. {@code b.hasLowerBound(lowerBound, substitution)} is equivalent to
   * {@code lowerBound.isLowerBound(b, substitution)}.
   *
   * @param lowerBound a possible lower bound
   * @param substitution a type substitution to apply to {@code lowerBound}
   * @return true if {@code lowerBound} is a lower bound on the type of this bound
   */
  abstract boolean hasLowerBound(ParameterBound lowerBound, Substitution substitution);

  /**
   * Returns true if this bound, after applying the substitution to it, is the null type.
   *
   * @param substitution a type substitution to apply to this bound
   * @return true if this bound is the null type
   */
  boolean isNullType(Substitution substitution) {
    ParameterBound b = this.substitute(substitution);
    return b instanceof ReferenceBound
        && ((ReferenceBound) b).getBoundType().equals(JavaTypes.NULL_TYPE);
  }

  /**
   * Returns true if this bound is {@code Object}.
   *
   * @return true if this bound is {@code Object}, false otherwise
   */
  public abstract boolean isObject();

  /**
   * Returns true if the type of this bound is a subtype of the type of the given bound.
   *
   * @param boundType the other bound
   * @return true if this type is a subtype of the other bound, false otherwise
   */
  public abstract boolean isSubtypeOfOrEqualTo(ParameterBound boundType);

  /**
   * Determines if this bound is an upper bound for the argument type.
   *
   * @param argType the concrete argument type
   * @param subst the substitution
   * @return true if this bound is satisfied by the concrete type when the substitution is used on
   *     the bound, false otherwise
   */
  public abstract boolean isUpperBound(Type argType, Substitution subst);

  /**
   * Returns true if this bound is an upper bound on the type of the given bound with respect to the
   * type substitution.
   *
   * <p>Some type variables in this bound stand for unknown types, which can be any types that
   * satisfy their bounds; see {@link Substitution#isUnknown(ReferenceType)}. An example is another
   * type parameter of the declaration of the variable whose bound this is. Every other type
   * variable, such as one in the given bound, stands for itself.
   *
   * @param bound the other bound
   * @param substitution the type substitution
   * @return true if this bound is an upper bound on the type of the given bound, false otherwise
   */
  /*package*/ abstract boolean isUpperBound(ParameterBound bound, Substitution substitution);

  /**
   * Returns true if the given type is an upper bound on every type that has this bound as an upper
   * bound.
   *
   * @param upperBound the possible upper bound, to which {@code substitution} has been applied
   * @param substitution the type substitution, which determines which type variables in {@code
   *     upperBound} stand for unknown types (see {@link Substitution#isUnknown(ReferenceType)})
   * @return true if {@code upperBound} is an upper bound on every type whose upper bound is this
   */
  abstract boolean hasUpperBound(ReferenceType upperBound, Substitution substitution);

  /**
   * Returns true if this bound is a type variable.
   *
   * @return true if this bound is a type variable, false otherwise
   */
  public boolean isVariable() {
    return false;
  }
}
