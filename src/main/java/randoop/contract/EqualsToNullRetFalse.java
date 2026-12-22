package randoop.contract;

import java.util.Arrays;
import randoop.types.JavaTypes;
import randoop.types.TypeTuple;

/** The contract: {@code x0.equals(null)==false}. */
public final class EqualsToNullRetFalse extends ObjectContract {
  /** The singleton instance of this class. */
  private static final EqualsToNullRetFalse instance = new EqualsToNullRetFalse();

  /** Private constructor to enforce singleton. */
  private EqualsToNullRetFalse() {
    super();
  }

  /**
   * Returns the singleton instance of this class.
   *
   * @return the singleton instance of this class
   */
  public static EqualsToNullRetFalse getInstance() {
    return instance;
  }

  @SuppressWarnings({"EqualsNull", "PMD.EqualsNull"}) // the contract tests `equals(null)`
  @Override
  public boolean evaluate(Object... objects) {
    assert objects != null && objects.length == 1;
    Object o = objects[0];
    assert o != null;
    // Do not simplify to `o != null`, which does not call the `equals` method being tested.
    try {
      // noinspection ObjectEqualsNull
      return !o.equals(null);
    } catch (Exception e) {
      // `equals(null)` should return false, not throw an exception.
      return false;
    }
  }

  @Override
  public int getArity() {
    return 1;
  }

  /** The arguments to which this contract can be applied. */
  private static final TypeTuple inputTypes = new TypeTuple(Arrays.asList(JavaTypes.OBJECT_TYPE));

  @Override
  public TypeTuple getInputTypes() {
    return inputTypes;
  }

  @Override
  public String toCommentString() {
    return "!x0.equals(null)";
  }

  @Override
  public String get_observer_str() {
    return "equalsNull @";
  }

  @Override
  public String toCodeString() {
    StringBuilder b = new StringBuilder(128);
    b.append("org.junit.Assert.assertTrue(\"Contract failed: ");
    b.append(toCommentString());
    // The cast makes the code call `equals(Object)` even if the class overloads `equals`.
    b.append("\", !x0.equals((java.lang.Object) null));");
    return b.toString();
  }
}
