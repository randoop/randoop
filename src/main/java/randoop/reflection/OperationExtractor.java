package randoop.reflection;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.StringsPlume;
import randoop.condition.ExecutableSpecification;
import randoop.condition.RandoopSpecificationError;
import randoop.condition.SpecificationCollection;
import randoop.main.RandoopBug;
import randoop.operation.ConstructorCall;
import randoop.operation.EnumConstant;
import randoop.operation.MethodCall;
import randoop.operation.Operation;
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

  /** If true, produce debugging output to the Randoop log. */
  private static boolean debug = false;

  /** The type of the declaring class for the collected operations. */
  private ClassOrInterfaceType classType;

  /** The operations collected by the extractor. This is the product of applying the visitor. */
  private final Collection<TypedOperation> operations = new TreeSet<>();

  /** The operations that the extractor omitted because {@link #omitPredicate} matched them. */
  private final Collection<TypedOperation> omittedOperations = new TreeSet<>();

  /** The reflection policy for collecting operations. */
  private final ReflectionPredicate reflectionPredicate;

  /** The predicate to test whether to omit an operation. */
  private OmitMethodsPredicate omitPredicate;

  /** The predicate to test accessibility. */
  private final AccessibilityPredicate accessibilityPredicate;

  /**
   * The specifications (pre/post/throws-conditions). Any relevant one is added to the {@code
   * execSpec} field of the returned {@link TypedOperation}.
   */
  private final SpecificationCollection operationSpecifications;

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
   * @param operationSpecifications the specifications (pre/post/throws-conditions)
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      Class<?> clazz,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitMethodsPredicate,
      AccessibilityPredicate accessibilityPredicate,
      SpecificationCollection operationSpecifications)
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
   * @param operationSpecifications the specifications (pre/post/throws-conditions)
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      ClassOrInterfaceType classType,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitMethodsPredicate,
      AccessibilityPredicate accessibilityPredicate,
      SpecificationCollection operationSpecifications)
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
   * @param operationSpecifications the specifications (pre/post/throws-conditions)
   * @return the operations in the class that satisfy the given predicates
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  public static List<TypedOperation> operations(
      Collection<ClassOrInterfaceType> classTypes,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitMethodsPredicate,
      AccessibilityPredicate accessibilityPredicate,
      SpecificationCollection operationSpecifications)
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
   * @param operationSpecifications the specifications (pre/post/throws-conditions)
   * @return an extractor that has visited {@code classType}
   * @throws RandoopSpecificationError if an expression in a specification does not compile
   */
  static OperationExtractor extract(
      ReflectionManager mgr,
      ClassOrInterfaceType classType,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitMethodsPredicate,
      AccessibilityPredicate accessibilityPredicate,
      SpecificationCollection operationSpecifications)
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
   * @param operationSpecifications the specifications (pre/post/throws-conditions)
   */
  public OperationExtractor(
      ClassOrInterfaceType classType,
      ReflectionPredicate reflectionPredicate,
      OmitMethodsPredicate omitPredicate,
      AccessibilityPredicate accessibilityPredicate,
      SpecificationCollection operationSpecifications) {
    super();
    this.classType = classType;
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
   * Updates the operation types in the case that {@code operation.getDeclaringType()} is generic,
   * but {@code classType} is not. Constructs a {@link Substitution} that unifies the generic
   * declaring type with {@code classType} or a superType.
   *
   * @param operation the operation to instantiate
   * @return operation instantiated to match {@code classType} if the declaring type is generic and
   *     {@code classType} is not; the unmodified operation otherwise
   * @throws RandoopBug if there is no substitution that unifies the declaring type with {@code
   *     classType} or a supertype
   */
  private TypedClassOperation instantiateTypes(TypedClassOperation operation) {
    if (!classType.isGeneric() && operation.getDeclaringType().isGeneric()) {
      Substitution substitution =
          classType.getInstantiatingSubstitution(operation.getDeclaringType());
      if (substitution == null) { // No unifying substitution found
        throw new RandoopBug(
            String.format(
                "Type %s for operation %s is not a subtype of an instantiation of declaring class"
                    + " of method %s",
                classType, operation, operation.getDeclaringType()));
      }
      operation = operation.substitute(substitution);
      if (operation == null) {
        // No more details available because formal parameter {@code operation} was overwritten.
        throw new RandoopBug("Instantiation of operation failed");
      }
    }

    return operation;
  }

  /**
   * Checks that field {@code classType} of this object is a subtype of (or equal to) {@code
   * operation.getDeclaringType()}; throws an exception if not.
   *
   * @param operation the operation for which types are to be checked
   * @throws RandoopBug if field {@code classType} of this is neither a subtype of nor equal to
   *     {@code operation.getDeclaringType()}
   */
  private void assertSubtypeOfDeclaringType(TypedClassOperation operation) {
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
   * Adds {@code operation} to {@link #operations}, unless reflection cannot read one of its types,
   * as when the declaration of a class mentions a type that is not on the classpath.
   *
   * @param operation the operation to add
   */
  private void addIfReadable(TypedClassOperation operation) {
    String readError = findReadError(operation);
    if (readError == null) {
      operations.add(operation);
    } else {
      Log.logPrintf(
          "Will not use operation %s because Randoop cannot read a type that it uses: %s%n",
          operation.getOperation(), readError);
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
    if (!reflectionPredicate.test(constructor)) {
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
        ExecutableSpecification execSpec =
            operationSpecifications.getExecutableSpecification(constructor);
        if (!execSpec.isEmpty()) {
          operation.setExecutableSpecification(execSpec);
        }
      }
      if (debug) {
        Log.logPrintln(
            "OperationExtractor.visit: add operation " + StringsPlume.toStringAndClass(operation));
      }
      addIfReadable(operation);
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
   * <p>The created operation has the declaring class of {@code method} as the declaring type. An
   * exception is a static method for which the declaring class is not public, in which case {@link
   * #classType} is used as the declaring class. Creates no operation for a static method if that
   * class is local or anonymous, because source code cannot name the class.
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
    TypedClassOperation operation = instantiateTypes(TypedOperation.forMethod(method));
    if (debug) {
      Log.logPrintln("OperationExtractor.visit: operation=" + operation);
    }
    assertSubtypeOfDeclaringType(operation);

    if (debug) {
      Log.logPrintf("  omitPredicate=%s%n", StringsPlume.toStringAndClass(omitPredicate));
    }

    // Test the operation for the method's declaring class, because an omit pattern names the class
    // that declares a method.
    if (omitPredicate.shouldOmit(operation)) {
      // Record the operation for classType, which might inherit the method, so that
      // OmitMethodsPredicate.omittingOverriddenMethods also omits the methods that classType
      // implements via the method.
      TypedClassOperation operationForType = operation.getOperationForType(classType);
      Log.logPrintln("omitPredicate omits " + operationForType);
      omittedOperations.add(operationForType);
      return;
    }

    if (operation.isStatic()) {
      // If this classType inherits this static method, but declaring class is not public, then
      // consider method to have classType as declaring class.
      int declaringClassMods =
          method.getDeclaringClass().getModifiers() & Modifier.classModifiers();
      if (!Modifier.isPublic(declaringClassMods)) {
        operation = operation.getOperationForType(classType);
        if (debug) {
          Log.logPrintln("OperationExtractor.visit: operation changed to " + operation);
        }
      }
      // A call to a static method names the declaring class, but source code cannot name a local or
      // anonymous class.
      if (operation.getDeclaringType().getCanonicalName() == null) {
        Log.logPrintf("Will not use static method of class without canonical name: %s%n", method);
        return;
      }
    }

    if (operationSpecifications != null) {
      ExecutableSpecification execSpec = operationSpecifications.getExecutableSpecification(method);
      if (!execSpec.isEmpty()) {
        operation.setExecutableSpecification(execSpec);
      }
    }
    if (debug) {
      Log.logPrintln("OperationExtractor.visit: add operation " + operation);
    }
    addIfReadable(operation);
  }

  /**
   * Adds the {@link Operation} objects corresponding to getters and setters appropriate to the kind
   * of field. Creates no operation for a static field if the class through which it is accessed is
   * local or anonymous, because source code cannot name the class.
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
    if (!reflectionPredicate.test(field)) {
      return;
    }

    ClassOrInterfaceType declaringType = ClassOrInterfaceType.forClass(field.getDeclaringClass());

    int mods = field.getModifiers() & Modifier.fieldModifiers();
    if (!accessibilityPredicate.isAccessible(field.getDeclaringClass())) {
      if (Modifier.isStatic(mods) && Modifier.isFinal(mods)) {
        // XXX This is a stop-gap to handle potentially ambiguous inherited constants.
        // A static final field of a non-public class may be accessible via a subclass, but only
        // if the field is not ambiguously inherited in the subclass. Without knowing for sure
        // whether there are two inherited fields with the same name, we cannot decide which case
        // is presented. So, assuming that there is an ambiguity and bailing on type.
        return;
      }
      if (!(declaringType.isGeneric() && classType.isInstantiationOf(declaringType))) {
        declaringType = classType;
      }
    }
    // An access to a static field names the declaring class, but source code cannot name a local or
    // anonymous class.
    if (Modifier.isStatic(mods) && declaringType.getCanonicalName() == null) {
      Log.logPrintf("Will not use static field of class without canonical name: %s%n", field);
      return;
    }

    TypedClassOperation getter =
        instantiateTypes(TypedOperation.createGetterForField(field, declaringType));
    assertSubtypeOfDeclaringType(getter);
    if (getter != null) {
      addIfReadable(getter);
    }
    if (!Modifier.isFinal(mods)) {
      TypedClassOperation operation =
          instantiateTypes(TypedOperation.createSetterForField(field, declaringType));
      if (operation != null) {
        addIfReadable(operation);
      }
    }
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
    addIfReadable(operation);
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
