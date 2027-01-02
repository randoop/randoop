package randoop.condition;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Objects;
import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.checkerframework.checker.signature.qual.Identifier;
import org.plumelib.util.StringsPlume;
import randoop.Globals;
import randoop.compile.SequenceCompiler;
import randoop.compile.SequenceCompilerException;
import randoop.contract.ObjectContract;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.output.NameGenerator;
import randoop.reflection.RawSignature;

/**
 * A {@code ExecutableBooleanExpression} represents a boolean Java expression, and allows evaluation
 * on argument values.
 *
 * <p>This is the executable form of {@link
 * randoop.condition.specification.AbstractBooleanExpression}.
 *
 * @see SpecificationTranslator
 */
public class ExecutableBooleanExpression {

  /** The name generator to use to generate class names. */
  private static final NameGenerator classNameGenerator =
      new NameGenerator("RandoopExpressionClass");

  /**
   * The {@code java.lang.reflect.Method} to test this expression. The method is static (it does not
   * take a receiver argument).
   */
  private final Method expressionMethod;

  /** The comment describing this expression. */
  private final String comment;

  /**
   * The Java source code in {@link ObjectContract} format. See {@link #getContractSource()} for
   * format details.
   */
  private final String contractSource;

  /**
   * The value of this expression if its evaluation throws an exception. If null, the command-line
   * options determine what happens; see {@link #check}.
   */
  private final @Nullable Boolean valueIfException;

  /**
   * Creates a {@link ExecutableBooleanExpression} that calls the method to evaluate the expression.
   *
   * @param expressionMethod the reflection {@code Method} for the expression
   * @param comment a comment describing this expression
   * @param contractSource the source code for this expression (see {@link #getContractSource()} for
   *     format details)
   */
  /*package*/ ExecutableBooleanExpression(
      Method expressionMethod, String comment, String contractSource) {
    this(expressionMethod, comment, contractSource, null);
  }

  /**
   * Creates a {@link ExecutableBooleanExpression} that calls the method to evaluate the expression.
   *
   * @param expressionMethod the reflection {@code Method} for the expression
   * @param comment a comment describing this expression
   * @param contractSource the source code for this expression (see {@link #getContractSource()} for
   *     format details)
   * @param valueIfException the value of the expression if its evaluation throws an exception, or
   *     null if the command-line options determine what happens
   */
  private ExecutableBooleanExpression(
      Method expressionMethod,
      String comment,
      String contractSource,
      @Nullable Boolean valueIfException) {
    this.expressionMethod = expressionMethod;
    this.comment = comment;
    this.contractSource = contractSource;
    this.valueIfException = valueIfException;
  }

  /**
   * Creates a {@link ExecutableBooleanExpression} for evaluating an expression (see {@link
   * randoop.condition.specification.Guard}) of a specification.
   *
   * @param signature the signature for the expression method to be created. The class name of the
   *     expression method signature is ignored and a new name is generated using {@link
   *     #classNameGenerator}.
   * @param declarations the parameter declaration string for the expression method to be created,
   *     including parameter names and wrapped in parentheses
   * @param expressionSource the source code for a Java expression to be used as the body of the
   *     expression method
   * @param contractSource a Java expression that is the source code for the expression, in the
   *     format of {@link #getContractSource()}. The same as {@code expressionSource}, except that
   *     it uses dummy variable names x0, x1, instead of formal parameter names.
   * @param comment the comment describing the expression
   * @param valueIfException the value of the expression if its evaluation throws an exception, or
   *     null if the command-line options determine what happens
   * @param compiler the compiler to used to compile the expression method
   * @throws RandoopSpecificationError if the expression does not compile
   */
  /*package*/ ExecutableBooleanExpression(
      RawSignature signature,
      String declarations,
      String expressionSource,
      String contractSource,
      String comment,
      @Nullable Boolean valueIfException,
      SequenceCompiler compiler)
      throws RandoopSpecificationError {
    this(
        createMethod(signature, declarations, expressionSource, compiler),
        comment,
        contractSource,
        valueIfException);
  }

  /**
   * Returns the {@link ExecutableBooleanExpression} that checks the expression with the given
   * argument values as the pre-state.
   *
   * <p>Since pre-state is not yet implemented, this method just returns this object.
   *
   * @param args the pre-state values to the arguments
   * @return the {@link ExecutableBooleanExpression} with the pre-state set
   */
  /*package*/ ExecutableBooleanExpression addPrestate(@Nullable Object[] args) {
    return this;
  }

  @Override
  public boolean equals(@Nullable Object object) {
    if (this == object) {
      return true;
    }
    if (!(object instanceof ExecutableBooleanExpression)) {
      return false;
    }
    ExecutableBooleanExpression other = (ExecutableBooleanExpression) object;
    return this.expressionMethod.equals(other.expressionMethod)
        && this.comment.equals(other.comment)
        && this.contractSource.equals(other.contractSource);
  }

  @Override
  public int hashCode() {
    return Objects.hash(expressionMethod, comment, contractSource);
  }

  @Override
  public String toString() {
    if (comment == null || comment.isEmpty()) {
      return String.format(
          "ExecutableBooleanExpression{contractSource=%s, expressionMethod=%s}",
          contractSource, expressionMethod);
    } else {
      return String.format(
          "ExecutableBooleanExpression{contractSource=%s, comment=%s, expressionMethod=%s}",
          contractSource, comment, expressionMethod);
    }
  }

  /**
   * Returns true if this expression is satisfied by the given values.
   *
   * @param values the values to check the expression against
   * @return true if this expression is satisfied by the values, false otherwise
   * @throws RandoopSpecificationError if the expression cannot be evaluated
   */
  public boolean check(@Nullable Object[] values) throws RandoopSpecificationError {
    try {
      @SuppressWarnings("nullness:unboxing.of.nullable") // reflection
      boolean result = (boolean) expressionMethod.invoke(null, values);
      return result;
    } catch (IllegalAccessException e) {
      throw new RandoopSpecificationError("Failure executing expression method", e);
    } catch (InvocationTargetException e) {
      // Evaluation of the expression threw an exception.
      if (valueIfException != null) {
        return valueIfException;
      }
      String messageDetails =
          String.format(
              "  contractSource = %s%n  comment = %s%n  cause = %s",
              contractSource, comment, e.getCause());
      if (GenInputsAbstract.ignore_condition_exception) {
        if (!GenInputsAbstract.ignore_condition_exception_quiet) {
          System.out.println("Failure executing expression method; fix the specification.");
          System.out.println(messageDetails);
          e.printStackTrace(System.out);
        }
        return false;
      } else {
        throw new RandoopSpecificationError(
            "Failure executing expression method; fix the specification"
                // + " or pass --ignore-condition-exception=true "
                + "."
                + System.lineSeparator()
                + messageDetails,
            e);
      }
    }
  }

  /**
   * Returns the code comment for this expression.
   *
   * @return the code comment for this expression
   */
  public String getComment() {
    return comment;
  }

  /**
   * Returns the Java source code for this expression. Arguments to the expression follow the {@link
   * randoop.contract.ObjectContract} convention where parameters (including the receiver, if any)
   * are represented by {@code x0}, ..., {@code xn} for some number {@code n}. If the operation has
   * a return value it will be {@code xn} (the last, extra variable).
   *
   * @return the Java representation of the expression as a {@code String}
   */
  public String getContractSource() {
    return contractSource;
  }

  /**
   * Returns the types with which this expression was compiled, which are erased. The {@code i}th
   * element is the type of the variable {@code xi} in {@link #getContractSource()}. If this
   * expression is inherited, these are the types in the declaration of the overridden method, not
   * the overriding one.
   *
   * @return the types of the variables in this expression
   */
  public Class<?>[] getParameterTypes() {
    return expressionMethod.getParameterTypes();
  }

  /**
   * Creates a {@code java.lang.reflect.Method} to test the expression given by {@code
   * contractSource}.
   *
   * <p>Generates the Java source for a class with the method, compiles the class, and returns the
   * expression method.
   *
   * @param signature the signature for the expression method. The class name of the expression
   *     method signature is ignored and a new name is generated using {@link #classNameGenerator}.
   * @param parameterDeclaration the parameter declaration string, including parameter names and
   *     wrapped in parentheses
   * @param expressionSource a Java expression that is the source code for the expression, in the
   *     format of {@link ExecutableBooleanExpression#getContractSource()}
   * @param compiler the compiler to use to compile the expression class
   * @return the {@code Method} object for {@code contractSource}
   * @throws RandoopSpecificationError if the expression does not compile
   */
  // package-private to enable test code to call it
  /*package*/ static Method createMethod(
      RawSignature signature,
      String parameterDeclaration,
      String expressionSource,
      SequenceCompiler compiler)
      throws RandoopSpecificationError {
    String packageName = signature.getPackageName();
    Class<?> neighbor = findNonPublicClass(packageName, signature.getParameterTypes());
    // Ignore the class name in the signature.
    String classname = unusedClassName(classNameGenerator, packageName, neighbor);
    String classText =
        createConditionClassSource(
            signature.getName(), expressionSource, parameterDeclaration, packageName, classname);

    Class<?> expressionClass;
    try {
      expressionClass = compiler.compileAndLoad(packageName, classname, classText, neighbor);
    } catch (SequenceCompilerException e) {
      String msg = getCompilerErrorMessage(e.getDiagnostics().getDiagnostics(), classText);
      throw new RandoopSpecificationError(msg, e);
    }

    try {
      return expressionClass.getDeclaredMethod(signature.getName(), signature.getParameterTypes());
    } catch (NoSuchMethodException e) {
      throw new RandoopBug("Condition class does not contain expression method", e);
    }
  }

  /**
   * Returns the first name from {@code nameGenerator} that no loadable class in the given package
   * has. If an expression class had the name of a class of the program under test, then one of them
   * would be used in place of the other.
   *
   * @param nameGenerator generates simple class names
   * @param packageName the name of a package, or null for the default package
   * @param neighbor a class whose class loader will define the new class, or null if a child of the
   *     system class loader will define it
   * @return a simple name that no loadable class in the package has
   */
  // package-private to enable test code to call it
  /*package*/ static @Identifier String unusedClassName(
      NameGenerator nameGenerator, @Nullable String packageName, @Nullable Class<?> neighbor) {
    ClassLoader loader =
        neighbor == null ? ClassLoader.getSystemClassLoader() : neighbor.getClassLoader();
    while (true) {
      @Identifier String simpleName = nameGenerator.next();
      @SuppressWarnings("signature:assignment") // a package name, ".", and a simple class name
      @ClassGetName String className =
          packageName == null ? simpleName : packageName + "." + simpleName;
      try {
        Class.forName(className, false, loader);
        // The name is in use. Try the next one.
      } catch (ClassNotFoundException e) {
        return simpleName;
      } catch (LinkageError e) {
        // A class file exists, but it cannot be loaded. Try the next name.
      }
    }
  }

  /**
   * Returns a non-public class that is in the given package and that {@code types} mentions. An
   * expression class can access such a class only if both are in the same run-time package.
   *
   * @param packageName the name of a package, or null for the default package
   * @param types the parameter types of an expression method
   * @return a non-public class in the package, or null if {@code types} mentions none
   */
  private static @Nullable Class<?> findNonPublicClass(
      @Nullable String packageName, Class<?>[] types) {
    for (Class<?> type : types) {
      Class<?> c = type;
      while (c.isArray()) {
        c = c.getComponentType();
      }
      if (!Modifier.isPublic(c.getModifiers())
          && Objects.equals(packageName, RawSignature.getPackageName(c.getPackage()))) {
        return c;
      }
    }
    return null;
  }

  /**
   * Create the source code for the expression class.
   *
   * @param methodName the name of the expression method
   * @param expressionText the expression source code -- a boolean Java expression
   * @param parameterDeclarations the signature string for the expression method
   * @param packageName the package of the expression class, or null for the default package
   * @param expressionClassName the name of the expression class
   * @return the Java source code for the expression class
   */
  private static String createConditionClassSource(
      String methodName,
      String expressionText,
      String parameterDeclarations,
      String packageName,
      String expressionClassName) {
    String packageDeclaration = "";
    if (packageName != null) {
      packageDeclaration = "package " + packageName + ";" + Globals.lineSep + Globals.lineSep;
    }
    return StringsPlume.joinLines(
        packageDeclaration + "public class " + expressionClassName + " {",
        "  public static boolean " + methodName + parameterDeclarations + " throws Throwable {",
        "    return " + expressionText + ";",
        "  }",
        "}" + Globals.lineSep);
  }

  /**
   * Gets the compilation error message for the expression class from the compiler diagnostics
   * object.
   *
   * @param diagnostics the compiler diagnostics object
   * @param classText the source code of the expression class
   * @return the compiler error message string
   */
  private static String getCompilerErrorMessage(
      List<Diagnostic<? extends JavaFileObject>> diagnostics, String classText) {
    StringBuilder msg = new StringBuilder("Condition method did not compile:");
    msg.append(Globals.lineSep);
    for (Diagnostic<? extends JavaFileObject> diag : diagnostics) {
      if (diag != null) {
        @SuppressWarnings("nullness:argument") // needed in CF 3.49.4 and earlier
        String diagMessage = diag.getMessage(null);
        if (diagMessage.contains("unreported exception")) {
          diagMessage =
              String.format(
                  "expression threw exception %s",
                  diagMessage.substring(0, diagMessage.indexOf(';')));
        }
        msg.append(
            String.format(
                "%d:%d: %s%n", diag.getLineNumber(), diag.getColumnNumber(), diagMessage));
      }
    }
    msg.append(String.format("%nClass being compiled:%n%s", classText));
    return msg.toString();
  }
}
