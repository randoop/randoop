package randoop.operation;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.MalformedParameterizedTypeException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.StringsPlume;
import randoop.ExecutionOutcome;
import randoop.compile.SequenceCompiler;
import randoop.condition.ExecutableBooleanExpression;
import randoop.condition.ExecutableSpecification;
import randoop.condition.ExpectedOutcomeTable;
import randoop.condition.RandoopSpecificationError;
import randoop.condition.SpecificationTranslator;
import randoop.condition.specification.Guard;
import randoop.condition.specification.Identifiers;
import randoop.condition.specification.OperationSignature;
import randoop.condition.specification.OperationSpecification;
import randoop.condition.specification.Postcondition;
import randoop.condition.specification.Precondition;
import randoop.condition.specification.Property;
import randoop.condition.specification.ThrowsCondition;
import randoop.field.AccessibleField;
import randoop.main.RandoopBug;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.DefaultReflectionPredicate;
import randoop.reflection.ReflectionPredicate;
import randoop.sequence.Variable;
import randoop.types.ArrayType;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.InstantiatedType;
import randoop.types.JavaTypes;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.types.TypeVariable;

/**
 * Type decorator of {@link Operation} objects. An operation has zero or more input types, and one
 * output type that may be {@code void}.
 *
 * @see TypedClassOperation
 * @see TypedTermOperation
 */
public abstract class TypedOperation implements Operation, Comparable<TypedOperation> {

  /** The operation to be decorated. */
  private final CallableOperation operation;

  /** The input types, including the receiver if any. See {@link Operation}. */
  protected final TypeTuple inputTypes;

  /** The output type. */
  private final Type outputType;

  /** The specification for this operation. */
  private @Nullable ExecutableSpecification execSpec;

  /**
   * Create typed operation for the given {@link Operation}.
   *
   * @param operation the operation to wrap
   * @param inputTypes the input types
   * @param outputType the output types
   * @param execSpec the specification for the operation
   */
  /*package*/ TypedOperation(
      CallableOperation operation,
      TypeTuple inputTypes,
      Type outputType,
      @Nullable ExecutableSpecification execSpec) {
    this.operation = operation;
    this.inputTypes = inputTypes;
    this.outputType = outputType;
    this.execSpec = execSpec;
  }

  /**
   * Sets the specification of {@code operation} to the one derived from the annotations on the
   * method that {@code operation} calls. Does nothing if {@code operation} is null.
   *
   * <p>This is done only for a freshly-created operation. An operation derived from another one
   * (say, by {@link #substitute}) inherits the specification of the operation it was derived from.
   *
   * @param operation an operation whose {@link CallableOperation} is a {@link MethodCall}, or null
   * @throws RandoopSpecificationError if a specification derived from the annotations does not
   *     compile
   */
  private static void setSpecificationFromAnnotations(@Nullable TypedClassOperation operation)
      throws RandoopSpecificationError {
    if (operation == null) {
      return;
    }
    Method m = ((MethodCall) operation.getOperation()).getMethod();
    String className = m.getDeclaringClass().getName();
    OperationSpecification operationSpec = specificationFromAnnotations(m, className);
    try (SequenceCompiler compiler = new SequenceCompiler()) {
      operation.setExecutableSpecification(
          SpecificationTranslator.createExecutableSpecification(m, operationSpec, compiler));
    } catch (IOException e) {
      throw new RandoopBug("Problem closing compiler for " + m, e);
    }
  }

  /**
   * Creates a specification for the given method based on @NonNull annotations for parameter and
   * return types. Does not read method annotations such as @Pure and @SideEffectFree.
   *
   * @param method the method to extract the specification from
   * @param className the name of the class that declares the method
   * @return the specification for the method
   */
  private static OperationSpecification specificationFromAnnotations(
      Method method, @ClassGetName String className) {
    String methodName = method.getName();
    Parameter[] parameters = method.getParameters();
    List<String> parameterNames = CollectionsPlume.mapList(Parameter::getName, parameters);
    List<@ClassGetName String> parameterTypes =
        CollectionsPlume.mapList(Class::getName, method.getParameterTypes());

    OperationSignature operation =
        OperationSignature.forConstructorName(className, methodName, parameterTypes);
    Identifiers identifiers = new Identifiers("receiver", parameterNames, "result");

    List<Precondition> preconditions = new ArrayList<>();
    List<Postcondition> postconditions = new ArrayList<>();
    List<ThrowsCondition> throwsConditions = new ArrayList<>();

    // Read parameter annotations
    for (Parameter parameter : parameters) {
      AnnotatedType annotatedType = parameter.getAnnotatedType();
      for (Annotation annotation : annotatedType.getAnnotations()) {
        String annotationName = annotation.annotationType().getSimpleName();
        if (annotationName.equals("NonNull")
            || annotationName.equals("Nonnull")
            || annotationName.equals("NotNull")) {
          String paramName = parameter.getName();
          preconditions.add(
              new Precondition(
                  paramName + " must be non-null",
                  new Guard(paramName + " must be non-null", paramName + " != null")));
          break;
        }
      }
    }

    // Read return type annotations
    AnnotatedType annotatedReturnType = method.getAnnotatedReturnType();
    for (Annotation annotation : annotatedReturnType.getAnnotations()) {
      String annotationName = annotation.annotationType().getSimpleName();
      if (annotationName.equals("NonNull")
          || annotationName.equals("Nonnull")
          || annotationName.equals("NotNull")) {
        postconditions.add(
            new Postcondition(
                "returns a non-null result",
                new Guard("", "true"),
                new Property("result must be non-null", "result != null")));
        break;
      }
    }

    return new OperationSpecification(
        operation, identifiers, preconditions, postconditions, throwsConditions);
  }

  /**
   * Sets the specification; any previous value is ignored.
   *
   * @param execSpec the specification to use for this object
   */
  public void setExecutableSpecification(ExecutableSpecification execSpec) {
    this.execSpec = execSpec;
  }

  /**
   * Makes the specification require both what it already requires and what {@code additionalSpec}
   * requires. A call that violates an existing precondition is invalid, no matter what {@code
   * additionalSpec} says; see {@link ExecutableSpecification#merge}.
   *
   * @param additionalSpec another specification for this object
   */
  public void addExecutableSpecification(ExecutableSpecification additionalSpec) {
    if (additionalSpec.isEmpty()) {
      return;
    }
    ExecutableSpecification oldSpec = execSpec;
    execSpec =
        (oldSpec == null || oldSpec.isEmpty())
            ? additionalSpec
            : ExecutableSpecification.merge(oldSpec, additionalSpec);
  }

  /**
   * Returns the specification.
   *
   * @return the specification to use for this object
   */
  public @Nullable ExecutableSpecification getExecutableSpecification() {
    return execSpec;
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof TypedOperation)) {
      return false;
    }
    TypedOperation op = (TypedOperation) obj;
    return getOperation().equals(op.getOperation())
        && inputTypes.equals(op.inputTypes)
        && outputType.equals(op.outputType);
  }

  /**
   * Compares this {@link TypedOperation} to another. Orders operations by type (any {@link
   * TypedTermOperation} object precedes a {@link TypedClassOperation}) then lexicographically
   * (alphabetically comparing class names, then operation names, then input type names, and finally
   * output type names).
   *
   * @param other the {@link TypedOperation} to compare with this operation
   * @return some value {@literal <} 0 if this operation precedes {@code op}, 0 if the operations
   *     are identical, and some value {@literal >} 0 if this operation succeeds {@code op}
   */
  @Override
  public final int compareTo(TypedOperation other) {
    // term operations precede any class operation
    if (this instanceof TypedTermOperation && other instanceof TypedClassOperation) {
      return -1;
    }
    if (this instanceof TypedClassOperation && other instanceof TypedTermOperation) {
      return 1;
    }

    int result;

    // do lexicographical comparison of name
    result = this.getName().compareTo(other.getName());
    if (result != 0) {
      return result;
    }
    // then input types
    result = this.inputTypes.compareTo(other.inputTypes);
    if (result != 0) {
      return result;
    }

    if (this instanceof TypedClassOperation) {
      // For class operations, compare declaring class last to reduce size of diffs
      // (though it makes the log harder for a person to read!).
      TypedClassOperation thisOp = (TypedClassOperation) this;
      TypedClassOperation otherOp = (TypedClassOperation) other;
      result = thisOp.getDeclaringType().compareTo(otherOp.getDeclaringType());
      if (result != 0) {
        return result;
      }
    }

    // the output type
    // (TODO: Why is this comparison necessary?  MethodComparator ignores the output type, and this
    // comparison makes this method comparator inconsistent with MethodComparator.)
    result = this.outputType.compareTo(other.outputType);
    if (result != 0) {
      return result;
    }

    assert result == 0;
    return result;
  }

  @Override
  public int hashCode() {
    return Objects.hash(getOperation(), inputTypes, outputType);
  }

  @Override
  public String toString() {
    String specString = (execSpec == null) ? "" : (" [spec: " + execSpec.toString() + "]");
    return StringsPlume.escapeJava(getName())
        + " : "
        + inputTypes
        + " -> "
        + outputType
        + specString;
  }

  @Override
  public String getName() {
    return operation.getName();
  }

  /**
   * Returns the signature string for this operation.
   *
   * @return a string with the fully-qualified operation name and input type-tuple
   */
  public String getSignatureString() {
    return getName() + inputTypes;
  }

  /**
   * Returns the tuple of input types for this operation. For a non-static method call or an
   * instance field access, the first input type is the type of the receiver: the declaring class of
   * the method or field, or a subtype that inherits the method or field.
   *
   * @return tuple of concrete input types
   */
  public TypeTuple getInputTypes() {
    return inputTypes;
  }

  /**
   * Returns the output type returned by the operation.
   *
   * @return {@link Type} type returned by this operation
   */
  public Type getOutputType() {
    return outputType;
  }

  /**
   * Returns the enclosed operation in this typed operation.
   *
   * @return the enclosed operation
   */
  public CallableOperation getOperation() {
    return operation;
  }

  /**
   * Returns true if source code can call this operation on the given variables.
   *
   * @param inputVars the variables that are inputs to this operation
   * @return true if source code can express the call
   */
  public boolean isExpressible(List<Variable> inputVars) {
    return true;
  }

  /**
   * Returns true if some input or output type of this operation has a wildcard type argument.
   *
   * @return true if at least one input or output type has a wildcard type argument, false otherwise
   * @see randoop.types.ClassOrInterfaceType#hasWildcardArgument()
   */
  public abstract boolean hasWildcardTypes();

  /**
   * Returns true if this operation is generic. An operation is generic if any of its input and
   * output types are generic.
   *
   * @return true if the operation is generic, false if not
   */
  public final boolean isGeneric() {
    return isGeneric(false);
  }

  /**
   * Returns true if this operation is generic. An operation is generic if any of its input and
   * output types are generic.
   *
   * @param ignoreWildcards if true, ignore wildcards; that is, treat wildcards as not making the
   *     operation generic
   * @return true if the operation is generic, false if not
   */
  public boolean isGeneric(boolean ignoreWildcards) {
    return inputTypes.isGeneric(ignoreWildcards) || outputType.isGeneric(ignoreWildcards);
  }

  @Override
  public boolean isStatic() {
    return operation.isStatic();
  }

  @Override
  public boolean isMessage() {
    return operation.isMessage();
  }

  @Override
  public boolean isMethodCall() {
    return operation.isMethodCall();
  }

  @Override
  public boolean isConstantField() {
    return operation.isConstantField();
  }

  @Override
  public boolean isConstructorCall() {
    return operation.isConstructorCall();
  }

  @Override
  public boolean isNonreceivingValue() {
    return operation.isNonreceivingValue();
  }

  @Override
  public Object getValue() {
    return operation.getValue();
  }

  @Override
  public boolean satisfies(ReflectionPredicate reflectionPredicate) {
    return operation.satisfies(reflectionPredicate);
  }

  /**
   * Appends Java text for this operation to the given {@code StringBuilder}, and using the given
   * variables.
   *
   * @param inputVars the list of input variables for this operation
   * @param b the {@code StringBuilder}
   */
  public abstract void appendCode(List<Variable> inputVars, StringBuilder b);

  /**
   * Performs this operation using the array of input values.
   *
   * @param input array containing appropriate inputs to operation
   * @return results of executing this statement
   */
  public ExecutionOutcome execute(Object[] input) {
    assert input.length == inputTypes.size()
        : "operation execute expected " + inputTypes.size() + ", but got " + input.length;

    return this.getOperation().execute(input);
  }

  /**
   * Applies the given substitution to the generic types in this operation, and returns a new
   * operation with the instantiated types.
   *
   * @param substitution the substitution
   * @return the operation resulting from applying the substitution to the types of this operation
   */
  public abstract TypedOperation substitute(Substitution substitution);

  /**
   * Applies a capture conversion to the wildcard types of this operation, and returns a new
   * operation with new type variables for the wildcard types.
   *
   * @return the operation result from applying a capture conversion to wildcard types of this
   *     operation
   */
  public abstract TypedOperation applyCaptureConversion();

  /**
   * Returns an empty list representing the type parameters of this.
   *
   * <p>Clients (such as subclasses calling this via super) may mutate the list.
   *
   * @return an empty list representing the type parameters of this, which clients may mutate
   */
  public List<TypeVariable> getTypeParameters() {
    // Implementation note: clients mutate the list, so don't use Collections.emptyList.
    // The number of type parameters is usually small.
    return new ArrayList<>(1);
  }

  /**
   * Constructs a string representation of this operation that can be parsed by parse methods of the
   * implementing types.
   *
   * @return a string representation of this operation
   */
  public abstract String toParsableString();

  /**
   * Constructs a {@link TypedOperation} for a constructor object.
   *
   * <p>The first input type of the constructor of an inner class, such as {@code Outer<T>.Inner},
   * is the type of the outer instance, {@code Outer<T>}. Therefore, a substitution gives the outer
   * instance and the new object the same type arguments.
   *
   * @param constructor the reflective constructor object
   * @return the typed operation for the constructor
   */
  public static TypedClassOperation forConstructor(Constructor<?> constructor) {
    ConstructorCall op = new ConstructorCall(constructor);
    ClassOrInterfaceType declaringType =
        ClassOrInterfaceType.forClass(constructor.getDeclaringClass());
    List<Type> paramTypes =
        CollectionsPlume.mapList(Type::forType, constructor.getGenericParameterTypes());
    ClassOrInterfaceType enclosingType = declaringType.getEnclosingType();
    if (enclosingType != null) {
      // getGenericParameterTypes() omits the outer instance if the class file has a generic
      // signature for the constructor.  Otherwise, it gives the raw type of the outer instance.
      if (paramTypes.size() == constructor.getParameterCount()) {
        paramTypes.set(0, enclosingType);
      } else {
        paramTypes.add(0, enclosingType);
      }
    }
    TypeTuple inputTypes = new TypeTuple(paramTypes);
    return new TypedClassOperation(op, declaringType, inputTypes, declaringType);
  }

  /**
   * Returns an operation for {@code executable} whose types are all erased. Unlike the results of
   * {@link #forConstructor} and {@link #forMethod}, the result does not depend on any generic
   * declaration, which reflection cannot read if, for example, the declaration mentions a type that
   * is not on the classpath. The result is suitable for determining whether to omit {@code
   * executable}, but not for generating a test.
   *
   * <p>If reflection cannot read even an erased parameter type or return type (for example, because
   * the class that encloses it is not on the classpath), then the result uses {@code Object}
   * instead. That does not affect whether to omit {@code executable}, which depends on {@link
   * TypedClassOperation#getRawSignature} rather than on the types of the operation. However, the
   * results for two overloads can have the same types.
   *
   * @param executable a constructor or method
   * @return an operation for {@code executable} whose types are all erased
   */
  public static TypedClassOperation forErasure(Executable executable) {
    ClassOrInterfaceType declaringType =
        ClassOrInterfaceType.forType(executable.getDeclaringClass());
    List<Type> inputTypes = new ArrayList<>(executable.getParameterCount() + 1);
    CallableOperation op;
    Type outputType;
    if (executable instanceof Method) {
      Method method = (Method) executable;
      op = new MethodCall(method);
      if (!op.isStatic()) {
        inputTypes.add(declaringType);
      }
      outputType = forErasedType(method.getReturnType());
    } else {
      op = new ConstructorCall((Constructor<?>) executable);
      outputType = declaringType;
    }
    for (Class<?> parameterType : executable.getParameterTypes()) {
      inputTypes.add(forErasedType(parameterType));
    }
    return new TypedClassOperation(
        op,
        declaringType,
        new TypeTuple(inputTypes),
        outputType,
        /* execSpec= */ null,
        /* methodTypeArguments= */ Collections.emptyList());
  }

  /**
   * Returns the type for {@code c}, or {@code Object} if reflection cannot read {@code c}.
   *
   * @param c an erased type
   * @return the type for {@code c}, or {@code Object} if reflection cannot read {@code c}
   */
  private static Type forErasedType(Class<?> c) {
    try {
      return Type.forType(c);
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      return JavaTypes.OBJECT_TYPE;
    }
  }

  /**
   * Constructs a {@link TypedOperation} for a method object.
   *
   * <p>If the method is a visibility bridge, the types of the operation are those of the superclass
   * method that the bridge exposes, as a member of the bridge's class. A bridge method has only
   * erased types: if {@code Sub} extends {@code Base<String>}, then {@code Sub}'s bridge for {@code
   * Base.remove(K)} is {@code remove(Object)}, but source code calls it as {@code remove(String)}.
   *
   * @param method the reflective method object
   * @return the typed operation for the given method
   * @throws RandoopSpecificationError if a specification derived from the method's annotations does
   *     not compile
   */
  public static TypedClassOperation forMethod(Method method) throws RandoopSpecificationError {

    Class<?> declaringClass = method.getDeclaringClass();
    List<Type> methodParamTypes =
        CollectionsPlume.mapList(Type::forType, method.getGenericParameterTypes());

    // Do this before reading the return type of the method, which might mention a type that is not
    // on the classpath. The operation uses the return type of the enum's method instead.
    if (declaringClass.isAnonymousClass()) {
      Class<?> enclosingClass = declaringClass.getEnclosingClass();
      if (enclosingClass != null && enclosingClass.isEnum()) {
        // is a method in anonymous class for enum constant
        TypedClassOperation anonEnumOperation =
            getAnonEnumOperation(method, methodParamTypes, enclosingClass);
        setSpecificationFromAnnotations(anonEnumOperation);
        return anonEnumOperation;
      }
    }

    Type outputType = Type.forType(method.getGenericReturnType());
    // True if a call contains an implicit cast of the result.
    boolean needsCast = isVariableOrArrayOfVariable(method.getGenericReturnType());

    Method exposedMethod = DefaultReflectionPredicate.getExposedMethod(method);
    List<Type> exposedTypes =
        exposedMethod == null
            ? null
            : DefaultReflectionPredicate.getMemberTypes(exposedMethod, declaringClass);
    // If exposedTypes is null, use the types of the method itself. For a visibility bridge, those
    // are the erased types.
    if (exposedMethod != null && exposedTypes != null) {
      // The choice of IS_PUBLIC is deliberate and conservative. This method does not know which
      // accessibility predicate Randoop uses. If the tests are in the package of a package-private
      // class, then they could name the exact type, but a less precise type also compiles.
      int numParams = exposedTypes.size() - 1;
      List<Type> exposedParamTypes = exposedTypes.subList(0, numParams);
      methodParamTypes =
          CollectionsPlume.mapList(TypedOperation::eraseIfInaccessible, exposedParamTypes);
      java.lang.reflect.Type exposedReturnType = exposedMethod.getGenericReturnType();
      if (!methodParamTypes.equals(exposedParamTypes)
          && isMethodVariableOrArrayOfMethodVariable(exposedReturnType)) {
        // An argument whose type is erased requires an unchecked conversion, so the compiler erases
        // the return type (JLS section 15.12.2.6). For example, given `<T> T m(List<Hidden>, T)`,
        // the type of the call `x.m(rawList, "")` is Object rather than String. Use the bridge's
        // return type, which is erased.
        needsCast = false;
      } else {
        Type exposedOutputType = exposedTypes.get(numParams);
        if (AccessibilityPredicate.IS_PUBLIC.isAccessible(exposedOutputType)) {
          outputType = exposedOutputType;
        }
        // Otherwise, a test cannot name the exact type, but it can use the result as a value of the
        // bridge's return type, which is a supertype of the exact type.
        needsCast = isVariableOrArrayOfVariable(exposedReturnType);
      }
    }

    List<Type> paramTypes = new ArrayList<>(methodParamTypes.size() + 1);
    MethodCall op = new MethodCall(method);
    ClassOrInterfaceType declaringType = ClassOrInterfaceType.forClass(method.getDeclaringClass());
    if (!op.isStatic()) {
      paramTypes.add(declaringType);
    }
    paramTypes.addAll(methodParamTypes);
    TypeTuple inputTypes = new TypeTuple(paramTypes);
    TypedClassOperation result =
        needsCast
            ? new TypedClassOperationWithCast(op, declaringType, inputTypes, outputType)
            : new TypedClassOperation(op, declaringType, inputTypes, outputType);
    setSpecificationFromAnnotations(result);
    return result;
  }

  /**
   * Returns true if {@code type} is a type variable or an array whose element type is a type
   * variable, such as {@code T} or {@code T[][]}. The erasure of such a type can differ from the
   * erasure of its instantiation, so a call to a method with such a return type, or a read of a
   * field with such a type, contains an implicit cast, which reflection does not perform.
   *
   * @param type a type
   * @return true if {@code type} is a type variable or an array of a type variable
   */
  private static boolean isVariableOrArrayOfVariable(java.lang.reflect.Type type) {
    return getGenericElementType(type) instanceof java.lang.reflect.TypeVariable;
  }

  /**
   * Returns true if {@code type} is a type variable that a method declares, or an array whose
   * element type is such a type variable. Returns false for a type variable that a class declares.
   *
   * @param type a type
   * @return true if {@code type} is a type variable of a method or an array of one
   */
  private static boolean isMethodVariableOrArrayOfMethodVariable(java.lang.reflect.Type type) {
    java.lang.reflect.Type elementType = getGenericElementType(type);
    return elementType instanceof java.lang.reflect.TypeVariable
        && ((java.lang.reflect.TypeVariable<?>) elementType).getGenericDeclaration()
            instanceof Method;
  }

  /**
   * Returns the element type of {@code type} if it is a generic array type, such as {@code T} for
   * {@code T[][]}. Otherwise, returns {@code type}.
   *
   * @param type a type
   * @return the element type of a generic array type, or {@code type} itself
   */
  private static java.lang.reflect.Type getGenericElementType(java.lang.reflect.Type type) {
    java.lang.reflect.Type elementType = type;
    while (elementType instanceof GenericArrayType) {
      elementType = ((GenericArrayType) elementType).getGenericComponentType();
    }
    return elementType;
  }

  /**
   * Returns {@code type}, or its erasure if {@code type} mentions a non-public class. For example,
   * returns {@code List} for {@code List<Hidden>}: a test cannot name {@code List<Hidden>}, but it
   * can pass a {@code List} where a method requires a {@code List<Hidden>}.
   *
   * @param type a type
   * @return {@code type} if it mentions only public classes, or else its erasure
   */
  private static Type eraseIfInaccessible(Type type) {
    // An inaccessible type is not a type variable, so it has a runtime class.
    return AccessibilityPredicate.IS_PUBLIC.isAccessible(type)
        ? type
        : Type.forType(type.getRuntimeClass());
  }

  /**
   * Constructs a {@link TypedOperation} for an enum from a method object that is a member of an
   * anonymous class for an enum constant. Will return null if no matching method is found in the
   * enum.
   *
   * @param method the method of the anonymous class
   * @param methodParamTypes the parameter types of the method
   * @param enumClass the declaring class
   * @return the typed operation for the given method, null if no matching method is found in {@code
   *     enumClass}
   */
  private static @Nullable TypedClassOperation getAnonEnumOperation(
      Method method, List<Type> methodParamTypes, Class<?> enumClass) {
    ClassOrInterfaceType enumType = ClassOrInterfaceType.forClass(enumClass);

    /*
     * Have to determine whether parameter types match.
     * If the method comes from a generic type, the parameters for the method will be instantiated
     * and it is necessary to build the instantiated parameter list.
     */
    // TODO verify that subsignature conditions on erasure met (JLS 8.4.2)
    for (Method publicMethod : enumClass.getMethods()) {
      if (!publicMethod.getName().equals(method.getName())) {
        continue;
      }
      java.lang.reflect.Type[] mGenericParamTypes = publicMethod.getGenericParameterTypes();
      if (mGenericParamTypes.length != method.getGenericParameterTypes().length) {
        continue;
      }
      List<Type> paramTypes = new ArrayList<>(mGenericParamTypes.length + 1);
      MethodCall op = new MethodCall(publicMethod);
      if (!op.isStatic()) {
        paramTypes.add(enumType);
      }
      for (java.lang.reflect.Type t : mGenericParamTypes) {
        paramTypes.add(Type.forType(t));
      }
      TypeTuple inputTypes = new TypeTuple(paramTypes);
      Type outputType = Type.forType(publicMethod.getGenericReturnType());

      ClassOrInterfaceType methodDeclaringType =
          ClassOrInterfaceType.forClass(publicMethod.getDeclaringClass());
      if (methodDeclaringType.isGeneric()) {
        GenericClassType genDeclaringType = (GenericClassType) methodDeclaringType;
        InstantiatedType superType = enumType.getMatchingSupertype(genDeclaringType);
        Substitution substitution = superType == null ? null : superType.getTypeSubstitution();
        if (substitution == null) {
          // The enum inherits the method from a raw type.
          TypedClassOperation rawOperation =
              new TypedClassOperation(op, methodDeclaringType, inputTypes, outputType)
                  .asInheritedFromRawType(enumType);
          inputTypes = rawOperation.getInputTypes();
          outputType = rawOperation.getOutputType();
        } else {
          inputTypes = inputTypes.substitute(substitution);
          outputType = outputType.substitute(substitution);
        }
      }

      // check if param types match
      int d = op.isStatic() ? 0 : 1;
      int i = 0;
      while (i < methodParamTypes.size() && methodParamTypes.get(i).equals(inputTypes.get(i + d))) {
        i++;
      }
      if (i == methodParamTypes.size()) {
        return new TypedClassOperation(op, enumType, inputTypes, outputType);
      }
    }
    /*
     * When dredging methods from anonymous classes, end up with methods that have Object instead
     * of generic type parameter. These just cause pain when generating code, and this code
     * assumes that the current method is one of these if we cannot find a match.
     */
    String msg =
        method.getName()
            + " is bridge? "
            + method.isBridge()
            + " is synthetic? "
            + method.isSynthetic();
    throw new RandoopBug(msg);
  }

  /**
   * Creates a {@link TypedOperation} that represents a read access to a field.
   *
   * @param field the field
   * @param declaringType the declaring type for the field
   * @param fieldType the type of the field, as a member of {@code declaringType}
   * @return an operation to access the given field of the declaring type
   */
  public static TypedClassOperation createGetterForField(
      Field field, ClassOrInterfaceType declaringType, Type fieldType) {
    AccessibleField accessibleField = new AccessibleField(field, declaringType);
    List<Type> inputTypes = new ArrayList<>(1);
    if (!accessibleField.isStatic()) {
      inputTypes.add(declaringType);
    }
    FieldGet op = new FieldGet(accessibleField);
    TypeTuple inputTypeTuple = new TypeTuple(inputTypes);
    // If the declared type of the field is a type variable or an array of a type variable, then
    // compiled code that reads the field contains an implicit cast.
    return isVariableOrArrayOfVariable(field.getGenericType())
        ? new TypedClassOperationWithCast(op, declaringType, inputTypeTuple, fieldType)
        : new TypedClassOperation(op, declaringType, inputTypeTuple, fieldType);
  }

  /**
   * Creates a {@link TypedOperation} that represents a write access to a field.
   *
   * @param field the field
   * @param declaringType the declaring type of the field
   * @param fieldType the type of the field, as a member of {@code declaringType}
   * @return an operation to set the value of the given field of the declaring type
   */
  public static TypedClassOperation createSetterForField(
      Field field, ClassOrInterfaceType declaringType, Type fieldType) {
    AccessibleField accessibleField = new AccessibleField(field, declaringType);
    List<Type> inputTypes = new ArrayList<>(2);
    if (!accessibleField.isStatic()) {
      inputTypes.add(declaringType);
    }
    inputTypes.add(fieldType);
    return new TypedClassOperation(
        new FieldSet(accessibleField),
        declaringType,
        new TypeTuple(inputTypes),
        JavaTypes.VOID_TYPE);
  }

  /**
   * Creates an operation that initializes a variable to the zero value for the given type.
   *
   * @param type the type of the initialization
   * @return the initialization operation
   */
  public static TypedOperation createNullOrZeroInitializationForType(Type type) {
    return createNonreceiverInitialization(NonreceiverTerm.createNullOrZeroTerm(type));
  }

  /**
   * Creates an operation that initializes a variable to a given primitive value.
   *
   * @param type the primitive type
   * @param value the value for initialization
   * @return the initialization operation
   */
  public static TypedOperation createPrimitiveInitialization(Type type, Object value) {
    Type valueType = Type.forValue(value);
    assert valueType.isNonreceiverType() : "must be nonreceiver type, got " + type.getBinaryName();
    return createNonreceiverInitialization(new NonreceiverTerm(type, value));
  }

  /**
   * Creates an operation that uses the given {@link NonreceiverTerm} for initializing a variable.
   *
   * @param term the {@link NonreceiverTerm}
   * @return the initialization operation
   */
  public static TypedOperation createNonreceiverInitialization(NonreceiverTerm term) {
    return new TypedTermOperation(term, new TypeTuple(), term.getType());
  }

  /**
   * Creates an operation that creates an array of the given type and size.
   *
   * @param arrayType the type of the array
   * @param size the size of the created array
   * @return the array creation operation
   */
  public static TypedOperation createInitializedArrayCreation(ArrayType arrayType, int size) {
    List<Type> typeList = Collections.nCopies(size, arrayType.getComponentType());
    TypeTuple inputTypes = new TypeTuple(typeList);
    return new TypedTermOperation(
        new InitializedArrayCreation(arrayType, size), inputTypes, arrayType);
  }

  /**
   * Creates a simple array creation operation for the given type.
   *
   * @param arrayType the desired array type
   * @return an operation to create an array of the given type
   */
  public static TypedOperation createArrayCreation(ArrayType arrayType) {
    List<Type> typeList = Collections.singletonList(JavaTypes.INT_TYPE);
    TypeTuple inputTypes = new TypeTuple(typeList);
    return new TypedTermOperation(new ArrayCreation(arrayType), inputTypes, arrayType);
  }

  /**
   * Creates an operation to cast from one type to another.
   *
   * @param fromType the input type
   * @param toType the resulting type
   * @return an operation that casts the input type to the result type
   */
  public static TypedOperation createCast(Type fromType, Type toType) {
    List<Type> typeList = Collections.singletonList(fromType);
    TypeTuple inputTypes = new TypeTuple(typeList);
    return new TypedTermOperation(new UncheckedCast(toType), inputTypes, toType);
  }

  /**
   * Creates an operation to assign a value to an array element.
   *
   * @param arrayType the type of the array
   * @return an operation that
   */
  public static TypedOperation createArrayElementAssignment(ArrayType arrayType) {
    Type componentType = arrayType.getComponentType();
    List<Type> typeList = new ArrayList<>(3);
    typeList.add(arrayType);
    typeList.add(JavaTypes.INT_TYPE);
    typeList.add(componentType);
    TypeTuple inputTypes = new TypeTuple(typeList);
    return new TypedTermOperation(
        new ArrayElementSet(componentType), inputTypes, JavaTypes.VOID_TYPE);
  }

  @Override
  public boolean isUncheckedCast() {
    return operation.isUncheckedCast();
  }

  /**
   * Tests the specification for this operation against the argument values and returns the {@link
   * ExpectedOutcomeTable} indicating the results of checking the pre-conditions of the
   * specifications of the operation.
   *
   * @param values the argument values
   * @return the {@link ExpectedOutcomeTable} indicating the results of checking the pre-conditions
   *     of the specifications of the operation
   * @throws RandoopSpecificationError if a guard expression cannot be evaluated
   */
  public ExpectedOutcomeTable checkPrestate(@Nullable Object[] values)
      throws RandoopSpecificationError {
    if (execSpec == null) {
      return new ExpectedOutcomeTable();
    }
    return execSpec.checkPrestate(addNullReceiverIfStatic(values));
  }

  /**
   * Inserts {@code null} as first argument when this operation is static.
   *
   * <p>This is necessary because the argument array for checking an {@link Operation} is always
   * assumed to have a "receiver" argument, which is null (and ignored) for a static method.
   *
   * @param values the argument array for this operation
   * @return the corresponding operation array for checking a {@link ExecutableBooleanExpression}
   */
  private @Nullable Object[] addNullReceiverIfStatic(@Nullable Object[] values) {
    @Nullable Object[] args = values;
    if (this.isStatic()) {
      args = new Object[values.length + 1];
      args[0] = null;
      System.arraycopy(values, 0, args, 1, values.length);
    }
    return args;
  }

  /**
   * RankedTypedOperation is a wrapper around a TypedOperation and a number. The number represents a
   * ranking or priority. The purpose of this class is to be put in a priority queue.
   */
  public static class RankedTypeOperation {
    /** Ranking value for the TypedOperation. */
    public final double ranking;

    /** The wrapped operation. */
    public final TypedClassOperation operation;

    /**
     * Constructor to populate ranking and operation.
     *
     * @param ranking value associated with the operation
     * @param operation wrapped operation
     */
    public RankedTypeOperation(double ranking, TypedClassOperation operation) {
      this.ranking = ranking;
      this.operation = operation;
    }
  }

  /** Comparator used for sorting by ranking. */
  public static final Comparator<RankedTypeOperation> compareRankedTypeOperation =
      (RankedTypeOperation t, RankedTypeOperation t1) -> {
        int rankingComparison = Double.valueOf(t.ranking).compareTo(t1.ranking);
        if (rankingComparison != 0) {
          return rankingComparison;
        }
        return t.operation.getName().compareTo(t1.operation.getName());
      };
}
