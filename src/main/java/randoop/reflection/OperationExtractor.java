package randoop.reflection;

import java.lang.annotation.AnnotationFormatError;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.MalformedParameterizedTypeException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.TreeSet;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.reflection.Signatures;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.StringsPlume;
import randoop.CheckRep;
import randoop.condition.RandoopSpecificationError;
import randoop.condition.SpecificationCollection;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.operation.ConstructorCall;
import randoop.operation.EnumConstant;
import randoop.operation.MethodCall;
import randoop.operation.Operation;
import randoop.operation.ReceiverCaster;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.types.ClassOrInterfaceType;
import randoop.types.NonParameterizedType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.types.UnreadableTypes;
import randoop.util.Log;

/**
 * OperationExtractor is a {@link ClassVisitor} that creates a collection of {@link TypedOperation}
 * objects for a particular {@link ClassOrInterfaceType} through its visit methods as called by
 * {@link ReflectionManager#apply(Class)}.
 *
 * <p>The returned operations (available by calling the {@link #getOperations()} method) contain any
 * relevant specification from {@code operationSpecifications}.
 *
 * @see ReflectionManager
 * @see ClassVisitor
 */
public class OperationExtractor extends DefaultClassVisitor {

  /**
   * Orders omitted operations, each of which is a method or constructor call. Unlike the natural
   * ordering, distinguishes overloads whose operations have the same types because {@link
   * TypedOperation#forErasure} could not read their parameter types.
   */
  /*package*/ static final Comparator<TypedOperation> OMITTED_OPERATION_COMPARATOR =
      Comparator.<TypedOperation>naturalOrder()
          // The string representation of a class contains its binary name, which is unique.  The
          // string representation of a RawSignature is not unique.
          .thenComparing(
              op ->
                  Arrays.toString(
                      ((TypedClassOperation) op).getRawSignature().getParameterTypes()));

  /** If true, produce debugging output to the Randoop log. */
  private static boolean debug = false;

  /** The type of the declaring class for the collected operations. */
  private ClassOrInterfaceType classType;

  /**
   * True if reflection can read the declaration of the class of {@link #classType} and those of the
   * types on which it depends. If false, the extractor uses only some static members; see {@link
   * #isUsable}.
   */
  private final boolean isClassReadable;

  /** The operations collected by the extractor. This is the product of applying the visitor. */
  private final Collection<TypedOperation> operations = new TreeSet<>();

  /** The operations that the extractor omitted because {@link #omitPredicate} matched them. */
  private final Collection<TypedOperation> omittedOperations =
      new TreeSet<>(OMITTED_OPERATION_COMPARATOR);

  /** The reflection policy for collecting operations. */
  private final ReflectionPredicate reflectionPredicate;

  /** The predicate to test whether to omit an operation. */
  private OmitMethodsPredicate omitPredicate;

  /** The predicate to test accessibility. */
  private final AccessibilityPredicate accessibilityPredicate;

  /**
   * The specifications (pre/post/throws-conditions), or null. Any relevant one is added to the
   * {@code execSpec} field of the returned {@link TypedOperation}.
   */
  private final @Nullable SpecificationCollection operationSpecifications;

  /**
   * Returns the public operations in the class that satisfy the default reflection predicate.
   *
   * <p>Omits no methods (that is, uses {@link OmitMethodsPredicate#NO_OMISSION}) and attaches no
   * specifications to the operations.
   *
   * @param clazz the declaring class for collected operations
   * @return the public operations in the class that satisfy the default reflection predicate
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(Class<?> clazz) throws RandoopSpecificationError {
    return operations(ClassOrInterfaceType.forClass(clazz));
  }

  /**
   * Returns the public operations in the class that satisfy the default reflection predicate.
   *
   * <p>Omits no methods (that is, uses {@link OmitMethodsPredicate#NO_OMISSION}) and attaches no
   * specifications to the operations.
   *
   * @param classType the declaring class for collected operations
   * @return the public operations in the class that satisfy the default reflection predicate
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(ClassOrInterfaceType classType)
      throws RandoopSpecificationError {
    return operations(
        classType, new DefaultReflectionPredicate(), AccessibilityPredicate.IS_PUBLIC);
  }

  /**
   * Returns the public operations in the classes that satisfy the default reflection predicate.
   *
   * <p>Omits no methods (that is, uses {@link OmitMethodsPredicate#NO_OMISSION}) and attaches no
   * specifications to the operations.
   *
   * @param classTypes the declaring classes for collected operations
   * @return the public operations in the classes that satisfy the default reflection predicate
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(Collection<ClassOrInterfaceType> classTypes)
      throws RandoopSpecificationError {
    return operations(
        classTypes, new DefaultReflectionPredicate(), AccessibilityPredicate.IS_PUBLIC);
  }

  /**
   * Returns the operations in the class that satisfy the given predicates.
   *
   * @param clazz the declaring class for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param accessibilityPredicate the predicate for test accessibility
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      Class<?> clazz,
      ReflectionPredicate reflectionPredicate,
      AccessibilityPredicate accessibilityPredicate)
      throws RandoopSpecificationError {
    return operations(
        clazz, reflectionPredicate, OmitMethodsPredicate.NO_OMISSION, accessibilityPredicate, null);
  }

  /**
   * Returns the operations in the class that satisfy the given predicates.
   *
   * @param classType the declaring class for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param accessibilityPredicate the predicate for test accessibility
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      ClassOrInterfaceType classType,
      ReflectionPredicate reflectionPredicate,
      AccessibilityPredicate accessibilityPredicate)
      throws RandoopSpecificationError {
    return operations(
        classType,
        reflectionPredicate,
        OmitMethodsPredicate.NO_OMISSION,
        accessibilityPredicate,
        null);
  }

  /**
   * Returns the operations in the class that satisfy the given predicates.
   *
   * @param classTypes the declaring classes for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param accessibilityPredicate the predicate for test accessibility
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      Collection<ClassOrInterfaceType> classTypes,
      ReflectionPredicate reflectionPredicate,
      AccessibilityPredicate accessibilityPredicate)
      throws RandoopSpecificationError {
    return operations(
        classTypes,
        reflectionPredicate,
        OmitMethodsPredicate.NO_OMISSION,
        accessibilityPredicate,
        null);
  }

  /**
   * Returns the operations in the class that satisfy the given predicates.
   *
   * @param clazz the declaring class for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param omitPredicate the list of {@code Pattern} objects for omitting methods, may be null
   * @param accessibilityPredicate the predicate for test accessibility
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      Class<?> clazz,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitPredicate,
      AccessibilityPredicate accessibilityPredicate)
      throws RandoopSpecificationError {
    return operations(clazz, reflectionPredicate, omitPredicate, accessibilityPredicate, null);
  }

  /**
   * Returns the operations in the class that satisfy the given predicates.
   *
   * @param classType the declaring class for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param omitPredicate the list of {@code Pattern} objects for omitting methods, may be null
   * @param accessibilityPredicate the predicate for test accessibility
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      ClassOrInterfaceType classType,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitPredicate,
      AccessibilityPredicate accessibilityPredicate)
      throws RandoopSpecificationError {
    return operations(classType, reflectionPredicate, omitPredicate, accessibilityPredicate, null);
  }

  /**
   * Returns the operations in the class that satisfy the given predicates.
   *
   * @param classTypes the declaring classes for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param omitPredicate the list of {@code Pattern} objects for omitting methods, may be null
   * @param accessibilityPredicate the predicate for test accessibility
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      Collection<ClassOrInterfaceType> classTypes,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitPredicate,
      AccessibilityPredicate accessibilityPredicate)
      throws RandoopSpecificationError {
    return operations(classTypes, reflectionPredicate, omitPredicate, accessibilityPredicate, null);
  }

  /**
   * Returns the operations in the class that satisfy the given predicates.
   *
   * @param clazz the declaring class for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param omitMethodsPredicate the list of {@code Pattern} objects for omitting methods, may be
   *     null
   * @param accessibilityPredicate the predicate for test accessibility
   * @param operationSpecifications the specifications (pre/post/throws-conditions), or null
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      Class<?> clazz,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitMethodsPredicate,
      AccessibilityPredicate accessibilityPredicate,
      @Nullable SpecificationCollection operationSpecifications)
      throws RandoopSpecificationError {
    return operations(
        ClassOrInterfaceType.forClass(clazz),
        reflectionPredicate,
        omitMethodsPredicate,
        accessibilityPredicate,
        operationSpecifications);
  }

  /**
   * Returns the operations in the class that satisfy the given predicates.
   *
   * @param classType the declaring class for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param omitMethodsPredicate the list of {@code Pattern} objects for omitting methods, may be
   *     null
   * @param accessibilityPredicate the predicate for test accessibility
   * @param operationSpecifications the specifications (pre/post/throws-conditions), or null
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      ClassOrInterfaceType classType,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitMethodsPredicate,
      AccessibilityPredicate accessibilityPredicate,
      @Nullable SpecificationCollection operationSpecifications)
      throws RandoopSpecificationError {
    OperationExtractor extractor =
        extract(
            new ReflectionManager(accessibilityPredicate),
            classType,
            reflectionPredicate,
            omitMethodsPredicate,
            accessibilityPredicate,
            operationSpecifications);
    return new ArrayList<>(extractor.getOperations());
  }

  /**
   * Returns the operations in the class that satisfy the given predicates.
   *
   * @param classTypes the declaring classes for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param omitMethodsPredicate the list of {@code Pattern} objects for omitting methods, may be
   *     null
   * @param accessibilityPredicate the predicate for test accessibility
   * @param operationSpecifications the specifications (pre/post/throws-conditions), or null
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      Collection<ClassOrInterfaceType> classTypes,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitMethodsPredicate,
      AccessibilityPredicate accessibilityPredicate,
      @Nullable SpecificationCollection operationSpecifications)
      throws RandoopSpecificationError {
    Collection<TypedOperation> result = new TreeSet<>();
    ReflectionManager mgr = new ReflectionManager(accessibilityPredicate);
    for (ClassOrInterfaceType classType : classTypes) {
      OperationExtractor extractor =
          extract(
              mgr,
              classType,
              reflectionPredicate,
              omitMethodsPredicate,
              accessibilityPredicate,
              operationSpecifications);
      result.addAll(extractor.getOperations());
    }
    return new ArrayList<>(result);
  }

  /**
   * Returns a newly-created extractor that has visited the given class. Its {@link
   * #getOperations()} and {@link #getOmittedOperations()} methods return the operations that were
   * extracted and omitted.
   *
   * @param mgr the reflection manager that applies the extractor to the class
   * @param classType the declaring class for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param omitMethodsPredicate the list of {@code Pattern} objects for omitting methods, may be
   *     null
   * @param accessibilityPredicate the predicate for test accessibility
   * @param operationSpecifications the specifications (pre/post/throws-conditions), or null
   * @return an extractor that has visited {@code classType}
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  /*package*/ static OperationExtractor extract(
      ReflectionManager mgr,
      ClassOrInterfaceType classType,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitMethodsPredicate,
      AccessibilityPredicate accessibilityPredicate,
      @Nullable SpecificationCollection operationSpecifications)
      throws RandoopSpecificationError {
    OperationExtractor extractor =
        new OperationExtractor(
            classType,
            reflectionPredicate,
            omitMethodsPredicate,
            accessibilityPredicate,
            operationSpecifications);
    mgr.apply(extractor, classType.getRuntimeClass());
    return extractor;
  }

  /**
   * Converts a list of classes to a list of ClassOrInterfaceType.
   *
   * @param classes a list of Class objects
   * @return a list of ClassOrInterfaceType objects
   */
  public static List<ClassOrInterfaceType> classListToTypeList(List<Class<?>> classes) {
    return CollectionsPlume.mapList(ClassOrInterfaceType::forClass, classes);
  }

  /**
   * Given an array of {@link Class}es, this method converts them into a list of {@link Type}s.
   *
   * @param classes an array of classes
   * @return a list of Types
   */
  public static List<Type> classArrayToTypeList(Class<?>[] classes) {
    return CollectionsPlume.mapList(Type::forClass, classes);
  }

  /**
   * Creates a visitor object that collects the {@link TypedOperation} objects corresponding to
   * members of the class satisfying the given accessibility and reflection predicates and that
   * don't violate the omit method predicate.
   *
   * <p>Once created this visitor should only be applied to members of {@code
   * classType.getRuntimeType()}.
   *
   * @param classType the declaring class for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param omitPredicate the list of {@code Pattern} objects for omitting methods, may be null
   * @param accessibilityPredicate the predicate for test accessibility
   * @param operationSpecifications the specifications (pre/post/throws-conditions), or null
   */
  public OperationExtractor(
      ClassOrInterfaceType classType,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitPredicate,
      AccessibilityPredicate accessibilityPredicate,
      @Nullable SpecificationCollection operationSpecifications) {
    super();
    this.classType = classType;
    // Test the class rather than classType, which is a raw type if the class is not readable.
    this.isClassReadable =
        UnreadableTypes.findReadError(ClassOrInterfaceType.forClass(classType.getRuntimeClass()))
            == null;
    this.reflectionPredicate = reflectionPredicate;
    this.omitPredicate = omitPredicate;
    this.accessibilityPredicate = accessibilityPredicate;
    this.operationSpecifications = operationSpecifications;
  }

  /**
   * Creates a visitor object that collects the {@link TypedOperation} objects corresponding to
   * members of the class satisfying the given accessibility and reflection predicates.
   *
   * @param classType the declaring class for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param accessibilityPredicate the predicate for test accessibility
   */
  public OperationExtractor(
      ClassOrInterfaceType classType,
      ReflectionPredicate reflectionPredicate,
      AccessibilityPredicate accessibilityPredicate) {
    this(
        classType,
        reflectionPredicate,
        OmitMethodsPredicate.NO_OMISSION,
        accessibilityPredicate,
        null);
  }

  /**
   * Creates a visitor object that collects the {@link TypedOperation} objects corresponding to
   * members of the class satisfying the given accessibility and reflection predicates.
   *
   * @param classType the declaring class for collected operations
   * @param reflectionPredicate the reflection predicate
   * @param omitPredicate the list of {@code Pattern} objects for omitting methods, may be null
   * @param accessibilityPredicate the predicate for test accessibility
   */
  public OperationExtractor(
      ClassOrInterfaceType classType,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitPredicate,
      AccessibilityPredicate accessibilityPredicate) {
    this(classType, reflectionPredicate, omitPredicate, accessibilityPredicate, null);
  }

  /**
   * Returns {@code operation} with its types updated to match {@link #classType}, if {@code
   * operation.getDeclaringType()} is generic. Otherwise, returns {@code operation}.
   *
   * <ul>
   *   <li>If {@link #classType} inherits the member from a raw type, then returns the operation
   *       with erased types; see {@link TypedClassOperation#asInheritedFromRawType}.
   *   <li>Otherwise, if {@link #classType} is not generic, constructs a {@link Substitution} that
   *       unifies the generic declaring type with {@link #classType} or a supertype, and returns
   *       the result of applying the substitution to {@code operation}.
   *   <li>Otherwise, returns {@code operation}.
   * </ul>
   *
   * @param operation the operation to instantiate
   * @return {@code operation}, with its types updated to match {@link #classType}
   */
  private TypedClassOperation instantiateTypes(TypedClassOperation operation) {
    ClassOrInterfaceType declaringType = operation.getDeclaringType();
    if (!declaringType.isGeneric()) {
      return operation;
    }
    Substitution substitution = classType.getInstantiatingSubstitution(declaringType);
    if (substitution != null) {
      if (classType.isGeneric()) {
        return operation;
      }
      TypedClassOperation instantiated = operation.substitute(substitution);
      // The substitution does not map every type parameter if classType extends a member class of a
      // raw type, as in `class Sub extends Outer.Inner` where Outer is generic.
      if (!instantiated.getDeclaringType().isGeneric()) {
        return instantiated;
      }
    }
    // No supertype of classType supplies type arguments for declaringType, so classType inherits
    // the member from a raw type.
    return operation.asInheritedFromRawType(classType);
  }

  /**
   * Checks that field {@code classType} of this object is a subtype of (or equal to) {@code
   * operation.getDeclaringType()}; throws an exception if not. Does nothing if reflection cannot
   * read the supertypes of {@code classType}.
   *
   * @param operation the operation for which types are to be checked
   * @throws RandoopBug if field {@code classType} of this is neither a subtype of nor equal to
   *     {@code operation.getDeclaringType()}
   */
  private void assertSubtypeOfDeclaringType(TypedClassOperation operation) {
    if (!isClassReadable) {
      // The test would read the supertypes of classType.
      return;
    }
    ClassOrInterfaceType declaringType = operation.getDeclaringType();
    if (!classType.isSubtypeOfOrEqualTo(declaringType)) {
      throw new RandoopBug(
          String.format(
              "Incompatible receiver type for operation %s:%n  %s%n"
                  + "is neither a subtype of nor equal to%n  %s",
              operation,
              StringsPlume.toStringAndClass(classType),
              StringsPlume.toStringAndClass(declaringType)));
    }
  }

  /**
   * Returns true if the extractor can use {@code member}. That is so if reflection can read the
   * class of {@link #classType}, or if {@code member} satisfies {@link
   * ReflectionManager#isUsableMemberOfUnreadable}.
   *
   * @param member a member of {@link #classType}
   * @return true if the extractor can use {@code member}
   */
  private boolean isUsable(Member member) {
    if (isClassReadable || ReflectionManager.isUsableMemberOfUnreadable(member)) {
      return true;
    }
    Log.logPrintf(
        "Will not use %s because Randoop cannot read the declaration of %s%n",
        member.getName(), classType.getRuntimeClass().getName());
    return false;
  }

  /**
   * Adds an operation for {@code method} to {@link #omittedOperations} if {@link #omitPredicate}
   * omits it. The operation has erased types, so this method does not read the declaration of any
   * class.
   *
   * @param method a method of {@link #classType} for which the extractor creates no operation,
   *     because the method is not usable or is inaccessible
   */
  private void recordIfOmitted(Method method) {
    TypedClassOperation operation = TypedOperation.forErasure(method);
    TypedClassOperation operationForType = operation.getOperationForType(classType);
    // As in visit(Method), an omit pattern can name classType if a test cannot name the declaring
    // class.
    if (omitPredicate.shouldOmit(operation)
        || (!accessibilityPredicate.isAccessible(method.getDeclaringClass())
            && omitPredicate.shouldOmit(operationForType))) {
      omittedOperations.add(operationForType);
    }
  }

  /**
   * Adds {@code operation} to {@link #operations} if reflection can read each of its types and if
   * each of its input and output types is accessible. Reflection cannot read a type if, for
   * example, the declaration of a class mentions a type that is not on the classpath. Instantiating
   * the types of an inherited member can introduce an inaccessible type.
   *
   * @param operation the operation to add
   */
  private void addIfUsable(TypedClassOperation operation) {
    // Test this first, because testing whether a type is accessible, or printing the type, can read
    // its type parameters.
    String readError = findReadError(operation);
    if (readError != null) {
      Log.logPrintf(
          "Will not use operation %s because Randoop cannot read a type that it uses: %s%n",
          operation.getOperation(), readError);
    } else if (!typesAreAccessible(operation, accessibilityPredicate)) {
      Log.logPrintf("Will not use operation with non-accessible type: %s%n", operation);
    } else {
      operations.add(operation);
    }
  }

  /**
   * Returns a description of the failure if reflection cannot read an input type or the output type
   * of {@code operation}, or its declaring type if that type is generic. The declaring type matters
   * for a static method, because printing a generic declaring type reads its type parameters.
   *
   * @param operation an operation
   * @return a description of why reflection cannot read a type of {@code operation}, or null if
   *     reflection can read them all
   * @see UnreadableTypes#findReadError
   */
  static @Nullable String findReadError(TypedOperation operation) {
    if (operation instanceof TypedClassOperation) {
      ClassOrInterfaceType declaringType = ((TypedClassOperation) operation).getDeclaringType();
      if (declaringType.isGeneric()) {
        String readError = UnreadableTypes.findReadError(declaringType);
        if (readError != null) {
          return readError;
        }
      }
    }
    for (Type inputType : operation.getInputTypes()) {
      String readError = UnreadableTypes.findReadError(inputType);
      if (readError != null) {
        return readError;
      }
    }
    return UnreadableTypes.findReadError(operation.getOutputType());
  }

  /**
   * Returns an operation that uses the same member as {@code operation}, but that a test can call
   * even if the test cannot name the declaring type of {@code operation}. If {@link #classType}
   * inherits the member from an inaccessible type, then the result uses {@link #classType} as the
   * declaring type and as the receiver type. For example, if the public class {@code Sub} extends
   * the package-private class {@code Base<String>}, then for the method {@code T Base<T>.get()},
   * the result is {@code String Sub.get()}.
   *
   * <p>A supertype of {@link #classType} can be inaccessible though its class is accessible, as
   * {@code HashMap<Hidden, Hidden>} is.
   *
   * @param operation an operation for a member of {@link #classType}, whose types were instantiated
   *     by {@link #instantiateTypes}
   * @return an operation for the same member that does not use an inaccessible declaring type; or
   *     {@code operation} itself, if its declaring type is accessible
   */
  private TypedClassOperation useAccessibleDeclaringType(TypedClassOperation operation) {
    ClassOrInterfaceType declaringType = operation.getDeclaringType();
    if (operation.isStatic()) {
      // Source code names only the class, not its type arguments, to use a static member.
      return accessibilityPredicate.isAccessible(declaringType.getRuntimeClass())
          ? operation
          : operation.getOperationForType(classType);
    }

    TypedClassOperation instantiated = operation;
    if (declaringType.isGeneric() && !declaringType.runtimeClassIs(classType.getRuntimeClass())) {
      // instantiateTypes does not change the operation if classType is generic.  Express the types
      // of the operation in terms of the type parameters of classType.
      Substitution substitution = classType.getInstantiatingSubstitution(declaringType);
      if (substitution == null) {
        // If classType inherits from a raw type, then instantiateTypes makes declaringType raw.
        throw new RandoopBug(
            String.format(
                "%s does not instantiate the declaring type of %s", classType, operation));
      }
      instantiated = operation.substitute(substitution);
    }
    if (accessibilityPredicate.isAccessible(instantiated.getDeclaringType())) {
      return operation;
    }
    List<Type> inputTypes = new ArrayList<>(instantiated.getInputTypes().size());
    for (Type inputType : instantiated.getInputTypes()) {
      inputTypes.add(inputType);
    }
    inputTypes.set(0, classType);
    return instantiated.withInputTypes(new TypeTuple(inputTypes)).getOperationForType(classType);
  }

  /**
   * Returns true if each input type and the output type of {@code operation} are accessible.
   *
   * @param operation an operation
   * @param accessibilityPredicate the predicate to test accessibility
   * @return true if each input type and the output type of {@code operation} are accessible
   */
  static boolean typesAreAccessible(
      TypedOperation operation, AccessibilityPredicate accessibilityPredicate) {
    for (Type inputType : operation.getInputTypes()) {
      if (!accessibilityPredicate.isAccessible(inputType)) {
        return false;
      }
    }
    return accessibilityPredicate.isAccessible(operation.getOutputType());
  }

  /**
   * Creates a {@link ConstructorCall} object for the {@link Constructor}.
   *
   * @param constructor a {@link Constructor} object to be represented as an {@link Operation}
   * @throws RandoopSpecificationError if a specification for the constructor is malformed
   */
  @Override
  public void visit(Constructor<?> constructor) throws RandoopSpecificationError {
    if (debug) {
      Log.logPrintln("OperationExtractor.visit: constructor=" + constructor);
    }
    assert constructor.getDeclaringClass().equals(classType.getRuntimeClass())
        : "classType "
            + classType
            + " and declaring class "
            + constructor.getDeclaringClass().getName()
            + " should be same";
    if (!reflectionPredicate.test(constructor) || !isUsable(constructor)) {
      return;
    }
    TypedClassOperation operation = instantiateTypes(TypedOperation.forConstructor(constructor));
    if (debug) {
      Log.logPrintf(
          "OperationExtractor.visit: operation=%s for constructor %s%n", operation, constructor);
      Log.logPrintf("  omitPredicate=%s%n", StringsPlume.toStringAndClass(omitPredicate));
    }
    assertSubtypeOfDeclaringType(operation);
    if (!omitPredicate.shouldOmit(operation)) {
      if (operationSpecifications != null) {
        operation.addExecutableSpecification(
            operationSpecifications.getExecutableSpecification(constructor));
      }
      if (debug) {
        Log.logPrintln(
            "OperationExtractor.visit: add operation " + StringsPlume.toStringAndClass(operation));
      }
      addIfUsable(operation);
    } else {
      if (debug) {
        Log.logPrintf(
            "OperationExtractor.visit: shouldOmit failed %s%n  %s%n",
            StringsPlume.toStringAndClass(operation), omitPredicate);
      }
      omittedOperations.add(operation);
    }
  }

  /**
   * Creates a {@link MethodCall} object for the {@link Method}.
   *
   * <p>The created operation has the declaring class of {@code method} as the declaring type,
   * unless a test cannot name that type; see {@link #useAccessibleDeclaringType}. Creates no
   * operation if some other type in the signature of the method is inaccessible, or if {@link
   * #omitPredicate} omits the method. Also creates no operation for a static method if the class
   * through which it is called is local or anonymous, because source code cannot name the class.
   *
   * @param method a {@link Method} object to be represented as an {@link Operation}
   * @throws RandoopSpecificationError if a specification for the method is malformed
   */
  @Override
  public void visit(Method method) throws RandoopSpecificationError {
    if (debug) {
      Log.logPrintln("OperationExtractor.visit: method=" + method);
    }
    if (!reflectionPredicate.test(method)) {
      return;
    }
    if (!isUsable(method)) {
      recordIfOmitted(method);
      return;
    }
    TypedClassOperation operation = instantiateTypes(TypedOperation.forMethod(method));
    if (debug) {
      Log.logPrintln("OperationExtractor.visit: operation=" + operation);
    }
    assertSubtypeOfDeclaringType(operation);

    if (debug) {
      Log.logPrintf("  omitPredicate=%s%n", StringsPlume.toStringAndClass(omitPredicate));
    }

    TypedClassOperation accessibleOperation = useAccessibleDeclaringType(operation);

    // An omit pattern can name the class that declares the method.  It can also name the class that
    // Randoop's output names, which is classType if a test cannot name the declaring class.
    if (omitPredicate.shouldOmit(operation) || omitPredicate.shouldOmit(accessibleOperation)) {
      // Record the operation for classType, which might inherit the method, so that
      // OmitMethodsPredicate.omittingOverriddenMethods also omits the methods that classType
      // implements via the method.
      TypedClassOperation operationForType = operation.getOperationForType(classType);
      Log.logPrintln("omitPredicate omits " + operationForType);
      omittedOperations.add(operationForType);
      return;
    }

    operation = accessibleOperation;
    if (debug) {
      Log.logPrintln("OperationExtractor.visit: operation is now " + operation);
    }
    // A call to a static method names the declaring class, but source code cannot name a local or
    // anonymous class.
    if (operation.isStatic() && operation.getDeclaringType().getCanonicalName() == null) {
      Log.logPrintf("Will not use static method of class without canonical name: %s%n", method);
      return;
    }

    if (operationSpecifications != null) {
      operation.addExecutableSpecification(
          operationSpecifications.getExecutableSpecification(method));
    }
    if (debug) {
      Log.logPrintln("OperationExtractor.visit: add operation " + operation);
    }
    addIfUsable(operation);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Creates no operation, but if {@link #omitPredicate} omits the method, then records that, so
   * that {@link OmitMethodsPredicate#omittingOverriddenMethods} also omits each method that {@code
   * method} overrides.
   */
  @Override
  public void visitInaccessible(Method method) {
    int mods = method.getModifiers();
    if (Modifier.isPrivate(mods) || Modifier.isStatic(mods)) {
      // The method overrides no method.
      return;
    }
    // DefaultReflectionPredicate rejects a @CheckRep method, because such a method is a contract
    // rather than a method under test. Nonetheless, a call to a method that it overrides might
    // dispatch to it. Test for synthetic methods because a compiler copies annotations to bridges.
    try {
      boolean isCheckRep = !method.isSynthetic() && method.isAnnotationPresent(CheckRep.class);
      if (!isCheckRep && !reflectionPredicate.test(method)) {
        return;
      }
    } catch (TypeNotPresentException | AnnotationFormatError | LinkageError e) {
      // Reflection cannot read the annotations of the method if, for example, an annotation has an
      // element whose type, or whose default value, is a class that is not on the classpath. For a
      // default value, the exception depends on the Java version. Do not return, because whether an
      // omit pattern matches the method does not depend on the annotations.
      Log.logPrintf("Cannot read the annotations of inaccessible method: %s: %s%n", method, e);
    }
    if (!Signatures.isIdentifier(method.getName())) {
      // RawSignature cannot represent the method, so no omit pattern can match it.  An example of
      // such a name is "foo-impl", which the Kotlin compiler creates.
      Log.logPrintf("Will not test whether to omit method with non-Java name: %s%n", method);
      return;
    }
    try {
      // Creating an operation requires this call.
      method.setAccessible(true);
    } catch (RuntimeException e) {
      // Under Java 9 and later, this is an InaccessibleObjectException if the module of the
      // declaring class does not open its package, as for a protected method of a JDK class.
      Log.logPrintf("Will not test whether to omit inaccessible method: %s: %s%n", method, e);
      return;
    }
    try {
      recordIfOmitted(method);
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      // For example, the class that encloses the declaring class is not on the classpath.
      Log.logPrintf("Will not test whether to omit unreadable method: %s: %s%n", method, e);
    }
  }

  /**
   * Adds the {@link Operation} objects corresponding to getters and setters appropriate to the kind
   * of field. Creates no operation for a static field if the class through which it is accessed is
   * local or anonymous, because source code cannot name the class.
   *
   * <p>Each created operation has the declaring class of {@code field} as the declaring type,
   * unless a test cannot name that class, in which case the declaring type is {@link #classType}
   * (or, for a static field, possibly a supertype of {@link #classType}, if the name of the field
   * does not denote it in {@link #classType}; see {@link #findFieldQualifier}). If {@link
   * #classType} inherits the field from a raw type that a test can name, then the declaring type is
   * that raw type; see {@link #instantiateTypes}.
   *
   * <p>Creates no operation if the type of the field is inaccessible, or if source code in a test
   * cannot name the field, even by casting the receiver; see {@link ReceiverCaster#canDenoteField}.
   * Also creates no operation if the declaring class is inaccessible and reflection cannot make the
   * field accessible.
   *
   * @param field a {@link Field} object to be represented as an {@link Operation}
   */
  @Override
  public void visit(Field field) {
    assert field.getDeclaringClass().isAssignableFrom(classType.getRuntimeClass())
        : "classType "
            + classType
            + " should be assignable from "
            + field.getDeclaringClass().getName();
    if (!reflectionPredicate.test(field) || !isUsable(field)) {
      return;
    }

    int mods = field.getModifiers() & Modifier.fieldModifiers();
    ClassOrInterfaceType declaringType = ClassOrInterfaceType.forClass(field.getDeclaringClass());
    if (!accessibilityPredicate.isAccessible(field.getDeclaringClass())) {
      ClassOrInterfaceType qualifier = findFieldQualifier(field);
      if (qualifier == null) {
        Log.logPrintf("Will not use field that a test cannot name: %s%n", field);
        return;
      }
      try {
        // Randoop reads and writes the field reflectively, which requires this call because the
        // declaring class is inaccessible.
        field.setAccessible(true);
      } catch (RuntimeException e) {
        // Under Java 9 and later, this is an InaccessibleObjectException if the module of the
        // declaring class does not open its package, as for java.util.zip.ZipConstants.
        Log.logPrintf("Will not use field that reflection cannot access: %s: %s%n", field, e);
        return;
      }
      if (Modifier.isStatic(mods)) {
        declaringType = qualifier;
      }
    }

    // An access to a static field names the class of declaringType, but source code cannot name a
    // local or anonymous class.  Test this before creating an operation, because creating it makes
    // the field accessible, which can throw an exception.
    if (Modifier.isStatic(mods) && declaringType.getCanonicalName() == null) {
      Log.logPrintf("Will not use static field of class without canonical name: %s%n", field);
      return;
    }

    Type fieldType = Type.forType(field.getGenericType());
    addFieldOperation(TypedOperation.createGetterForField(field, declaringType, fieldType));
    if (!Modifier.isFinal(mods)) {
      addFieldOperation(TypedOperation.createSetterForField(field, declaringType, fieldType));
    }
  }

  /**
   * Returns a type through which source code in a test can name {@code field}. For a static field,
   * the result is an accessible type {@code T} such that {@code T.name} denotes {@code field}:
   * {@link #classType} if possible, and otherwise a supertype of it. For a non-static field, the
   * result is {@link #classType} if {@code x.name} denotes {@code field}, where the type of {@code
   * x} is {@link #classType}, possibly after {@link ReceiverCaster} casts {@code x} to a supertype.
   *
   * <p>For example, if {@code class Sub extends Base implements Constants}, and both {@code Base}
   * and {@code Constants} have a field named {@code f}, then {@code Sub.f} is ambiguous.
   *
   * @param field a field that {@link #classType} inherits or declares
   * @return a type through which a test can name {@code field}, or null if there is none
   */
  private @Nullable ClassOrInterfaceType findFieldQualifier(Field field) {
    if (denotes(classType, field)) {
      return classType;
    }
    if (!Modifier.isStatic(field.getModifiers())) {
      // The generated code can cast the receiver to a supertype that does not hide the field.
      return ReceiverCaster.canDenoteField(
              field, classType.getRuntimeClass(), accessibilityPredicate)
          ? classType
          : null;
    }
    // Do not use getSupertypesStrict(), which fails if reflection cannot read any one supertype.
    // Record classes rather than types, because comparing types can also read declarations.
    Set<Class<?>> visited = new HashSet<>();
    Queue<ClassOrInterfaceType> worklist = new ArrayDeque<>(readableDirectSupertypes(classType));
    while (!worklist.isEmpty()) {
      ClassOrInterfaceType supertype = worklist.remove();
      if (!visited.add(supertype.getRuntimeClass())) {
        continue;
      }
      if (denotes(supertype, field)) {
        return supertype;
      }
      worklist.addAll(readableDirectSupertypes(supertype));
    }
    return null;
  }

  /**
   * Returns the direct superinterfaces and the direct superclass of {@code type}. If reflection
   * cannot read the generic superinterfaces, then the result contains their raw types instead, and
   * likewise for the superclass. That happens if a type argument is absent at run time, or if a
   * supertype has the wrong number of type arguments. A raw type suffices to name a static field.
   *
   * @param type a type
   * @return the direct supertypes of {@code type}, except any whose raw type reflection cannot read
   */
  private static List<ClassOrInterfaceType> readableDirectSupertypes(ClassOrInterfaceType type) {
    Class<?> c = type.getRuntimeClass();
    List<ClassOrInterfaceType> result = new ArrayList<>();
    try {
      result.addAll(type.getInterfaces());
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      Log.logPrintf("Using raw types for the interfaces of %s: %s%n", c, e);
      for (Class<?> superinterface : c.getInterfaces()) {
        addRawType(superinterface, result);
      }
    }
    try {
      ClassOrInterfaceType superclass = type.getSuperclass();
      if (superclass != null) {
        result.add(superclass);
      }
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      Log.logPrintf("Using a raw type for the superclass of %s: %s%n", c, e);
      Class<?> superclass = c.getSuperclass();
      if (superclass != null) {
        addRawType(superclass, result);
      }
    }
    return result;
  }

  /**
   * Adds the raw type of {@code c} to {@code types}, or the type of {@code c} if it is not generic.
   * Does nothing if reflection cannot read the type.
   *
   * @param c a class or interface
   * @param types the list to add to
   */
  private static void addRawType(Class<?> c, List<ClassOrInterfaceType> types) {
    try {
      // Do not use ClassOrInterfaceType.forClass. For a generic class, it returns the generic form,
      // and instantiating that requires reading the declaration that reflection cannot read.
      types.add(NonParameterizedType.forClass(c).getRawtype());
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      Log.logPrintf("Cannot read %s: %s%n", c, e);
    }
  }

  /**
   * Returns true if a test can name {@code type}, and the simple name of {@code field} denotes
   * {@code field} in {@code type}. Returns false if reflection cannot determine what the name
   * denotes, because the type of some field is absent at run time.
   *
   * @param type {@link #classType} or one of its supertypes
   * @param field a field
   * @return true if source code in a test can name {@code field} through {@code type}
   */
  private boolean denotes(ClassOrInterfaceType type, Field field) {
    Class<?> c = type.getRuntimeClass();
    try {
      if (!accessibilityPredicate.isAccessible(c)) {
        return false;
      }
      Set<Field> fields = ReceiverCaster.findFields(c, field.getName());
      // A field that source code in the test's package cannot access does not make the name
      // ambiguous. accessibilityPredicate alone does not determine that: under
      // --only-test-public-members, it rejects a non-public field that the source code can access.
      // A package-private field also does not make the name ambiguous if `c` does not inherit it,
      // because a class in another package is between `c` and the class that declares the field.
      String testPackage = GenInputsAbstract.junit_package_name;
      AccessibilityPredicate sourceAccessibility =
          new AccessibilityPredicate.PackageAccessibilityPredicate(
              testPackage == null ? "" : testPackage);
      fields.removeIf(
          f ->
              !ReceiverCaster.isInherited(f, c)
                  || (!accessibilityPredicate.isAccessible(f)
                      && !sourceAccessibility.isAccessible(f)));
      return fields.equals(Collections.singleton(field));
    } catch (LinkageError | TypeNotPresentException e) {
      Log.logPrintf("Cannot determine what %s denotes in %s: %s%n", field.getName(), c, e);
      return false;
    }
  }

  /**
   * Instantiates the types of a getter or setter to match {@link #classType}, and adds the result
   * to {@link #operations} if a test can call it.
   *
   * @param operation a getter or setter for a field of {@link #classType}
   */
  private void addFieldOperation(TypedClassOperation operation) {
    operation = instantiateTypes(operation);
    assertSubtypeOfDeclaringType(operation);
    addIfUsable(useAccessibleDeclaringType(operation));
  }

  /**
   * Creates a {@link EnumConstant} object for the {@link Enum}.
   *
   * @param e an {@link Enum} object to be represented as an {@link Operation}
   */
  @Override
  public void visit(Enum<?> e) {
    ClassOrInterfaceType enumType = NonParameterizedType.forClass(e.getDeclaringClass());
    assert !enumType.isGeneric() : "type of enum class cannot be generic";
    EnumConstant op = new EnumConstant(e);
    TypedClassOperation operation =
        new TypedClassOperation(op, enumType, new TypeTuple(), enumType);
    addIfUsable(operation);
  }

  /**
   * Returns the {@link TypedOperation} objects collected for {@link #classType}.
   *
   * <p>Should be called after all members of the class are visited.
   *
   * @return the collection of operations collected for the class
   */
  public Collection<TypedOperation> getOperations() {
    return operations;
  }

  /**
   * Returns the {@link TypedOperation} objects for {@link #classType} that the omit predicate
   * matched, and that therefore are not among those returned by {@link #getOperations()}.
   *
   * <p>Should be called after all members of the class are visited.
   *
   * @return the collection of operations omitted from the class
   */
  public Collection<TypedOperation> getOmittedOperations() {
    return omittedOperations;
  }
}
