package randoop.contract;

import java.util.Arrays;
import randoop.sequence.Variable;
import randoop.types.JavaTypes;
import randoop.types.TypeTuple;
import randoop.util.JavaLangNames;

/**
 * The contract: Checks the substitutability property of compareTo for equals.
 *
 * <pre>(x0.compareTo(x1) == 0)
 * &rarr; (Math.signum(x0.compareTo(x2)) == Math.signum(x1.compareTo(x2)))</pre>
 */
public final class CompareToSubs extends ObjectContract {
  /** The singleton instance of this class. */
  private static final CompareToSubs instance = new CompareToSubs();

  /** Private constructor to enforce singleton. */
  private CompareToSubs() {
    super();
  }

  /**
   * Returns the singleton instance of this class.
   *
   * @return the singleton instance of this class
   */
  public static CompareToSubs getInstance() {
    return instance;
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  @Override
  public boolean evaluate(Object... objects) {
    Object o1 = objects[0];
    Object o2 = objects[1];
    Object o3 = objects[2];

    // If o1 and o2 are comparable objects, check the implication
    if (o1 instanceof Comparable && o2 instanceof Comparable) {
      Comparable compObj1 = (Comparable) o1;
      Comparable compObj2 = (Comparable) o2;
      Comparable compObj3 = (Comparable) o3;

      if (compObj1.compareTo(compObj2) == 0) {
        return Math.signum(compObj1.compareTo(compObj3))
            == Math.signum(compObj2.compareTo(compObj3));
      }
      return true;
    }
    // If the compare to operation can't be done, the statement is trivially true
    return true;
  }

  @Override
  public int getArity() {
    return 3;
  }

  /** The arguments to which this contract can be applied. */
  private static final TypeTuple inputTypes =
      new TypeTuple(
          Arrays.asList(
              JavaTypes.COMPARABLE_TYPE, JavaTypes.COMPARABLE_TYPE, JavaTypes.COMPARABLE_TYPE));

  @Override
  public TypeTuple getInputTypes() {
    return inputTypes;
  }

  @Override
  public String toCommentString() {
    return "compareTo-substitutability on x0, x1, and x2";
  }

  @Override
  public String get_observer_str() {
    return "CompareToSubstitutability";
  }

  @Override
  public String toCodeString() {
    return codeWithReceivers("x0", "x1");
  }

  @Override
  public String toCodeString(Variable... vars) {
    String[] receivers = ObjectContractUtils.compareToReceivers(vars);
    return ObjectContractUtils.localizeContractCode(
        codeWithReceivers(receivers[0], receivers[1]), vars);
  }

  /**
   * Returns the code of this contract, with {@code receiver0} and {@code receiver1} as the
   * receivers of compareTo.
   *
   * @param receiver0 an expression for x0 as the receiver of compareTo
   * @param receiver1 an expression for x1 as the receiver of compareTo
   * @return the code of this contract, with {@code receiver0} and {@code receiver1} as the
   *     receivers of compareTo
   */
  private String codeWithReceivers(String receiver0, String receiver1) {
    String math = JavaLangNames.nameInTest(Math.class);
    StringBuilder b = new StringBuilder(256);
    b.append("org.junit.Assert.assertTrue(\"Contract failed: ");
    b.append(toCommentString());
    b.append("\", !(").append(receiver0).append(".compareTo(x1) == 0)");
    b.append(" || (")
        .append(math)
        .append(".signum(")
        .append(receiver0)
        .append(".compareTo(x2)) ==");
    b.append(" ").append(math).append(".signum(").append(receiver1).append(".compareTo(x2))));");
    return b.toString();
  }
}
