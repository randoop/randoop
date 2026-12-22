package randoop.operation;

import java.lang.reflect.AccessibleObject;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.ExecutionOutcome;
import randoop.reflection.ReflectionPredicate;
import randoop.sequence.Variable;
import randoop.types.ReferenceType;
import randoop.types.Type;
import randoop.types.TypeTuple;

/**
 * CallableOperation is an abstract implementation of the Operation interface to provide default
 * implementations of Operation predicates that are false except for a few kinds of operations.
 */
public abstract class CallableOperation implements Operation {

  /** Creates a CallableOperation. */
  public CallableOperation() {}

  @Override
  public boolean isStatic() {
    return false;
  }

  @Override
  public boolean isMessage() {
    return false;
  }

  @Override
  public boolean isMethodCall() {
    return false;
  }

  @Override
  public boolean isConstructorCall() {
    return false;
  }

  @Override
  public boolean isConstantField() {
    return false;
  }

  @Override
  public boolean isNonreceivingValue() {
    return false;
  }

  @Override
  public boolean isUncheckedCast() {
    return false;
  }

  @Override
  public Object getValue() {
    throw new IllegalArgumentException("No value for this kind of operation.");
  }

  /**
   * Returns true if the reflective object contained in an {@link Operation} satisfies the
   * predicate. Since there is no reflective object in a {@code CallableOperation}, returns false.
   *
   * @param reflectionPredicate {@link ReflectionPredicate} against which object to be checked
   * @return false as there is no object to check
   */
  @Override
  public boolean satisfies(ReflectionPredicate reflectionPredicate) {
    return false;
  }

  /**
   * Performs this operation using the array of input values. Returns the results of execution as a
   * ResultOrException object and can output results to specified PrintStream.
   *
   * @param input array containing appropriate inputs to operation
   * @return results of executing this statement
   */
  public abstract ExecutionOutcome execute(Object[] input);

  /**
   * Produces a Java source code representation of this statement and appends it to the given
   * StringBuilder.
   *
   * @param declaringType the declaring type for this operation
   * @param inputTypes the input types for this operation
   * @param outputType the output type for this operation
   * @param inputVars the list of variables that are inputs to operation
   * @param b the {@link StringBuilder} to which code is added
   */
  public abstract void appendCode(
      Type declaringType,
      TypeTuple inputTypes,
      Type outputType,
      List<Variable> inputVars,
      StringBuilder b);

  /**
   * Produces a Java source code representation of this statement and appends it to the given
   * StringBuilder. This implementation ignores {@code typeArguments}. An operation that can call a
   * generic method or constructor overrides this method.
   *
   * @param declaringType the declaring type for this operation
   * @param typeArguments the type arguments for the type parameters of the method or constructor
   *     that this operation calls, or an empty list if there are none or they are not known
   * @param inputTypes the input types for this operation
   * @param outputType the output type for this operation
   * @param inputVars the list of variables that are inputs to operation
   * @param b the {@link StringBuilder} to which code is added
   */
  public void appendCode(
      Type declaringType,
      List<ReferenceType> typeArguments,
      TypeTuple inputTypes,
      Type outputType,
      List<Variable> inputVars,
      StringBuilder b) {
    appendCode(declaringType, inputTypes, outputType, inputVars, b);
  }

  /**
   * Returns the variable as a string to be used as an argument to an operation. Determines if the
   * value of the variable can be given in short form. In the short output format, statements that
   * assign to a primitive or string literal, like "int x = 3" are not added to a sequence; instead,
   * the value (e.g. "3") is inserted directly added as arguments to method calls.
   *
   * @param variable the variable for which the argument string is constructed
   * @return the argument string for the variable
   */
  /*package*/ String getArgumentString(Variable variable) {
    String index = variable.getName();
    if (variable.shouldInlineLiterals()) {
      String shortIndex = variable.getDeclaringStatement().getInlinedForm();
      if (shortIndex != null) {
        index = shortIndex;
      }
    }
    return index;
  }

  /**
   * Returns a string representation of this Operation (not an invocation of this Operation), which
   * can be read by the static parse method for the class in which the method is defined. For a
   * class C implementing the Operation interface, this method should return a String s such that
   * parsing the string returns an object equivalent to this object, i.e.
   * C.parse(this.s).equals(this).
   *
   * @param declaringType the declaring type for this operation
   * @param inputTypes the input types for this operation
   * @param outputType the output type for this operation
   * @return a string representation of this operation
   */
  public abstract String toParsableString(
      Type declaringType, TypeTuple inputTypes, Type outputType);

  /**
   * Returns the reflection object (such as a {@code Method} or {@code Constructor}) that this
   * operation invokes, or null if this operation is not implemented by a reflection object.
   *
   * @return the reflection object for this operation, or null if there is none
   */
  @SuppressWarnings("PMD.EmptyMethodInAbstractClassShouldBeAbstract")
  public @Nullable AccessibleObject getReflectionObject() {
    return null;
  }
}
