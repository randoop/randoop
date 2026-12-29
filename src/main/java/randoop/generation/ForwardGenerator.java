package randoop.generation;

import java.lang.reflect.AccessibleObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.ToLongFunction;
import org.checkerframework.checker.initialization.qual.UnknownInitialization;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.MapsP;
import org.plumelib.util.SIList;
import org.plumelib.util.StringsPlume;
import org.plumelib.util.SystemPlume;
import randoop.Globals;
import randoop.NormalExecution;
import randoop.SubTypeSet;
import randoop.condition.RandoopSpecificationError;
import randoop.generation.literaltfidf.LiteralStatistics;
import randoop.generation.literaltfidf.ScopeToLiteralStatistics;
import randoop.generation.literaltfidf.TfIdfSelector;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.operation.NonreceiverTerm;
import randoop.operation.Operation;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.RandoopInstantiationError;
import randoop.reflection.TypeInstantiator;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.sequence.SequenceExceptionError;
import randoop.sequence.Statement;
import randoop.sequence.Value;
import randoop.sequence.VarAndSeq;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.InstantiatedType;
import randoop.types.JDKTypes;
import randoop.types.JavaTypes;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.util.Log;
import randoop.util.MultiMap;
import randoop.util.Randomness;

/** Randoop's forward, component-based generator. */
public class ForwardGenerator extends AbstractGenerator {

  /**
   * The sequences created since the component set was last cleared (or since generation started),
   * including sequences that were executed and then discarded. Randoop does not create a sequence
   * in this set again. A sequence that was created before the last clear can be created again, to
   * rebuild the component set, but is not output as a test again.
   *
   * <p>Clearing the component set also clears this set, so that the memory for the sequences can be
   * reclaimed.
   *
   * <p>This is ordered by creation, to allow for flaky test history collection in {@link
   * randoop.main.GenTests#printSequenceExceptionError(AbstractGenerator, SequenceExceptionError)}.
   */
  private LinkedHashSet<Sequence> sequencesSinceClear = new LinkedHashSet<>();

  /**
   * The number of sequences created, including sequences that were executed and then discarded. A
   * sequence that is created again after a clear is counted again.
   */
  private int numSequencesCreated = 0;

  /**
   * The parameterless operations that have been removed from {@link #operations} since the
   * component set was last cleared. Clearing the component set discards their results, so it
   * restores them to {@link #operations}.
   */
  private final List<TypedOperation> removedParameterlessOperations = new ArrayList<>();

  /**
   * The number of generated sequences in the component set (as counted by {@link
   * ComponentManager#numGeneratedSequences}) immediately after it was last cleared, or -1 if it has
   * never been cleared. If the count still has this value, then the component set has not changed
   * since the last clear, and clearing it again would only discard the duplicate tracking in {@link
   * #sequencesSinceClear} and restore {@link #removedParameterlessOperations}.
   */
  private int numComponentsAfterClear = -1;

  /**
   * The memory, in bytes, that Randoop used immediately after the last clear of the component set,
   * if {@link #step} performed that clear because memory was low; otherwise 0. A clear cannot free
   * memory that something other than the generator's sequence data holds, such as the tests that
   * Randoop has already generated, so this value can exceed {@link GenInputsAbstract#clear_memory}.
   * {@link #step} clears for low memory again only when the memory in use exceeds this value by
   * {@link #clearMemoryMargin}, so that Randoop does not clear on every step when a clear frees
   * little memory.
   */
  private long usedMemoryAfterClear = 0;

  /**
   * The function that returns the memory, in bytes, that Randoop uses. If its argument is true, the
   * function first runs the garbage collector. A test can replace this function to simulate memory
   * use.
   */
  ToLongFunction<Boolean> usedMemory = SystemPlume::usedMemory;

  /**
   * The methods and constructors that are side-effect-free. This contains reflective objects rather
   * than operations because operations that call the same method can differ in their declaring
   * types and type arguments.
   */
  private final Set<AccessibleObject> sideEffectFreeMethods;

  /**
   * Set and used only if {@link GenInputsAbstract#debug_checks}==true. This contains the same
   * components as {@link #sequencesSinceClear}, in the same order, but stores them as strings
   * obtained via the toCodeString() method.
   */
  private final List<String> allsequencesAsCode = new ArrayList<>();

  /**
   * Set and used only if {@link GenInputsAbstract#debug_checks}==true. This contains the same
   * components as {@link #sequencesSinceClear}, in the same order, but can be accessed by index.
   */
  private final List<Sequence> allsequencesAsList = new ArrayList<>();

  /** How to select sequences as input for creating new sequences. */
  private final InputSequenceSelector inputSequenceSelector;

  /** How to select the method to use for creating a new sequence. */
  private final TypedOperationSelector operationSelector;

  /**
   * If {@link GenInputsAbstract#literal_tfidf} is true, this map stores TfIdfSelectors for each
   * scope, used to select literals from the component manager's literal statistics. A scope is a
   * type, package, or {@code ScopeToLiteralStatistics#ALL_SCOPE}.
   */
  private @MonotonicNonNull Map<@Nullable Object, TfIdfSelector> scopeToTfIdfSelectors;

  /**
   * Create a forward generator.
   *
   * @param operations list of operations under test
   * @param sideEffectFreeMethods side-effect-free methods
   * @param limits limits for generation, after which the generator will stop
   * @param componentManager stores previously-generated sequences
   * @param classesUnderTest set of classes under test
   */
  public ForwardGenerator(
      List<TypedOperation> operations,
      Set<TypedOperation> sideEffectFreeMethods,
      GenInputsAbstract.Limits limits,
      ComponentManager componentManager,
      Set<ClassOrInterfaceType> classesUnderTest) {
    this(
        operations,
        sideEffectFreeMethods,
        limits,
        componentManager,
        /* stopper= */ null,
        classesUnderTest);
  }

  /**
   * Create a forward generator.
   *
   * @param operations list of methods under test
   * @param sideEffectFreeMethods side-effect-free methods
   * @param limits limits for generation, after which the generator will stop
   * @param componentManager container for sequences that are used to generate new sequences
   * @param stopper determines when the test generation process should conclude. Can be null.
   * @param classesUnderTest the classes that are under test
   */
  public ForwardGenerator(
      List<TypedOperation> operations,
      Set<TypedOperation> sideEffectFreeMethods,
      GenInputsAbstract.Limits limits,
      ComponentManager componentManager,
      @Nullable IStopper stopper,
      Set<ClassOrInterfaceType> classesUnderTest) {
    super(operations, limits, componentManager, stopper);

    this.sideEffectFreeMethods = new HashSet<>(MapsP.mapCapacity(sideEffectFreeMethods.size()));
    for (TypedOperation op : sideEffectFreeMethods) {
      AccessibleObject reflectionObject = op.getOperation().getReflectionObject();
      if (reflectionObject != null) {
        this.sideEffectFreeMethods.add(reflectionObject);
      }
    }

    switch (GenInputsAbstract.method_selection) {
      case UNIFORM:
        this.operationSelector = new UniformRandomMethodSelection(operations);
        break;
      case BLOODHOUND:
        this.operationSelector = new Bloodhound(operations, classesUnderTest);
        break;
      default:
        throw new Error("Unhandled method_selection: " + GenInputsAbstract.method_selection);
    }

    switch (GenInputsAbstract.input_selection) {
      case ORIENTEERING:
        inputSequenceSelector =
            // The argument is the sequences *so far*, probably just literals and seeds.
            new OrienteeringSelection(componentManager.getAllGeneratedSequences());
        break;
      case SMALL_TESTS:
        inputSequenceSelector = new SmallTestsSequenceSelection();
        break;
      case UNIFORM:
        inputSequenceSelector = new UniformRandomSequenceSelection();
        break;
      default:
        throw new Error("Unhandled --input-selection: " + GenInputsAbstract.input_selection);
    }

    if (GenInputsAbstract.literal_tfidf) {
      assert scopeToTfIdfSelectors == null;
      scopeToTfIdfSelectors = new HashMap<>();
    }

    if (GenInputsAbstract.grt_fuzzing) {
      // https://github.com/typetools/checker-framework/issues/8455
      @SuppressWarnings({
        "allcheckers:redundant.anno", // CF bug on lambda parameter `op`, on incremental compiles
        "allcheckers:unneeded.suppression" // that bug does not occur on full compiles
      })
      Set<TypedOperation> sideEffectingMethods =
          new HashSet<>(CollectionsPlume.filter(allOperations, op -> !isSideEffectFree(op)));
      GrtObjectFuzzer.getInstance()
          .initialize(sideEffectingMethods, this.componentManager, this.inputSequenceSelector);
    }
  }

  /**
   * Returns true if {@code op} invokes a side-effect-free method or constructor.
   *
   * @param op an operation
   * @return true if {@code op} invokes a side-effect-free method or constructor
   */
  private boolean isSideEffectFree(
      @UnknownInitialization(ForwardGenerator.class) ForwardGenerator this, TypedOperation op) {
    AccessibleObject reflectionObject = op.getOperation().getReflectionObject();
    return reflectionObject != null && sideEffectFreeMethods.contains(reflectionObject);
  }

  /**
   * Take action based on the given {@link Sequence} that was classified as a regression test.
   *
   * @param sequence the new sequence that was classified as a regression test
   */
  @Override
  public void newRegressionTestHook(Sequence sequence) {
    operationSelector.newRegressionTestHook(sequence);
  }

  /** Removes all generated sequences from the component set, retaining seeds and literals. */
  void clearComponents() {
    componentManager.clearGeneratedSequences();
    sequencesSinceClear = new LinkedHashSet<>();
    allsequencesAsCode.clear();
    allsequencesAsList.clear();
    operations.addAll(removedParameterlessOperations);
    removedParameterlessOperations.clear();
    inputSequenceSelector.componentsCleared(componentManager.getRetainedSequences());
    numComponentsAfterClear = componentManager.numGeneratedSequences();
    usedMemoryAfterClear = 0;
  }

  /**
   * Returns the amount by which the memory in use must exceed {@link #usedMemoryAfterClear} before
   * {@link #step} clears the component set for low memory again.
   *
   * @return the margin, in bytes: a tenth of {@link GenInputsAbstract#clear_memory}
   */
  private static long clearMemoryMargin() {
    return GenInputsAbstract.clear_memory / 10;
  }

  /**
   * Returns the selector that chooses input sequences. For use by tests.
   *
   * @return the selector that chooses input sequences
   */
  InputSequenceSelector getInputSequenceSelector() {
    return inputSequenceSelector;
  }

  @Override
  public @Nullable ExecutableSequence step() throws RandoopSpecificationError {

    final int nanoPerMilli = 1_000_000;
    final long nanoPerOne = 1_000_000_000L;
    // 1 second, in nanoseconds
    final long timeWarningLimitNanos = 1 * nanoPerOne;

    long startTimeNanos = System.nanoTime();

    // A clear discards duplicate tracking and restores removed parameterless operations, so a
    // clear that frees little memory causes Randoop to re-execute sequences for little benefit.
    // Therefore, a clear for reaching --clear requires that the component set has changed since
    // the last clear.  A clear for low memory requires that the memory in use has grown by a
    // margin since the last low-memory clear; that growth includes all the data that a clear
    // discards, such as the record of the sequences created since the last clear and the input
    // selector's data about them.
    int numComponents = componentManager.numGeneratedSequences();
    boolean componentsChanged = numComponents != numComponentsAfterClear;
    long memoryLimit =
        Math.max(GenInputsAbstract.clear_memory, usedMemoryAfterClear + clearMemoryMargin());
    if (componentsChanged && numComponents >= GenInputsAbstract.clear) {
      clearComponents();
    } else if (usedMemory.applyAsLong(false) > memoryLimit
        && usedMemory.applyAsLong(true) > memoryLimit) {
      clearComponents();
      usedMemoryAfterClear = usedMemory.applyAsLong(true);
    }

    ExecutableSequence eSeq = createNewUniqueSequence();

    if (eSeq == null) {
      long gentimeNanos = System.nanoTime() - startTimeNanos;
      if (gentimeNanos > timeWarningLimitNanos) {
        System.out.printf(
            "%nLong generation time %d msec for null sequence.%n", gentimeNanos / nanoPerMilli);
      }
      return null;
    }

    sequencesSinceClear.add(eSeq.sequence);
    numSequencesCreated++;
    randoopConsistencyTest2(eSeq.sequence);

    if (GenInputsAbstract.dontexecute) {
      this.componentManager.addGeneratedSequence(eSeq.sequence);
      long gentimeNanos = System.nanoTime() - startTimeNanos;
      if (gentimeNanos > timeWarningLimitNanos) {
        System.out.printf("%nLong generation time %d msec for%n", gentimeNanos / nanoPerMilli);
        System.out.println(eSeq.sequence);
      }
      return null;
    }

    setCurrentSequence(eSeq.sequence);

    long gentimeNanos1 = System.nanoTime() - startTimeNanos;

    // Useful for debugging non-terminating sequences.
    // System.out.printf("step() is considering: %n%s%n%n", eSeq.sequence);

    eSeq.execute(executionVisitor, checkGenerator);

    // Dynamic type casting permits calling methods that do not exist on the declared type.
    if (GenInputsAbstract.cast_to_run_time_type && eSeq.isNormalExecution()) {
      boolean eSeqCasted = eSeq.castToRunTimeType(componentManager.getAccessibility());

      // Re-execute the sequence after applying dynamic type casting.
      if (eSeqCasted) {
        setCurrentSequence(eSeq.sequence);
        eSeq.execute(executionVisitor, checkGenerator);
      }
    }

    startTimeNanos = System.nanoTime(); // reset start time.

    inputSequenceSelector.createdExecutableSequence(eSeq);

    determineActiveIndices(eSeq);

    if (eSeq.sequence.hasActiveFlags()) {
      componentManager.addGeneratedSequence(eSeq.sequence);
    }

    long gentimeNanos2 = System.nanoTime() - startTimeNanos;

    eSeq.gentimeNanos = gentimeNanos1 + gentimeNanos2;

    if (eSeq.gentimeNanos > timeWarningLimitNanos) {
      System.out.printf(
          "Long generation time %d msec (= %d + %d) for%n",
          eSeq.gentimeNanos / nanoPerMilli,
          gentimeNanos1 / nanoPerMilli,
          gentimeNanos2 / nanoPerMilli);
      System.out.println(eSeq.sequence);
    }
    if (eSeq.exectime > 10 * timeWarningLimitNanos) {
      System.out.printf("Long execution time %d sec for%n", eSeq.exectime / nanoPerOne);
      System.out.println(eSeq.sequence);
    }

    // A sequence that was output as a test before the component set was last cleared is not output
    // again, unless it now reveals a failure and was not output as an error-revealing test.  Such a
    // sequence behaves nondeterministically, so report it rather than discarding the failure.
    if (outputSequences.contains(eSeq.sequence)
        && !(eSeq.hasFailure() && !outputErrorSequences.contains(eSeq.sequence))) {
      return null;
    }
    return eSeq;
  }

  /**
   * {@inheritDoc}
   *
   * <p>This implementation returns the sequences generated since the component set was last
   * cleared, in the order they were created.
   */
  @Override
  public Set<Sequence> getAllSequences() {
    return this.sequencesSinceClear;
  }

  /**
   * Determines what indices in the given sequence are active. (Actually, sets some indices as not
   * active, since the default is that every index is active.)
   *
   * <p>An active index i means that the i-th method call creates an interesting/useful value that
   * can be used as an input to a larger sequence; inactive indices are never used as inputs. The
   * SequenceCollection to which the given sequences is added only considers the active indices when
   * deciding whether the sequence creates values of a given type.
   *
   * <p>In addition to determining active indices, this method determines if any primitive values
   * created during execution of the sequence are new values not encountered before. Such values are
   * added to the component manager so they can be used during subsequent generation attempts.
   *
   * @param seq the sequence, all of whose indices are initially marked as active
   */
  private void determineActiveIndices(ExecutableSequence seq) {

    if (seq.hasNonExecutedStatements()) {
      Log.logPrintf("Sequence has non-executed statements: excluding from extension pool.%n");
      Log.logPrintf(
          "Non-executed statement: %s%n", seq.statementToCodeString(seq.getNonExecutedIndex()));
      seq.sequence.clearAllActiveFlags();
      return;
    }

    if (seq.hasFailure()) {
      Log.logPrintf("Sequence has failure: excluding from extension pool.%n");
      Log.logPrintf("Failing sequence: %s%n", seq.toCodeString());
      seq.sequence.clearAllActiveFlags();
      return;
    }

    if (seq.hasInvalidBehavior()) {
      Log.logPrintf(
          "Sequence has invalid behavior (%s): excluding from extension pool.%n", seq.getChecks());
      Log.logPrintf("Invalid sequence: %s%n", seq.toCodeString());
      seq.sequence.clearAllActiveFlags();
      return;
    }

    if (!seq.isNormalExecution()) {
      int i = seq.getNonNormalExecutionIndex();
      Log.logPrintf(
          "Excluding from extension pool due to exception or failure in statement %d%n", i);
      Log.logPrintf("  Statement: %s%n", seq.statementToCodeString(i));
      Log.logPrintf("  Result: %s%n", seq.getResult(i));
      seq.sequence.clearAllActiveFlags();
      return;
    }

    if (!Value.lastValueSizeOk(seq)) {
      int i = seq.sequence.statements.size() - 1;
      Log.logPrintf(
          "Excluding from extension pool due to value too large in last statement %d%n", i);
      Log.logPrintf("  Statement: %s%n", seq.statementToCodeString(i));
      seq.sequence.clearAllActiveFlags();
      return;
    }

    // Clear the active flags of some statements
    for (int i = 0; i < seq.sequence.size(); i++) {

      // If there is no return value, clear its active flag.
      // Cast succeeds because of isNormalExecution clause earlier in this method.
      NormalExecution e = (NormalExecution) seq.getResult(i);
      Object runtimeValue = e.getRuntimeValue();
      if (runtimeValue == null) {
        Log.logPrintf("Making index " + i + " inactive (value is null)%n");
        seq.sequence.clearActiveFlag(i);
        continue;
      }

      Class<?> objectClass = runtimeValue.getClass();

      // If it is a call to a side-effect-free method that returns an immutable value,
      // clear the active flag of its receiver and arguments. (This method doesn't side
      // effect the receiver or any argument, so Randoop should use some other shorter
      // sequence that produces the value.) If the result is mutable, then it might be a
      // view of an input, as for `Map.keySet()`. Randoop should continue to use the
      // inputs, because a later statement can change an input by changing the result.
      Sequence stmts = seq.sequence;
      Statement stmt = stmts.statements.get(i);
      boolean isSideEffectFree = stmt.isMethodCall() && isSideEffectFree(stmt.getOperation());
      Log.logPrintf("isSideEffectFree => %s for %s%n", isSideEffectFree, stmt);
      if (isSideEffectFree && NonreceiverTerm.isNonreceiverType(objectClass)) {
        List<Integer> inputVars = stmts.getInputsAsAbsoluteIndices(i);
        for (Integer inputIndex : inputVars) {
          seq.sequence.clearActiveFlag(inputIndex);
        }
      }

      // If it is an array that is too long, clear its active flag.
      if (objectClass.isArray() && !Value.arrayLengthOk(runtimeValue)) {
        seq.sequence.clearActiveFlag(i);
        continue;
      }

      // If its runtime value is a primitive value, clear its active flag,
      // and if the value is new, add a sequence corresponding to that value.
      // This yields shorter tests than using the full sequence that produced
      // the value.
      if (NonreceiverTerm.isNonreceiverType(objectClass) && !objectClass.equals(Class.class)) {
        Log.logPrintf("Making index " + i + " inactive (value is a primitive)%n");
        seq.sequence.clearActiveFlag(i);

        boolean looksLikeObjToString =
            (runtimeValue instanceof String)
                && Value.looksLikeObjectToString((String) runtimeValue);
        boolean tooLongString =
            (runtimeValue instanceof String) && !Value.escapedStringLengthOk((String) runtimeValue);
        if (runtimeValue instanceof Double && Double.isNaN((double) runtimeValue)) {
          runtimeValue = Double.NaN; // canonicalize NaN value
        }
        if (runtimeValue instanceof Float && Float.isNaN((float) runtimeValue)) {
          runtimeValue = Float.NaN; // canonicalize NaN value
        }
        if (!looksLikeObjToString && !tooLongString) {
          componentManager.addPrimitiveValueIfNew(runtimeValue);
        }
        continue;
      }

      Log.logPrintf("Making index " + i + " active.%n");
    }
  }

  /**
   * Tries to create a new sequence. If the sequence is new (not already in the specified component
   * manager), then adds it to the manager's sequences.
   *
   * <p>This method returns null if:
   *
   * <ul>
   *   <li>it selects an operation but cannot generate inputs for the operation
   *   <li>it creates too large a method
   *   <li>it creates a sequence that it already created since the component set was last cleared
   * </ul>
   *
   * This method modifies the list of operations that represent the set of methods under tests.
   * Specifically, if the selected operation used for creating a new and unique sequence is a
   * parameterless operation (a static constant method or no-argument constructor) it is removed
   * from the list of operations. Such a method will return the same thing every time it is invoked
   * (unless it's nondeterministic, but Randoop should not be run on nondeterministic methods). Once
   * invoked, its result is in the pool and there is no need to call the operation again and so we
   * will remove it from the list of operations, until the component set is cleared.
   *
   * @return a new sequence, or null
   */
  private @Nullable ExecutableSequence createNewUniqueSequence() {

    Log.logPrintf("-------------------------------------------%n");
    if (Log.isLoggingOn()) {
      Log.logPrintln(
          "Memory used: " + StringsPlume.abbreviateNumber(SystemPlume.usedMemory(false)));
    }

    if (this.operations.isEmpty()) {
      return null;
    }

    // Select the next operation to use in constructing a new sequence.
    TypedOperation operation = operationSelector.selectOperation();
    Log.logPrintf("Selected operation: %s%n", operation);

    if (operation.isGeneric() || operation.hasWildcardTypes()) {
      try {
        operation =
            componentManager.getTypeInstantiator().instantiate((TypedClassOperation) operation);
      } catch (Throwable e) {
        TypeInstantiator.handleInstantiationException(operation, e);
        operationHistory.add(operation, OperationOutcome.SEQUENCE_DISCARDED);
        Log.logPrintf("Sequence discarded: operation %s%n", operation);
        return null;
      }
      if (operation == null) { // failed to instantiate generic
        Log.logPrintf("Failed to instantiate generic operation%n", operation);
        return null;
      }
    }

    // add flags here
    InputsAndSuccessFlag inputs;
    try {
      inputs = selectInputs(operation);
    } catch (RandoopInstantiationError e) {
      // Demand-driven input creation failed to instantiate a producer of an input, or the object
      // fuzzer failed to instantiate an operation.
      throw e;
    } catch (Throwable e) {
      if (GenInputsAbstract.fail_on_generation_error) {
        throw new RandoopGenerationError(operation, e);
      } else {
        operationHistory.add(operation, OperationOutcome.SEQUENCE_DISCARDED);
        Log.logPrintf("Sequence discarded: Error selecting inputs for operation: %s%n", operation);
        Log.logStackTrace(e);
        System.out.println("Error selecting inputs for operation: " + operation);
        e.printStackTrace(System.out);
        return null;
      }
    }

    if (!inputs.success) {
      operationHistory.add(operation, OperationOutcome.NO_INPUTS_FOUND);
      Log.logPrintf("Failed to find inputs for operation: %s%n", operation);
      return null;
    }

    Sequence concatSeq = Sequence.concatenate(inputs.sequences);

    // Figure out input variables.
    List<Variable> inputVars = CollectionsPlume.mapList(concatSeq::getVariable, inputs.indices);

    if (!operation.isExpressible(inputVars)) {
      operationHistory.add(operation, OperationOutcome.SEQUENCE_DISCARDED);
      return null;
    }

    Sequence newSequence = concatSeq.extend(operation, inputVars);

    // With .1 probability, do a "repeat" heuristic.
    if (GenInputsAbstract.repeat_heuristic && Randomness.nextRandomInt(10) == 0) {
      int times = Randomness.nextRandomInt(100);
      newSequence = repeat(newSequence, operation, times);
      Log.logPrintf("repeat-heuristic>>> %s %s%n", times, newSequence.toCodeString());
    }

    // A parameterless operation (a static constant method or no-argument constructor) returns the
    // same thing every time it is invoked. Since we have just invoked it, its result will be in the
    // pool until the pool is cleared.
    // There is no need to call this operation again, so remove it from the list of operations.
    if (operation.getInputTypes().isEmpty() && operations.remove(operation)) {
      operationHistory.add(operation, OperationOutcome.REMOVED);
      removedParameterlessOperations.add(operation);
    }

    // Discard if sequence is larger than size limit
    if (newSequence.size() > GenInputsAbstract.maxsize) {
      operationHistory.add(operation, OperationOutcome.SEQUENCE_DISCARDED);
      Log.logPrintf(
          "Sequence discarded: size %d exceeds maximum allowed size %d%n",
          newSequence.size(), GenInputsAbstract.maxsize);
      return null;
    }

    randoopConsistencyTests(newSequence);

    // Discard if sequence was already created since the component set was last cleared.
    if (sequencesSinceClear.contains(newSequence)) {
      operationHistory.add(operation, OperationOutcome.SEQUENCE_DISCARDED);
      Log.logPrintf("Sequence discarded: the same sequence was previously created.%n");
      return null;
    }

    Log.logPrintf("Successfully created new unique sequence:%n%s%n", newSequence.toString());

    ExecutableSequence result = new ExecutableSequence(newSequence);

    // Keep track of any input sequences that are used in this sequence.
    result.componentSequences = inputs.sequences;

    return result;
  }

  /**
   * Adds the given operation to a new {@code Sequence} with the statements of this object as a
   * prefix, repeating the operation the given number of times. Used during generation.
   *
   * @param seq the sequence to extend
   * @param operation the {@link TypedOperation} to repeat
   * @param times the number of times to repeat the {@link Operation}
   * @return a new {@code Sequence}
   */
  private Sequence repeat(Sequence seq, TypedOperation operation, int times) {
    Sequence retseq = new Sequence(seq.statements);
    for (int i = 0; i < times; i++) {
      List<Variable> inputs = retseq.getInputs(retseq.size() - 1);
      List<Integer> vil = new ArrayList<>(inputs.size());
      for (Variable v : inputs) {
        if (v.getType().equals(JavaTypes.INT_TYPE)) {
          int randint = Randomness.nextRandomInt(100);
          retseq =
              retseq.extend(
                  TypedOperation.createPrimitiveInitialization(JavaTypes.INT_TYPE, randint));
          vil.add(retseq.size() - 1);
        } else {
          vil.add(v.getDeclIndex());
        }
      }
      Sequence currentRetseq = retseq;
      List<Variable> vl = CollectionsPlume.mapList(currentRetseq::getVariable, vil);
      retseq = retseq.extend(operation, vl);
    }
    return retseq;
  }

  /**
   * If {@link GenInputsAbstract#debug_checks} is set, moves the given sequence to the end of {@link
   * #allsequencesAsCode} and {@link #allsequencesAsList}, adding it if absent. Those lists are
   * intended to mirror the set {@link #sequencesSinceClear}.
   *
   * @param newSequence the sequence that was added to {@code sequencesSinceClear}
   */
  private void randoopConsistencyTest2(Sequence newSequence) {
    // Testing code.
    if (GenInputsAbstract.debug_checks) {
      String code = newSequence.toCodeString();
      this.allsequencesAsCode.remove(code);
      this.allsequencesAsList.remove(newSequence);
      this.allsequencesAsCode.add(code);
      this.allsequencesAsList.add(newSequence);
    }
  }

  /**
   * If debugging is enabled, checks that {@link #allsequencesAsCode} contains a set of strings
   * equivalent to the sequences in {@link #sequencesSinceClear}.
   *
   * @param newSequence the sequence whose position in {@link #allsequencesAsList} and {@link
   *     #allsequencesAsCode} to compare
   */
  private void randoopConsistencyTests(Sequence newSequence) {
    if (!GenInputsAbstract.debug_checks) {
      return;
    }

    // If the sequence is new, both of these indices are -1.
    // If the sequence is not new, both indices are not -1 but are still the same.
    int sequenceIndex = this.allsequencesAsList.indexOf(newSequence);
    String code = newSequence.toCodeString();
    int codeIndex = this.allsequencesAsCode.indexOf(code);
    if (sequenceIndex != codeIndex) {
      // Trouble.  Prepare an error message.
      StringJoiner msg = new StringJoiner(System.lineSeparator());
      msg.add(
          String.format(
              "Different search results for sequence (index=%d) and its code (index=%d).",
              sequenceIndex, codeIndex));
      msg.add("new component:");
      msg.add(newSequence.toString());
      msg.add("new component's code:");
      msg.add(code);
      if (sequenceIndex != -1) {
        msg.add("stored code corresponding to found sequence:");
        msg.add(this.allsequencesAsList.get(sequenceIndex).toString());
      }
      if (codeIndex != -1) {
        msg.add("stored sequence corresponding to found code:");
        msg.add(this.allsequencesAsCode.get(codeIndex));
      }
      throw new IllegalStateException(msg.toString());
    }
  }

  /**
   * This method is responsible for doing two things:
   *
   * <ol>
   *   <li>Selecting at random a collection of sequences that can be used to create input values for
   *       the given statement, and
   *   <li>Selecting at random valid indices to the above sequence specifying the values to be used
   *       as input to the statement.
   * </ol>
   *
   * <p>The selected sequences and indices are wrapped in an InputsAndSuccessFlag object and
   * returned. If an appropriate collection of sequences and indices was not found (e.g. because
   * there are no sequences in the componentManager that create values of some type required by the
   * statement), the success flag of the returned object is false.
   *
   * @param operation the statement to analyze
   * @return the selected sequences and indices
   */
  @SuppressWarnings("unchecked")
  private InputsAndSuccessFlag selectInputs(TypedOperation operation) {

    // The input types for `operation`.
    TypeTuple inputTypes = operation.getInputTypes();
    Log.logPrintf("selectInputs:  inputTypes=%s%n", inputTypes);

    // The rest of the code in this method will attempt to create
    // a sequence that creates at least one value of type T for
    // every type T in inputTypes, and thus can be used to create all the
    // inputs for the statement.
    // We denote this goal sequence as "S". We don't create S explicitly, but
    // define it as the concatenation of the following list of sequences.
    // In other words, S = sequences[0] + ... + sequences[sequences.size()-1].
    // (This representation choice is for efficiency: it is cheaper to perform
    // a single concatenation of the subsequences in the end than to repeatedly
    // extend S.)

    // This might be shorter than inputTypes if some value is reused as two inputs.
    List<Sequence> sequences = new ArrayList<>();

    // The total size of S
    int totStatements = 0;

    // Variables to be used as inputs to the statement, represented as indices into S (ie, a
    // reference to the statement that declares the variable).  [TODO: Is this an index into S or
    // into `sequences`?].
    // Upon successful completion of this method, variables will contain inputTypes.size()
    // variables.  Note additionally that for every i in variables, 0 <= i < |S|.
    //
    // For example, given as statement a method M(T1)/T2 that takes as input
    // a value of type T1 and returns a value of type T2, this method might
    // return, for example, the sequence
    //
    // T0 var0 = new T0(); T1 var1 = var0.getT1();
    //
    // and the singleton list [0] that represents variable var1.
    List<Integer> inputVars = new ArrayList<>();

    // [Optimization]
    // The following two variables improve efficiency in the loop below when
    // an alias ratio is present (GenInputsAbstract.alias_ratio != null).
    // For a given loop iteration i,
    //   `types` contains the types of all variables in S, and
    //   `typesToVars` maps each type to all variable indices in S of the given type.
    SubTypeSet types = new SubTypeSet(false);
    MultiMap<Type, Integer> typesToVars = new MultiMap<>(inputTypes.size());

    // This loop populates `inputVars` and `sequences`.
    for (int i = 0; i < inputTypes.size(); i++) {
      Type inputType = inputTypes.get(i);

      // true if statement st represents an instance method, and we are
      // currently selecting a value to act as the receiver for the method.
      boolean isReceiver = (i == 0 && operation.isMessage() && !operation.isStatic());

      // Attempt with some probability to use a variable already in S.
      if (GenInputsAbstract.alias_ratio != 0
          && Randomness.weightedCoinFlip(GenInputsAbstract.alias_ratio)) {

        // For each type T in S compatible with inputTypes[i], add all the indices in S of type T.
        Set<Type> matches = types.getMatches(inputType);
        // candidateVars is the indices that can serve as input to the i-th input in st.
        List<SIList<Integer>> candidateVars = new ArrayList<>(matches.size());
        for (Type match : matches) {
          // Sanity check: the domain of typesToVars contains all the types in
          // variable types.
          assert typesToVars.keySet().contains(match);
          // TODO: eliminate the need for the copy performed by `new ArrayList`.
          candidateVars.add(SIList.from(new ArrayList<>(typesToVars.getValues(match))));
        }

        // If any type-compatible variables found, pick one at random as the
        // i-th input to st.
        SIList<Integer> candidateVars2 = SIList.concat(candidateVars);
        if (!candidateVars2.isEmpty()) {
          int randVarIdx = Randomness.nextRandomInt(candidateVars2.size());
          Integer randVar = candidateVars2.get(randVarIdx);
          inputVars.add(randVar);
          continue;
        }
      }

      // The user may have requested that we use null values as inputs with some given frequency.
      // If this is the case, then use null instead with some probability.
      if (!isReceiver
          && !GenInputsAbstract.forbid_null
          && GenInputsAbstract.null_ratio != 0
          && Randomness.weightedCoinFlip(GenInputsAbstract.null_ratio)) {
        Log.logPrintf("Using null as input.%n");
        TypedOperation st = TypedOperation.createNullOrZeroInitializationForType(inputType);
        Sequence seq = new Sequence().extend(st, Collections.emptyList());
        inputVars.add(totStatements);
        sequences.add(seq);
        assert seq.size() == 1;
        totStatements++;
        continue;
      }

      // If literal-tf-idf is enabled and we are determining an argument for a class
      // operation, use TF-IDF weighted selection for literals under some probability.
      if (GenInputsAbstract.literal_tfidf
          && (operation instanceof TypedClassOperation && !isReceiver)
          && Randomness.weightedCoinFlip(GenInputsAbstract.literal_tfidf_probability)) {

        ClassOrInterfaceType declaringType = ((TypedClassOperation) operation).getDeclaringType();

        // Get candidate sequences, from the appropriate scope, that create values of type
        // inputTypes[i].
        Type neededType = operation.getInputTypes().get(i);
        Log.logPrintf("tf-idf is selecting a literal of type %s%n", neededType);
        SIList<Sequence> candidates =
            componentManager.getLiteralSequences(neededType, declaringType);

        // `selectTfidfSequence()` requires `scopeToTfIdfSelectors` to be non-null.
        // `scopeToTfIdfSelectors` is guaranteed to be non-null here because it's initialized when
        // GenInputsAbstract.literal_tfidf is true, and we're in that same conditional block.
        assert scopeToTfIdfSelectors != null : "@AssumeAssertion(nullness)"; // literal_tfidf==true
        ScopeToLiteralStatistics scopeToLiteralStatistics =
            componentManager.getScopeToLiteralStatistics();
        if (scopeToLiteralStatistics != null) {
          Sequence seq = selectTfidfSequence(candidates, declaringType, scopeToLiteralStatistics);
          if (seq != null) {
            inputVars.add(totStatements);
            sequences.add(seq);
            totStatements += seq.size();
            continue;
          }
        }
      }

      // If we got here, it means we will not attempt to use null or a value already defined in S,
      // so we will have to augment S with new statements that yield a value of type inputTypes[i].
      // We will do this by assembling a list of candidate sequences (stored in the list declared
      // immediately below) that create one or more values of the appropriate type,
      // randomly selecting a single sequence from this list, and appending it to S.
      SIList<Sequence> candidates;

      // We use one of two ways to gather candidate sequences, but the second
      // case below is by far the most common.

      if (inputType.isArray()) {

        // 1. If T=inputTypes[i] is an array type, ask the component manager for all sequences
        // of type T (list l1), but also try to directly build some sequences
        // that create arrays (list l2).
        Log.logPrintf("Array creation heuristic: will create helper array of type %s%n", inputType);
        SIList<Sequence> l1 = componentManager.getSequencesForParam(operation, i, isReceiver);
        SIList<Sequence> l2 =
            HelperSequenceCreator.createArraySequence(componentManager, inputType);
        candidates = SIList.concat(l1, l2);
        Log.logPrintf("Array creation heuristic: " + candidates.size() + " candidates%n");

      } else if (inputType instanceof InstantiatedType
          && ((InstantiatedType) inputType)
              .getGenericClassType()
              .isSubtypeOfOrEqualTo(JDKTypes.COLLECTION_TYPE)) {
        InstantiatedType classType = (InstantiatedType) inputType;

        SIList<Sequence> l1 = componentManager.getSequencesForParam(operation, i, isReceiver);
        Log.logPrintf("Collection creation heuristic: will create helper of type %s%n", classType);
        Sequence creationSequence =
            HelperSequenceCreator.createCollection(componentManager, classType);
        SIList<Sequence> l2 = SIList.singletonOrEmpty(creationSequence);
        candidates = SIList.concat(l1, l2);

      } else {

        // 2. COMMON CASE: ask the component manager for all sequences that
        // yield the required type.
        Log.logPrintf("Will query component set for objects of type %s%n", inputType);
        candidates = componentManager.getSequencesForParam(operation, i, isReceiver);
      }
      assert candidates != null;
      Log.logPrintf("number of candidate components: %s%n", candidates.size());

      if (candidates.isEmpty()) {
        // We were not able to find (or create) any sequences of type inputTypes[i].
        // Try to use null if allowed.
        if (isReceiver) {
          Log.logPrintf("No sequences of receiver type.%n");
          return new InputsAndSuccessFlag(false, null, null);
        } else if (GenInputsAbstract.forbid_null) {
          Log.logPrintf(
              "No sequences of type, and forbid-null option is true."
                  + " Failed to create new sequence.%n");
          return new InputsAndSuccessFlag(false, null, null);
        } else {
          Log.logPrintf(
              "Found no sequences of required type; will use null as " + i + "-th input%n");
          TypedOperation st = TypedOperation.createNullOrZeroInitializationForType(inputType);
          Sequence seq = new Sequence().extend(st, Collections.emptyList());
          inputVars.add(totStatements);
          sequences.add(seq);
          assert seq.size() == 1;
          totStatements++;
          // Null is not an interesting value to add to the set of
          // possible values to reuse, so we don't update typesToVars or types.
          continue;
        }
      }

      // At this point, we have a list of candidate sequences and need to select a
      // randomly-chosen sequence from the list.
      VarAndSeq varAndSeq = randomVariable(candidates, inputType, isReceiver);
      Variable randomVariable = varAndSeq.getVariable();
      Sequence chosenSeq = varAndSeq.getSequence();

      // Fuzz the inputs for method calls and constructors.
      // See `randoop.generation.GrtFuzzer` for details.
      if (GenInputsAbstract.grt_fuzzing) {
        // Record the offset of the fuzzed variable in the sequence relative to the un-fuzzed
        // variable. This ensures the correct fuzzed variable is used as the input.
        GrtFuzzer fuzzer = GrtFuzzer.getFuzzer(inputType);
        if (fuzzer != null) {
          VarAndSeq fuzzedVarAndSeq = fuzzer.fuzz(chosenSeq, randomVariable);
          chosenSeq = fuzzedVarAndSeq.getSequence();
          randomVariable = fuzzedVarAndSeq.getVariable();
        }
      }

      // [Optimization.] Update optimization-related variables "types" and "typesToVars".
      if (GenInputsAbstract.alias_ratio != 0) {
        // Update types and typesToVars.
        for (int j = 0; j < chosenSeq.size(); j++) {
          Statement stk = chosenSeq.getStatement(j);
          if (stk.isNonreceivingInitialization()) {
            continue; // Prim decl not an interesting candidate for multiple
          }
          // uses.
          Type outType = stk.getOutputType();
          types.add(outType);
          typesToVars.add(outType, totStatements + j);
        }
      }

      inputVars.add(totStatements + randomVariable.index);
      sequences.add(chosenSeq);
      totStatements += chosenSeq.size();
    }

    return new InputsAndSuccessFlag(true, sequences, inputVars);
  }

  /**
   * Returns a variable of the given type.
   *
   * @param candidates sequences, each of which produces a value of type {@code inputType}; that is,
   *     each would be a legal return value
   * @param inputType the type of the chosen variable/sequence
   * @param isReceiver true if the value will be used as a receiver
   * @return a random variable of the given type, chosen from the candidates
   */
  /*package*/ VarAndSeq randomVariable(
      SIList<Sequence> candidates, Type inputType, boolean isReceiver) {
    // Log.logPrintf("entering randomVariable(%s)%n", inputType);
    for (int i = 0; i < 10; i++) { // can return null.  Try several times to get a non-null value.

      // if (Log.isLoggingOn()) {
      //   Log.logPrintf("randomVariable: %d candidates%n", candidates.size());
      //   for (int j = 0; j < candidates.size(); j++) {
      //     String candIndented
      //         = candidates.get(j).toString().trim().replace("\n", "\n            ");
      //     Log.logPrintf("  cand #%d: %s%n", j, candIndented);
      //   }
      // }

      Sequence chosenSeq = inputSequenceSelector.selectInputSequence(candidates);
      Log.logPrintf("chosenSeq: %s%n", chosenSeq);

      // TODO: the last statement might not be active -- it might not create a usable variable of
      // such a type.  An example is a void method that is called with only null arguments.
      // More generally, paying attention to only the last statement here seems like a reasonable
      // design choice, but it is inconsistent with how Randoop behaves in general, and all parts
      // of Randoop should be made consistent.  Alternative to the below (but this is a hack, and it
      // would be better to make the design cleaner):
      // Variable randomVariable = chosenSeq.randomVariableForType(inputType, isReceiver);

      // We are not done yet: we have chosen a sequence that yields a value of the required
      // type inputTypes[i], but it may produce more than one such value. Our last random
      // selection step is to select from among all possible values produced by the sequence.
      Variable randomVariable = chosenSeq.randomVariableForTypeLastStatement(inputType, isReceiver);

      if (randomVariable == null) {
        continue;
      }
      if (isReceiver
          && (chosenSeq.getCreatingStatement(randomVariable).isNonreceivingInitialization()
              || randomVariable.getType().isPrimitive())) {
        Type randomVariableType = randomVariable.getType();
        Statement creatingStatement = chosenSeq.getCreatingStatement(randomVariable);
        System.out.println();
        System.out.println("Selected null or a primitive as the receiver for a method call.");
        // System.out.printf("  operation = %s%n", operation);
        System.out.printf("  isReceiver = %s%n", isReceiver);
        System.out.printf("  randomVariable = %s%n", randomVariable);
        System.out.printf("    getType() = %s%n", randomVariableType);
        System.out.printf("    isPrimitive = %s%n", randomVariableType.isPrimitive());
        System.out.printf("  chosenSeq = {%n%s}%n", chosenSeq);
        System.out.printf("    getCreatingStatement = %s%n", creatingStatement);
        System.out.printf(
            "    isNonreceivingInitialization = %s%n",
            creatingStatement.isNonreceivingInitialization());
        continue;
        // throw new RandoopBug(
        //     "Selected null or primitive value as the receiver for a method call");
      }

      return new VarAndSeq(randomVariable, chosenSeq);
    }
    // Can't get here unless isReceiver is true.  TODO: fix design so this cannot happen.
    assert isReceiver;
    // Try every element of the list, in order.
    int numCandidates = candidates.size();
    List<VarAndSeq> validResults = new ArrayList<>(numCandidates);
    for (Sequence s : candidates) {
      Variable randomVariable = s.randomVariableForTypeLastStatement(inputType, isReceiver);
      validResults.add(new VarAndSeq(randomVariable, s));
    }
    if (validResults.isEmpty()) {
      throw new RandoopBug(
          String.format(
              "In randomVariable, no candidates for %svariable with input type %s",
              (isReceiver ? "receiver " : ""), inputType));
    }
    return Randomness.randomMember(validResults);
  }

  @Override
  public int numGeneratedSequences() {
    return numSequencesCreated;
  }

  @Override
  public String toString() {
    return "ForwardGenerator("
        + String.join(
            ";" + Globals.lineSep + "    ",
            String.join(
                ", ",
                "steps: " + numAttemptedSequences(),
                "null steps: " + null_steps,
                "num_sequences_generated: " + num_sequences_generated),
            String.join(
                ", ",
                "sequencesSinceClear: " + sequencesSinceClear.size(),
                "regresson seqs: " + outRegressionSeqs.size(),
                "error seqs: "
                    + outErrorSeqs.size()
                    + "="
                    + num_failing_sequences
                    + "="
                    + getErrorTestSequences().size(),
                "invalid seqs: " + invalidSequenceCount,
                "subsumed_sequences: " + subsumed_sequences.size(),
                "num_failed_output_test: " + num_failed_output_test),
            "sideEffectFreeMethods: " + sideEffectFreeMethods.size())
        + ")";
  }

  /**
   * Selects one sequence from {@code candidates} using TF-IDF weights computed for the scope
   * associated with {@code type}. Returns {@code null} if {@code candidates} is empty or the scope
   * has no literal statistics.
   *
   * @param candidates candidate sequences that produce values of the needed type
   * @param type the type whose scope determines the TF-IDF statistics
   * @param scopeToLiteralStatistics provider of literal statistics and scope resolution
   * @return the TF-IDF-weighted choice, or {@code null} if unavailable
   */
  private @Nullable Sequence selectTfidfSequence(
      SIList<Sequence> candidates,
      ClassOrInterfaceType type,
      ScopeToLiteralStatistics scopeToLiteralStatistics) {

    int numCandidates = candidates.size();
    if (numCandidates == 0) {
      return null;
    }
    if (numCandidates == 1) {
      return candidates.get(0);
    }

    // Resolve the selection scope first.
    @Nullable Object scope = scopeToLiteralStatistics.getScope(type);

    if (Log.isLoggingOn()) {
      Log.logPrintf("TF-IDF selecting from %d candidates: %s%n", candidates.size(), candidates);
      Log.logPrintf("TF-IDF selector cache (by scope): %s%n", scopeToTfIdfSelectors);
      Log.logPrintf("Resolved selection scope: %s%n", scope);
    }

    TfIdfSelector tfIdfSelector = scopeToTfIdfSelectors.get(scope);
    if (tfIdfSelector == null) {
      // No selector is cached for this scope. We need to:
      // 1. Get literal statistics.
      // 2. Construct a TfIdfSelector (expensive, because it processes statistics for weighted
      //    selection).

      LiteralStatistics literalStats = scopeToLiteralStatistics.getLiteralStatistics(type);
      // If the scope has no literals (i.e., the class had no extractable constants from bytecode),
      // TF-IDF selection is not possible, so return null to fall back to default literal selection.
      if (literalStats.isEmpty()) {
        return null;
      }
      tfIdfSelector =
          scopeToTfIdfSelectors.computeIfAbsent(scope, __ -> new TfIdfSelector(literalStats));
    }
    return tfIdfSelector.selectSequence(candidates);
  }
}
