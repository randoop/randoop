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
   * Returns the receiver to use in the code {@code x0.compareTo(x0)}, where {@code var} replaces
   * "x0". The result is "x0", unless a type argument of the declared type of {@code var} is a
   * wildcard, as in {@code Comparable<?>}. For such a type, {@code x0.compareTo(x0)} does not
   * compile, because the parameter of compareTo has a capture type, so the result is {@code
   * ((java.lang.Comparable) x0)}, a cast to the raw type, as {@link
   * CompareToReflexive#evaluate(Object...)} does. The cast leads to an unchecked warning, so the
   * result is the cast only when it is needed. The class name is qualified so that it does not
   * refer to a class named Comparable in the package of the generated test.
   *
   * @param var a variable whose compareTo method contract code calls
   * @return the receiver to use in the code {@code x0.compareTo(x0)}
   */
  /*package*/ static String compareToReceiver(Variable var) {
    Type type = var.getType();
    if (type.isClassOrInterfaceType() && ((ClassOrInterfaceType) type).hasWildcardArgument()) {
      return "((java.lang.Comparable) x0)";
    }
    return "x0";
  }
}
