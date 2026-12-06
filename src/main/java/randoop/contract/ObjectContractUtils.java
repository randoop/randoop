package randoop.contract;

import java.util.regex.Matcher;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.regex.qual.Regex;
import randoop.ExecutionOutcome;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.InstantiatedType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceType;
import randoop.types.Type;
import randoop.types.TypeArgument;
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
   * receiver for "xi".
   *
   * <p>Each element of the result is usually the dummy name. Each element is a cast of the dummy
   * name to the raw type, as in {@code ((java.lang.Comparable) x0)}, unless the contract code can
   * pass each variable among {@code vars} to the compareTo method of each of them without a cast.
   * It can do so if the declared type of each variable is a class or interface type that has no
   * wildcard type argument (nor does any enclosing type) and that is or has a supertype {@code
   * Comparable<T>}, and the declared type of each variable among {@code vars} is assignable to T.
   * For example, the contract code needs casts in each of the following cases:
   *
   * <ul>
   *   <li>A type argument of the declared type of some variable, or of an enclosing type, is a
   *       wildcard, as in {@code Comparable<?>}. For such a type, {@code x0.compareTo(x0)} usually
   *       does not compile. Not every such type needs the cast: for {@code Foo<?>}, where {@code
   *       Foo<T>} implements {@code Comparable<Object>}, {@code x0.compareTo(x0)} compiles.
   *   <li>The declared type of some variable does not implement {@code Comparable}, or is not a
   *       class or interface type, as for an array type.
   *   <li>The declared type of some variable is not assignable to the type argument of the {@code
   *       Comparable} supertype of the declared type of some variable, as for {@code Comparable<C>}
   *       or {@code Enum<E>}, which are not assignable to C or E. If {@code x0} has type {@code C},
   *       which implements {@code Comparable<C>}, and {@code x1} has type {@code Comparable<C>},
   *       then neither {@code x0.compareTo(x1)} nor {@code x1.compareTo(x1)} compiles.
   * </ul>
   *
   * <p>{@link randoop.test.ContractCheckingGenerator#typesMatch} matches a compareTo contract only
   * to values that are comparable to one another, but the declared types of the variables in the
   * contract code can be any of the above. The reason is that the variables can be aliases, such as
   * variables of type {@code Object}, of the values on which the contract was checked. The contract
   * code uses the first variable that holds each value (see {@link ObjectContract#checkContract}),
   * which need not be the one whose type matched the contract's input type.
   *
   * <p>For simplicity, if some receiver needs a cast, then every receiver gets one, even a receiver
   * whose compareTo method accepts every variable among {@code vars}.
   *
   * @param vars the variables on which the contract code calls compareTo, in the order of their
   *     dummy names
   * @return the receivers of compareTo in the contract code, in terms of "x0", "x1", and so on, one
   *     per element of {@code vars}
   */
  /*package*/ static String[] compareToReceivers(Variable... vars) {
    boolean needsCast = needsComparableCast(vars);
    // Use fully qualified "java.lang.Comparable" in case the package of the generated test contains
    // a class named Comparable.
    String[] result = new String[vars.length];
    for (int i = 0; i < vars.length; i++) {
      result[i] = needsCast ? "((java.lang.Comparable) x" + i + ")" : "x" + i;
    }
    return result;
  }

  /**
   * Returns true if contract code that calls compareTo on {@code vars}, passing them to one
   * another, needs to cast the receivers of compareTo to the raw type {@code Comparable}. See
   * {@link #compareToReceivers}.
   *
   * @param vars the variables on which the contract code calls compareTo
   * @return true if contract code that calls compareTo on {@code vars} needs to cast the receivers
   *     to the raw type {@code Comparable}
   */
  private static boolean needsComparableCast(Variable... vars) {
    for (Variable receiver : vars) {
      ReferenceType comparedType = comparedType(receiver.getType());
      if (comparedType == null) {
        return true;
      }
      for (Variable argument : vars) {
        if (!comparedType.isAssignableFrom(argument.getType())) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * Returns the type argument T of {@code type}, if {@code type} is {@code Comparable<T>}, or of
   * the supertype {@code Comparable<T>} of {@code type}. Returns null if {@code type} is not a
   * class or interface type, if a type argument of {@code type} or of an enclosing type is a
   * wildcard, or if T is a wildcard or does not exist.
   *
   * @param type the declared type of a receiver of compareTo
   * @return the type argument T of the supertype {@code Comparable<T>} of {@code type}, or null
   */
  private static @Nullable ReferenceType comparedType(Type type) {
    if (!type.isClassOrInterfaceType()) {
      return null;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    if (classType.hasWildcardArgument()) {
      return null;
    }
    InstantiatedType comparableType =
        classType instanceof InstantiatedType
                && classType.isInstantiationOf(JavaTypes.COMPARABLE_TYPE)
            ? (InstantiatedType) classType
            : classType.getMatchingSupertype(JavaTypes.COMPARABLE_TYPE);
    if (comparableType == null) {
      return null;
    }
    TypeArgument typeArgument = comparableType.getTypeArguments().get(0);
    if (!(typeArgument instanceof ReferenceArgument)) {
      return null;
    }
    return ((ReferenceArgument) typeArgument).getReferenceType();
  }
}
