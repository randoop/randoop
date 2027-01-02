package randoop.reflection;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.Writer;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.MalformedParameterizedTypeException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.plumelib.util.EntryReader;
import org.plumelib.util.EntryReader.CommentFormat;
import org.plumelib.util.EntryReader.EntryFormat;
import org.plumelib.util.UtilPlume;
import randoop.Globals;
import randoop.condition.RandoopSpecificationError;
import randoop.condition.SpecificationCollection;
import randoop.contract.CompareToAntiSymmetric;
import randoop.contract.CompareToEquals;
import randoop.contract.CompareToReflexive;
import randoop.contract.CompareToSubs;
import randoop.contract.CompareToTransitive;
import randoop.contract.EqualsHashcode;
import randoop.contract.EqualsReflexive;
import randoop.contract.EqualsReturnsNormally;
import randoop.contract.EqualsSymmetric;
import randoop.contract.EqualsToNullRetFalse;
import randoop.contract.EqualsTransitive;
import randoop.contract.ObjectContract;
import randoop.contract.SizeToArrayLength;
import randoop.generation.ComponentManager;
import randoop.generation.literaltfidf.ScopeToLiteralStatistics;
import randoop.main.ClassNameErrorHandler;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.main.RandoopClassNameError;
import randoop.main.RandoopUsageError;
import randoop.operation.OperationParseException;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.sequence.Sequence;
import randoop.test.ContractSet;
import randoop.types.ClassOrInterfaceType;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.util.Log;
import randoop.util.MultiMap;
import randoop.util.Util;

/**
 * {@code OperationModel} represents the information context from which tests are generated. The
 * model includes:
 *
 * <ul>
 *   <li>classes under test,
 *   <li>operations of all classes,
 *   <li>any atomic code sequences derived from command-line arguments, and
 *   <li>the contracts or oracles used to generate tests.
 * </ul>
 *
 * <p>This class manages all information about generic classes internally, and instantiates any type
 * variables in operations before returning them.
 */
public final class OperationModel {

  /** The set of class declaration types for this model. */
  // TreeSet here for deterministic coverage in the systemTest runNaiveCollectionsTest()
  private final Set<ClassOrInterfaceType> classTypes = new TreeSet<>();

  /**
   * The set of input types for this model. It is set by {@link #addClassTypes}, which calls {@link
   * TypeExtractor}.
   */
  private final Set<Type> inputTypes = new TreeSet<>();

  /**
   * The inaccessible classes that the user specified as classes under test. Randoop does not test
   * them, but a call to a method that a test can access might dispatch to a method of one of them.
   * See {@link #addOmissionsFromInaccessibleClasses}.
   */
  private final Set<Class<?>> inaccessibleClasses = new LinkedHashSet<>();

  /** The set of classes used as goals in the covered-class test filter. */
  private final LinkedHashSet<Class<?>> coveredClassesGoal = new LinkedHashSet<>();

  /** The storage for constant information. */
  private final ScopeToLiteralStatistics scopeToLiteralStatistics = new ScopeToLiteralStatistics();

  /** Set of singleton sequences for values from TestValue annotated fields. */
  private final Set<Sequence> annotatedTestValues = new LinkedHashSet<>();

  /** Set of object contracts used to generate tests. */
  private final ContractSet contracts;

  /** Set of concrete operations extracted from classes. */
  private final Set<TypedOperation> operations = new TreeSet<>();

  /** Set of operations that {@link #omitMethodsPredicate} excluded from {@link #operations}. */
  private final Set<TypedOperation> omittedOperations =
      new TreeSet<>(OperationExtractor.OMITTED_OPERATION_COMPARATOR);

  /** For debugging only. */
  private final List<Pattern> omitMethods;

  /** For debugging only. */
  private List<Pattern> exemptPatterns;

  /**
   * User-supplied predicate for methods that should not be used during test generation. After
   * {@link #omitOverriddenMethods} is called, it also omits the methods that omitted methods
   * override.
   */
  private OmitMethodsPredicate omitMethodsPredicate;

  /**
   * The types that are SUT-parameters-only types. In other words, these are the types that appear
   * as formal parameters of methods in the software under test (SUT), but no methods or
   * constructors in the SUT return these types. {@link randoop.generation.DemandDrivenInputCreator}
   * tries to create values of these types.
   *
   * <p>This is populated by {@link #setSutParameterOnlyTypes}.
   */
  private final Set<Type> sutParameterOnlyTypes = new LinkedHashSet<>();

  /**
   * Create an empty model of test context.
   *
   * @param omitMethods the patterns for operations that should be omitted
   * @param exemptibleOmitMethods the patterns for operations that should be omitted, unless they
   *     match {@code exemptPatterns}
   * @param exemptPatterns the patterns for signatures of operations that {@code
   *     exemptibleOmitMethods} does not omit
   */
  private OperationModel(
      List<Pattern> omitMethods,
      List<Pattern> exemptibleOmitMethods,
      List<Pattern> exemptPatterns) {
    contracts = new ContractSet();
    contracts.add(EqualsReflexive.getInstance()); // arity=1
    contracts.add(EqualsSymmetric.getInstance()); // arity=2
    contracts.add(EqualsHashcode.getInstance()); // arity=2
    contracts.add(EqualsToNullRetFalse.getInstance()); // arity=1
    contracts.add(EqualsReturnsNormally.getInstance()); // arity=1
    contracts.add(EqualsTransitive.getInstance()); // arity=3
    contracts.add(CompareToReflexive.getInstance()); // arity=1
    contracts.add(CompareToAntiSymmetric.getInstance()); // arity=2
    contracts.add(CompareToEquals.getInstance()); // arity=2
    contracts.add(CompareToSubs.getInstance()); // arity=3
    contracts.add(CompareToTransitive.getInstance()); // arity=3
    contracts.add(SizeToArrayLength.getInstance()); // arity=1

    this.omitMethods = new ArrayList<>(omitMethods);
    this.omitMethods.addAll(exemptibleOmitMethods);
    this.exemptPatterns = exemptPatterns;
    this.omitMethodsPredicate =
        new OmitMethodsPredicate(omitMethods, exemptibleOmitMethods, exemptPatterns);
  }

  // TODO: Much or all of this should be done in the constructor, rather than having a factory
  // method.
  /**
   * Factory method to construct an operation model for a particular set of classes.
   *
   * @param accessibility the {@link AccessibilityPredicate} to test accessibility of classes and
   *     class members
   * @param reflectionPredicate the reflection predicate to determine which classes and class
   *     members are used
   * @param omitMethods the patterns for operations that should be omitted
   * @param classnames the names of classes under test
   * @param coveredClassesGoalNames the coverage goal: the names of classes to be tested by the
   *     covered class heuristic
   * @param errorHandler the handler for bad file name errors
   * @param literalsFileList the list of literals file names
   * @param operationSpecifications the collection of operation specifications
   * @return the {@link OperationModel} constructed with the given arguments
   * @throws SignatureParseException if a method signature is ill-formed
   * @throws NoSuchMethodException if an attempt is made to load a non-existent method
   * @throws RandoopClassNameError if {@code errorHandler} throws on a bad class name
   * @throws RandoopSpecificationError if a specification for one of the classes is malformed
   */
  public static OperationModel createModel(
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate,
      List<Pattern> omitMethods,
      Set<@ClassGetName String> classnames,
      Set<@ClassGetName String> coveredClassesGoalNames,
      ClassNameErrorHandler errorHandler,
      List<String> literalsFileList,
      SpecificationCollection operationSpecifications)
      throws SignatureParseException,
          NoSuchMethodException,
          RandoopClassNameError,
          RandoopSpecificationError {
    return createModel(
        accessibility,
        reflectionPredicate,
        omitMethods,
        Collections.emptyList(),
        Collections.emptyList(),
        classnames,
        Collections.emptySet(),
        coveredClassesGoalNames,
        errorHandler,
        literalsFileList,
        operationSpecifications);
  }

  /**
   * Factory method to construct an operation model for a particular set of classes.
   *
   * @param accessibility the {@link AccessibilityPredicate} to test accessibility of classes and
   *     class members
   * @param reflectionPredicate the reflection predicate to determine which classes and class
   *     members are used
   * @param omitMethods the patterns for operations that should be omitted
   * @param exemptibleOmitMethods the patterns for operations that should be omitted, unless they
   *     match {@code exemptPatterns}; typically, the default omit patterns
   * @param exemptPatterns the patterns for signatures of operations that {@code
   *     exemptibleOmitMethods} does not omit
   * @param classnames the names of classes under test; the model ignores an inaccessible class,
   *     except as described for {@code inaccessibleClassnames}, and prints a message about it
   * @param inaccessibleClassnames the names of inaccessible classes. The model has no operations
   *     for them, but if it omits a method of one of them, then it also omits each method that the
   *     omitted method overrides.
   * @param coveredClassesGoalNames the coverage goal: the names of classes to be tested by the
   *     covered class heuristic
   * @param errorHandler the handler for bad file name errors
   * @param literalsFileList the list of literals file names
   * @param operationSpecifications the collection of operation specifications
   * @return the {@link OperationModel} constructed with the given arguments
   * @throws SignatureParseException if a method signature is ill-formed
   * @throws NoSuchMethodException if an attempt is made to load a non-existent method
   * @throws RandoopClassNameError if {@code errorHandler} throws on a bad class name
   * @throws RandoopSpecificationError if a specification for one of the classes is malformed
   */
  @SuppressWarnings("PMD.ExcessiveParameterList")
  public static OperationModel createModel(
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate,
      List<Pattern> omitMethods,
      List<Pattern> exemptibleOmitMethods,
      List<Pattern> exemptPatterns,
      Set<@ClassGetName String> classnames,
      Set<@ClassGetName String> inaccessibleClassnames,
      Set<@ClassGetName String> coveredClassesGoalNames,
      ClassNameErrorHandler errorHandler,
      List<String> literalsFileList,
      SpecificationCollection operationSpecifications)
      throws SignatureParseException,
          NoSuchMethodException,
          RandoopClassNameError,
          RandoopSpecificationError {

    OperationModel model = new OperationModel(omitMethods, exemptibleOmitMethods, exemptPatterns);

    model.addClassTypes(
        accessibility, reflectionPredicate, classnames, coveredClassesGoalNames, errorHandler);
    for (String classname : inaccessibleClassnames) {
      Class<?> c = getClass(classname, errorHandler);
      if (c != null) {
        model.inaccessibleClasses.add(c);
      }
    }

    // Add methods from the classes.
    model.addOperationsFromClasses(accessibility, reflectionPredicate, operationSpecifications);
    model.addOmissionsFromInaccessibleClasses(accessibility, reflectionPredicate);
    // Add methods from the --methodlist command-line argument.
    model.operations.addAll(
        model.getOperationsFromFile(
            GenInputsAbstract.methodlist,
            accessibility,
            reflectionPredicate,
            operationSpecifications));
    // Add the constructor "Object()".
    model.addObjectConstructor();
    // An operation that is omitted in one place but added in another is not omitted.
    // Do not use removeAll, which might use the ordering of model.operations.  That ordering does
    // not distinguish some overloads.
    for (TypedOperation operation : model.operations) {
      if (operation.isMethodCall() || operation.isConstructorCall()) {
        model.omittedOperations.remove(operation);
      }
    }
    model.omitOverriddenMethods();

    if (GenInputsAbstract.call_non_sut_methods) {
      model.setSutParameterOnlyTypes();
    }

    return model;
  }

  /**
   * Factory method to construct an operation model for a particular set of classes without an
   * omit-methods list or behavior specifications.
   *
   * @param accessibility the {@link randoop.reflection.AccessibilityPredicate} to test
   *     accessibility of classes and class members
   * @param reflectionPredicate the reflection predicate to determine which classes and class
   *     members are used
   * @param classnames the names of classes under test
   * @param coveredClassnames the names of classes to be tested by exercised heuristic
   * @param errorHandler the handler for bad file name errors
   * @param literalsFileList the list of literals file names
   * @return the operation model for the parameters
   * @throws SignatureParseException if a method signature is ill-formed
   * @throws NoSuchMethodException if an attempt is made to load a non-existent method
   * @throws RandoopClassNameError if {@code errorHandler} throws on a bad class name
   * @throws RandoopSpecificationError if a specification for one of the classes is malformed
   */
  /*package*/ static OperationModel createModel(
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate,
      Set<@ClassGetName String> classnames,
      Set<@ClassGetName String> coveredClassnames,
      ClassNameErrorHandler errorHandler,
      List<String> literalsFileList)
      throws NoSuchMethodException,
          SignatureParseException,
          RandoopClassNameError,
          RandoopSpecificationError {
    return createModel(
        accessibility,
        reflectionPredicate,
        new ArrayList<>(0),
        classnames,
        coveredClassnames,
        errorHandler,
        literalsFileList,
        null);
  }

  /**
   * Factory method to construct an operation model for a particular set of classes without behavior
   * specifications.
   *
   * @param accessibility the {@link AccessibilityPredicate} to test accessibility of classes and
   *     class members
   * @param reflectionPredicate the reflection predicate to determine which classes and class
   *     members are used
   * @param omitMethods the patterns for operations that should be omitted
   * @param classnames the names of classes under test
   * @param coveredClassnames the names of classes to be tested by covered class heuristic
   * @param errorHandler the handler for bad file name errors
   * @param literalsFileList the list of literals file names
   * @return the {@link OperationModel} constructed with the given arguments
   * @throws SignatureParseException if a method signature is ill-formed
   * @throws NoSuchMethodException if an attempt is made to load a non-existent method
   * @throws RandoopClassNameError if {@code errorHandler} throws on a bad class name
   * @throws RandoopSpecificationError if a specification for one of the classes is malformed
   */
  public static OperationModel createModel(
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate,
      List<Pattern> omitMethods,
      Set<@ClassGetName String> classnames,
      Set<@ClassGetName String> coveredClassnames,
      ClassNameErrorHandler errorHandler,
      List<String> literalsFileList)
      throws NoSuchMethodException,
          SignatureParseException,
          RandoopClassNameError,
          RandoopSpecificationError {
    return createModel(
        accessibility,
        reflectionPredicate,
        omitMethods,
        classnames,
        coveredClassnames,
        errorHandler,
        literalsFileList,
        null);
  }

  /**
   * Adds literal sequences/statistics to the component manager.
   *
   * <p>Reads external {@code --literals-file} entries (ignoring the token {@code "CLASSES"}) into
   * {@link #scopeToLiteralStatistics}, and attaches the statistics to {@code compMgr} when needed.
   *
   * @param compMgr the component manager
   */
  public void addClassLiterals(ComponentManager compMgr) {
    if (GenInputsAbstract.literals_level == GenInputsAbstract.ClassLiteralsMode.NONE) {
      return;
    }
    // Add sequences from external literals files (ignore "CLASSES").
    Map<ClassOrInterfaceType, Set<Sequence>> sequencesPerType = new LinkedHashMap<>();
    for (String literalsFile : GenInputsAbstract.literals_file) {
      if (literalsFile.equals("CLASSES")) {
        continue;
      }
      // Parse external literals file and record the sequences provided by LiteralFileReader in
      // scopeToLiteralStatistics.
      // If a class appears multiple times (or is also mined from bytecode),
      // numClasses/numClassesWith become inflated, which distorts TF-IDF.
      MultiMap<ClassOrInterfaceType, Sequence> fileToValues = LiteralFileReader.parse(literalsFile);
      for (ClassOrInterfaceType type : fileToValues.keySet()) {
        Collection<Sequence> sequences = fileToValues.getValues(type);
        sequencesPerType.computeIfAbsent(type, __ -> new LinkedHashSet<>()).addAll(sequences);
        for (Sequence seq : sequences) {
          scopeToLiteralStatistics.incrementNumUses(type, seq, 1);
        }
      }
    }
    for (Map.Entry<ClassOrInterfaceType, Set<Sequence>> e : sequencesPerType.entrySet()) {
      scopeToLiteralStatistics.recordSequencesInClass(e.getKey(), e.getValue());
    }

    // Attach statistics to the component manager only when they will be used.
    if (shouldUseLiteralStatistics()) {
      compMgr.setScopeToLiteralStatistics(scopeToLiteralStatistics);
    }

    // Do not add literals to the pool (even if literals_level == ALL), because they will be added
    // later, on demand, by `ComponentManager.getSequencesForParam()`.
  }

  /**
   * Returns true if Randoop should mine literals from bytecode.
   *
   * @return true if TF-IDF is enabled, or if the special token "CLASSES" appears in {@code
   *     --literals-file}; false otherwise
   */
  private boolean shouldMineLiteralsFromBytecode() {
    return GenInputsAbstract.literal_tfidf || GenInputsAbstract.literals_file.contains("CLASSES");
  }

  /**
   * Returns true if literal statistics are needed during generation.
   *
   * @return true if literal mining is enabled or any literals file is provided (including
   *     "CLASSES"); false otherwise
   */
  private boolean shouldUseLiteralStatistics() {
    return GenInputsAbstract.literals_level != GenInputsAbstract.ClassLiteralsMode.NONE
        && (shouldMineLiteralsFromBytecode() || !GenInputsAbstract.literals_file.isEmpty());
  }

  /**
   * Given a file containing fully-qualified method signatures, returns the operations for them.
   *
   * @param file a file that contains method or constructor signatures, one per line. If null, this
   *     method returns an empty map.
   * @return a map from each class type to its methods and constructors that were read from the file
   * @throws OperationParseException if a method signature cannot be parsed
   */
  public static MultiMap<Type, TypedClassOperation> readOperations(@Nullable Path file)
      throws OperationParseException {
    return readOperations(file, false);
  }

  /**
   * Given a file containing fully-qualified method signatures, returns the operations for them.
   *
   * @param file a file that contains method or constructor signatures, one per line. If null, this
   *     method returns an empty map.
   * @param ignoreParseError if true, ignore parse errors (skip malformed signatures)
   * @return a map from each class type to its methods and constructors that were read from the file
   * @throws OperationParseException if a method signature cannot be parsed
   */
  public static MultiMap<Type, TypedClassOperation> readOperations(
      @Nullable Path file, boolean ignoreParseError) throws OperationParseException {
    if (file != null) {
      try (EntryReader er =
          new EntryReader(file, EntryFormat.DEFAULT, new CommentFormat("(//|#).*$"), null)) {
        return readOperations(er, ignoreParseError);
      } catch (IOException e) {
        String message =
            String.format(
                "Error while reading file %s: %s%n", Util.pathAndAbsolute(file), e.getMessage());
        throw new RandoopUsageError(message, e);
      }
    }
    return new MultiMap<>(0);
  }

  /**
   * Returns operations read from the given EntryReader, which contains fully-qualified method
   * signatures.
   *
   * @param er the EntryReader to read from
   * @param ignoreParseError if true, ignore parse errors (skip malformed signatures)
   * @return contents of the file, as a map from classes to operations
   */
  private static MultiMap<Type, TypedClassOperation> readOperations(
      EntryReader er, boolean ignoreParseError) {
    MultiMap<Type, TypedClassOperation> operationsMap = new MultiMap<>();
    for (String line : er) {
      String sig = line.trim();
      TypedClassOperation operation;
      try {
        operation =
            signatureToOperation(
                sig, AccessibilityPredicate.IS_ANY, new EverythingAllowedPredicate());
      } catch (SignatureParseException e) {
        if (ignoreParseError) {
          continue;
        } else {
          throw new RandoopUsageError(
              String.format("%s:%d: %s", er.getFileName(), er.getLineNumber(), e), e);
        }
      } catch (FailedPredicateException e) {
        throw new RandoopBug("This can't happen", e);
      } catch (RandoopSpecificationError e) {
        throw new RandoopUsageError(
            String.format("%s:%d: %s", er.getFileName(), er.getLineNumber(), e.getMessage()), e);
      }
      TypeTuple inputTypes = operation.getInputTypes();
      if (!inputTypes.isEmpty()) {
        operationsMap.add(inputTypes.get(0), operation);
      }
    }
    return operationsMap;
  }

  /**
   * Returns operations read from the given stream, which contains fully-qualified method
   * signatures.
   *
   * @param is the stream from which to read
   * @param filename the file name to use in diagnostic messages
   * @return contents of the file, as a map from classes to operations
   */
  public static MultiMap<Type, TypedClassOperation> readOperations(
      InputStream is, String filename) {
    return readOperations(is, filename, false);
  }

  /**
   * Returns operations read from the given stream, which contains fully-qualified method
   * signatures.
   *
   * @param is the stream from which to read
   * @param filename the file name to use in diagnostic messages
   * @param ignoreParseError if true, ignore parse errors (skip malformed signatures)
   * @return contents of the file, as a map from classes to operations
   */
  public static MultiMap<Type, TypedClassOperation> readOperations(
      InputStream is, String filename, boolean ignoreParseError) {
    if (is == null) {
      throw new RandoopBug("input stream is null for file " + filename);
    }
    // Read method omissions from user-provided file
    try (EntryReader er =
        new EntryReader(is, "UTF-8", filename, EntryFormat.DEFAULT, CommentFormat.SHELL, null)) {
      return readOperations(er, ignoreParseError);
    } catch (IOException e) {
      String message =
          String.format(
              "Error while reading file %s: %s%n",
              Util.filenameAndAbsolute(filename), e.getMessage());
      throw new RandoopUsageError(message, e);
    }
  }

  /**
   * Returns the set of types for classes under test.
   *
   * @return the set of class types
   */
  public Set<ClassOrInterfaceType> getClassTypes() {
    return classTypes;
  }

  /**
   * Returns the set of {@code Class<?>} objects that are the goals for the covered class heuristic.
   *
   * @return the set of covered classes
   */
  public Set<Class<?>> getCoveredClassesGoal() {
    return coveredClassesGoal;
  }

  /**
   * Returns the set of input types that occur as parameters in classes under test.
   *
   * @return the set of input types that occur in classes under test
   * @see TypeExtractor
   */
  public Set<Type> getInputTypes() {
    // TODO this is not used, should it be? or should it even be here?
    return inputTypes;
  }

  /**
   * Returns the operations of this model as a list.
   *
   * @return the operations of this model
   */
  public List<TypedOperation> getOperations() {
    return new ArrayList<>(operations);
  }

  /**
   * Returns the (non-null) set of SUT-parameter-only types. May be empty. Demand-driven input
   * creator {@link randoop.generation.DemandDrivenInputCreator} creates sequences for these types.
   *
   * @return the SUT-parameter-only types
   */
  public Set<Type> getSutParameterOnlyTypes() {
    return sutParameterOnlyTypes;
  }

  /**
   * Returns all {@link ObjectContract} objects for this run of Randoop. Includes Randoop defaults
   * and {@link randoop.CheckRep} annotated methods.
   *
   * @return the list of contracts
   */
  public ContractSet getContracts() {
    return contracts;
  }

  /**
   * Returns the user-specified predicate for methods that should not be called.
   *
   * @return the user-specified predicate for methods that should not be called
   */
  public OmitMethodsPredicate getOmitMethodsPredicate() {
    return omitMethodsPredicate;
  }

  /**
   * Returns the set of singleton sequences for values from {@code @TestValue} annotated fields.
   *
   * @return sequences that get fields annotated with {@code @TestValue}
   */
  public Set<Sequence> getAnnotatedTestValues() {
    return annotatedTestValues;
  }

  /** Output the operations of this model, if logging is enabled. */
  public void log() {
    if (Log.isLoggingOn()) {
      logOperations(GenInputsAbstract.log);
    }
  }

  /**
   * Output the operations of this model to {@code out}, if logging is enabled.
   *
   * @param out the PrintStream on which to produce output
   */
  public void logOperations(PrintStream out) {
    logOperations(new PrintWriter(new BufferedWriter(new OutputStreamWriter(out, UTF_8))));
  }

  /**
   * Output the operations of this model, if logging is enabled.
   *
   * @param out the Writer on which to produce output
   */
  public void logOperations(Writer out) {
    try {
      writeOperations(out, "Operations", operations);
      writeOperations(out, "Omitted operations", omittedOperations);
      out.flush();
    } catch (IOException e) {
      throw new RandoopBug("Error while logging operations", e);
    }
  }

  /**
   * Writes a heading that contains the label and the number of operations, then writes each
   * operation on its own line.
   *
   * @param out the Writer on which to produce output
   * @param label the label for the heading
   * @param ops the operations to write
   * @throws IOException if writing fails
   */
  private static void writeOperations(Writer out, String label, Set<TypedOperation> ops)
      throws IOException {
    out.write(label + ": (" + ops.size() + ")" + Globals.lineSep);
    for (TypedOperation t : ops) {
      out.write("  " + t + Globals.lineSep);
    }
  }

  /** Print a verbose representation of the model, if logging is enabled. */
  public void dumpModel() {
    if (Log.isLoggingOn()) {
      dumpModel(GenInputsAbstract.log);
    }
  }

  /**
   * Print a verbose representation of the model to {@code out}.
   *
   * @param out the PrintStream on which to produce output
   */
  public void dumpModel(PrintStream out) {
    dumpModel(new PrintWriter(new BufferedWriter(new OutputStreamWriter(out, UTF_8))));
  }

  /**
   * Print a verbose representation of the model to {@code out}.
   *
   * @param out the Writer on which to produce output
   */
  public void dumpModel(Writer out) {
    try {
      out.write(String.format("Model with hashcode %s:%n", hashCode()));
      out.write(String.format("  classTypes = %s%n", classTypes));
      out.write(String.format("  inputTypes = %s%n", inputTypes));
      out.write(String.format("  coveredClassesGoal = %s%n", coveredClassesGoal));
      out.write(String.format("  scopeToLiteralStatistics = %s%n", scopeToLiteralStatistics));
      out.write(String.format("  annotatedTestValues = %s%n", annotatedTestValues));
      out.write(String.format("  contracts = %s%n", contracts));
      out.write(String.format("  omitMethods = [%n"));
      for (Pattern p : omitMethods) {
        out.write(String.format("    %s%n", p));
      }
      out.write(String.format("  ]%n"));
      out.write(String.format("  exemptPatterns = %s%n", exemptPatterns));
      // Use logOperations instead: out.write(String.format("  operations = %s%n", operations));
      logOperations(out);
    } catch (IOException ioe) {
      throw new Error(ioe);
    }
  }

  /**
   * Gathers class types to be used in a run of Randoop and adds them to this {@code
   * OperationModel}. Specifically, collects types for classes-under-test, objects for covered-class
   * heuristic, concrete input types, annotated test values, and literal values. It operates by
   * converting from strings to {@code Class} objects. Also collects annotated test values, and
   * class literal values used in test generation. Adds each inaccessible class only to {@link
   * #inaccessibleClasses}, and prints a message about it.
   *
   * @param accessibility the accessibility predicate
   * @param reflectionPredicate the predicate to determine which reflection objects are used
   * @param classnames the names of classes-under-test
   * @param coveredClassesGoalNames the names of classes used as goals in the covered-class
   *     heuristic
   * @param errorHandler the handler for bad class names
   * @throws RandoopClassNameError if {@code errorHandler} throws on a bad class name
   * @throws RandoopSpecificationError if a specification for a member of one of the classes is
   *     malformed
   */
  private void addClassTypes(
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate,
      Set<@ClassGetName String> classnames,
      Set<@ClassGetName String> coveredClassesGoalNames,
      ClassNameErrorHandler errorHandler)
      throws RandoopClassNameError, RandoopSpecificationError {
    ReflectionManager mgr = new ReflectionManager(accessibility);
    mgr.add(new DeclarationExtractor(this.classTypes, reflectionPredicate));
    mgr.add(new TypeExtractor(this.inputTypes, accessibility));
    mgr.add(new TestValueExtractor(this.annotatedTestValues));
    mgr.add(new CheckRepExtractor(this.contracts));

    // Mine literals only when requested via flags or CLASSES.
    if (shouldMineLiteralsFromBytecode()) {
      mgr.add(new ClassLiteralExtractor(this.scopeToLiteralStatistics));
    }

    // Collect classes under test
    int succeeded = 0;
    for (String classname : classnames) {
      Class<?> c;
      try {
        c = getClass(classname, errorHandler);
      } catch (RandoopClassNameError e) {
        // System.out.println();
        // System.out.println(e.getMessage());
        // System.out.println();
        // continue;
        throw new RandoopUsageError("Could not load class " + classname + ": " + e.getMessage(), e);
      }
      // Note that c could be null if errorHandler just warns on bad names
      if (c != null) {
        // Don't exclude abstract classes and interfaces.  They cannot be instantiated, but they can
        // be a return type, so Randoop can obtain variables of those declared types.
        if (!accessibility.isAccessible(c)) {
          System.out.printf(
              "Ignoring non-accessible %s specified via --testclass or --classlist.%n", c);
          inaccessibleClasses.add(c);
        } else {
          try {
            mgr.apply(c);
            succeeded++;
          } catch (RandoopSpecificationError e) {
            // A malformed specification is a user error; do not silently ignore the class.
            throw e;
          } catch (Throwable e) {
            System.out.printf(
                "Cannot get methods for %s specified via "
                    + "--testclass or --classlist due to exception:%n%s%n",
                c.getName(), UtilPlume.stackTraceToString(e));
          }
        }
      }
    }
    if (GenInputsAbstract.progressdisplay) {
      if (succeeded == classnames.size()) {
        System.out.printf("%nWill try to generate tests for %d classes.%n", succeeded);
      } else {
        System.out.printf(
            "%nWill try to generate tests for %d out of %d classes.%n",
            succeeded, classnames.size());
      }
    }

    // Collect covered classes
    for (String classname : coveredClassesGoalNames) {
      Class<?> c = getClass(classname, errorHandler);
      if (c != null && !c.isInterface()) {
        coveredClassesGoal.add(c);
      }
    }
  }

  /**
   * Returns the class whose name is {@code classname}. A wrapper around Class.forName.
   *
   * @param classname the name of a class or primitive type
   * @param errorHandler is called if no such class exists
   * @return the Class whose name is {@code classname}. May return null if {@code errorHandler} just
   *     warns on bad names.
   * @throws RandoopClassNameError if {@code errorHandler} throws on a bad class name
   */
  private static @Nullable Class<?> getClass(
      @ClassGetName String classname, ClassNameErrorHandler errorHandler)
      throws RandoopClassNameError {
    try {
      return TypeNames.getTypeForName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      errorHandler.handle(classname, e);
    } catch (Throwable e) {
      Throwable cause = e.getCause();
      errorHandler.handle(classname, cause != null ? cause : e);
    }
    return null;
  }

  /**
   * Adds operations to this {@link OperationModel} from all of the classes of {@link #classTypes}.
   *
   * @param accessibility the accessibility predicate
   * @param reflectionPredicate the reflection predicate
   * @param operationSpecifications the collection of {@link
   *     randoop.condition.specification.OperationSpecification}
   * @throws RandoopSpecificationError if a specification for one of the classes is malformed
   */
  private void addOperationsFromClasses(
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate,
      SpecificationCollection operationSpecifications)
      throws RandoopSpecificationError {
    ReflectionManager mgr = new ReflectionManager(accessibility);
    Iterator<ClassOrInterfaceType> itor = classTypes.iterator();
    while (itor.hasNext()) {
      ClassOrInterfaceType classType = itor.next();
      Log.logPrintf("addOperationsFromClasses: classType=%s%n", classType);
      try {
        OperationExtractor extractor =
            OperationExtractor.extract(
                mgr,
                classType,
                reflectionPredicate,
                omitMethodsPredicate,
                accessibility,
                operationSpecifications);
        Collection<TypedOperation> oneClassOperations = extractor.getOperations();
        Log.logPrintf("addOperationsFromClasses: classType=%s%n", classType);
        for (TypedOperation op : oneClassOperations) {
          Log.logPrintf("    %s%n", op);
        }
        operations.addAll(oneClassOperations);
        omittedOperations.addAll(extractor.getOmittedOperations());
      } catch (RandoopSpecificationError e) {
        // A malformed specification is a user error; do not silently drop the class.
        throw e;
      } catch (Throwable e) {
        // TODO: What is an example of this?  Should an error be raised, rather than this
        // easy-to-overlook output?
        System.out.printf(
            "Removing %s from the classes under test due to problem extracting operations:%n%s%n",
            classType, UtilPlume.stackTraceToString(e));
        itor.remove();
      }
    }
  }

  /**
   * Adds to {@link #omittedOperations} each omitted method of each class in {@link
   * #inaccessibleClasses}, so that {@link #omitOverriddenMethods} omits the methods that it
   * overrides. Adds no operation to {@link #operations}.
   *
   * @param accessibility the accessibility predicate
   * @param reflectionPredicate the reflection predicate
   */
  private void addOmissionsFromInaccessibleClasses(
      AccessibilityPredicate accessibility, ReflectionPredicate reflectionPredicate) {
    ReflectionManager mgr = new ReflectionManager(accessibility);
    for (Class<?> c : inaccessibleClasses) {
      try {
        OperationExtractor extractor =
            OperationExtractor.extract(
                mgr,
                // Use the raw type, because reflection might be unable to read the type parameters.
                ClassOrInterfaceType.forType(c),
                reflectionPredicate,
                omitMethodsPredicate,
                accessibility,
                null);
        omittedOperations.addAll(extractor.getOmittedOperations());
      } catch (Throwable e) {
        // For example, RawSignature rejects a class name that is not a Java identifier.
        System.out.printf("Cannot determine which methods of %s to omit: %s%n", c.getName(), e);
      }
    }
  }

  /**
   * Constructs an operation from every method signature in the given file.
   *
   * @param methodSignatures_file the file containing the signatures; if null, return the empty list
   * @param accessibility the accessibility predicate
   * @param reflectionPredicate the reflection predicate
   * @param operationSpecifications the collection of operation specifications, or null
   * @return operations read from the file
   * @throws SignatureParseException if any signature is syntactically invalid
   * @throws RandoopSpecificationError if a method's specification is malformed or does not compile
   */
  private List<TypedClassOperation> getOperationsFromFile(
      @Nullable Path methodSignatures_file,
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate,
      @Nullable SpecificationCollection operationSpecifications)
      throws SignatureParseException, RandoopSpecificationError {
    List<TypedClassOperation> result = new ArrayList<>();
    if (methodSignatures_file == null) {
      return result;
    }
    try (EntryReader reader =
        new EntryReader(
            methodSignatures_file, EntryFormat.DEFAULT, new CommentFormat("(//|#).*$"), null)) {
      for (String line : reader) {
        String sig = line.trim();
        if (!sig.isEmpty()) {
          try {
            Executable executable = signatureToExecutable(sig, accessibility, reflectionPredicate);
            // Test this first, because an omitted method matters even if Randoop cannot read a type
            // that it uses:  omitOverriddenMethods also omits the methods that it overrides.
            TypedClassOperation erasedOperation = TypedOperation.forErasure(executable);
            if (omitMethodsPredicate.shouldOmit(erasedOperation)) {
              omittedOperations.add(erasedOperation);
              continue;
            }
            TypedClassOperation operation = executableToOperation(executable, sig, accessibility);
            String readError = OperationExtractor.findReadError(operation);
            if (readError != null) {
              System.out.printf(
                  "Ignoring %s because Randoop cannot read a type that it uses:%n%s%n",
                  sig, readError);
              continue;
            }
            if (operationSpecifications != null) {
              operation.addExecutableSpecification(
                  operationSpecifications.getExecutableSpecification(executable));
            }
            result.add(operation);
          } catch (FailedPredicateException e) {
            System.out.printf("Ignoring %s that failed predicate: %s%n", sig, e.getMessage());
          } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
            // To test whether the types in the signature are accessible, executableToOperation
            // reads the type parameters of a generic class, which reflection might be unable to
            // read.
            System.out.printf(
                "Ignoring %s because Randoop cannot read a type that it uses:%n%s%n", sig, e);
          }
        }
      }
    } catch (IOException e) {
      throw new RandoopUsageError(
          "Problem reading file " + Util.pathAndAbsolute(methodSignatures_file), e);
    }
    return result;
  }

  /**
   * Given a signature, returns the method or constructor it represents.
   *
   * @param signature the operation's signature, in Randoop's format
   * @param accessibility the accessibility predicate
   * @param reflectionPredicate the reflection predicate
   * @return the method or constructor that the signature represents
   * @throws FailedPredicateException if the accessibility or reflection predicate returns false on
   *     the class or the method or constructor, or if the accessibility predicate returns false on
   *     a type in its signature
   * @throws SignatureParseException if the signature cannot be parsed
   * @throws RandoopSpecificationError if a specification derived from the method's annotations does
   *     not compile
   */
  public static TypedClassOperation signatureToOperation(
      String signature,
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate)
      throws SignatureParseException, FailedPredicateException, RandoopSpecificationError {
    return executableToOperation(
        signatureToExecutable(signature, accessibility, reflectionPredicate),
        signature,
        accessibility);
  }

  /**
   * Returns the method or constructor that {@code signature} represents.
   *
   * @param signature the signature of a method or constructor, in Randoop's format
   * @param accessibility the accessibility predicate
   * @param reflectionPredicate the reflection predicate
   * @return the method or constructor that {@code signature} represents
   * @throws FailedPredicateException if the accessibility or reflection predicate returns false on
   *     the class or the method or constructor
   * @throws SignatureParseException if the signature cannot be parsed
   */
  private static Executable signatureToExecutable(
      String signature,
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate)
      throws SignatureParseException, FailedPredicateException {
    AccessibleObject accessibleObject =
        SignatureParser.parse(signature, accessibility, reflectionPredicate);
    if (accessibleObject == null) {
      throw new FailedPredicateException(
          String.format(
              "accessibleObject is null for %s, typically due to predicates: %s, %s",
              signature, accessibility, reflectionPredicate));
    }
    return (Executable) accessibleObject;
  }

  /**
   * Returns the operation that calls {@code executable}.
   *
   * @param executable a method or constructor
   * @param signature the signature of {@code executable}, in Randoop's format; used for diagnostics
   * @param accessibility the accessibility predicate
   * @return the operation that calls {@code executable}
   * @throws FailedPredicateException if the accessibility predicate returns false on a type in the
   *     signature of {@code executable}
   * @throws RandoopSpecificationError if a specification derived from the method's annotations does
   *     not compile
   */
  private static TypedClassOperation executableToOperation(
      Executable executable, String signature, AccessibilityPredicate accessibility)
      throws FailedPredicateException, RandoopSpecificationError {
    TypedClassOperation operation =
        executable instanceof Constructor
            ? TypedOperation.forConstructor((Constructor<?>) executable)
            : TypedOperation.forMethod((Method) executable);
    if (!OperationExtractor.typesAreAccessible(operation, accessibility)) {
      throw new FailedPredicateException(
          "Ignoring signature " + signature + " that mentions a non-accessible type");
    }
    return operation;
  }

  /**
   * Omits every method that an omitted method overrides, because a call to it might dispatch to the
   * omitted method at run time. Moves such methods from {@link #operations} to {@link
   * #omittedOperations}, and updates {@link #omitMethodsPredicate} to omit them.
   */
  @SuppressWarnings(
      "ReferenceEquality") // omittingOverriddenMethods returns its receiver if unchanged
  private void omitOverriddenMethods() {
    OmitMethodsPredicate newPredicate =
        omitMethodsPredicate.omittingOverriddenMethods(omittedOperations);
    if (newPredicate == omitMethodsPredicate) {
      return;
    }
    omitMethodsPredicate = newPredicate;
    // No omit pattern matches any element of `operations`, so test only whether an omitted method
    // overrides it.
    Iterator<TypedOperation> itor = operations.iterator();
    while (itor.hasNext()) {
      TypedOperation operation = itor.next();
      if (operation instanceof TypedClassOperation
          && omitMethodsPredicate.isOverriddenByOmittedMethod(
              (TypedClassOperation) operation, null)) {
        itor.remove();
        omittedOperations.add(operation);
      }
    }
  }

  /** Creates and adds the Object class default constructor call to the concrete operations. */
  private void addObjectConstructor() {
    Constructor<?> objectConstructor;
    try {
      objectConstructor = Object.class.getConstructor();
    } catch (NoSuchMethodException e) {
      throw new RandoopBug("unable to load java.lang.Object() constructor", e);
    }
    TypedClassOperation operation = TypedOperation.forConstructor(objectConstructor);
    classTypes.add(operation.getDeclaringType());
    operations.add(operation);
  }

  /**
   * Sets field {@link OperationModel#sutParameterOnlyTypes} to SUT-parameter types that are not
   * SUT-return types.
   *
   * <p>The raw type of the outer instance of an inner class, such as {@code Outer}, stands for each
   * instantiation of the outer class. It is a SUT-return type if a SUT operation that the outer
   * class declares, such as a constructor, returns any instantiation of it. An operation that
   * another class declares, such as a method {@code Outer<T> getOuter()} of the inner class, does
   * not make the raw type a SUT-return type, because the operation might itself need an outer
   * instance.
   */
  private void setSutParameterOnlyTypes() {
    // `outputTypes` is all return types of all SUT operations.
    Set<Type> outputTypes = new LinkedHashSet<>();
    // The raw type of the outer instance of each inner class that a SUT operation constructs.
    Set<Type> rawOuterTypes = new LinkedHashSet<>();
    // The raw type of each class that declares a SUT operation that returns an instantiation of the
    // class.
    Set<Type> rawSelfReturningTypes = new LinkedHashSet<>();
    for (TypedOperation operation : operations) {
      Type outputType = operation.getOutputType();
      if (outputType != null) {
        outputTypes.add(outputType);
      }
      if (operation instanceof TypedClassOperation) {
        ClassOrInterfaceType declaringType = ((TypedClassOperation) operation).getDeclaringType();
        ClassOrInterfaceType enclosingType = declaringType.getEnclosingType();
        if (operation.isConstructorCall() && enclosingType != null) {
          rawOuterTypes.add(enclosingType.getRawtype());
        }
        Type rawDeclaringType = declaringType.getRawtype();
        if (outputType != null && outputType.getRawtype().equals(rawDeclaringType)) {
          rawSelfReturningTypes.add(rawDeclaringType);
        }
      }
    }
    rawOuterTypes.retainAll(rawSelfReturningTypes);
    outputTypes.addAll(rawOuterTypes);

    // Filter out non-receiver types and Object from the input types.
    Set<Type> filteredInputTypes = new LinkedHashSet<>();
    for (Type inputType : inputTypes) {
      if (!inputType.isNonreceiverType() && !inputType.isArray() && !inputType.isObject()) {
        filteredInputTypes.add(inputType);
      }
    }

    // Compute field `sutParameterOnlyTypes` as the input types that are not in the output types.
    Set<Type> computed = new LinkedHashSet<>(filteredInputTypes);
    computed.removeAll(outputTypes);
    sutParameterOnlyTypes.clear();
    sutParameterOnlyTypes.addAll(computed);
  }
}
