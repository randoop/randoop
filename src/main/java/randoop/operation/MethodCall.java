package randoop.operation;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.ExecutionOutcome;
import randoop.condition.RandoopSpecificationError;
import randoop.reflection.ReflectionPredicate;
import randoop.sequence.Variable;
import randoop.types.ReferenceType;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.util.Log;
import randoop.util.MethodReflectionCode;
import randoop.util.ReflectionExecutor;
import randoop.util.Util;

/**
 * Represents a call to a method. It holds a reflective {@link java.lang.reflect.Method} object. It
 * caches values of computed reflective calls.
 *
 * <p>As an {@link Operation}, a call to a non-static method<br>
 * {@code T mname (T1,...,Tn)}<br>
 * of class C can be represented formally as an operation<br>
 * <i>mname</i>: [<i>C, T1,...,Tn</i>] &rarr; <i>T</i>.<br>
 * If this method is static, then we could write the operation as<br>
 * <i>C.mname</i>: [<i>T1,...,Tn</i>] &rarr; <i>T</i><br>
 * (a class instance not being needed as an input).
 *
 * <p>The execution of a {@code MethodCall} executes the enclosed {@link Method} given values for
 * the inputs.
 */
public final class MethodCall extends CallableOperation {

  /** The method that is called by this MethodCall. */
  private final Method method;

  /** True if the method is static. */
  private final boolean isStatic;

  /**
   * Creates an object corresponding to a call to the given method.
   *
   * @param method the method to be called
   */
  public MethodCall(Method method) {
    super();
    if (method == null) {
      throw new IllegalArgumentException("method should not be null.");
    }

    this.method = method;
    this.method.setAccessible(true);
    this.isStatic = Modifier.isStatic(method.getModifiers() & Modifier.methodModifiers());
  }

  /**
   * Returns what this calls.
   *
   * @return what this calls
   */
  public Method getMethod() {
    return this.method;
  }

  /**
   * {@inheritDoc}
   *
   * @return true always, since this is a method call
   */
  @Override
  public boolean isMessage() {
    return true;
  }

  /**
   * {@inheritDoc}
   *
   * @return true always, since this is a method call
   */
  @Override
  public boolean isMethodCall() {
    return true;
  }

  @Override
  public Method getReflectionObject() {
    return method;
  }

  @Override
  public String getName() {
    return method.getName();
  }

  /**
   * Returns a string representation of the method, but not of a method call.
   *
   * @return string representation of the method
   */
  @Override
  public String toString() {
    return method.toString();
  }

  /**
   * Adds code for calling this to the given {@link StringBuilder}.
   *
   * @param inputVars the list of actual arguments to for the call
   * @param sb the StringBuilder to which the output is appended
   * @see TypedClassOperation#appendCode(List, StringBuilder)
   */
  @Override
  public void appendCode(
      Type declaringType,
      TypeTuple inputTypes,
      Type outputType,
      List<Variable> inputVars,
      StringBuilder sb) {
    appendCode(declaringType, Collections.emptyList(), inputTypes, outputType, inputVars, sb);
  }

  /**
   * {@inheritDoc}
   *
   * <p>If the method is generic and overloaded, writes type arguments or casts where the compiler
   * would otherwise choose another overload; see {@link OverloadDisambiguator}.
   */
  @Override
  public void appendCode(
      Type declaringType,
      List<ReferenceType> typeArguments,
      TypeTuple inputTypes,
      Type outputType,
      List<Variable> inputVars,
      StringBuilder sb) {

    int startIndex = (isStatic() ? 0 : 1);
    Type receiverType =
        isStatic() || inputTypes.get(0).isPrimitive() ? declaringType : inputVars.get(0).getType();
    OverloadDisambiguator disambiguator =
        OverloadDisambiguator.create(method, receiverType, inputTypes, startIndex, typeArguments);
    sb.append(disambiguator.getResultCastCode(method, outputType));

    // The name of the method.
    String methodName = getMethod().getName();

    if (isStatic()) {
      // In the generated Java code, the "receiver" (before the method name) for a static method
      // call is the class name.
      sb.append(declaringType.getCanonicalName().replace('$', '.'));
    } else {
      // In the generated Java code, the receiver is an expression.
      String receiverVar = isStatic() ? null : inputVars.get(0).getName();
      Type receiverFormalType = inputTypes.get(0);
      if (receiverFormalType.isPrimitive()) {
        sb.append("((")
            .append(receiverFormalType.getFqName())
            .append(')')
            .append(receiverVar)
            .append(')');
      } else {
        sb.append(receiverVar);
      }
    }

    sb.append('.');
    sb.append(disambiguator.getTypeArgumentCode());
    sb.append(methodName);

    StringJoiner arguments = new StringJoiner(", ", "(", ")");
    for (int i = startIndex; i < inputVars.size(); i++) {
      // CASTING.
      String cast =
          disambiguator.getArgumentCastCode(
              i - startIndex, inputTypes.get(i), inputVars.get(i).getType());
      if (!cast.isEmpty()) {
        cast += " ";
      }
      String param = getArgumentString(inputVars.get(i));
      arguments.add(cast + param);
    }
    sb.append(arguments.toString());
  }

  @Override
  public boolean equals(@Nullable Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof MethodCall)) {
      return false;
    }
    MethodCall other = (MethodCall) o;
    return this.method.equals(other.method);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(method);
  }

  @Override
  public ExecutionOutcome execute(Object[] input) {

    Log.logPrintf("MethodCall.execute: this = %s%n", this);

    Object receiver = null;
    int paramsStartIndex = 0;
    if (!isStatic()) {
      receiver = input[0];
      paramsStartIndex = 1;
    }

    Object[] params = Arrays.copyOfRange(input, paramsStartIndex, input.length);
    if (Log.isLoggingOn()) {
      for (int i = 0; i < params.length; i++) {
        Log.logPrintf("  Param %d = %s%n", i, Util.toStringAndClassSafely(params[i]));
      }
    }

    MethodReflectionCode code = new MethodReflectionCode(this.method, receiver, params);

    return ReflectionExecutor.executeReflectionCode(code);
  }

  @Override
  public boolean isStatic() {
    return isStatic;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Returns a string representation of the signature.
   *
   * <p>Examples: java.util.ArrayList.get(int) java.util.ArrayList.add(int,java.lang.Object)
   *
   * @return the signature of this
   * @see #parse(String)
   */
  @Override
  public String toParsableString(Type declaringType, TypeTuple inputTypes, Type outputType) {
    StringBuilder sb = new StringBuilder();
    sb.append(method.getDeclaringClass().getName());
    sb.append('.');
    sb.append(method.getName());
    sb.append('(');
    Class<?>[] params = method.getParameterTypes();
    TypeArguments.appendTypeArgumentString(sb, params);
    sb.append(')');
    return sb.toString();
  }

  /**
   * Parses a method signature (<em>not</em> a representation of a call; there are no arguments, for
   * example) and returns a {@link MethodCall} object. Should satisfy {@code
   * parse(op.toParsableString()).equals(op)} for Operation op.
   *
   * @param signature a string descriptor
   * @return the call operation for the given string descriptor
   * @throws OperationParseException if s does not match expected descriptor
   * @see OperationParser#parse(String)
   */
  @SuppressWarnings("signature") // parsing
  public static TypedClassOperation parse(String signature) throws OperationParseException {
    if (signature == null) {
      throw new IllegalArgumentException("signature may not be null");
    }

    int openParPos = signature.indexOf('(');
    int closeParPos = signature.indexOf(')');

    String prefix = signature.substring(0, openParPos);
    int lastDotPos = prefix.lastIndexOf('.');

    assert lastDotPos >= 0;
    String classname = prefix.substring(0, lastDotPos);
    String opname = prefix.substring(lastDotPos + 1);
    String arguments = signature.substring(openParPos + 1, closeParPos);

    Type classType;
    try {
      classType = Type.getTypeforFullyQualifiedName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      String msg =
          "Class " + classname + " is not on classpath while parsing \"" + signature + "\"";
      throw new OperationParseException(msg, e);
    }

    Class<?>[] typeArguments;
    try {
      typeArguments = TypeArguments.getTypeArgumentsForString(arguments);
    } catch (OperationParseException e) {
      throw new OperationParseException(e.getMessage() + " while parsing \"" + signature + "\"", e);
    }
    Class<?> runtimeClass = classType.getRuntimeClass();
    Method m;
    try {
      m = runtimeClass.getDeclaredMethod(opname, typeArguments);
    } catch (NoSuchMethodException e) {
      try {
        m = runtimeClass.getMethod(opname, typeArguments);
      } catch (NoSuchMethodException e2) {
        String msg =
            "Method "
                + opname
                + " with parameters "
                + Arrays.toString(typeArguments)
                + " does not exist in "
                + classType
                + ": "
                + e;
        OperationParseException ope = new OperationParseException(msg, e2);
        ope.addSuppressed(e);
        throw ope;
      }
    }

    try {
      return TypedClassOperation.forMethod(m);
    } catch (RandoopSpecificationError e) {
      throw new OperationParseException(
          "Bad specification derived from annotations on \"" + signature + "\": " + e.getMessage(),
          e);
    }
  }

  /**
   * {@inheritDoc}
   *
   * <p>Determines whether this satisfies the given predicate.
   *
   * @param reflectionPredicate the {@link ReflectionPredicate} to be checked
   * @return true if the method in this object satisfies the canUse(Method) of predicate
   */
  @Override
  public boolean satisfies(ReflectionPredicate reflectionPredicate) {
    return reflectionPredicate.test(method);
  }

  /**
   * Returns true if the method takes one argument of its own type. It might be a zero-argument
   * instance method, or a static method whose single parameter type matches the declaring class.
   *
   * @param m a Method
   * @return true if the method takes one argument
   */
  public static boolean isUnarySelfType(Method m) {
    return Modifier.isStatic(m.getModifiers())
        ? m.getParameterCount() == 1 && m.getParameters()[0].getType().equals(m.getDeclaringClass())
        : m.getParameterCount() == 0;
  }
}
