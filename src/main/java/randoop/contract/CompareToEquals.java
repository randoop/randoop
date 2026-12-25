package randoop.contract;

import java.util.Arrays;
import randoop.sequence.Variable;
import randoop.types.JavaTypes;
import randoop.types.TypeTuple;

/**
 * The contract: Checks that compareTo is consistent with equals.
 *
 * <pre>(x0.compareTo(x1) == 0) == x0.equals(x1)</pre>
 */
public final class CompareToEquals extends ObjectContract {
  /** The singleton instance of this class. */
  private static final CompareToEquals instance = new CompareToEquals();

  /**
   * Creates the singleton CompareToEquals; is only ever called once. Clients should call {@link
   * #getInstance}.
   */
  private CompareToEquals() {
    super();
  }

  /**
   * Returns the singleton instance of this class.
   *
   * @return the singleton instance of this class
   */
  public static CompareToEquals getInstance() {
    return instance;
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  @Override
  public boolean evaluate(Object... objects) {
    Object o1 = objects[0];
    Object o2 = objects[1];

    // Ignore StringBuilder because it does not override equals, causing the contract to fail.
    if (o1 instanceof Comparable && !(o1 instanceof StringBuilder)) {
      Comparable compObj1 = (Comparable) o1;
      return (compObj1.compareTo(o2) == 0) == o1.equals(o2);
    }
    return true;
  }

  @Override
  public int getArity() {
    return 2;
  }

  /** The arguments to which this contract can be applied. */
  private static final TypeTuple inputTypes =
      new TypeTuple(Arrays.asList(JavaTypes.COMPARABLE_TYPE, JavaTypes.COMPARABLE_TYPE));

  @Override
  public TypeTuple getInputTypes() {
    return inputTypes;
  }

  @Override
  public String toCommentString() {
    return "compareTo-equals on x0 and x1";
  }

  @Override
  public String get_observer_str() {
    return "CompareToEquals";
  }

  @Override
  public String toCodeString() {
    return codeWithReceiver("x0");
  }

  @Override
  public String toCodeString(Variable... vars) {
    String[] receivers = ObjectContractUtils.compareToReceivers(vars);
    return ObjectContractUtils.localizeContractCode(
        ObjectContractUtils.castEqualsReceivers(codeWithReceiver(receivers[0]), vars), vars);
  }

  /**
   * Returns the code of this contract, with {@code receiver} as the receiver of compareTo.
   *
   * @param receiver an expression for x0
   * @return the code of this contract, with {@code receiver} as the receiver of compareTo
   */
  private String codeWithReceiver(String receiver) {
    StringBuilder b = new StringBuilder(128);
    b.append("org.junit.Assert.assertTrue(\"Contract failed: ");
    b.append(toCommentString());
    b.append("\", (").append(receiver).append(".compareTo(x1) == 0) == x0.equals(x1));");
    return b.toString();
  }
}
