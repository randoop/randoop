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
   * as {@code x0.compareTo(x1)}.
   *
   * <p>Each element of the result for {@code x2} is either "x2" or "((java.lang.Comparable) x2)".
   * The result casts a variable if contract code that passes some variable among {@code vars} to
   * the variable's compareTo method might not compile without the cast, so the result can cast some
   * variables but not others.
   *
   * <p>The result casts a receiver of compareTo in each of the following cases:
   *
   * <ul>
   *   <li>A type argument of the declared type of the receiver, or of an enclosing type, is a
   *       wildcard, as in {@code Comparable<?>}. For such a type, {@code x0.compareTo(x0)} usually
   *       does not compile. Not every such type needs the cast, but the result casts it anyway: for
   *       {@code Foo<?>}, where {@code Foo<T>} implements {@code Comparable<Object>}, {@code
   *       x0.compareTo(x0)} compiles.
   *   <li>The declared type of the receiver does not implement {@code Comparable}, or is not a
   *       class or interface type, as for an array type.
   *   <li>The declared type of some variable is not assignable to the type argument of the {@code
   *       Comparable} supertype of the declared type of the receiver, as for {@code Comparable<C>}
   *       or {@code Enum<E>}, which are not assignable to C or E. If {@code x0} has type {@code C},
   *       which implements {@code Comparable<C>}, and {@code x1} has type {@code Comparable<C>},
   *       then neither {@code x0.compareTo(x1)} nor {@code x1.compareTo(x1)} compiles.
   * </ul>
   *
   * <p>{@link randoop.test.ContractCheckingGenerator#typesMatch} matches a compareTo contract only
   * to values that are comparable to one another, but the declared types of the variables in the
   * contract code can be any of the above. The reason is that the variables can be aliases, such as
   * variables of type {@code Object}, of the values on which the contract was checked. The contract
   * code uses the first variable that holds each value (see {@link ObjectContract#failedContract}),
   * which need not be the one whose type matched the contract's input type.
   *
   * <p>This method does not know which variables the contract code passes to which receivers, so it
   * casts a receiver whose compareTo method rejects any variable among {@code vars}, even a
   * variable that the contract code never passes to that receiver.
   *
   * @param vars some variables on which the contract code calls compareTo, in the order of their
   *     dummy names
   * @return the receivers of compareTo in the contract code, in terms of "x0", "x1", and so on, one
   *     per element of {@code vars}
   */
  /*package*/ static String[] compareToReceivers(Variable... vars) {
    // Use fully qualified "java.lang.Comparable" in case the package of the generated test contains
    // a class named Comparable.
    String[] result = new String[vars.length];
    for (int i = 0; i < vars.length; i++) {
      result[i] =
          needsComparableCast(vars[i], vars) ? "((java.lang.Comparable) x" + i + ")" : "x" + i;
    }
    return result;
  }

  /**
   * Returns true if contract code that passes {@code arguments} to the compareTo method of {@code
   * receiver} needs to cast {@code receiver} to the raw type {@code Comparable}. See {@link
   * #compareToReceivers}.
   *
   * @param receiver a receiver of compareTo
   * @param arguments the variables that the contract code might pass to the compareTo method of
   *     {@code receiver}
   * @return true if contract code that passes {@code arguments} to the compareTo method of {@code
   *     receiver} needs to cast {@code receiver} to the raw type {@code Comparable}
   */
  private static boolean needsComparableCast(Variable receiver, Variable[] arguments) {
    ReferenceType comparedType = comparedType(receiver.getType());
    if (comparedType == null) {
      return true;
    }
    for (Variable argument : arguments) {
      if (!comparedType.isAssignableFrom(argument.getType())) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the type argument T of {@code type}, if {@code type} is {@code Comparable<T>}, or of
   * the supertype {@code Comparable<T>} of {@code type}. Returns null if {@code type} is not a
   * class or interface type, if a type argument of {@code type} or of an enclosing type is a
   * wildcard, or if neither {@code type} nor any of its supertypes is a parameterized type {@code
   * Comparable<T>}.
   *
   * @param type a receiver's declared type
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
    // The type argument is not a wildcard: hasWildcardArgument() rejects Comparable<?>, and Java
    // forbids a wildcard as a type argument of a supertype.
    return ((ReferenceArgument) comparableType.getTypeArguments().get(0)).getReferenceType();
  }
}
