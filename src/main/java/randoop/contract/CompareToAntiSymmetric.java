package randoop.contract;

import java.util.Arrays;
import randoop.sequence.Variable;
import randoop.types.JavaTypes;
import randoop.types.TypeTuple;
import randoop.util.JavaLangNames;

/**
 * The contract: Checks that an object is antisymmetric over compareTo.
 *
 * <pre>Math.signum(x0.compareTo(x1)) == -Math.signum(x1.compareTo(x0))</pre>
 */
public final class CompareToAntiSymmetric extends ObjectContract {
  /** The singleton instance of this class. */
  private static final CompareToAntiSymmetric instance = new CompareToAntiSymmetric();

  /** Private constructor to enforce singleton. */
  private CompareToAntiSymmetric() {
    super();
  }

  /**
   * Returns the singleton instance of this class.
   *
   * @return the singleton instance of this class
   */
  public static CompareToAntiSymmetric getInstance() {
    return instance;
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  @Override
  public boolean evaluate(Object... objects) {
    Object o1 = objects[0];
    Object o2 = objects[1];

    // If o1 and o2 are comparable objects, check that their signs are opposite of one another
    if (o1 instanceof Comparable && o2 instanceof Comparable) {
      Comparable compObj1 = (Comparable) o1;
      Comparable compObj2 = (Comparable) o2;

      return Math.signum(compObj1.compareTo(compObj2))
          == -Math.signum(compObj2.compareTo(compObj1));
    }
    // If the compare to operation can't be done, the statement is trivially true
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
    return "compareTo-anti-symmetric on x0 and x1";
  }

  @Override
  public String get_observer_str() {
    return "CompareToAntiSymmetric";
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
    b.append("org.junit.Assert.assertTrue(");
    b.append("\"Contract failed: ").append(toCommentString()).append("\", ");
    b.append(math).append(".signum(").append(receiver0).append(".compareTo(x1))");
    b.append(" == -").append(math).append(".signum(").append(receiver1).append(".compareTo(x0))");
    b.append(");");
    return b.toString();
  }
}
