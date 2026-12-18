package randoop.contract;

import java.util.Arrays;
import randoop.sequence.Variable;
import randoop.types.JavaTypes;
import randoop.types.TypeTuple;

/**
 * The contract: Checks that an object is reflexive over compareTo. {@code x0.compareTo(x0) == 0}.
 */
public final class CompareToReflexive extends ObjectContract {
  /** The singleton instance of this class. */
  private static final CompareToReflexive instance = new CompareToReflexive();

  /** Private constructor to enforce singleton. */
  private CompareToReflexive() {
    super();
  }

  /**
   * Returns the singleton instance of this class.
   *
   * @return the singleton instance of this class
   */
  public static CompareToReflexive getInstance() {
    return instance;
  }

  @SuppressWarnings({"unchecked", "rawtypes", "SelfComparison"})
  @Override
  public boolean evaluate(Object... objects) {
    assert objects != null && objects.length == 1;
    // Get first and only object
    Object o1 = objects[0];
    assert o1 != null;

    if (o1 instanceof Comparable) {
      Comparable compObj1 = (Comparable) o1;
      if (!ObjectContractUtils.acceptsItself(compObj1)) {
        // The contract does not apply to an object that is not comparable to itself, such as one
        // whose class implements Comparable<String>.
        return true;
      }
      return (compObj1.compareTo(compObj1) == 0);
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
    return "compareTo-reflexive on x0";
  }

  @Override
  public String get_observer_str() {
    return "CompareToReflexive";
  }

  @Override
  public String toCodeString() {
    return codeWithReceiver("x0");
  }

  @Override
  public String toCodeString(Variable... vars) {
    return ObjectContractUtils.localizeContractCode(
        codeWithReceiver(ObjectContractUtils.compareToReceivers(vars)[0]), vars);
  }

  /**
   * Returns the code of this contract, with {@code receiver} as the receiver of compareTo.
   *
   * @param receiver an expression for x0
   * @return the code of this contract, with {@code receiver} as the receiver of compareTo
   */
  private String codeWithReceiver(String receiver) {
    StringBuilder b = new StringBuilder(128);
    b.append("org.junit.Assert.assertTrue(");
    b.append("\"Contract failed: ");
    b.append(toCommentString());
    b.append("\", ");
    b.append(receiver);
    b.append(".compareTo(x0) == 0");
    b.append(");");
    return b.toString();
  }
}
