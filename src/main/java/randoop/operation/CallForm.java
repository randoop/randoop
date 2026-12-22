package randoop.operation;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.TypeVariable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import org.apache.bcel.classfile.ClassParser;
import org.apache.bcel.classfile.Constant;
import org.apache.bcel.classfile.ConstantNameAndType;
import org.apache.bcel.classfile.ConstantPool;
import org.apache.commons.lang3.ClassUtils;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.CollectionsPlume;
import randoop.compile.SequenceCompiler;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeTuple;

/**
 * The type arguments and casts with which source code calls a method or constructor, so that the
 * compiler chooses it rather than another overload.
 *
 * <p>For example, suppose that a class declares {@code <T> Box<T> not(T)} and {@code <T> Box<T>
 * not(Box<T>)}, and that an operation calls the first one, with {@code T} instantiated by {@code
 * Box<String>}. The source code {@code C.not(b)} calls the second one. These forms call the first:
 *
 * <ul>
 *   <li>{@code C.<Box<String>>not(b)}
 *   <li>{@code (Box<Box<String>>) (Object) C.not((Object) b)}
 * </ul>
 *
 * <p>{@link #choose} compiles each form that might work, and returns the first one for which the
 * compiler chooses the right overload.
 */
final class CallForm {

  /** The form that has no type arguments and no casts. */
  static final CallForm PLAIN = new CallForm("", "", Collections.emptyList(), false);

  /**
   * The result of {@link #choose} for each call that has a competing overload. The key contains
   * everything that determines the result. The value is empty if no form of the call works.
   */
  private static final Map<List<Object>, Optional<CallForm>> chosenForms = new HashMap<>();

  /** Compiles each candidate form. */
  @SuppressWarnings("resourceleak:required.method.not.called") // used until Randoop exits
  private static final SequenceCompiler compiler =
      new SequenceCompiler(
          Arrays.asList(
              "-Xmaxerrs", "1", "-implicit:none", "-proc:none", "-g:none", "-Xlint:none"));

  /** A cast of the result, such as {@code "(Box<Integer>) (Object) "}, or the empty string. */
  final String resultCast;

  /** Explicit type arguments, such as {@code "<Integer>"}, or the empty string. */
  final String typeArguments;

  /**
   * For each input, including a receiver, a cast such as {@code "(Object) "} or the empty string.
   * The list is empty if no input has a cast.
   */
  private final List<String> inputCasts;

  /** True if a constructor call names the raw class, as in {@code new Box(x)}. */
  final boolean isRaw;

  /**
   * Creates a CallForm.
   *
   * @param resultCast a cast of the result, or the empty string
   * @param typeArguments the explicit type arguments, or the empty string
   * @param inputCasts a cast or the empty string for each input; an empty list if there are none
   * @param isRaw true if a constructor call names the raw class
   */
  private CallForm(
      String resultCast, String typeArguments, List<String> inputCasts, boolean isRaw) {
    this.resultCast = resultCast;
    this.typeArguments = typeArguments;
    this.inputCasts = inputCasts;
    this.isRaw = isRaw;
  }

  /**
   * Returns the cast for an input.
   *
   * @param index the index of an input of the operation; the index of a receiver is 0
   * @return a cast such as {@code "(Object) "}, or the empty string if the input needs no cast
   */
  String getInputCast(int index) {
    return inputCasts.isEmpty() ? "" : inputCasts.get(index);
  }

  /**
   * Returns the form of a call for which the compiler chooses the method or constructor that {@code
   * operation} calls.
   *
   * @param operation an operation
   * @param receiverType the type of the receiver expression of an instance method call; otherwise,
   *     the declaring type of {@code operation}
   * @return the form of the call; null if no form works
   */
  static @Nullable CallForm choose(TypedClassOperation operation, Type receiverType) {
    if (!(operation.getOperation().getReflectionObject() instanceof Executable)) {
      return PLAIN;
    }
    Executable callee = (Executable) operation.getOperation().getReflectionObject();
    TypeTuple inputTypes = operation.getInputTypes();
    if (!isOverloaded(callee, receiverType.getRuntimeClass(), inputTypes)) {
      return PLAIN;
    }
    for (Type inputType : inputTypes) {
      if (inputType.isGeneric(/* ignoreWildcards= */ true) || inputType.hasCaptureVariable()) {
        // The operation is not instantiated, so its code is only for people to read.
        return PLAIN;
      }
    }

    List<Object> key =
        Arrays.asList(
            callee,
            receiverType,
            operation.getDeclaringType(),
            inputTypes,
            operation.getOutputType(),
            operation.getMethodTypeArguments(),
            String.valueOf(GenInputsAbstract.junit_package_name));
    Optional<CallForm> result = chosenForms.get(key);
    if (result == null) {
      result =
          getCandidates(callee, operation, receiverType).stream()
              .filter(form -> callsOperation(form, callee, operation, receiverType))
              .findFirst();
      chosenForms.put(key, result);
    }
    return result.orElse(null);
  }

  /**
   * Returns true if the compiler might not choose {@code callee}, given arguments of the types that
   * {@code callee} declares. That requires another overload that accepts the arguments, and a
   * parameter whose type mentions a type variable or type argument: otherwise, {@code callee} is
   * the most specific overload.
   *
   * @param callee a method or constructor
   * @param receiverClass the class whose members the compiler searches
   * @param inputTypes the types of the inputs, including a receiver
   * @return true if the compiler might not choose {@code callee}
   */
  private static boolean isOverloaded(
      Executable callee, Class<?> receiverClass, TypeTuple inputTypes) {
    if (callee.getParameterCount() == 0) {
      return false;
    }
    Class<?>[] argumentClasses = getArgumentClasses(callee, inputTypes);
    try {
      if (callee instanceof Constructor) {
        return competes(
            callee.getDeclaringClass().getDeclaredConstructors(), callee, argumentClasses);
      }
      for (Class<?> c : ClassUtils.hierarchy(receiverClass, ClassUtils.Interfaces.INCLUDE)) {
        if (competes(c.getDeclaredMethods(), callee, argumentClasses)) {
          return true;
        }
      }
      return false;
    } catch (LinkageError | TypeNotPresentException e) {
      // A class that an overload mentions is absent, so the overloads are unknown. Use the plain
      // form.
      return false;
    }
  }

  /**
   * Returns the erased types of the inputs that are arguments.
   *
   * @param callee a method or constructor
   * @param inputTypes the types of the inputs, including a receiver
   * @return the erased types of the arguments
   */
  private static Class<?>[] getArgumentClasses(Executable callee, TypeTuple inputTypes) {
    Class<?>[] result = new Class<?>[callee.getParameterCount()];
    int offset = inputTypes.size() - result.length;
    Arrays.setAll(result, i -> inputTypes.get(offset + i).getRuntimeClass());
    return result;
  }

  /**
   * Returns true if the compiler might choose some member of {@code others} rather than {@code
   * callee}.
   *
   * @param others methods or constructors
   * @param callee a method or constructor
   * @param argumentClasses the erased types of the arguments
   * @return true if the compiler might choose some member of {@code others}
   */
  private static boolean competes(
      Executable[] others, Executable callee, Class<?>[] argumentClasses) {
    for (Executable other : others) {
      if (!other.getName().equals(callee.getName())
          || other.getParameterCount() != argumentClasses.length
          || other.isSynthetic()
          || Modifier.isPrivate(other.getModifiers())) {
        continue;
      }
      Class<?>[] formals = other.getParameterTypes();
      boolean mightCompete =
          !Arrays.equals(formals, callee.getParameterTypes())
              && !(Arrays.equals(formals, other.getGenericParameterTypes())
                  && Arrays.equals(callee.getParameterTypes(), callee.getGenericParameterTypes()));
      for (int i = 0; mightCompete && i < formals.length; i++) {
        // The compiler considers boxing only if no overload is applicable without it.
        mightCompete =
            formals[i].isPrimitive() == argumentClasses[i].isPrimitive()
                && ClassUtils.isAssignable(argumentClasses[i], formals[i], false);
      }
      if (mightCompete) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the forms of a call that might work, from the simplest to the most complex.
   *
   * @param callee the method or constructor that {@code operation} calls
   * @param operation an operation
   * @param receiverType the type of the receiver expression, if any
   * @return the forms that might work
   */
  private static List<CallForm> getCandidates(
      Executable callee, TypedClassOperation operation, Type receiverType) {
    TypeTuple inputTypes = operation.getInputTypes();
    int count = callee.getParameterCount();
    boolean hasReceiver = inputTypes.size() > count;
    List<ReferenceType> typeArguments = operation.getMethodTypeArguments();
    Type outputType = operation.getOutputType();
    String resultCast = outputType.isVoid() ? "" : "(" + outputType.getFqName() + ") (Object) ";
    java.lang.reflect.Type[] formals = callee.getGenericParameterTypes();
    // The generic parameter types can omit the outer instance of an inner class.
    int offset = inputTypes.size() - formals.length;

    List<String> formalCasts = new ArrayList<>();
    String typeArgumentCode = "";
    if (!typeArguments.isEmpty()) {
      StringJoiner sj = new StringJoiner(", ", "<", ">");
      for (ReferenceType typeArgument : typeArguments) {
        sj.add(String.valueOf(typeArgument.getFqName()));
      }
      typeArgumentCode = sj.toString();
      Substitution substitution =
          new Substitution(
              CollectionsPlume.mapList(
                  randoop.types.TypeVariable::forType, callee.getTypeParameters()),
              typeArguments);
      for (java.lang.reflect.Type formal : formals) {
        formalCasts.add("(" + Type.forType(formal).substitute(substitution).getFqName() + ") ");
      }
    }

    List<CallForm> result = new ArrayList<>();
    List<String> receiverCasts = new ArrayList<>();
    receiverCasts.add("");
    if (hasReceiver && !receiverType.equals(inputTypes.get(0))) {
      receiverCasts.add("(" + inputTypes.get(0).getFqName() + ") ");
    }
    for (String receiverCast : receiverCasts) {
      List<String> none = Collections.nCopies(formals.length, "");
      result.add(new CallForm("", "", withPrefix(offset, receiverCast, none), false));
      if (!typeArguments.isEmpty()) {
        result.add(
            new CallForm("", typeArgumentCode, withPrefix(offset, receiverCast, none), false));
        result.add(
            new CallForm(
                "", typeArgumentCode, withPrefix(offset, receiverCast, formalCasts), false));
      }
      for (List<String> casts : getGeneralCasts(callee, formals, false)) {
        result.add(new CallForm(resultCast, "", withPrefix(offset, receiverCast, casts), false));
      }
    }
    Class<?> declaringClass = callee.getDeclaringClass();
    if (declaringClass.getTypeParameters().length > 0
        && !Modifier.isStatic(callee.getModifiers())) {
      String rawCast = hasReceiver ? "(" + declaringClass.getCanonicalName() + ") " : "";
      for (List<String> casts : getGeneralCasts(callee, formals, true)) {
        result.add(new CallForm(resultCast, "", withPrefix(offset, rawCast, casts), true));
      }
    }
    return result;
  }

  /**
   * Returns {@code casts}, preceded by {@code count} copies of {@code prefix}.
   *
   * @param count 1 if there is a receiver or outer instance, and 0 otherwise
   * @param prefix a cast or the empty string
   * @param casts a list of casts
   * @return a list that contains {@code prefix} and {@code casts}
   */
  private static List<String> withPrefix(int count, String prefix, List<String> casts) {
    List<String> result = new ArrayList<>(Collections.nCopies(count, prefix));
    result.addAll(casts);
    return result;
  }

  /**
   * Returns ways to cast each argument to a type that is as general as {@code callee} permits. A
   * cast mentions no type argument except {@code ?}, so it can express a call whose type arguments
   * source code cannot name.
   *
   * <p>A type is raw or has wildcards. Wildcards make more overloads inapplicable, but a call can
   * have so many that {@code callee} is inapplicable. For example, {@code <T> f(Box<T>, Box<T>)}
   * does not accept two arguments of type {@code Box<?>}, but it accepts a {@code Box<?>} and a raw
   * {@code Box}, by an unchecked conversion.
   *
   * @param callee a method or constructor
   * @param formals the generic parameter types of {@code callee}
   * @param isRaw true if the receiver or the constructed class is raw
   * @return lists of casts, each of which has one element for each of {@code formals}
   */
  private static Collection<List<String>> getGeneralCasts(
      Executable callee, java.lang.reflect.Type[] formals, boolean isRaw) {
    List<String> raw = new ArrayList<>();
    List<String> wild = new ArrayList<>();
    Class<?>[] erasures = callee.getParameterTypes();
    for (int i = 0; i < formals.length; i++) {
      Class<?> erasure = erasures[erasures.length - formals.length + i];
      String rawCast = getRawCast(callee, formals[i], erasure, isRaw);
      raw.add(rawCast);
      // The raw cast is not the erasure if the argument needs an intersection type or no cast.
      boolean canHaveWildcards =
          formals[i] instanceof Class || rawCast.equals("(" + erasure.getCanonicalName() + ") ");
      wild.add(
          canHaveWildcards && erasure.getTypeParameters().length > 0
              ? "("
                  + erasure.getCanonicalName()
                  + "<"
                  + String.join(", ", Collections.nCopies(erasure.getTypeParameters().length, "?"))
                  + ">) "
              : rawCast);
    }
    Collection<List<String>> result = new LinkedHashSet<>();
    result.add(wild);
    for (int i = 0; i < formals.length; i++) {
      List<String> oneWild = new ArrayList<>(raw);
      oneWild.set(i, wild.get(i));
      result.add(oneWild);
    }
    result.add(raw);
    return result;
  }

  /**
   * Returns a cast to the erasure of a parameter type, or to an intersection type if the parameter
   * type is a type variable with multiple bounds.
   *
   * @param callee a method or constructor
   * @param formal the type of a parameter of {@code callee}
   * @param erasure the erasure of {@code formal}
   * @param isRaw true if the receiver or the constructed class is raw
   * @return a cast, or the empty string if the argument needs none
   */
  private static String getRawCast(
      Executable callee, java.lang.reflect.Type formal, Class<?> erasure, boolean isRaw) {
    String suffix = "";
    while (formal instanceof GenericArrayType) {
      formal = ((GenericArrayType) formal).getGenericComponentType();
      suffix += "[]";
    }
    if (formal instanceof Class) {
      return "";
    }
    if (formal instanceof TypeVariable) {
      TypeVariable<?> variable = (TypeVariable<?>) formal;
      if (!isRaw && !variable.getGenericDeclaration().equals(callee)) {
        // The receiver type instantiates the type parameter of the class.
        return "";
      }
      if (!isRaw && variable.getBounds().length > 1) {
        StringJoiner names = new StringJoiner(" & ");
        for (java.lang.reflect.Type bound : variable.getBounds()) {
          if (!bound.equals(Object.class)) {
            names.add(Type.forType(bound).getRuntimeClass().getCanonicalName());
          }
        }
        return "(" + names + suffix + ") ";
      }
    }
    return "(" + erasure.getCanonicalName() + ") ";
  }

  /**
   * Returns true if a call that has the given form compiles, its result has the output type of
   * {@code operation}, and the compiler chooses {@code callee}.
   *
   * @param form a form of the call
   * @param callee the method or constructor that {@code operation} calls
   * @param operation an operation
   * @param receiverType the type of the receiver expression, if any
   * @return true if the call compiles to a call of {@code callee}
   */
  private static boolean callsOperation(
      CallForm form, Executable callee, TypedClassOperation operation, Type receiverType) {
    TypeTuple inputTypes = operation.getInputTypes();
    boolean hasReceiver = operation.isMethodCall() && !operation.isStatic();
    Sequence inputs = new Sequence();
    List<Variable> inputVars = new ArrayList<>();
    for (int i = 0; i < inputTypes.size(); i++) {
      Type type = i == 0 && hasReceiver ? receiverType : inputTypes.get(i);
      inputs = inputs.extend(TypedOperation.createNullOrZeroInitializationForType(type));
    }
    for (int i = 0; i < inputTypes.size(); i++) {
      inputVars.add(inputs.getVariable(i));
    }

    String packageName = GenInputsAbstract.junit_package_name;
    String className = "RandoopCallForm";
    StringBuilder source = new StringBuilder();
    if (packageName != null && !packageName.isEmpty()) {
      source.append("package ").append(packageName).append("; ");
    }
    source.append("class ").append(className).append(" { void test() throws Throwable { ");
    source.append(inputs.toCodeString());
    if (!operation.getOutputType().isVoid()) {
      source.append(operation.getOutputType().getFqName()).append(" result = ");
    }
    operation
        .getOperation()
        .appendCode(
            operation.getDeclaringType(),
            inputTypes,
            operation.getOutputType(),
            inputVars,
            form,
            source);
    source.append("; } }");

    byte[] classFile = compiler.compileToByteCode(className, source.toString());
    if (classFile == null) {
      return false;
    }
    String name = callee instanceof Constructor ? "<init>" : callee.getName();
    String parameters = getParameterDescriptor(callee.getParameterTypes());
    ConstantPool constantPool;
    try {
      constantPool =
          new ClassParser(new ByteArrayInputStream(classFile), className).parse().getConstantPool();
    } catch (IOException e) {
      throw new RandoopBug(e);
    }
    Set<String> descriptors = new HashSet<>();
    descriptors.add(parameters);
    if (hasReceiver) {
      for (Method overrider : getOverriders((Method) callee, inputTypes, receiverType)) {
        descriptors.add(getParameterDescriptor(overrider.getParameterTypes()));
      }
    }
    // The class contains no other call to a method of the same name.
    for (Constant constant : constantPool.getConstantPool()) {
      if (constant instanceof ConstantNameAndType) {
        ConstantNameAndType nameAndType = (ConstantNameAndType) constant;
        if (nameAndType.getName(constantPool).equals(name)
            && descriptors.contains(
                nameAndType.getSignature(constantPool).replaceFirst("[^)]*$", ""))) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Returns the methods that override {@code callee} in the class of the receiver expression or in
   * its supertypes. The compiler might choose an overrider, and the erased parameter types of an
   * overrider can differ from those of {@code callee}. For example, {@code
   * Integer.compareTo(Integer)} overrides {@code Comparable.compareTo(T)}.
   *
   * @param callee an instance method
   * @param inputTypes the types of the inputs, including a receiver
   * @param receiverType the type of the receiver expression
   * @return the methods that override {@code callee}
   */
  private static List<Method> getOverriders(
      Method callee, TypeTuple inputTypes, Type receiverType) {
    List<Method> result = new ArrayList<>();
    Class<?> declaringClass = callee.getDeclaringClass();
    try {
      for (Class<?> c :
          ClassUtils.hierarchy(receiverType.getRuntimeClass(), ClassUtils.Interfaces.INCLUDE)) {
        if (c.equals(declaringClass) || !declaringClass.isAssignableFrom(c)) {
          continue;
        }
        Substitution substitution =
            ((ClassOrInterfaceType) receiverType)
                .getInstantiatingSubstitution(ClassOrInterfaceType.forClass(c));
        for (Method method : c.getDeclaredMethods()) {
          if (method.getName().equals(callee.getName())
              && !method.isSynthetic()
              && overrides(
                  method,
                  callee,
                  inputTypes,
                  substitution == null ? Substitution.EMPTY : substitution)) {
            result.add(method);
          }
        }
      }
    } catch (LinkageError | TypeNotPresentException e) {
      // A class that a method mentions is absent. Use the overriders found so far.
    }
    return result;
  }

  /**
   * Returns true if a method in a subclass overrides {@code callee}. If so, the type of each of its
   * parameters is the one that {@code callee} has in the subclass.
   *
   * @param method a method that has the same name as {@code callee}
   * @param callee an instance method
   * @param inputTypes the types of the inputs of {@code callee}, including a receiver
   * @param substitution instantiates the type parameters of the class of {@code method}
   * @return true if {@code method} overrides {@code callee}
   */
  private static boolean overrides(
      Method method, Method callee, TypeTuple inputTypes, Substitution substitution) {
    if (method.getParameterCount() != callee.getParameterCount()
        || method.getTypeParameters().length != callee.getTypeParameters().length) {
      return false;
    }
    Class<?>[] erasures = method.getParameterTypes();
    java.lang.reflect.Type[] formals = method.getGenericParameterTypes();
    for (int i = 0; i < erasures.length; i++) {
      if (!erasures[i].equals(callee.getParameterTypes()[i])
          && !Type.forType(formals[i]).substitute(substitution).equals(inputTypes.get(i + 1))) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns the part of a method descriptor that describes the parameters.
   *
   * @param parameterTypes the erased types of the parameters
   * @return the descriptor, such as {@code "(Ljava/lang/Object;I)"}
   */
  private static String getParameterDescriptor(Class<?>[] parameterTypes) {
    String descriptor =
        MethodType.methodType(void.class, parameterTypes).toMethodDescriptorString();
    return descriptor.substring(0, descriptor.indexOf(')') + 1);
  }
}
