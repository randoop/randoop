package randoop.operation;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodType;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Modifier;
import java.lang.reflect.TypeVariable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;
import org.apache.bcel.Const;
import org.apache.bcel.classfile.ClassFormatException;
import org.apache.bcel.classfile.ClassParser;
import org.apache.bcel.classfile.Code;
import org.apache.bcel.classfile.Constant;
import org.apache.bcel.classfile.ConstantNameAndType;
import org.apache.bcel.classfile.ConstantPool;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.Instruction;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.InvokeInstruction;
import org.apache.commons.lang3.ClassUtils;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.CollectionsPlume;
import randoop.compile.SequenceCompiler;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.reflection.DefaultReflectionPredicate;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;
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
   * @param receiverType the type of the receiver expression of an instance method call, or of the
   *     outer instance expression of an inner class constructor call; otherwise, the declaring type
   *     of {@code operation}
   * @return the form of the call; null if no form works
   */
  static @Nullable CallForm choose(TypedClassOperation operation, Type receiverType) {
    AccessibleObject reflectionObject = operation.getOperation().getReflectionObject();
    if (!(reflectionObject instanceof Executable)) {
      return PLAIN;
    }
    Executable callee =
        reflectionObject instanceof java.lang.reflect.Method
            ? getSourceDeclaration((java.lang.reflect.Method) reflectionObject)
            : (Executable) reflectionObject;
    TypeTuple inputTypes = operation.getInputTypes();
    for (Type inputType : inputTypes) {
      if (inputType.isGeneric(/* ignoreWildcards= */ true) || inputType.hasCaptureVariable()) {
        // The operation is not instantiated, so its code is only for people to read.
        return PLAIN;
      }
    }
    if (!isOverloaded(callee, receiverType.getRuntimeClass(), inputTypes)) {
      return PLAIN;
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
   * Returns the declaration that the compiler uses for a call to {@code callee}. For a visibility
   * bridge, that is the method that the bridge exposes: the compiler ignores the bridge, whose
   * signature is erased. The two methods have the same erased parameter types.
   *
   * <p>Returns the bridge itself if {@link TypedOperation#forMethod} uses the erased types of the
   * bridge, because the exposed method has no usable generic signature.
   *
   * @param callee a method
   * @return the method that {@code callee} exposes if it is a visibility bridge, or else {@code
   *     callee}
   */
  static java.lang.reflect.Method getSourceDeclaration(java.lang.reflect.Method callee) {
    java.lang.reflect.Method exposedMethod = DefaultReflectionPredicate.getExposedMethod(callee);
    if (exposedMethod == null
        || DefaultReflectionPredicate.getMemberTypes(exposedMethod, callee.getDeclaringClass())
            == null) {
      return callee;
    }
    return exposedMethod;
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
            Arrays.asList(callee.getDeclaringClass().getDeclaredConstructors()),
            callee,
            argumentClasses);
      }
      for (Class<?> c : ClassUtils.hierarchy(receiverClass, ClassUtils.Interfaces.INCLUDE)) {
        if (competes(DefaultReflectionPredicate.getDeclaredMethods(c), callee, argumentClasses)) {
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
      List<? extends Executable> others, Executable callee, Class<?>[] argumentClasses) {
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
    String resultCast =
        outputType.isVoid() ? "" : "(" + outputType.getFqName() + ") (java.lang.Object) ";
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

    Class<?>[] argumentClasses = getArgumentClasses(callee, inputTypes);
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
      for (List<String> casts : getGeneralCasts(callee, formals, argumentClasses, false)) {
        result.add(new CallForm(resultCast, "", withPrefix(offset, receiverCast, casts), false));
      }
    }
    // The declaring type of the operation can be an accessible subclass of the callee's class.
    for (Class<?> declaringClass :
        new LinkedHashSet<>(
            Arrays.asList(
                callee.getDeclaringClass(), operation.getDeclaringType().getRuntimeClass()))) {
      if (declaringClass.getTypeParameters().length > 0
          && !Modifier.isStatic(callee.getModifiers())) {
        String rawCast = hasReceiver ? "(" + declaringClass.getCanonicalName() + ") " : "";
        for (List<String> casts : getGeneralCasts(callee, formals, argumentClasses, true)) {
          result.add(new CallForm(resultCast, "", withPrefix(offset, rawCast, casts), true));
        }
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
   * @param argumentClasses the erased types of the arguments
   * @param isRaw true if the receiver or the constructed class is raw
   * @return lists of casts, each of which has one element for each of {@code formals}
   */
  private static Collection<List<String>> getGeneralCasts(
      Executable callee,
      java.lang.reflect.Type[] formals,
      Class<?>[] argumentClasses,
      boolean isRaw) {
    List<String> raw = new ArrayList<>();
    List<String> wild = new ArrayList<>();
    Class<?>[] erasures = callee.getParameterTypes();
    for (int i = 0; i < formals.length; i++) {
      int index = erasures.length - formals.length + i;
      Class<?> erasure = erasures[index];
      String rawCast = getRawCast(callee, formals[i], erasure, isRaw);
      raw.add(rawCast);
      // If the parameter type is a type parameter of the class, its type argument can be a raw
      // type.
      Class<?> wildClass = rawCast.isEmpty() ? argumentClasses[index] : erasure;
      // The raw cast is not the erasure if the argument needs an intersection type.
      boolean canHaveWildcards =
          rawCast.isEmpty() || rawCast.equals("(" + erasure.getCanonicalName() + ") ");
      int typeParameterCount = wildClass.getTypeParameters().length;
      wild.add(
          canHaveWildcards && typeParameterCount > 0
              ? "("
                  + wildClass.getCanonicalName()
                  + "<"
                  + String.join(", ", Collections.nCopies(typeParameterCount, "?"))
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
   * @param receiverType the type of the receiver or outer instance expression, if any
   * @return true if the call compiles to a call of {@code callee}
   */
  private static boolean callsOperation(
      CallForm form, Executable callee, TypedClassOperation operation, Type receiverType) {
    TypeTuple inputTypes = operation.getInputTypes();
    boolean hasReceiver = operation.isMethodCall() && !operation.isStatic();
    boolean hasOuterInstance =
        operation.isConstructorCall() && operation.getDeclaringType().getEnclosingType() != null;
    Sequence inputs = new Sequence();
    List<Variable> inputVars = new ArrayList<>();
    for (int i = 0; i < inputTypes.size(); i++) {
      // The code for a sequence does not declare a variable whose value is a literal, such as "".
      // Since a call always uses a variable for its receiver or outer instance, initialize that
      // variable to null.
      TypedOperation initialization =
          i == 0 && (hasReceiver || hasOuterInstance)
              ? TypedOperation.createNonreceiverInitialization(
                  new NonreceiverTerm(receiverType, null))
              : TypedOperation.createNullOrZeroInitializationForType(inputTypes.get(i));
      inputs = inputs.extend(initialization);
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
    source
        .append("class ")
        .append(className)
        .append(" { void test() throws java.lang.Throwable { ");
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
    String parameters =
        getParameters(
            MethodType.methodType(void.class, callee.getParameterTypes())
                .toMethodDescriptorString());
    ConstantPool constantPool;
    try {
      constantPool =
          new ClassParser(new ByteArrayInputStream(classFile), className).parse().getConstantPool();
    } catch (IOException e) {
      throw new RandoopBug(e);
    }
    // The class contains no other call to a method of the same name.
    for (Constant constant : constantPool.getConstantPool()) {
      if (constant instanceof ConstantNameAndType) {
        ConstantNameAndType nameAndType = (ConstantNameAndType) constant;
        if (nameAndType.getName(constantPool).equals(name)) {
          String chosen = getParameters(nameAndType.getSignature(constantPool));
          if (chosen.equals(parameters)
              || (hasReceiver
                  && isOverrider(receiverType.getRuntimeClass(), name, parameters, chosen))) {
            return true;
          }
        }
      }
    }
    return false;
  }

  /**
   * Returns true if the class of the receiver expression has a method that overrides the callee and
   * that has different erased parameter types. The compiler might choose such an overrider. For
   * example, {@code Integer.compareTo(Integer)} overrides {@code Comparable.compareTo(T)}.
   *
   * <p>For such an overrider, the compiler creates a bridge method that has the erased parameter
   * types of the callee and that calls the overrider. This method searches for the bridge method.
   *
   * <p>There is no bridge method if an abstract class or an interface inherits both methods, and
   * both are abstract (then neither method overrides the other), or if the overrider is in an
   * interface that was compiled for Java 7 or earlier. Then this method returns false, though the
   * compiler's choice is right. If the declaring type of the callee is accessible, a cast of the
   * receiver to that type expresses the call.
   *
   * @param receiverClass the class of the receiver expression
   * @param name the name of the callee
   * @param calleeParameters the parameter part of the callee's descriptor
   * @param overriderParameters the parameter part of the descriptor of a possible overrider
   * @return true if a bridge method shows that the method that has {@code overriderParameters}
   *     overrides the callee
   */
  private static boolean isOverrider(
      Class<?> receiverClass, String name, String calleeParameters, String overriderParameters) {
    for (Class<?> c : ClassUtils.hierarchy(receiverClass, ClassUtils.Interfaces.INCLUDE)) {
      String className = c.getName();
      String fileName = className.substring(className.lastIndexOf('.') + 1) + ".class";
      try (InputStream classFile = c.getResourceAsStream(fileName)) {
        if (classFile == null) {
          continue;
        }
        JavaClass javaClass = new ClassParser(classFile, fileName).parse();
        ConstantPoolGen constantPool = new ConstantPoolGen(javaClass.getConstantPool());
        for (Method method : javaClass.getMethods()) {
          if ((method.getAccessFlags() & Const.ACC_BRIDGE) == 0
              || !method.getName().equals(name)
              || !getParameters(method.getSignature()).equals(calleeParameters)) {
            continue;
          }
          Code code = method.getCode();
          if (code == null) {
            continue;
          }
          for (Instruction instruction : new InstructionList(code.getCode()).getInstructions()) {
            if (instruction instanceof InvokeInstruction
                && getParameters(((InvokeInstruction) instruction).getSignature(constantPool))
                    .equals(overriderParameters)) {
              return true;
            }
          }
        }
      } catch (IOException | ClassFormatException e) {
        // The class file is unreadable, so whether it has a bridge method is unknown.
      }
    }
    return false;
  }

  /**
   * Returns the part of a method descriptor that describes the parameters.
   *
   * @param descriptor a method descriptor, such as {@code "(Ljava/lang/Object;I)V"}
   * @return the parameter part, such as {@code "(Ljava/lang/Object;I)"}
   */
  private static String getParameters(String descriptor) {
    return descriptor.substring(0, descriptor.indexOf(')') + 1);
  }
}
