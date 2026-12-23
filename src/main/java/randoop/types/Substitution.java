package randoop.types;

import java.lang.reflect.GenericDeclaration;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
   * to or in one of {@link #retainedReplacements}, and those in {@link #fixedVariables}; null if
   * not yet computed, or if they can change because they include a capture variable whose bounds
   * are incomplete (see {@link CaptureTypeVariable#isConverted()}). Use {@link
   * #getReplacementVariables()} instead of reading this field.
   */
  private @Nullable Set<TypeVariable> replacementVariables = null;

  /**
   * The declarations of the type parameters that this substitution maps to a different type, and
   * those in {@link #retainedInstantiatedDeclarations}; null if not yet computed. Use {@link
   * #getInstantiatedDeclarations()} instead of reading this field.
   */
  private @Nullable Set<GenericDeclaration> instantiatedDeclarations = null;

  /**
   * Type variables that stand for themselves, in addition to those that occur in a replacement. Set
   * by {@link #withIdentityFor(Collection)}, which maps to themselves type variables that this
   * substitution may have introduced by a replacement, and by {@link #withFixed(Collection)}.
   * Unlike {@link #replacementVariables}, this is not a cache: it is copied with the substitution,
   * and is not recomputed from {@link #map}. Must not be modified.
   */
  private Set<TypeVariable> fixedVariables = Collections.emptySet();

  /**
   * Declarations whose type parameters are being instantiated, in addition to those of the type
   * parameters that {@link #map} maps to a different type. Set by {@link
   * #withIdentityFor(Collection)}, so that mapping a type parameter to itself does not change which
   * of its siblings stand for unknown types. Unlike {@link #instantiatedDeclarations}, this is not
   * a cache: it is copied with the substitution, and is not recomputed from {@link #map}. Must not
   * be modified.
   */
  private Set<GenericDeclaration> retainedInstantiatedDeclarations = Collections.emptySet();

  /**
   * Replacements that {@link #withIdentityFor(Collection)} removed from {@link #map}: the types
   * that this substitution's predecessor mapped a reset type variable to. The type variables that
   * occur in them are fixed, as they were before the reset (see {@link
   * #getReplacementVariables()}). They are recomputed from these types, rather than recorded in
   * {@link #fixedVariables}, because a capture variable in a replacement can have incomplete bounds
   * (see {@link CaptureTypeVariable#isConverted()}): its conversion can add a type variable to them
   * later, which is then fixed too. Unlike {@link #replacementVariables}, this is not a cache: it
   * is copied with the substitution. Must not be modified.
   */
  private List<ReferenceType> retainedReplacements = Collections.emptyList();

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
    fixedVariables = substitution.fixedVariables;
    retainedInstantiatedDeclarations = substitution.retainedInstantiatedDeclarations;
    retainedReplacements = substitution.retainedReplacements;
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
   * <p>Two substitutions are equal if they map the same type variables to types that are identical,
   * including the bounds of the type variables in them (see {@link
   * TypeVariable#areIdentical(ReferenceType, ReferenceType)}); if they map the same type variables
   * to themselves (see {@link #mapsToItself}); if they have the same fixed variables and retained
   * instantiated declarations; and if the same type variables occur in their retained replacements.
   * For example, {@code [T := T, S := S]} and {@code [T := C, S := S]}, where {@code C} is a copy
   * of {@code T} with other bounds, are not equal: only the second makes {@code S} an unknown,
   * because it replaces {@code T}.
   *
   * <p>As in {@link #isConsistentWith(Substitution)}, the values are compared only by {@link
   * TypeVariable#areIdentical(ReferenceType, ReferenceType)}, not by {@code equals}, which
   * distinguishes representations of the same type: for example, a {@link GenericClassType} and the
   * equivalent {@link InstantiatedType} that {@link GenericClassType#toInstantiatedType()} returns.
   *
   * @return true if the substitutions are equal, as described above, and false otherwise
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
    if (!(map.keySet().equals(s.map.keySet())
        && fixedVariables.equals(s.fixedVariables)
        && retainedInstantiatedDeclarations.equals(s.retainedInstantiatedDeclarations)
        && retainedReplacementVariables().equals(s.retainedReplacementVariables()))) {
      return false;
    }
    for (Map.Entry<TypeVariable, ReferenceType> entry : map.entrySet()) {
      ReferenceType otherValue = s.map.get(entry.getKey());
      if (otherValue == null
          || !TypeVariable.areIdentical(entry.getValue(), otherValue)
          || isIdentityEntry(entry.getKey(), entry.getValue()) != s.mapsToItself(entry.getKey())) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns the type variables that occur in {@link #retainedReplacements}, including those in the
   * bounds of the type variables in them.
   *
   * @return the type variables that occur in the retained replacements
   */
  @SuppressWarnings("MixedMutabilityReturnType")
  private Set<TypeVariable> retainedReplacementVariables() {
    if (retainedReplacements.isEmpty()) {
      return Collections.emptySet();
    }
    Set<TypeVariable> result = new HashSet<>();
    for (ReferenceType replacement : retainedReplacements) {
      addVariables(replacement, result);
    }
    return result;
  }

  @Override
  public int hashCode() {
    // The values are not hashed:  values that are identical, as compared by equals, can have
    // different hash codes, as a GenericClassType and the equivalent InstantiatedType do.
    return Objects.hash(map.keySet(), fixedVariables, retainedInstantiatedDeclarations);
  }

  @Override
  public String toString() {
    return map.toString();
  }

  /**
   * Two substitutions are consistent if their type variables are disjoint or, if they both map the
   * same type variable, they map it to the same type. Types that are equal but contain copies of a
   * type variable with different bounds are not the same; see {@link
   * TypeVariable#areIdentical(ReferenceType, ReferenceType)}. This is the test for whether this
   * substitution can be extended by the other substitution using {@link #extend(Substitution)}.
   *
   * @param substitution the other substitution to check for consistency with this substitution
   * @return true if the substitutions are consistent, false otherwise
   */
  public boolean isConsistentWith(Substitution substitution) {
    for (Map.Entry<TypeVariable, ReferenceType> entry : substitution.map.entrySet()) {
      ReferenceType value = this.get(entry.getKey());
      if (value != null && !TypeVariable.areIdentical(value, entry.getValue())) {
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
   *
   * @param v1 a type, or null
   * @param v2 a type, or null
   * @throws IllegalArgumentException if {@code v1} and {@code v2} are different non-null types
   */
  private static void requireSameEntry(@Nullable ReferenceType v1, @Nullable ReferenceType v2) {
    if (v1 != null && v2 != null && !TypeVariable.areIdentical(v1, v2)) {
      throw new IllegalArgumentException(
          String.format("Substitutions map a key to distinct types %s and %s", v1, v2));
    }
  }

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
   * substitutions contain the same type variable, they must map to the same type. Types that are
   * equal but contain copies of a type variable with different bounds are not the same; see {@link
   * #isConsistentWith(Substitution)}.
   *
   * <p>If both substitutions map a type variable, the key of the result's entry is the key of the
   * entry in {@code other}, unless that entry maps its key to itself. Otherwise, an entry that maps
   * a copy {@code c} of a type variable to itself could replace an entry that maps the type
   * variable to {@code c}, and {@link #mapsToItself(TypeVariable)} would depend on the order in
   * which the substitutions were combined. The value of the result's entry is the value of the same
   * entry as its key, so that the key and value are kept together.
   *
   * @param other the substitution to add to this substitution
   * @return a new substitution that is this substitution extended by the given substitution
   */
  @SuppressWarnings("ReferenceEquality") // whether an entry maps its key object to itself
  public Substitution extend(Substitution other) {
    Substitution result = new Substitution(this);
    // If both substitutions map a type variable, one to itself and the other to a copy of it with
    // other bounds (or vice versa), then the result keeps the entry that is not a self-mapping,
    // whichever operand it comes from.  A self-mapping occurs in no replacement and instantiates no
    // declaration, so the result loses no evidence about which type variables are unknowns; that
    // evidence is derived from the result's entries (see getReplacementVariables and
    // getInstantiatedDeclarations), and so a later change to an entry can change it.
    for (Map.Entry<TypeVariable, ReferenceType> entry : other.map.entrySet()) {
      TypeVariable key = entry.getKey();
      ReferenceType value = entry.getValue();
      ReferenceType existing = result.map.get(key);
      requireSameEntry(existing, value);
      if (existing == null || value != key) {
        // Replace the existing entry, if any, by the entry of `other`, including its key and value.
        // `put` also updates `rawMap` with the same value.  Each key of `other.rawMap` corresponds
        // to a key of `other.map`, so this loop handles `other.rawMap` too.
        result.put(key, value);
      }
    }
    result.fixedVariables = union(fixedVariables, other.fixedVariables);
    result.retainedInstantiatedDeclarations =
        union(retainedInstantiatedDeclarations, other.retainedInstantiatedDeclarations);
    result.retainedReplacements = concat(retainedReplacements, other.retainedReplacements);
    return result;
  }

  /**
   * Returns the concatenation of two lists. Neither the arguments nor the result may be modified.
   *
   * @param <E> the type of the list elements
   * @param list1 a list
   * @param list2 a list
   * @return the concatenation of the two lists; may be one of them
   */
  private static <E> List<E> concat(List<E> list1, List<E> list2) {
    if (list2.isEmpty()) {
      return list1;
    }
    if (list1.isEmpty()) {
      return list2;
    }
    List<E> result = new ArrayList<>(list1);
    result.addAll(list2);
    return Collections.unmodifiableList(result);
  }

  /**
   * Returns the union of two sets. Neither the arguments nor the result may be modified.
   *
   * @param <E> the type of the set elements
   * @param set1 a set
   * @param set2 a set
   * @return the union of the two sets; may be one of them
   */
  private static <E> Set<E> union(Set<E> set1, Set<E> set2) {
    if (set2.isEmpty()) {
      return set1;
    }
    if (set1.isEmpty()) {
      return set2;
    }
    Set<E> result = new HashSet<>(set1);
    result.addAll(set2);
    return Collections.unmodifiableSet(result);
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
   * Returns true if the given entry maps its key to itself: that is, to the object that is the key.
   * An entry that maps its key to a distinct copy of it with other bounds is not a self-mapping,
   * though the copy equals the key; it replaces the type variable.
   *
   * @param key the key of an entry
   * @param value the value of the entry
   * @return true if the entry maps {@code key} to itself
   */
  private static boolean isIdentityEntry(TypeVariable key, @Nullable ReferenceType value) {
    return randoop.types.Type.sameType(key, value);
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
   * Returns this substitution, modified so that it maps each of the given type variables to itself:
   * each one that it maps to a different object, including a copy of it with other bounds, is
   * mapped to itself instead. So is each one whose entry's key is a copy of it with other bounds,
   * even if the entry's value is the given type variable itself: for a copy {@code C} of {@code T},
   * an entry {@code T -> C} becomes {@code C -> C}. Applying the result to a type in which only
   * those type variables occur does not change the type. This is useful for comparing a type to
   * which this substitution has already been applied, without applying it a second time to the type
   * variables that came from its replacements.
   *
   * <p>The result classifies each type variable as an unknown or not (see {@link
   * #isUnknown(ReferenceType)}) as this substitution does. In particular, each type variable that
   * the result maps to itself instead, and that is not an unknown for this substitution, stands for
   * itself, and the declarations whose type parameters this substitution instantiates are still
   * instantiated. For example, from {@code [T := U, U := T, S := String]} for sibling type
   * parameters {@code S}, {@code T}, and {@code U}, the result for {@code [T, U]} maps {@code T}
   * and {@code U} to themselves, but they stand for themselves rather than for unknowns.
   *
   * @param variables type variables
   * @return this substitution, modified to map each of {@code variables} to itself
   */
  @SuppressWarnings("ReferenceEquality") // an equal copy of a type variable can have other bounds
  Substitution withIdentityFor(Collection<TypeVariable> variables) {
    Set<TypeVariable> reset = new LinkedHashSet<>();
    for (TypeVariable variable : variables) {
      ReferenceType type = get(variable);
      // An entry whose key is a copy of `variable`, with other bounds, is also reset, so that the
      // key of the result's entry is `variable` itself.
      if (type != null && (type != variable || !hasIdenticalKey(variable))) {
        reset.add(variable);
      }
    }
    if (reset.isEmpty()) {
      return this;
    }
    // Determine the classification before changing the mappings, which changes it.  The type
    // variables in the replacements that the reset removes stay fixed.  Those replacements are
    // retained, rather than the type variables now in them, because a capture variable in them can
    // have incomplete bounds:  its conversion can add a type variable that is then fixed, as it is
    // for this substitution.
    Set<TypeVariable> newFixedVariables = new HashSet<>(fixedVariables);
    for (TypeVariable variable : reset) {
      if (!isUnknown(variable)) {
        newFixedVariables.add(variable);
      }
    }
    List<ReferenceType> newRetainedReplacements = new ArrayList<>(retainedReplacements);
    for (Map.Entry<TypeVariable, ReferenceType> entry : map.entrySet()) {
      if (reset.contains(entry.getKey()) && !isIdentityEntry(entry.getKey(), entry.getValue())) {
        newRetainedReplacements.add(entry.getValue());
      }
    }
    Set<GenericDeclaration> newInstantiatedDeclarations =
        new HashSet<>(getInstantiatedDeclarations());
    Substitution result = new Substitution(this);
    for (TypeVariable variable : reset) {
      result.put(variable, variable);
    }
    result.fixedVariables = Collections.unmodifiableSet(newFixedVariables);
    result.retainedReplacements = Collections.unmodifiableList(newRetainedReplacements);
    result.retainedInstantiatedDeclarations =
        Collections.unmodifiableSet(newInstantiatedDeclarations);
    return result;
  }

  /**
   * Returns a substitution that is like this one, but that fixes each of the given type variables
   * (see {@link #isFixed(TypeVariable)}), so that it stands for itself rather than for an unknown
   * (see {@link #isUnknown(ReferenceType)}). The mappings are unchanged, so every other type
   * variable is an unknown exactly when it is one for this substitution. Returns this substitution
   * if it already records the fix of each of the given type variables.
   *
   * <p>The result fixes each of the given type variables even after a later change to its mappings,
   * such as by {@link #withMapping(TypeVariable, ReferenceType)}. For example, {@code [Y := X]}
   * fixes {@code X}, because {@code X} occurs in a replacement; the result of this method for
   * {@code [X]} still fixes {@code X} after {@code withMapping} maps {@code Y} to {@code Integer}.
   *
   * @param variables type variables
   * @return a substitution like this one, that fixes each of {@code variables}
   */
  Substitution withFixed(Collection<TypeVariable> variables) {
    // Test fixedVariables, not getReplacementVariables():  a type variable that is fixed only
    // because it occurs in a replacement could become an unknown if that replacement changed.
    if (fixedVariables.containsAll(variables)) {
      return this;
    }
    Set<TypeVariable> newFixedVariables = new HashSet<>(fixedVariables);
    newFixedVariables.addAll(variables);
    Substitution result = new Substitution(this);
    result.fixedVariables = Collections.unmodifiableSet(newFixedVariables);
    return result;
  }

  /**
   * Returns true if the given type is a type variable that stands for an unknown type when types
   * are compared. That is the case if this substitution maps the type variable to itself (not to a
   * copy of it with other bounds; see {@link #mapsToItself(TypeVariable)}), the type variable does
   * not occur in the type that this substitution maps a different type variable to (nor did, before
   * {@link #withIdentityFor(Collection)} changed this substitution), and the type variable is a
   * type parameter of a declaration whose type parameters this substitution instantiates, such as a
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
    // mapsToItself, unlike equals, distinguishes a mapping of a type variable to itself from a
    // mapping to a copy of it with other bounds, which fixes the type variable to that copy rather
    // than leaving it an unknown.
    return declaration != null
        && mapsToItself(variable)
        && !getReplacementVariables().contains(variable)
        && getInstantiatedDeclarations().contains(declaration);
  }

  /**
   * Returns true if the given type variable stands for itself because of this substitution: it
   * occurs in the type that this substitution maps a different type variable to, or {@link
   * #withIdentityFor(Collection)} fixed it. For example, {@code V} is fixed by {@code [T := V]}. A
   * fixed type variable is not chosen when types are compared: for the substitution {@code [K :=
   * T]}, {@code String} is within the bound {@code K} only if {@code String} is a subtype of {@code
   * T}. A type variable that is not fixed can still stand for itself; see {@link
   * #isUnknown(ReferenceType)}.
   *
   * @param variable a type variable
   * @return true if this substitution fixes {@code variable}
   */
  boolean isFixed(TypeVariable variable) {
    return getReplacementVariables().contains(variable);
  }

  /**
   * Returns true if the given type variable is not a type parameter of an enclosing declaration of
   * the declarations whose type parameters this substitution instantiates. That is the case if this
   * substitution instantiates no type parameter, or if it instantiates a type parameter of the
   * declaration of the given type variable. For example, for {@code class Outer<E>} with a method
   * {@code <T extends List<E>> void m()}, the result for {@code E} is false for {@code [T :=
   * String]}, because {@code E} stands for itself in the bound of {@code T}, and true for the empty
   * substitution.
   *
   * @param variable a type variable
   * @return true if {@code variable} is not a type parameter of an enclosing declaration of the
   *     declarations whose type parameters this substitution instantiates
   */
  boolean canBeUnknown(TypeVariable variable) {
    Set<GenericDeclaration> declarations = getInstantiatedDeclarations();
    if (declarations.isEmpty()) {
      return true;
    }
    GenericDeclaration declaration = getDeclaration(variable);
    return declaration != null && declarations.contains(declaration);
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
   * Returns the type variable that this substitution maps {@code type} to, if {@code type} is a
   * type variable that this substitution maps to a type variable. Otherwise, returns {@code
   * substituted}, which is the result of applying this substitution to {@code type}.
   *
   * <p>The two can differ in their bounds. Applying this substitution to a type variable whose
   * bound it changes produces a copy of the replacement with the bounds of the original type
   * variable. For example, for {@code <A, K extends A>} and a substitution that maps {@code A} to
   * {@code Number} and {@code K} to a capture variable {@code CAP} with lower bound {@code
   * Integer}, applying the substitution to {@code K} produces a copy of {@code CAP} whose lower
   * bound is the null type, but this method returns {@code CAP} itself. A replacement variable is
   * fixed (see {@link #isFixed}), so a comparison with it uses its own bounds.
   *
   * <p>If this substitution maps {@code type}, or a copy of it with other bounds, to itself (see
   * {@link #mapsToItself}), then the result is {@code substituted}: the lookup is by equality, so
   * the value of that entry can be a copy of {@code type} with other bounds, which does not replace
   * {@code type}.
   *
   * @param type a type
   * @param substituted the result of applying this substitution to {@code type}
   * @return the type variable that this substitution maps {@code type} to, or {@code substituted}
   */
  TypeVariable getReplacement(ReferenceType type, TypeVariable substituted) {
    if (type instanceof TypeVariable && !mapsToItself((TypeVariable) type)) {
      ReferenceType replacement = get((TypeVariable) type);
      if (replacement instanceof TypeVariable) {
        return (TypeVariable) replacement;
      }
    }
    return substituted;
  }

  /**
   * Returns the type variables that occur in a type that this substitution maps a different type
   * variable to or in one of {@link #retainedReplacements}, and the type variables in {@link
   * #fixedVariables}.
   *
   * @return the type variables that occur in a replacement, and the fixed type variables
   */
  private Set<TypeVariable> getReplacementVariables() {
    Set<TypeVariable> result = replacementVariables;
    if (result == null) {
      result = new HashSet<>(fixedVariables);
      // True if no capture variable in the result has incomplete bounds.
      boolean converted = areConverted(fixedVariables);
      for (Map.Entry<TypeVariable, ReferenceType> entry : map.entrySet()) {
        // Not `equals`:  a copy of the key with other bounds is equal to it, but replaces it.  Such
        // a copy is a replacement, as are the type variables in its bounds.
        if (!isIdentityEntry(entry.getKey(), entry.getValue())) {
          // The call comes first, so that it runs for every replacement:  `result` needs all their
          // variables, even if it is not cached.
          converted = addVariables(entry.getValue(), result) && converted;
        }
      }
      for (ReferenceType replacement : retainedReplacements) {
        converted = addVariables(replacement, result) && converted;
      }
      if (converted) {
        replacementVariables = result;
      }
    }
    return result;
  }

  /**
   * Adds to {@code variables} the type variables that occur in the given type, including those in
   * the bounds of each type variable that occurs in it. Unlike {@link
   * ReferenceType#getTypeParameters()}, this visits every occurrence of a type variable. That
   * method keeps only one of a capture variable and a copy of it with other bounds, because they
   * are equal, as in {@code Map<Ccopy, C>}; then it can omit the type variables in the bounds of
   * the other, and the incompleteness of the bounds of the other (see {@link
   * CaptureTypeVariable#isConverted()}).
   *
   * @param type a type
   * @param variables the set to add the type variables to
   * @return true if each capture variable that occurs in {@code type} has complete bounds
   */
  private static boolean addVariables(ReferenceType type, Set<TypeVariable> variables) {
    return addVariables(type, variables, Collections.newSetFromMap(new IdentityHashMap<>()));
  }

  /**
   * Adds to {@code variables} the type variables that occur in the given type; see {@link
   * #addVariables(ReferenceType, Set)}.
   *
   * @param type a type
   * @param variables the set to add the type variables to
   * @param visited the types already visited, compared by identity; a type variable can occur in
   *     its own bounds, and a type can share structure with itself
   * @return true if each capture variable that occurs in {@code type} has complete bounds
   */
  private static boolean addVariables(
      ReferenceType type, Set<TypeVariable> variables, Set<Object> visited) {
    if (!visited.add(type)) {
      // The first visit determined the result for this type.
      return true;
    }
    // Each recursive call is the left operand of `&&`, so that the traversal adds every type
    // variable, even after it finds an incomplete capture variable.
    if (type instanceof ParameterType) {
      // A type variable or a wildcard.
      boolean converted = true;
      if (type instanceof TypeVariable) {
        variables.add((TypeVariable) type);
        converted =
            !(type instanceof CaptureTypeVariable) || ((CaptureTypeVariable) type).isConverted();
      }
      ParameterType parameterType = (ParameterType) type;
      converted = addVariables(parameterType.getLowerTypeBound(), variables, visited) && converted;
      return addVariables(parameterType.getUpperTypeBound(), variables, visited) && converted;
    }
    if (type instanceof ArrayType) {
      randoop.types.Type componentType = ((ArrayType) type).getComponentType();
      return !componentType.isReferenceType()
          || addVariables((ReferenceType) componentType, variables, visited);
    }
    if (type instanceof InstantiatedType || type instanceof NonParameterizedType) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      boolean converted = true;
      for (TypeArgument argument : classType.getTypeArguments()) {
        if (argument instanceof ReferenceArgument) {
          converted =
              addVariables(((ReferenceArgument) argument).getReferenceType(), variables, visited)
                  && converted;
        } else if (argument instanceof WildcardArgument) {
          converted =
              addVariables(((WildcardArgument) argument).getTypeBound(), variables, visited)
                  && converted;
        } else {
          converted = addAll(argument.getTypeParameters(), variables) && converted;
        }
      }
      if (classType.isMemberClass() && classType.enclosingType != null) {
        converted = addVariables(classType.enclosingType, variables, visited) && converted;
      }
      return converted;
    }
    // A generic class or the null type.  Visit each type parameter, so that the type variables in
    // its bounds are added too.
    return addVariables(type.getTypeParameters(), variables, visited);
  }

  /**
   * Adds to {@code variables} the given type variables and the type variables that occur in their
   * bounds; see {@link #addVariables(ReferenceType, Set)}.
   *
   * @param newVariables the type variables to add
   * @param variables the set to add the type variables to
   * @param visited the types already visited, compared by identity
   * @return true if each capture variable that is or occurs in the bounds of {@code newVariables}
   *     has complete bounds
   */
  private static boolean addVariables(
      List<TypeVariable> newVariables, Set<TypeVariable> variables, Set<Object> visited) {
    boolean converted = true;
    for (TypeVariable variable : newVariables) {
      converted = addVariables(variable, variables, visited) && converted;
    }
    return converted;
  }

  /**
   * Adds to {@code variables} the type variables that occur in the given bound; see {@link
   * #addVariables(ReferenceType, Set)}.
   *
   * @param bound a type bound
   * @param variables the set to add the type variables to
   * @param visited the types already visited, compared by identity
   * @return true if each capture variable that occurs in {@code bound} has complete bounds
   */
  private static boolean addVariables(
      ParameterBound bound, Set<TypeVariable> variables, Set<Object> visited) {
    if (bound instanceof ReferenceBound) {
      return addVariables(((ReferenceBound) bound).getBoundType(), variables, visited);
    }
    if (bound instanceof IntersectionTypeBound) {
      boolean converted = true;
      for (ParameterBound member : ((IntersectionTypeBound) bound).getBounds()) {
        converted = addVariables(member, variables, visited) && converted;
      }
      return converted;
    }
    // A lazy bound, whose type variables are type parameters, not capture variables.  Visit each of
    // them, so that the type variables in their bounds are added too, as X is for List<Y> where Y
    // extends Map<X, Z>.  The type variables of a lazy bound are the shared objects that
    // TypeVariable.forType returns, so `visited` stops the traversal of mutually recursive bounds.
    return addVariables(bound.getTypeParameters(), variables, visited);
  }

  /**
   * Adds the given type variables to {@code variables}.
   *
   * @param newVariables the type variables to add
   * @param variables the set to add them to
   * @return true if each capture variable among {@code newVariables} has complete bounds
   */
  private static boolean addAll(List<TypeVariable> newVariables, Set<TypeVariable> variables) {
    variables.addAll(newVariables);
    return areConverted(newVariables);
  }

  /**
   * Returns true if no capture variable among the given type variables has incomplete bounds. The
   * bounds of such a capture variable can still change, which can change the type variables that
   * occur in a type that contains it.
   *
   * @param variables type variables
   * @return true if each capture variable in {@code variables} has complete bounds
   */
  private static boolean areConverted(Collection<TypeVariable> variables) {
    for (TypeVariable variable : variables) {
      if (variable instanceof CaptureTypeVariable
          && !((CaptureTypeVariable) variable).isConverted()) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns the declarations of the type parameters that this substitution maps to a different
   * type, and the declarations in {@link #retainedInstantiatedDeclarations}.
   *
   * @return the declarations of the type parameters that this substitution instantiates
   */
  private Set<GenericDeclaration> getInstantiatedDeclarations() {
    Set<GenericDeclaration> result = instantiatedDeclarations;
    if (result == null) {
      result = new HashSet<>(retainedInstantiatedDeclarations);
      for (Map.Entry<TypeVariable, ReferenceType> entry : map.entrySet()) {
        GenericDeclaration declaration = getDeclaration(entry.getKey());
        // Not `equals`:  a copy of the key with other bounds is equal to it, but replaces it.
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
   * already maps the type variable to that type, the key of that entry is the given type variable
   * itself rather than a copy of it with other bounds, and it maps the type variable to itself (as
   * determined by {@link #mapsToItself}) exactly when {@code type} is {@code variable}.
   *
   * @param variable a type variable
   * @param type the type to map {@code variable} to
   * @return a substitution that is like this one, but that maps {@code variable} to {@code type}
   */
  @SuppressWarnings("ReferenceEquality") // an equal copy of a type variable can have other bounds
  Substitution withMapping(TypeVariable variable, ReferenceType type) {
    // The existing entry can have a copy of `variable` as its key.  Reuse this substitution only if
    // the key of the stored entry is `variable` itself, so that the stored entry is also an
    // identity entry exactly when the requested one is:  {X := Xcopy} replaces X, but
    // {Xcopy := Xcopy} does not.  If this maps U to a distinct copy U', then withMapping(U', U')
    // must make U' the key, so that the entry maps U' to itself.
    TypeVariable key = getKey(variable);
    if (key == variable && map.get(variable) == type) {
      return this;
    }
    boolean oldIsReplacement = get(variable) != null && !mapsToItself(variable);
    Substitution result = new Substitution(this);
    result.put(variable, type);
    // Update the caches instead of recomputing them, if this substitution did not replace the
    // type variable by a different type, and the result does.  As in the caches, a copy of the type
    // variable with other bounds is a different type.  After `put`, the key of the entry is
    // `variable`.
    if (!oldIsReplacement && !isIdentityEntry(variable, type)) {
      Set<TypeVariable> oldReplacementVariables = replacementVariables;
      if (oldReplacementVariables != null) {
        // The cached set has only type variables with complete bounds.  addVariables checks those
        // of `type` as it finds them, before a set can drop a capture variable that is equal to a
        // copy of it.
        Set<TypeVariable> newReplacementVariables = new HashSet<>(oldReplacementVariables);
        if (addVariables(type, newReplacementVariables)) {
          result.replacementVariables = newReplacementVariables;
        }
      }
      Set<GenericDeclaration> oldInstantiatedDeclarations = instantiatedDeclarations;
      if (oldInstantiatedDeclarations != null) {
        Set<GenericDeclaration> newInstantiatedDeclarations =
            new HashSet<>(oldInstantiatedDeclarations);
        GenericDeclaration declaration = getDeclaration(variable);
        if (declaration != null) {
          newInstantiatedDeclarations.add(declaration);
        }
        result.instantiatedDeclarations = newInstantiatedDeclarations;
      }
    }
    return result;
  }

  /**
   * Returns true if this substitution has an entry whose key is the given type variable itself,
   * rather than a copy of it with other bounds.
   *
   * @param variable a type variable
   * @return true if {@code variable} itself is a key of this substitution
   */
  @SuppressWarnings("ReferenceEquality") // an equal copy of a type variable can have other bounds
  private boolean hasIdenticalKey(TypeVariable variable) {
    for (TypeVariable key : map.keySet()) {
      if (key == variable) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns a substitution that is like this one, but that maps none of {@code variables}. Returns
   * this substitution if it maps none of them. For example, for {@code {T -> U, X -> Integer}} and
   * the list {@code [T]}, the result is {@code {X -> Integer}}.
   *
   * @param variables the type variables to remove the mappings of
   * @return a substitution that is like this one, but that maps none of {@code variables}
   */
  Substitution withoutMappings(List<TypeVariable> variables) {
    // A copy of this substitution, made when the first of `variables` that this maps is found.
    Substitution result = null;
    for (TypeVariable variable : variables) {
      if (map.containsKey(variable)) {
        if (result == null) {
          result = new Substitution(this);
        }
        result.map.remove(variable);
        if (variable instanceof ExplicitTypeVariable) {
          result.rawMap.remove(((ExplicitTypeVariable) variable).getReflectionTypeVariable());
        }
      }
    }
    return result == null ? this : result;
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
