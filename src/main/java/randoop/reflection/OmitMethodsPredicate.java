package randoop.reflection;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Array;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.MalformedParameterizedTypeException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.util.Log;

/**
 * This class tests whether an operation should be omitted from the operation set, because it is
 * matched by an omit pattern or because a call to it might dispatch to an operation that is.
 *
 * <p>A pattern matches an operation representing a constructor or method if the pattern matches the
 * {@link RawSignature} of the operation. The class in the signature is the class that declares the
 * constructor or method, not a class that inherits it.
 *
 * <p>If a method m is omitted, then every method that m overrides should also be omitted, so that
 * Randoop doesn't call any method that might dispatch to m at run time. For example, if an omit
 * pattern matches {@code my.package.MyClass.toString()}, then {@code Object.toString()} should also
 * be omitted (because otherwise a variable {@code myObject} might hold a {@code MyClass}, and a
 * call {@code myObject.toString()} might dispatch to {@code my.package.MyClass.toString()}).
 *
 * <p>A predicate built from omit patterns alone does not omit overridden methods, because it cannot
 * determine which methods its patterns match without a set of classes to examine. A client first
 * applies {@link #shouldOmit} to the operations of the classes under test, then passes the
 * operations that it omits to {@link #omittingOverriddenMethods}, which returns a new predicate
 * that also omits every method that those operations override.
 *
 * <p>A method that overrides an omitted method is not omitted. That means that if {@code
 * MyClass.m()} is omitted and {@code MySubclass} overrides {@code m()}, Randoop will not output
 *
 * <pre>
 *   MyClass x = ...
 *   x.m()
 * </pre>
 *
 * but it might output
 *
 * <pre>
 *   MySubclass x = ...
 *   x.m()
 * </pre>
 */
public class OmitMethodsPredicate {

  /** Set to true to produce voluminous debugging regarding omission. */
  private static boolean logOmit = false;

  /**
   * Maps the text of a parameterized type to a short, unique identifier for the type. See {@link
   * #describe}.
   */
  private static final Map<String, String> parameterizedTypeIds = new ConcurrentHashMap<>();

  /** The number of identifiers that have been created for {@link #parameterizedTypeIds}. */
  private static final AtomicInteger numParameterizedTypeIds = new AtomicInteger();

  /** An OmitMethodsPredicate that does no omission. */
  public static final OmitMethodsPredicate NO_OMISSION =
      new OmitMethodsPredicate(new ArrayList<>(0));

  /** {@code Pattern}s to match operations that should be omitted. Never side-effected. */
  private final List<Pattern> omitPatterns;

  /**
   * {@code Pattern}s to match operations that should be omitted, unless the operation is exempt:
   * that is, its signature matches a pattern in {@link #exemptPatterns}. Typically, these are the
   * default omit patterns. Never side-effected.
   */
  private final List<Pattern> exemptibleOmitPatterns;

  /**
   * {@code Pattern}s to match the signatures of operations that {@link #exemptibleOmitPatterns}
   * does not omit. Never side-effected.
   */
  private final List<Pattern> exemptPatterns;

  /**
   * Methods that this predicate omits even though no pattern matches them, because a call to them
   * might dispatch to an omitted method. Maps each such method to the classes whose instances
   * dispatch a call to the method to an omitted method. For example, if a pattern matches {@code
   * MyClass.toString()}, then this maps {@code Object.toString()} to a set that contains {@code
   * MyClass}. Neither the map nor its values are ever side-effected.
   */
  private final Map<Method, Set<Class<?>>> overriddenMethods;

  /**
   * Create a new OmitMethodsPredicate.
   *
   * @param omitPatterns a list of regular expressions for method signatures. May be empty.
   */
  public OmitMethodsPredicate(List<Pattern> omitPatterns) {
    this(omitPatterns, Collections.emptyList(), Collections.emptyList());
  }

  /**
   * Create a new OmitMethodsPredicate.
   *
   * @param omitPatterns a list of regular expressions for method signatures. May be empty.
   * @param exemptibleOmitPatterns a list of regular expressions for method signatures, which do not
   *     omit an operation whose signature matches {@code exemptPatterns}. May be empty.
   * @param exemptPatterns a list of regular expressions for the signatures of operations that
   *     {@code exemptibleOmitPatterns} does not omit. May be empty.
   */
  public OmitMethodsPredicate(
      List<Pattern> omitPatterns,
      List<Pattern> exemptibleOmitPatterns,
      List<Pattern> exemptPatterns) {
    this(omitPatterns, exemptibleOmitPatterns, exemptPatterns, Collections.emptyMap());
  }

  /**
   * Create a new OmitMethodsPredicate.
   *
   * @param omitPatterns a list of regular expressions for method signatures. May be empty.
   * @param exemptibleOmitPatterns a list of regular expressions for method signatures, which do not
   *     omit an operation whose signature matches {@code exemptPatterns}. May be empty.
   * @param exemptPatterns a list of regular expressions for the signatures of operations that
   *     {@code exemptibleOmitPatterns} does not omit. May be empty.
   * @param overriddenMethods methods to omit even though no pattern matches them, each mapped to
   *     the classes whose instances dispatch a call to it to an omitted method
   */
  private OmitMethodsPredicate(
      List<Pattern> omitPatterns,
      List<Pattern> exemptibleOmitPatterns,
      List<Pattern> exemptPatterns,
      Map<Method, Set<Class<?>>> overriddenMethods) {
    this.omitPatterns = new ArrayList<>(omitPatterns);
    this.exemptibleOmitPatterns = new ArrayList<>(exemptibleOmitPatterns);
    this.exemptPatterns = new ArrayList<>(exemptPatterns);
    this.overriddenMethods = overriddenMethods;
  }

  /**
   * Returns a predicate that omits everything that this one does, plus every method that is
   * overridden by a method among {@code omittedOperations}. If an operation's declaring type
   * inherits the operation's method, the returned predicate also omits that method, because the
   * receiver of a call to the method might be an instance of the declaring type.
   *
   * @param omittedOperations a collection of operations that this predicate omits
   * @return a predicate that also omits the methods that {@code omittedOperations} override, or
   *     this predicate if it already omits them
   */
  public OmitMethodsPredicate omittingOverriddenMethods(
      Collection<? extends TypedOperation> omittedOperations) {
    // Group the omitted methods by receiver class, so that each class's hierarchy is examined once.
    Map<Class<?>, Set<Method>> omittedMethodsByReceiver = new LinkedHashMap<>();
    for (TypedOperation omitted : omittedOperations) {
      AccessibleObject reflectionObject = omitted.getOperation().getReflectionObject();
      if (!(reflectionObject instanceof Method)) {
        continue;
      }
      Method m = (Method) reflectionObject;
      // The operation's declaring type can be a subclass that inherits m. Search from that
      // subclass, so that methods it implements via m (such as methods of interfaces that the
      // subclass implements but m's declaring class does not) are found.
      Class<?> receiverClass = m.getDeclaringClass();
      if (omitted instanceof TypedClassOperation) {
        Class<?> declaringTypeClass =
            ((TypedClassOperation) omitted).getDeclaringType().getRuntimeClass();
        if (receiverClass.isAssignableFrom(declaringTypeClass)) {
          receiverClass = declaringTypeClass;
        }
      }
      omittedMethodsByReceiver.computeIfAbsent(receiverClass, k -> new HashSet<>()).add(m);
    }

    Map<Method, Set<Class<?>>> newOverriddenMethods = new HashMap<>();
    for (Map.Entry<Method, Set<Class<?>>> entry : overriddenMethods.entrySet()) {
      newOverriddenMethods.put(entry.getKey(), new HashSet<>(entry.getValue()));
    }
    boolean changed = false;
    for (Map.Entry<Class<?>, Set<Method>> entry : omittedMethodsByReceiver.entrySet()) {
      Class<?> receiverClass = entry.getKey();
      for (Method overridden : overriddenMethods(entry.getValue(), receiverClass)) {
        changed |=
            newOverriddenMethods
                .computeIfAbsent(overridden, k -> new HashSet<>())
                .add(receiverClass);
      }
    }
    if (!changed) {
      return this;
    }
    if (logOmit) {
      Log.logPrintf("omittingOverriddenMethods: %s%n", newOverriddenMethods);
    }
    return new OmitMethodsPredicate(
        omitPatterns, exemptibleOmitPatterns, exemptPatterns, newOverriddenMethods);
  }

  /**
   * Returns true if the operation is a constructor or method call that this predicate omits: some
   * omit pattern matches the {@link RawSignature} of the operation, or the operation is a call to a
   * method overridden by an omitted method (see {@link #omittingOverriddenMethods}).
   *
   * @param operation the operation for the method or constructor
   * @return true if this predicate omits the operation
   */
  public boolean shouldOmit(final TypedClassOperation operation) {
    return shouldOmit(operation, null);
  }

  /**
   * Returns true if the operation is a constructor or method call that this predicate omits, when
   * the run-time class of the receiver is {@code receiverClass}. This is like {@link
   * #shouldOmit(TypedClassOperation)}, but it does not omit a call to a method that is overridden
   * by an omitted method if, on a receiver of class {@code receiverClass}, the call does not
   * dispatch to an omitted method.
   *
   * @param operation the operation for the method or constructor
   * @param receiverClass the run-time class of the receiver, or null if it is unknown; ignored if
   *     the operation is not a call to an instance method
   * @return true if this predicate omits the operation on a receiver of class {@code receiverClass}
   */
  public boolean shouldOmit(TypedClassOperation operation, @Nullable Class<?> receiverClass) {
    if (logOmit) {
      Log.logPrintf("shouldOmit: testing %s [%s]%n", operation, operation.getClass());
    }

    if (!operation.isConstructorCall() && !operation.isMethodCall()) {
      return false;
    }

    if (isOverriddenByOmittedMethod(operation, receiverClass)) {
      if (logOmit) {
        Log.logPrintf("shouldOmit(%s): overridden by an omitted method%n", operation);
      }
      return true;
    }

    if (omitPatterns.isEmpty() && exemptibleOmitPatterns.isEmpty()) {
      return false;
    }

    String signature = operation.getRawSignature().toString();

    if (matchesAny(omitPatterns, signature, operation)) {
      return true;
    }
    return matchesAny(exemptibleOmitPatterns, signature, operation) && !isExempt(operation);
  }

  /**
   * Returns true if the operation calls a method that is overridden by a method that this predicate
   * omits (see {@link #omittingOverriddenMethods}). Does not check whether an omit pattern matches
   * the operation.
   *
   * @param operation an operation
   * @param receiverClass the run-time class of the receiver, or null if it is unknown
   * @return true if a call to the operation, on a receiver of class {@code receiverClass}, might
   *     dispatch to an omitted method that overrides the operation's method
   */
  /*package*/ boolean isOverriddenByOmittedMethod(
      TypedClassOperation operation, @Nullable Class<?> receiverClass) {
    if (overriddenMethods.isEmpty()) {
      return false;
    }
    AccessibleObject reflectionObject = operation.getOperation().getReflectionObject();
    if (!(reflectionObject instanceof Method)) {
      return false;
    }
    Set<Class<?>> dispatchingClasses = overriddenMethods.get(reflectionObject);
    if (dispatchingClasses == null) {
      return false;
    }
    if (receiverClass == null) {
      return true;
    }
    for (Class<?> dispatchingClass : dispatchingClasses) {
      if (dispatchingClass.isAssignableFrom(receiverClass)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if {@link #exemptibleOmitPatterns} does not omit the operation, because an {@link
   * #exemptPatterns} pattern matches its raw signature.
   *
   * @param operation the operation for a constructor or method
   * @return true if the operation is exempt from {@link #exemptibleOmitPatterns}
   */
  private boolean isExempt(TypedClassOperation operation) {
    if (exemptPatterns.isEmpty() || exemptibleOmitPatterns.isEmpty()) {
      return false;
    }
    String signature = operation.getRawSignature().toString();
    for (Pattern pattern : exemptPatterns) {
      if (pattern.matcher(signature).find()) {
        if (logOmit) {
          Log.logPrintf("isExempt(%s): matches %s%n", operation, pattern);
        }
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if some pattern in {@code patterns} matches {@code signature}.
   *
   * @param patterns the patterns
   * @param signature the raw signature of {@code operation}
   * @param operation the operation, used only for logging
   * @return true if some pattern in {@code patterns} matches {@code signature}
   */
  private static boolean matchesAny(
      List<Pattern> patterns, String signature, TypedClassOperation operation) {
    for (Pattern pattern : patterns) {
      boolean result = pattern.matcher(signature).find();
      if (logOmit) {
        Log.logPrintf(
            "shouldOmit(%s): \"%s\".matches(%s) => %s%n", operation, pattern, signature, result);
      }
      if (result) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the methods whose calls, on an instance of {@code receiverClass}, might dispatch to one
   * of the given methods: the methods that they override or implement, directly or transitively,
   * plus each of the given methods that {@code receiverClass} inherits rather than declares.
   *
   * <p>A method can override another method only transitively. For example, suppose that {@code
   * Base<T>} declares {@code m(T)}, that {@code Sub<U extends Number>} extends {@code Base<U>} and
   * declares {@code m(U)}, and that {@code RawSub} extends the raw type {@code Sub} and declares
   * {@code m(Number)}. As a member of {@code RawSub}, {@code Base.m} has parameter type {@code
   * Object}, so {@code RawSub.m} does not override it directly. However, {@code RawSub.m} overrides
   * {@code Sub.m}, which overrides {@code Base.m}. A call to {@code Base.m} on a {@code RawSub}
   * dispatches to the bridge method {@code Sub.m(Object)}, which calls {@code RawSub.m}.
   *
   * <p>In that example, if {@code RawSub} also implements an interface that declares {@code
   * m(Object)}, then {@code RawSub.m} implements the interface method only via {@code Base.m}, and
   * only {@code RawSub} relates {@code Base} to the interface. Therefore, this method examines each
   * overridden method both as a member of its declaring class and as a member of {@code
   * receiverClass}.
   *
   * @param methods methods of {@code receiverClass}, each declared in it or inherited by it
   * @param receiverClass a class
   * @return the methods whose calls, on an instance of {@code receiverClass}, might dispatch to one
   *     of {@code methods}
   */
  private static Set<Method> overriddenMethods(Collection<Method> methods, Class<?> receiverClass) {
    Set<Method> result = new HashSet<>();
    List<Method> worklist = new ArrayList<>(overriddenMethodsAsMembers(methods, receiverClass));
    while (!worklist.isEmpty()) {
      Method m = worklist.remove(worklist.size() - 1);
      if (result.add(m)) {
        Set<Method> singleton = Collections.singleton(m);
        worklist.addAll(overriddenMethodsAsMembers(singleton, m.getDeclaringClass()));
        worklist.addAll(overriddenMethodsAsMembers(singleton, receiverClass));
      }
    }
    return result;
  }

  /**
   * Returns the methods that the given methods override or implement as members of {@code
   * receiverClass}, plus each of the given methods that {@code receiverClass} inherits rather than
   * declares. Two methods are compared by their parameter types as seen from {@code receiverClass},
   * so the result can lack a method that is overridden only transitively; see {@link
   * #overriddenMethods}.
   *
   * @param methods methods of {@code receiverClass}, each declared in it or inherited by it
   * @param receiverClass a class
   * @return the methods that {@code methods} override as members of {@code receiverClass}, plus the
   *     elements of {@code methods} that {@code receiverClass} inherits
   */
  private static Set<Method> overriddenMethodsAsMembers(
      Collection<Method> methods, Class<?> receiverClass) {
    Set<Method> result = new HashSet<>();
    // The given methods that can override another method, indexed by name.
    Map<String, List<Method>> methodsByName = new HashMap<>();
    for (Method m : methods) {
      int mods = m.getModifiers();
      if (Modifier.isStatic(mods) || Modifier.isPrivate(mods)) {
        continue;
      }
      if (m.getDeclaringClass() != receiverClass) {
        // receiverClass inherits m, so the receiver of a call to m might be an instance of
        // receiverClass.
        result.add(m);
      }
      methodsByName.computeIfAbsent(m.getName(), k -> new ArrayList<>()).add(m);
    }
    if (methodsByName.isEmpty()) {
      return result;
    }

    // The type arguments are computed lazily, because computing them is relatively expensive and
    // most supertypes declare no method with the same name and arity as a given method.
    boolean typeArgumentsComputed = false;
    // Null if the type arguments cannot be determined.
    Map<Class<?>, Map<TypeVariable<?>, TypeArgument>> typeArguments = null;
    for (Class<?> supertype : strictSupertypes(receiverClass)) {
      for (Method candidate : declaredMethods(supertype)) {
        List<Method> sameNameMethods = methodsByName.get(candidate.getName());
        if (sameNameMethods == null) {
          continue;
        }
        int candidateMods = candidate.getModifiers();
        if (Modifier.isStatic(candidateMods) || Modifier.isPrivate(candidateMods)) {
          continue;
        }
        boolean isPackagePrivate =
            !Modifier.isPublic(candidateMods) && !Modifier.isProtected(candidateMods);
        for (Method m : sameNameMethods) {
          Class<?> declaringClass = m.getDeclaringClass();
          if (supertype == declaringClass) {
            // m itself, or a bridge method; neither is overridden by m.
            continue;
          }
          if (candidate.getParameterCount() != m.getParameterCount()) {
            continue;
          }
          if (isPackagePrivate
              && !Objects.equals(declaringClass.getPackage(), supertype.getPackage())) {
            continue;
          }
          if (!typeArgumentsComputed) {
            typeArguments = supertypeTypeArguments(receiverClass);
            typeArgumentsComputed = true;
          }
          if (hasParameterTypes(candidate, memberParameterTypes(m, typeArguments), typeArguments)
              && isSubsignature(m, candidate, receiverClass, typeArguments)) {
            result.add(candidate);
          }
        }
      }
    }
    return result;
  }

  /**
   * Returns a method whose generic signature gives the source-level types of {@code method}. A
   * visibility bridge has only erased types, so for a visibility bridge, the result is the method
   * that the bridge exposes. For example, if public class {@code Sub} extends non-public class
   * {@code Base<String>}, then the visibility bridge {@code Sub.put(Object)} exposes {@code
   * Base.put(T)}.
   *
   * @param method a method
   * @return the method that {@code method} exposes if {@code method} is a visibility bridge;
   *     otherwise, {@code method} itself
   */
  private static Method withGenericSignature(Method method) {
    Method exposedMethod = DefaultReflectionPredicate.getExposedMethod(method);
    return exposedMethod == null ? method : exposedMethod;
  }

  /**
   * Returns the erasures of the source-level parameter types of {@code method}, as seen from a
   * subclass. For example, if class {@code Sub} extends {@code Base<String>}, then from {@code
   * Sub}, the parameter types of {@code Base.put(T)} erase to {@code [String]}.
   *
   * <p>If generic signature information is unavailable (because a generic signature is malformed or
   * names a type that is not present), this method returns the parameter types that {@code method}
   * has at run time, such as {@code [Object]} for {@code Base.put(T)}.
   *
   * @param method a method declared in the subclass or in a supertype of it
   * @param typeArguments the type arguments of the subclass's supertypes, as returned by {@link
   *     #supertypeTypeArguments}; null if they could not be determined
   * @return the erased parameter types of {@code method}, as seen from the subclass
   */
  private static Class<?>[] memberParameterTypes(
      Method method, @Nullable Map<Class<?>, Map<TypeVariable<?>, TypeArgument>> typeArguments) {
    Class<?>[] runtimeParamTypes = method.getParameterTypes();
    if (typeArguments == null) {
      return runtimeParamTypes;
    }
    try {
      Method genericMethod = withGenericSignature(method);
      Type[] genericParamTypes = genericMethod.getGenericParameterTypes();
      if (genericParamTypes.length != runtimeParamTypes.length) {
        // The generic parameter types can omit synthetic parameters.
        return runtimeParamTypes;
      }
      @SuppressWarnings("nullness:assignment") // the class and each supertype is a map key
      @NonNull Map<TypeVariable<?>, TypeArgument> classTypeArguments =
          typeArguments.get(genericMethod.getDeclaringClass());
      Class<?>[] result = new Class<?>[genericParamTypes.length];
      for (int i = 0; i < result.length; i++) {
        result[i] = erasure(genericParamTypes[i], classTypeArguments);
      }
      return result;
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      return runtimeParamTypes;
    }
  }

  /**
   * Returns true if the parameter types of {@code candidate}, as seen from a subclass, erase to
   * {@code paramTypes}. For example, if class {@code Foo} implements {@code Comparable<Foo>}, then
   * from {@code Foo}, the parameter types of {@code Comparable.compareTo(T)} erase to {@code
   * [Foo]}.
   *
   * <p>If generic signature information is unavailable (because a generic signature is malformed or
   * names a type that cannot be loaded or that is nested in a class that cannot be loaded), this
   * method conservatively returns true if {@code candidate} might have the given parameter types:
   * that is, if each of its erased parameter types is a supertype of the corresponding element of
   * {@code paramTypes}.
   *
   * @param candidate a method declared in a supertype of the subclass
   * @param paramTypes parameter types
   * @param typeArguments the type arguments of the subclass's supertypes, as returned by {@link
   *     #supertypeTypeArguments}; null if they could not be determined
   * @return true if the parameter types of {@code candidate}, as seen from the subclass, erase (or
   *     might erase) to {@code paramTypes}
   */
  private static boolean hasParameterTypes(
      Method candidate,
      Class<?>[] paramTypes,
      @Nullable Map<Class<?>, Map<TypeVariable<?>, TypeArgument>> typeArguments) {
    if (typeArguments == null) {
      return mightHaveParameterTypes(candidate, paramTypes);
    }
    try {
      Method genericCandidate = withGenericSignature(candidate);
      Type[] candidateParamTypes = genericCandidate.getGenericParameterTypes();
      if (candidateParamTypes.length != paramTypes.length) {
        // The generic parameter types can omit synthetic parameters.
        return Arrays.equals(candidate.getParameterTypes(), paramTypes);
      }
      @SuppressWarnings("nullness:assignment") // the class and each supertype is a map key
      @NonNull Map<TypeVariable<?>, TypeArgument> classTypeArguments =
          typeArguments.get(genericCandidate.getDeclaringClass());
      for (int i = 0; i < paramTypes.length; i++) {
        // This can throw an exception, because reflection reads type variables' bounds lazily.
        if (!erasure(candidateParamTypes[i], classTypeArguments).equals(paramTypes[i])) {
          return false;
        }
      }
      return true;
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      return mightHaveParameterTypes(candidate, paramTypes);
    }
  }

  /**
   * Returns true if the signature of {@code method} is a subsignature of that of {@code candidate}
   * (JLS section 8.4.2), given that the methods have the same erased parameter types as members of
   * {@code receiverClass}. That is, the signature of {@code method} is the same as either the
   * signature of {@code candidate} or the erasure of the signature of {@code candidate}.
   *
   * <p>Here are two examples in which {@code method} does not override {@code candidate}:
   *
   * <ul>
   *   <li>If {@code Base<T>} declares {@code <U extends T> void m(U)}, then in a subclass of {@code
   *       Base<String>}, that method does not implement an interface method {@code void m(String)}.
   *   <li>If {@code Base<T>} declares {@code void m(T)}, then in a subclass of {@code
   *       Base<List<Integer>>}, that method does not implement an interface method {@code void
   *       m(List<String>)}.
   * </ul>
   *
   * <p>This method conservatively returns true if generic signature information is unavailable.
   *
   * @param method a method declared in {@code receiverClass} or in a supertype of it
   * @param candidate a method declared in a strict supertype of {@code receiverClass}
   * @param receiverClass a class
   * @param typeArguments the type arguments of the supertypes of {@code receiverClass}, as returned
   *     by {@link #supertypeTypeArguments}; null if they could not be determined
   * @return true if the signature of {@code method} is a subsignature of that of {@code candidate}
   */
  private static boolean isSubsignature(
      Method method,
      Method candidate,
      Class<?> receiverClass,
      @Nullable Map<Class<?>, Map<TypeVariable<?>, TypeArgument>> typeArguments) {
    if (typeArguments == null) {
      return true;
    }
    if (Arrays.equals(method.getParameterTypes(), candidate.getParameterTypes())) {
      // Run-time dispatch uses only erased types.
      return true;
    }
    try {
      Method genericMethod = withGenericSignature(method);
      Method genericCandidate = withGenericSignature(candidate);
      List<Set<String>> methodBounds =
          typeParameterBounds(genericMethod, receiverClass, typeArguments);
      List<String> methodParamTypes =
          parameterTypeDescriptions(genericMethod, receiverClass, typeArguments);
      if (methodBounds.equals(typeParameterBounds(genericCandidate, receiverClass, typeArguments))
          && methodParamTypes.equals(
              parameterTypeDescriptions(genericCandidate, receiverClass, typeArguments))) {
        return true;
      }
      // Compare to the erasure of the candidate's signature, which has no type parameters.
      return methodBounds.isEmpty()
          && methodParamTypes.equals(
              describeClasses(memberParameterTypes(candidate, typeArguments)));
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      return true;
    }
  }

  /**
   * Returns the bounds of each type parameter that {@code method} has as a member of {@code
   * receiverClass}. A method that {@code receiverClass} inherits from a raw type has no type
   * parameters, because its signature is erased.
   *
   * @param method a method declared in {@code receiverClass} or in a supertype of it
   * @param receiverClass a class
   * @param typeArguments the type arguments of the supertypes of {@code receiverClass}, as returned
   *     by {@link #supertypeTypeArguments}
   * @return for each type parameter of {@code method}, the descriptions of its bounds; see {@link
   *     #describe}
   */
  private static List<Set<String>> typeParameterBounds(
      Method method,
      Class<?> receiverClass,
      Map<Class<?>, Map<TypeVariable<?>, TypeArgument>> typeArguments) {
    List<Set<String>> result = new ArrayList<>();
    Class<?> declaringClass = method.getDeclaringClass();
    @SuppressWarnings("nullness:assignment") // the class and each supertype is a map key
    @NonNull Map<TypeVariable<?>, TypeArgument> classTypeArguments =
        typeArguments.get(declaringClass);
    if (isRawSupertype(declaringClass, receiverClass, classTypeArguments)) {
      return result;
    }
    for (TypeVariable<?> typeParameter : method.getTypeParameters()) {
      Set<String> bounds = new HashSet<>();
      for (Type bound : typeParameter.getBounds()) {
        bounds.add(describe(bound, classTypeArguments, method));
      }
      result.add(bounds);
    }
    return result;
  }

  /**
   * Returns descriptions of the parameter types that {@code method} has as a member of {@code
   * receiverClass}. The parameter types of a method that {@code receiverClass} inherits from a raw
   * type are erased.
   *
   * @param method a method declared in {@code receiverClass} or in a supertype of it
   * @param receiverClass a class
   * @param typeArguments the type arguments of the supertypes of {@code receiverClass}, as returned
   *     by {@link #supertypeTypeArguments}
   * @return the descriptions of the parameter types of {@code method}; see {@link #describe}
   */
  private static List<String> parameterTypeDescriptions(
      Method method,
      Class<?> receiverClass,
      Map<Class<?>, Map<TypeVariable<?>, TypeArgument>> typeArguments) {
    Class<?> declaringClass = method.getDeclaringClass();
    @SuppressWarnings("nullness:assignment") // the class and each supertype is a map key
    @NonNull Map<TypeVariable<?>, TypeArgument> classTypeArguments =
        typeArguments.get(declaringClass);
    if (isRawSupertype(declaringClass, receiverClass, classTypeArguments)) {
      return describeClasses(method.getParameterTypes());
    }
    List<String> result = new ArrayList<>();
    for (Type paramType : method.getGenericParameterTypes()) {
      result.add(describe(paramType, classTypeArguments, method));
    }
    return result;
  }

  /**
   * Returns descriptions of the given classes.
   *
   * @param classes classes
   * @return the descriptions of the classes; see {@link #describe}
   */
  private static List<String> describeClasses(Class<?>[] classes) {
    List<String> result = new ArrayList<>();
    for (Class<?> c : classes) {
      result.add(describe(c, Collections.emptyMap(), null));
    }
    return result;
  }

  /**
   * Returns true if {@code candidate} might have the given parameter types, after substitution of
   * type arguments for its class's type parameters: that is, if each erased parameter type of
   * {@code candidate} is a supertype of the corresponding element of {@code paramTypes}. Used when
   * generic signature information is unavailable.
   *
   * @param candidate a method declared in a supertype of the subclass
   * @param paramTypes parameter types
   * @return true if the erased parameter types of {@code candidate} are supertypes of {@code
   *     paramTypes}
   */
  private static boolean mightHaveParameterTypes(Method candidate, Class<?>[] paramTypes) {
    Class<?>[] candidateParamTypes = candidate.getParameterTypes();
    if (candidateParamTypes.length != paramTypes.length) {
      return false;
    }
    for (int i = 0; i < paramTypes.length; i++) {
      if (!candidateParamTypes[i].isAssignableFrom(paramTypes[i])) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns the type arguments that the given class supplies, directly or transitively, to the type
   * parameters of its strict supertypes. For example, if class {@code Foo} implements {@code
   * Comparable<Foo>}, the result maps {@code Comparable} to a map from its type parameter {@code
   * T} to {@code Foo}.
   *
   * <p>Each supertype has its own map, because a type parameter can have different meanings in
   * different supertypes. For example, if {@code Inner} is an inner class of {@code Outer<T>} and
   * extends {@code Outer<String>}, then {@code T} stands for {@code String} in the members that
   * {@code Inner} inherits from {@code Outer}, but not in the members that {@code Inner} declares.
   *
   * <p>A supertype that is used as a raw type has no type arguments, and its direct supertypes are
   * erased. For example, if {@code Sub<U extends Number>} extends {@code Base<U>}, then a class
   * that extends the raw type {@code Sub} inherits the members of the raw type {@code Base}.
   *
   * @param c a class
   * @return a map from {@code c} and each of its strict supertypes to the type arguments for the
   *     type parameters that are in scope in that class; a type parameter that has no type argument
   *     is not a key. Returns null if some generic signature is malformed or names a type that
   *     cannot be loaded, or if a class that encloses a supertype cannot be loaded.
   */
  private static @Nullable Map<Class<?>, Map<TypeVariable<?>, TypeArgument>> supertypeTypeArguments(
      Class<?> c) {
    Map<Class<?>, Map<TypeVariable<?>, TypeArgument>> result = new HashMap<>();
    result.put(c, Collections.emptyMap());
    List<Class<?>> worklist = new ArrayList<>();
    worklist.add(c);
    try {
      while (!worklist.isEmpty()) {
        Class<?> current = worklist.remove(worklist.size() - 1);
        @SuppressWarnings("nullness:assignment") // each worklist element is a map key
        @NonNull Map<TypeVariable<?>, TypeArgument> currentTypeArguments = result.get(current);
        List<Type> supertypes = new ArrayList<>();
        if (isRawSupertype(current, c, currentTypeArguments)) {
          // The supertypes of a raw type are erased.
          supertypes.addAll(directSupertypes(current));
        } else {
          Type genericSuperclass = current.getGenericSuperclass();
          if (genericSuperclass != null) {
            supertypes.add(genericSuperclass);
          }
          Collections.addAll(supertypes, current.getGenericInterfaces());
        }
        for (Type supertype : supertypes) {
          Class<?> supertypeClass = erasure(supertype, currentTypeArguments);
          Map<TypeVariable<?>, TypeArgument> supertypeArguments =
              typeArgumentsOf(supertype, currentTypeArguments);
          Map<TypeVariable<?>, TypeArgument> previous = result.get(supertypeClass);
          // A class can occur both as a raw type and as a parameterized type.  If so, use the
          // parameterized type.
          if (previous == null || (previous.isEmpty() && !supertypeArguments.isEmpty())) {
            result.put(supertypeClass, supertypeArguments);
            worklist.add(supertypeClass);
          }
        }
      }
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      // The type arguments cannot be determined; the caller compares parameter types
      // conservatively.
      return null;
    }
    return result;
  }

  /**
   * Returns true if {@code supertype} is a raw type as a supertype of {@code c}.
   *
   * @param supertype {@code c} or a strict supertype of it
   * @param c a class
   * @param supertypeArguments the type arguments that {@code c} supplies to {@code supertype}
   * @return true if {@code supertype} is a raw type as a supertype of {@code c}
   */
  private static boolean isRawSupertype(
      Class<?> supertype, Class<?> c, Map<TypeVariable<?>, TypeArgument> supertypeArguments) {
    return supertype != c && supertypeArguments.isEmpty() && isGeneric(supertype);
  }

  /**
   * Returns the type arguments of the given type and of the types that enclose it. For example, for
   * {@code Outer<String>.Inner<Integer>}, the result maps the type parameter of {@code Outer} to
   * {@code String} and the type parameter of {@code Inner} to {@code Integer}.
   *
   * @param t a class or a parameterized type
   * @param typeArguments a map from the type parameters that {@code t} mentions to their type
   *     arguments
   * @return a map from type parameters to their type arguments in {@code t}
   */
  private static Map<TypeVariable<?>, TypeArgument> typeArgumentsOf(
      Type t, Map<TypeVariable<?>, TypeArgument> typeArguments) {
    Map<TypeVariable<?>, TypeArgument> result = new HashMap<>();
    Type current = t;
    while (current instanceof ParameterizedType) {
      ParameterizedType parameterized = (ParameterizedType) current;
      TypeVariable<?>[] typeParameters =
          ((Class<?>) parameterized.getRawType()).getTypeParameters();
      Type[] actualTypeArguments = parameterized.getActualTypeArguments();
      for (int i = 0; i < typeParameters.length; i++) {
        result.put(
            typeParameters[i],
            new TypeArgument(
                erasure(actualTypeArguments[i], typeArguments),
                describe(actualTypeArguments[i], typeArguments, null)));
      }
      current = parameterized.getOwnerType();
    }
    return result;
  }

  /**
   * Returns true if the given class has type parameters or is an inner member class of a class for
   * which this method returns true. A use of such a class as a supertype is a raw type if
   * reflection represents it as a {@code Class} rather than as a {@code ParameterizedType}. For
   * example, if {@code Inner} is a non-static member class of {@code Outer<T>}, then {@code
   * Outer.Inner} is a raw type, even if {@code Inner} has no type parameters.
   *
   * <p>This method ignores the classes that enclose a local or anonymous class, because reflection
   * represents a use of a local class that has no type parameters as a {@code Class}, even though
   * the use is not a raw type.
   *
   * @param c a class
   * @return true if {@code c}, or a class of which it is transitively an inner member class, has
   *     type parameters
   */
  private static boolean isGeneric(Class<?> c) {
    Class<?> current = c;
    while (current.getTypeParameters().length == 0) {
      if (!current.isMemberClass() || Modifier.isStatic(current.getModifiers())) {
        return false;
      }
      @SuppressWarnings("nullness:assignment") // a member class has a declaring class
      @NonNull Class<?> declaringClass = current.getDeclaringClass();
      current = declaringClass;
    }
    return true;
  }

  /**
   * Returns the erasure of the given type, after replacing type parameters according to {@code
   * typeArguments}.
   *
   * @param t a type
   * @param typeArguments a map from type parameters to their type arguments
   * @return the erasure of {@code t}
   */
  private static Class<?> erasure(Type t, Map<TypeVariable<?>, TypeArgument> typeArguments) {
    if (t instanceof Class) {
      return (Class<?>) t;
    } else if (t instanceof ParameterizedType) {
      return (Class<?>) ((ParameterizedType) t).getRawType();
    } else if (t instanceof GenericArrayType) {
      Class<?> componentErasure =
          erasure(((GenericArrayType) t).getGenericComponentType(), typeArguments);
      return Array.newInstance(componentErasure, 0).getClass();
    } else if (t instanceof TypeVariable) {
      TypeArgument typeArgument = typeArguments.get(t);
      if (typeArgument != null) {
        return typeArgument.erasure;
      }
      return erasure(((TypeVariable<?>) t).getBounds()[0], typeArguments);
    } else if (t instanceof WildcardType) {
      return erasure(((WildcardType) t).getUpperBounds()[0], typeArguments);
    } else {
      throw new IllegalArgumentException("Unexpected type: " + t + " [" + t.getClass() + "]");
    }
  }

  /**
   * Returns a string that describes the given type, after replacing type parameters according to
   * {@code typeArguments}. Two types are the same if and only if their descriptions are equal.
   *
   * <p>A type parameter of {@code method} is described by its index, so that the descriptions of
   * types in the signatures of two generic methods are equal if the types differ only in the names
   * of the methods' type parameters. The bounds of a type parameter are not part of its
   * description.
   *
   * <p>A parameterized type is described by a short identifier rather than by its full text.
   * Otherwise, the length of a description could be exponential in the depth of a class hierarchy.
   * For example, if each class {@code Ci<T>} in a chain extends {@code Cj<Map<T, T>>}, then each
   * class doubles the length of the text of the type argument.
   *
   * @param t a type
   * @param typeArguments a map from type parameters to their type arguments
   * @param method the method whose signature contains {@code t}, or null if {@code t} is not in a
   *     method signature
   * @return a description of {@code t}
   */
  private static String describe(
      Type t, Map<TypeVariable<?>, TypeArgument> typeArguments, @Nullable Method method) {
    if (t instanceof Class) {
      Class<?> componentType = ((Class<?>) t).getComponentType();
      // Describe an array class in the same way as a GenericArrayType.
      return componentType == null
          ? ((Class<?>) t).getName()
          : describe(componentType, typeArguments, method) + "[]";
    } else if (t instanceof ParameterizedType) {
      ParameterizedType parameterized = (ParameterizedType) t;
      StringBuilder result = new StringBuilder();
      Type ownerType = parameterized.getOwnerType();
      if (ownerType instanceof ParameterizedType) {
        result.append(describe(ownerType, typeArguments, method)).append('.');
      }
      result.append(describe(parameterized.getRawType(), typeArguments, method));
      result.append('<');
      for (Type argument : parameterized.getActualTypeArguments()) {
        result.append(describe(argument, typeArguments, method)).append(',');
      }
      result.append('>');
      // "@" cannot appear in a Java identifier, so the result differs from every other description.
      return parameterizedTypeIds.computeIfAbsent(
          result.toString(), k -> "@" + numParameterizedTypeIds.getAndIncrement());
    } else if (t instanceof GenericArrayType) {
      Type componentType = ((GenericArrayType) t).getGenericComponentType();
      return describe(componentType, typeArguments, method) + "[]";
    } else if (t instanceof TypeVariable) {
      TypeVariable<?> typeVariable = (TypeVariable<?>) t;
      TypeArgument typeArgument = typeArguments.get(typeVariable);
      if (typeArgument != null) {
        return typeArgument.description;
      }
      if (method != null && method.equals(typeVariable.getGenericDeclaration())) {
        return "#" + Arrays.asList(method.getTypeParameters()).indexOf(typeVariable);
      }
      return typeVariable.getName() + " of " + typeVariable.getGenericDeclaration();
    } else if (t instanceof WildcardType) {
      StringBuilder result = new StringBuilder("?");
      for (Type bound : ((WildcardType) t).getUpperBounds()) {
        result.append(" extends ").append(describe(bound, typeArguments, method));
      }
      for (Type bound : ((WildcardType) t).getLowerBounds()) {
        result.append(" super ").append(describe(bound, typeArguments, method));
      }
      return result.toString();
    } else {
      throw new IllegalArgumentException("Unexpected type: " + t + " [" + t.getClass() + "]");
    }
  }

  /** A type argument, in which type parameters have been replaced by their own type arguments. */
  private static class TypeArgument {

    /** The erasure of the type argument. */
    final Class<?> erasure;

    /** The description of the type argument; see {@link #describe}. */
    final String description;

    /**
     * Creates a TypeArgument.
     *
     * @param erasure the erasure of the type argument
     * @param description the description of the type argument; see {@link #describe}
     */
    TypeArgument(Class<?> erasure, String description) {
      this.erasure = erasure;
      this.description = description;
    }
  }

  /**
   * Returns the methods that {@code c} declares. If reflection cannot list them all, because a
   * method mentions a class that cannot be loaded, returns only the public ones; if reflection
   * cannot list even those, returns no methods.
   *
   * @param c a class
   * @return the methods that {@code c} declares and that reflection can list
   */
  private static List<Method> declaredMethods(Class<?> c) {
    // Every method of c that Randoop might call is in the result of getDeclaredMethods, even if the
    // result contains only public methods. Randoop finds a method of c via either
    // c.getDeclaredMethods(), which fails in that case, or the getMethods() method of c or of a
    // subclass of c, which returns only public methods.
    try {
      return DefaultReflectionPredicate.getDeclaredMethods(c);
    } catch (LinkageError e) {
      // The getMethods() method of each subclass of c also fails, so Randoop calls no method of c.
      Log.logPrintf("Cannot list the public methods of %s: %s%n", c.getName(), e);
      return Collections.emptyList();
    }
  }

  /**
   * Returns all the superclasses and superinterfaces of the given class, transitively.
   *
   * @param c a class
   * @return the strict supertypes of {@code c}
   */
  private static Set<Class<?>> strictSupertypes(Class<?> c) {
    Set<Class<?>> result = new LinkedHashSet<>();
    List<Class<?>> worklist = new ArrayList<>();
    worklist.add(c);
    while (!worklist.isEmpty()) {
      for (Class<?> supertype : directSupertypes(worklist.remove(worklist.size() - 1))) {
        if (result.add(supertype)) {
          worklist.add(supertype);
        }
      }
    }
    return result;
  }

  /**
   * Returns the superclass, if any, and the direct superinterfaces of the given class.
   *
   * @param c a class
   * @return the direct supertypes of {@code c}
   */
  private static List<Class<?>> directSupertypes(Class<?> c) {
    List<Class<?>> result = new ArrayList<>();
    Class<?> superclass = c.getSuperclass();
    if (superclass != null) {
      result.add(superclass);
    }
    Collections.addAll(result, c.getInterfaces());
    return result;
  }

  @Override
  public String toString() {
    if (overriddenMethods.isEmpty()) {
      return "OmitMethodsPredicate: " + omitPatterns;
    }
    return "OmitMethodsPredicate: " + omitPatterns + ", overridden methods: " + overriddenMethods;
  }
}
