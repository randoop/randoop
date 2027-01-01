package randoop.generation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.SIList;
import randoop.DummyVisitor;
import randoop.ExecutionOutcome;
import randoop.NormalExecution;
import randoop.condition.RandoopSpecificationError;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.DefaultReflectionPredicate;
import randoop.reflection.OperationExtractor;
import randoop.reflection.TypeInstantiator;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.sequence.SequenceCollection;
import randoop.test.DummyCheckGenerator;
import randoop.types.ArrayType;
import randoop.types.ClassOrInterfaceType;
import randoop.types.ParameterBound;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceBound;
import randoop.types.Type;
import randoop.types.TypeArgument;
import randoop.types.TypeTuple;
import randoop.types.WildcardArgument;
import randoop.util.DemandDrivenLog;
import randoop.util.Log;
import randoop.util.Randomness;

/**
 * Constructs inputs for types that some method in the SUT needs but is not returned by any SUT
 * method.
 *
 * <p>Randoop normally works bottom-up: it abandons a method call if inputs aren't available. This
 * top-down demand-driven approach gives different treatment to an input whose type is a
 * non-SUT-returned class.
 *
 * <p>Consider a class T that is not returned by any method or constructor declared in the SUT. When
 * an input of type T is needed, the demand-driven algorithm calls every accessible constructor or
 * static method in T that can produce T once (recursively building its inputs if needed, possibly
 * including values of non-SUT-parameter, non-SUT-returned classes). Those results form the
 * candidate set from which Randoop can choose.
 *
 * <p>This creator relies on {@link ComponentManager}, which holds the main {@link
 * SequenceCollection}, to fetch and store existing sequences. Whenever demand-driven needs to build
 * inputs, it queries the ComponentManager's sequence collection for reusable values and adds any
 * newly constructed sequences back into it.
 *
 * <p>TODO: Later, look for methods in every known class that produce T, not just in T itself. This
 * would be an extension of the GRT algorithm.
 *
 * <p>The main entry point is {@link #createSequencesForType}.
 *
 * <p>Definitions:
 *
 * <dl>
 *   <dt>SUT class
 *   <dd>A SUT class is a class that the user specified on the command line to be tested. SUT stands
 *       for "software under test".
 *   <dt>SUT-returned class
 *   <dd>a class that is the return type for some accessible method or constructor in the SUT.
 *   <dt>SUT-parameter class
 *   <dd>a class that is a formal parameter for some accessible method or constructor in the SUT.
 *   <dt>SUT-parameter-only class
 *   <dd>a SUT-parameter class that is not a SUT-returned class
 *   <dt>SUT-parameter-only-closure class
 *   <dd>either:
 *       <ul>
 *         <li>a SUT-parameter-only class, or
 *         <li>a closure-only class: is a formal parameter for some method in a
 *             SUT-parameter-only-closure class. Being a closure-only class does not imply the class
 *             is SUT-returned or SUT-parameter; it may be either, both, or neither. (TODO: after
 *             optimizing to skip exploring methods whose parameter values are already available
 *             from the main sequence collection, restrict this to non-SUT-returned parameters)
 *       </ul>
 *   <dt>non-instantiable class
 *   <dd>a class C that contains no method whose return type is C. (TODO: Later, permit
 *       instantiation via any method in a known class that produces C, not just methods in C
 *       itself. This would be an extension of the GRT algorithm.)
 * </dl>
 *
 * None of these subsumes the others. For example, there may be SUT classes that are not
 * SUT-returned, and there may be SUT-returned classes that are not SUT classes.
 *
 * <p>This class implements the "Detective" component from the ASE 2015 paper <a
 * href="https://people.kth.se/~artho/papers/lei-ase2015.pdf">"GRT: Program-Analysis-Guided Random
 * Testing" by Ma et al.</a>
 */
public class DemandDrivenInputCreator {
  /**
   * Randoop's main sequence collection or pool. It contains objects of SUT-returned classes. It
   * also contains objects of some SUT-parameter-only classes: those promoted after demand-driven
   * creation when their value will be used as an argument to a SUT operation (so normal generation
   * can reuse them). It never contains sequences whose result type is a closure-only class.
   *
   * <p>This is the same object as {@code gralComponents} in {@link ComponentManager}.
   */
  private final SequenceCollection sequenceCollection;

  /**
   * Secondary collection for sequences whose result type lies in the SUT-parameter-only-closure.
   *
   * <p>Whenever demand-driven input creation produces a SUT-parameter-only value that will be used
   * as an argument, that sequence is also copied into the main {@link #sequenceCollection} so it
   * can be reused by subsequent calls. The two collections intentionally overlap on such promoted
   * SUT-parameter-only sequences; closure-only sequences remain only here.
   *
   * <p>This separation is a performance optimization to prevent the main sequence collection from
   * growing too large with sequences that are not needed for SUT-returned classes.
   */
  private final SequenceCollection secondarySequenceCollection = new SequenceCollection();

  /**
   * All reference types visited during demand-driven producer discovery (per instance, cumulative).
   *
   * <p>A type is considered "visited" if its constructors or static methods were inspected as
   * potential producers, if it appeared as a parameter type of such a producer, or if a
   * demand-driven sequence casts a value to it. Being visited does not imply the class is
   * SUT-returned or SUT-parameter; it may be either, both, or neither. (TODO: Currently, visited
   * classes, other than those visited only because of a cast, are equivalent to
   * SUT-parameter-only-closure classes, but this will no longer hold after optimizing to skip
   * exploring methods whose parameter values are already available from the main sequence
   * collection.) Non-receiver types (primitive/void) are excluded. This set is therefore a superset
   * of all non-SUT classes referenced during demand-driven input creation.
   *
   * <p><strong>Purpose:</strong> Log the <em>non-SUT</em> subset of visited types to inform users
   * about external dependencies introduced by demand-driven input creation, which is an exception
   * to Randoop's usual contract of using only SUT classes.
   */
  private final Set<Type> visitedTypes = new HashSet<>();

  /**
   * A set of SUT types that are non-instantiable. This is used to avoid generating sequences
   * through {@link DemandDrivenInputCreator} for such types.
   */
  private final Set<Type> uninstantiableTypes = new LinkedHashSet<>();

  /**
   * Maps each type whose candidate producers (see {@link #getCandidateProducers}) were all unusable
   * at the type's most recent request to the value of {@link
   * SequenceCollection#getTypesModificationCount} at that request. For example, a generic producer
   * is not usable while the type instantiator cannot instantiate it from the types of the sequences
   * in {@link #sequenceCollection}. Unlike a type in {@link #uninstantiableTypes}, such a type is
   * retried, but only after those types change. A type is removed from this map when one of its
   * producers becomes usable.
   *
   * <p>Not retrying while the types are unchanged is a heuristic: the type instantiator makes
   * random choices, so a retry with the same types could succeed where the previous attempt failed.
   */
  private final Map<Type, Integer> typesWithoutUsableProducers = new HashMap<>();

  /**
   * A cache for {@link #getCandidateProducers}. The candidate producers of a type do not change
   * during a run.
   */
  private final Map<Type, List<TypedOperation>> candidateProducersCache = new HashMap<>();

  /**
   * A limit on the growth of types in a chain of types, each of which is a parameter type of a
   * producer of the previous one. Producer discovery does not seek producers of a type if the chain
   * that led to the type contains this many types that have the same runtime class as the type and
   * a smaller nesting depth, as {@code Box<String>} has a smaller nesting depth than {@code
   * Box<List<String>>}. Without a limit, producer discovery would not terminate for a constructor
   * such as {@code Box(Box<List<T>>)}, each of whose instantiations has a new parameter type.
   *
   * <p>The limit does not apply to types that do not grow, such as {@code Box<A>}, {@code Box<B>},
   * and {@code Box<C>}. There are only finitely many types of each nesting depth, so a chain of
   * them ends without a limit. However, there can be very many of them, so {@link
   * #MAX_PROCESSED_PER_CLASS} limits how many of them producer discovery processes.
   *
   * <p>The limit applies to each chain separately. If one chain reaches the limit, producer
   * discovery can seek producers of the type via another chain.
   */
  private static final int MAX_SMALLER_CHAINED_TYPES = 3;

  /**
   * The maximum number of times that one call to {@link #getProducers} processes a type that has a
   * given runtime class. Without this limit, producer discovery could take factorial time for a
   * constructor such as {@code P(P<B, A, C, D>, P<B, C, D, A>)} of class {@code P<A, B, C, D>},
   * because all the permutations of the type arguments have the same nesting depth.
   *
   * <p>The limit is per class, so that seeking many instantiations of one class does not prevent
   * producer discovery from seeking producers of other classes.
   */
  /*package*/ static final int MAX_PROCESSED_PER_CLASS = 50;

  /**
   * A predicate that determines what constructors/methods are accessible (e.g., {@code public}) to
   * be used during demand-driven input creation.
   */
  private final AccessibilityPredicate accessibility;

  /**
   * Constructs a new {@code DemandDrivenInputCreator} object.
   *
   * @param sequenceCollection the sequence collection used for generating input sequences. This
   *     should be the component sequence collection ({@code gralComponents} from {@link
   *     ComponentManager}), i.e., Randoop's full sequence collection.
   * @param accessibility decides which constructors/methods are callable from the generated test
   *     code
   */
  public DemandDrivenInputCreator(
      SequenceCollection sequenceCollection, AccessibilityPredicate accessibility) {
    this.sequenceCollection = sequenceCollection;
    this.accessibility = accessibility;
  }

  /**
   * Removes all sequences from the secondary sequence collection, so that sequences created before
   * the main sequence collection was cleared are not reintroduced into it. Retains the visited
   * types (which are reported for the whole run) and the uninstantiable types (which do not depend
   * on the contents of any sequence collection). Also retains the types without usable producers;
   * clearing the main sequence collection changes its types, so the next request for such a type
   * retries it.
   */
  public void clear() {
    secondarySequenceCollection.clear();
  }

  /**
   * Returns the set of visited types.
   *
   * @return the set of visited types
   */
  public Set<Type> getVisitedTypes() {
    return visitedTypes;
  }

  /**
   * Creates sequences to construct objects of the target type.
   *
   * <ol>
   *   <li>Finds constructors/methods in the target type that return the target type.
   *   <li>Calls each such producer method once.
   *       <ul>
   *         <li>Recursively creates all necessary inputs.
   *       </ul>
   *   <li>Returns sequences that produce objects of the target type.
   * </ol>
   *
   * This method has the following side effects:
   *
   * <ul>
   *   <li>Adds the returned sequences to the main sequence collection. Adds the returned sequences
   *       to the secondary sequence collection. This is the only way to add sequences to the
   *       secondary sequence collection.
   *   <li>Logs warnings and adds a target type to {@code uninstantiableTypes} set if the target
   *       type has no candidate producers. If the target type has candidate producers but none of
   *       them is usable now (e.g., a generic producer that cannot be instantiated from the types
   *       of the current sequences), records the target type in {@code typesWithoutUsableProducers}
   *       instead, so that a later call retries it once those types change.
   *   <li>Adds newly visited types to the {@code visitedTypes} set.
   * </ul>
   *
   * <p>For the detailed algorithm description, see the GRT paper.
   *
   * @param targetType the type of object to create. This type is SUT-parameter-only. This type
   *     might or might not be uninstantiable, but it has not yet been recorded as such.
   * @param exactTypeMatch if true, returns only sequences producing the exact requested type; if
   *     false, includes sequences producing subtypes of the requested type
   * @param onlyReceivers if true, returns only sequences usable as method call receivers; if false,
   *     returns all sequences regardless of receiver usability
   * @return a possibly empty list of sequences that produce objects of the target type. They are
   *     also added to the secondary sequence.
   */
  @RequiresNonNull("this.secondarySequenceCollection.sequenceMap")
  public SIList<Sequence> createSequencesForType(
      Type targetType, boolean exactTypeMatch, boolean onlyReceivers) {
    int typesModificationCount = sequenceCollection.getTypesModificationCount();
    Integer failedAtCount = typesWithoutUsableProducers.get(targetType);
    if (failedAtCount != null && failedAtCount == typesModificationCount) {
      // The type instantiator has the same types as at the last attempt, which found no usable
      // producer.
      return SIList.empty();
    }

    List<TypedOperation> producerMethods = getProducers(targetType);

    if (producerMethods.isEmpty()) {
      if (getCandidateProducers(targetType).isEmpty()) {
        Log.logPrintf(
            "Warning: No producer methods found for type %s. Cannot create values of this type.%n",
            targetType);
        // Track the types with no producers.
        uninstantiableTypes.add(targetType);
      } else {
        // A later call might succeed, once the type instantiator knows more types.  Log only the
        // first of consecutive failures.
        if (failedAtCount == null) {
          Log.logPrintf("No usable producer methods found yet for type %s.%n", targetType);
        }
        typesWithoutUsableProducers.put(targetType, typesModificationCount);
      }
      return SIList.empty();
    }
    typesWithoutUsableProducers.remove(targetType);

    // For each producer method, create a sequence if possible.
    for (TypedOperation producerMethod : producerMethods) {
      Sequence newSequence = getInputsAndGenSeq(producerMethod);
      if (newSequence != null) {
        // If the sequence is successfully executed, add it to the secondary sequenceCollection.
        executeAndAddToSecondaryPool(newSequence);
      }
    }

    // Note: At the beginning of this method, this call to `getSequencesForType()` would
    // return an empty list. It may or may not return a non-empty list at this point.
    // The lookup can return a sequence more than once: once for each of its active outputs whose
    // type matches, such as a `Base(Child, Child)` sequence for `Base` and twice for `Child`.
    // Deduplicate, so that each distinct sequence is added to the main collection (and counted by
    // `numSequencesAdded`) only once.
    // Deduplication within this call suffices only because
    // `SequenceCollection.getSequencesForType` calls this method only when the main collection has
    // no sequence for `targetType`.  The main collection holds each sequence that an earlier call
    // copied into it under the same types as the secondary collection does, so this lookup returns
    // no such sequence.  A client that calls this method twice for the same type, without that
    // check, adds the same sequences to the main collection twice.
    Set<Sequence> distinct = new LinkedHashSet<>();
    for (Sequence s :
        secondarySequenceCollection.getSequencesForType(
            targetType, exactTypeMatch, onlyReceivers, false)) {
      distinct.add(s);
    }
    SIList<Sequence> result = SIList.from(new ArrayList<>(distinct));

    sequenceCollection.addAll(result);
    return result;
  }

  /**
   * Returns constructors and methods within the target type that return objects of the target type.
   * May also return producers for their parameter types, recursively, up to the limits {@link
   * #MAX_SMALLER_CHAINED_TYPES} and {@link #MAX_PROCESSED_PER_CLASS}.
   *
   * @param targetType the return type of the operations to find. This type is a SUT-parameter-only
   *     type.
   * @return a list of {@code TypedOperation} instances, including both:
   *     <ul>
   *       <li>producers whose output is assignable to {@code targetType}, and
   *       <li>all new producers discovered recursively while inspecting and constructing the
   *           necessary parameter types.
   *     </ul>
   */
  private List<TypedOperation> getProducers(Type targetType) {
    List<TypedOperation> result = new ArrayList<>();
    // The worklist is used as a stack, not a queue.
    Deque<ChainedType> worklist = new ArrayDeque<>();
    // Maps each processed type to its producers.
    Map<Type, List<TypedOperation>> processed = new HashMap<>();
    // Maps each processed type to a map from a class to the least number of instantiations of the
    // class in any chain via which the type was processed.  A class that is not a key is absent
    // from at least one of those chains.
    Map<Type, Map<Class<?>, Integer>> leastCounts = new HashMap<>();
    // Maps a runtime class to the number of times that a type with that class was processed.
    Map<Class<?>, Integer> numProcessed = new HashMap<>();
    worklist.add(new ChainedType(targetType, null));

    while (!worklist.isEmpty()) {
      ChainedType current = worklist.remove();
      Type currentType = current.type;

      if (currentType.isNonreceiverType()) {
        continue;
      }

      List<TypedOperation> producers = processed.get(currentType);
      // `processed` and `leastCounts` have the same keys.
      Map<Class<?>, Integer> currentLeastCounts = leastCounts.get(currentType);
      if (producers != null
          && currentLeastCounts != null
          && !reduceCounts(currentLeastCounts, current.consumerCounts())) {
        // This chain is not less restrictive than those via which `currentType` was processed.
        continue;
      }

      Class<?> currentClass = currentType.getRuntimeClass();
      int numProcessedOfClass = numProcessed.getOrDefault(currentClass, 0);
      if (numProcessedOfClass >= MAX_PROCESSED_PER_CLASS) {
        DemandDrivenLog.logPrintf(
            "Not seeking producers of type %s, because of the limit for its class%n", currentType);
        continue;
      }
      numProcessed.put(currentClass, numProcessedOfClass + 1);

      if (producers == null) {
        // Find all constructors and methods that return an instance of the current type and are
        // accessible to Randoop.
        producers = new ArrayList<>();
        for (TypedOperation op : getCandidateProducers(currentType)) {
          TypedOperation producer = instantiateToProduce((TypedClassOperation) op, currentType);
          if (producer != null) {
            producers.add(producer);
          }
        }
        processed.put(currentType, producers);
        leastCounts.put(currentType, current.consumerCounts());
        result.addAll(producers);
      }

      // Add each parameter type of each producer for further processing.  If `currentType` was
      // already processed, then this chain might permit a parameter type that the others did not.
      for (TypedOperation producer : producers) {
        for (Type paramType : producer.getInputTypes()) {
          ChainedType param = new ChainedType(paramType, current);
          if (param.numSmallerConsumers() >= MAX_SMALLER_CHAINED_TYPES) {
            // Do not seek producers of `paramType` via this chain.  The operation is nonetheless
            // usable if a sequence collection contains a value of type `paramType`.
            if (!processed.containsKey(paramType)) {
              DemandDrivenLog.logPrintf(
                  "Not seeking producers of type %s as an input to %s%n", paramType, producer);
            }
            continue;
          }
          worklist.addFirst(param);
        }
      }
    }

    // Reverse so that producers for parameter types (dependencies) appear
    // before the producers that consume them (ensuring prerequisites come first).
    Collections.reverse(result);

    // Demand-driven input creation may call operations declared in non-SUT classes (guaranteed to
    // be on the classpath when running Randoop), which violates Randoop's invariant that only SUT
    // operations are used in test generation. Here, we log the classes (types) declaring each such
    // operation to notify users about dependencies on non-SUT classes.
    visitedTypes.addAll(processed.keySet());

    return result;
  }

  /**
   * Reduces each value in {@code leastCounts} to the corresponding value in {@code counts}, if that
   * is less. A class that is not a key in a map has the count 0.
   *
   * <p>Producer discovery processes a type again only if this method returns true. That happens
   * finitely many times for each type, because each time reduces a count. It does not happen for a
   * type that is already in its own chain, because the counts do not decrease along a chain.
   *
   * @param leastCounts the least counts so far; is side-effected by this method
   * @param counts the counts for a chain
   * @return true if this method reduced any count
   */
  private static boolean reduceCounts(
      Map<Class<?>, Integer> leastCounts, Map<Class<?>, Integer> counts) {
    boolean result = false;
    for (Map.Entry<Class<?>, Integer> entry : leastCounts.entrySet()) {
      int count = counts.getOrDefault(entry.getKey(), 0);
      if (count < entry.getValue()) {
        entry.setValue(count);
        result = true;
      }
    }
    return result;
  }

  /**
   * A type together with the chain of types that led producer discovery to it. A type can be in
   * multiple chains, because producers of multiple types can need it.
   */
  private static class ChainedType {

    /** The type. */
    final Type type;

    /**
     * The type that has a producer that needs {@link #type}, or null if {@link #type} is the target
     * type of producer discovery.
     */
    final @Nullable ChainedType consumer;

    /** The nesting depth of {@link #type}. */
    final int depth;

    /**
     * Creates a ChainedType.
     *
     * @param type a type
     * @param consumer the type that has a producer that needs {@code type}, or null if {@code type}
     *     is the target type of producer discovery
     */
    ChainedType(Type type, @Nullable ChainedType consumer) {
      this.type = type;
      this.consumer = consumer;
      this.depth = nestingDepth(type);
    }

    /**
     * Returns the number of types in the chain that led to this type that have the same runtime
     * class as this type and a smaller nesting depth.
     *
     * @return the number of smaller types of the same class in the chain that led to this type
     */
    int numSmallerConsumers() {
      Class<?> runtimeClass = type.getRuntimeClass();
      int result = 0;
      for (ChainedType t = consumer; t != null; t = t.consumer) {
        if (t.depth < depth && t.type.runtimeClassIs(runtimeClass)) {
          result++;
        }
      }
      return result;
    }

    /**
     * Returns the number of types of each runtime class in the chain that led to this type. Ignores
     * types whose nesting depth is 0, most of which are not generic and thus cannot grow.
     *
     * @return a new map from a runtime class to the number of types in the chain that led to this
     *     type that have that runtime class
     */
    Map<Class<?>, Integer> consumerCounts() {
      Map<Class<?>, Integer> result = new HashMap<>();
      for (ChainedType t = consumer; t != null; t = t.consumer) {
        if (t.depth > 0) {
          result.merge(t.type.getRuntimeClass(), 1, Integer::sum);
        }
      }
      return result;
    }
  }

  /**
   * Returns the nesting depth of {@code type}: the maximum number of type argument lists and array
   * dimensions that enclose any part of the type. For example, the nesting depth is 0 for {@code
   * String}, 1 for {@code List<String>} and {@code String[]}, and 2 for {@code List<String[]>} and
   * {@code List<? extends List<String>>}.
   *
   * @param type a type
   * @return the nesting depth of {@code type}
   */
  private static int nestingDepth(Type type) {
    if (type instanceof ArrayType) {
      return 1 + nestingDepth(((ArrayType) type).getComponentType());
    }
    if (!(type instanceof ClassOrInterfaceType)) {
      return 0;
    }
    int result = 0;
    for (TypeArgument argument : ((ClassOrInterfaceType) type).getTypeArgumentsWithEnclosing()) {
      int argumentDepth = 0;
      if (argument instanceof ReferenceArgument) {
        argumentDepth = nestingDepth(((ReferenceArgument) argument).getReferenceType());
      } else if (argument instanceof WildcardArgument) {
        ParameterBound bound = ((WildcardArgument) argument).getTypeBound();
        if (bound instanceof ReferenceBound) {
          argumentDepth = nestingDepth(((ReferenceBound) bound).getBoundType());
        }
      }
      result = Math.max(result, 1 + argumentDepth);
    }
    return result;
  }

  /**
   * Returns the candidate producers of the given type: the accessible constructors and static
   * methods that the type declares and that are generic or whose output type is assignable to the
   * type. A candidate producer is not necessarily usable: a generic one is usable only if the type
   * instantiator can instantiate it so that its output type is assignable to the type (see {@link
   * #instantiateToProduce}).
   *
   * @param type a type
   * @return the candidate producers of {@code type}
   */
  private List<TypedOperation> getCandidateProducers(Type type) {
    List<TypedOperation> result = candidateProducersCache.get(type);
    if (result == null) {
      List<TypedOperation> operations;
      try {
        operations =
            OperationExtractor.operations(
                type.getRuntimeClass(), new DefaultReflectionPredicate(), accessibility);
      } catch (RandoopSpecificationError e) {
        // No specifications are passed to OperationExtractor.operations, so it cannot fail on one.
        throw new RandoopBug("specification error for type " + type, e);
      }
      result = CollectionsPlume.filter(operations, (TypedOperation op) -> isProducer(op, type));
      candidateProducersCache.put(type, result);
    }
    return result;
  }

  /**
   * True iff `op` might produce an instance of `currentType` without needing a receiver: it is a
   * constructor or static method, and it is generic or its output type is assignable to {@code
   * currentType}.
   *
   * @param op the operation to check
   * @param currentType the type to produce
   * @return true if {@code op} is a candidate producer of {@code currentType}
   */
  private boolean isProducer(TypedOperation op, Type currentType) {
    // Only allow constructors and static methods (no receiver needed).
    if (!op.isConstructorCall() && !op.isStatic()) {
      return false;
    }
    // A generic operation might be instantiable so that its output is assignable to the goal type.
    return op.isGeneric() || currentType.isAssignableFrom(op.getOutputType());
  }

  /**
   * Returns the given operation, instantiated if it is generic or has wildcard types, if its output
   * type is assignable to the given type.
   *
   * @param op a constructor or static method
   * @param type the type for {@code op} to produce
   * @return {@code op}, instantiated if it is generic or has wildcard types, whose output type is
   *     assignable to {@code type}; or null if there is no such instantiation, none was found, or
   *     the type instantiator threw an exception
   * @see TypeInstantiator#instantiate(TypedClassOperation, Type)
   */
  private @Nullable TypedOperation instantiateToProduce(TypedClassOperation op, Type type) {
    // A generic operation, such as `static <T> Foo of(T x)`, is usable only after
    // instantiation, even if its output type (here, `Foo`) contains no type variable and is
    // already assignable to `type`:  no sequence has an input type such as `T`, so
    // `getInputsAndGenSeq` could never supply the operation's inputs.  If instantiation fails,
    // skip the operation.
    //
    // Also instantiate an operation whose types contain wildcards but no type variable, as in
    // `static Foo of(Box<?> b)`.  Instantiation replaces `Box<?>` by a `Box` type that is
    // already in the main sequence collection, and fails if there is none.  In that case, use
    // the operation uninstantiated:  it can use any `Box`, such as a `Box<String>` that the
    // worklist creates.
    //
    // If the type instantiator throws an exception, skip the operation, whether or not it is
    // generic.
    if (op.isGeneric() || op.hasWildcardTypes()) {
      TypedClassOperation instantiated;
      try {
        instantiated = sequenceCollection.getTypeInstantiator().instantiate(op, type);
      } catch (Throwable e) {
        TypeInstantiator.handleInstantiationException(op, e);
        DemandDrivenLog.logPrintf("Instantiation error for operation %s%n", op);
        return null;
      }
      if (instantiated == null) {
        DemandDrivenLog.logPrintf("Failed to instantiate operation %s%n", op);
      } else if (type.isAssignableFrom(instantiated.getOutputType())) {
        // The type arguments that the instantiation chose might have made the output type not
        // assignable to `type`; this test checks that they did not.
        return instantiated;
      }
      if (op.isGeneric()) {
        return null;
      }
    }
    return type.isAssignableFrom(op.getOutputType()) ? op : null;
  }

  /**
   * Creates a sequence that executes the given operation by finding sequences for its inputs.
   *
   * <p>Searches for appropriate input sequences in both the main and secondary sequence
   * collections. For each input type, randomly selects a compatible sequence from those available.
   *
   * @param typedOperation the producer for which to generate inputs and create a sequence
   * @return a sequence for the given operation, or {@code null} if some input cannot be found or
   *     source code cannot express the call
   */
  private @Nullable Sequence getInputsAndGenSeq(TypedOperation typedOperation) {
    TypeTuple inputTypes = typedOperation.getInputTypes();
    List<Sequence> inputSequences = new ArrayList<>();

    for (Type inputType : inputTypes) {
      Sequence chosen = getSequenceForType(inputType);
      if (chosen == null) {
        return null;
      }
      inputSequences.add(chosen);
    }

    // The indices of the statements in the final, combined sequence that will be used as inputs to
    // the typedOperation.
    List<Integer> inputIndices = new ArrayList<>();

    // Compute the indices of the input values within the final concatenated sequence.
    // Each input sequence contributes one value: its last statement produces an input
    // for the target operation. We record the absolute index of that statement by
    // tracking the cumulative offset of all preceding sequences.
    // TODO: Permit using earlier statements in each input sequence, not just the last one.
    int stmtOffset = 0;
    for (Sequence seq : inputSequences) {
      int size = seq.size();
      int stmtInSeq = size - 1;
      inputIndices.add(stmtOffset + stmtInSeq);
      stmtOffset += size;
    }

    // Create a sequence that calls `typedOperation` on the given inputs.
    Sequence result = Sequence.createSequence(typedOperation, inputSequences, inputIndices);
    return typedOperation.isExpressible(result.getInputs(result.size() - 1)) ? result : null;
  }

  /**
   * Returns one sequence that can serve as an input for {@code inputType}, or {@code null} if none.
   * Searches the main collection first, then the secondary. Requires exact type for primitives,
   * otherwise allows assignable types. Only considers the sequence's last statement output.
   *
   * @param inputType the type of input needed
   * @return a sequence producing a value of the required type, or null if none found
   */
  private @Nullable Sequence getSequenceForType(Type inputType) {
    boolean exactForPrimitives = inputType.isPrimitive();

    // Try main collection
    SIList<Sequence> candidates =
        sequenceCollection.getSequencesForType(inputType, exactForPrimitives, false, false);

    // Fallback to secondary if needed
    if (candidates.isEmpty()) {
      candidates =
          secondarySequenceCollection.getSequencesForType(
              inputType, exactForPrimitives, false, false);
      if (candidates.isEmpty()) {
        return null; // none anywhere
      }
    }

    // Filter by assignability of produced type (last statement).
    List<Sequence> compatible =
        CollectionsPlume.filter(
            candidates,
            (Sequence s) -> inputType.isAssignableFrom(s.getLastStatement().getOutputType()));
    if (compatible.isEmpty()) {
      return null;
    }

    // TODO: Uniform random selection now; swap for Randoop selection strategy later.
    return Randomness.randomMember(compatible);
  }

  /**
   * Executes a sequence. If it terminates normally and its output is non-null, adds it to the
   * secondary sequence collection. If {@link GenInputsAbstract#cast_to_run_time_type} is true and
   * {@link ExecutableSequence#castToRunTimeType} can cast the output to its run-time type, also
   * executes a second sequence that performs the cast. If the second sequence terminates normally
   * and its output is non-null, adds it to the secondary sequence collection and adds the run-time
   * type to {@code visitedTypes}.
   *
   * @param sequence the sequence to execute
   */
  @RequiresNonNull("this.secondarySequenceCollection.sequenceMap")
  private void executeAndAddToSecondaryPool(Sequence sequence) {
    ExecutableSequence executableSequence = new ExecutableSequence(sequence);
    if (!producesNonNull(executableSequence)) {
      return;
    }
    // Add the sequence without a cast even if the cast is possible.  A later execution of the
    // sequence might produce a value of a different run-time type, for which the cast fails.
    secondarySequenceCollection.add(sequence);
    // Execute the sequence that performs the cast before adding it, because the cast fails if the
    // run-time type of the value differs from one execution to the next.
    if (GenInputsAbstract.cast_to_run_time_type
        && executableSequence.castToRunTimeType(accessibility)
        && producesNonNull(executableSequence)) {
      secondarySequenceCollection.add(executableSequence.sequence);
      // The sequence names the run-time type, which might be a non-SUT class.
      visitedTypes.add(executableSequence.sequence.getLastVariable().getType());
    }
  }

  /**
   * Executes a sequence. Returns true if it terminates normally and its output is non-null.
   *
   * @param executableSequence the sequence to execute; is side-effected by this method
   * @return true if the sequence terminates normally and its output is non-null
   */
  private static boolean producesNonNull(ExecutableSequence executableSequence) {
    try {
      executableSequence.execute(new DummyVisitor(), new DummyCheckGenerator());
    } catch (Throwable e) {
      DemandDrivenLog.logPrintf(
          "Error executing the following sequence: %s%n", executableSequence.sequence);
      DemandDrivenLog.logStackTrace(e);
      return false;
    }
    ExecutionOutcome outcome = executableSequence.getResult(executableSequence.sequence.size() - 1);
    return outcome instanceof NormalExecution
        && ((NormalExecution) outcome).getRuntimeValue() != null;
  }

  /**
   * Returns the set of uninstantiable types. These are types that cannot be instantiated due to the
   * absence of producer methods, and no calls to {@link #createSequencesForType} could ever create
   * sequences of these types. Future calls to {@link #createSequencesForType} will not generate
   * sequences for these types.
   *
   * <p>This method exists only so that {@code GenTests} can print them for the user.
   *
   * @return an unmodifiable set of uninstantiable types
   */
  public Set<Type> getUninstantiableTypes() {
    return Collections.unmodifiableSet(uninstantiableTypes);
  }

  /**
   * Checks if the given type is uninstantiable, meaning it has no accessible producer methods that
   * create instances of it.
   *
   * @param type the type to check
   * @return true if the type is uninstantiable, false otherwise
   */
  public boolean isUninstantiableType(Type type) {
    return uninstantiableTypes.contains(type);
  }
}
