package randoop.sequence;

import randoop.types.PrimitiveType;
import randoop.types.Type;

/**
 * A variable in a generated test that holds the boxed value of a primitive variable. No statement
 * of the sequence creates it; the generated test declares it just before the last statement.
 *
 * <p>If a test passes a primitive variable to a formal parameter of reference type, each use of the
 * variable might create a different object. Using a BoxedVariable in both the call and an assertion
 * ensures that the assertion is about the object that was passed to the call.
 */
public final class BoxedVariable extends Variable {

  /** The primitive variable whose value this holds. */
  private final Variable primitive;

  /**
   * Creates a BoxedVariable.
   *
   * @param primitive a variable of primitive type
   */
  public BoxedVariable(Variable primitive) {
    super(primitive.sequence, primitive.index);
    this.primitive = primitive;
  }

  @Override
  public Type getType() {
    return ((PrimitiveType) primitive.getType()).toBoxedPrimitive();
  }

  /**
   * {@inheritDoc}
   *
   * <p>The name differs from that of every other variable, because their names end with a digit.
   */
  @Override
  public String getName() {
    return primitive.getName() + "Boxed";
  }

  /**
   * {@inheritDoc}
   *
   * @return false, because a literal would be boxed again
   */
  @Override
  public boolean shouldInlineLiterals() {
    return false;
  }

  /**
   * Returns source code that declares and initializes this variable.
   *
   * @return source code that declares and initializes this variable
   */
  public String toDeclaration() {
    return getType().getFqName() + " " + getName() + " = " + primitive.getName() + ";";
  }
}
