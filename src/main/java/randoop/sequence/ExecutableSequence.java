package randoop.sequence;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.ExceptionalExecution;
import randoop.ExecutionOutcome;
import randoop.ExecutionVisitor;
import randoop.Globals;
import randoop.NormalExecution;
import randoop.NotExecuted;
import randoop.condition.ExpectedOutcomeTable;
import randoop.condition.RandoopSpecificationError;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.operation.MethodCall;
import randoop.operation.TypedOperation;
import randoop.reflection.AccessibilityPredicate;
import randoop.test.Check;
import randoop.test.InvalidChecks;
import randoop.test.InvalidValueCheck;
import randoop.test.PostConditionCheck;
import randoop.test.TestCheckGenerator;
import randoop.test.TestChecks;
import randoop.types.ArrayType;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.InstantiatedType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceType;
import randoop.types.Type;
import randoop.types.UnreadableTypes;
import randoop.util.IdentityMultiMap;
import randoop.util.Log;
import randoop.util.ProgressDisplay;

/**
 * An ExecutableSequence wraps a {@link Sequence} with functionality for executing the sequence, via
 * methods {@link #execute(ExecutionVisitor, TestCheckGenerator)} and {@link
 * #execute(ExecutionVisitor, TestCheckGenerator, boolean)}. It also lets the client add {@link
 * Check}s that check expected behaviors of the execution.
 *
 * <p>An ExecutableSequence augments a sequence with three additional pieces of data:
 *
 * <ul>
 *   <li><b>Execution results.</b> An ExecutableSequence can be executed, and the results of the
 *       execution (meaning the objects created during execution, and any exceptions thrown) are
 *       made available to clients or execution visitors to inspect.
 *   <li><b>Checks.</b> A check is an object representing an expected runtime behavior of the
 *       sequence. Clients can add checks to specific indices of the sequence. For example, a client
 *       might add a {@code NotNull} check to the ith index of a sequence to signify that the value
 *       returned by the statement at index i should not be null.
 *   <li><b>Check evaluation results.</b> Corresponding to every check is a boolean value that
 *       represents whether the check passed or failed during the last execution of the sequence.
 * </ul>
 *
 * <p>An ExecutableSequence only directly manages the execution results. Other data, including
 * checks and check evaluation results, are added or removed by the client of the
 * ExecutableSequence. One way of doing this is by implementing an {@link ExecutionVisitor} and
 * passing it as an argument to the {@code execute} method.
 */
public class ExecutableSequence {

  /** The {@code java.lang.Object#getClass()} method. */
  private static final Method OBJECT_GETCLASS;

  static {
    try {
      OBJECT_GETCLASS = Object.class.getMethod("getClass");
    } catch (NoSuchMethodException e) {
      // Impossible on a sane JDK; turn the checked error into an unchecked one.
      throw new AssertionError(e);
    }
  }

  /** The underlying sequence. */
  public Sequence sequence;

  /** The checks for the last statement in this sequence. */
  // I'm not 100% sure this type should be @MonotonicNonNull.
  private @MonotonicNonNull TestChecks<?> checks = null;

  /**
   * Contains the runtime objects created and exceptions thrown (if any) during execution of this
   * sequence. Invariant: sequence.size() == executionResults.size(). Transient because it can
   * contain arbitrary objects that may not be serializable.
   */
  private transient /*final*/ Execution executionResults;

  /**
   * How long it took to generate this sequence in nanoseconds, excluding execution time. Must be
   * directly set by the generator that creates this object. No code in this class sets its value.
   */
  public long gentimeNanos = -1;

  /**
   * How long it took to execute this sequence in nanoseconds. Is -1 until the sequence completes
   * execution.
   */
  public long exectime = -1;

  /**
   * Flag to record whether execution of sequence has a null input.
   *
   * <p>TODO: This is wonky, it really belongs to execution.
   */
  private boolean hasNullInput = false;

  /** Captures output from the executed sequence. */
  // static, so initializing eagerly is not a large cost.
  private static ByteArrayOutputStream output_buffer = new ByteArrayOutputStream();

  /** Used to populate {@link #output_buffer}. */
  // static, so initializing eagerly is not a large cost.
  private static PrintStream output_buffer_stream = new PrintStream(output_buffer);

  /** Maps a value to the set of variables that hold it. */
  private IdentityMultiMap<Object, Variable> variableMap = new IdentityMultiMap<>();

  /** The subsequences that were concatenated to create this sequence. */
  public List<Sequence> componentSequences = Collections.emptyList();

  /**
   * Create an executable sequence that executes the given sequence.
   *
   * @param sequence the underlying sequence for this executable sequence
   */
  public ExecutableSequence(Sequence sequence) {
    this.sequence = sequence;
    this.executionResults = new Execution(sequence);
  }

  /** Reset this object to its initial state. */
  private void reset() {
    executionResults = new Execution(sequence);
    exectime = -1;
    hasNullInput = false;
    variableMap = new IdentityMultiMap<>();
  }

  @Override
  public String toString() {
    StringJoiner result = new StringJoiner(System.lineSeparator());
    for (int i = 0; i < sequence.size(); i++) {
      StringBuilder b = new StringBuilder();
      sequence.appendCode(b, i);
      // It's a bit confusing, but the commented execution results refer
      // to the statement ABOVE, not below as is standard for comments.
      if (executionResults.size() > i) {
        b.append(" // ");
        b.append(executionResults.get(i).toString());
      }
      result.add(b.toString());
      if ((i == sequence.size() - 1) && (checks != null)) {
        for (Check check : checks.checks()) {
          result.add(check.toString());
        }
      }
    }
    return result.toString();
  }

  /**
   * Returns this sequence as code. Similar to {@link Sequence#toCodeString()} except includes the
   * checks.
   *
   * <p>If for a given statement there is a check of type {@link randoop.test.ExceptionCheck}, that
   * check's pre-statement code is printed immediately before the statement, and its post-statement
   * code is printed immediately after the statement.
   *
   * @return the sequence as a string
   */
  private List<String> toCodeLines() {
    List<String> lines = new ArrayList<>();
    // Note that sequence is side-effected by the loop.
    for (int i = 0; i < sequence.size(); i++) {

      // Only print primitive declarations if the last/only statement
      // of the sequence.  Usually, primitive values are used as arguments:
      // e.g. "foo(3)" instead of "int x = 3 ; foo(x)".
      if (sequence.shouldInlineLiterals()
          && sequence.getStatement(i).getInlinedForm() != null
          && i < sequence.size() - 1) {
        continue;
      }

      List<Variable> inputs = sequence.getInputs(i);
      if (i == sequence.size() - 1 && checks != null) {
        for (Check check : checks.checks()) {
          if (check instanceof PostConditionCheck) {
            // The call must use the same boxed values as the assertions do.
            inputs = ((PostConditionCheck) check).getCallInputs(inputs.size());
          }
        }
      }
      StringBuilder oneStatement = new StringBuilder();
      sequence.getStatement(i).appendCode(sequence.getVariable(i), inputs, oneStatement);

      if (i == sequence.size() - 1 && checks != null) {
        // Print exception check first, if present.
        // This makes its pre-statement part the last pre-statement part,
        // and its post-statement part the first post-statement part.
        Check exObs = checks.getExceptionCheck();
        if (exObs != null) {
          oneStatement.insert(0, exObs.toCodeStringPreStatement());
          oneStatement.append(exObs.toCodeStringPostStatement());
        }

        // Print the rest of the checks.
        for (Check d : checks.checks()) {
          oneStatement.insert(0, d.toCodeStringPreStatement());
          oneStatement.append(Globals.lineSep).append(d.toCodeStringPostStatement());
        }
      }
      lines.add(oneStatement.toString());
    }
    return lines;
  }

  /**
   * Returns this sequence as code. Similar to {@link Sequence#toCodeString()} except includes the
   * checks.
   *
   * <p>If for a given statement there is a check of type {@link randoop.test.ExceptionCheck}, that
   * check's pre-statement code is printed immediately before the statement, and its post-statement
   * code is printed immediately after the statement.
   *
   * @return the sequence as a string
   */
  public String toCodeString() {
    StringBuilder b = new StringBuilder();
    for (String line : toCodeLines()) {
      b.append(line).append(Globals.lineSep);
    }
    return b.toString();
  }

  /**
   * Returns the code representation of the i'th statement.
   *
   * @param i the statement index
   * @return the string representation of the statement
   */
  public String statementToCodeString(int i) {
    StringBuilder oneStatement = new StringBuilder();
    sequence.appendCode(oneStatement, i);
    return oneStatement.toString();
  }

  /**
   * Executes sequence, stopping on exceptions.
   *
   * @see #execute(ExecutionVisitor, TestCheckGenerator, boolean)
   * @param visitor the {@link ExecutionVisitor} that collects checks from results
   * @param gen the check generator for tests
   * @throws RandoopSpecificationError if a specification expression cannot be evaluated
   */
  public void execute(ExecutionVisitor visitor, TestCheckGenerator gen)
      throws RandoopSpecificationError {
    // TODO: Setting the third argument to false would mask fewer errors.  Doing so causes 3 Randoop
    // system tests to fail (because some sequence throws an exception before the last statement).
    // One is innocuous:  java.lang.OutOfMemoryError due to creation of a very large object --
    // repeated executions eventually exhaust memory.  Two others are odd: failures in
    // sun.reflect.DelegatingMethodAccessorImpl.invoke called by java.lang.reflect.Method.invoke.
    execute(visitor, gen, true);
  }

  /**
   * Execute this sequence, invoking the given visitor as the execution unfolds. For example, the
   * visitor may decorate the sequence with {@link Check}s about the execution.
   *
   * <p>This method operates as follows:
   *
   * <ul>
   *   <li>Clear execution results and call {@code visitor.initialize(this)}.
   *   <li>For each statement in the sequence:
   *       <ul>
   *         <li>call {@code visitor.visitBefore(this, i)}
   *         <li>execute the i-th statement, using reflection
   *         <li>call {@code visitor.visitAfter(this, i)}
   *       </ul>
   *   <li>For the last statement, check its specifications (pre-, post-, and throws-conditions).
   * </ul>
   *
   * Execution stops if one of the following conditions holds:
   *
   * <ul>
   *   <li>All statements in the sequences have been executed.
   *   <li>A pre-condition for the final statement fails
   *   <li>A statement's execution results in an exception and {@code ignoreException==false}.
   *   <li>A {@code null} input value is implicitly passed to the statement (i.e., not via explicit
   *       declaration like x = null)
   *   <li>After executing the i-th statement and calling the visitor's {@code visitAfter} method, a
   *       {@code ContractViolation} check is present at index i.
   * </ul>
   *
   * <p>After invoking this method, the client can query the outcome of executing each statement via
   * the method {@link #getResult}.
   *
   * @param visitor the {@code ExecutionVisitor}
   * @param gen the initial check generator, which this augments then uses
   * @param ignoreException if true, ignore exceptions thrown before the last statement
   * @throws Error if execution of the sequence throws an exception and {@code
   *     ignoreException==false}
   * @throws RandoopSpecificationError if a specification expression cannot be evaluated
   */
  @SuppressWarnings("SameParameterValue")
  private void execute(ExecutionVisitor visitor, TestCheckGenerator gen, boolean ignoreException)
      throws RandoopSpecificationError {

    long startTime = System.nanoTime();
    try { // try statement for timing

      visitor.initialize(this);

      this.reset();

      for (int i = 0; i < this.sequence.size(); i++) {

        @Nullable Object[] inputValues =
            getRuntimeInputs(executionResults.outcomes, sequence.getInputs(i));

        if (i == this.sequence.size() - 1) {
          // This is the last statement in the sequence.
          TypedOperation operation = this.sequence.getStatement(i).getOperation();
          if (operation.isConstructorCall() || operation.isMethodCall()) {
            // Phase 1 of specification checking:  evaluate guards of the specifications before the
            // call.
            ExpectedOutcomeTable outcomeTable = operation.checkPrestate(inputValues);
            if (outcomeTable.isInvalidCall()) {
              checks = new InvalidChecks(new InvalidValueCheck());
              return;
            }
            gen = outcomeTable.addPostCheckGenerator(gen);
          }
        }

        visitor.visitBeforeStatement(this, i);
        executeStatement(sequence, executionResults.outcomes, i, inputValues);

        // make sure statement executed
        ExecutionOutcome statementResult = getResult(i);
        if (statementResult instanceof NotExecuted) {
          throw new Error("Unexecuted statement in sequence: " + this.toString());
        }
        // make sure no exception before final statement of sequence
        if ((statementResult instanceof ExceptionalExecution) && i < sequence.size() - 1) {
          if (ignoreException) {
            // this preserves previous behavior, which was simply to return if
            // exception occurred
            break;
          } else {
            Throwable e = ((ExceptionalExecution) statementResult).getException();
            String msg =
                String.format(
                    "Exception before final statement%n  statement %d = %s, input = %s):%n  %s%n%s",
                    i,
                    sequence.getStatement(i),
                    Arrays.toString(inputValues),
                    (e.getMessage() == null ? "[no detail message]" : e.getMessage()),
                    sequence);
            throw new Error(msg, e);
          }
        }

        visitor.visitAfterStatement(this, i);
      }

      visitor.visitAfterSequence(this);

      // Phase 2 of specification checking: check for expected behavior after the call.
      // This is the only client call to generateTestChecks().
      if (Value.lastValueSizeOk(this)) {
        checks = gen.generateTestChecks(this);
      } else {
        Log.logPrintf(
            "Excluding from generateTestChecks due to value too large in last statement%n");
      }

    } finally {
      exectime = System.nanoTime() - startTime;
    }
  }

  /**
   * Returns the run-time values of the given variables, from the execution of this sequence. Each
   * variable must have been created by a statement that executed normally. If any of the values is
   * null, records that this sequence has a null input.
   *
   * @param inputs the variables whose values to return
   * @return the run-time values of the given variables, in the same order
   */
  public @Nullable Object[] getRuntimeInputs(List<Variable> inputs) {
    return getRuntimeInputs(executionResults.outcomes, inputs);
  }

  /**
   * Returns the run-time values of the given variables, from the given execution outcomes. Each
   * variable must have been created by a statement that executed normally. If any of the values is
   * null, records that this sequence has a null input.
   *
   * @param outcome the outcomes of executing the statements of this sequence
   * @param inputs the variables whose values to return
   * @return the run-time values of the given variables, in the same order
   */
  private @Nullable Object[] getRuntimeInputs(
      List<ExecutionOutcome> outcome, List<Variable> inputs) {
    @Nullable Object[] ros = getRuntimeValuesForVars(inputs, outcome);
    for (Object ro : ros) {
      if (ro == null) {
        this.hasNullInput = true;
        break;
      }
    }
    return ros;
  }

  /**
   * Returns the values for the given variables in the {@link Execution} object. The variables are
   * {@link Variable} objects in the {@link Sequence} of this {@link ExecutableSequence} object.
   *
   * @param vars a list of {@link Variable} objects
   * @param execution the object representing outcome of executing this sequence
   * @return array of values corresponding to variables
   */
  public static @Nullable Object[] getRuntimeValuesForVars(
      List<Variable> vars, Execution execution) {
    return getRuntimeValuesForVars(vars, execution.outcomes);
  }

  /**
   * Returns the run-time values of the given variables, from the given execution outcomes. Each
   * variable must have been created by a statement that executed normally.
   *
   * @param vars the variables whose values to return
   * @param execution the outcomes of executing the statements of a sequence
   * @return the run-time values of the given variables, in the same order
   */
  private static @Nullable Object[] getRuntimeValuesForVars(
      List<Variable> vars, List<ExecutionOutcome> execution) {
    @Nullable Object[] runtimeObjects = new Object[vars.size()];
    for (int j = 0; j < runtimeObjects.length; j++) {
      int creatingStatementIdx = vars.get(j).getDeclIndex();
      assert execution.get(creatingStatementIdx) instanceof NormalExecution
          : execution.get(creatingStatementIdx).getClass();
      NormalExecution ne = (NormalExecution) execution.get(creatingStatementIdx);
      runtimeObjects[j] = ne.getRuntimeValue();
    }
    return runtimeObjects;
  }

  /**
   * Side-effects the sequence by casting its output to its dynamic type. Its output is the value
   * returned by the last statement. This allows Randoop to call methods on the output that do not
   * exist in the supertype. Has no effect if the dynamic type (the run-time class) is the same as
   * the static type, if the type arguments of the dynamic type are not known (as for {@code
   * ArrayList}), or if source code in a generated test cannot perform the cast.
   *
   * <p>This implements the "GRT Elephant-Brain" component, as described in <a
   * href="https://people.kth.se/~artho/papers/lei-ase2015.pdf">GRT: Program-Analysis-Guided Random
   * Testing</a> by Ma et. al (ASE 2015).
   *
   * @param accessibility decides which classes a generated test can name
   * @return true if the cast was performed, false otherwise (in which case no side effect occurs)
   */
  public boolean castToRunTimeType(AccessibilityPredicate accessibility) {
    if (!GenInputsAbstract.cast_to_run_time_type) {
      throw new RandoopBug("Bad call to castToRunTimeType: cast_to_run_time_type is false");
    }
    if (!this.isNormalExecution()) {
      throw new RandoopBug("Bad call to castToRunTimeType: isNormalExecution() is false");
    }

    List<ReferenceValue> lastValues = this.getLastStatementValues();
    if (lastValues.isEmpty()) {
      return false;
    }

    ReferenceValue lastValue = lastValues.get(0);
    Type declaredType = lastValue.getType();
    Type runTimeType = getRunTimeType(lastValues, declaredType, accessibility);
    if (runTimeType == null) {
      return false;
    }

    if (runTimeType.equals(declaredType)) {
      return false; // cast would have no effect
    }

    Variable var = sequence.firstVariableForTypeInLastStatement(declaredType, false);
    if (var == null) {
      throw new RandoopBug(String.format("Found no variable for %s in %s", declaredType, sequence));
    }

    TypedOperation castOp = TypedOperation.createCast(declaredType, runTimeType);
    sequence = sequence.extend(castOp, Collections.singletonList(var));
    return true;
  }

  /**
   * Returns the run-time type of the last statement's output, if source code in a generated test
   * can cast the output to that type.
   *
   * @param lastValues the non-empty values produced by the last statement
   * @param declaredType the declared type of the last statement's output
   * @param accessibility decides which classes a generated test can name
   * @return the run-time type of the last statement's output, or null if the type arguments of that
   *     type are not known or if source code in a generated test cannot cast the output to that
   *     type
   */
  private @Nullable Type getRunTimeType(
      List<ReferenceValue> lastValues, Type declaredType, AccessibilityPredicate accessibility) {

    Type runTimeType;
    boolean lastOpIsGetClass = lastOpIsGetClass();

    if (lastOpIsGetClass) {
      // Special-case getClass(): when run-time casting is enabled and the last op is
      // `Object.getClass()`, convert `Class<?>` to `Class<ConcreteType>` to avoid emitting the
      // uninstantiated type "Class<T>". By default, method `Type#forClass` (required to find the
      // run-time type to cast to in cast-to-run-time-type) on wildcard generics carries over type
      // variables, which can produce uncompilable "Class<T>" in generated tests.
      // For a getClass() call, the index of receiver is 1 since the lastValues will always
      // be [output, receiver].
      ReferenceType elemType = lastValues.get(1).getType();
      if (elemType instanceof GenericClassType) {
        GenericClassType g = (GenericClassType) elemType;
        List<ReferenceType> objectArguments =
            Collections.nCopies(g.getTypeParameters().size(), JavaTypes.OBJECT_TYPE);
        if (g.areWithinBounds(objectArguments)) {
          elemType = g.instantiate(objectArguments);
        } else {
          // Object is not within the bound of some type parameter (possibly one of an enclosing
          // class, as in Outer<T extends Number>.Inner<U>), so use the raw type instead.
          // GenericClassType.getRawtype() keeps the generic enclosing type, such as Outer<T>;
          // NonParameterizedType.getRawtype() erases the enclosing types too, at every level,
          // giving Outer.Inner or Outer.Middle.Inner.
          elemType = g.getRawtype().getRawtype();
        }
      } else if (elemType.isGeneric()) {
        // Special case: a member class can be non-parameterized itself but still generic via
        // its enclosing type, e.g., Outer<T>.Inner.
        elemType = (ReferenceType) elemType.getRawtype();
      }
      // cast to Class<ConcreteType>
      runTimeType = JavaTypes.CLASS_TYPE.instantiate(Collections.singletonList(elemType));
    } else {
      // Ordinary case: use the dynamic class of the returned value.
      runTimeType = Type.forClass(lastValues.get(0).getObjectValue().getClass());
    }

    // Skip un-instantiated generics.  Test this before calling findReadError(), which can be
    // expensive.  Print the class rather than the type, because runTimeType.toString() fails if
    // reflection cannot read the bounds of the type parameters.
    if (runTimeType.isGeneric()) {
      // The type arguments are not known, as for ArrayList<E>, ArrayList<E>[], or Outer<T>.Inner.
      // A cast to the raw type would compile, but a later use of the result might not:  a call to
      // get() on a raw ArrayList has type Object, not the type that Randoop expects.
      Log.logPrintf(
          "Skipping cast to run-time type %s because it is not an instantiated type.%n",
          runTimeType.getRuntimeClass().getName());
      return null;
    }

    // Test this before calling isAccessible(), isLegalCast(), or runTimeType.toString(), which can
    // fail if reflection cannot read a declaration.
    String readError = UnreadableTypes.findReadError(runTimeType);
    if (readError != null) {
      Log.logPrintf(
          "Skipping cast to run-time type %s because Randoop cannot read its declaration"
              + " or that of a type on which it depends: %s%n",
          runTimeType.getRuntimeClass().getName(), readError);
      return null;
    }

    String obstacle = null;
    if (!accessibility.isAccessible(runTimeType)) {
      obstacle = "it is not accessible";
    } else if (!isNameable(runTimeType.getRuntimeClass())) {
      obstacle = "source code cannot name its class";
    } else if (!lastOpIsGetClass && !isLegalCast(declaredType, runTimeType)) {
      obstacle = "its declared type, " + declaredType + ", is not a supertype";
    }
    if (obstacle != null) {
      Log.logPrintf("Skipping cast to run-time type %s because %s.%n", runTimeType, obstacle);
      return null;
    }

    return runTimeType;
  }

  /**
   * Returns true if a class has a name that denotes it in source code, ignoring accessibility.
   * Returns false for a local or anonymous class, and for a class that the compiler or a program
   * synthesized, such as the class of a lambda or of a {@link java.lang.reflect.Proxy}. Also
   * returns false for a class that Randoop's class loader does not find, such as one that a program
   * loaded with its own class loader. Source code can name an array class if it can name the
   * element class.
   *
   * @param c a class
   * @return true if {@code c} has a name that denotes it in source code
   */
  private static boolean isNameable(Class<?> c) {
    Class<?> elementClass = c;
    while (elementClass.isArray()) {
      elementClass = elementClass.getComponentType();
    }
    if (elementClass.isPrimitive()) {
      return true;
    }
    if (elementClass.getCanonicalName() == null || elementClass.isSynthetic()) {
      return false;
    }
    String className = elementClass.getName();
    // A class that was created at run time has no class file.
    if (ExecutableSequence.class.getResource("/" + className.replace('.', '/') + ".class")
        == null) {
      return false;
    }
    try {
      // Use Randoop's class loader, which loads the classes under test.  It is not necessarily the
      // system class loader; for example, a build tool might run Randoop in its own process.
      return Class.forName(className, false, ExecutableSequence.class.getClassLoader())
          == elementClass;
    } catch (ClassNotFoundException | LinkageError e) {
      // A LinkageError occurs if the classpath contains a copy of the class that cannot be loaded,
      // for example because its superclass is not on the classpath.
      return false;
    }
  }

  /**
   * Returns true if Java permits a cast from {@code declaredType} to {@code runTimeType}, where the
   * latter is the run-time type of a value of the former. The cast is not permitted if an unchecked
   * conversion gave the value a declared type that is not one of its types. For example, a value of
   * a subclass of {@code ArrayList<Integer>} can have the declared type {@code List<String>}.
   *
   * @param declaredType the declared type of a value
   * @param runTimeType the run-time type of the value, which has no type variables
   * @return true if Java permits a cast from {@code declaredType} to {@code runTimeType}; false if
   *     a supertype of {@code runTimeType} mentions a class that is absent at run time
   */
  private static boolean isLegalCast(Type declaredType, Type runTimeType) {
    try {
      if (runTimeType instanceof ClassOrInterfaceType) {
        // This call throws TypeNotPresentException if a supertype mentions an absent class. If this
        // method permitted the cast, SequenceCollection.add would throw the same exception.
        ((ClassOrInterfaceType) runTimeType).getSupertypesInclusive();
      }
      if (declaredType.isAssignableFrom(runTimeType)) {
        return true;
      }
      if (declaredType instanceof ArrayType && runTimeType instanceof ArrayType) {
        // Java permits a cast between array types if it permits a cast between their component
        // types (JLS section 5.5).
        return isLegalCast(
            ((ArrayType) declaredType).getComponentType(),
            ((ArrayType) runTimeType).getComponentType());
      }
      // A class that extends a raw type, as in `class RawList extends ArrayList`, is not a subtype
      // of List<String>, but the cast is legal.
      return declaredType instanceof InstantiatedType
          && runTimeType instanceof ClassOrInterfaceType
          && declaredType.getRuntimeClass().isAssignableFrom(runTimeType.getRuntimeClass())
          && ((ClassOrInterfaceType) runTimeType)
                  .getMatchingSupertype(((InstantiatedType) declaredType).getGenericClassType())
              == null;
    } catch (TypeNotPresentException e) {
      return false;
    }
  }

  /**
   * Returns true iff the last operation is a call to {@code Object.getClass()}.
   *
   * @return true iff the last operation is a call to {@code Object.getClass()}
   */
  private boolean lastOpIsGetClass() {
    Statement last = sequence.getStatement(sequence.size() - 1);
    TypedOperation op = last.getOperation();
    return op.isMethodCall()
        && ((MethodCall) op.getOperation()).getMethod().equals(OBJECT_GETCLASS);
  }

  /**
   * Executes the index-th statement in the given sequence, and stores its outcome in {@code
   * outcome}.
   *
   * <p>Precondition: this method has been invoked on 0..index-1.
   *
   * @param s the sequence
   * @param outcome the outcomes of executing the statements of {@code s}; side-effected
   * @param index the index of the statement to execute
   * @param inputVariables the run-time values of the statement's inputs
   */
  private static void executeStatement(
      Sequence s, List<ExecutionOutcome> outcome, int index, @Nullable Object[] inputVariables) {
    Statement statement = s.getStatement(index);

    // Capture any output Synchronize with ProgressDisplay so that
    // we don't capture its output as well.
    synchronized (ProgressDisplay.print_synchro) {
      PrintStream orig_out = System.out;
      PrintStream orig_err = System.err;
      if (GenInputsAbstract.capture_output) {
        System.out.flush();
        System.err.flush();
        System.setOut(output_buffer_stream);
        System.setErr(output_buffer_stream);
      }

      // assert ((statement.isMethodCall() && !statement.isStatic()) ?
      // inputVariables[0] != null : true);

      ExecutionOutcome r;
      try {
        r = statement.execute(inputVariables);
      } catch (SequenceExecutionException e) {
        throw new SequenceExecutionException("Problem while executing " + statement, e);
      } finally {
        if (GenInputsAbstract.capture_output) {
          System.setOut(orig_out);
          System.setErr(orig_err);
        }
      }
      assert r != null;
      if (GenInputsAbstract.capture_output) {
        output_buffer_stream.flush();
        @SuppressWarnings("DefaultCharset") // JDK 8 version does not accept UTF_8 argument
        String output_buffer_string = output_buffer.toString();
        r.set_output(output_buffer_string);
        output_buffer.reset();
      }
      outcome.set(index, r);
    }
  }

  /**
   * This method is typically used by ExecutionVisitors.
   *
   * <p>The result of executing the index-th element of the sequence.
   *
   * @param index the statement index
   * @return the outcome of the statement at index
   */
  public ExecutionOutcome getResult(int index) {
    return executionResults.get(index);
  }

  /**
   * Returns the set of test checks for the most recent execution.
   *
   * @return the {@code TestChecks} generated from the most recent execution
   */
  public TestChecks<?> getChecks() {
    if (checks == null) {
      throw new Error("getChecks() called prematurely");
    }
    return checks;
  }

  /**
   * Returns the runtime value of the index-th element of the sequence. Throws Error if that
   * element's execution did not complete normally.
   *
   * @param index which element to obtain
   * @return the runtime value of the index-th element of the sequence, or null if that value is
   *     null
   */
  private @Nullable Object getValue(int index) {
    ExecutionOutcome result = getResult(index);
    if (result instanceof NormalExecution) {
      return ((NormalExecution) result).getRuntimeValue();
    }
    throw new Error("Abnormal execution in sequence: " + this);
  }

  /**
   * Returns the list of (reference type) values created and used by the last statement of this
   * sequence. Null output values are not included.
   *
   * @return the list of values created and used by the last statement of this sequence
   */
  public List<ReferenceValue> getLastStatementValues() {
    Set<ReferenceValue> values = new LinkedHashSet<>();

    Object outputValue = getValue(sequence.size() - 1);
    Variable outputVariable = sequence.getLastVariable();
    addReferenceValue(outputVariable, outputValue, values);

    for (Variable inputVariable : sequence.getInputs(sequence.size() - 1)) {
      Object inputValue = getValue(inputVariable.index);
      addReferenceValue(inputVariable, inputValue, values);
    }

    return new ArrayList<>(values);
  }

  /**
   * If the variable has a non-String reference type, add its value to the set and also add a
   * mapping to {@link #variableMap}.
   *
   * @param variable the variable to use as a value in variableMap
   * @param value the Java value to use as a key in variableMap; this method does nothing if it is
   *     null
   * @param refValues the set of all reference values; is side-effected by this method
   */
  private void addReferenceValue(
      Variable variable, @Nullable Object value, Set<ReferenceValue> refValues) {
    if (value != null) {
      Type type = variable.getType();
      if (type.isReferenceType() && !type.isString()) {
        refValues.add(new ReferenceValue((ReferenceType) type, value));
        variableMap.put(value, variable);
      }
    }
  }

  /**
   * Returns all values computed in the sequence.
   *
   * @return the list of values computed in the sequence
   */
  public List<ReferenceValue> getAllValues() {
    Set<ReferenceValue> values = new LinkedHashSet<>();
    for (int i = 0; i < sequence.size(); i++) {
      // TODO: Should this be only reference values, not all values?
      Object value = getValue(i);
      Variable variable = sequence.getVariable(i);
      addReferenceValue(variable, value, values);
    }
    return new ArrayList<>(values);
  }

  /**
   * Returns the set of variables that have the given value in the outcome of executing this
   * sequence.
   *
   * @param value the value
   * @return the set of variables that have the given value, or null if none
   */
  public @Nullable List<Variable> getVariables(Object value) {
    Set<Variable> variables = variableMap.get(value);
    if (variables == null) {
      return null;
    } else {
      return new ArrayList<>(variables);
    }
  }

  /**
   * Returns some variable that has the given value in the outcome of executing this sequence.
   *
   * <p>Only values returned by {@link #getLastStatementValues} or {@link #getAllValues} are
   * recorded, so the value must have been returned by one of those methods.
   *
   * @param value the value, which was returned by {@link #getLastStatementValues} or {@link
   *     #getAllValues}
   * @return a variable that has the given value
   * @throws RandoopBug if no variable has been recorded for the given value
   */
  public Variable getVariable(Object value) {
    Set<Variable> variables = variableMap.get(value);
    if (variables == null) {
      // Do not call value.toString(), which can throw an exception or not terminate.
      throw new RandoopBug(
          String.format(
              "No variable has been recorded for the given value, of class %s with identity hash"
                  + " code %d; was it returned by getLastStatementValues() or getAllValues()?",
              value.getClass().getName(), System.identityHashCode(value)));
    }
    return variables.iterator().next();
  }

  /**
   * This method is typically used by ExecutionVisitors.
   *
   * @param i the statement index to test for normal execution
   * @return true if execution of the i-th statement terminated normally
   */
  private boolean isNormalExecution(int i) {
    return getResult(i) instanceof NormalExecution;
  }

  /**
   * Returns the index of the first statement whose execution did not terminate normally.
   *
   * @return the index of the first statement that did not execute normally, or -1 if every
   *     statement executed normally
   */
  public int getNonNormalExecutionIndex() {
    for (int i = 0; i < this.sequence.size(); i++) {
      if (!isNormalExecution(i)) {
        return i;
      }
    }
    return -1;
  }

  /**
   * Returns true if every statement of this sequence terminated normally.
   *
   * @return true if every statement of this sequence terminated normally
   */
  public boolean isNormalExecution() {
    return getNonNormalExecutionIndex() == -1;
  }

  /**
   * Returns the index in the sequence at which an exception of the given class (or a class
   * compatible with it) was thrown. If no such exception, returns -1.
   *
   * @param exceptionClass the exception thrown
   * @return the index in the sequence at which an exception of the given class (or a class
   *     compatible with it) was thrown. If no such exception, returns -1
   */
  private int getExceptionIndex(Class<?> exceptionClass) {
    if (exceptionClass == null) {
      throw new IllegalArgumentException("exceptionClass<?> cannot be null");
    }
    for (int i = 0; i < this.sequence.size(); i++) {
      if ((getResult(i) instanceof ExceptionalExecution)) {
        ExceptionalExecution e = (ExceptionalExecution) getResult(i);
        if (exceptionClass.isAssignableFrom(e.getException().getClass())) {
          return i;
        }
      }
    }
    return -1;
  }

  /**
   * Returns true if an exception of the given class (or a class compatible with it) was thrown
   * during this sequence's execution.
   *
   * @param exceptionClass the exception class
   * @return true if an exception compatible with the given class was thrown during this sequence's
   *     execution
   */
  public boolean throwsException(Class<?> exceptionClass) {
    return getExceptionIndex(exceptionClass) >= 0;
  }

  /**
   * Returns true if the sequence contains a non-executed statement. That happens if some statement
   * before the last one throws an exception.
   *
   * @return true if this sequence has non-executed statements, false otherwise
   */
  public boolean hasNonExecutedStatements() {
    return getNonExecutedIndex() != -1;
  }

  /**
   * Returns the index i for a non-executed statement, or -1 if there is no such index. Note that a
   * statement is considered executed even if it throws an exception.
   *
   * @return the index of a non-executed statement in this sequence
   */
  public int getNonExecutedIndex() {
    // Starting from the end of the sequence is always faster to find
    // non-executed statements.
    for (int i = this.sequence.size() - 1; i >= 0; i--) {
      if (getResult(i) instanceof NotExecuted) {
        return i;
      }
    }
    return -1;
  }

  @Override
  public int hashCode() {
    if (checks == null) {
      throw new Error("hashCode() called prematurely");
    }
    return Objects.hash(sequence, checks);
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof ExecutableSequence)) {
      return false;
    }
    ExecutableSequence that = (ExecutableSequence) obj;
    return this.sequence.equals(that.sequence) && Objects.equals(this.checks, that.checks);
  }

  /**
   * Returns true if the executed sequence has any null input values.
   *
   * @return true if there is a null input value in this sequence, false otherwise
   */
  public boolean hasNullInput() {
    return hasNullInput;
  }

  /**
   * Returns true if checks are failing or passing.
   *
   * @return true if checks are all failing, or false if all passing
   */
  public boolean hasFailure() {
    return checks != null && checks.hasErrorBehavior();
  }

  /**
   * Returns true if there are any invalid checks.
   *
   * @return true if the test checks have been set and are for invalid behavior, false otherwise
   */
  public boolean hasInvalidBehavior() {
    return checks != null && checks.hasInvalidBehavior();
  }

  /**
   * Adds a covered class to the most recent execution results of this sequence.
   *
   * @param c the class covered by the execution of this sequence
   */
  public void addCoveredClass(Class<?> c) {
    executionResults.addCoveredClass(c);
  }

  /**
   * Returns true if the given class is covered by the most recent execution of this sequence.
   *
   * @param c the class to be covered
   * @return true if the class is covered by the sequence, false otherwise
   */
  public boolean coversClass(Class<?> c) {
    return executionResults.getCoveredClasses().contains(c);
  }

  /**
   * Returns the operation from which this sequence was generated -- the operation of the last
   * statement of this sequence.
   *
   * @return the operation of the last statement of this sequence
   */
  public TypedOperation getOperation() {
    return this.sequence.getOperation();
  }

  /**
   * Returns the number of statements in this sequence.
   *
   * @return the number of statements in this sequence
   */
  public int size() {
    return sequence.size();
  }
}
