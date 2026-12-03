package randoop.types;

import java.lang.reflect.GenericDeclaration;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import org.checkerframework.checker.initialization.qual.UnknownInitialization;
import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;

/**
 * A substitution maps type parameters/variables (including wildcards) to concrete types. It
 * represents the instantiation of a generic class to a parameterized type.
 *
 * <p>A substitution is immutable. A method that returns a substitution with other mappings, such as
 * {@link #extend(Substitution)}, returns a new substitution or this one.
 */
public class Substitution {

  /** The map from type variables to concrete types. */
  private final Map<TypeVariable, ReferenceType> map;

  /**
   * Map on reflection types - used for testing bounds. Its keys are a subset of the keys of {@link
   * #map}: those that are type parameters as opposed to other type variables such as wildcards.
   */
  private final Map<Type, ReferenceType> rawMap;

  /**
   * The type variables that occur in a type that this substitution maps a different type variable
   * to; null if not yet computed, or if a replacement contains a capture variable, whose bounds can
   * change. Use {@link #getReplacementVariables()} instead of reading this field.
   */
  private @Nullable Set<TypeVariable> replacementVariables = null;

  /**
   * The declarations of the type parameters that this substitution maps to a different type; null
   * if not yet computed. Use {@link #getInstantiatedDeclarations()} instead of reading this field.
   */
  private @Nullable Set<GenericDeclaration> instantiatedDeclarations = null;

  /** The substitution that maps no type variables. */
  public static final Substitution EMPTY = new Substitution();

  /**
   * Create an empty substitution.
   *
   * @deprecated use {@link #EMPTY}, which is equal to the result
   */
  @Deprecated // Public only for compatibility with clients that predate EMPTY.
  public Substitution() {
    map = new LinkedHashMap<>();
    rawMap = new LinkedHashMap<>();
  }

  /**
   * Make a copy of the given substitution.
   *
   * @param substitution the substitution to copy
   * @deprecated a substitution is immutable, so use {@code substitution} itself, which is equal to
   *     the result
   */
  @Deprecated // Public only for compatibility; this class uses it to build a modified copy.
  public Substitution(Substitution substitution) {
    map = new LinkedHashMap<>(substitution.map);
    rawMap = new LinkedHashMap<>(substitution.rawMap);
  }

  /**
   * Create a substitution that maps the given type parameter to the given type argument.
   *
   * @param parameter the type parameter
   * @param argument the type argument
   */
  public Substitution(TypeVariable parameter, ReferenceType argument) {
    this();
    put(parameter, argument);
  }

  /**
   * Create a substitution from the type parameters to the corresponding type arguments.
   *
   * @param parameters the type parameters
   * @param arguments the type arguments, corresponding to {@code parameters}
   * @throws IllegalArgumentException if the number of arguments differs from the number of
   *     parameters
   */
  public Substitution(List<TypeVariable> parameters, ReferenceType... arguments) {
    this(parameters, Arrays.asList(arguments));
  }

  /**
   * Create a substitution from the type parameters to the corresponding type arguments.
   *
   * @param parameters the type parameters
   * @param arguments the type arguments, corresponding to {@code parameters}
   * @throws IllegalArgumentException if the number of arguments differs from the number of
   *     parameters
   */
  public Substitution(List<TypeVariable> parameters, List<ReferenceType> arguments) {
    this();
    if (parameters.size() != arguments.size()) {
      throw new IllegalArgumentException(
          "number of parameters and arguments must match: parameters="
              + parameters
              + " arguments="
              + arguments);
    }
    for (int i = 0; i < parameters.size(); i++) {
      put(parameters.get(i), arguments.get(i));
    }
  }

  /**
   * {@inheritDoc}
   *
   * @return true if the substitution maps are identical and false otherwise
   */
  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof Substitution)) {
      return false;
    }
    Substitution s = (Substitution) obj;
    return map.equals(s.map);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(map);
  }

  @Override
  public String toString() {
    return map.toString();
  }

  /**
   * Two substitutions are consistent if their type variables are disjoint or, if they both map the
   * same type variable, they map it to the same type. Types that are equal but contain copies of a
   * type variable with different bounds are not the same; see {@link
   * TypeVariable#areIdentical(ReferenceType, ReferenceType)}. Also, if one substitution maps the
   * type variable to itself, so must the other: a substitution that maps a type variable to itself
   * keeps a copy of the type variable with other bounds, but a substitution that maps a copy of the
   * type variable to the type variable replaces that copy (see {@link
   * #mapsToItself(TypeVariable)}). This is the test for whether this substitution can be extended
   * by the other substitution using {@link #extend(Substitution)}.
   *
   * @param substitution the other substitution to check for consistency with this substitution
   * @return true if the substitutions are consistent, false otherwise
   */
  public boolean isConsistentWith(Substitution substitution) {
    for (Map.Entry<TypeVariable, ReferenceType> entry : substitution.map.entrySet()) {
      Map.Entry<TypeVariable, ReferenceType> thisEntry = getEntry(entry.getKey());
      if (thisEntry != null && !areSameEntries(thisEntry, entry)) {
        return false;
      }
    }
    for (Map.Entry<Type, ReferenceType> entry : substitution.rawMap.entrySet()) {
      ReferenceType value = this.get(entry.getKey());
      if (value != null && !TypeVariable.areIdentical(value, entry.getValue())) {
        return false;
      }
    }
    return true;
  }

  /**
   * Throws an exception if its arguments are different non-null values. Values that are equal but
   * contain copies of a type variable with different bounds are different; see {@link
   * TypeVariable#areIdentical(ReferenceType, ReferenceType)}.
   */
  private static BiFunction<ReferenceType, ReferenceType, ReferenceType> requireSameEntry =
      (v1, v2) -> {
        if (v1 == null) {
          return v2;
        }
        if (v2 == null) {
          return v1;
        }
        if (TypeVariable.areIdentical(v1, v2)) {
          return v1;
        }
        throw new IllegalArgumentException(
            String.format("Substitutions map a key to distinct types %s and %s", v1, v2));
      };

  /**
   * Creates a new substitution that contains the mappings of this substitution, extended by the
   * given mappings. If this and the additional mappings contain the same type variable, both must
   * map it to the same type; see {@link #isConsistentWith(Substitution)}.
   *
   * @param parameters the type parameters
   * @param arguments the type arguments
   * @return a new substitution that is this substitution extended by the given mappings
   */
  public Substitution extend(List<TypeVariable> parameters, List<ReferenceType> arguments) {
    return extend(new Substitution(parameters, arguments));
  }

  /**
   * Creates a new substitution that contains the entries of two substitutions. If both
   * substitutions contain the same type variable, they must map to the same type, and either both
   * or neither must map it to itself. Types that are equal but contain copies of a type variable
   * with different bounds are not the same; see {@link #isConsistentWith(Substitution)}.
   *
   * @param other the substitution to add to this substitution
   * @return a new substitution that is this substitution extended by the given substitution
   */
  public Substitution extend(Substitution other) {
    Substitution result = new Substitution(this);
    for (Map.Entry<TypeVariable, ReferenceType> entry : other.map.entrySet()) {
      Map.Entry<TypeVariable, ReferenceType> existing = result.getEntry(entry.getKey());
      if (existing == null) {
        result.map.put(entry.getKey(), entry.getValue());
      } else if (!areSameEntries(existing, entry)) {
        throw new IllegalArgumentException(
            String.format(
                "Substitutions map %s to distinct types %s and %s",
                entry.getKey(), existing.getValue(), entry.getValue()));
      }
    }
    for (Map.Entry<Type, ReferenceType> entry : other.rawMap.entrySet()) {
      result.rawMap.merge(entry.getKey(), entry.getValue(), requireSameEntry);
    }
    return result;
  }

  /**
   * Returns true if this substitution maps the given type variable, or a copy of it, to itself:
   * that is, to the object that is the key of the entry. A copy of a type variable with other
   * bounds is equal to it, but is not the same object.
   *
   * @param variable a type variable
   * @return true if this substitution maps {@code variable} to itself
   */
  boolean mapsToItself(TypeVariable variable) {
    TypeVariable key = getKey(variable);
    return key != null && isIdentityEntry(key, map.get(key));
  }

  /**
   * Returns true if this substitution maps each type variable to itself, as determined by {@link
   * #mapsToItself}. Then applying this substitution changes no type. A mapping of a type variable
   * to a copy of it with other bounds is not such a mapping, because it changes the bounds.
   *
   * @return true if this substitution maps each of its type variables to itself
   */
  boolean mapsEveryVariableToItself() {
    for (Map.Entry<TypeVariable, ReferenceType> entry : map.entrySet()) {
      if (!isIdentityEntry(entry.getKey(), entry.getValue())) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns the key of this substitution that is equal to the given type variable. The key can be a
   * copy of the type variable, with other bounds.
   *
   * @param variable a type variable
   * @return the key that is equal to {@code variable}, or null if this substitution does not map
   *     {@code variable}
   */
  private @Nullable TypeVariable getKey(TypeVariable variable) {
    if (!map.containsKey(variable)) {
      return null;
    }
    for (TypeVariable key : map.keySet()) {
      if (key.equals(variable)) {
        return key;
      }
    }
    throw new Error("unreachable");
  }

  /**
   * Returns the entry of this substitution for the given type variable, or a copy of it. The key of
   * the entry can be a copy of the type variable with other bounds.
   *
   * @param variable a type variable
   * @return the entry for {@code variable}, or null if this substitution does not map it
   */
  private Map.@Nullable Entry<TypeVariable, ReferenceType> getEntry(TypeVariable variable) {
    if (!map.containsKey(variable)) {
      return null;
    }
    for (Map.Entry<TypeVariable, ReferenceType> entry : map.entrySet()) {
      if (entry.getKey().equals(variable)) {
        return entry;
      }
    }
    return null;
  }

  /**
   * Returns true if the given entry maps a type variable to itself: that is, to the object that is
   * the key. An entry that maps a type variable to a distinct copy of it, with other bounds,
   * replaces the type variable.
   *
   * @param key the key of an entry
   * @param value the value of the entry
   * @return true if the entry maps {@code key} to itself
   */
  private static boolean isIdentityEntry(TypeVariable key, @Nullable ReferenceType value) {
    return randoop.types.Type.sameType(key, value);
  }

  /**
   * Returns true if the given entries, whose keys are copies of the same type variable, have the
   * same effect: they map it to the same type, and either both or neither map it to itself.
   *
   * @param entry1 an entry of a substitution
   * @param entry2 an entry of a substitution, whose key equals that of {@code entry1}
   * @return true if the entries have the same effect
   */
  private static boolean areSameEntries(
      Map.Entry<TypeVariable, ReferenceType> entry1,
      Map.Entry<TypeVariable, ReferenceType> entry2) {
    return isIdentityEntry(entry1.getKey(), entry1.getValue())
            == isIdentityEntry(entry2.getKey(), entry2.getValue())
        && TypeVariable.areIdentical(entry1.getValue(), entry2.getValue());
  }

  /**
   * Returns a copy of this substitution in which the given type variable maps to the given type,
   * whether or not this substitution maps the type variable.
   *
   * @param parameter the type variable
   * @param argument the type that {@code parameter} maps to
   * @return a copy of this substitution that maps {@code parameter} to {@code argument}
   */
  Substitution replace(TypeVariable parameter, ReferenceType argument) {
    boolean oldIsReplacement = get(parameter) != null && !mapsToItself(parameter);
    Substitution result = new Substitution(this);
    result.put(parameter, argument);
    // Update the caches instead of recomputing them, if this substitution did not replace the
    // type variable by a different type (or by a distinct copy of it), and the result does.
    if (!oldIsReplacement && !isIdentityEntry(parameter, argument)) {
      Set<TypeVariable> oldReplacementVariables = replacementVariables;
      // As in getReplacementVariables, the cache is not kept for a replacement that contains a
      // capture variable, whose bounds can change.
      List<TypeVariable> argumentVariables = argument.getTypeParameters();
      if (oldReplacementVariables != null && !hasCaptureVariable(argumentVariables)) {
        Set<TypeVariable> newReplacementVariables = new HashSet<>(oldReplacementVariables);
        newReplacementVariables.addAll(argumentVariables);
        result.replacementVariables = newReplacementVariables;
      }
      Set<GenericDeclaration> oldInstantiatedDeclarations = instantiatedDeclarations;
      if (oldInstantiatedDeclarations != null) {
        Set<GenericDeclaration> newInstantiatedDeclarations =
            new HashSet<>(oldInstantiatedDeclarations);
        GenericDeclaration declaration = getDeclaration(parameter);
        if (declaration != null) {
          newInstantiatedDeclarations.add(declaration);
        }
        result.instantiatedDeclarations = newInstantiatedDeclarations;
      }
    }
    return result;
  }

  /**
   * Returns a substitution that extends this one by mapping to itself each of the given type
   * variables that this one does not map. Returns this substitution if it maps all of them.
   *
   * @param variables type variables
   * @return a substitution that maps each of {@code variables}
   */
  Substitution extendWithIdentity(Collection<TypeVariable> variables) {
    // A copy of this substitution, made when the first variable is added.
    Substitution result = null;
    for (TypeVariable variable : variables) {
      if ((result == null ? this : result).get(variable) == null) {
        if (result == null) {
          result = new Substitution(this);
        }
        result.put(variable, variable);
      }
    }
    if (result == null) {
      return this;
    }
    // Mapping a type variable to itself changes neither cache.
    result.replacementVariables = replacementVariables;
    result.instantiatedDeclarations = instantiatedDeclarations;
    return result;
  }

  /**
   * Returns true if the given type is a type variable that stands for an unknown type when types
   * are compared. That is the case if this substitution maps the type variable to itself, as
   * determined by {@link #mapsToItself(TypeVariable)}, the type variable does not occur in the type
   * that this substitution maps a different type variable to, and the type variable is a type
   * parameter of a declaration whose type parameters this substitution instantiates, such as a
   * sibling of a type parameter that is being instantiated. Every other type variable, such as a
   * type parameter of an enclosing class or a copy of a type variable with other bounds that this
   * substitution maps the type variable to, stands for itself.
   *
   * @param type a type
   * @return true if {@code type} stands for an unknown type
   */
  boolean isUnknown(ReferenceType type) {
    if (!(type instanceof TypeVariable)) {
      return false;
    }
    TypeVariable variable = (TypeVariable) type;
    GenericDeclaration declaration = getDeclaration(variable);
    // A substitution that maps the type variable to a distinct copy of it, with other bounds, which
    // is equal to it, replaces the type variable:  the copy stands for itself, and the type
    // variable does not stand for an unknown type.
    return declaration != null
        && mapsToItself(variable)
        && !getReplacementVariables().contains(variable)
        && getInstantiatedDeclarations().contains(declaration);
  }

  /**
   * Returns true if the given type mentions a type variable that occurs in a type that this
   * substitution maps a different type variable to. Such a type variable stands for itself, even if
   * this substitution instantiates no type parameter: for {@code CAP := U}, {@code U} is fixed.
   *
   * @param type a type
   * @return true if {@code type} mentions a type variable that occurs in a replacement
   */
  boolean mentionsReplacementVariable(ReferenceType type) {
    Set<TypeVariable> replacementVariables = getReplacementVariables();
    if (replacementVariables.isEmpty()) {
      return false;
    }
    for (TypeVariable variable : type.getTypeParameters()) {
      if (replacementVariables.contains(variable)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if the given type variable occurs in a type that this substitution maps a
   * different type variable to. For example, this is true for {@code W} in {@code {K := W}} and in
   * {@code {K := List<W>}}. Such a type variable is fixed: it is not chosen when types are
   * compared. For example, in a substitution that maps {@code K} to {@code T}, {@code String} is
   * within the bound {@code K} only if {@code String} is a subtype of {@code T}.
   *
   * @param variable a type variable
   * @return true if {@code variable} occurs in a replacement for a different type variable
   */
  boolean isReplacementVariable(TypeVariable variable) {
    return getReplacementVariables().contains(variable);
  }

  /**
   * Returns true if this substitution maps some type parameter to a different type. A type
   * parameter is a type variable declared by a class or method, such as {@code T} in {@code
   * List<T>}, as opposed to a capture variable.
   *
   * @return true if this substitution instantiates some type parameter
   */
  boolean instantiatesTypeParameters() {
    return !getInstantiatedDeclarations().isEmpty();
  }

  /**
   * Returns the declaration of the given type variable, if it is a type parameter.
   *
   * @param variable a type variable
   * @return the declaration of {@code variable}, or null if it is not a type parameter
   */
  private static @Nullable GenericDeclaration getDeclaration(TypeVariable variable) {
    return variable instanceof ExplicitTypeVariable
        ? ((ExplicitTypeVariable) variable).getReflectionTypeVariable().getGenericDeclaration()
        : null;
  }

  /**
   * Returns the type variables that occur in a type that this substitution maps a different type
   * variable to.
   *
   * @return the type variables that occur in a replacement
   */
  private Set<TypeVariable> getReplacementVariables() {
    Set<TypeVariable> result = replacementVariables;
    if (result == null) {
      result = new HashSet<>();
      // CaptureTypeVariable.convert can change the bounds of a capture variable after this
      // substitution is created, which changes the type variables that occur in a replacement that
      // contains it.  So the result is not cached in that case.
      boolean cacheable = true;
      for (Map.Entry<TypeVariable, ReferenceType> entry : map.entrySet()) {
        if (!isIdentityEntry(entry.getKey(), entry.getValue())) {
          List<TypeVariable> variables = entry.getValue().getTypeParameters();
          result.addAll(variables);
          if (hasCaptureVariable(variables)) {
            cacheable = false;
          }
        }
      }
      if (cacheable) {
        replacementVariables = result;
      }
    }
    return result;
  }

  /**
   * Returns true if one of the given type variables is a capture variable. Unlike {@link
   * randoop.types.Type#hasCaptureVariable()}, this examines the result of {@code
   * getTypeParameters()}, which includes a capture variable in the component type of an array type
   * argument, as in {@code List<CAP[]>}.
   *
   * @param variables the type variables that occur in a type, from {@code getTypeParameters()}
   * @return true if one of {@code variables} is a capture variable
   */
  private static boolean hasCaptureVariable(List<TypeVariable> variables) {
    for (TypeVariable variable : variables) {
      if (variable instanceof CaptureTypeVariable) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the declarations of the type parameters that this substitution maps to a different
   * type.
   *
   * @return the declarations of the type parameters that this substitution instantiates
   */
  private Set<GenericDeclaration> getInstantiatedDeclarations() {
    Set<GenericDeclaration> result = instantiatedDeclarations;
    if (result == null) {
      result = new HashSet<>();
      for (Map.Entry<TypeVariable, ReferenceType> entry : map.entrySet()) {
        GenericDeclaration declaration = getDeclaration(entry.getKey());
        if (declaration != null && !isIdentityEntry(entry.getKey(), entry.getValue())) {
          result.add(declaration);
        }
      }
      instantiatedDeclarations = result;
    }
    return result;
  }

  /**
   * Returns a substitution that is like this one, but that maps the given type variable to the
   * given type, replacing any mapping of it in this substitution. Returns this substitution if it
   * already maps the type variable to that type, and if it maps the type variable to itself (as
   * determined by {@link #mapsToItself}) exactly when {@code type} is {@code variable}. The key of
   * an existing entry can be a copy of {@code variable} with other bounds, so the latter condition
   * can fail even if the former holds.
   *
   * @param variable a type variable
   * @param type the type to map {@code variable} to
   * @return a substitution that is like this one, but that maps {@code variable} to {@code type}
   */
  @SuppressWarnings("ReferenceEquality") // an equal copy of a type variable can have other bounds
  Substitution withMapping(TypeVariable variable, ReferenceType type) {
    // Reuse this substitution only if the stored entry is also an identity entry exactly when the
    // requested one is.  If this maps U to a distinct copy U', then withMapping(U', U') must make
    // U' the key, so that the entry maps U' to itself.
    TypeVariable key = getKey(variable);
    if (key != null
        && map.get(variable) == type
        && isIdentityEntry(key, type) == isIdentityEntry(variable, type)) {
      return this;
    }
    Substitution result = new Substitution(this);
    result.put(variable, type);
    return result;
  }

  /**
   * Returns the concrete type mapped from the type variable by this substitution. Returns null if
   * the variable is not in the substitution.
   *
   * @param parameter the variable
   * @return the concrete type mapped from the variable in this substitution, or null if there is no
   *     type for the variable
   */
  public @Nullable ReferenceType get(TypeVariable parameter) {
    return map.get(parameter);
  }

  /**
   * Returns the concrete type mapped from the type variable by this substitution. Returns the given
   * default value if the variable is not in the substitution.
   *
   * @param parameter the variable
   * @param defaultValue the default value to return if the variable is not in the substitution
   * @return the concrete type mapped from the variable in this substitution, or {@code default} if
   *     there is no type for the variable
   */
  public ReferenceType getOrDefault(TypeVariable parameter, ReferenceType defaultValue) {
    return map.getOrDefault(parameter, defaultValue);
  }

  /**
   * Returns the value for the given type.
   *
   * @param type the type variable
   * @return the value for the type variable, or null if there is none
   */
  public @Nullable ReferenceType get(Type type) {
    return rawMap.get(type);
  }

  /**
   * Returns the type variables mapped from by this. The result is unmodifiable, so that removing a
   * type variable from it cannot make {@link #map} inconsistent with {@link #rawMap} and the caches
   * of this substitution.
   *
   * @return the type variables mapped from by this
   */
  public Set<@KeyFor("this.map") TypeVariable> keySet() {
    return Collections.unmodifiableSet(map.keySet());
  }

  /** Print the entries of this substitution to standard out on multiple lines. */
  public void print() {
    for (Map.Entry<TypeVariable, ReferenceType> entry : map.entrySet()) {
      System.out.println(entry.getKey() + "(" + entry.getKey() + ")" + " := " + entry.getValue());
    }
  }

  /**
   * Add a type variable to concrete type mapping to the substitution.
   *
   * @param typeParameter the type variable
   * @param type the concrete type
   */
  @RequiresNonNull({"map", "rawMap"})
  private void put(
      @UnknownInitialization Substitution this, TypeVariable typeParameter, ReferenceType type) {
    // Copies of a type variable are equal, so `map.put` alone would keep an existing key that is a
    // copy of `typeParameter`, and pair it with `type`.  Removing the entry first makes the new
    // entry pair `typeParameter` with `type`, as given.
    map.remove(typeParameter);
    map.put(typeParameter, type);
    replacementVariables = null;
    instantiatedDeclarations = null;
    if (typeParameter instanceof ExplicitTypeVariable) {
      rawMap.put(((ExplicitTypeVariable) typeParameter).getReflectionTypeVariable(), type);
    }
  }

  /**
   * Returns true if this substitution is empty.
   *
   * @return true if this has no substitution pairs, false otherwise
   */
  public boolean isEmpty() {
    return map.isEmpty();
  }
}
