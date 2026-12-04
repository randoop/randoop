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
   * Returns the receiver of compareTo in the contract code {@code x0.compareTo(x0)}, as an
   * expression in terms of the dummy variable name "x0", which stands for {@code var}. The caller
   * replaces "x0" by the name of {@code var}, as {@link #localizeContractCode} does. The result is
   * "x0", unless a type argument of the declared type of {@code var}, or of an enclosing type, is a
   * wildcard, as in {@code Comparable<?>}. For such a type, {@code x0.compareTo(x0)} usually does
   * not compile, because the parameter of compareTo has a capture type, so the result is {@code
   * ((java.lang.Comparable) x0)}, a cast to the raw type, as {@link
   * CompareToReflexive#evaluate(Object...)} does. The cast leads to an unchecked warning, so this
   * method returns the cast only for a type that has a wildcard type argument. Not every such type
   * needs the cast: for {@code Foo<?>}, where {@code Foo<T>} implements {@code Comparable<Object>},
   * {@code x0.compareTo(x0)} compiles. A type that implements Comparable but is not comparable to
   * itself, such as {@code Foo<String>} where {@code Foo<T>} implements {@code Comparable<T>},
   * would need the cast too, but {@link randoop.test.ContractCheckingGenerator#typesMatch} does not
   * match a value of such a type to a compareTo contract. This method qualifies the class name so
   * that it does not refer to a class named Comparable in the package of the generated test.
   *
   * <p>The result is also the cast if the declared type of {@code var} does not implement {@code
   * Comparable}. That happens if {@code var} is an alias, such as a variable of type {@code
   * Object}, of the value on which the contract was checked: the contract code uses the first
   * variable that holds the value (see {@link ObjectContract#checkContract}), which need not be the
   * one whose type matched the contract's input type.
   *
   * @param var a variable whose compareTo method the contract code calls
   * @return the receiver of compareTo in the contract code {@code x0.compareTo(x0)}, in terms of
   *     "x0"
   */
  /*package*/ static String compareToReceiver(Variable var) {
    Type type = var.getType();
    if (type.isClassOrInterfaceType()) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      if (Comparable.class.isAssignableFrom(classType.getRuntimeClass())
          && !classType.hasWildcardArgument()) {
        return "x0";
      }
    }
    return "((java.lang.Comparable) x0)";
  }
}
