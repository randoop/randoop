package randoop.contract;

import java.util.regex.Matcher;
import org.checkerframework.checker.regex.qual.Regex;
import randoop.ExecutionOutcome;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.Type;
import randoop.util.ObjectContractReflectionCode;
import randoop.util.ReflectionCode;
import randoop.util.ReflectionExecutor;

/** Utility methods for safely executing and printing {@link ObjectContract} code. */
public final class ObjectContractUtils {

  /** Do not instantiate. */
  private ObjectContractUtils() {
    throw new UnsupportedOperationException("Do not instantiate");
  }

  /**
   * Executes the given contract via reflection.
   *
   * @param c the contract to execute
   * @param objs the list of values to substitute for variables
   * @return the outcome from the execution
   */
  public static ExecutionOutcome execute(final ObjectContract c, final Object... objs) {
    ReflectionCode refl = new ObjectContractReflectionCode(c, objs);
    return ReflectionExecutor.executeReflectionCode(refl);
  }

  /**
   * Replace dummy variables such as "x0" in the code by their real names.
   *
   * @param str the contract code as a string with dummy variables
   * @param vars list of {@link randoop.sequence.Variable Variable} objects
   * @return the contract code with actual variable names substituted for dummy names
   */
  public static String localizeContractCode(String str, Variable... vars) {
    for (int i = 0; i < vars.length; i++) {
      // See documentation for ObjectContract.toCommentString().
      @SuppressWarnings("regex:assignment")
      @Regex String pattern = "\\bx" + i + "\\b";
      str = str.replaceAll(pattern, Matcher.quoteReplacement(vars[i].getName()));
    }
    return str;
  }

  /**
   * Returns the receivers of compareTo in contract code that calls compareTo on {@code vars}, such
   * as {@code x0.compareTo(x1)}, as expressions in terms of the dummy variable names "x0", "x1",
   * and so on, which stand for the elements of {@code vars}. Element i of the result is the
   * receiver for "xi". The caller replaces each dummy name by the name of the corresponding
   * variable, as {@link #localizeContractCode} does.
   *
   * <p>Each element of the result is the dummy name, unless the code {@code xi.compareTo(xj)} might
   * not compile for some variable among {@code vars}; then each element is a cast of the dummy name
   * to the raw type, as in {@code ((java.lang.Comparable) x0)}, as {@link
   * CompareToReflexive#evaluate(Object...)} does. The cast leads to an unchecked warning, so this
   * method returns casts only if some variable among {@code vars} needs one:
   *
   * <ul>
   *   <li>A variable needs a cast if a type argument of its declared type, or of an enclosing type,
   *       is a wildcard, as in {@code Comparable<?>}. For such a type, {@code x0.compareTo(x0)}
   *       usually does not compile, because the parameter of compareTo has a capture type. Not
   *       every such type needs the cast: for {@code Foo<?>}, where {@code Foo<T>} implements
   *       {@code Comparable<Object>}, {@code x0.compareTo(x0)} compiles.
   *   <li>A variable needs a cast if its declared type does not implement {@code Comparable}. That
   *       happens if the variable is an alias, such as a variable of type {@code Object}, of a
   *       value on which the contract was checked: the contract code uses the first variable that
   *       holds the value (see {@link ObjectContract#checkContract}), which need not be the one
   *       whose type matched the contract's input type.
   * </ul>
   *
   * <p>If any variable needs a cast, then every receiver gets one, because the compareTo method of
   * a receiver that needs no cast need not accept an argument whose declared type needs one. For
   * example, if {@code x0} has type {@code C}, which implements {@code Comparable<C>}, and {@code
   * x1} has type {@code Object}, then {@code x0.compareTo(x1)} does not compile.
   *
   * <p>This method qualifies the class name so that it does not refer to a class named Comparable
   * in the package of the generated test.
   *
   * @param vars the variables on which the contract code calls compareTo, in the order of their
   *     dummy names
   * @return the receivers of compareTo in the contract code, in terms of "x0", "x1", and so on, one
   *     per element of {@code vars}
   */
  /*package*/ static String[] compareToReceivers(Variable... vars) {
    boolean needsCast = false;
    for (Variable var : vars) {
      if (needsComparableCast(var)) {
        needsCast = true;
        break;
      }
    }
    String[] result = new String[vars.length];
    for (int i = 0; i < vars.length; i++) {
      result[i] = needsCast ? "((java.lang.Comparable) x" + i + ")" : "x" + i;
    }
    return result;
  }

  /**
   * Returns true if contract code that calls compareTo on {@code var} needs to cast {@code var} to
   * the raw type {@code Comparable}: that is, if the declared type of {@code var} does not
   * implement {@code Comparable}, or if a type argument of that type, or of an enclosing type, is a
   * wildcard. See {@link #compareToReceivers}.
   *
   * @param var a variable on which contract code calls compareTo
   * @return true if contract code that calls compareTo on {@code var} needs to cast {@code var} to
   *     the raw type {@code Comparable}
   */
  private static boolean needsComparableCast(Variable var) {
    Type type = var.getType();
    if (type.isClassOrInterfaceType()) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      return !Comparable.class.isAssignableFrom(classType.getRuntimeClass())
          || classType.hasWildcardArgument();
    }
    return true;
  }
}
