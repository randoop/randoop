package randoop.operation;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.CollectionsPlume;
import org.plumelib.util.MapsP;
import org.plumelib.util.StringsPlume;
import randoop.condition.ExecutableSpecification;
import randoop.main.RandoopBug;
import randoop.reflection.RawSignature;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.NonParameterizedType;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.types.TypeVariable;
import randoop.util.Log;

/**
 * Represents a TypedOperation and its declaring class. Examples of TypedOperations that have a
 * declaring class are a method call or field access.
 */
public class TypedClassOperation extends TypedOperation {
  /** The declaring type for this operation. */
  private final ClassOrInterfaceType declaringType;

  /**
   * The type arguments for the type parameters of the method or constructor that this calls. A type
   * parameter that is not instantiated is represented by itself. The list is empty if this does not
   * call a generic method or constructor.
   *
   * <p>{@code equals}, {@code hashCode}, and {@code compareTo} ignore this field. Two operations
   * that differ only in this field have the same input types and output type, and they execute the
   * same way. They differ only in a type argument that no input or output type mentions, such as
   * that for {@code T} in {@code <T, C extends Collection<T>> int size(C)}.
   */
  private final List<ReferenceType> methodTypeArguments;

  /** The cached value of {@link #getRawSignature()}. */
  private @MonotonicNonNull RawSignature rawSignature = null;

  /**
   * Creates a {@link TypedClassOperation} for a given {@link CallableOperation} indicating the
   * signature of the operation.
   *
   * @param operation the {@link CallableOperation}
   * @param declaringType the declaring class type for this operation
   * @param inputTypes the input types for the operation
   * @param outputType the output types for the operation
   */
  public TypedClassOperation(
      CallableOperation operation,
      ClassOrInterfaceType declaringType,
      TypeTuple inputTypes,
      Type outputType) {
    this(operation, declaringType, inputTypes, outputType, null);
  }

  /**
   * Creates a {@link TypedClassOperation} for a given {@link CallableOperation} indicating the
   * signature of the operation.
   *
   * @param operation the {@link CallableOperation}
   * @param declaringType the declaring class type for this operation
   * @param inputTypes the input types for the operation
   * @param outputType the output types for the operation
   * @param execSpec the specification for the operation
   */
  public TypedClassOperation(
      CallableOperation operation,
      ClassOrInterfaceType declaringType,
      TypeTuple inputTypes,
      Type outputType,
      @Nullable ExecutableSpecification execSpec) {
    this(
        operation,
        declaringType,
        inputTypes,
        outputType,
        execSpec,
        getMethodTypeParameters(operation));
  }

  /**
   * Creates a {@link TypedClassOperation} for a given {@link CallableOperation}, with the given
   * type arguments for the method or constructor that it calls.
   *
   * @param operation the {@link CallableOperation}
   * @param declaringType the declaring class type for this operation
   * @param inputTypes the input types for the operation
   * @param outputType the output types for the operation
   * @param execSpec the specification for the operation
   * @param methodTypeArguments the type arguments for the type parameters of the method or
   *     constructor, in which a type parameter that is not instantiated is represented by itself
   */
  /*package*/ TypedClassOperation(
      CallableOperation operation,
      ClassOrInterfaceType declaringType,
      TypeTuple inputTypes,
      Type outputType,
      @Nullable ExecutableSpecification execSpec,
      List<ReferenceType> methodTypeArguments) {
    super(operation, inputTypes, outputType, execSpec);
    this.declaringType = declaringType;
    this.methodTypeArguments = methodTypeArguments;
  }

  /**
   * Returns the type parameters of the method or constructor that {@code operation} calls. The
   * result does not include the type parameters of the declaring class.
   *
   * @param operation a {@link CallableOperation}
   * @return the type parameters of the method or constructor that {@code operation} calls, or an
   *     empty list if it does not call a generic method or constructor
   */
  private static List<ReferenceType> getMethodTypeParameters(CallableOperation operation) {
    AccessibleObject reflectionObject = operation.getReflectionObject();
    if (!(reflectionObject instanceof Executable)) {
      return Collections.emptyList();
    }
    java.lang.reflect.TypeVariable<?>[] typeParameters =
        ((Executable) reflectionObject).getTypeParameters();
    // Most methods are not generic, so avoid creating a list for each one.
    return typeParameters.length == 0
        ? Collections.emptyList()
        : CollectionsPlume.mapList(TypeVariable::forType, typeParameters);
  }

  /**
   * Returns the type arguments for the type parameters of the method or constructor that this
   * calls, in the order in which the method or constructor declares its type parameters. For
   * example, returns {@code [String]} if this calls {@code <T> Box<T> of(T)} with an argument of
   * type {@code String}. The result does not include the type arguments of the declaring class.
   *
   * <p>A type argument can be a type that source code cannot name, such as a capture variable, if
   * no input or output type mentions it.
   *
   * @return the type arguments for the type parameters of the method or constructor; an empty list
   *     if it has no type parameters or if some type parameter is not instantiated
   */
  public List<ReferenceType> getMethodTypeArguments() {
    for (ReferenceType typeArgument : methodTypeArguments) {
      if (typeArgument.isGeneric(/* ignoreWildcards= */ true)) {
        return Collections.emptyList();
      }
    }
    return Collections.unmodifiableList(methodTypeArguments);
  }

  /**
   * Returns {@link #methodTypeArguments}, for use in an operation that is derived from this one.
   *
   * @return the type arguments, in which a type parameter that is not instantiated is represented
   *     by itself
   */
  /*package*/ final List<ReferenceType> getPartialMethodTypeArguments() {
    return methodTypeArguments;
  }

  /**
   * Returns the result of applying {@code substitution} to {@link #methodTypeArguments}.
   *
   * @param substitution a substitution
   * @return the type arguments of {@code this.substitute(substitution)}
   */
  /*package*/ final List<ReferenceType> substituteMethodTypeArguments(Substitution substitution) {
    return methodTypeArguments.isEmpty()
        ? methodTypeArguments
        : CollectionsPlume.mapList(
            (ReferenceType type) -> type.substitute(substitution), methodTypeArguments);
  }

  /**
   * Returns true if source code can call this operation on the given variables. Returns false, and
   * logs the operation, if this calls an overloaded method or constructor, and {@link CallForm}
   * finds no form of the call for which the compiler chooses it. Another instantiation of the same
   * method might be expressible, as might a call on a receiver of another type.
   *
   * <p>For example, suppose that a class declares {@code <T extends Hidden> void f(T)} and {@code
   * void f(Sub)}, where {@code Sub} is a subclass of the inaccessible class {@code Hidden}. If the
   * argument has type {@code Sub}, the compiler always chooses the second method, and source code
   * cannot cast the argument to {@code Hidden}.
   *
   * @param inputVars the variables that are inputs to this operation
   * @return true if source code can express the call
   */
  @Override
  public boolean isExpressible(List<Variable> inputVars) {
    if (chooseCallForm(inputVars) != null) {
      return true;
    }
    Log.logPrintf(
        "Source code cannot express a call, because the compiler does not choose this overload:"
            + " %s%n",
        this);
    return false;
  }

  /**
   * Returns the form of a call to this operation.
   *
   * @param inputVars the variables that are inputs to this operation
   * @return the form of the call; null if no form works
   */
  private @Nullable CallForm chooseCallForm(List<Variable> inputVars) {
    // The code for an inner class constructor depends on the type of the outer instance variable.
    boolean hasOuterInstance = isConstructorCall() && declaringType.getEnclosingType() != null;
    return CallForm.choose(
        this, hasReceiver() || hasOuterInstance ? inputVars.get(0).getType() : declaringType);
  }

  /**
   * Returns true if this calls an instance method.
   *
   * @return true if this calls an instance method
   */
  private boolean hasReceiver() {
    return isMethodCall() && !isStatic();
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof TypedClassOperation)) {
      return false;
    }
    TypedClassOperation op = (TypedClassOperation) obj;
    return declaringType.equals(op.declaringType) && super.equals(obj);
  }

  @Override
  public int hashCode() {
    return Objects.hash(super.hashCode(), declaringType);
  }

  /**
   * Returns the class in which the operation is defined.
   *
   * @return class to which the operation belongs
   */
  public ClassOrInterfaceType getDeclaringType() {
    return declaringType;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Applies the substitution to the declaring type, all input types, the output type, and the
   * type arguments of the method.
   */
  @Override
  public TypedClassOperation substitute(Substitution substitution) {
    if (substitution.isEmpty()) {
      return this;
    }
    ClassOrInterfaceType declaringType = this.declaringType.substitute(substitution);
    TypeTuple inputTypes = this.getInputTypes().substitute(substitution);
    Type outputType = this.getOutputType().substitute(substitution);
    return new TypedClassOperation(
        this.getOperation(),
        declaringType,
        inputTypes,
        outputType,
        this.getExecutableSpecification(),
        substituteMethodTypeArguments(substitution));
  }

  /**
   * Returns a copy of this operation, with its input types replaced by the given ones. This
   * implementation returns a {@code TypedClassOperation}. A subclass must override this method to
   * return an instance of the subclass, so that the result executes the same way as this does.
   *
   * @param inputTypes a tuple of input types for the result
   * @return a copy of this operation, with the given input types
   */
  public TypedClassOperation withInputTypes(TypeTuple inputTypes) {
    return new TypedClassOperation(
        this.getOperation(),
        declaringType,
        inputTypes,
        this.getOutputType(),
        this.getExecutableSpecification(),
        methodTypeArguments);
  }

  @Override
  public TypedClassOperation applyCaptureConversion() {
    TypeTuple inputTypes = this.getInputTypes().applyCaptureConversion();
    Type outputType = this.getOutputType();
    return new TypedClassOperation(
        this.getOperation(),
        declaringType,
        inputTypes,
        outputType,
        this.getExecutableSpecification(),
        methodTypeArguments);
  }

  /**
   * Produces a Java source code representation of this operation and appends it to the given
   * StringBuilder.
   *
   * @param inputVars the list of variables that are inputs to operation
   * @param b the {@link StringBuilder} to which code is added
   */
  @Override
  public void appendCode(List<Variable> inputVars, StringBuilder b) {
    assert inputVars.size() == this.getInputTypes().size()
        : "number of inputs doesn't match on operation appendCode";
    CallForm form = chooseCallForm(inputVars);
    this.getOperation()
        .appendCode(
            declaringType,
            getInputTypes(),
            getOutputType(),
            inputVars,
            form == null ? CallForm.PLAIN : form,
            b);
  }

  /**
   * Returns a string representation of this Operation, which can be read by the static {@code
   * parse} method for an Operation class. For a class C implementing the Operation interface, this
   * method should return a String s such that parsing the string returns an object equivalent to
   * this object, i.e., C.parse(this.s).equals(this).
   *
   * @return string descriptor of {@link Operation} object
   */
  @Override
  public String toParsableString() {
    return this.getOperation().toParsableString(declaringType, getInputTypes(), getOutputType());
  }

  @Override
  public String toString() {
    if (this.isGeneric()) {
      String b = "<" + StringsPlume.join(",", this.getTypeParameters()) + ">" + " ";
      return b + super.toString();
    } else {
      return super.toString();
    }
  }

  @Override
  public String getName() {
    return declaringType + "." + super.getName();
  }

  /**
   * Returns the simple name of this operation, not qualified by the declaring class.
   *
   * @return the unqualified name of this operation
   */
  public String getUnqualifiedBinaryName() {
    return super.getName();
  }

  @Override
  public boolean hasWildcardTypes() {
    return getInputTypes().hasWildcardArgument()
        || (getOutputType().isClassOrInterfaceType()
            && ((ClassOrInterfaceType) getOutputType()).hasWildcardArgument());
  }

  @Override
  public List<TypeVariable> getTypeParameters() {
    List<TypeVariable> inputTypeParams = getInputTypes().getTypeParameters();
    // This set, and the returned list, is likely to be very small.
    Set<TypeVariable> paramSet = new LinkedHashSet<>(MapsP.mapCapacity(inputTypeParams.size()));
    paramSet.addAll(inputTypeParams);
    if (getOutputType().isReferenceType()) {
      paramSet.addAll(((ReferenceType) getOutputType()).getTypeParameters());
    }
    return new ArrayList<>(paramSet);
  }

  /**
   * Returns the fully-qualified signature for this operation if it is a method or constructor call.
   *
   * @return this operation's fully qualified signature if it is a method or constructor call, null
   *     otherwise
   */
  public @Nullable String getFullyQualifiedSignature() {
    if (!this.isConstructorCall() && !this.isMethodCall()) {
      return null;
    }

    Package classPackage = this.declaringType.getPackage();
    String packageName = RawSignature.getPackageName(classPackage);
    String classname = this.getDeclaringType().getRawtype().getUnqualifiedBinaryName();
    String unqualifiedBinaryName = this.getUnqualifiedBinaryName();
    String name = unqualifiedBinaryName.equals("<init>") ? classname : unqualifiedBinaryName;

    Iterator<Type> inputTypeIterator = inputTypes.iterator();
    List<String> typeNames = new ArrayList<>(inputTypes.size());

    for (int i = 0; inputTypeIterator.hasNext(); i++) {
      String typeName = inputTypeIterator.next().getFqName();
      if (i == 0 && !isStatic()) {
        continue;
      }
      typeNames.add(typeName);
    }

    return ((packageName == null) ? "" : packageName + ".")
        + (classname.equals(name) ? name : classname + "." + name)
        + "("
        + StringsPlume.join(",", typeNames)
        + ")";
  }

  /**
   * Returns the {@link RawSignature} for this operation, which must be a method or constructor
   * call.
   *
   * @return the {@link RawSignature} of this method or constructor operation
   */
  public RawSignature getRawSignature() {
    // XXX Awkward: either refactor operations, or allow RawSignature to represent fields, probably
    // both.
    if (!this.isConstructorCall() && !this.isMethodCall()) {
      throw new RandoopBug(
          String.format("Don't call getRawSignature on %s [%s]", this, this.getClass()));
    }
    if (rawSignature == null) {
      Package classPackage = this.declaringType.getPackage();
      String packageName = RawSignature.getPackageName(classPackage);
      // Do not use getUnqualifiedBinaryName(), which differs from the binary name for a local or
      // anonymous class.
      String fullClassname = this.declaringType.getRuntimeClass().getName();
      String classname = fullClassname.substring(fullClassname.lastIndexOf('.') + 1);
      String name =
          this.getUnqualifiedBinaryName().equals("<init>")
              ? classname
              : this.getUnqualifiedBinaryName();

      Class<?>[] parameterTypes =
          this.isMethodCall()
              ? ((MethodCall) getOperation()).getMethod().getParameterTypes()
              : ((ConstructorCall) getOperation()).getConstructor().getParameterTypes();
      rawSignature = new RawSignature(packageName, classname, name, parameterTypes);
    }
    return rawSignature;
  }

  /**
   * Creates an operation with the same name, input types, and output type as this operation, but
   * having the given type as the owning class.
   *
   * <p>Note: this is only a valid object if {@code type} has the method. This is definitely the
   * case if {@code type} is a subtype of the declaring type of the operation, but this method does
   * not force that check because we sometimes want to create the operation for superclasses.
   *
   * @param type a type to substitute into the operation
   * @return an operation with {@code type} substituted for the declaring type of this operation.
   *     The returned object will be invalid if {@code type} does not have the method. The returned
   *     object may be {@code this}, if the argument is already {@code this}'s declaring type.
   */
  @SuppressWarnings("ReferenceEquality")
  public TypedClassOperation getOperationForType(ClassOrInterfaceType type) {
    if (type == this.getDeclaringType()) {
      return this;
    } else {
      return new TypedClassOperation(
          this.getOperation(),
          type,
          this.getInputTypes(),
          this.getOutputType(),
          // TODO: Is this the right ExecutableSpecification?
          this.getExecutableSpecification(),
          methodTypeArguments);
    }
  }

  /**
   * Returns this operation as a member that {@code receiverType} inherits from the raw type of this
   * operation's declaring type. For example, if {@code RawList} implements raw {@code List}, then
   * for the operation {@code List<E>.add(E)} and the receiver type {@code RawList}, the result is
   * {@code List.add(Object)}, whose receiver is a {@code RawList}.
   *
   * <p>The declaring type of the result is raw. If this operation uses an instance member, then the
   * types in its signature are erased (JLS section 4.8), and its receiver type is {@code
   * receiverType}. The receiver type is not the raw declaring type, because that type is a
   * supertype of types such as {@code List<String>}, on which a call with the erased signature
   * might not compile. The types in the signature of a static member are not erased.
   *
   * @param receiverType a type that inherits this operation's member from a raw type
   * @return this operation as a member of a raw type that {@code receiverType} inherits
   */
  public TypedClassOperation asInheritedFromRawType(ClassOrInterfaceType receiverType) {
    // The call to getRawtype erases the enclosing type.
    ClassOrInterfaceType rawDeclaringType =
        NonParameterizedType.forClass(declaringType.getRuntimeClass()).getRawtype();
    if (isStatic()) {
      return getOperationForType(rawDeclaringType);
    }

    List<Type> erasedInputTypes = new ArrayList<>(getInputTypes().size());
    erasedInputTypes.add(receiverType);
    Class<?> erasedOutputType;
    CallableOperation op = getOperation();
    if (op instanceof MethodCall) {
      Method method = ((MethodCall) op).getMethod();
      for (Class<?> parameterType : method.getParameterTypes()) {
        erasedInputTypes.add(Type.forType(parameterType));
      }
      erasedOutputType = method.getReturnType();
    } else if (op instanceof FieldGet) {
      erasedOutputType = ((FieldGet) op).getField().getRawField().getType();
    } else if (op instanceof FieldSet) {
      erasedInputTypes.add(Type.forType(((FieldSet) op).getField().getRawField().getType()));
      erasedOutputType = void.class;
    } else {
      throw new RandoopBug("Not an inheritable member: " + this);
    }
    return new TypedClassOperation(
        op,
        rawDeclaringType,
        new TypeTuple(erasedInputTypes),
        Type.forType(erasedOutputType),
        getExecutableSpecification());
  }
}
