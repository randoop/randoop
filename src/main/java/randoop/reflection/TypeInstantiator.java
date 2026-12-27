package randoop.reflection;

import static org.plumelib.util.CollectionsPlume.iteratorToIterable;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.GenericSignatureFormatError;
import java.lang.reflect.MalformedParameterizedTypeException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.WildcardType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signedness.qual.Signed;
import org.plumelib.util.ClassDeterministic;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.CombinationIterator;
import org.plumelib.util.StringsPlume;
import randoop.main.GenInputsAbstract;
import randoop.operation.ConstructorCall;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.types.ArrayType;
import randoop.types.BoundsCheck;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.InstantiatedType;
import randoop.types.JavaTypes;
import randoop.types.NonParameterizedType;
import randoop.types.ParameterBound;
import randoop.types.ParameterizedType;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceBound;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeArgument;
import randoop.types.TypeTuple;
import randoop.types.TypeVariable;
import randoop.types.WildcardArgument;
import randoop.util.Log;
import randoop.util.Randomness;

/** Instantiates type parameters from a set of input types. */
public class TypeInstantiator {

  /** If true, log information about instantiation. */
  private static final boolean debug = false;

  /**
   * The maximum number of random choices of input types for an operation's parameterized parameter
   * types that {@link #selectOperationSubstitution(TypedClassOperation, TypedClassOperation,
   * Substitution)} tries before it gives up.
   */
  private static final int MAX_INSTANTIATION_ATTEMPTS = 10;

  /**
   * The maximum number of partial substitutions that {@link
   * #selectSubstitutionSatisfyingBounds(Map, Substitution, Predicate)} checks against the bounds of
   * type variables before it gives up.
   */
  private static final int MAX_CHECKED_SUBSTITUTIONS = 1000;

  /**
   * The maximum number of rounds in which {@link #addProvisionalBoundWitnesses(Map, Substitution,
   * Collection)} propagates candidate types along the bounds of type variables. Bounds that form a
   * cycle, as in {@code <A extends Comparable<B>, B extends Comparable<C>, C extends
   * Comparable<A>>}, can imply ever larger types, as when {@code Growing<X>} implements {@code
   * Comparable<Growing<Growing<X>>>}, so propagating until no candidate type is added might not
   * terminate.
   */
  private static final int MAX_PROVISIONAL_WITNESS_ROUNDS = 10;

  /**
   * The maximum number of candidate types that {@link #addProvisionalBoundWitnesses(Map,
   * Substitution, Collection)} adds. Limiting the rounds does not suffice: if a candidate type can
   * imply two or more new candidate types, as when {@code Grow<X>} implements both {@code
   * Left<Grow<List<X>>>} and {@code Right<Grow<Set<X>>>}, then the number of candidate types grows
   * exponentially in the number of rounds.
   */
  private static final int MAX_PROVISIONAL_WITNESSES = 200;

  /**
   * The maximum nesting depth of a candidate type that {@link #addProvisionalBoundWitnesses(Map,
   * Substitution, Collection)} adds or propagates from; see {@link #nestingDepthExceeds}. Each
   * round can add a layer to a candidate type, as when {@code Growing<X>} implements {@code
   * Comparable<Growing<Fan<X, X, X, X>>>}, and operations such as {@link ReferenceType#isGeneric()}
   * and {@code equals} visit every argument position of each layer, even if the type arguments are
   * the same object. So the cost of examining a deeply nested candidate type can be exponential in
   * its depth.
   */
  private static final int MAX_PROVISIONAL_WITNESS_DEPTH = 5;

  /**
   * The maximum number of candidate types for an ordered type parameter that {@link
   * #completeOrderedSubstitution} or {@link #selectSubstitutionForOrderedType} tries to complete to
   * a substitution for all the type parameters, before it gives up. Each attempt can search up to
   * {@link #MAX_CHECKED_SUBSTITUTIONS} substitutions, and a large pool of input types can have
   * hundreds of comparable candidates.
   */
  private static final int MAX_ORDERED_CANDIDATES = 20;

  // This field is side-effected by aliases held outside the class.
  /**
   * The input types: the types of the values that Randoop's sequence pool can produce, and their
   * supertypes. For example, if the pool can produce an {@code ArrayList<String>}, then {@code
   * List<String>} and {@code Object} are also input types. The set should be closed under
   * supertypes: if a type is in the set, then so are all of its supertypes.
   *
   * <p>{@link randoop.sequence.SequenceCollection} adds the supertypes of class and interface types
   * but not those of array types. So, if the pool can produce a {@code String[]} but no value of a
   * class type that implements {@code Cloneable}, then {@code Cloneable} is not an input type, and
   * this class does not choose it as a type argument.
   */
  private final Set<Type> inputTypes;

  /**
   * Creates a {@link TypeInstantiator} object using the given types to construct instantiating
   * substitutions.
   *
   * @param inputTypes the ground types for instantiations
   */
  public TypeInstantiator(Set<Type> inputTypes) {
    // No defensive copy:  the value changes with time, but this class doesn't change it.
    this.inputTypes = inputTypes;
  }

  /**
   * Instantiate the given operation by choosing type arguments for its type parameters.
   *
   * @param operation the generic operation to instantiate
   * @return an instantiated version of the operation, or null if none was found or if reflection
   *     cannot read one of its types
   */
  public @Nullable TypedClassOperation instantiate(TypedClassOperation operation) {
    return nullIfUnreadable(instantiateWithin(operation, Substitution.EMPTY));
  }

  /**
   * Returns {@code operation}, or null if reflection cannot read one of its types. An operation
   * whose types are readable can have an instantiation whose types are not. For example, if
   * reflection cannot read the declaration of {@code C}, then {@code class Sub extends Box<C>}
   * supplies the type argument {@code C} for {@code Box<T>}.
   *
   * @param operation an instantiated operation, or null
   * @return {@code operation}, or null if reflection cannot read one of its types
   * @see randoop.types.UnreadableTypes#findReadError
   */
  private static @Nullable TypedClassOperation nullIfUnreadable(
      @Nullable TypedClassOperation operation) {
    return operation == null || OperationExtractor.findReadError(operation) != null
        ? null
        : operation;
  }

  /**
   * Returns an instantiation of {@code operation}, which chooses type arguments for the type
   * parameters of {@code operation} such that {@code fixed}, extended by those choices, satisfies
   * the bounds of the type variables that it maps.
   *
   * <p>{@code fixed} has already been applied to {@code operation}, so {@code operation} does not
   * mention its type variables. But their bounds can mention type variables of {@code operation}.
   * For example, if {@code operation} was {@code <T extends Comparable<U>, U> Box<T> make(List<U>)}
   * and {@code fixed} maps {@code T} to {@code String}, then the type chosen for {@code U} must be
   * {@code String}. Likewise, if {@code operation} was {@code <X, Y extends X> Box<Y> make(X)} and
   * {@code fixed} maps {@code Y} to {@code String}, then the type chosen for {@code X} must be a
   * supertype of {@code String}.
   *
   * @param operation the generic operation to instantiate
   * @param fixed a substitution that was already applied to {@code operation}, whose type variables
   *     can have bounds that mention type variables of {@code operation}
   * @return an instantiated version of the operation, or null
   */
  private @Nullable TypedClassOperation instantiateWithin(
      TypedClassOperation operation, Substitution fixed) {
    assert operation.isGeneric() || operation.hasWildcardTypes()
        : "operation " + operation + " must be generic or have wildcards";

    ClassOrInterfaceType enclosingType =
        operation.isConstructorCall() ? operation.getDeclaringType().getEnclosingType() : null;
    if (enclosingType != null && enclosingType.isGeneric()) {
      // The outer instance of an inner class is an input to the constructor, so prefer an
      // instantiation of the outer class that the pool can supply.  Try them in random order,
      // because the bounds of the other type parameters might rule out some of them.  For example,
      // for `Outer<T>.Inner<U extends Comparable<T>>`, the pool might contain an Outer<Thread> but
      // no Comparable<Thread>.
      Map<ReferenceType, Substitution> outerMatches = matchingInputTypes(enclosingType);
      while (true) {
        Substitution outerSubstitution = selectSubstitution(enclosingType, outerMatches, fixed);
        if (outerSubstitution == null) {
          break;
        }
        TypedClassOperation result =
            instantiateWithinOuter(operation.substitute(outerSubstitution), outerSubstitution);
        if (result != null) {
          return result;
        }
        // Discard every input type that yields the outer type that failed.
        ClassOrInterfaceType failedOuterType = enclosingType.substitute(outerSubstitution);
        boolean removed =
            outerMatches
                .values()
                .removeIf(s -> enclosingType.substitute(s).equals(failedOuterType));
        if (!removed) {
          // Do not select the same outer type forever.
          break;
        }
      }
      // No outer type that the pool can supply works.  The code below chooses the type arguments of
      // the outer class, because the outer instance might have a raw type, or demand-driven input
      // creation might create the outer instance.
    }

    return instantiateWithinOuter(operation, fixed);
  }

  /**
   * Returns an instantiation of {@code operation}, as {@link #instantiateWithin} does, but without
   * preferring an outer type that the pool can supply if {@code operation} is the constructor of an
   * inner class.
   *
   * @param operation the operation to instantiate; it need not be generic
   * @param fixed a substitution that was already applied to {@code operation}, whose type variables
   *     can have bounds that mention type variables of {@code operation}
   * @return an instantiated version of the operation, or null
   */
  private @Nullable TypedClassOperation instantiateWithinOuter(
      TypedClassOperation operation, Substitution fixed) {
    // if declaring type of operation is generic, select instantiation
    ClassOrInterfaceType declaringType = operation.getDeclaringType();
    if (debug) {
      Log.logPrintf("instantiate(%s), isgeneric=%s%n", operation, declaringType.isGeneric());
    }

    if (declaringType.isGeneric()) {
      Substitution substitution;

      if (operation.isConstructorCall()) {
        // A constructor creates objects of its declaring type, so it may create a new
        // instantiation.
        int orderedIndex = orderedTypeParameterIndex(operation);
        if (orderedIndex != -1) {
          substitution = instantiateOrderedType(operation, orderedIndex);
        } else {
          substitution = instantiateClass(declaringType);
        }
      } else if (operation.isStatic()) {
        // A static method does not use the type parameters of its class, such as T in Box<T>, so
        // any instantiation of the class will do, even one that the pool cannot produce.
        substitution = instantiateClass(declaringType);
      } else { // otherwise, select from existing one
        // Extending `fixed` lets the selection reject a receiver type that violates the bounds of
        // the type variables that `fixed` maps, and try another.  For example, if `fixed` maps T to
        // String in `Box<U>.<T extends Comparable<U>> List<T> make()`, then the selection rejects
        // Box<Integer> and can choose Box<String>.
        substitution = selectSubstitution(declaringType, matchingInputTypes(declaringType), fixed);
      }
      if (debug) {
        Log.logPrintf("instantiate(%s), substitution=%s%n", operation, substitution);
      }

      if (substitution == null) { // return null if fail to find instantiation
        return null;
      }
      // The type parameters of the declaring type no longer occur in the operation once it is
      // substituted, but the bounds of type variables can mention them:  the bounds of the type
      // variables of `fixed`, and of the type variables of the operation, as in
      // `Box<C>.<T extends C> void take(T)`.  Extend `fixed` even if it is empty, so that those
      // bounds are checked against the chosen receiver type, and its type arguments are not chosen
      // again.
      if (!fixed.isConsistentWith(substitution)) {
        return null;
      }
      fixed = fixed.extend(substitution);
      // instantiate type parameters of declaring type
      operation = operation.substitute(substitution);
    }
    // type parameters of declaring type are instantiated

    // The operation before capture conversion.
    TypedClassOperation uncaptured = operation;
    // if necessary, do capture conversion first
    if (operation.hasWildcardTypes()) {
      Log.logPrintf(
          "Applying capture conversion to %s%n", StringsPlume.toStringAndClass(operation));
      operation = operation.applyCaptureConversion();
      Log.logPrintf(
          "Result of capture conversion = %s%n", StringsPlume.toStringAndClass(operation));
    }
    return instantiateOperationTypes(operation, uncaptured, fixed);
  }

  /**
   * Handles an exception that {@link #instantiate(TypedClassOperation)} threw. If {@code
   * --fail-on-generation-error} is set, throws a {@link RandoopInstantiationError}. Otherwise,
   * reports the operation and the exception's type and message on standard output, logs the
   * exception's stack trace, and returns normally so that the caller can skip the operation.
   *
   * @param operation an operation that {@link #instantiate(TypedClassOperation)} was instantiating
   * @param e the exception that {@link #instantiate(TypedClassOperation)} threw
   * @throws RandoopInstantiationError if {@code --fail-on-generation-error} is set
   */
  public static void handleInstantiationException(TypedOperation operation, Throwable e) {
    if (GenInputsAbstract.fail_on_generation_error) {
      AccessibleObject reflectionObject = operation.getOperation().getReflectionObject();
      String opName = reflectionObject != null ? reflectionObject.toString() : operation.toString();
      throw new RandoopInstantiationError(opName, e);
    }
    Log.logPrintf("Instantiation error for operation%n %s%n", operation);
    Log.logStackTrace(e);
    System.out.printf("Instantiation error for operation%n %s%n %s%n", operation, e);
  }

  /**
   * Instantiate the given operation so that its output type is assignable to the given type.
   *
   * <p>If {@code goalType} is parameterized, the output type of {@code operation} has the same
   * class, and a substitution makes the output type of {@code operation} equal to {@code goalType},
   * then the output type of the result is {@code goalType}. That includes a member class that is
   * parameterized only through its enclosing type, such as {@code Outer<String>.Inner}, for an
   * output type such as {@code Outer<X>.Inner}. For example, if {@code operation} is {@code static
   * <T extends Marker> Box<T> of(T)} and {@code goalType} is {@code Box<MarkerImpl>}, this method
   * returns {@code static Box<MarkerImpl> of(MarkerImpl)}.
   *
   * <p>Otherwise, the output type of the result is only assignable to {@code goalType}. For
   * example, no substitution maps a type variable to a wildcard, so if {@code operation} is {@code
   * static <T> List<T> copyOf(List<T>)} and {@code goalType} is {@code List<? extends Number>},
   * this method returns an instantiation whose output type is an input type such as {@code
   * List<Integer>}. Likewise, for an output type {@code Outer<X>.Inner} and the goal type {@code
   * Outer<? extends Number>.Inner}, an instantiation such as by {@code X := Integer} can make the
   * output type assignable.
   *
   * <p>This method chooses type arguments for the remaining type parameters, such as those that
   * occur only in the parameter types of {@code operation}, as {@link
   * #instantiate(TypedClassOperation)} does.
   *
   * <p>The receiver type of an instance method of a generic class is chosen from the input types.
   * Until it is chosen, the type parameters of the class are not fixed: for {@code Box<U>.<T
   * extends Comparable<U>> List<T> make()} and the goal type {@code List<String>}, this method can
   * choose the receiver type {@code Box<String>}, though {@code String} is not a {@code
   * Comparable<U>} for the type parameter {@code U} of {@code Box}.
   *
   * @param operation a generic operation
   * @param goalType a type
   * @return an instantiated version of {@code operation} whose output type is assignable to {@code
   *     goalType}, or null if none was found or if reflection cannot read one of its types
   */
  public @Nullable TypedClassOperation instantiate(TypedClassOperation operation, Type goalType) {
    return nullIfUnreadable(instantiateWithGoal(operation, goalType));
  }

  /**
   * Like {@link #instantiate(TypedClassOperation, Type)}, but reflection might be unable to read a
   * type of the result.
   *
   * @param operation a generic operation
   * @param goalType a type
   * @return an instantiated version of {@code operation} whose output type is assignable to {@code
   *     goalType}, or null if none was found
   */
  private @Nullable TypedClassOperation instantiateWithGoal(
      TypedClassOperation operation, Type goalType) {
    assert operation.isGeneric() || operation.hasWildcardTypes()
        : "operation " + operation + " must be generic or have wildcards";

    TypedClassOperation result = instantiateForGoal(operation, goalType);
    if (result != null) {
      return result;
    }
    ClassOrInterfaceType declaringType = operation.getDeclaringType();
    if (operation.isStatic() || operation.isConstructorCall() || !declaringType.isGeneric()) {
      return null;
    }
    // Matching the goal type treats the type parameters of the declaring class as fixed, because
    // they are not type parameters of the operation.  So choose the receiver type first, which
    // instantiates them, and then match the goal type again.  Try the receiver types in random
    // order.
    List<Substitution> classSubstitutions =
        new ArrayList<>(matchingInputTypes(declaringType).values());
    // The signatures, without the receiver type (see signatureWithoutReceiver), of the operations
    // for which instantiateForGoal failed.  Receiver types that leave the rest of the signature the
    // same, including the bounds of the type variables in it, as when it does not mention the type
    // parameters of the declaring class, would make instantiateForGoal search the same input types
    // for the same parameter types again, which is costly if there are many receiver types.  Such a
    // search makes random choices, but instantiateForGoal already makes several attempts, so this
    // does not search again.
    List<List<Type>> failedSignatures = new ArrayList<>();
    for (int i = 0; i < classSubstitutions.size(); i++) {
      // Move a random untried receiver type to index i, as a Fisher-Yates shuffle does.  Unlike
      // removing it from the list, this does not shift the rest of the list, and unlike shuffling
      // the whole list first, it makes no random choices after a receiver type succeeds.
      Collections.swap(
          classSubstitutions, i, i + Randomness.nextRandomInt(classSubstitutions.size() - i));
      Substitution classSubstitution = classSubstitutions.get(i);
      TypedClassOperation withReceiver = operation.substitute(classSubstitution);
      if (!withReceiver.isGeneric() && !withReceiver.hasWildcardTypes()) {
        // The receiver type instantiates every type variable of the operation, as Box<String> does
        // for Box<U>.values(), which returns List<U>.
        if (goalType.isAssignableFrom(withReceiver.getOutputType())) {
          return withReceiver;
        }
        continue;
      }
      List<Type> signature = signatureWithoutReceiver(withReceiver);
      boolean failedBefore = false;
      for (List<Type> failedSignature : failedSignatures) {
        if (TypeVariable.areIdenticalTypes(signature, failedSignature)) {
          failedBefore = true;
          break;
        }
      }
      if (failedBefore) {
        continue;
      }
      result = instantiateForGoal(withReceiver, goalType);
      if (result != null) {
        return result;
      }
      failedSignatures.add(signature);
    }
    return null;
  }

  /**
   * Returns the types in the signature of the given instance method other than its receiver type:
   * its other parameter types, followed by its output type.
   *
   * @param operation an instance method
   * @return the parameter types of {@code operation} other than the receiver type, followed by its
   *     output type
   */
  private static List<Type> signatureWithoutReceiver(TypedClassOperation operation) {
    TypeTuple operationInputTypes = operation.getInputTypes();
    List<Type> result = new ArrayList<>(operationInputTypes.size());
    for (int i = 1; i < operationInputTypes.size(); i++) {
      result.add(operationInputTypes.get(i));
    }
    result.add(operation.getOutputType());
    return result;
  }

  /**
   * Instantiate the given operation so that its output type is assignable to the given type, as
   * {@link #instantiate(TypedClassOperation, Type)} does, but treating the type parameters of the
   * declaring class of {@code operation} as fixed while matching the goal type.
   *
   * @param operation a generic operation
   * @param goalType a type
   * @return an instantiated version of {@code operation} whose output type is assignable to {@code
   *     goalType}, or null if none was found
   */
  private @Nullable TypedClassOperation instantiateForGoal(
      TypedClassOperation operation, Type goalType) {
    Type outputType = operation.getOutputType();
    // The instantiated operation, or null if none was found.
    TypedClassOperation result;
    // The output type matches the goal type if they are instantiations of the same generic class,
    // or are member classes of the same class whose type arguments come from their enclosing types,
    // such as Outer<E>.Inner and Outer<String>.Inner.
    if (goalType instanceof ClassOrInterfaceType
        && outputType instanceof ClassOrInterfaceType
        && ((ClassOrInterfaceType) goalType).isParameterized()
        && (outputType instanceof ParameterizedType
            || ((ClassOrInterfaceType) outputType).isMemberClass())
        && outputType.runtimeClassIs(goalType.getRuntimeClass())) {
      ClassOrInterfaceType goalClassType = (ClassOrInterfaceType) goalType;
      // The substitution that makes the output type of the operation equal to the goal type.  The
      // output type of a constructor is a generic class type, such as Box<T>.
      Substitution substitution =
          matchingSubstitution((ClassOrInterfaceType) outputType, goalClassType);
      if (substitution != null
          && (operation.isStatic() || operation.isConstructorCall())
          && goalType instanceof InstantiatedType
          && operation
              .getDeclaringType()
              .equals(((InstantiatedType) goalType).getGenericClassType())) {
        // A static method does not use the type parameters of its class, such as T in Box<T>.
        // Instantiate them as in the goal type, as for a constructor, so that the declaring type
        // is not generic.  Otherwise, instantiate(TypedClassOperation) would fail to instantiate
        // the declaring type.  An instance method needs a receiver, whose type is selected from
        // the input types:  for `Box<C>.<T> Box<T> map(T)` and the goal type Box<String>, the
        // receiver can be a Box<Integer>, so C need not be String.
        Substitution classSubstitution = ((InstantiatedType) goalType).getTypeSubstitution();
        // The substitutions can conflict, as when they map a type variable to copies of a type
        // variable with different bounds; then extend would throw an exception.
        substitution =
            classSubstitution == null || !substitution.isConsistentWith(classSubstitution)
                ? null
                : substitution.extend(classSubstitution);
      }
      if (substitution != null
          && operation.isStatic()
          && goalType instanceof NonParameterizedType) {
        // The goal type is a member class that declares no type parameters, of a parameterized
        // type, such as Outer<String>.Inner.  As above, a static method, such as
        // `static <X> Outer<X>.Inner make(X)` in Outer<T>, does not use the type parameters of its
        // class.  Instantiate them as in the enclosing type of the goal type whose class declares
        // the operation, so that no existing instantiation of the declaring type is needed.  That
        // enclosing type can be several levels out, as Outer<String> is for
        // Outer<String>.Middle.Inner, where Middle declares no type parameters.  An instance method
        // still needs a receiver, so its declaring type is selected as usual.
        for (ClassOrInterfaceType enclosingGoalType = goalClassType.getEnclosingType();
            enclosingGoalType != null;
            enclosingGoalType = enclosingGoalType.getEnclosingType()) {
          if (enclosingGoalType instanceof InstantiatedType
              && operation
                  .getDeclaringType()
                  .equals(((InstantiatedType) enclosingGoalType).getGenericClassType())) {
            Substitution classSubstitution =
                ((InstantiatedType) enclosingGoalType).getTypeSubstitution();
            if (classSubstitution != null && substitution.isConsistentWith(classSubstitution)) {
              substitution = substitution.extend(classSubstitution);
            }
            break;
          }
        }
      }
      if (substitution == null) {
        // The output type does not instantiate the goal type, but it can still be assignable to
        // it:  for <T> Outer<String>.Inner make(T) and the goal type Outer<?>.Inner, no
        // substitution makes Outer<String>.Inner equal to Outer<?>.Inner.  No substitution maps a
        // type variable to a wildcard, either, but an instantiation of the operation can still be
        // assignable to a goal type with a wildcard:  for <T> List<T> copyOf(List<T>) and the goal
        // type List<? extends Number>, List<T> is not assignable to the goal type, but
        // List<Integer> is.
        result =
            goalType.hasWildcard()
                ? instantiateForAssignableInputType(operation, goalClassType)
                : null;
        if (result == null && (goalType.isAssignableFrom(outputType) || goalType.hasWildcard())) {
          // instantiate(TypedClassOperation) chooses type arguments without regard to the goal
          // type.  The check below rejects an instantiation that is not assignable to the goal
          // type, such as List<String> copyOf(List<String>) for the goal type
          // List<? extends Number>.
          result = instantiate(operation);
        }
      } else {
        result = instantiateAfterSubstituting(operation, substitution);
      }
    } else if (goalType.isAssignableFrom(outputType)) {
      result = instantiate(operation);
    } else {
      return null;
    }
    if (result == null || !goalType.isAssignableFrom(result.getOutputType())) {
      return null;
    }
    return result;
  }

  /**
   * Returns the result of applying {@code substitution} to {@code operation} and then choosing type
   * arguments for the remaining type variables, as {@link #instantiate(TypedClassOperation)} does.
   *
   * @param operation an operation
   * @param substitution a substitution for some of the type variables of {@code operation}
   * @return an instantiated version of {@code operation} that is consistent with {@code
   *     substitution}, or null if {@code substitution} violates the bounds of a type variable or no
   *     instantiation was found
   */
  private @Nullable TypedClassOperation instantiateAfterSubstituting(
      TypedClassOperation operation, Substitution substitution) {
    // This check is partial when the bound of a type variable that the substitution maps
    // mentions a type variable that it does not map, such as U in `<T extends Comparable<U>,
    // U>`.  Instantiating the substituted operation checks such a bound again, once it chooses
    // U.
    if (!satisfiesBounds(substitution)) {
      return null;
    }
    TypedClassOperation substituted = operation.substitute(substitution);
    if (substituted.isGeneric() || substituted.hasWildcardTypes()) {
      return instantiateWithin(substituted, substitution);
    }
    // The signature is concrete, but a type variable can remain in the bounds of the type
    // variables that the substitution maps, such as U in
    // `<T extends Comparable<U>, S extends Comparable<U>, U> Map<T, S> make()`.  Choosing a
    // single type for each such type variable checks that the bounds are consistent with
    // one another.  The choice does not change the signature.
    return selectOperationSubstitution(substituted, substituted, substitution) != null
        ? substituted
        : null;
  }

  /**
   * Instantiate {@code operation} so that its parameter at index {@code parameterIndex} accepts an
   * argument of type {@code argumentType}.
   *
   * <p>For example, if {@code operation} is {@code Box<E>.clear()}, {@code parameterIndex} is 0
   * (the receiver), and {@code argumentType} is {@code Box<Object>} or a subtype of it, this method
   * returns {@code Box<Object>.clear()}. If {@code operation} is {@code static <T> void drain(Box<?
   * super T>)}, this method returns {@code static void drain(Box<Object>)}.
   *
   * <p>This method chooses type arguments for the type parameters that {@code argumentType} does
   * not determine, as {@link #instantiate(TypedClassOperation)} does.
   *
   * @param operation a generic operation
   * @param parameterIndex an index into the input types of {@code operation}; the receiver, if any,
   *     has index 0
   * @param argumentType the type of an argument
   * @return an instantiated version of {@code operation} whose parameter at index {@code
   *     parameterIndex} accepts {@code argumentType}, or null if none was found
   */
  public @Nullable TypedClassOperation instantiateForArgument(
      TypedClassOperation operation, int parameterIndex, ReferenceType argumentType) {
    if (argumentType.hasWildcard()) {
      TypedClassOperation result =
          instantiateForWildcardArgument(operation, parameterIndex, argumentType);
      if (result != null) {
        return result;
      }
    }
    // Capture conversion replaces each wildcard by a type variable, which the argument type then
    // determines.  Otherwise, instantiation would choose an arbitrary input type for the parameter
    // type, such as Box<String> for Box<?>.  Do not convert the other parameter types, because
    // instantiation also matches them, before capture conversion, against input types that have
    // wildcards.
    Type parameterType = operation.getInputTypes().get(parameterIndex).applyCaptureConversion();
    Substitution substitution =
        parameterType.isGeneric()
            ? argumentType.getInstantiatingSubstitution((ReferenceType) parameterType)
            : null;
    TypedClassOperation result;
    if (substitution == null) {
      // The argument type determines no type variable:  the parameter type is not generic, or no
      // substitution makes it a supertype of the argument type.  In the latter case, the parameter
      // can still accept the argument, as when the argument type is a raw type.
      result = instantiate(operation);
    } else {
      result =
          instantiateAfterSubstituting(
              withInputType(operation, parameterIndex, parameterType), substitution);
    }
    if (result == null
        || !result.getInputTypes().get(parameterIndex).isAssignableFrom(argumentType)) {
      return null;
    }
    return result;
  }

  /**
   * Returns an instantiation of {@code operation} whose parameter at index {@code parameterIndex}
   * accepts an argument whose type has a wildcard. A substitution maps a type variable to a capture
   * variable rather than to a wildcard, and a test cannot name a capture variable. So this method
   * instead uses a parameter type that has a wildcard. For example, if {@code operation} is {@code
   * Box<E>.clear()}, {@code parameterIndex} is 0 (the receiver), and {@code argumentType} is {@code
   * Box<?>}, this method returns {@code Box<?>.clear()}.
   *
   * <p>This method returns null if the parameter type mentions a type variable, unless the
   * parameter is a receiver and the rest of the signature does not mention the type parameters of
   * its class. For example, it returns null for {@code E Box<E>.get()} and {@code Box<?>}, because
   * a test cannot name the return type.
   *
   * @param operation a generic operation
   * @param parameterIndex an index into the input types of {@code operation}; the receiver, if any,
   *     has index 0
   * @param argumentType the type of an argument, which has a wildcard
   * @return an instantiated version of {@code operation} whose parameter at index {@code
   *     parameterIndex} accepts {@code argumentType}, or null if none was found
   */
  private @Nullable TypedClassOperation instantiateForWildcardArgument(
      TypedClassOperation operation, int parameterIndex, ReferenceType argumentType) {
    Type parameterType = operation.getInputTypes().get(parameterIndex);
    // Hide the parameter type, because instantiation would replace its wildcards.
    TypedClassOperation rest = withInputType(operation, parameterIndex, JavaTypes.OBJECT_TYPE);
    if (parameterType.isGeneric()) {
      boolean isReceiver =
          parameterIndex == 0 && !operation.isStatic() && !operation.isConstructorCall();
      if (!isReceiver
          || !(parameterType instanceof GenericClassType)
          || !(argumentType instanceof ClassOrInterfaceType)) {
        return null;
      }
      GenericClassType receiverClass = (GenericClassType) parameterType;
      InstantiatedType receiverType =
          ((ClassOrInterfaceType) argumentType).getMatchingSupertype(receiverClass);
      if (receiverType == null
          || receiverType.isGeneric()
          || !Collections.disjoint(rest.getTypeParameters(), receiverClass.getTypeParameters())) {
        return null;
      }
      parameterType = receiverType;
      rest = rest.getOperationForType(receiverType);
    }
    if (!parameterType.isAssignableFrom(argumentType)) {
      return null;
    }
    if (rest.isGeneric() || rest.hasWildcardTypes()) {
      rest = instantiate(rest);
      if (rest == null) {
        return null;
      }
    }
    return withInputType(rest, parameterIndex, parameterType);
  }

  /**
   * Returns a copy of {@code operation} in which the input type at index {@code index} is {@code
   * inputType}.
   *
   * @param operation an operation
   * @param index an index into the input types of {@code operation}
   * @param inputType the new input type
   * @return a copy of {@code operation} with one input type replaced
   */
  private static TypedClassOperation withInputType(
      TypedClassOperation operation, int index, Type inputType) {
    List<Type> inputTypes = new ArrayList<>(operation.getInputTypes().size());
    for (Type type : operation.getInputTypes()) {
      inputTypes.add(type);
    }
    inputTypes.set(index, inputType);
    return operation.withInputTypes(new TypeTuple(inputTypes));
  }

  /**
   * Returns an instantiation of {@code operation} whose output type is an input type that is
   * assignable to {@code goalType}. For example, for {@code <T> List<T> copyOf(List<T>)}, the goal
   * type {@code List<? extends Number>}, and the input types {@code List<Integer>} and {@code
   * List<String>}, returns {@code List<Integer> copyOf(List<Integer>)}. If several input types
   * qualify, this method tries them in random order.
   *
   * @param operation a generic operation whose output type has the class of {@code goalType}
   * @param goalType a type that has a wildcard
   * @return an instantiation of {@code operation} whose output type is an input type that is
   *     assignable to {@code goalType}, or null if there is none
   */
  private @Nullable TypedClassOperation instantiateForAssignableInputType(
      TypedClassOperation operation, ClassOrInterfaceType goalType) {
    ClassOrInterfaceType outputType = (ClassOrInterfaceType) operation.getOutputType();
    // Each input type that can be the output type of an instantiation of the operation and that is
    // assignable to the goal type.  None has a wildcard, so instantiate(operation, goal) below does
    // not call this method again.
    List<ClassOrInterfaceType> goals = new ArrayList<>();
    for (Type inputType : inputTypes) {
      if (inputType instanceof ClassOrInterfaceType
          && !inputType.hasWildcard()
          && !inputType.isGeneric()
          && inputType.runtimeClassIs(goalType.getRuntimeClass())
          && goalType.isAssignableFrom(inputType)
          && matchingSubstitution(outputType, (ClassOrInterfaceType) inputType) != null) {
        goals.add((ClassOrInterfaceType) inputType);
      }
    }
    while (!goals.isEmpty()) {
      ClassOrInterfaceType goal = goals.remove(Randomness.nextRandomInt(goals.size()));
      TypedClassOperation result = instantiate(operation, goal);
      if (result != null) {
        return result;
      }
    }
    return null;
  }

  /**
   * Returns the substitution that, applied to {@code pattern}, yields {@code instance}. For
   * example, for {@code Box<T>} and {@code Box<MarkerImpl>}, returns the substitution that maps
   * {@code T} to {@code MarkerImpl}, and for {@code Outer<E>.Inner} and {@code
   * Outer<String>.Inner}, returns the substitution that maps {@code E} to {@code String}.
   *
   * @param pattern a class or interface type that can contain type variables, such as {@code
   *     Box<T>}
   * @param instance a type of the same class as {@code pattern}, such as {@code Box<MarkerImpl>}
   * @return the substitution {@code s} such that {@code pattern.substitute(s)} equals {@code
   *     instance}, or null if there is no such substitution
   */
  private static @Nullable Substitution matchingSubstitution(
      ClassOrInterfaceType pattern, ClassOrInterfaceType instance) {
    Substitution substitution;
    if (!pattern.isGeneric()) {
      substitution = Substitution.EMPTY;
    } else if (pattern instanceof GenericClassType) {
      // A generic class type, such as Box<T> or Outer<T>.Holder<U>.  The substitution binds the
      // type parameters of the enclosing classes, such as T, as well.
      if (!(instance instanceof InstantiatedType)) {
        return null;
      }
      substitution = ((InstantiatedType) instance).getTypeSubstitution();
    } else if (instance.isInstantiationOf(pattern)) {
      substitution = instance.getInstantiatingSubstitution(pattern);
    } else {
      return null;
    }
    if (substitution == null || !pattern.substitute(substitution).equals(instance)) {
      return null;
    }
    return substitution;
  }

  /**
   * Returns the type parameters of {@code c}, followed by those of its enclosing class if {@code c}
   * is an inner class (a member class that is not static), and so on outward. For example, for
   * {@code Outer<T>.Inner<E>}, returns [E, T]. The ordered type parameter of a class (see {@link
   * #orderedTypeParameterIndex(Class)}) is one of these.
   *
   * @param c a class
   * @return the type parameters of {@code c} and of the classes that enclose its instances
   */
  private static List<java.lang.reflect.TypeVariable<?>> typeParametersInclusive(Class<?> c) {
    List<java.lang.reflect.TypeVariable<?>> result =
        new ArrayList<>(Arrays.asList(c.getTypeParameters()));
    Class<?> enclosing = c.getDeclaringClass();
    if (enclosing != null && !Modifier.isStatic(c.getModifiers())) {
      result.addAll(typeParametersInclusive(enclosing));
    }
    return result;
  }

  /**
   * Returns the type arguments of {@code type}, followed by those of its owner type if its class is
   * an inner class, and so on outward; they correspond to the {@link #typeParametersInclusive} of
   * its class. For example, for {@code Outer<String>.Inner<Integer>}, returns [Integer, String].
   * The result is shorter than the {@code typeParametersInclusive} of its class if an owner type is
   * not parameterized, as when it is raw.
   *
   * @param type a parameterized type
   * @return the type arguments of {@code type} and of its owner types
   */
  private static List<java.lang.reflect.Type> typeArgumentsInclusive(
      java.lang.reflect.ParameterizedType type) {
    List<java.lang.reflect.Type> result =
        new ArrayList<>(Arrays.asList(type.getActualTypeArguments()));
    Class<?> c = (Class<?>) type.getRawType();
    java.lang.reflect.Type owner = type.getOwnerType();
    if (!Modifier.isStatic(c.getModifiers())
        && owner instanceof java.lang.reflect.ParameterizedType) {
      result.addAll(typeArgumentsInclusive((java.lang.reflect.ParameterizedType) owner));
    }
    return result;
  }

  /**
   * Returns the type arguments of {@code type}, followed by those of its enclosing type if it is a
   * member class, and so on outward; they correspond to the {@link #typeParametersInclusive} of its
   * class. For example, for {@code Outer<String>.Inner<Integer>}, returns [Integer, String].
   *
   * @param type a class or interface type
   * @return the type arguments of {@code type} and of its enclosing types
   */
  private static List<TypeArgument> typeArgumentsInclusive(ClassOrInterfaceType type) {
    List<TypeArgument> result = new ArrayList<>(type.getTypeArguments());
    ClassOrInterfaceType enclosing = type.getEnclosingType();
    if (enclosing != null) {
      result.addAll(typeArgumentsInclusive(enclosing));
    }
    return result;
  }

  /** Memoizes {@link #orderedTypeParameterIndex(Class)}. */
  private static final Map<Class<?>, Integer> orderedTypeParameterIndexCache = new HashMap<>();

  /**
   * Returns the index of the type parameter whose values instances of the given class keep in
   * order, or -1 if there is none. In order of precedence, such a type parameter is:
   *
   * <ul>
   *   <li>one that a generic superclass orders, as in {@code class MySet<E> extends TreeSet<E>};
   *   <li>one that a method {@code comparator()}, possibly inherited, compares (see {@link
   *       #comparatorMethodTypeParameterIndex}), as in a class that implements {@code
   *       SortedSet<E>}; or
   *   <li>one for which a constructor's only formal parameter is a comparator (see {@link
   *       #comparatorTypeParameterIndex}).
   * </ul>
   *
   * Examples are the {@code E} in {@code TreeSet<E>} and the {@code K} in {@code TreeMap<K,V>}.
   *
   * <p>The ordered type parameter can belong to an enclosing class, as the {@code T} in {@code
   * Outer<T>.Inner extends TreeSet<T>} does. The result is an index into {@link
   * #typeParametersInclusive}.
   *
   * @param c a class
   * @return the index in {@code typeParametersInclusive(c)} of the ordered type parameter of {@code
   *     c}, or -1
   */
  private static int orderedTypeParameterIndex(Class<?> c) {
    return memoizedIndex(
        orderedTypeParameterIndexCache, c, TypeInstantiator::computeOrderedTypeParameterIndex);
  }

  /**
   * Returns the value of {@code compute} for {@code key}, which {@code cache} memoizes. If
   * reflection fails while {@code compute} runs, as when the signature of a method of a superclass
   * of {@code key} names a class that is not on the classpath, then this returns and memoizes -1:
   * the ordering of a class that cannot be reflected on is unknown, so the class is instantiated as
   * any other generic class is.
   *
   * @param <K> the type of the key, such as {@code Class<?>}
   * @param cache a map that memoizes {@code compute}
   * @param key the argument to {@code compute}
   * @param compute a function that returns the index of a type parameter, or -1
   * @return the value of {@code compute} for {@code key}, or -1 if reflection fails
   */
  private static <K extends @Signed Object> int memoizedIndex(
      Map<K, Integer> cache, K key, ToIntFunction<K> compute) {
    // Not computeIfAbsent, because the computation can be recursive and modify the map.
    Integer result = cache.get(key);
    if (result == null) {
      try {
        result = compute.applyAsInt(key);
      } catch (LinkageError | TypeNotPresentException | MalformedParameterizedTypeException e) {
        Log.logPrintf("Cannot reflect on %s to find an ordered type parameter: %s%n", key, e);
        result = -1;
      }
      cache.put(key, result);
    }
    return result;
  }

  /**
   * Returns the result of {@link #orderedTypeParameterIndex(Class)}, without memoization.
   *
   * @param c a class
   * @return the index of the ordered type parameter of {@code c}, or -1
   */
  private static int computeOrderedTypeParameterIndex(Class<?> c) {
    int inheritedIndex = inheritedOrderedTypeParameterIndex(c);
    if (inheritedIndex != -1) {
      return inheritedIndex;
    }
    List<java.lang.reflect.TypeVariable<?>> classTypeParameters = typeParametersInclusive(c);
    // ClassDeterministic, so that the result does not depend on the order in which reflection
    // returns the constructors, if several take comparators for different type parameters.
    for (Constructor<?> constructor : ClassDeterministic.getDeclaredConstructors(c)) {
      int index = constructorComparedTypeParameterIndex(constructor, classTypeParameters);
      if (index != -1) {
        return index;
      }
    }
    return -1;
  }

  /** Memoizes {@link #orderedTypeParameterIndex(TypedClassOperation)}, for each constructor. */
  private static final Map<Constructor<?>, Integer> constructorOrderedTypeParameterIndexCache =
      new HashMap<>();

  /**
   * Returns the index of the type parameter whose values the objects that the given constructor
   * creates keep in order, or -1 if there is none. This is {@link
   * #orderedTypeParameterIndex(Class)} for the declaring class of the constructor, except that if
   * neither a superclass nor a method {@code comparator()} determines the ordered type parameter,
   * then a comparator that is the constructor's only formal parameter does. Overloaded constructors
   * can take comparators for different type parameters, as in a class {@code PairStore<K,V>} with
   * constructors {@code PairStore(Comparator<K>)} and {@code PairStore(ValueOrder<V>)}.
   *
   * @param constructor a constructor of a generic class
   * @return the index in {@link #typeParametersInclusive} of the ordered type parameter of the
   *     declaring class of {@code constructor}, or -1
   */
  private static int orderedTypeParameterIndex(TypedClassOperation constructor) {
    Class<?> c = constructor.getDeclaringType().getRuntimeClass();
    if (!(constructor.getOperation() instanceof ConstructorCall)) {
      return orderedTypeParameterIndex(c);
    }
    return memoizedIndex(
        constructorOrderedTypeParameterIndexCache,
        ((ConstructorCall) constructor.getOperation()).getConstructor(),
        reflectionConstructor -> computeOrderedTypeParameterIndex(reflectionConstructor, c));
  }

  /**
   * Returns the result of {@link #orderedTypeParameterIndex(TypedClassOperation)}, without
   * memoization.
   *
   * @param constructor a constructor of a generic class
   * @param c the declaring class of {@code constructor}
   * @return the index in {@link #typeParametersInclusive} of the ordered type parameter of {@code
   *     c} for the objects that {@code constructor} creates, or -1
   */
  private static int computeOrderedTypeParameterIndex(Constructor<?> constructor, Class<?> c) {
    int inheritedIndex = inheritedOrderedTypeParameterIndex(c);
    if (inheritedIndex != -1) {
      return inheritedIndex;
    }
    int index = constructorComparedTypeParameterIndex(constructor, typeParametersInclusive(c));
    if (index != -1) {
      return index;
    }
    return orderedTypeParameterIndex(c);
  }

  /**
   * If the given constructor's only formal parameter is a comparator for one of the given type
   * parameters (see {@link #comparedTypeParameterIndex}), returns the index of that type parameter.
   * Otherwise, returns -1.
   *
   * @param constructor a constructor
   * @param classTypeParameters the type parameters of the declaring class of {@code constructor}
   * @return the index in {@code classTypeParameters} of the type that the only formal parameter of
   *     {@code constructor} compares, or -1
   */
  private static int constructorComparedTypeParameterIndex(
      Constructor<?> constructor, List<java.lang.reflect.TypeVariable<?>> classTypeParameters) {
    java.lang.reflect.Type[] formals;
    try {
      formals = constructor.getGenericParameterTypes();
    } catch (TypeNotPresentException
        | MalformedParameterizedTypeException
        | GenericSignatureFormatError e) {
      // The generic signature names a type that is not present, or is malformed.  Such a
      // constructor, which might be a private overload, does not determine the ordered type
      // parameter, and it must not prevent the instantiation of the other constructors.
      return -1;
    }
    if (formals.length != 1) {
      return -1;
    }
    return comparedTypeParameterIndex(formals[0], classTypeParameters);
  }

  /** Memoizes {@link #inheritedOrderedTypeParameterIndex}. */
  private static final Map<Class<?>, Integer> inheritedOrderedTypeParameterIndexCache =
      new HashMap<>();

  /**
   * Returns the index of the type parameter of the given class that a generic superclass or a
   * method {@code comparator()} orders, or -1 if there is none. These are the first two cases of
   * {@link #orderedTypeParameterIndex(Class)}, which apply to every constructor of the class.
   *
   * @param c a class
   * @return the index in {@link #typeParametersInclusive} of the type parameter of {@code c} that a
   *     superclass or a method {@code comparator()} orders, or -1
   */
  private static int inheritedOrderedTypeParameterIndex(Class<?> c) {
    return memoizedIndex(
        inheritedOrderedTypeParameterIndexCache,
        c,
        TypeInstantiator::computeInheritedOrderedTypeParameterIndex);
  }

  /**
   * Returns the result of {@link #inheritedOrderedTypeParameterIndex}, without memoization.
   *
   * @param c a class
   * @return the index of the type parameter of {@code c} that a superclass or a method {@code
   *     comparator()} orders, or -1
   */
  private static int computeInheritedOrderedTypeParameterIndex(Class<?> c) {
    List<java.lang.reflect.TypeVariable<?>> classTypeParameters = typeParametersInclusive(c);
    if (classTypeParameters.isEmpty()) {
      return -1;
    }
    // A subclass of an ordered class, such as `class MySet<E> extends TreeSet<E>`, is also ordered,
    // even if it has no comparator constructor.  Check the superclass first:  a constructor that
    // takes a comparator for a different type parameter, as in `class Mixed<K,V> extends
    // TreeSet<K>` with a constructor `Mixed(Comparator<V>)`, does not change which type parameter
    // the superclass orders.
    java.lang.reflect.Type superclass = c.getGenericSuperclass();
    if (superclass instanceof java.lang.reflect.ParameterizedType) {
      java.lang.reflect.ParameterizedType superType =
          (java.lang.reflect.ParameterizedType) superclass;
      int superIndex = orderedTypeParameterIndex((Class<?>) superType.getRawType());
      List<java.lang.reflect.Type> superTypeArguments = typeArgumentsInclusive(superType);
      if (superIndex != -1 && superIndex < superTypeArguments.size()) {
        int index = classTypeParameters.indexOf(superTypeArguments.get(superIndex));
        if (index != -1) {
          return index;
        }
      }
    }
    // A method comparator(), possibly inherited, states which type parameter the class orders, as
    // in a class that implements SortedSet<E>.  It takes precedence over a constructor that takes
    // a comparator for some other type parameter, as in `class Labels<E,L> implements
    // SortedSet<E>` with a constructor `Labels(Comparator<L>)`.
    return comparatorMethodTypeParameterIndex(c);
  }

  /**
   * If the given type is a comparator interface (see {@link #comparatorTypeParameterIndex}) whose
   * compared type argument is {@code T} or {@code ? super T}, where {@code T} is one of the given
   * type parameters, returns the index of {@code T}. Otherwise, returns -1.
   *
   * @param type a type, such as {@code Comparator<? super T>} or {@code TaggedOrder<String,T>}
   * @param typeParameters the type parameters of a class
   * @return the index in {@code typeParameters} of the type that {@code type} compares, or -1
   */
  private static int comparedTypeParameterIndex(
      java.lang.reflect.Type type, List<java.lang.reflect.TypeVariable<?>> typeParameters) {
    if (!(type instanceof java.lang.reflect.ParameterizedType)) {
      return -1;
    }
    java.lang.reflect.ParameterizedType ptype = (java.lang.reflect.ParameterizedType) type;
    int comparedIndex = comparatorTypeParameterIndex((Class<?>) ptype.getRawType());
    if (comparedIndex == -1) {
      return -1;
    }
    java.lang.reflect.Type typeArg = ptype.getActualTypeArguments()[comparedIndex];
    if (typeArg instanceof WildcardType) {
      java.lang.reflect.Type[] lowerBounds = ((WildcardType) typeArg).getLowerBounds();
      if (lowerBounds.length == 1) {
        typeArg = lowerBounds[0];
      }
    }
    return typeParameters.indexOf(typeArg);
  }

  /**
   * If the given class is a comparator interface, returns the index of the type parameter that it
   * compares; otherwise returns -1. A comparator interface is a generic interface with an abstract
   * method {@code int compare(T, T)}, where {@code T} is one of its type parameters. Examples are
   * {@code java.util.Comparator} and copies of it, which compare their only type parameter (index
   * 0), and {@code interface TaggedOrder<L,T> extends Comparator<T>}, which compares {@code T}
   * (index 1). The type variable can have a bound, as in {@code interface NumberOrder<T extends
   * Number>}, whose {@code compare} method erases to {@code compare(Number, Number)}.
   *
   * <p>A subinterface of {@code java.util.Comparator} that passes one of its type parameters as the
   * type argument of {@code Comparator} is a comparator interface even if it implements {@code
   * compare} as a default method.
   *
   * @param c a class
   * @return the index of the type parameter of {@code c} that it compares, or -1 if {@code c} is
   *     not a comparator interface
   */
  private static int comparatorTypeParameterIndex(Class<?> c) {
    return memoizedIndex(
        comparatorTypeParameterIndexCache,
        c,
        TypeInstantiator::computeComparatorTypeParameterIndex);
  }

  /** Memoizes {@link #comparatorTypeParameterIndex}. */
  private static final Map<Class<?>, Integer> comparatorTypeParameterIndexCache = new HashMap<>();

  /**
   * Returns the result of {@link #comparatorTypeParameterIndex}, without memoization.
   *
   * @param c a class
   * @return the index of the type parameter of {@code c} that it compares, or -1
   */
  private static int computeComparatorTypeParameterIndex(Class<?> c) {
    if (!c.isInterface() || c.getTypeParameters().length == 0) {
      return -1;
    }
    if (Comparator.class.isAssignableFrom(c)) {
      // In `interface StringOrder<T> extends Comparator<String>`, compare's formal parameters are
      // String, not T, so the result is -1.
      return typeParameterIndexInSubtype(c, Comparator.class, 0);
    }
    // ClassDeterministic, so that the result does not depend on the order in which reflection
    // returns the methods, if several are named compare.
    for (Method m : ClassDeterministic.getMethods(c)) {
      if (!m.getName().equals("compare")
          || m.getReturnType() != int.class
          || !Modifier.isAbstract(m.getModifiers())) {
        continue;
      }
      java.lang.reflect.Type[] formals = m.getGenericParameterTypes();
      if (formals.length != 2) {
        continue;
      }
      // Each formal parameter type can be a type variable of a superinterface that declares
      // compare, possibly a different one for each, as in `interface SameOrder<T> extends
      // BaseOrder<T,T>` where `BaseOrder<A,B>` declares `int compare(A, B)`.  Both must
      // correspond to the same type parameter of `c`:  in `interface StringOrder<T> extends
      // StringBaseOrder<String>`, compare's formal parameters are String, not T.
      Class<?> declaringClass = m.getDeclaringClass();
      int index = typeParameterIndexInSubtype(c, declaringClass, formals[0]);
      if (index != -1 && index == typeParameterIndexInSubtype(c, declaringClass, formals[1])) {
        return index;
      }
    }
    return -1;
  }

  /**
   * If the given type is a type parameter of {@code supertype}, returns the index of the type
   * parameter of {@code subtype} that is passed for it through the generic supertypes of {@code
   * subtype}, as {@link #typeParameterIndexInSubtype(Class, Class, int)} does. Otherwise, returns
   * -1.
   *
   * @param subtype a class
   * @param supertype a generic class or interface that {@code subtype} is a subtype of
   * @param type a type that occurs in the declaration of {@code supertype}
   * @return the index of the type parameter of {@code subtype} that corresponds to {@code type}, or
   *     -1
   */
  private static int typeParameterIndexInSubtype(
      Class<?> subtype, Class<?> supertype, java.lang.reflect.Type type) {
    int supertypeIndex = typeParametersInclusive(supertype).indexOf(type);
    if (supertypeIndex == -1) {
      return -1;
    }
    return typeParameterIndexInSubtype(subtype, supertype, supertypeIndex);
  }

  /**
   * If values of the given type carry their own ordering, returns the index of the type parameter
   * that they order; otherwise returns -1. A type carries its own ordering if it is generic and has
   * a method {@code comparator()} that returns a comparator interface. Examples are {@code
   * SortedSet<E>}, which orders {@code E} (index 0), and {@code SortedMap<K,V>}, which orders
   * {@code K} (index 0).
   *
   * <p>Unlike {@link #orderedTypeParameterIndex(Class)}, this does not use the constructors of the
   * class: a constructor that takes a comparator need not retain it, so it does not show that
   * values of the type carry an ordering.
   *
   * @param type a type
   * @return the index of the type parameter that {@code type}'s {@code comparator()} method
   *     compares, or -1
   */
  private static int sortedTypeParameterIndex(Type type) {
    if (!type.isParameterized()) {
      return -1;
    }
    Class<?> c = type.getRuntimeClass();
    int index = comparatorMethodTypeParameterIndex(c);
    // A type parameter of an enclosing class is not a type argument of `type` itself.
    return index < c.getTypeParameters().length ? index : -1;
  }

  /**
   * If the given class has a method {@code comparator()} that returns a comparator interface for
   * one of its type parameters, returns the index of that type parameter; otherwise returns -1. The
   * method can be inherited, as {@code NavigableSet<E>} inherits it from {@code SortedSet<E>}; the
   * type parameter is found through the supertypes, even if the class declares its type parameters
   * in a different order than the class that declares the method.
   *
   * <p>If the most specific {@code comparator()} method does not return a comparator interface,
   * then a {@code comparator()} method that it overrides might. For example, a class that
   * implements {@code SortedSet<E>} can override {@code comparator()} with a return type that is a
   * class that implements {@code Comparator<E>}; then the {@code SortedSet<E>} contract determines
   * the type parameter.
   *
   * @param c a class
   * @return the index in {@link #typeParametersInclusive} of the type parameter of {@code c} that
   *     its {@code comparator()} method compares, or -1
   */
  private static int comparatorMethodTypeParameterIndex(Class<?> c) {
    return memoizedIndex(
        comparatorMethodTypeParameterIndexCache,
        c,
        TypeInstantiator::computeComparatorMethodTypeParameterIndex);
  }

  /** Memoizes {@link #comparatorMethodTypeParameterIndex(Class)}. */
  private static final Map<Class<?>, Integer> comparatorMethodTypeParameterIndexCache =
      new HashMap<>();

  /**
   * Returns the result of {@link #comparatorMethodTypeParameterIndex(Class)}, without memoization.
   *
   * @param c a class
   * @return the index of the type parameter of {@code c} that its {@code comparator()} method
   *     compares, or -1
   */
  private static int computeComparatorMethodTypeParameterIndex(Class<?> c) {
    if (typeParametersInclusive(c).isEmpty()) {
      return -1;
    }
    Method comparator;
    try {
      comparator = c.getMethod("comparator");
    } catch (NoSuchMethodException e) {
      return -1;
    }
    int index = comparatorMethodTypeParameterIndex(c, comparator);
    if (index != -1) {
      return index;
    }
    // The most specific comparator() method can have a covariant return type that is not a
    // comparator interface.  Try the comparator() methods of the supertypes, such as SortedSet.
    Deque<Class<?>> worklist = new ArrayDeque<>();
    Set<Class<?>> visited = new HashSet<>();
    worklist.add(c);
    while (!worklist.isEmpty()) {
      Class<?> current = worklist.remove();
      if (!visited.add(current)) {
        continue;
      }
      if (current != c) {
        Method declared;
        try {
          declared = current.getDeclaredMethod("comparator");
        } catch (NoSuchMethodException e) {
          declared = null;
        }
        if (declared != null && Modifier.isPublic(declared.getModifiers())) {
          index = comparatorMethodTypeParameterIndex(c, declared);
          if (index != -1) {
            return index;
          }
        }
      }
      if (current.getSuperclass() != null) {
        worklist.add(current.getSuperclass());
      }
      worklist.addAll(Arrays.asList(current.getInterfaces()));
    }
    return -1;
  }

  /**
   * If the given {@code comparator()} method, of {@code c} or of a supertype, returns a comparator
   * interface for one of the type parameters of {@code c}, returns the index of that type
   * parameter; otherwise returns -1.
   *
   * @param c a class
   * @param comparator a method {@code comparator()} of {@code c} or of one of its supertypes
   * @return the index of the type parameter of {@code c} that {@code comparator} compares, or -1
   */
  private static int comparatorMethodTypeParameterIndex(Class<?> c, Method comparator) {
    if (comparatorTypeParameterIndex(comparator.getReturnType()) == -1) {
      return -1;
    }
    // The comparator() method can be inherited, as NavigableSet inherits it from SortedSet.  Then
    // its return type refers to a type parameter of the declaring class, which must be related to a
    // type parameter of `c`.
    Class<?> declaringClass = comparator.getDeclaringClass();
    int declaringIndex =
        comparedTypeParameterIndex(
            comparator.getGenericReturnType(), typeParametersInclusive(declaringClass));
    if (declaringIndex == -1) {
      return -1;
    }
    return typeParameterIndexInSubtype(c, declaringClass, declaringIndex);
  }

  /**
   * Returns the index of the type parameter of {@code subtype} that is passed, through the generic
   * supertypes of {@code subtype}, as the type argument at index {@code supertypeIndex} of {@code
   * supertype}. For example, for {@code NavigableSet<E>} and {@code SortedSet<E>}, index 0 maps to
   * index 0. Returns -1 if there is no such type parameter, as when the supertype is instantiated
   * with a type that is not a type parameter of {@code subtype}.
   *
   * <p>Each index is an index into {@link #typeParametersInclusive}, so a type parameter can belong
   * to an enclosing class: for {@code Outer<T>.View implements SortedSet<T>} and {@code
   * SortedSet<E>}, index 0 maps to index 0, which is {@code T}.
   *
   * @param subtype a class
   * @param supertype a generic class or interface that {@code subtype} is a subtype of
   * @param supertypeIndex the index of a type parameter of {@code supertype}
   * @return the index of the type parameter of {@code subtype} that corresponds to the given type
   *     parameter of {@code supertype}, or -1
   */
  private static int typeParameterIndexInSubtype(
      Class<?> subtype, Class<?> supertype, int supertypeIndex) {
    if (subtype.equals(supertype)) {
      return supertypeIndex;
    }
    List<java.lang.reflect.Type> directSupertypes =
        new ArrayList<>(Arrays.asList(subtype.getGenericInterfaces()));
    java.lang.reflect.Type superclass = subtype.getGenericSuperclass();
    if (superclass != null) {
      directSupertypes.add(superclass);
    }
    List<java.lang.reflect.TypeVariable<?>> subtypeParameters = typeParametersInclusive(subtype);
    for (java.lang.reflect.Type directSupertype : directSupertypes) {
      if (!(directSupertype instanceof java.lang.reflect.ParameterizedType)) {
        continue;
      }
      java.lang.reflect.ParameterizedType parameterized =
          (java.lang.reflect.ParameterizedType) directSupertype;
      Class<?> raw = (Class<?>) parameterized.getRawType();
      if (!supertype.isAssignableFrom(raw)) {
        continue;
      }
      int rawIndex = typeParameterIndexInSubtype(raw, supertype, supertypeIndex);
      List<java.lang.reflect.Type> rawTypeArguments = typeArgumentsInclusive(parameterized);
      if (rawIndex != -1 && rawIndex < rawTypeArguments.size()) {
        int index = subtypeParameters.indexOf(rawTypeArguments.get(rawIndex));
        if (index != -1) {
          return index;
        }
      }
    }
    return -1;
  }

  /**
   * Returns a substitution that instantiates the declaring type of the given constructor, for a
   * class that keeps the values of one of its type parameters, {@code T}, in order. Such a class
   * orders {@code T} either explicitly with a comparator, or by requiring that {@code T implements
   * Comparable<T>}.
   *
   * <p>Half the time, this first tries to reuse an input type that instantiates the declaring type
   * and whose type argument for {@code T} has an ordering (see {@link #selectOrderableInputType}).
   *
   * <p>If no type {@code T} is comparable or has an ordering argument, then this instantiates the
   * declaring type as for any other generic class. Such an instantiation can still be useful: the
   * constructor might receive a comparator that is null or that some later input supplies, and
   * methods such as {@code size()} do not compare values.
   *
   * @param operation a constructor to be instantiated
   * @param orderedIndex the index of the ordered type parameter {@code T}; see {@link
   *     #orderedTypeParameterIndex(TypedClassOperation)}
   * @return the substitution to instantiate the declaring type of the constructor, or null if none
   *     is found
   */
  private @Nullable Substitution instantiateOrderedType(
      TypedClassOperation operation, int orderedIndex) {
    assert operation.isConstructorCall() : "only call with constructors: " + operation;

    ClassOrInterfaceType declaringType = operation.getDeclaringType();
    // The type parameters that remain to be instantiated.  For a member class of a generic class,
    // they include those of the enclosing classes.
    List<TypeVariable> typeParameters = declaringType.getTypeParameters();
    // orderedIndex indexes the type arguments of the class, followed by those of its enclosing
    // types.  The ordered type argument might already be instantiated, if the constructor was
    // partially instantiated; then there is no ordered type parameter to choose.
    List<TypeArgument> typeArguments = typeArgumentsInclusive(declaringType);
    if (orderedIndex >= typeArguments.size()) {
      return instantiateClass(declaringType);
    }
    TypeArgument orderedArgument = typeArguments.get(orderedIndex);
    if (!(orderedArgument instanceof ReferenceArgument
        && ((ReferenceArgument) orderedArgument).getReferenceType() instanceof TypeVariable)) {
      return instantiateClass(declaringType);
    }
    TypeVariable orderedParameter =
        (TypeVariable) ((ReferenceArgument) orderedArgument).getReferenceType();

    // If this constructor has an argument that orders T, such as a Comparator<T> or a
    // SortedSet<T>, then orderingFormal is the formal parameter type of that argument, and
    // orderingIndex is the index of its type argument that corresponds to T.  An argument that
    // orders some other type, such as a Comparator<V> for another type parameter V, is not an
    // ordering argument.
    ParameterizedType orderingFormal = null;
    int orderingIndex = -1;
    for (Type inputType : operation.getInputTypes()) {
      if (!(inputType instanceof ParameterizedType)) {
        continue;
      }
      int index = comparatorTypeParameterIndex(inputType.getRuntimeClass());
      if (index == -1) {
        index = sortedTypeParameterIndex(inputType);
      }
      if (index != -1
          && comparesTypeVariable(
              ((ParameterizedType) inputType).getTypeArguments().get(index), orderedParameter)) {
        orderingFormal = (ParameterizedType) inputType;
        orderingIndex = index;
        break;
      }
    }

    TypeTuple formals = operation.getInputTypes();

    // Half the time, reuse an input type that instantiates the declaring type, as instantiateClass
    // does, so that the new object can be passed wherever that input type is needed.
    if (Randomness.weightedCoinFlip(0.5)) {
      Substitution reused =
          selectOrderableInputType(
              declaringType, orderedParameter, orderingFormal != null, formals);
      if (reused != null) {
        return reused;
      }
    }

    // By default, choose a type T that is Comparable<T>.  If there is an ordering argument, then
    // half the time, choose a type T that has such a value.  (Not always, because the argument
    // might be null or might use the natural ordering of T, as Collections.reverseOrder() does.)
    // If the first choice fails, try the other.
    boolean useOrderingType = orderingFormal != null && Randomness.weightedCoinFlip(0.5);
    Substitution substitution =
        completeOrderedSubstitution(
            useOrderingType,
            orderingFormal,
            orderingIndex,
            orderedParameter,
            typeParameters,
            formals);
    if (orderingFormal != null) {
      if (substitution == null) {
        substitution =
            completeOrderedSubstitution(
                !useOrderingType,
                orderingFormal,
                orderingIndex,
                orderedParameter,
                typeParameters,
                formals);
      } else if (!useOrderingType && !canSupply(orderingFormal.substitute(substitution))) {
        // No input type can be passed for the ordering argument of the natural choice, such as a
        // Comparator<String> when T is String.  Prefer a choice whose ordering argument can be
        // supplied, if there is one.
        Substitution orderingSubstitution =
            completeOrderedSubstitution(
                true, orderingFormal, orderingIndex, orderedParameter, typeParameters, formals);
        if (orderingSubstitution != null) {
          substitution = orderingSubstitution;
        }
      }
    }
    if (substitution == null) {
      substitution = instantiateClass(declaringType);
    }
    return substitution;
  }

  /**
   * Returns a substitution that instantiates {@code declaringType} to a randomly chosen input type
   * whose type argument for {@code orderedParameter} has an ordering, or null if there is none.
   * That type argument has an ordering if it is comparable (see {@link #isComparable}), or if the
   * constructor has a formal parameter that orders it. Furthermore, some input type must be
   * passable for each formal parameter type of the constructor (see {@link #canSupplyAll}).
   *
   * <p>For example, for the constructor {@code TreeMap()}, the result can instantiate {@code
   * TreeMap<K,V>} to an input type {@code TreeMap<String,Thread>} but not to an input type {@code
   * TreeMap<Thread,String>}, because {@code Thread} is not comparable.
   *
   * @param declaringType the declaring type of a constructor
   * @param orderedParameter the ordered type parameter of {@code declaringType}
   * @param hasOrderingFormal true if the constructor has a formal parameter that orders {@code
   *     orderedParameter}, such as {@code Comparator<? super K>}
   * @param formals the formal parameter types of the constructor
   * @return a substitution that instantiates {@code declaringType} to an input type whose ordered
   *     type argument has an ordering, or null
   */
  private @Nullable Substitution selectOrderableInputType(
      ClassOrInterfaceType declaringType,
      TypeVariable orderedParameter,
      boolean hasOrderingFormal,
      TypeTuple formals) {
    Map<ReferenceType, Substitution> matches = matchingInputTypes(declaringType);
    matches
        .values()
        .removeIf(
            substitution -> {
              ReferenceType orderedType = substitution.get(orderedParameter);
              return orderedType == null
                  || !(hasOrderingFormal || isComparable(orderedType))
                  || !canSupplyAll(formals, substitution);
            });
    return selectSubstitution(declaringType, matches, Substitution.EMPTY);
  }

  /**
   * Returns true if some input type can be passed for a formal parameter of the given type. Returns
   * true if the type is generic, because a later instantiation chooses its type arguments.
   *
   * @param formal a formal parameter type
   * @return true if some input type is assignable to {@code formal}, or {@code formal} is generic
   */
  private boolean canSupply(Type formal) {
    if (formal.isGeneric()) {
      return true;
    }
    for (Type inputType : inputTypes) {
      if (formal.isAssignableFrom(inputType)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if some input type can be passed for each of the given formal parameter types that
   * mentions a type variable, after the given substitution is applied to it (see {@link
   * #canSupply}). A formal parameter type that mentions no type variable is the same for every
   * substitution, so it does not distinguish one substitution from another, and this ignores it.
   *
   * @param formals the formal parameter types of a constructor
   * @param substitution a substitution for the type parameters of the declaring class
   * @return true if each formal parameter type in {@code formals} that mentions a type variable can
   *     be supplied, once {@code substitution} is applied to it
   */
  private boolean canSupplyAll(TypeTuple formals, Substitution substitution) {
    for (Type formal : formals) {
      if (formal.isGeneric() && !canSupply(formal.substitute(substitution))) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns a substitution for the given type parameters of a class that keeps the values of one of
   * them, {@code T}, in order, or null if none is found. The substitution satisfies the bounds of
   * the type parameters. This is a helper for {@link #instantiateOrderedType}.
   *
   * <p>This prefers a substitution for which some input type can be passed for each formal
   * parameter type of the constructor (see {@link #canSupplyAll}). For example, if {@code Child}
   * extends {@code Parent}, which implements {@code Comparable<Parent>}, and the only collection
   * among the input types is a {@code Collection<Parent>}, then for {@code TreeSet(Collection<?
   * extends E>)} this prefers {@code E=Parent} to {@code E=Child}.
   *
   * <p>This tries at most {@link #MAX_ORDERED_CANDIDATES} choices of {@code T}, chosen randomly.
   *
   * @param useOrderingType true if this chooses {@code T} from an input type that instantiates
   *     {@code orderingFormal}; false if it chooses a type {@code T} that is comparable
   * @param orderingFormal a formal parameter type of the constructor that orders {@code T}, such as
   *     {@code Comparator<? super T>}; non-null if {@code useOrderingType} is true
   * @param orderingIndex the index of the type argument of {@code orderingFormal} that it orders
   * @param orderedParameter the ordered type parameter {@code T}
   * @param typeParameters all the type parameters to instantiate, including {@code T}
   * @param formals the formal parameter types of the constructor
   * @return a substitution for {@code typeParameters}, or null if none is found
   */
  private @Nullable Substitution completeOrderedSubstitution(
      boolean useOrderingType,
      @Nullable ParameterizedType orderingFormal,
      int orderingIndex,
      TypeVariable orderedParameter,
      List<TypeVariable> typeParameters,
      TypeTuple formals) {
    if (useOrderingType) {
      if (orderingFormal == null) {
        throw new IllegalArgumentException("useOrderingType requires an ordering formal");
      }
      return selectSubstitutionForOrderedType(
          orderingFormal, orderingIndex, orderedParameter, typeParameters, formals);
    }
    // Try the comparable candidates in a random order until one yields a substitution whose
    // formals can be supplied, or MAX_ORDERED_CANDIDATES have been tried.  A candidate might not
    // be completable, as for `<K extends V, V extends Number>` and K=String.
    // The first completed substitution, which is the result if no completed substitution's
    // formals can be supplied.  The caller might then prefer an ordering choice.
    Substitution firstCompleted = null;
    List<ReferenceType> untried = comparableCandidates(orderedParameter);
    for (int tries = 0; tries < MAX_ORDERED_CANDIDATES && !untried.isEmpty(); tries++) {
      ReferenceType candidate = untried.remove(Randomness.nextRandomInt(untried.size()));
      Substitution completed =
          completeSubstitution(new Substitution(orderedParameter, candidate), typeParameters);
      if (completed == null) {
        continue;
      }
      if (canSupplyAll(formals, completed)) {
        return completed;
      }
      if (firstCompleted == null) {
        firstCompleted = completed;
      }
    }
    return firstCompleted;
  }

  /**
   * Returns an extension of {@code substitution} to {@code typeParameters} that satisfies the
   * bounds of all of them, or null if none is found. This is a helper for {@link
   * #completeOrderedSubstitution}.
   *
   * <p>The choice of the other type parameters takes into account the bounds that relate them to
   * the type parameters that {@code substitution} already instantiates. For example, for {@code <K
   * extends V, V extends Number>} and {@code K=AtomicInteger}, this chooses only a supertype of
   * {@code AtomicInteger} for {@code V}.
   *
   * @param substitution a substitution for some of {@code typeParameters}
   * @param typeParameters all the type parameters to instantiate
   * @return an extension of {@code substitution} to {@code typeParameters} that satisfies the
   *     bounds, or null if none is found
   */
  private @Nullable Substitution completeSubstitution(
      Substitution substitution, List<TypeVariable> typeParameters) {
    return completeSubstitution(substitution, typeParameters, s -> true);
  }

  /**
   * Returns an extension of {@code substitution} to {@code typeParameters} that satisfies the
   * bounds of all of them and {@code accept}, or null if none is found. This is like {@link
   * #completeSubstitution(Substitution, List)}, but if one completion fails {@code accept}, this
   * tries other completions.
   *
   * @param substitution a substitution for some of {@code typeParameters}
   * @param typeParameters all the type parameters to instantiate
   * @param accept a test that the completed substitution must pass
   * @return an extension of {@code substitution} to {@code typeParameters} that satisfies the
   *     bounds and {@code accept}, or null if none is found
   */
  private @Nullable Substitution completeSubstitution(
      Substitution substitution,
      List<TypeVariable> typeParameters,
      Predicate<Substitution> accept) {
    // The choice for the ordered type parameter ignored any bound that mentions another type
    // parameter, as in `<K extends V, V>`, so check all the bounds of a completed substitution.
    Predicate<Substitution> acceptCompleted = s -> satisfiesBounds(s) && accept.test(s);
    List<TypeVariable> otherParameters = new ArrayList<>(typeParameters);
    otherParameters.removeAll(substitution.keySet());
    if (otherParameters.isEmpty()) {
      return acceptCompleted.test(substitution) ? substitution : null;
    }
    // A generated test names the type whose type parameters these are, such as the declaring type
    // of a constructor, so it names the type of each of them.
    Map<TypeVariable, List<ReferenceType>> candidatesByVariable =
        consistentCandidatesByVariable(otherParameters, substitution, typeParameters);
    if (candidatesByVariable == null) {
      return null;
    }
    return selectSubstitutionSatisfyingBounds(candidatesByVariable, substitution, acceptCompleted);
  }

  /**
   * Returns true if the given type argument, which is the type argument that a comparator or sorted
   * collection orders, is the given type variable or a wildcard whose lower bound is it, {@code ?
   * super T}. A wildcard whose bound merely contains the type variable, such as {@code ? super
   * List<T>}, does not order values of {@code T}. Nor does a wildcard whose upper bound is the type
   * variable, {@code ? extends T}: such a comparator compares values of some unknown subtype of
   * {@code T}, not arbitrary values of {@code T}.
   *
   * @param argument a type argument
   * @param variable a type variable
   * @return true if {@code argument} is {@code variable} or a wildcard whose lower bound is {@code
   *     variable}
   */
  private static boolean comparesTypeVariable(TypeArgument argument, TypeVariable variable) {
    if (argument instanceof ReferenceArgument) {
      return ((ReferenceArgument) argument).getReferenceType().equals(variable);
    }
    if (!(argument instanceof WildcardArgument)) {
      return false;
    }
    WildcardArgument wildcard = (WildcardArgument) argument;
    if (wildcard.hasUpperBound()) {
      return false;
    }
    ParameterBound bound = wildcard.getTypeBound();
    return bound instanceof ReferenceBound
        && ((ReferenceBound) bound).getBoundType().equals(variable);
  }

  /**
   * Returns a substitution for an ordered type parameter, from a randomly chosen input type that
   * instantiates the generic class of a formal parameter type that orders it. The substitution also
   * binds each other class type parameter that is a type argument of the formal parameter type, so
   * that the chosen input type can be passed for it. For example, for a constructor {@code
   * Copy(SortedMap<K,V> map)} and an input type {@code SortedMap<Thread,String>}, the substitution
   * maps {@code K} to {@code Thread} and {@code V} to {@code String}.
   *
   * <p>An input type can be a subtype of the generic class of the formal parameter type, such as a
   * {@code Reversed<V,K>} that implements {@code SortedMap<K,V>}. This method reads the type
   * arguments of such an input type from its supertype of that generic class.
   *
   * <p>This method completes the result to all of {@code classTypeParameters} (see {@link
   * #completeSubstitution}). The chosen input type must be assignable to the formal parameter type
   * that the completed substitution yields, unless that type still contains type variables, such as
   * those of the constructor, which are chosen later. If an input type yields no such substitution,
   * or yields one for which no input type can be passed for some formal parameter type of the
   * constructor (see {@link #canSupplyAll}), this tries other choices, up to {@link
   * #MAX_ORDERED_CANDIDATES} choices of the ordered type in all. This method tries the first of the
   * {@link #orderedTypeChoices} of each input type before any other choice, and it does not count a
   * choice that yields the same substitution for the same input type as an earlier choice.
   *
   * <p>For example, for a constructor {@code TaggedOrderSet(TaggedOrder<String,E>)}, an input type
   * {@code TaggedOrder<Integer,Thread>} yields {@code E=Thread}. But that input type cannot be
   * passed for {@code TaggedOrder<String,Thread>}, so unless another input type can be, this tries
   * the other input types, such as {@code TaggedOrder<String,BitSet>}.
   *
   * @param formal a formal parameter type that orders one of its type arguments, such as {@code
   *     Comparator<? super T>}, {@code SortedSet<T>}, or {@code SortedMap<T,V>}
   * @param searchIndex the index of the type argument of {@code formal} that it orders
   * @param typeParameter the type parameter to create an instantiation for
   * @param classTypeParameters the type parameters of the class, all of which the result binds
   * @param formals the formal parameter types of the constructor, which include {@code formal}
   * @return a substitution for {@code classTypeParameters}, or null if none is found
   */
  private @Nullable Substitution selectSubstitutionForOrderedType(
      ParameterizedType formal,
      int searchIndex,
      TypeVariable typeParameter,
      List<TypeVariable> classTypeParameters,
      TypeTuple formals) {
    // Try the choices of the input types in a random order until one yields a substitution, or
    // until
    // MAX_ORDERED_CANDIDATES ordered types have been completed without success.
    Set<ReferenceType> inputCandidates =
        new LinkedHashSet<>(matchingInputTypes(formal.getGenericClassType()).keySet());
    // matchingInputTypes omits an input type that has a wildcard type argument, such as
    // Comparator<? super Thread> or SortedMap<Thread,?>, because the generic class has no
    // instantiating substitution for it.  Such an input type can still supply the ordered type, and
    // can be passed for a formal parameter type such as Comparator<? super T> or SortedMap<T,?>.
    for (Type inputType : inputTypes) {
      if (inputType instanceof ClassOrInterfaceType
          && ((ClassOrInterfaceType) inputType).hasWildcardArgument()
          && formal.getRuntimeClass().isAssignableFrom(inputType.getRuntimeClass())) {
        inputCandidates.add((ReferenceType) inputType);
      }
    }
    // Each input type's first choice, which is its own ordered type argument, comes before every
    // other choice.  Otherwise one input type whose ordered type argument has many subtypes, such
    // as
    // a Comparator<Object> for a Comparator<? super T>, could use up all the tries before any other
    // input type is tried.
    List<OrderedChoice> firstChoices = new ArrayList<>();
    List<OrderedChoice> laterChoices = new ArrayList<>();
    List<ReferenceType> typeParameterCandidates = candidateTypes(typeParameter);
    for (ReferenceType candidate : inputCandidates) {
      if (!(candidate instanceof ClassOrInterfaceType)) {
        continue;
      }
      InstantiatedType projected =
          ((ClassOrInterfaceType) candidate).getMatchingSupertype(formal.getGenericClassType());
      if (projected == null) {
        continue;
      }
      List<ReferenceType> orderedTypes =
          orderedTypeChoices(formal, projected, searchIndex, typeParameterCandidates);
      for (int i = 0; i < orderedTypes.size(); i++) {
        (i == 0 ? firstChoices : laterChoices)
            .add(new OrderedChoice(candidate, projected, orderedTypes.get(i)));
      }
    }
    // For each input type, the substitutions that orderingSubstitution has returned for it.  A
    // choice that yields one of them again, as each choice of a supertype of Thread does for
    // TaggedOrder<T, ? super T> and an input type TaggedOrder<Thread,Object>, would repeat the
    // completion of that substitution.
    Map<ReferenceType, Set<Substitution>> triedSubstitutions = new HashMap<>();
    // The number of ordered types that this has tried to complete.
    int tries = 0;
    while (tries < MAX_ORDERED_CANDIDATES && !(firstChoices.isEmpty() && laterChoices.isEmpty())) {
      List<OrderedChoice> choices = firstChoices.isEmpty() ? laterChoices : firstChoices;
      OrderedChoice choice = choices.remove(Randomness.nextRandomInt(choices.size()));
      ReferenceType candidate = choice.inputType;
      InstantiatedType projected = choice.projected;
      Substitution result =
          orderingSubstitution(
              formal,
              projected,
              searchIndex,
              typeParameter,
              choice.orderedType,
              classTypeParameters);
      if (result == null
          || !triedSubstitutions.computeIfAbsent(candidate, k -> new HashSet<>()).add(result)) {
        continue;
      }
      tries++;
      // orderingSubstitution does not check every type argument, such as a wildcard type argument
      // of `formal`, as in SortedMap<K, ? extends Number>.  The completion must let `candidate` be
      // passed for `formal`.  For example, for SortedMap<K, ? extends V> and a
      // SortedMap<Thread,Integer>, if V=Thread fails then the completion tries V=Object.
      Substitution completed =
          completeSubstitution(
              result,
              classTypeParameters,
              s -> {
                ParameterizedType completedFormal = formal.substitute(s);
                if (!completedFormal.isGeneric()) {
                  return completedFormal.isAssignableFrom(candidate);
                }
                // The formal parameter type still contains type variables, such as those of the
                // constructor, which a later choice binds.  Reject the candidate if it binds them
                // in
                // violation of their bounds:  for `<X extends Number> Copy(SortedMap<K,X>)`, a
                // SortedMap<Thread,String> cannot be passed, but a SortedMap<BitSet,Integer> can.
                Substitution laterBindings =
                    projected.getInstantiatingSubstitution(completedFormal);
                if (laterBindings == null) {
                  // getInstantiatingSubstitution returns null if a binding violates a bound, but
                  // also if `completedFormal` has a wildcard, such as in SortedMap<K, ? extends X>,
                  // because it does not match a wildcard with a type.  Then a later choice checks
                  // the candidate.
                  return completedFormal.hasWildcard();
                }
                return s.isConsistentWith(laterBindings)
                    && satisfiesBounds(s.extend(laterBindings));
              });
      if (completed != null && canSupplyAll(formals, completed)) {
        return completed;
      }
    }
    return null;
  }

  /**
   * A choice of an ordered type, from an input type, for {@link #selectSubstitutionForOrderedType}.
   */
  private static final class OrderedChoice {
    /** An input type that can supply the ordered type. */
    final ReferenceType inputType;

    /**
     * {@link #inputType} as an instance of the generic class of the formal parameter type; that is,
     * its supertype of that generic class, or {@link #inputType} itself if it is one.
     */
    final InstantiatedType projected;

    /** The type to try for the ordered type parameter; one of the {@link #orderedTypeChoices}. */
    final ReferenceType orderedType;

    /**
     * Creates an OrderedChoice.
     *
     * @param inputType an input type that can supply the ordered type
     * @param projected {@code inputType} as an instance of the generic class of the formal
     *     parameter type
     * @param orderedType the type to try for the ordered type parameter
     */
    OrderedChoice(ReferenceType inputType, InstantiatedType projected, ReferenceType orderedType) {
      this.inputType = inputType;
      this.projected = projected;
      this.orderedType = orderedType;
    }
  }

  /**
   * Returns the types to try, in order, for an ordered type parameter {@code T}, when the given
   * input type is passed for the given formal parameter type that orders {@code T}. This is a
   * helper for {@link #selectSubstitutionForOrderedType}.
   *
   * <p>The first choice is the type argument of {@code inputType} that orders {@code T}. If the
   * formal parameter type orders a contravariant wildcard, such as {@code Comparator<? super T>},
   * then any subtype of that type argument can also be {@code T}; for example, a {@code
   * Comparator<Object>} can order {@code Thread} values. Then the remaining choices are the
   * candidate types for {@code T} that are proper subtypes of the type argument. They let the
   * choice satisfy a bound of {@code T}, such as {@code T extends Runnable}, that the type argument
   * does not satisfy.
   *
   * <p>If the type argument of {@code inputType} is itself a contravariant wildcard, such as in
   * {@code Comparator<? super Thread>}, then its lower bound takes the place of the type argument,
   * provided that the formal parameter type orders a contravariant wildcard too: a {@code
   * Comparator<? super Thread>} can be passed for a {@code Comparator<? super T>} if {@code T} is
   * {@code Thread} or a subtype of it, but not for a {@code Comparator<T>}.
   *
   * <p>The result can contain a type that a generated test cannot name (see {@link #isNameable});
   * {@link #orderingSubstitution} rejects such a type unless another type argument binds {@code T}
   * to a type that a generated test can name.
   *
   * @param formal a formal parameter type that orders one of its type arguments
   * @param inputType an input type, as an instance of the generic class of {@code formal}; that is,
   *     its supertype of that generic class
   * @param searchIndex the index of the type argument of {@code formal} that it orders
   * @param candidates the candidate types for the ordered type parameter {@code T} (see {@link
   *     #candidateTypes(TypeVariable)})
   * @return the types to try for {@code T}; empty if {@code inputType} cannot supply one
   */
  private static List<ReferenceType> orderedTypeChoices(
      ParameterizedType formal,
      InstantiatedType inputType,
      int searchIndex,
      List<ReferenceType> candidates) {
    TypeArgument formalArgument = formal.getTypeArguments().get(searchIndex);
    boolean contravariant =
        formalArgument instanceof WildcardArgument
            && !((WildcardArgument) formalArgument).hasUpperBound();
    TypeArgument inputArgument = inputType.getTypeArguments().get(searchIndex);
    ReferenceType argumentType;
    if (inputArgument instanceof ReferenceArgument) {
      argumentType = ((ReferenceArgument) inputArgument).getReferenceType();
    } else if (contravariant
        && inputArgument instanceof WildcardArgument
        && !((WildcardArgument) inputArgument).hasUpperBound()
        && ((WildcardArgument) inputArgument).getTypeBound() instanceof ReferenceBound) {
      argumentType =
          ((ReferenceBound) ((WildcardArgument) inputArgument).getTypeBound()).getBoundType();
    } else {
      return new ArrayList<>();
    }
    List<ReferenceType> result = new ArrayList<>();
    result.add(argumentType);
    if (contravariant) {
      for (ReferenceType candidate : candidates) {
        if (!candidate.equals(argumentType) && candidate.isSubtypeOfOrEqualTo(argumentType)) {
          result.add(candidate);
        }
      }
    }
    return result;
  }

  /**
   * Returns a substitution that lets the given input type be passed for the given formal parameter
   * type, which orders the given type parameter; or null if there is none. This is a helper for
   * {@link #selectSubstitutionForOrderedType}, whose documentation describes the substitution.
   *
   * <p>If {@code formal} is a member type of a generic type, such as {@code Owner<V>.Source<K>},
   * then the enclosing type of {@code inputType}, such as {@code Owner<String>}, also binds type
   * variables, such as {@code V}.
   *
   * @param formal a formal parameter type that orders one of its type arguments
   * @param inputType an input type, as an instance of the generic class of {@code formal}; that is,
   *     its supertype of that generic class
   * @param searchIndex the index of the type argument of {@code formal} that it orders
   * @param typeParameter the type parameter to create an instantiation for
   * @param orderedType the type to bind {@code typeParameter} to, unless another type argument of
   *     {@code formal} binds it to a subtype of {@code orderedType} and the ordered type argument
   *     of {@code formal} is a contravariant wildcard such as {@code ? super T}; one of the {@link
   *     #orderedTypeChoices}
   * @param classTypeParameters the type parameters of the class, which the result can bind
   * @return a substitution for {@code typeParameter} and possibly other type parameters, or null if
   *     none is found
   */
  @SuppressWarnings("nullness:argument") // `result` binds each of its keys
  private @Nullable Substitution orderingSubstitution(
      ParameterizedType formal,
      InstantiatedType inputType,
      int searchIndex,
      TypeVariable typeParameter,
      ReferenceType orderedType,
      List<TypeVariable> classTypeParameters) {
    Substitution result = Substitution.EMPTY;
    // The enclosing type of a member type, such as Owner<V> in Owner<V>.Source<K>, binds type
    // variables as the enclosing type of the input type instantiates it.
    ClassOrInterfaceType formalOwner = formal.getEnclosingType();
    if (formal.isMemberClass() && formalOwner != null && formalOwner.isGeneric()) {
      ClassOrInterfaceType inputOwner = inputType.getEnclosingType();
      if (!inputType.isMemberClass() || inputOwner == null) {
        return null;
      }
      Substitution ownerBindings = inputOwner.getInstantiatingSubstitution(formalOwner);
      if (ownerBindings == null) {
        return null;
      }
      result = ownerBindings;
    }
    List<TypeArgument> inputArguments = inputType.getTypeArguments();
    List<TypeArgument> formalArguments = formal.getTypeArguments();
    TypeArgument orderedFormalArgument = formalArguments.get(searchIndex);
    boolean contravariant =
        orderedFormalArgument instanceof WildcardArgument
            && !((WildcardArgument) orderedFormalArgument).hasUpperBound();
    // Visit the ordered type argument last, so that a binding of typeParameter by another type
    // argument, as in TaggedOrder<T, ? super T>, is known when the ordered one is visited.
    List<Integer> indices = new ArrayList<>(formalArguments.size());
    for (int i = 0; i < formalArguments.size(); i++) {
      if (i != searchIndex) {
        indices.add(i);
      }
    }
    indices.add(searchIndex);
    for (int i : indices) {
      ReferenceType argumentType;
      TypeVariable variable;
      if (i == searchIndex) {
        // The formal type argument is T or a wildcard such as `? super T`.  orderedTypeChoices
        // chose orderedType from the input type argument, which can be a wildcard such as
        // `? super Thread`.
        variable = typeParameter;
        argumentType = orderedType;
      } else {
        TypeArgument formalArgument = formalArguments.get(i);
        if (!(formalArgument instanceof ReferenceArgument)) {
          continue;
        }
        TypeArgument inputArgument = inputArguments.get(i);
        if (!(inputArgument instanceof ReferenceArgument)) {
          // An input type with a wildcard type argument, such as SortedMap<Thread,?>, cannot be
          // passed for a formal parameter type whose type argument is not a wildcard, such as
          // SortedMap<K,V>, whatever V is.
          return null;
        }
        argumentType = ((ReferenceArgument) inputArgument).getReferenceType();
        ReferenceType formalType = ((ReferenceArgument) formalArgument).getReferenceType();
        if (!(formalType instanceof TypeVariable)) {
          if (formalType.isGeneric()) {
            // A type argument that contains type variables, such as List<V> in
            // SortedMap<K,List<V>>, binds them as the input type argument instantiates it:  for
            // SortedMap<Thread,List<String>>, V is String.
            Substitution nested = argumentType.getInstantiatingSubstitution(formalType);
            if (nested == null || !result.isConsistentWith(nested)) {
              return null;
            }
            result = result.extend(nested);
          }
          continue;
        }
        if (!classTypeParameters.contains(formalType)) {
          continue;
        }
        variable = (TypeVariable) formalType;
      }
      ReferenceType previous = result.get(variable);
      if (previous != null) {
        // The type variable occurs twice, as in SortedMap<T,T> or TaggedOrder<T, ? super T>.
        if (previous.equals(argumentType)) {
          continue;
        }
        // A contravariant ordered type argument can compare a subtype of orderedType, so keep the
        // binding by another type argument:  for TaggedOrder<T, ? super T> and an input type
        // TaggedOrder<Thread,Object>, T is Thread.
        if (i == searchIndex && contravariant && previous.isSubtypeOfOrEqualTo(argumentType)) {
          continue;
        }
        return null;
      }
      result = result.extend(new Substitution(variable, argumentType));
    }
    // Check the bounds as candidateTypes does, ignoring bounds that mention other type variables.
    // Also require that a generated test can name each type, because it names the instantiated
    // class:  an input type such as Comparator<Hidden> for a private class Hidden cannot supply a
    // type argument.
    for (TypeVariable variable : result.keySet()) {
      ReferenceType type = result.get(variable);
      if (!isNameable(type)
          || !getLowerBound(variable).isLowerBound(type, result)
          || !getUpperBound(variable).isUpperBound(type, result)) {
        return null;
      }
    }
    // The input type must match the whole formal parameter type, including each type argument that
    // the loop above skips.  For example, for a formal parameter type SortedMap<K,String>, the
    // input type SortedMap<Thread,UUID> binds K to Thread, but it is not a
    // SortedMap<Thread,String>.  A type argument that is not a wildcard must be the same type in
    // both.  (This does not check a wildcard type argument of the formal parameter type;
    // selectSubstitutionForOrderedType checks the whole formal parameter type once the
    // substitution is complete.)
    for (int i = 0; i < formalArguments.size(); i++) {
      TypeArgument formalArgument = formalArguments.get(i);
      if (i == searchIndex || !(formalArgument instanceof ReferenceArgument)) {
        continue;
      }
      ReferenceType formalType =
          ((ReferenceArgument) formalArgument).getReferenceType().substitute(result);
      if (formalType.isGeneric()) {
        // A type variable that a later choice binds.
        continue;
      }
      TypeArgument inputArgument = inputArguments.get(i);
      if (!(inputArgument instanceof ReferenceArgument)
          || !formalType.equals(((ReferenceArgument) inputArgument).getReferenceType())) {
        return null;
      }
    }
    return result;
  }

  /**
   * Returns the candidate types for an ordered type parameter that uses the natural ordering: that
   * is, the input types {@code T} within its bounds that are subtypes of {@code Comparable<? super
   * T>} (see {@link #isComparable}). For example, if the input types contain {@code
   * Comparable<Number>} but not a {@code Number} subtype that implements it, then the result does
   * not contain {@code Number}, because not every {@code Number} is comparable.
   *
   * <p>The result also contains the type argument {@code T} of an input type {@code Comparable<T>},
   * if {@code T} is comparable and within the bounds, even if {@code T} is not an input type. For
   * example, if the input types contain {@code Comparable<String>} but not {@code String}, then the
   * result contains {@code String}. Such a {@code T} must be nameable (see {@link #isNameable}),
   * because it is not an input type; for example, the result does not contain a private class
   * {@code Hidden} for an input type {@code Comparable<Hidden>}.
   *
   * @param typeParameter a type parameter to create an instantiation for
   * @return the comparable candidate types for {@code typeParameter}; a fresh list that the caller
   *     can modify
   */
  private List<ReferenceType> comparableCandidates(TypeVariable typeParameter) {
    List<ReferenceType> result =
        new ArrayList<>(
            CollectionsPlume.filter(candidateTypes(typeParameter), TypeInstantiator::isComparable));
    // The elements of `result`, for fast membership tests.
    Set<ReferenceType> resultSet = new HashSet<>(result);
    ParameterBound lowerBound = getLowerBound(typeParameter);
    ParameterBound upperBound = getUpperBound(typeParameter);
    for (Type inputType : inputTypes) {
      if (!(inputType instanceof InstantiatedType)
          || !((InstantiatedType) inputType)
              .getGenericClassType()
              .equals(JavaTypes.COMPARABLE_TYPE)) {
        continue;
      }
      TypeArgument argument = ((InstantiatedType) inputType).getTypeArguments().get(0);
      if (!(argument instanceof ReferenceArgument)) {
        continue;
      }
      ReferenceType comparedType = ((ReferenceArgument) argument).getReferenceType();
      // Check the bounds as candidateTypes does.
      Substitution substitution = new Substitution(typeParameter, comparedType);
      if (!resultSet.contains(comparedType)
          && isNameable(comparedType)
          && isComparable(comparedType)
          && lowerBound.isLowerBound(comparedType, substitution)
          && upperBound.isUpperBound(comparedType, substitution)) {
        result.add(comparedType);
        resultSet.add(comparedType);
      }
    }
    return result;
  }

  /**
   * Chooses an instantiating substitution for the given class. Performs a coin flip to determine
   * whether to use a previous instantiation, or to create a new one. Verifies that all of the type
   * parameters of the type are instantiated, and logs failure if not.
   *
   * @param type the type to be instantiated
   * @return a substitution instantiating the given type; null if none is found
   */
  private @Nullable Substitution instantiateClass(ClassOrInterfaceType type) {
    boolean tryPrevious = Randomness.weightedCoinFlip(0.5);

    if (tryPrevious) {
      Substitution substitution = selectSubstitution(type);
      if (substitution != null) {
        return substitution;
      }
    }

    {
      List<TypeVariable> typeParameters = type.getTypeParameters();
      Substitution substitution = selectSubstitution(typeParameters);
      if (substitution != null) {
        ClassOrInterfaceType instantiatedType = type.substitute(substitution);
        if (!instantiatedType.isGeneric()) {
          return substitution;
        } else {
          Log.logPrintf("Didn't find types to satisfy bounds on generic type: %s%n", type);
        }
      }
    }

    if (!tryPrevious) {
      // We didn't already try an existing instantiation, and creating a new one failed.
      // So try an existing one now.
      Substitution substitution = selectSubstitution(type);
      if (substitution != null) {
        return substitution;
      }
    }

    return null;
  }

  /**
   * Returns {@code substitution} extended so that it instantiates {@code type} to one of the
   * existing types in {@code matches}, chosen randomly.
   *
   * <p>The extended substitution instantiates each type variable within its bounds, for each type
   * variable whose bounds the extended substitution instantiates.
   *
   * @param type a generic type to instantiate
   * @param matches existing types that instantiate {@code type}, such as the result of {@link
   *     #matchingInputTypes}; this method side-effects the map
   * @param substitution the substitution to extend
   * @return {@code substitution} extended by instantiating {@code type}'s type parameters to
   *     existing types; null if no such substitution exists
   */
  private static @Nullable Substitution selectSubstitution(
      ReferenceType type, Map<ReferenceType, Substitution> matches, Substitution substitution) {
    // Unify with the pattern to which the substitution is applied, so that unification uses the
    // types that the substitution already chose.  For example, for `<T extends Number> void
    // m(List<T>, Comparator<? super T>)`, once T is Integer, Comparator<Comparable<Integer>>
    // instantiates the second parameter type; but without that mapping, it does not, because
    // Comparable<Integer> cannot instantiate T.
    ReferenceType pattern = type.substitute(substitution);
    List<TypeVariable> typeParameters = type.getTypeParameters();
    // Try the matches in a random order that favors comparable types, as
    // randomIndexFavoringComparable does.  This method computes the comparable count of each match
    // (see comparableCount) once and groups the matches by comparable count, so that it removes a
    // rejected match without recounting the remaining ones.
    TreeMap<Integer, List<ReferenceType>> matchesByComparableCount =
        new TreeMap<>(Collections.reverseOrder());
    for (Map.Entry<ReferenceType, Substitution> entry : matches.entrySet()) {
      matchesByComparableCount
          .computeIfAbsent(comparableCount(entry.getValue()), k -> new ArrayList<>())
          .add(entry.getKey());
    }
    // The non-empty groups of remaining matches, from the highest comparable count to the lowest.
    List<List<ReferenceType>> buckets = new ArrayList<>(matchesByComparableCount.values());
    // The number of remaining matches, in all the buckets.
    int remaining = matches.size();
    while (remaining > 0) {
      // The selected match is buckets.get(bucketIndex).get(index).
      // The index, in buckets, of the bucket that contains the selected match.
      int bucketIndex = 0;
      // The index of the selected match within its bucket.
      int index;
      if (remaining == 1) {
        // Choose the only remaining match, which is the only element of the only bucket.
        index = 0;
      } else if (Randomness.weightedCoinFlip(COMPARABLE_PROBABILITY)) {
        // Choose uniformly among the matches with the highest comparable count.
        index = Randomness.nextRandomInt(buckets.get(0).size());
      } else {
        // Choose uniformly among all the remaining matches.
        // The index of the selected match in the concatenation of all the buckets.
        int overallIndex = Randomness.nextRandomInt(remaining);
        // Loop invariant: index is the index of the selected match in the concatenation of the
        // buckets from bucketIndex onward.
        index = overallIndex;
        while (index >= buckets.get(bucketIndex).size()) {
          index -= buckets.get(bucketIndex).size();
          bucketIndex++;
        }
      }
      List<ReferenceType> bucket = buckets.get(bucketIndex);
      ReferenceType selectedType = bucket.get(index);
      Substitution selected =
          withOriginalKeys(selectedType.getInstantiatingSubstitution(pattern), typeParameters);
      if (selected == null) {
        // An input type that has a wildcard, such as Comparator<? super String>, instantiates no
        // pattern that has a capture variable.  Use the substitution with which it matched the
        // parameter type before capture conversion; see wildcardInputTypesMatching.
        selected = withOriginalKeys(matches.get(selectedType), typeParameters);
      }
      // A match can conflict with the substitution, for example if it binds a capture variable
      // that the substitution already maps to a different type.
      if (selected != null && substitution.isConsistentWith(selected)) {
        Substitution result = substitution.extend(selected);
        if (satisfiesInstantiatedBounds(result)) {
          return result;
        }
      }
      matches.remove(selectedType);
      TypeArgumentChooser.swapRemove(bucket, index);
      if (bucket.isEmpty()) {
        buckets.remove(bucketIndex);
      }
      remaining--;
    }
    return null;
  }

  /**
   * Returns a substitution like the given one, but whose keys are the given type variables in place
   * of the copies of them, with other bounds, in the given substitution. Applying a substitution to
   * a type can replace a type variable whose bounds change by such a copy, but the other
   * substitutions of {@link TypeInstantiator} map the original type variable.
   *
   * @param substitution a substitution, or null
   * @param variables type variables
   * @return a substitution with the same mappings as {@code substitution}, whose keys are the
   *     elements of {@code variables} where possible; or null if {@code substitution} is null
   */
  private static @Nullable Substitution withOriginalKeys(
      @Nullable Substitution substitution, List<TypeVariable> variables) {
    if (substitution == null) {
      return null;
    }
    List<TypeVariable> keys = new ArrayList<>(substitution.keySet().size());
    List<ReferenceType> values = new ArrayList<>(substitution.keySet().size());
    for (TypeVariable key : substitution.keySet()) {
      int index = variables.indexOf(key);
      ReferenceType value = substitution.get(key);
      assert value != null : "@AssumeAssertion(nullness): the key is in the substitution";
      keys.add(index == -1 ? key : variables.get(index));
      values.add(value);
    }
    return new Substitution(keys, values);
  }

  /**
   * Selects an existing type that instantiates the given generic declaring type and returns the
   * instantiating substitution.
   *
   * @param type the generic type for which an instantiation is to be found
   * @return a substitution instantiating the given type as an existing type; null if no such type
   */
  private @Nullable Substitution selectSubstitution(ClassOrInterfaceType type) {
    return selectSubstitution(type, matchingInputTypes(type), Substitution.EMPTY);
  }

  /**
   * Returns the class or interface input types that instantiate the given type, each with its
   * instantiating substitution.
   *
   * @param patternType a generic type
   * @return a map from each class or interface input type that is an instantiation of {@code
   *     patternType} and has an instantiating substitution for it, to that substitution
   */
  private Map<ReferenceType, Substitution> matchingInputTypes(ClassOrInterfaceType patternType) {
    Map<ReferenceType, Substitution> matches = new LinkedHashMap<>();
    for (Type inputType : inputTypes) {
      // An instantiation of a member class of a generic class, such as Outer<String>.Inner, need
      // not be parameterized.  For a nested class, isInstantiationOf can be true for a raw type,
      // such as Holder.Box for Holder.Box<T>, but a raw type yields no substitution for the type
      // variables.
      if (inputType.isClassOrInterfaceType()
          && !inputType.isRawtype()
          && ((ReferenceType) inputType).isInstantiationOf(patternType)) {
        // isInstantiationOf matches the enclosing type and each type argument separately, so it
        // accepts Map<String, Integer> for Map<X, X>, and Outer<String>.Holder<Integer> for
        // Outer<T>.Holder<T>, which would bind a type variable to two types.  Such an input type
        // has no instantiating substitution, so exclude it.
        Substitution substitution =
            ((ReferenceType) inputType).getInstantiatingSubstitution(patternType);
        if (substitution != null) {
          matches.put((ReferenceType) inputType, substitution);
        }
      }
    }
    return matches;
  }

  /**
   * Returns the input types that have a wildcard type argument and that match the given parameter
   * type; see {@link #wildcardMatchingSubstitution(ReferenceType, ClassOrInterfaceType)}. For
   * example, for the parameter type {@code Comparator<? super String>}, returns the input type
   * {@code Comparator<? super String>} but not {@code Comparator<Object>}. Each input type is
   * mapped to its matching substitution.
   *
   * @param paramType a parameter type that has a wildcard type argument
   * @return a map from each input type that has a wildcard type argument and matches {@code
   *     paramType}, to the substitution that makes {@code paramType} a supertype of it
   */
  private Map<ReferenceType, Substitution> wildcardInputTypesMatching(
      ClassOrInterfaceType paramType) {
    Map<ReferenceType, Substitution> matches = new LinkedHashMap<>();
    for (Type inputType : inputTypes) {
      if (inputType instanceof ClassOrInterfaceType
          && ((ClassOrInterfaceType) inputType).hasWildcardArgument()) {
        Substitution substitution =
            wildcardMatchingSubstitution((ReferenceType) inputType, paramType);
        if (substitution != null) {
          matches.put((ReferenceType) inputType, substitution);
        }
      }
    }
    return matches;
  }

  /**
   * Returns the substitution that makes the given parameter type a supertype of the given input
   * type. For example, for the input type {@code Comparator<? super String>} and the parameter type
   * {@code Comparator<? super T>}, returns the substitution that maps {@code T} to {@code String}.
   *
   * <p>Capture conversion replaces a wildcard in a parameter type by a capture variable, and no
   * substitution for the capture variable yields a wildcard. This method instead matches an input
   * type that has a wildcard against the parameter type before capture conversion.
   *
   * @param inputType an input type
   * @param paramType a parameter type that has a wildcard type argument
   * @return the substitution that makes {@code paramType} a supertype of {@code inputType} with no
   *     type variables, or null if there is none
   */
  private static @Nullable Substitution wildcardMatchingSubstitution(
      ReferenceType inputType, ClassOrInterfaceType paramType) {
    Substitution substitution;
    try {
      substitution =
          paramType.isGeneric()
              ? inputType.getInstantiatingSubstitution(paramType)
              : Substitution.EMPTY;
    } catch (IllegalArgumentException e) {
      // The input type gives one type variable distinct types, as Map<? extends String, ? extends
      // Integer> does for T in Map<? extends T, ? extends T>.
      return null;
    }
    if (substitution == null) {
      return null;
    }
    ReferenceType instantiated = paramType.substitute(substitution);
    if (instantiated.isGeneric() || !inputType.isSubtypeOfOrEqualTo(instantiated)) {
      return null;
    }
    return substitution;
  }

  /**
   * Selects an instantiation of the generic types of an operation, and returns a new operation with
   * the types instantiated.
   *
   * <p>A parameter type that an input type with a wildcard matched, as {@code Comparator<? super
   * String>} matches {@code Comparator<? super K>}, keeps its wildcard in the result; see {@link
   * #selectOperationSubstitution(TypedClassOperation, TypedClassOperation, Substitution)}.
   *
   * @param operation an operation, after capture conversion
   * @param uncaptured the operation before capture conversion; the same as {@code operation} if
   *     capture conversion did not change it
   * @param fixed a substitution that was already applied to {@code operation}; see {@link
   *     #selectOperationSubstitution(TypedClassOperation, TypedClassOperation, Substitution)}
   * @return the operation with generic types instantiated, or null if no instantiation was found
   */
  private @Nullable TypedClassOperation instantiateOperationTypes(
      TypedClassOperation operation, TypedClassOperation uncaptured, Substitution fixed) {
    Substitution substitution = selectOperationSubstitution(operation, uncaptured, fixed);
    if (substitution == null) {
      return null;
    }
    operation = operation.substitute(substitution);
    TypeTuple inputTypes = operation.getInputTypes();
    if (inputTypes.hasCaptureVariable()) {
      // A capture variable that the substitution does not replace is in a parameter type that an
      // input type with a wildcard matched.  Restore the wildcard that capture conversion replaced.
      List<Type> restored = new ArrayList<>(inputTypes.size());
      for (int i = 0; i < inputTypes.size(); i++) {
        Type inputType = inputTypes.get(i);
        restored.add(
            inputType.hasCaptureVariable()
                ? uncaptured.getInputTypes().get(i).substitute(substitution)
                : inputType);
      }
      // withInputTypes keeps the class of the operation, such as TypedClassOperationWithCast.
      operation = operation.withInputTypes(new TypeTuple(restored));
    }
    // An operation is generic if it has type variables.  This seems to assume that substitution
    // failed, because it left some type variables unreplaced.  Should that be an error?
    if (operation.isGeneric(/* ignoreWildcards= */ true)) {
      return null;
    }
    // isGeneric(true) ignores capture variables.  A capture variable that remains would appear in
    // the generated test, as in `Comparator<Capture0> c = null;`, which does not compile.
    if (operation.getInputTypes().hasCaptureVariable()
        || operation.getOutputType().hasCaptureVariable()) {
      return null;
    }
    return operation;
  }

  /**
   * Returns a randomly selected substitution that instantiates the generic types of the given
   * operation in a way that satisfies the bounds of its type variables; see {@link
   * #satisfiesBounds(Substitution)}.
   *
   * <p>This method makes one or more attempts to build such a substitution. Each attempt makes new
   * random choices and either returns a substitution or fails. An attempt starts with the
   * substitution {@code fixed} and does the following. In step 1, the chosen input type must
   * instantiate each type variable whose bounds are instantiated within its bounds.
   *
   * <ol>
   *   <li>Instantiate the type variables in the parameterized parameter types. For each parameter
   *       type of the operation, in order, with the substitution so far applied to it:
   *       <ul>
   *         <li>If the parameter type is a generic class or interface type, such as {@code
   *             List<T>}, randomly choose an {@link #inputTypes input type} that instantiates it,
   *             such as {@code List<String>}, and extend the substitution accordingly, as by
   *             mapping {@code T} to {@code String}. If the parameter type has a capture variable,
   *             also choose among the input types with a wildcard that match the parameter type
   *             before capture conversion, such as {@code Comparator<? super String>} for the
   *             capture of {@code Comparator<? super T>}; see {@link
   *             #wildcardMatchingSubstitution(ReferenceType, ClassOrInterfaceType)}. If no input
   *             type matches the parameter type, the attempt fails.
   *         <li>If the parameter type is some other generic type, such as {@code T} or {@code T[]},
   *             defer its type variables to step 2.
   *       </ul>
   *   <li>Instantiate the remaining type variables: those in the return type and those deferred in
   *       step 1. The return type need not be an input type.
   *       <ul>
   *         <li>If no type variables remain, return the substitution if it satisfies the bounds;
   *             otherwise, the attempt fails.
   *         <li>For each remaining type variable, compute its candidate types: the input types, and
   *             the types that the substitution gives to type variables, that are within its
   *             bounds, ignoring any bound that mentions another type variable, and that are
   *             consistent with the substitution; see {@link #consistentCandidatesByVariable(List,
   *             Substitution, Collection)}. If some type variable has no candidate types, the
   *             attempt fails.
   *         <li>Because the candidate types are computed for each type variable separately, a
   *             combination of them can violate the bounds. Return a randomly selected combination
   *             of candidate types that, when added to the substitution, satisfies the bounds; see
   *             {@link #selectSubstitutionSatisfyingBounds(Map, Substitution, Predicate)}. If the
   *             search for such a combination finds none, the attempt fails.
   *       </ul>
   * </ol>
   *
   * <p>The remaining type variables in step 2 also include each type variable that occurs in the
   * bounds of an instantiated or remaining type variable, such as {@code T} in {@code <T> void
   * copy(List<? super T>, List<? extends T>)}, where {@code T} occurs only in the bounds of the
   * wildcards; see {@link #addTransitiveVariablesInBounds(Set, Substitution)}. Checking the bounds
   * of the capture variables of the wildcards against the type chosen for {@code T} ensures that
   * the types chosen for the wildcards are consistent with one another.
   *
   * <p>If an attempt fails, and step 1 chose an input type for some parameter type while other
   * input types that it had not rejected remained, this makes another attempt, up to {@link
   * #MAX_INSTANTIATION_ATTEMPTS} attempts in all. Otherwise, another attempt would make the same
   * choices in step 1, so this returns null. This is so even if the search in step 2 stopped
   * because it checked {@link #MAX_CHECKED_SUBSTITUTIONS} partial substitutions: repeating the
   * search would multiply the cost of an operation that has no instantiation.
   *
   * <p>Because the result extends {@code fixed}, the bounds of the type variables that {@code
   * fixed} maps are checked too, once the type variables in them are instantiated. For example,
   * suppose that {@code fixed} maps {@code T} to {@code String} in {@code <T extends Comparable<U>,
   * U> Box<T> make(List<U>)}, and {@code operation} is {@code Box<String> make(List<U>)}. Then the
   * result does not map {@code U} to {@code Integer}, because {@code String} is not a {@code
   * Comparable<Integer>}. Likewise, for {@code <X, Y extends X> Outer<Y>.Inner make(X)}, if {@code
   * fixed} maps {@code Y} to {@code String}, then the type chosen for {@code X} must be a supertype
   * of {@code String}.
   *
   * @param operation an operation, after capture conversion
   * @param uncaptured the operation before capture conversion
   * @param fixed a substitution that was already applied to {@code operation}, whose type variables
   *     can have bounds that mention type variables of {@code operation}
   * @return a substitution that extends {@code fixed}, instantiates the generic types of {@code
   *     operation}, and satisfies the bounds of its type variables, or null if none was found
   */
  /*package-private for testing*/ @Nullable Substitution selectOperationSubstitution(
      TypedClassOperation operation, TypedClassOperation uncaptured, Substitution fixed) {
    // Why the most recent attempt failed; used for diagnostics.  It is computed only if logging is
    // on, because failure is common and computing it calls toString() on types and substitutions.
    String failure = "";
    for (int attempt = 0; attempt < MAX_INSTANTIATION_ATTEMPTS; attempt++) {
      // answer question: what type instantiation would allow a call to this operation?
      Set<TypeVariable> typeParameters = new LinkedHashSet<>();
      // The type variables whose types a generated test names:  those that occur in the output
      // type, which is the type of the variable that holds the result, and those that occur in a
      // parameter type that is deferred to step 2, such as `R` or `T[]`, which is the type of the
      // declaration of a null input.  A type variable that occurs only in the bounds of such a type
      // variable is not named:  for `<K, R extends Iterable<K>> R make()`, the test names the type
      // chosen for R, not the one chosen for K.
      List<TypeVariable> namedTypeParameters = new ArrayList<>();
      Substitution substitution = fixed;
      // True if an input type was chosen for some parameter type while other unrejected input types
      // remained, so that another attempt could choose differently.
      boolean choseAmongSeveral = false;
      // True if each parameterized parameter type matched an input type.  If false, this attempt
      // fails without instantiating the remaining type variables.
      boolean allMatched = true;
      for (int i = 0; i < operation.getInputTypes().size(); i++) {
        Type origParamType = operation.getInputTypes().get(i);
        Type paramType = origParamType.substitute(substitution);
        if (paramType.isGeneric()) {
          if (paramType.isClassOrInterfaceType()) {
            // The parameter type need not be a ParameterizedType:  for a member class with no type
            // parameters of its own, such as Outer<E>.Inner, it is a NonParameterizedType.
            // TODO: This seems redundant with isInstantiationOf.  Should they be combined?
            Map<ReferenceType, Substitution> matches =
                matchingInputTypes((ClassOrInterfaceType) paramType);
            if (origParamType.hasCaptureVariable()) {
              // The parameter type before capture conversion, with the substitution so far applied
              // to it.  Applying the substitution keeps the inference from a wildcard input type
              // consistent with the type variables that are already instantiated.  It is a class or
              // interface type, because capture conversion introduces a capture variable only into
              // a parameterized type with a wildcard.
              ClassOrInterfaceType uncapturedParamType =
                  ((ClassOrInterfaceType) uncaptured.getInputTypes().get(i))
                      .substitute(substitution);
              // Also match input types with a wildcard, which match the parameter type before
              // capture conversion.
              for (Map.Entry<ReferenceType, Substitution> entry :
                  wildcardInputTypesMatching(uncapturedParamType).entrySet()) {
                matches.putIfAbsent(entry.getKey(), entry.getValue());
              }
            }
            // Discard each input type whose substitution maps a type variable to a different type
            // than `substitution` does, so that extending `substitution` cannot fail.
            Substitution instantiatedSoFar = substitution;
            matches.values().removeIf(subst -> !instantiatedSoFar.isConsistentWith(subst));
            if (matches.isEmpty()) {
              if (Log.isLoggingOn()) {
                failure =
                    "no input type instantiates "
                        + paramType
                        + " consistently with "
                        + substitution;
              }
              allMatched = false;
              break;
            }
            Substitution extended =
                selectSubstitution((ReferenceType) origParamType, matches, substitution);
            if (extended == null) {
              if (Log.isLoggingOn()) {
                failure =
                    "no input type instantiates "
                        + origParamType
                        + " within the bounds, given "
                        + substitution;
              }
              allMatched = false;
              break;
            }
            // selectSubstitution removed from `matches` each match that it rejected.  If others
            // remain besides the selected one, another attempt can choose differently.  If
            // selectSubstitution rejected every match, as above, another attempt would reject them
            // all again, so that case does not set choseAmongSeveral.
            choseAmongSeveral |= matches.size() > 1;
            // selectSubstitution matched the selected type against origParamType with
            // `substitution` applied, so the result is consistent with the type variables that
            // earlier parameters instantiated, as for an enclosing type:  for parameters List<U>
            // and Outer<U>.Inner, once U is String, it does not select Outer<Integer>.Inner.  For
            // an input type with a wildcard, it uses the match that wildcardInputTypesMatching
            // supplied.
            substitution = extended;
          } else {
            ReferenceType deferredParamType = (ReferenceType) paramType;
            List<TypeVariable> deferredTypeParameters = deferredParamType.getTypeParameters();
            typeParameters.addAll(deferredTypeParameters);
            addMentionedVariables(deferredParamType, deferredTypeParameters, namedTypeParameters);
          }
        }
      }

      if (allMatched) {
        // return types don't have to exist, but do need to have their type parameters instantiated
        Type outputType = operation.getOutputType();
        if (outputType.isReferenceType()) {
          Type paramType = outputType.substitute(substitution);
          if (paramType.isGeneric()) {
            ReferenceType outputReferenceType = (ReferenceType) paramType;
            // Includes the type variables in bounds, which the substitution must also instantiate.
            List<TypeVariable> allOutputTypeParameters = outputReferenceType.getTypeParameters();
            typeParameters.addAll(allOutputTypeParameters);
            addMentionedVariables(
                outputReferenceType, allOutputTypeParameters, namedTypeParameters);
          }
        }
        typeParameters.removeAll(substitution.keySet());
        addTransitiveVariablesInBounds(typeParameters, substitution);

        if (typeParameters.isEmpty()) {
          // The substitution instantiates every type variable in the parameter and return types.
          if (satisfiesBounds(substitution)) {
            return substitution;
          }
          if (Log.isLoggingOn()) {
            failure = substitution + " does not satisfy the bounds";
          }
        } else {
          List<TypeVariable> parameters = new ArrayList<>(typeParameters);
          Map<TypeVariable, List<ReferenceType>> candidatesByVariable =
              consistentCandidatesByVariable(parameters, substitution, namedTypeParameters);
          if (candidatesByVariable == null) {
            if (Log.isLoggingOn()) {
              failure = "some type variable in " + parameters + " has no candidate types";
            }
          } else {
            // The search checks each bound once its variables are instantiated.  It also checks all
            // the bounds of each complete substitution, in case it scheduled some bound check too
            // early, and it continues past a complete substitution that fails.
            Substitution result =
                selectSubstitutionSatisfyingBounds(
                    candidatesByVariable, substitution, TypeInstantiator::satisfiesBounds);
            if (result != null) {
              return result;
            }
            if (Log.isLoggingOn()) {
              failure = "no extension of " + substitution + " satisfies the bounds";
            }
          }
        }
      }

      if (!choseAmongSeveral) {
        break;
      }
    }
    Log.logPrintf("TypeInstantiator: no instantiation of %s: %s%n", operation, failure);
    return null;
  }

  /**
   * Adds to the given set each type variable that the given substitution does not instantiate and
   * that occurs in the bounds of a type variable that is in the set or that the substitution
   * instantiates. Repeats until no more type variables are added, so the set also contains each
   * such type variable that occurs in the bounds of an added type variable.
   *
   * <p>For example, in {@code <T> void copy(List<? super T>, List<? extends T>)}, {@code T} occurs
   * only in the bounds of the capture variables of the wildcards. If {@code substitution}
   * instantiates those capture variables, then this adds {@code T} to {@code typeParameters}.
   * Instantiating {@code T} lets {@link #satisfiesBounds(Substitution)} check that the types chosen
   * for the wildcards are consistent with one another.
   *
   * @param typeParameters type variables that {@code substitution} does not instantiate; this
   *     method adds to it
   * @param substitution a substitution
   */
  private static void addTransitiveVariablesInBounds(
      Set<TypeVariable> typeParameters, Substitution substitution) {
    Set<? extends TypeVariable> instantiated = substitution.keySet();
    Deque<TypeVariable> worklist = new ArrayDeque<>(instantiated);
    worklist.addAll(typeParameters);
    while (!worklist.isEmpty()) {
      TypeVariable variable = worklist.remove();
      for (TypeVariable variableInBounds : variablesInBounds(variable)) {
        if (!instantiated.contains(variableInBounds) && typeParameters.add(variableInBounds)) {
          worklist.add(variableInBounds);
        }
      }
    }
  }

  /**
   * Adds to {@code result} each of {@code variables} that occurs in {@code type}, other than only
   * in the bounds of a type variable in it, and that {@code result} does not already contain; see
   * {@link GenericClassType#mentionsAny(ReferenceType, Set)}.
   *
   * @param type a type
   * @param variables type variables, such as those that {@link ReferenceType#getTypeParameters()}
   *     returns for {@code type}
   * @param result the list to which to add the type variables that occur in {@code type};
   *     side-effected
   */
  private static void addMentionedVariables(
      ReferenceType type, List<TypeVariable> variables, List<TypeVariable> result) {
    for (TypeVariable variable : variables) {
      if (!result.contains(variable)
          && GenericClassType.mentionsAny(type, Collections.singleton(variable))) {
        result.add(variable);
      }
    }
  }

  /**
   * Returns a map from each of the given type variables to its candidate types that are consistent
   * with the given substitution.
   *
   * <p>Let {@code X} be one of the given type variables. A type variable that {@code substitution}
   * instantiates is <i>constrained by</i> {@code X} if its bounds mention {@code X} and no other
   * type variable that {@code substitution} does not instantiate; see {@link
   * #constrainedVariables(Substitution)}. The map's value for {@code X} contains each type that
   * satisfies all of these conditions:
   *
   * <ul>
   *   <li>The type is one of the {@link #candidateTypes(TypeVariable)} of {@code X}; or it is one
   *       of the {@link #inferredTypes(Substitution)} (such a type need not be an input type: it
   *       can be a type argument of one) that is a public type if {@code X} is in {@code
   *       namedVariables}; or it is the non-generic type that {@code substitution} gives to a type
   *       variable whose bounds mention {@code X}, possibly among other uninstantiated type
   *       variables (see {@link #boundingVariables(Substitution)}), or a supertype of that type, or
   *       a non-generic type argument, possibly nested, of that type or of a supertype of it; see
   *       {@link #relatedTypes(ReferenceType, boolean)}; or, if {@code X} is the upper bound of
   *       that type variable, a non-generic supertype of that type, such as {@code Object[]} for
   *       {@code String[]}; see {@link #nonGenericSupertypes(ReferenceType, int)}; or a type with
   *       no type variables in the declared upper bound of {@code X}; see {@link
   *       #groundUpperBoundTypes(TypeVariable)}; or it is a type for {@code X} that the type of
   *       that type variable implies through its bounds; see {@link #boundWitnesses(TypeVariable,
   *       TypeVariable, Substitution, int)}; or it is a type for {@code X} that a candidate type of
   *       another of {@code parameters}, whose bounds mention {@code X}, implies; see {@link
   *       #addProvisionalBoundWitnesses(Map, Substitution, Collection)}. If {@code X} is in {@code
   *       namedVariables}, such a type must be an input type or a public type. A supertype or type
   *       argument through which it is reached need not be, because a generated test names only the
   *       type itself.
   *   <li>The type is within the bounds of {@code X}, ignoring any bound that mentions another type
   *       variable.
   *   <li>When {@code substitution} is extended by mapping {@code X} to the type, each type
   *       variable constrained by {@code X} is within its bounds.
   * </ul>
   *
   * <p>For example, for {@code <K, V> Map<K, V> unmodifiableMap(Map<? extends K, ? extends V>)}, if
   * {@code substitution} maps the capture of {@code ? extends K} to {@code Integer}, then the
   * result contains only supertypes of {@code Integer} for {@code K}.
   *
   * @param parameters type variables that {@code substitution} does not instantiate
   * @param substitution a substitution
   * @param namedVariables type variables whose types a generated test names, such as those in the
   *     output type of an operation, which is the type of a variable declaration, and those in a
   *     parameter type such as {@code T}, which is the type of the declaration of a null input
   * @return a map, whose keys are in the order of {@code parameters}, from each element of {@code
   *     parameters} to its consistent candidate types, which are not empty; or null if some element
   *     of {@code parameters} has no consistent candidate types
   */
  private @Nullable Map<TypeVariable, List<ReferenceType>> consistentCandidatesByVariable(
      List<TypeVariable> parameters,
      Substitution substitution,
      Collection<TypeVariable> namedVariables) {
    Map<TypeVariable, List<TypeVariable>> boundingVariables = boundingVariables(substitution);
    Map<TypeVariable, List<TypeVariable>> constrainedVariables = constrainedVariables(substitution);
    List<ReferenceType> inferredTypes = inferredTypes(substitution);
    Map<TypeVariable, List<ReferenceType>> result = new LinkedHashMap<>();
    for (TypeVariable parameter : parameters) {
      List<ReferenceType> candidates = candidateTypes(parameter);
      // True if the generated test names the type of `parameter`.
      boolean named = namedVariables.contains(parameter);
      // A type that the substitution gives to another type variable is also a candidate, if it is
      // within the bounds of `parameter`.  For example, for `<E extends Enum<E>, T extends E> void
      // consume(List<? super T>)`, if the substitution maps the capture of `? super T` to MyEnum,
      // then MyEnum is a candidate for E, even if MyEnum is not an input type.  But if the
      // generated test names the type of `parameter`, then a type that the test might not be able
      // to name, such as a private class, is not a candidate.  (An inferred type is not an input
      // type.)
      List<ReferenceType> inferredCandidates = candidateTypes(parameter, inferredTypes);
      if (named) {
        inferredCandidates.removeIf(type -> !isPublicType(type));
      }
      candidates.addAll(inferredCandidates);
      // The types of the instantiated type variables whose bounds mention `parameter` are also
      // candidates, even if they are not input types.  For example, an input type can be List<Foo>
      // though Foo is not an input type.  If a capture of `? extends T` is instantiated to Foo,
      // then Foo is a candidate for T.  selectSubstitutionSatisfyingBounds checks the bounds of
      // `parameter` itself.  The supertypes of such a type, and the type arguments in it and its
      // supertypes, are also candidates.  For example, for `<K, V extends Map<K, V>> void
      // consume(List<V>)`, if V is instantiated to Node, which extends HashMap<Key, Node>, then
      // Key is a candidate for K.  Likewise, for `<K, S extends Iterable<K>>`, if S is
      // instantiated to Iterable<String> or to a class that implements Iterable<String>, then
      // String is a candidate for K.  This holds also for a bound that mentions several
      // uninstantiated type variables:  for `<K, V, M extends Map<K, V>> void
      // consume(Collection<M>)`, if M is instantiated to HashMap<String, Integer>, then each of
      // String and Integer is a candidate for both K and V.  As for an inferred type, if the
      // generated test names the type of `parameter`, then a type that the test might not be able
      // to name is not a candidate.  Otherwise, it is a candidate:  in the Node example above, if
      // Key is a private class, then Key is still a candidate for K.
      Set<ReferenceType> derivedTypes = new LinkedHashSet<>();
      for (TypeVariable variable :
          boundingVariables.getOrDefault(parameter, Collections.emptyList())) {
        ReferenceType type = substitution.get(variable);
        if (type != null && !type.isGeneric()) {
          derivedTypes.addAll(relatedTypes(type, named));
          // If `parameter` is the upper bound of the type variable, as for `T extends U`, then the
          // supertypes of the type are candidates too, including those of an array type, such as
          // Object[] for String[].  For example, for `<U, T extends U, S extends U>`, if T is
          // String and S is Integer, then only a common supertype, such as Object, satisfies both
          // bounds.
          if (isUpperBoundVariable(parameter, variable)) {
            derivedTypes.addAll(nonGenericSupertypes(type, Integer.MAX_VALUE));
            derivedTypes.addAll(groundUpperBoundTypes(parameter));
          }
        }
        // A type for `parameter` that the type of `variable` implies through its bounds is also a
        // candidate, even if those bounds mention other uninstantiated type variables, as for `T
        // extends Map<K, V>`; see boundWitnesses.
        derivedTypes.addAll(boundWitnesses(parameter, variable, substitution, Integer.MAX_VALUE));
      }
      // Omit each type that is outside the bounds of `parameter` itself, so that a type that cannot
      // be chosen does not enlarge the combinations that selectSubstitutionSatisfyingBounds tries.
      for (ReferenceType derived : candidateTypes(parameter, derivedTypes)) {
        if (!named || isNameable(derived)) {
          addCandidate(derived, candidates);
        }
      }
      result.put(parameter, candidates);
    }
    addProvisionalBoundWitnesses(result, substitution, namedVariables);
    for (TypeVariable parameter : parameters) {
      List<TypeVariable> constrained =
          constrainedVariables.getOrDefault(parameter, Collections.emptyList());
      List<ReferenceType> candidates = result.get(parameter);
      assert candidates != null : "@AssumeAssertion(nullness): every parameter is a key";
      // The bounds of each type variable in `constrained` mention no uninstantiated type variable
      // other than `parameter`, so this method checks them now, for each candidate for
      // `parameter`.  selectSubstitutionSatisfyingBounds checks the other bounds, including those
      // that mention several uninstantiated type variables, once all of them are instantiated, and
      // those of `parameter` itself.
      if (!constrained.isEmpty()) {
        candidates.removeIf(
            candidate ->
                !satisfiesBounds(
                    constrained, substitution.extend(new Substitution(parameter, candidate))));
      }
      if (candidates.isEmpty()) {
        Log.logPrintf("No candidate types for %s consistent with %s%n", parameter, substitution);
        return null;
      }
    }
    return result;
  }

  /**
   * Adds to the candidate types of each type variable the types that a candidate type of another of
   * the type variables implies, through the bounds of that other type variable; see {@link
   * #boundWitnesses(TypeVariable, TypeVariable, Substitution, int)}. As in {@link
   * #consistentCandidatesByVariable}, if a generated test names the type of the type variable, then
   * such a type must be an input type or a public type, so that the test can name it; otherwise, as
   * when the type variable occurs only in bounds, such a type need not be one. For example, in the
   * chain below, if {@code Middle} implements {@code Comparable<Hidden>} for a private class {@code
   * Hidden}, then {@code Hidden} is a candidate for {@code V}, if the test does not name the type
   * of {@code V}. If the type variable is the upper bound of the other type variable, as {@code V}
   * is for {@code A extends V}, the implied types are the candidate type, its non-generic
   * supertypes (see {@link #nonGenericSupertypes(ReferenceType, int)}), and the types with no type
   * variables in the declared upper bound of the type variable (see {@link
   * #groundUpperBoundTypes(TypeVariable)}). Repeats until no candidate type is added, or for at
   * most {@link #MAX_PROVISIONAL_WITNESS_ROUNDS} rounds, so that a chain of bounds propagates the
   * types. Adds at most {@link #MAX_PROVISIONAL_WITNESSES} candidate types, and neither adds nor
   * propagates from a candidate type that is nested more deeply than {@link
   * #MAX_PROVISIONAL_WITNESS_DEPTH}. For example, for {@code <V, U extends Comparable<V>, T extends
   * Comparable<U>>}, if {@code substitution} maps {@code T} to {@code Top}, which implements {@code
   * Comparable<Middle>}, then {@code Middle} is a candidate for {@code U}; and if {@code Middle}
   * implements {@code Comparable<String>}, then this adds {@code String} to the candidates for
   * {@code V}. A chain can visit a type variable more than once, as for {@code <A extends
   * Comparable<B>, B extends Comparable<C>, C extends Comparable<A>>}, so more rounds than there
   * are type variables can add candidate types.
   *
   * <p>A candidate type is only provisional: the bounds are checked when the substitution is
   * completed, so that conflicting candidate types are rejected.
   *
   * @param candidatesByVariable a map from each type variable that {@code substitution} does not
   *     instantiate to its candidate types; this method adds to the values
   * @param substitution a substitution
   * @param namedVariables type variables whose types a generated test names; see {@link
   *     #consistentCandidatesByVariable}
   */
  private void addProvisionalBoundWitnesses(
      Map<TypeVariable, List<ReferenceType>> candidatesByVariable,
      Substitution substitution,
      Collection<TypeVariable> namedVariables) {
    Set<TypeVariable> parameters = candidatesByVariable.keySet();
    // The candidate types of each type variable, as a set, so that testing whether a witness is
    // already a candidate does not scan the list.  The lists keep the order of the candidates.
    Map<TypeVariable, Set<ReferenceType>> candidateSets = new HashMap<>();
    for (Map.Entry<TypeVariable, List<ReferenceType>> entry : candidatesByVariable.entrySet()) {
      candidateSets.put(entry.getKey(), new HashSet<>(entry.getValue()));
    }
    // The number of candidate types that this method has added; see MAX_PROVISIONAL_WITNESSES.
    int added = 0;
    boolean changed = true;
    for (int round = 0; changed && round < MAX_PROVISIONAL_WITNESS_ROUNDS; round++) {
      changed = false;
      for (TypeVariable variable : parameters) {
        Set<TypeVariable> boundVariables =
            new LinkedHashSet<>(variable.getLowerTypeBound().getTypeParameters());
        boundVariables.addAll(variable.getUpperTypeBound().getTypeParameters());
        boundVariables.remove(variable);
        boundVariables.retainAll(parameters);
        if (boundVariables.isEmpty()) {
          continue;
        }
        List<ReferenceType> variableCandidates = candidatesByVariable.get(variable);
        assert variableCandidates != null : "@AssumeAssertion(nullness): variable is a key";
        for (ReferenceType candidate : new ArrayList<>(variableCandidates)) {
          // A deeply nested candidate type, which earlier rounds can create, implies still more
          // deeply nested witnesses, which are costly to compute and to compare.  The depth test
          // comes first, because isGeneric can take time exponential in the depth.
          if (nestingDepthExceeds(candidate, MAX_PROVISIONAL_WITNESS_DEPTH)
              || candidate.isGeneric()) {
            continue;
          }
          Substitution provisional = substitution.extend(new Substitution(variable, candidate));
          for (TypeVariable boundVariable : boundVariables) {
            List<ReferenceType> boundCandidates = candidatesByVariable.get(boundVariable);
            assert boundCandidates != null : "@AssumeAssertion(nullness): retained in the keys";
            Set<ReferenceType> boundCandidateSet = candidateSets.get(boundVariable);
            assert boundCandidateSet != null : "@AssumeAssertion(nullness): retained in the keys";
            // Each search below for witnesses can read a generic signature that names a class that
            // is absent at run time, such as that of a supertype of the candidate, which no bound
            // check has accepted yet:  reading it throws TypeNotPresentException, or
            // NoClassDefFoundError if a class that it names cannot be linked.  A signature whose
            // parameterized types do not match the classes that they name, as after one of them is
            // recompiled, throws MalformedParameterizedTypeException.  Such a search adds no
            // witnesses, but the others still add theirs; as below, omitting provisional candidate
            // types adds no incorrect ones.
            List<ReferenceType> witnesses = new ArrayList<>();
            try {
              // The search neither computes nor matches a supertype of the candidate from which no
              // witness within the depth limit can come, nor one of an unrelated class.
              witnesses.addAll(
                  boundWitnesses(
                      boundVariable, variable, provisional, MAX_PROVISIONAL_WITNESS_DEPTH));
            } catch (TypeNotPresentException
                | MalformedParameterizedTypeException
                | LinkageError e) {
              // Omit the witnesses that the bounds imply.
            }
            // As in consistentCandidatesByVariable, a type variable that is the upper bound of
            // `variable`, as V is for `A extends V`, can be the candidate or a supertype of it.
            // For `<V, A extends V, B extends V>`, if A is Integer and B is Double, then Number
            // satisfies both bounds.  The candidate itself needs no generic signature, so it is a
            // witness even if its supertypes cannot be read, as for Job[] if Job's cannot be.
            // As in consistentCandidatesByVariable, a ground type in the declared upper bound of
            // `boundVariable` is also a candidate:  for `<V extends List<?>, A extends V,
            // B extends V>`, if A is ArrayList<Integer> and B is ArrayList<String>, then only
            // List<?> satisfies both bounds and that of V.
            if (isUpperBoundVariable(boundVariable, variable)) {
              witnesses.add(candidate);
              try {
                // A supertype that is nested more deeply than the limit is not a witness, so the
                // search does not compute it, nor the supertypes of its class.
                witnesses.addAll(nonGenericSupertypes(candidate, MAX_PROVISIONAL_WITNESS_DEPTH));
              } catch (TypeNotPresentException
                  | MalformedParameterizedTypeException
                  | LinkageError e) {
                // Omit the supertypes of the candidate.
              }
              try {
                witnesses.addAll(groundUpperBoundTypes(boundVariable));
              } catch (TypeNotPresentException
                  | MalformedParameterizedTypeException
                  | LinkageError e) {
                // Omit the types in the declared upper bound.
              }
            }
            // A deeply nested witness is omitted before the test of whether it can be named, whose
            // cost grows with the depth of the witness.
            witnesses.removeIf(
                witness -> nestingDepthExceeds(witness, MAX_PROVISIONAL_WITNESS_DEPTH));
            // If a generated test names the type of `boundVariable`, then a witness that the test
            // might not be able to name is not a candidate.  Such a witness can be a supertype,
            // such as a private superclass of a public candidate, which need not be nameable
            // either.
            if (namedVariables.contains(boundVariable)) {
              witnesses.removeIf(
                  witness -> !inputTypes.contains(witness) && !isPublicType(witness));
            }
            for (ReferenceType witness : witnesses) {
              if (boundCandidateSet.add(witness)) {
                boundCandidates.add(witness);
                changed = true;
                added++;
                if (added >= MAX_PROVISIONAL_WITNESSES) {
                  // The candidate types are only provisional, so stopping early loses candidates
                  // but adds no incorrect ones.
                  return;
                }
              }
            }
          }
        }
      }
    }
  }

  /**
   * Returns the types that the given substitution maps type variables to and that are not {@link
   * #inputTypes input types}. Such a type, which can be a type argument of an input type, can
   * instantiate another type variable. For example, for {@code <T> void copy(List<? super T>,
   * List<? extends T>)}, if {@code substitution} maps both capture variables to {@code Integer}
   * because the input types contain {@code List<Integer>}, then {@code T} can be {@code Integer}
   * even if {@code Integer} is not an input type.
   *
   * <p>The result does not contain the null type, which has no values other than null, or an array
   * type whose element type is the null type, which has no runtime class for creating an array.
   *
   * @param substitution a substitution
   * @return the non-generic types in the range of {@code substitution}, other than the null type
   *     and arrays of it, that are not input types
   */
  private List<ReferenceType> inferredTypes(Substitution substitution) {
    Set<ReferenceType> result = new LinkedHashSet<>();
    for (TypeVariable variable : substitution.keySet()) {
      ReferenceType type = substitution.get(variable);
      if (type != null
          && !type.isGeneric()
          && !isNullTypeOrArrayOfNullType(type)
          && !inputTypes.contains(type)) {
        result.add(type);
      }
    }
    return new ArrayList<>(result);
  }

  /**
   * Returns true if the given type is the null type or an array type whose element type is the null
   * type.
   *
   * @param type a type
   * @return true if {@code type} is the null type or an array of it
   */
  private static boolean isNullTypeOrArrayOfNullType(ReferenceType type) {
    Type elementType = type.isArray() ? ((ArrayType) type).getElementType() : type;
    return elementType.equals(JavaTypes.NULL_TYPE);
  }

  /**
   * Returns the given type, followed by its non-generic supertypes and the type arguments, possibly
   * nested, of it and its supertypes and of their enclosing types, if it is a class or interface
   * type. A supertype or type argument is included only if it is not generic and, if {@code
   * onlyNameable} is true, only if it is an input type or a public type (see {@link #isNameable}),
   * so that a generated test can name it. For example, for a public class {@code Node} that extends
   * {@code HashMap<Key, Node>}, the result contains {@code Node}, {@code HashMap<Key, Node>},
   * {@code Map<Key, Node>}, and {@code Key}, among others; but if {@code Key} is a private class
   * and {@code onlyNameable} is true, then the result does not contain {@code Key}. For {@code
   * Outer<String>.Inner}, the result contains {@code String}.
   *
   * @param type a non-generic reference type
   * @param onlyNameable true if the result should omit each supertype and type argument that a
   *     generated test might not be able to name
   * @return the type, its supertypes, and the type arguments of it, its supertypes, and their
   *     enclosing types, without duplicates
   */
  private Set<ReferenceType> relatedTypes(ReferenceType type, boolean onlyNameable) {
    Set<ReferenceType> result = new LinkedHashSet<>();
    result.add(type);
    if (type instanceof ClassOrInterfaceType) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      if (classType.hasWildcardArgument()) {
        // The supertypes of a type with a wildcard argument are those of its capture (JLS
        // 4.10.2).  Substituting the wildcard itself for a type parameter would give types that
        // are not Java types, such as Base<?[]> for `C<T> extends Base<T[]>`.  A supertype or type
        // argument that mentions a capture variable is generic, so it is not included.
        classType = classType.applyCaptureConversion();
      }
      for (ClassOrInterfaceType supertype : classType.getSupertypesInclusive()) {
        // As for a type argument, omit a supertype that a generated test might not be able to
        // name, such as a package-private superclass of a public class, if requested.
        if (!supertype.isGeneric() && (!onlyNameable || isNameable(supertype))) {
          result.add(supertype);
        }
        addTypeArgumentCandidates(supertype, result, onlyNameable);
        // The type arguments of the enclosing types of a member class, such as String in
        // Outer<String>.Inner, are also candidates.
        for (ClassOrInterfaceType enclosing = supertype.getEnclosingType();
            enclosing != null;
            enclosing = enclosing.getEnclosingType()) {
          addTypeArgumentCandidates(enclosing, result, onlyNameable);
        }
      }
    }
    return result;
  }

  /**
   * Returns the types for {@code parameter} that {@code substitution}'s type for {@code
   * constrained} implies, through each member of the upper bound of {@code constrained} that is a
   * parameterized type that mentions {@code parameter}. For example, if {@code constrained} is
   * {@code T extends Comparable<U>}, {@code parameter} is {@code U}, and {@code substitution} maps
   * {@code T} to {@code Ranked}, which implements {@code Comparable<String>}, then this returns
   * {@code [String]}. A member can also be a member class that mentions {@code parameter} only in
   * its enclosing type, as in {@code T extends Outer<U>.Inner}.
   *
   * <p>If the upper bound is an intersection, as in {@code T extends Comparable<U> & Serializable},
   * then each member is considered separately, and the result contains the type that each member
   * implies. This does not check the bounds of {@code constrained}, including the other members of
   * an intersection; the caller does.
   *
   * @param parameter a type variable that {@code substitution} does not instantiate
   * @param constrained a type variable that {@code substitution} instantiates, whose bounds mention
   *     {@code parameter} and possibly other type variables that {@code substitution} does not
   *     instantiate
   * @param substitution a substitution
   * @param maxDepth the greatest nesting depth (see {@link #nestingDepthExceeds}) of a witness, or
   *     {@link Integer#MAX_VALUE} for no limit; a supertype from which no witness within this depth
   *     can come is not examined
   * @return the non-generic types for {@code parameter} that make the substitution's type for
   *     {@code constrained} a subtype of a member of its upper bound, as determined by a supertype
   *     of the substitution's type for {@code constrained}; possibly empty
   */
  private static List<ReferenceType> boundWitnesses(
      TypeVariable parameter, TypeVariable constrained, Substitution substitution, int maxDepth) {
    ReferenceType type = substitution.get(constrained);
    if (!(type instanceof ClassOrInterfaceType)) {
      return new ArrayList<>(0);
    }
    // Map `parameter` to itself, so that a lazy bound is converted to a type that mentions it.
    ParameterBound bound =
        constrained
            .getUpperTypeBound()
            .substitute(substitution.extend(new Substitution(parameter, parameter)));
    List<ReferenceType> result = new ArrayList<>();
    for (ParameterBound member : bound.getMembers()) {
      ReferenceType witness =
          boundWitness(parameter, (ClassOrInterfaceType) type, member, maxDepth);
      if (witness != null && !result.contains(witness)) {
        result.add(witness);
      }
    }
    return result;
  }

  /**
   * Returns the type for the given type variable that makes the given type a subtype of the given
   * bound, if the bound is a parameterized type that mentions {@code parameter}, or a member class
   * that mentions {@code parameter} only in its enclosing type; see {@link
   * #boundWitnesses(TypeVariable, TypeVariable, Substitution, int)}.
   *
   * @param parameter a type variable
   * @param type a type
   * @param bound an upper bound, or a member of an intersection upper bound, that can mention
   *     {@code parameter}
   * @param maxDepth the greatest nesting depth (see {@link #nestingDepthExceeds}) of a witness, or
   *     {@link Integer#MAX_VALUE} for no limit; a supertype of {@code type} from which no witness
   *     within this depth can come is not examined
   * @return the non-generic type for {@code parameter} that makes a supertype of {@code type} an
   *     instantiation of {@code bound}, or null if there is none
   */
  private static @Nullable ReferenceType boundWitness(
      TypeVariable parameter, ClassOrInterfaceType type, ParameterBound bound, int maxDepth) {
    if (!(bound instanceof ReferenceBound)) {
      return null;
    }
    ReferenceType boundType = ((ReferenceBound) bound).getBoundType();
    if (!(boundType instanceof ClassOrInterfaceType)
        || boundType instanceof GenericClassType
        || !boundType.isGeneric()) {
      return null;
    }
    ClassOrInterfaceType supertype;
    if (boundType instanceof InstantiatedType) {
      // getMatchingSupertype follows only the supertypes whose classes lead to the bound's class.
      supertype = type.getMatchingSupertype(((InstantiatedType) boundType).getGenericClassType());
    } else {
      // A member class that declares no type parameters, as in `Outer<U>.Inner`, is generic only
      // through its enclosing type.  The supertype of `type` of the same class determines `U`.
      supertype = supertypeOfClass(type, boundType.getRuntimeClass(), maxDepth);
    }
    if (supertype == null) {
      return null;
    }
    // A witness is a part of the supertype, so it is nested less deeply than the supertype.  A
    // supertype that is nested more than one level more deeply than the limit yields no witness
    // within the limit, so it is not matched, which can take time exponential in its depth.
    if (maxDepth != Integer.MAX_VALUE && nestingDepthExceeds(supertype, maxDepth + 1)) {
      return null;
    }
    Substitution matching = supertype.getInstantiatingSubstitution(boundType);
    ReferenceType witness = matching == null ? null : matching.get(parameter);
    if (witness == null) {
      // getInstantiatingSubstitution checks the bounds of each type variable that it maps with only
      // its own mappings, so it can reject a witness whose bounds mention other type variables.
      // The caller checks the bounds of the type variables with the whole substitution, so a
      // witness that does not satisfy them is rejected there.
      witness = structuralWitness(parameter, supertype, boundType);
    }
    return witness == null || witness.isGeneric() ? null : witness;
  }

  /**
   * Returns the part of {@code type} at a position where {@code pattern} has {@code parameter}, by
   * comparing the structure of the two types: the type arguments that are not wildcards, the
   * enclosing types, and the component types of array types. For example, for {@code U}, {@code
   * Comparable<String[]>}, and {@code Comparable<U[]>}, returns {@code String}. Returns null if no
   * such position is found, as when the classes of the types differ.
   *
   * <p>The result is only a candidate: this method does not check that the rest of {@code type}
   * matches {@code pattern}, nor the bounds of {@code parameter}.
   *
   * @param parameter a type variable
   * @param type a type
   * @param pattern a type that can mention {@code parameter}
   * @return the type in {@code type} at a position of {@code parameter} in {@code pattern}, or null
   */
  private static @Nullable ReferenceType structuralWitness(
      TypeVariable parameter, ReferenceType type, ReferenceType pattern) {
    if (pattern.equals(parameter)) {
      return type;
    }
    if (pattern instanceof ArrayType && type instanceof ArrayType) {
      Type patternComponent = ((ArrayType) pattern).getComponentType();
      Type component = ((ArrayType) type).getComponentType();
      if (!(patternComponent.isReferenceType() && component.isReferenceType())) {
        return null;
      }
      return structuralWitness(
          parameter, (ReferenceType) component, (ReferenceType) patternComponent);
    }
    if (!(pattern instanceof ClassOrInterfaceType
        && type instanceof ClassOrInterfaceType
        && pattern.runtimeClassIs(type.getRuntimeClass()))) {
      return null;
    }
    ClassOrInterfaceType patternClassType = (ClassOrInterfaceType) pattern;
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    List<TypeArgument> patternArguments = patternClassType.getTypeArguments();
    List<TypeArgument> arguments = classType.getTypeArguments();
    if (patternArguments.size() == arguments.size()) {
      for (int i = 0; i < arguments.size(); i++) {
        TypeArgument patternArgument = patternArguments.get(i);
        TypeArgument argument = arguments.get(i);
        if (patternArgument instanceof ReferenceArgument && argument instanceof ReferenceArgument) {
          ReferenceType witness =
              structuralWitness(
                  parameter,
                  ((ReferenceArgument) argument).getReferenceType(),
                  ((ReferenceArgument) patternArgument).getReferenceType());
          if (witness != null) {
            return witness;
          }
        }
      }
    }
    ClassOrInterfaceType patternEnclosingType = patternClassType.getEnclosingType();
    ClassOrInterfaceType enclosingType = classType.getEnclosingType();
    return patternEnclosingType != null && enclosingType != null
        ? structuralWitness(parameter, enclosingType, patternEnclosingType)
        : null;
  }

  /**
   * Returns the given type, or its strict supertype, whose runtime class is the given class.
   * Returns null if that supertype, or a supertype through which it is reached, is nested more
   * deeply than {@code maxDepth} (see {@link #nestingDepthExceeds}).
   *
   * @param type a class or interface type
   * @param c a class
   * @param maxDepth the greatest nesting depth of a supertype that is examined, or {@link
   *     Integer#MAX_VALUE} for no limit
   * @return {@code type} or a supertype of it whose runtime class is {@code c}, or null if there is
   *     none within the depth limit
   */
  private static @Nullable ClassOrInterfaceType supertypeOfClass(
      ClassOrInterfaceType type, Class<?> c, int maxDepth) {
    // An unrelated type has no supertype of class c, so none of its supertypes is computed.
    if (!c.isAssignableFrom(type.getRuntimeClass())) {
      return null;
    }
    // Follow only the direct supertypes whose classes are subclasses of c, rather than enumerating
    // and hashing all of the supertypes of type, whose cost can grow exponentially with their
    // depth; see nonGenericSupertypes.  A type has at most one supertype of each class.
    ClassOrInterfaceType current = type;
    while (!current.runtimeClassIs(c)) {
      ClassOrInterfaceType next = null;
      ClassOrInterfaceType superclass = current.getSuperclass();
      if (superclass != null && c.isAssignableFrom(superclass.getRuntimeClass())) {
        next = superclass;
      } else if (c.isInterface()) {
        for (ClassOrInterfaceType iface : current.getInterfaces()) {
          if (c.isAssignableFrom(iface.getRuntimeClass())) {
            next = iface;
            break;
          }
        }
      }
      // A supertype that is nested more deeply than the limit is not used, and neither are the
      // supertypes that are reached through it.
      if (next == null || (maxDepth != Integer.MAX_VALUE && nestingDepthExceeds(next, maxDepth))) {
        return null;
      }
      current = next;
    }
    return current;
  }

  /**
   * Returns true if the upper bound of {@code variable}, or a member of it if it is an
   * intersection, is the type variable {@code parameter}, as in {@code T extends U}.
   *
   * @param parameter a type variable
   * @param variable a type variable
   * @return true if {@code parameter} is the upper bound of {@code variable} or a member of it
   */
  private static boolean isUpperBoundVariable(TypeVariable parameter, TypeVariable variable) {
    for (ParameterBound member : variable.getUpperTypeBound().getMembers()) {
      if (member.isVariable()) {
        // The bound's type variable comes first, followed by the type variables in its bounds.
        List<TypeVariable> memberVariables = member.getTypeParameters();
        if (!memberVariables.isEmpty() && memberVariables.get(0).equals(parameter)) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Returns the non-generic strict supertypes of the given type. The result includes {@code Object}
   * for every type other than {@code Object}. For an array type, the result also includes {@code
   * Cloneable}, {@code Serializable}, and, if the component type is a reference type other than
   * {@code Object}, the arrays whose component types are the non-generic strict supertypes of the
   * component type, such as {@code Object[]} and {@code CharSequence[]} for {@code String[]}.
   *
   * <p>A supertype whose nesting depth (see {@link #nestingDepthExceeds}) exceeds {@code maxDepth}
   * is omitted, and so are those of its supertypes that are reached only through it. Such a
   * supertype is omitted before it is hashed or tested for type variables, whose cost can grow
   * exponentially with its depth even though its parts are shared: if each {@code Ci<T>} extends
   * {@code Cnext<Fan<T, T, T, T>>}, then a few superclass steps give a type with very many leaf
   * positions. Omitting it does not omit {@code Object}, nor the arrays of the non-generic
   * supertypes of a shallow component type, such as {@code Object[]} for {@code String[]}.
   *
   * @param type a non-generic reference type
   * @param maxDepth the greatest nesting depth of a supertype in the result
   * @return the non-generic strict supertypes of {@code type}
   */
  private static List<ReferenceType> nonGenericSupertypes(ReferenceType type, int maxDepth) {
    List<ReferenceType> result = new ArrayList<>();
    if (type instanceof ClassOrInterfaceType) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      if (classType.hasWildcardArgument()) {
        // The supertypes of a type with a wildcard argument are those of its capture (JLS 4.10.2).
        // Substituting the wildcard itself for a type parameter would give types that are not
        // Java types, such as Base<?[]> for `C<T> extends Base<T[]>`.  A supertype that mentions a
        // capture variable is generic, so it is omitted below.
        classType = classType.applyCaptureConversion();
      }
      for (ClassOrInterfaceType supertype : boundedSupertypes(classType, maxDepth)) {
        if (!supertype.isGeneric()) {
          result.add(supertype);
        }
      }
    } else if (type instanceof ArrayType) {
      // Arrays are covariant in a reference component type:  the supertypes of String[] include
      // Object[] and CharSequence[].  An array of a primitive type has no such supertypes.
      Type componentType = ((ArrayType) type).getComponentType();
      if (componentType.isReferenceType() && !componentType.isObject()) {
        // An array is nested one level more deeply than its component type.
        int componentMaxDepth = maxDepth == Integer.MAX_VALUE ? maxDepth : maxDepth - 1;
        for (ReferenceType componentSupertype :
            nonGenericSupertypes((ReferenceType) componentType, componentMaxDepth)) {
          ArrayType arraySupertype = ArrayType.ofComponentType(componentSupertype);
          if (!result.contains(arraySupertype)) {
            result.add(arraySupertype);
          }
        }
      }
      result.add(JavaTypes.CLONEABLE_TYPE);
      result.add(JavaTypes.SERIALIZABLE_TYPE);
    }
    if (!type.isObject() && !result.contains(JavaTypes.OBJECT_TYPE)) {
      result.add(JavaTypes.OBJECT_TYPE);
    }
    return result;
  }

  /**
   * Returns the strict supertypes of the given type, as {@link
   * ClassOrInterfaceType#getSupertypesStrict()} does, but without those whose nesting depth (see
   * {@link #nestingDepthExceeds}) exceeds {@code maxDepth}, nor the supertypes that are reached
   * only through them. Unlike {@link ClassOrInterfaceType#getSupertypesStrict()}, this method
   * neither hashes nor compares the supertypes: it visits each class once, because a type has at
   * most one supertype of each class. The nesting depth of a supertype is tested before anything
   * else is done with it, and that test takes time linear in the number of distinct objects in it.
   *
   * @param type a class or interface type
   * @param maxDepth the greatest nesting depth of a supertype in the result, or {@link
   *     Integer#MAX_VALUE} for no limit
   * @return the strict supertypes of {@code type} whose nesting depth is at most {@code maxDepth}
   */
  private static List<ClassOrInterfaceType> boundedSupertypes(
      ClassOrInterfaceType type, int maxDepth) {
    List<ClassOrInterfaceType> result = new ArrayList<>();
    Set<Class<?>> visited = new HashSet<>();
    visited.add(type.getRuntimeClass());
    Queue<ClassOrInterfaceType> worklist = new ArrayDeque<>();
    worklist.add(type);
    while (!worklist.isEmpty()) {
      ClassOrInterfaceType t = worklist.remove();
      List<ClassOrInterfaceType> directSupertypes = new ArrayList<>(t.getInterfaces());
      ClassOrInterfaceType superclass = t.getSuperclass();
      if (superclass != null) {
        directSupertypes.add(superclass);
      }
      for (ClassOrInterfaceType supertype : directSupertypes) {
        if (!visited.add(supertype.getRuntimeClass())) {
          continue;
        }
        if (maxDepth != Integer.MAX_VALUE && nestingDepthExceeds(supertype, maxDepth)) {
          continue;
        }
        result.add(supertype);
        worklist.add(supertype);
      }
    }
    return result;
  }

  /**
   * Returns the types in the declared upper bound of the given type variable, or in the members of
   * it if it is an intersection, that have no type variables. Such a type can be a common supertype
   * of the types of the type variables that the given one bounds, though no supertype of any one of
   * them is: for {@code <U extends List<?>, T extends U, S extends U>}, if {@code T} is {@code
   * ArrayList<String>} and {@code S} is {@code ArrayList<Integer>}, then only {@code List<?>}
   * satisfies both bounds and that of {@code U}.
   *
   * @param parameter a type variable
   * @return the types with no type variables in the declared upper bound of {@code parameter}
   */
  private static List<ReferenceType> groundUpperBoundTypes(TypeVariable parameter) {
    List<ReferenceType> result = new ArrayList<>();
    for (ParameterBound member : parameter.getUpperTypeBound().getMembers()) {
      if (member instanceof ReferenceBound) {
        ReferenceType boundType = ((ReferenceBound) member).getBoundType();
        if (!boundType.isGeneric()) {
          result.add(boundType);
        }
      }
    }
    return result;
  }

  /**
   * Adds {@code type} to {@code candidates}, if {@code type} is not generic and not already in the
   * collection.
   *
   * @param type a type
   * @param candidates a collection of candidate types; side-effected
   */
  private static void addCandidate(ReferenceType type, Collection<ReferenceType> candidates) {
    if (!type.isGeneric() && !candidates.contains(type)) {
      candidates.add(type);
    }
  }

  /**
   * Adds the type arguments of the given type that are reference types, and the type arguments
   * within them and within the enclosing types of member classes among them, to the given
   * collection of candidate types, as by {@link #addCandidate}. For example, for {@code Map<String,
   * List<Integer>>}, adds {@code String}, {@code List<Integer>}, and {@code Integer}; for {@code
   * Iterable<Outer<String>.Inner>}, adds {@code Outer<String>.Inner} and {@code String}. If {@code
   * onlyNameable} is true, omits a type argument that a generated test might not be able to name:
   * one that is neither an input type nor a public type; see {@link #isNameable}.
   *
   * @param type a class or interface type
   * @param candidates a collection of candidate types; side-effected
   * @param onlyNameable true if this method should omit each type argument that a generated test
   *     might not be able to name
   */
  private void addTypeArgumentCandidates(
      ClassOrInterfaceType type, Collection<ReferenceType> candidates, boolean onlyNameable) {
    for (TypeArgument argument : type.getTypeArguments()) {
      if (argument instanceof ReferenceArgument) {
        ReferenceType argumentType = ((ReferenceArgument) argument).getReferenceType();
        if (!onlyNameable || isNameable(argumentType)) {
          addCandidate(argumentType, candidates);
        }
        // Also add the type arguments within the argument and within its enclosing types, such as
        // String in Outer<String>.Inner.
        if (argumentType instanceof ClassOrInterfaceType) {
          for (ClassOrInterfaceType nested = (ClassOrInterfaceType) argumentType;
              nested != null;
              nested = nested.getEnclosingType()) {
            addTypeArgumentCandidates(nested, candidates, onlyNameable);
          }
        }
      }
    }
  }

  /**
   * Returns true if a generated test can name the given type: it is an input type or a public type
   * (see {@link #isPublicType}).
   *
   * @param type a reference type
   * @return true if {@code type} is an input type or a public type
   */
  private boolean isNameable(ReferenceType type) {
    return inputTypes.contains(type) || isPublicType(type);
  }

  /**
   * Returns true if the given type is a class, interface, or array type that mentions only public
   * classes, each of which is enclosed only by public classes. For example, the result is true for
   * {@code List<String>} and false for {@code List<Outer.Hidden>}, where {@code Hidden} is a
   * private member class of a public class {@code Outer}. Code in any package can name a type for
   * which the result is true.
   *
   * <p>For a member class (not a static nested class), the type arguments of its enclosing type are
   * part of the type, so they are examined too. For example, the result is true for {@code
   * Outer<String>.Inner} and false for {@code Outer<Outer.Hidden>.Inner}, if {@code Outer} and
   * {@code Inner} are public. A static nested class of a generic class, such as {@code Map.Entry},
   * does not include the type arguments of its enclosing class.
   *
   * <p>Each type object is examined once, so a type whose parts are shared, as in {@code Pair<P,
   * P>}, is examined in time linear in the number of distinct objects in it.
   *
   * @param type a reference type
   * @return true if {@code type} mentions only public classes
   */
  private static boolean isPublicType(ReferenceType type) {
    return isPublicType(type, new IdentityHashMap<>());
  }

  /**
   * Returns true if the given type mentions only public classes; see {@link
   * #isPublicType(ReferenceType)}.
   *
   * @param type a reference type
   * @param known the results for the types already examined, compared by identity; modified by this
   *     method
   * @return true if {@code type} mentions only public classes
   */
  private static boolean isPublicType(ReferenceType type, Map<ReferenceType, Boolean> known) {
    Boolean result = known.get(type);
    if (result == null) {
      result = isPublicTypeUncached(type, known);
      known.put(type, result);
    }
    return result;
  }

  /**
   * Returns true if the given type mentions only public classes; see {@link
   * #isPublicType(ReferenceType)}. Does not consult {@code known} for {@code type} itself.
   *
   * @param type a reference type
   * @param known the results for the types already examined, compared by identity; modified by this
   *     method
   * @return true if {@code type} mentions only public classes
   */
  private static boolean isPublicTypeUncached(
      ReferenceType type, Map<ReferenceType, Boolean> known) {
    if (type instanceof ArrayType) {
      Type componentType = ((ArrayType) type).getComponentType();
      return componentType.isPrimitive() || isPublicType((ReferenceType) componentType, known);
    }
    if (!(type instanceof ClassOrInterfaceType)) {
      return false;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    for (Class<?> c = classType.getRuntimeClass(); c != null; c = c.getEnclosingClass()) {
      if (!Modifier.isPublic(c.getModifiers())) {
        return false;
      }
    }
    // The enclosing type of a member class, such as Outer<String> for Outer<String>.Inner, is part
    // of the type.  If it is the generic class, as in Outer<T>.Inner, then its type arguments are
    // type variables, and the result is false.
    ClassOrInterfaceType enclosingType = classType.getEnclosingType();
    if (enclosingType != null && !isPublicType(enclosingType, known)) {
      return false;
    }
    for (TypeArgument argument : classType.getTypeArguments()) {
      ReferenceType argumentType;
      if (argument instanceof ReferenceArgument) {
        argumentType = ((ReferenceArgument) argument).getReferenceType();
      } else if (argument instanceof WildcardArgument
          && ((WildcardArgument) argument).getTypeBound() instanceof ReferenceBound) {
        argumentType =
            ((ReferenceBound) ((WildcardArgument) argument).getTypeBound()).getBoundType();
      } else {
        return false;
      }
      if (!isPublicType(argumentType, known)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if the nesting depth of the given type exceeds the given limit. The nesting depth
   * of a type is 0 if it has no component type, type argument, wildcard bound, or enclosing type;
   * otherwise it is one more than the greatest nesting depth of those. A primitive component type
   * has nesting depth 0, so {@code int[][]} and {@code String[][]} both have nesting depth 2. The
   * bounds of a type variable are not examined. Each type object is examined once, so a type whose
   * parts are shared, as in {@code Pair<P, P>}, is examined in time linear in the number of
   * distinct objects in it.
   *
   * @param type a reference type
   * @param limit the maximum nesting depth
   * @return true if the nesting depth of {@code type} exceeds {@code limit}
   */
  private static boolean nestingDepthExceeds(ReferenceType type, int limit) {
    return nestingDepth(type, new IdentityHashMap<>()) > limit;
  }

  /**
   * Returns the nesting depth of the given type; see {@link #nestingDepthExceeds}.
   *
   * @param type a reference type
   * @param depths the nesting depths of the types already examined, compared by identity; modified
   *     by this method
   * @return the nesting depth of {@code type}
   */
  private static int nestingDepth(ReferenceType type, Map<ReferenceType, Integer> depths) {
    Integer known = depths.get(type);
    if (known != null) {
      return known;
    }
    List<ReferenceType> parts = new ArrayList<>();
    // The nesting depth of a part that is not a reference type, such as the primitive component
    // type of int[], is 0, so int[] has nesting depth 1, as String[] does.
    int result = 0;
    if (type instanceof ArrayType) {
      Type componentType = ((ArrayType) type).getComponentType();
      if (componentType.isReferenceType()) {
        parts.add((ReferenceType) componentType);
      } else {
        result = 1;
      }
    } else if (type instanceof ClassOrInterfaceType) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      ClassOrInterfaceType enclosingType = classType.getEnclosingType();
      if (enclosingType != null) {
        parts.add(enclosingType);
      }
      for (TypeArgument argument : classType.getTypeArguments()) {
        if (argument instanceof ReferenceArgument) {
          parts.add(((ReferenceArgument) argument).getReferenceType());
        } else if (argument instanceof WildcardArgument
            && ((WildcardArgument) argument).getTypeBound() instanceof ReferenceBound) {
          parts.add(((ReferenceBound) ((WildcardArgument) argument).getTypeBound()).getBoundType());
        }
      }
    }
    for (ReferenceType part : parts) {
      result = Math.max(result, 1 + nestingDepth(part, depths));
    }
    depths.put(type, result);
    return result;
  }

  /**
   * Returns the map from each type variable {@code X} that {@code substitution} does not
   * instantiate to the type variables that {@code substitution} instantiates and whose bounds
   * mention {@code X} and no other uninstantiated type variable. Once a substitution instantiates
   * {@code X}, {@link #satisfiesBounds(List, Substitution)} can check the bounds of those type
   * variables. For example, if {@code substitution} instantiates the capture of {@code ? extends K}
   * but not {@code K}, then the value for {@code K} contains the capture variable.
   *
   * @param substitution a substitution
   * @return a map from each uninstantiated type variable to the instantiated type variables whose
   *     bounds mention it and no other uninstantiated type variable
   */
  private static Map<TypeVariable, List<TypeVariable>> constrainedVariables(
      Substitution substitution) {
    Map<TypeVariable, List<TypeVariable>> result = new HashMap<>();
    for (Map.Entry<TypeVariable, Set<TypeVariable>> entry :
        uninstantiatedBoundVariables(substitution).entrySet()) {
      Set<TypeVariable> boundVariables = entry.getValue();
      if (boundVariables.size() == 1) {
        TypeVariable boundVariable = boundVariables.iterator().next();
        result.computeIfAbsent(boundVariable, k -> new ArrayList<>()).add(entry.getKey());
      }
    }
    return result;
  }

  /**
   * Returns the map from each type variable {@code X} that {@code substitution} does not
   * instantiate to the type variables that {@code substitution} instantiates and whose bounds
   * mention {@code X}, possibly along with other uninstantiated type variables. For example, for
   * {@code <K, V, M extends Map<K, V>>}, if {@code substitution} instantiates {@code M} but not
   * {@code K} or {@code V}, then the values for both {@code K} and {@code V} contain {@code M}.
   * Each value of {@link #constrainedVariables(Substitution)} is a subset of the corresponding
   * value of this map.
   *
   * @param substitution a substitution
   * @return a map from each uninstantiated type variable to the instantiated type variables whose
   *     bounds mention it
   */
  private static Map<TypeVariable, List<TypeVariable>> boundingVariables(
      Substitution substitution) {
    Map<TypeVariable, List<TypeVariable>> result = new HashMap<>();
    for (Map.Entry<TypeVariable, Set<TypeVariable>> entry :
        uninstantiatedBoundVariables(substitution).entrySet()) {
      for (TypeVariable boundVariable : entry.getValue()) {
        result.computeIfAbsent(boundVariable, k -> new ArrayList<>()).add(entry.getKey());
      }
    }
    return result;
  }

  /**
   * Returns a map from each type variable that the given substitution instantiates to the
   * uninstantiated type variables in its bounds.
   *
   * @param substitution a substitution
   * @return a map, whose keys are in the order of {@code substitution.keySet()}, from each
   *     instantiated type variable to the uninstantiated type variables in its bounds
   */
  private static Map<TypeVariable, Set<TypeVariable>> uninstantiatedBoundVariables(
      Substitution substitution) {
    Set<TypeVariable> instantiated = new LinkedHashSet<>(substitution.keySet());
    Map<TypeVariable, Set<TypeVariable>> result = new LinkedHashMap<>();
    for (TypeVariable variable : instantiated) {
      Set<TypeVariable> variablesInBounds = new LinkedHashSet<>(variablesInBounds(variable));
      variablesInBounds.removeAll(instantiated);
      result.put(variable, variablesInBounds);
    }
    return result;
  }

  /**
   * Returns a randomly selected substitution that extends the given substitution by instantiating
   * the given type variables with the given candidate types, and that satisfies the bounds of all
   * the type variables that it instantiates, and that also satisfies the given predicate. The
   * search continues past a complete substitution that fails the predicate.
   *
   * <p>This searches depth-first, instantiating the type variables in the order of the map's keys
   * and trying each one's candidate types in a random order that favors comparable types (see
   * {@link TypeArgumentChooser}). It checks the bounds of each type variable as soon as every type
   * variable in those bounds, and the type variable itself, is instantiated. Thus, it abandons a
   * partial substitution as soon as the partial substitution violates some bound. For example, for
   * {@code <K, V extends K>}, once the search chooses {@code Integer} for {@code K}, it rejects
   * each candidate type for {@code V} that is not a subtype of {@code Integer}.
   *
   * <p>If there are at most {@link #MAX_CHECKED_SUBSTITUTIONS} combinations of candidate types, the
   * search is exhaustive: it returns null only if no combination satisfies the bounds. Otherwise,
   * the search checks at most {@link #MAX_CHECKED_SUBSTITUTIONS} partial substitutions.
   *
   * @param candidatesByVariable a map from each type variable that {@code substitution} does not
   *     instantiate, but that the result instantiates, to its candidate types, which are not empty
   * @param substitution a substitution to extend
   * @param accept a test that the complete substitution must pass
   * @return an extending substitution that satisfies the bounds and {@code accept}, or null if none
   *     was found
   * @see #satisfiesBounds(Substitution)
   */
  private static @Nullable Substitution selectSubstitutionSatisfyingBounds(
      Map<TypeVariable, List<ReferenceType>> candidatesByVariable,
      Substitution substitution,
      Predicate<Substitution> accept) {
    // The type variables to instantiate, in the order that the search instantiates them.
    List<TypeVariable> parameters = new ArrayList<>(candidatesByVariable.keySet());
    // The type variables whose bounds can be checked before the search instantiates any of
    // `parameters`.
    List<TypeVariable> checkFirst = new ArrayList<>();
    // Element i holds the type variables whose bounds can be checked once the search instantiates
    // `parameters.get(i)`, but not earlier.
    List<List<TypeVariable>> checkAfter = new ArrayList<>(parameters.size());
    for (TypeVariable unused : parameters) {
      checkAfter.add(new ArrayList<>());
    }
    Set<TypeVariable> variables = new LinkedHashSet<>(substitution.keySet());
    variables.addAll(parameters);
    for (TypeVariable variable : variables) {
      Set<TypeVariable> needed = new LinkedHashSet<>(variablesInBounds(variable));
      needed.add(variable);
      int last = -1;
      for (TypeVariable neededVariable : needed) {
        last = Math.max(last, parameters.indexOf(neededVariable));
      }
      if (last == -1) {
        checkFirst.add(variable);
      } else {
        checkAfter.get(last).add(variable);
      }
    }
    if (!satisfiesBounds(checkFirst, substitution)) {
      return null;
    }
    int maxChecks =
        combinationCount(candidatesByVariable) <= MAX_CHECKED_SUBSTITUTIONS
            ? Integer.MAX_VALUE
            : MAX_CHECKED_SUBSTITUTIONS;
    return new BoundsSearch(candidatesByVariable, checkAfter, maxChecks, accept)
        .search(0, substitution);
  }

  /**
   * Returns the number of combinations of the given candidate types, or {@link Long#MAX_VALUE} if
   * it is more than {@link #MAX_CHECKED_SUBSTITUTIONS}.
   *
   * @param candidatesByVariable a map from type variables to their candidate types
   * @return the number of combinations of candidate types, one per key of {@code
   *     candidatesByVariable}, or {@link Long#MAX_VALUE} if it is more than {@link
   *     #MAX_CHECKED_SUBSTITUTIONS}
   */
  private static long combinationCount(
      Map<TypeVariable, List<ReferenceType>> candidatesByVariable) {
    long count = 1;
    for (List<ReferenceType> candidates : candidatesByVariable.values()) {
      count *= candidates.size();
      if (count > MAX_CHECKED_SUBSTITUTIONS) {
        return Long.MAX_VALUE;
      }
    }
    return count;
  }

  /**
   * A depth-first search for a substitution that satisfies the bounds of the type variables that it
   * instantiates; see {@link #selectSubstitutionSatisfyingBounds(Map, Substitution, Predicate)}.
   */
  private static final class BoundsSearch {

    /** The type variables to instantiate, in the order that the search instantiates them. */
    private final List<TypeVariable> parameters;

    /** Element i holds the candidate types of {@code parameters.get(i)}. */
    private final List<TypeArgumentChooser> candidates;

    /**
     * Element i holds the type variables whose bounds can be checked once the search instantiates
     * {@code parameters.get(i)}, but not earlier.
     */
    private final List<List<TypeVariable>> checkAfter;

    /** The number of partial substitutions that the search can still check. */
    private int remainingChecks;

    /** A test that a complete substitution must pass to be the result. */
    private final Predicate<Substitution> accept;

    /**
     * Creates a search.
     *
     * @param candidatesByVariable a map from each type variable to instantiate to its candidate
     *     types; the search instantiates the type variables in the order of the map's keys
     * @param checkAfter the type variables to check after each key of {@code candidatesByVariable}
     *     is instantiated
     * @param maxChecks the maximum number of partial substitutions that the search checks
     * @param accept a test that a complete substitution must pass to be the result
     */
    /*package*/ BoundsSearch(
        Map<TypeVariable, List<ReferenceType>> candidatesByVariable,
        List<List<TypeVariable>> checkAfter,
        int maxChecks,
        Predicate<Substitution> accept) {
      this.accept = accept;
      this.parameters = new ArrayList<>(candidatesByVariable.keySet());
      this.candidates = new ArrayList<>(parameters.size());
      for (List<ReferenceType> variableCandidates : candidatesByVariable.values()) {
        candidates.add(new TypeArgumentChooser(variableCandidates));
      }
      this.checkAfter = checkAfter;
      this.remainingChecks = maxChecks;
    }

    /**
     * Returns a substitution that extends the given substitution by instantiating {@code
     * parameters.get(index)} and the parameters after it, and that satisfies the bounds checked
     * after each of them, and that passes {@link #accept}.
     *
     * @param index the index in {@link #parameters} of the next type variable to instantiate
     * @param substitution a substitution that instantiates the parameters before {@code index}
     * @return an extending substitution that satisfies the bounds and passes {@link #accept}, or
     *     null if none was found
     */
    /*package*/ @Nullable Substitution search(int index, Substitution substitution) {
      if (index == parameters.size()) {
        return accept.test(substitution) ? substitution : null;
      }
      TypeVariable parameter = parameters.get(index);
      TypeArgumentChooser untried = new TypeArgumentChooser(candidates.get(index));
      while (!untried.isEmpty() && remainingChecks > 0) {
        ReferenceType candidate = untried.removeRandom();
        remainingChecks--;
        Substitution extended = substitution.extend(new Substitution(parameter, candidate));
        if (satisfiesBounds(checkAfter.get(index), extended)) {
          Substitution result = search(index + 1, extended);
          if (result != null) {
            return result;
          }
        }
      }
      return null;
    }
  }

  /**
   * Returns true if, for each type variable {@code X} that the given substitution instantiates, the
   * substitution's type for {@code X} is within the bounds of {@code X}. The check applies the
   * substitution to the bounds, which can mention other type variables.
   *
   * <p>For example, for {@code <K, V> Map<K, V> unmodifiableMap(Map<? extends K, ? extends V>)},
   * this returns false for a substitution that maps the capture of {@code ? extends K} to {@code
   * Integer} and maps {@code K} to {@code String}.
   *
   * @param substitution a substitution
   * @return true if each type in the substitution is within the bounds of its type variable
   */
  private static boolean satisfiesBounds(Substitution substitution) {
    return satisfiesBounds(new ArrayList<>(substitution.keySet()), substitution);
  }

  /**
   * Returns true if, for each of the given type variables {@code X}, the given substitution's type
   * for {@code X} is within the bounds of {@code X}. The check applies the substitution to the
   * bounds, which can mention other type variables.
   *
   * @param parameters type variables that {@code substitution} instantiates
   * @param substitution a substitution
   * @return true if the type of each of {@code parameters} is within its bounds
   */
  private static boolean satisfiesBounds(List<TypeVariable> parameters, Substitution substitution) {
    return new BoundsCheck(parameters).test(substitution);
  }

  /**
   * Returns the type variables that occur in the bounds of the given type variable.
   *
   * @param variable a type variable
   * @return the type variables that occur in the bounds of {@code variable}
   */
  private static List<TypeVariable> variablesInBounds(TypeVariable variable) {
    List<TypeVariable> result = new ArrayList<>(variable.getLowerTypeBound().getTypeParameters());
    result.addAll(variable.getUpperTypeBound().getTypeParameters());
    return result;
  }

  /**
   * Returns true if the given substitution instantiates every type variable in the bounds of the
   * given type variable.
   *
   * @param variable a type variable
   * @param substitution a substitution
   * @return true if {@code substitution} instantiates every type variable in the bounds of {@code
   *     variable}
   */
  private static boolean boundsAreInstantiated(TypeVariable variable, Substitution substitution) {
    for (TypeVariable variableInBounds : variablesInBounds(variable)) {
      if (!substitution.keySet().contains(variableInBounds)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if the given substitution instantiates each of its type variables within the
   * variable's bounds, for each type variable whose bounds the substitution instantiates.
   *
   * @param substitution a substitution
   * @return true if {@code substitution} instantiates each of its type variables within the
   *     variable's bounds, ignoring variables whose bounds it does not instantiate
   */
  private static boolean satisfiesInstantiatedBounds(Substitution substitution) {
    List<TypeVariable> checked = new ArrayList<>();
    for (TypeVariable variable : substitution.keySet()) {
      if (boundsAreInstantiated(variable, substitution)) {
        checked.add(variable);
      }
    }
    return new BoundsCheck(checked).test(substitution);
  }

  /**
   * Selects an instantiating substitution for the given list of type variables.
   *
   * @param typeParameters the type variables to be instantiated
   * @return a substitution instantiating the type variables; null if some type variable has no
   *     instantiating types
   * @see #selectSubstitution(List, Substitution)
   */
  private @Nullable Substitution selectSubstitution(List<TypeVariable> typeParameters) {
    return selectSubstitution(typeParameters, Substitution.EMPTY);
  }

  /**
   * Extends the given substitution by instantiations for the given list of type variables.
   *
   * @param typeParameters the type variables to be instantiated
   * @param substitution the substitution to extend
   * @return the substitution extended by instantiating type variables; null if any of the variables
   *     has no instantiating types
   */
  private @Nullable Substitution selectSubstitution(
      List<TypeVariable> typeParameters, Substitution substitution) {
    List<Substitution> substitutionList = extendingSubstitutions(typeParameters, substitution);
    if (substitutionList.isEmpty()) {
      return null;
    }
    return substitutionList.get(randomIndexFavoringComparable(substitutionList));
  }

  /**
   * Returns substitutions that extend the given substitution by instantiating the given type
   * parameters.
   *
   * <p>The result enumerates every combination of candidate types that satisfies the bounds of the
   * generic parameters (those whose bounds contain type variables) and of the parameters that occur
   * in their bounds. Each other parameter is independent: this method randomly selects one of its
   * candidate types, and every returned substitution maps the parameter to that type. So the result
   * varies from call to call. If {@code typeParameters} is empty, the result is a list that
   * contains only a copy of {@code substitution}.
   *
   * <p>This is package-private for testing.
   *
   * @param typeParameters the type parameters to be instantiated
   * @param substitution the substitution to be extended
   * @return the substitutions that extend {@code substitution}, or the empty list if some type
   *     parameter has no instantiating types
   */
  @SuppressWarnings("MixedMutabilityReturnType")
  /*package*/ List<Substitution> extendingSubstitutions(
      List<TypeVariable> typeParameters, Substitution substitution) {

    // Partition parameters based on whether they might have independent bounds:

    // parameters with generic bounds may be dependent on other parameters
    List<TypeVariable> genericParameters = new ArrayList<>(typeParameters.size());

    // parameters with nongeneric bounds that occur in the bounds of generic parameters
    List<TypeVariable> nongenericParameters = new ArrayList<>(typeParameters.size());

    // parameters with nongeneric bounds that occur in no bound of a generic parameter; they can be
    // selected independently.  (A nongeneric bound contains no type variables, so these occur in
    // no bound of any parameter.)
    List<TypeVariable> independentParameters = new ArrayList<>(typeParameters.size());

    for (TypeVariable variable : typeParameters) {
      if (variable.hasGenericBound()) {
        genericParameters.add(variable);
      }
    }
    for (TypeVariable variable : typeParameters) {
      if (!genericParameters.contains(variable)) {
        if (occursInBounds(variable, genericParameters)) {
          nongenericParameters.add(variable);
        } else {
          independentParameters.add(variable);
        }
      }
    }

    // Independently selects an instantiating type for each independent parameter, once.  Every
    // returned substitution extends this selection.  Selecting them first avoids enumerating the
    // substitutions for the generic parameters if some independent parameter has no candidates.

    // The given substitution, extended by the selection for the independent parameters.
    Substitution base = selectSubstitutionIndependently(independentParameters, substitution);
    if (base == null) {
      return Collections.emptyList();
    }

    // If any of the type variables has a generic bound, assumes there are dependencies and
    // enumerates all possible substitutions for the generic parameters and the parameters in their
    // bounds, and tests them.

    // The substitutions that this method returns.
    List<Substitution> result = new ArrayList<>();
    if (!genericParameters.isEmpty()) {
      // if there are type parameters with generic bounds
      if (!nongenericParameters.isEmpty()) {
        // if there are type parameters with non-generic bounds that are variables in
        // generic-bounded parameters

        Map<TypeVariable, List<ReferenceType>> nongenericCandidates =
            candidatesByVariable(nongenericParameters);
        if (nongenericCandidates == null) {
          return Collections.emptyList();
        }
        // The candidate types of a type variable do not depend on the substitution, so compute
        // them once rather than once per tuple.
        Map<TypeVariable, List<ReferenceType>> genericCandidates =
            candidatesByVariable(genericParameters);
        if (genericCandidates == null) {
          return Collections.emptyList();
        }
        List<TypeVariable> nongenericVariables = new ArrayList<>(nongenericCandidates.keySet());
        for (List<ReferenceType> tuple :
            iteratorToIterable(new CombinationIterator<>(nongenericCandidates.values()))) {
          // choose instantiating substitution for non-generic bounded parameters
          Substitution initialSubstitution = base.extend(nongenericVariables, tuple);
          // choose instantiation for parameters with generic bounds
          result.addAll(allSubstitutions(genericCandidates, initialSubstitution));
        }
      } else {
        // if no parameters with non-generic bounds, choose instantiation for parameters
        // with generic bounds
        Map<TypeVariable, List<ReferenceType>> genericCandidates =
            candidatesByVariable(genericParameters);
        if (genericCandidates == null) {
          return Collections.emptyList();
        }
        result = allSubstitutions(genericCandidates, base);
      }
    } else {
      result.add(base);
    }

    return result;
  }

  /**
   * Selects types independently for a list of type parameters, and extends the given substitution
   * by the substitution of the selected types for the parameters.
   *
   * <p>IMPORTANT: Should only be used for parameters that have non-generic bounds.
   *
   * @param parameters a list of independent type parameters
   * @param substitution the substitution to extend
   * @return the substitution extended by mapping given parameters to selected types; null, if there
   *     are no candidate types for some parameter
   */
  private @Nullable Substitution selectSubstitutionIndependently(
      List<TypeVariable> parameters, Substitution substitution) {
    List<ReferenceType> selectedTypes = new ArrayList<>(parameters.size());
    for (TypeVariable parameter : parameters) {
      List<ReferenceType> candidates = candidateTypes(parameter);
      if (candidates.isEmpty()) {
        Log.logPrintf(
            "TypeInstantiator.selectSubstitutionIndependently: No candidate types for %s%n",
            parameter);
        return null;
      }
      selectedTypes.add(new TypeArgumentChooser(candidates).removeRandom());
    }
    return substitution.extend(parameters, selectedTypes);
  }

  /**
   * The probability that {@link TypeArgumentChooser#removeRandom()} chooses among the comparable
   * candidates, rather than among all the candidates, and that {@link
   * #randomIndexFavoringComparable} chooses among the substitutions that map the most type
   * variables to comparable types.
   */
  private static final double COMPARABLE_PROBABILITY = 0.5;

  /**
   * Returns the index of a randomly chosen element of {@code substitutions}. With probability
   * {@link #COMPARABLE_PROBABILITY}, the choice is uniform among the substitutions that map the
   * most type variables to comparable types (see {@link #isComparable}). Otherwise, it is uniform
   * among all of {@code substitutions}. For example, if {@code substitutions} maps {@code K} to
   * {@code String} in some elements and to {@code Thread} in others, then the chosen element maps
   * {@code K} to {@code String} more often than a uniform choice would. So this method favors
   * comparable types as {@link TypeArgumentChooser} does, for type variables that are instantiated
   * together rather than one at a time.
   *
   * @param substitutions a non-empty list of substitutions
   * @return the index of an element of {@code substitutions}
   */
  private static int randomIndexFavoringComparable(List<Substitution> substitutions) {
    if (substitutions.size() == 1) {
      return 0;
    }
    if (!Randomness.weightedCoinFlip(COMPARABLE_PROBABILITY)) {
      // Choose uniformly among all the substitutions.
      return Randomness.nextRandomInt(substitutions.size());
    }
    // Choose uniformly among the substitutions that map the most type variables to comparable
    // types.
    // The indices of the elements of `substitutions` that map the most type variables to
    // comparable types.
    List<Integer> mostComparable = new ArrayList<>();
    int mostComparableCount = 0;
    for (int i = 0; i < substitutions.size(); i++) {
      int comparableCount = comparableCount(substitutions.get(i));
      if (comparableCount > mostComparableCount) {
        mostComparableCount = comparableCount;
        mostComparable.clear();
      }
      if (comparableCount == mostComparableCount) {
        mostComparable.add(i);
      }
    }
    return mostComparable.get(Randomness.nextRandomInt(mostComparable.size()));
  }

  /**
   * Returns the number of type variables that the given substitution maps to comparable types (see
   * {@link #isComparable}). A higher count is better, because many generic classes and methods can
   * do useful work only on values of comparable types (see {@link TypeArgumentChooser}).
   *
   * @param substitution a substitution
   * @return the number of type variables that {@code substitution} maps to comparable types
   */
  private static int comparableCount(Substitution substitution) {
    int result = 0;
    for (TypeVariable variable : substitution.keySet()) {
      ReferenceType type = substitution.get(variable);
      if (type != null && isComparable(type)) {
        result++;
      }
    }
    return result;
  }

  /**
   * Candidate type arguments for a type variable, from which {@link #removeRandom()} chooses and
   * removes one at a time. The choice favors comparable types (see {@link #isComparable}), because
   * many generic classes and methods, such as {@code TreeMap} and {@code Collections.sort}, can do
   * useful work only on values of such types.
   */
  private static final class TypeArgumentChooser {

    /** The remaining candidates that are comparable. */
    private final List<ReferenceType> comparable;

    /** The remaining candidates that are not comparable. */
    private final List<ReferenceType> notComparable;

    /**
     * Creates a chooser whose remaining candidates are the given candidates.
     *
     * @param candidates a list of candidate types
     */
    TypeArgumentChooser(List<ReferenceType> candidates) {
      this.comparable = new ArrayList<>();
      this.notComparable = new ArrayList<>();
      for (ReferenceType candidate : candidates) {
        (isComparable(candidate) ? comparable : notComparable).add(candidate);
      }
    }

    /**
     * Creates a chooser whose remaining candidates are those of the given chooser.
     *
     * @param other a chooser
     */
    TypeArgumentChooser(TypeArgumentChooser other) {
      this.comparable = new ArrayList<>(other.comparable);
      this.notComparable = new ArrayList<>(other.notComparable);
    }

    /**
     * Returns true if no candidates remain.
     *
     * @return true if no candidates remain
     */
    boolean isEmpty() {
      return comparable.isEmpty() && notComparable.isEmpty();
    }

    /**
     * Removes a randomly chosen candidate from the remaining candidates and returns it. With
     * probability {@link #COMPARABLE_PROBABILITY}, the choice is uniform among the remaining
     * comparable candidates, if there are any. Otherwise, it is uniform among all the remaining
     * candidates.
     *
     * @return the chosen candidate
     */
    ReferenceType removeRandom() {
      int index;
      if (!comparable.isEmpty() && Randomness.weightedCoinFlip(COMPARABLE_PROBABILITY)) {
        index = Randomness.nextRandomInt(comparable.size());
      } else {
        index = Randomness.nextRandomInt(comparable.size() + notComparable.size());
      }
      if (index < comparable.size()) {
        return swapRemove(comparable, index);
      } else {
        return swapRemove(notComparable, index - comparable.size());
      }
    }

    /**
     * Removes the element at the given index from the given list, by replacing it by the list's
     * last element, and returns it.
     *
     * @param list a list
     * @param index an index into {@code list}
     * @return the element that was at {@code index}
     */
    private static ReferenceType swapRemove(List<ReferenceType> list, int index) {
      ReferenceType result = list.get(index);
      list.set(index, list.get(list.size() - 1));
      list.remove(list.size() - 1);
      return result;
    }
  }

  /**
   * Returns true if values of {@code type} can be compared to one another: that is, if {@code type}
   * is a subtype of {@code Comparable<? super type>}. That is the bound that methods such as {@code
   * Collections.sort} and {@code Collections.max} require.
   *
   * <p>For example, {@code String} is comparable, but {@code Comparable<String>} is not, because a
   * {@code Comparable<String>} can be compared only to a {@code String}.
   *
   * @param type a type
   * @return true if {@code type} is a subtype of {@code Comparable<? super type>}
   */
  /*package-private*/ static boolean isComparable(ReferenceType type) {
    return isComparableCache.computeIfAbsent(type, TypeInstantiator::computeIsComparable);
  }

  /**
   * A cache for {@link #isComparable}. {@link #isComparable} examines each candidate type of a type
   * variable each time {@link TypeArgumentChooser} or {@link #randomIndexFavoringComparable}
   * chooses among candidates, and the candidate types are input types, so most calls are for types
   * that an earlier call has examined.
   */
  private static final Map<ReferenceType, Boolean> isComparableCache = new HashMap<>();

  /**
   * Returns true if values of the given type can be compared to one another. This is {@link
   * #isComparable}, without the cache.
   *
   * <p>Returns false if a generic signature that the test reads names a class that is absent at run
   * time or is malformed. Whether a type is comparable only ranks the candidate types, so such a
   * type is ranked as not comparable rather than stopping the choice among the candidates: for
   * {@code <U, T extends Marker<U>>}, a witness {@code Bad} for {@code U} whose interfaces cannot
   * be read does not prevent the choice of another candidate. The bounds are checked separately.
   *
   * @param type a type
   * @return true if {@code type} is a subtype of {@code Comparable<? super type>}
   */
  private static boolean computeIsComparable(ReferenceType type) {
    try {
      return computeIsComparableFromSignatures(type);
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      // GenericSignatureFormatError is a LinkageError.
      return false;
    }
  }

  /**
   * Returns true if values of the given type can be compared to one another; see {@link
   * #computeIsComparable}. Reads the generic signatures of the supertypes of {@code type}, which
   * can throw.
   *
   * @param type a type
   * @return true if {@code type} is a subtype of {@code Comparable<? super type>}
   */
  private static boolean computeIsComparableFromSignatures(ReferenceType type) {
    if (!(type instanceof ClassOrInterfaceType)) {
      return false;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    boolean hasWildcard = classType.hasWildcardArgument();
    if (hasWildcard) {
      // Computing a supertype of a type with a wildcard argument would substitute the wildcard for
      // a type parameter, which fails if the type parameter is the component type of an array type
      // in the supertype, as for `C<T> implements Comparable<T[]>`.  The subtype test below
      // computes supertypes too, as for `C<T> extends Base<T[]> implements Comparable<Base<T[]>>`.
      classType = classType.applyCaptureConversion();
    }
    InstantiatedType comparableSupertype =
        classType.getMatchingSupertype(JavaTypes.COMPARABLE_TYPE);
    if (comparableSupertype == null) {
      return false;
    }
    TypeArgument comparedArgument = comparableSupertype.getTypeArguments().get(0);
    if (!(comparedArgument instanceof ReferenceArgument)) {
      return false;
    }
    ReferenceType comparedType = ((ReferenceArgument) comparedArgument).getReferenceType();
    // One capture of a wildcard type does not show that two values of the wildcard type are
    // comparable to one another.  For `Ranked<T> implements Comparable<Ranked<T>>`, a Ranked<CAP>
    // is comparable to a Ranked<CAP>, but a Ranked<?> can be a Ranked<Integer> or a
    // Ranked<String>, which need not be comparable to one another.  If the compared type does not
    // mention a capture variable, then it is the same for every value of the wildcard type.
    if (hasWildcard && comparedType.hasCaptureVariable()) {
      return false;
    }
    return classType.isSubtypeOfOrEqualTo(comparedType);
  }

  /**
   * Returns true if the given type variable occurs in the bounds of any of the given type
   * variables.
   *
   * @param variable a type variable
   * @param variables type variables
   * @return true if {@code variable} occurs in the bounds of a variable in {@code variables}
   */
  private static boolean occursInBounds(TypeVariable variable, List<TypeVariable> variables) {
    for (TypeVariable v : variables) {
      if (variablesInBounds(v).contains(variable)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the substitutions that extend the given substitution by instantiating the given type
   * variables with a combination of their candidate types, and that satisfy the bounds of those
   * type variables.
   *
   * @param candidatesByVariable a map from each type variable to instantiate to its candidate types
   * @param initialSubstitution the substitution to be extended by new substitutions
   * @return the list of instantiating substitutions; may be empty. The list is fresh and clients
   *     may side-effect it.
   */
  private static List<Substitution> allSubstitutions(
      Map<TypeVariable, List<ReferenceType>> candidatesByVariable,
      Substitution initialSubstitution) {
    List<TypeVariable> parameters = new ArrayList<>(candidatesByVariable.keySet());
    BoundsCheck boundsCheck = new BoundsCheck(parameters);
    List<Substitution> substitutionList = new ArrayList<>();
    for (List<ReferenceType> tuple :
        iteratorToIterable(new CombinationIterator<>(candidatesByVariable.values()))) {
      Substitution substitution = initialSubstitution.extend(parameters, tuple);
      if (boundsCheck.test(substitution)) {
        substitutionList.add(substitution);
      }
    }
    return substitutionList;
  }

  /**
   * Returns a map from each of the given type variables to its {@link
   * #candidateTypes(TypeVariable)}. For example, for {@code [K, V]}, the result is {@code {K:
   * candidateTypes(K), V: candidateTypes(V)}}.
   *
   * @param parameters type variables
   * @return a map, whose keys are in the order of {@code parameters}, from each element of {@code
   *     parameters} to its candidate types, which are not empty; or null if some element of {@code
   *     parameters} has no candidate types
   */
  private @Nullable Map<TypeVariable, List<ReferenceType>> candidatesByVariable(
      List<TypeVariable> parameters) {
    Map<TypeVariable, List<ReferenceType>> result = new LinkedHashMap<>();
    for (TypeVariable parameter : parameters) {
      List<ReferenceType> candidates = candidateTypes(parameter);
      if (candidates.isEmpty()) {
        Log.logPrintf("No candidate types for %s%n", parameter);
        return null;
      }
      result.put(parameter, candidates);
    }
    return result;
  }

  /**
   * Returns the candidate types for the given type variable: the input types that are within its
   * bounds, ignoring any bound that mentions another type variable. A caller that instantiates the
   * other type variables must check the ignored bounds.
   *
   * @param parameter a type variable
   * @return the candidate types for {@code parameter}; a fresh list that the caller can modify
   */
  private List<ReferenceType> candidateTypes(TypeVariable parameter) {
    return candidateTypes(parameter, inputTypes);
  }

  /**
   * Returns the elements of the given types that are within the bounds of the given type variable,
   * as in {@link #candidateTypes(TypeVariable)}.
   *
   * @param parameter a type variable
   * @param types the types to choose from
   * @return the elements of {@code types} that are candidate types for {@code parameter}; a fresh
   *     list that the caller can modify
   */
  private static List<ReferenceType> candidateTypes(
      TypeVariable parameter, Collection<? extends Type> types) {
    ParameterBound lowerBound = getLowerBound(parameter);
    ParameterBound upperBound = getUpperBound(parameter);

    List<ReferenceType> typeList = new ArrayList<>(types.size());
    for (Type type : types) {
      if (type.isReferenceType()) {
        ReferenceType refType = (ReferenceType) type;
        Substitution substitution = new Substitution(parameter, refType);
        if (lowerBound.isLowerBound(refType, substitution)
            && upperBound.isUpperBound(refType, substitution)) {
          typeList.add(refType);
        }
      }
    }
    return typeList;
  }

  /**
   * Returns the upper bound of the given type variable that {@link #candidateTypes(TypeVariable)}
   * tests. If the bound mentions a type variable other than the given one, returns {@code Object}
   * instead.
   *
   * @param parameter a type variable
   * @return the upper bound of {@code parameter} if it mentions no other type variable, or {@code
   *     Object} otherwise
   */
  private static ParameterBound getUpperBound(TypeVariable parameter) {
    ParameterBound upperBound = parameter.getUpperTypeBound();
    List<TypeVariable> variablesInBound = upperBound.getTypeParameters();
    if (variablesInBound.stream().allMatch(parameter::equals)) {
      return upperBound;
    }
    return ParameterBound.forType(JavaTypes.OBJECT_TYPE);
  }

  /**
   * Returns the lower bound of the given type variable that {@link #candidateTypes(TypeVariable)}
   * tests. If the bound mentions a type variable other than the given one, returns {@link
   * JavaTypes#NULL_TYPE} instead.
   *
   * @param parameter a type variable
   * @return the lower bound of {@code parameter} if it mentions no other type variable, or {@link
   *     JavaTypes#NULL_TYPE} otherwise
   */
  private static ParameterBound getLowerBound(TypeVariable parameter) {
    ParameterBound lowerBound = parameter.getLowerTypeBound();
    List<TypeVariable> variablesInBound = lowerBound.getTypeParameters();
    if (variablesInBound.stream().allMatch(parameter::equals)) {
      return lowerBound;
    }
    return ParameterBound.forType(JavaTypes.NULL_TYPE);
  }
}
