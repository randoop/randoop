package randoop.contract;

import java.util.Arrays;
import randoop.sequence.Variable;
import randoop.types.JavaTypes;
import randoop.types.TypeTuple;

/** Checks that calling compareTo() on an object does not throw an exception. */
public final class CompareToReturnsNormally extends ObjectContract {
  /** The singleton instance of this class. */
  private static final CompareToReturnsNormally instance = new CompareToReturnsNormally();

  /** Private constructor to enforce singleton. */
  private CompareToReturnsNormally() {
    super();
  }

  /**
   * Returns the singleton instance of this class.
   *
   * @return the singleton instance of this class
   */
  public static CompareToReturnsNormally getInstance() {
    return instance;
  }

  @SuppressWarnings({
    "unchecked",
    "rawtypes",
    "PMD.UselessPureMethodCall" // called to see if it throws
  })
  @Override
  public boolean evaluate(Object... objects) {
    assert objects != null && objects.length == 1;
    Object o = objects[0];
    assert o != null;
    if (o instanceof Comparable) {
      if (!ObjectContractUtils.acceptsItself((Comparable) o)) {
        // The contract does not apply to an object that is not comparable to itself, such as one
        // whose class implements Comparable<String>:  compareTo throws ClassCastException.
        return true;
      }
      try {
        ((Comparable) o).compareTo(o);
      } catch (Exception e) {
        return false;
      }
    }
    return true;
  }

  @Override
  public int getArity() {
    return 1;
  }

  /** The arguments to which this contract can be applied. */
  private static final TypeTuple inputTypes =
      new TypeTuple(Arrays.asList(JavaTypes.COMPARABLE_TYPE));

  @Override
  public TypeTuple getInputTypes() {
    return inputTypes;
  }

  @Override
  public String toCommentString() {
    return "x0.compareTo() throws no Exception.";
  }

  @Override
  public String get_observer_str() {
    return "compareTo throws no Exception";
  }

  @Override
  public String toCodeString() {
    return "x0.compareTo(x0);";
  }

  @Override
  public String toCodeString(Variable... vars) {
    return ObjectContractUtils.localizeContractCode(
        ObjectContractUtils.compareToReceivers(vars)[0] + ".compareTo(x0);", vars);
  }
}
