package randoop.condition;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.DotSeparatedIdentifiers;
import org.plumelib.util.MapsP;
import randoop.compile.PackageClassDefiner;
import randoop.compile.SequenceCompiler;
import randoop.condition.specification.Guard;
import randoop.condition.specification.Identifiers;
import randoop.condition.specification.OperationSpecification;
import randoop.condition.specification.Postcondition;
import randoop.condition.specification.Precondition;
import randoop.condition.specification.Property;
import randoop.condition.specification.ThrowsCondition;
import randoop.main.GenInputsAbstract;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.RawSignature;
import randoop.types.ClassOrInterfaceType;
import randoop.util.Log;
import randoop.util.Util;

/**
 * Method {@link #createExecutableSpecification} translates an {@link OperationSpecification} object
 * (which has preconditions, postconditions, and throws conditions) to its executable version,
 * {@link ExecutableSpecification}.
 */
public final class SpecificationTranslator {

  /** The base name of dummy variables used by {@link randoop.contract.ObjectContract}. */
  private static final String DUMMY_VARIABLE_BASE_NAME = "x";

  /** The {@link RawSignature} for a prestate (guard) expression method. */
  private final RawSignature prestateExpressionSignature;

  /**
   * The parameter part of a method declaration string, with parentheses, for a prestate (guard)
   * expression method.
   */
  private final String prestateExpressionDeclaration;

  /** The {@link RawSignature} for a poststate (property) expression method. */
  private final RawSignature poststateExpressionSignature;

  /**
   * The parameter declaration string, with parentheses, for a poststate (property) expression
   * method.
   */
  private final String poststateExpressionDeclarations;

  /** The map of expression identifiers to dummy variables. */
  private final Map<String, String> replacementMap;

  /** The {@link SequenceCompiler} for compiling expression methods. */
  private final SequenceCompiler compiler;

  /**
   * True if the specification is built into Randoop. If so, an expression has no effect if it does
   * not compile or if its evaluation throws an exception.
   */
  private final boolean isBuiltIn;

  /**
   * Creates a {@link SpecificationTranslator} object in the given package with the signature
   * strings and variable replacementMap.
   *
   * @param prestateExpressionSignature the {@link RawSignature} for a prestate expression method
   * @param prestateExpressionDeclaration the parameter declaration string, with parentheses, for a
   *     prestate expression method
   * @param poststateExpressionSignature the {@link RawSignature} for a poststate expression method
   * @param poststateExpressionDeclaration the parameter declaration string, with parentheses, for a
   *     poststate expression method
   * @param replacementMap the map of expression identifiers to dummy variables
   * @param compiler the {@link SequenceCompiler} for creating expression methods
   * @param isBuiltIn true if the specification is built into Randoop
   */
  private SpecificationTranslator(
      RawSignature prestateExpressionSignature,
      String prestateExpressionDeclaration,
      RawSignature poststateExpressionSignature,
      String poststateExpressionDeclaration,
      Map<String, String> replacementMap,
      SequenceCompiler compiler,
      boolean isBuiltIn) {
    this.prestateExpressionSignature = prestateExpressionSignature;
    this.prestateExpressionDeclaration = prestateExpressionDeclaration;
    this.poststateExpressionSignature = poststateExpressionSignature;
    this.poststateExpressionDeclarations = poststateExpressionDeclaration;
    this.replacementMap = replacementMap;
    this.compiler = compiler;
    this.isBuiltIn = isBuiltIn;
  }

  /**
   * Creates a {@link SpecificationTranslator} object to translate the {@link
   * OperationSpecification} of {@code executable}.
   *
   * @param executable the {@code java.lang.reflect.AccessibleObject} for the operation with {@link
   *     OperationSpecification} to translate
   * @param specification the specification to be translated
   * @param compiler the sequence compiler to use to create expression methods
   * @return the translator object to convert the specifications for {@code executable}
   */
  /*package*/ static SpecificationTranslator createTranslator(
      Executable executable, OperationSpecification specification, SequenceCompiler compiler) {
    Class<?> declaringClass = executable.getDeclaringClass();
    // TODO: A constructor for an inner class has a receiver (which is not the declaring class).
    Class<?> receiverType = executable instanceof Method ? declaringClass : null;
    return createTranslator(
        renamedPackage(declaringClass.getPackage()),
        receiverType,
        receiverType,
        executable.getParameterTypes(),
        getResultType(executable),
        specification,
        compiler);
  }

  /**
   * Creates a {@link SpecificationTranslator} object to translate an {@link
   * OperationSpecification}, given the types of the variables in its expressions.
   *
   * <p>The parameter types of an expression method are the receiver type, followed by the parameter
   * types of the operation, followed (for a poststate expression) by the result type. These are all
   * needed, in case the expression refers to them.
   *
   * <p>Note: The declaring class of the expression method is actually determined by {@link
   * randoop.condition.ExecutableBooleanExpression#createMethod(RawSignature, String, String,
   * SequenceCompiler)}.
   *
   * @param packageName the package name for the expression classes, or null for the default package
   * @param guardReceiverType the type of the receiver in a prestate expression, or null if the
   *     operation is a constructor
   * @param propertyReceiverType the type of the receiver in a poststate expression; null if and
   *     only if {@code guardReceiverType} is null
   * @param parameterTypes the parameter types of the operation
   * @param resultType the type of the operation's result, or null if it is a void method
   * @param specification the specification to be translated
   * @param compiler the sequence compiler to use to create expression methods
   * @return the translator object to convert {@code specification}
   */
  private static SpecificationTranslator createTranslator(
      @Nullable @DotSeparatedIdentifiers String packageName,
      @Nullable Class<?> guardReceiverType,
      @Nullable Class<?> propertyReceiverType,
      Class<?>[] parameterTypes,
      @Nullable Class<?> resultType,
      OperationSpecification specification,
      SequenceCompiler compiler) {
    Identifiers identifiers = specification.getIdentifiers();

    // Get expression method signatures.
    RawSignature prestateExpressionSignature =
        getRawSignature(packageName, guardReceiverType, parameterTypes, null);
    RawSignature poststateExpressionSignature =
        getRawSignature(packageName, propertyReceiverType, parameterTypes, resultType);

    // parameterNames is side-effected, then used for the precondition, then side-effected and used
    // for the postcondition.
    List<String> parameterNames = new ArrayList<>(identifiers.getParameterNames().size() + 2);

    // Get expression method parameter declaration strings.
    if (guardReceiverType != null) {
      parameterNames.add(identifiers.getReceiverName());
    }
    parameterNames.addAll(identifiers.getParameterNames());
    String prestateExpressionDeclarations =
        prestateExpressionSignature.getDeclarationArguments(parameterNames);

    if (resultType != null) {
      parameterNames.add(identifiers.getReturnName());
    }
    String poststateExpressionDeclarations =
        poststateExpressionSignature.getDeclarationArguments(parameterNames);

    Map<String, String> replacementMap = createReplacementMap(parameterNames);
    return new SpecificationTranslator(
        prestateExpressionSignature,
        prestateExpressionDeclarations,
        poststateExpressionSignature,
        poststateExpressionDeclarations,
        replacementMap,
        compiler,
        specification.isBuiltIn());
  }

  /**
   * Returns the type of the value that a call to {@code executable} yields.
   *
   * @param executable a method or constructor
   * @return the return type of a method or the declaring class of a constructor, or null if {@code
   *     executable} is a void method
   */
  private static @Nullable Class<?> getResultType(Executable executable) {
    if (executable instanceof Method) {
      Class<?> returnType = ((Method) executable).getReturnType();
      return returnType == void.class ? null : returnType;
    }
    return executable.getDeclaringClass();
  }

  /**
   * Creates a {@link RawSignature} for an expression method.
   *
   * <p>Note that these signatures may be used more than once for different expression methods, and
   * so {@link randoop.condition.ExecutableBooleanExpression#createMethod(RawSignature, String,
   * String, SequenceCompiler)} replaces the classname to ensure a unique name.
   *
   * @param packageName the package name for the expression class, or null for the default package
   * @param receiverAType the declaring class of the method or constructor, included first in
   *     parameter types if non-null
   * @param parameterTypes the parameter types for the original method or constructor
   * @param returnType the return type for the method, or the declaring class for a constructor,
   *     included last in parameter types if non-null; null for a prestate expression or a void
   *     method
   * @return the constructed post-expression method signature
   */
  private static RawSignature getRawSignature(
      @Nullable @DotSeparatedIdentifiers String packageName,
      @Nullable Class<?> receiverAType,
      Class<?>[] parameterTypes,
      @Nullable Class<?> returnType) {
    final int shift = (receiverAType != null) ? 1 : 0;
    final int length = parameterTypes.length + shift + (returnType != null ? 1 : 0);
    Class<?>[] expressionParameterTypes = new Class<?>[length];
    if (receiverAType != null) {
      expressionParameterTypes[0] = receiverAType;
    }
    System.arraycopy(parameterTypes, 0, expressionParameterTypes, shift, parameterTypes.length);
    if (returnType != null) {
      expressionParameterTypes[expressionParameterTypes.length - 1] = returnType;
    }
    StringJoiner methodName = new StringJoiner("_");
    methodName.add("signature");
    if (receiverAType != null) {
      methodName.add(receiverAType.getSimpleName());
    }
    for (Class<?> parameterType : parameterTypes) {
      methodName.add(RawSignature.classToIdentifier(parameterType));
    }

    return new RawSignature(
        packageName,
        (receiverAType == null || receiverAType.getSimpleName().isEmpty())
            ? "ClassName"
            : receiverAType.getSimpleName(),
        methodName.toString(),
        expressionParameterTypes);
  }

  /**
   * Gets the name of the package. If the package name begins with {@code "java."} or {@code
   * "javax."}, prefixes it by {@code "randoop."}, since user classes cannot be added to a package
   * of the JDK.
   *
   * @param aPackage the package to get the name of, may be null
   * @return the name of the package, updated to start with "randoop." if the original begins with
   *     "java." or "javax."; null if {@code aPackage} is null
   */
  @SuppressWarnings("signature") // string concatenation
  private static @Nullable @DotSeparatedIdentifiers String renamedPackage(
      @Nullable Package aPackage) {
    String packageName = RawSignature.getPackageName(aPackage);
    if (packageName == null) {
      return null;
    }
    if (packageName.startsWith("java.") || packageName.startsWith("javax.")) {
      packageName = "randoop." + packageName;
    }
    return packageName;
  }

  /**
   * Creates the replacement map from the given parameter names to numbered dummy variable names as
   * used in {@link randoop.contract.ObjectContract}.
   *
   * @param parameterNames the parameter names of the expression methods
   * @return the map from the parameter names to dummy variables
   */
  private static Map<String, String> createReplacementMap(List<String> parameterNames) {
    Map<String, String> replacementMap = new HashMap<>(MapsP.mapCapacity(parameterNames));
    for (int i = 0; i < parameterNames.size(); i++) {
      replacementMap.put(parameterNames.get(i), DUMMY_VARIABLE_BASE_NAME + i);
    }
    return replacementMap;
  }

  /**
   * Create the {@link ExecutableSpecification} object for the given {@link OperationSpecification}
   * using this {@link SpecificationTranslator}.
   *
   * @param executable the {@code java.lang.reflect.AccessibleObject} for the operation to translate
   * @param specification the specification to translate
   * @param compiler the sequence compiler to use to create expression methods
   * @return the {@link ExecutableSpecification} for the given specification
   * @throws RandoopSpecificationError if an expression in the specification does not compile
   */
  public static ExecutableSpecification createExecutableSpecification(
      Executable executable, OperationSpecification specification, SequenceCompiler compiler)
      throws RandoopSpecificationError {
    return createTranslator(executable, specification, compiler)
        .toExecutableSpecification(specification);
  }

  /**
   * Create the {@link ExecutableSpecification} object for the specification of a method whose
   * declaring class is not public, for use when checking a call to a method that overrides it.
   *
   * <p>A guard appears only in an expression method, so its receiver type is {@code overridden}'s
   * class if an expression method can access that class. A property also appears in the generated
   * test. If the test cannot name {@code overridden}'s class, then the receiver type of a property
   * is {@code overrider}'s class if possible, so that evaluating the property yields the same value
   * as the assertion in the test. The property's meaning then differs from its meaning in {@code
   * overridden}'s class if {@code overrider}'s class hides a field that the property uses, or if
   * the receiver type affects overload resolution.
   *
   * <p>The result type is the one that {@code overridden} declares, if it is accessible.
   *
   * @param overrider a method that overrides or implements {@code overridden}, with the same erased
   *     parameter types
   * @param overridden the method that {@code specification} describes
   * @param specification the specification to translate
   * @param compiler the sequence compiler to use to create expression methods
   * @return the {@link ExecutableSpecification} for the given specification
   * @throws RandoopSpecificationError if an expression in the specification does not compile
   */
  /*package*/ static ExecutableSpecification createInheritedSpecification(
      Method overrider,
      Method overridden,
      OperationSpecification specification,
      SequenceCompiler compiler)
      throws RandoopSpecificationError {
    Class<?> overriderClass = overrider.getDeclaringClass();
    Class<?> overriddenClass = overridden.getDeclaringClass();
    // Prefer the package of `overridden`, because an expression might use the simple name of a
    // class in that package.
    String packageName = renamedPackage(overriddenClass.getPackage());
    Class<?> guardReceiverType = overriderClass;
    Class<?> propertyReceiverType = overriderClass;
    if (isNameableFrom(packageName, overriddenClass)
        && PackageClassDefiner.canDefine(overriddenClass)) {
      guardReceiverType = overriddenClass;
      // Source code in the package might be unable to name `overriderClass`, for example if that
      // class is in the unnamed package.
      if (isUsableInTest(packageName, overriddenClass)
          || !isNameableFrom(packageName, overriderClass)) {
        propertyReceiverType = overriddenClass;
      }
    } else if (!isPublicFrom(packageName, overriderClass)) {
      packageName = renamedPackage(overriderClass.getPackage());
    }
    Class<?> resultType = getResultType(overridden);
    if (resultType != null && !isUsableInTest(packageName, resultType)) {
      Class<?> overriderResultType = getResultType(overrider);
      if (overriderResultType != null && isNameableFrom(packageName, overriderResultType)) {
        resultType = overriderResultType;
      }
    }
    return createTranslator(
            packageName,
            guardReceiverType,
            propertyReceiverType,
            overridden.getParameterTypes(),
            resultType,
            specification,
            compiler)
        .toExecutableSpecification(specification);
  }

  /**
   * Returns true if a class is public and source code in the given package can name it.
   *
   * @param packageName the name of a package, or null for the default package
   * @param c a class
   * @return true if {@code c} is public and source code in the given package can name it
   */
  private static boolean isPublicFrom(@Nullable String packageName, Class<?> c) {
    return AccessibilityPredicate.isPublicFrom(packageName == null ? "" : packageName)
        .isAccessible(c);
  }

  /**
   * Returns true if source code in the given package can name a class, which might be non-public.
   *
   * @param packageName the name of a package, or null for the default package
   * @param c a class
   * @return true if source code in the given package can name {@code c}
   */
  private static boolean isNameableFrom(@Nullable String packageName, Class<?> c) {
    return new AccessibilityPredicate.PackageAccessibilityPredicate(
            packageName == null ? "" : packageName)
        .isAccessible(c);
  }

  /**
   * Returns true if source code in the given package can name a class, and the class is public or
   * the generated tests can name it.
   *
   * @param packageName the name of the package of an expression method, or null for the default
   *     package
   * @param c a class
   * @return true if {@code c} is suitable as the type of a variable in a property
   */
  private static boolean isUsableInTest(@Nullable String packageName, Class<?> c) {
    return isPublicFrom(packageName, c)
        || (isNameableFrom(packageName, c)
            && AccessibilityPredicate.forGeneratedTests().isAccessible(c));
  }

  /**
   * Translates the given specification, which is the one for which this translator was created.
   *
   * @param specification the specification to translate
   * @return the {@link ExecutableSpecification} for the given specification
   * @throws RandoopSpecificationError if an expression in the specification does not compile
   */
  private ExecutableSpecification toExecutableSpecification(OperationSpecification specification)
      throws RandoopSpecificationError {
    return new ExecutableSpecification(
        getGuardExpressions(specification.getPreconditions()),
        getReturnConditions(specification.getPostconditions()),
        getThrowsConditions(specification.getThrowsConditions()));
  }

  /**
   * Construct the list of {@link ExecutableBooleanExpression} objects, one for each {@link
   * Precondition}.
   *
   * @param preconditions the list of {@link Precondition} objects that will be converted to {@link
   *     ExecutableBooleanExpression}
   * @return the list of {@link ExecutableBooleanExpression} objects obtained by converting each
   *     {@link Precondition}
   * @throws RandoopSpecificationError if an expression does not compile
   */
  private List<ExecutableBooleanExpression> getGuardExpressions(List<Precondition> preconditions)
      throws RandoopSpecificationError {
    List<ExecutableBooleanExpression> guardExpressions = new ArrayList<>(preconditions.size());
    for (Precondition precondition : preconditions) {
      try {
        guardExpressions.add(create(precondition.getGuard(), true));
      } catch (RandoopSpecificationError e) {
        handleUncompilable("Warning: discarded uncompilable guard expression", e);
      }
    }
    return guardExpressions;
  }

  /**
   * Construct the list of {@link GuardPropertyPair} objects, one for each {@link Postcondition} in
   * {@code postconditions}.
   *
   * @param postconditions the list of {@link Postcondition} that will be converted to {@link
   *     GuardPropertyPair} objects
   * @return the list of {@link GuardPropertyPair} objects obtained by converting each {@link
   *     Postcondition}
   * @throws RandoopSpecificationError if an expression does not compile
   */
  private List<GuardPropertyPair> getReturnConditions(List<Postcondition> postconditions)
      throws RandoopSpecificationError {
    List<GuardPropertyPair> returnConditions = new ArrayList<>(postconditions.size());
    for (Postcondition postcondition : postconditions) {
      try {
        ExecutableBooleanExpression guard = create(postcondition.getGuard(), false);
        ExecutableBooleanExpression property = create(postcondition.getProperty());
        returnConditions.add(new GuardPropertyPair(guard, property));
      } catch (RandoopSpecificationError e) {
        handleUncompilable("Warning: discarding uncompilable poststate expression", e);
      }
    }
    return returnConditions;
  }

  /**
   * Construct the list of {@link GuardThrowsPair} objects, one for each {@link ThrowsCondition} in
   * {@code throwsConditions}.
   *
   * @param throwsConditions the list of {@link ThrowsCondition} that will be converted to {@link
   *     GuardPropertyPair} objects
   * @return the list of {@link GuardPropertyPair} objects obtained by converting each {@link
   *     ThrowsCondition}
   * @throws RandoopSpecificationError if an expression does not compile
   */
  private List<GuardThrowsPair> getThrowsConditions(List<ThrowsCondition> throwsConditions)
      throws RandoopSpecificationError {
    List<GuardThrowsPair> throwsPairs = new ArrayList<>(throwsConditions.size());
    for (ThrowsCondition throwsCondition : throwsConditions) {
      ClassOrInterfaceType exceptionType;
      try {
        exceptionType =
            (ClassOrInterfaceType)
                ClassOrInterfaceType.forName(throwsCondition.getExceptionTypeName());
      } catch (ClassNotFoundException | NoClassDefFoundError e) {
        String msg =
            "Error in specification "
                + throwsCondition
                + ". Cannot find exception type: "
                + e.getMessage();
        Log.logPrintf("%s%n", msg);
        if (isBuiltIn || GenInputsAbstract.ignore_condition_compilation_error) {
          continue;
        } else {
          throw new RandoopSpecificationError(msg, e);
        }
      }
      try {
        ExecutableBooleanExpression guard = create(throwsCondition.getGuard(), false);
        ThrowsClause throwsClause =
            new ThrowsClause(exceptionType, throwsCondition.getDescription());
        throwsPairs.add(new GuardThrowsPair(guard, throwsClause));
      } catch (RandoopSpecificationError e) {
        handleUncompilable("Warning: discarding uncompilable throws-expression", e);
      }
    }
    return throwsPairs;
  }

  /**
   * Handles an expression that does not compile. If the specification is built into Randoop, logs a
   * message. Otherwise, prints a warning or throws {@code error}, depending on the command-line
   * option {@code --ignore-condition-compilation-error}.
   *
   * @param message a message that describes the expression
   * @param error the error that resulted from compiling the expression
   * @throws RandoopSpecificationError if the user must fix the expression
   */
  private void handleUncompilable(String message, RandoopSpecificationError error)
      throws RandoopSpecificationError {
    if (isBuiltIn) {
      Log.logPrintf("%s: %s%n", message, error.getMessage());
    } else if (GenInputsAbstract.ignore_condition_compilation_error) {
      System.out.println(message + ": " + error.getMessage());
    } else {
      throw error;
    }
  }

  /**
   * Creates a {@link ExecutableBooleanExpression} object for the given {@link
   * randoop.condition.specification.AbstractBooleanExpression} using the prestate expression
   * signature of this {@link SpecificationTranslator}.
   *
   * @param expression the {@link randoop.condition.specification.AbstractBooleanExpression} to be
   *     converted
   * @param valueIfIgnored the value of a built-in expression if its evaluation throws an exception
   * @return the {@link ExecutableBooleanExpression} object for {@code expression}
   * @throws RandoopSpecificationError if the expression does not compile
   */
  private ExecutableBooleanExpression create(Guard expression, boolean valueIfIgnored)
      throws RandoopSpecificationError {
    String contractText = Util.replaceWords(expression.getConditionSource(), replacementMap);
    return new ExecutableBooleanExpression(
        prestateExpressionSignature,
        prestateExpressionDeclaration,
        expression.getConditionSource(),
        contractText,
        expression.getDescription(),
        isBuiltIn ? valueIfIgnored : null,
        compiler);
  }

  /**
   * Creates a {@link ExecutableBooleanExpression} object for the given {@link
   * randoop.condition.specification.AbstractBooleanExpression} using the poststate expression
   * signature of this {@link SpecificationTranslator}.
   *
   * @param expression the {@link randoop.condition.specification.AbstractBooleanExpression} to be
   *     converted
   * @return the {@link ExecutableBooleanExpression} object for {@code expression}
   * @throws RandoopSpecificationError if the expression does not compile
   */
  public ExecutableBooleanExpression create(Property expression) throws RandoopSpecificationError {
    String contractText = Util.replaceWords(expression.getConditionSource(), replacementMap);
    return new ExecutableBooleanExpression(
        poststateExpressionSignature,
        poststateExpressionDeclarations,
        expression.getConditionSource(),
        contractText,
        expression.getDescription(),
        isBuiltIn ? true : null,
        compiler);
  }

  /**
   * Returns the prestate expression method parameter declaration string. Includes parentheses.
   *
   * <p>Only used for testing.
   *
   * @return the prestate expression method parameter declaration string
   */
  /*package*/ String getPrestateExpressionDeclaration() {
    return prestateExpressionDeclaration;
  }

  /**
   * Returns the poststate expression method parameter declaration string. Includes parentheses.
   *
   * <p>Only used for testing.
   *
   * @return the poststate expression method parameter declaration string
   */
  /*package*/ String getPoststateExpressionDeclarations() {
    return poststateExpressionDeclarations;
  }

  /**
   * Returns the poststate expression method signature from this object. This signature includes the
   * parameters of the prestate expression signature, plus the return type.
   *
   * <p>Only used for testing.
   *
   * @return the poststate expression method signature for this object
   */
  /*package*/ RawSignature getPoststateExpressionSignature() {
    return poststateExpressionSignature;
  }

  /**
   * Returns the compiler from this object.
   *
   * <p>Only used for testing.
   *
   * @return the compiler for this object
   */
  /*package*/ SequenceCompiler getCompiler() {
    return compiler;
  }

  /**
   * Returns the replacement map for the identifiers in the expression to the dummy variables
   * expected in contract assertions.
   *
   * @return the replacement map for the identifiers in the expression
   */
  /*package*/ Map<String, String> getReplacementMap() {
    return replacementMap;
  }
}
