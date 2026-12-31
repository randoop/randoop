package randoop.contract;

import java.util.Collections;
import java.util.Objects;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.sequence.Variable;
import randoop.types.Type;
import randoop.types.TypeTuple;

/**
 * A check for a particular value of an {@code Enum}. To be used in regression tests when {@code
 * Enum} values are created.
 */
public final class EnumValue extends ObjectContract {

  /** The enum constant that the checked value must equal. */
  public final Enum<?> value;

  /** The enum type that declares {@link #value}. */
  private final Type type;

  /**
   * Creates a check that a value equals the given enum constant.
   *
   * @param value the enum constant that the checked value must equal
   */
  public EnumValue(Enum<?> value) {
    super();
    this.value = value;
    this.type = Type.forClass(value.getDeclaringClass());
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof EnumValue)) {
      return false;
    }
    EnumValue enumValue = (EnumValue) obj;
    return value == enumValue.value;
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(value);
  }

  @Override
  public String toString() {
    return "randoop.contract.EnumValue = " + value.name();
  }

  @Override
  public int getArity() {
    return 1;
  }

  @Override
  public TypeTuple getInputTypes() {
    return new TypeTuple(Collections.singletonList(type));
  }

  @Override
  public boolean evaluate(Object... objects) throws Throwable {
    assert objects.length == 1;
    return value == objects[0];
  }

  @Override
  public String toCommentString() {
    return null;
  }

  /**
   * The name of the enum value, for use in source code.
   *
   * @return the name of the enum value, for use in source code
   */
  public String getValueName() {
    return type.getFqName() + "." + value.name();
  }

  @Override
  public String toCodeString() {
    return codeWithActual("x0");
  }

  /**
   * {@inheritDoc}
   *
   * <p>This implementation does not replace "x0" in the result of {@link #toCodeString()}, because
   * "x0" can also be the name of the enum constant.
   */
  @Override
  public String toCodeString(Variable... vars) {
    return codeWithActual(vars[0].getName());
  }

  /**
   * Returns the code of this contract, given the code for the checked value.
   *
   * @param actual the code for the checked value, such as the name of a variable
   * @return the code of this contract
   */
  private String codeWithActual(String actual) {
    // Do not call `equals`, because the declared type of the checked value might overload `equals`.
    return String.format("org.junit.Assert.assertSame(%s, %s);", getValueName(), actual);
  }

  @Override
  public String get_observer_str() {
    return "EnumValue";
  }
}
