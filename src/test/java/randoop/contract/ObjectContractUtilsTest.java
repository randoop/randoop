package randoop.contract;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import randoop.sequence.Variable;

/** Tests for {@link ObjectContractUtils#localizeContractCode}. */
public class ObjectContractUtilsTest {

  /**
   * A {@link Variable} whose {@link #getName()} is supplied by the test, so that names such as
   * {@code x2} can be used without building a sequence.
   */
  private static final class NamedVariable extends Variable {
    /** The name that {@link #getName()} returns. */
    private final String name;

    /**
     * Creates a variable with the given name.
     *
     * @param name the name to return from {@link #getName()}
     */
    NamedVariable(String name) {
      super();
      this.name = name;
    }

    @Override
    public String getName() {
      return name;
    }
  }

  /**
   * Returns variables with the given names, in order.
   *
   * @param names the variable names
   * @return variables whose names are {@code names}
   */
  private static Variable[] vars(String... names) {
    Variable[] result = new Variable[names.length];
    for (int i = 0; i < names.length; i++) {
      result[i] = new NamedVariable(names[i]);
    }
    return result;
  }

  /** Dummy names are replaced by ordinary real names. */
  @Test
  public void testOrdinaryNames() {
    assertEquals(
        "obj0.equals(obj1)",
        ObjectContractUtils.localizeContractCode("x0.equals(x1)", vars("obj0", "obj1")));
  }

  /**
   * A real name that looks like a later dummy name is not substituted a second time. Sequential
   * replacement of {@code x0} then {@code x1} then {@code x2} would rewrite the {@code x2} that
   * came from the first variable.
   */
  @Test
  public void testRealNameMatchingLaterDummy() {
    assertEquals(
        "!(x2.equals(x1) && x1.equals(obj2)) || x2.equals(obj2)",
        ObjectContractUtils.localizeContractCode(
            "!(x0.equals(x1) && x1.equals(x2)) || x0.equals(x2)", vars("x2", "x1", "obj2")));
  }

  /** Real names {@code x1} and {@code x2} collide with later placeholders in a ternary contract. */
  @Test
  public void testCollidingX1AndX2() {
    assertEquals(
        "x1.equals(x2) && x2.equals(x0)",
        ObjectContractUtils.localizeContractCode(
            "x0.equals(x1) && x1.equals(x2)", vars("x1", "x2", "x0")));
  }

  /** {@link EqualsTransitive} code uses dummy names {@code x0}, {@code x1}, and {@code x2}. */
  @Test
  public void testEqualsTransitiveWithCollidingNames() {
    String code = EqualsTransitive.getInstance().toCodeString(vars("x2", "a", "b"));
    assertEquals(
        System.lineSeparator()
            + "// Transitivity of equals"
            + System.lineSeparator()
            + "org.junit.Assert.assertTrue(\"Contract failed: equals-transitive on x2, a, and b.\","
            + " !(x2.equals(a) && a.equals(b)) || x2.equals(b));",
        code);
  }

  /**
   * Replacement strings may contain {@code $}, which is special in {@code Matcher} replacements.
   */
  @Test
  public void testDollarInReplacement() {
    assertEquals(
        "nothing$GenericCanBuildFrom0 != null",
        ObjectContractUtils.localizeContractCode(
            "x0 != null", vars("nothing$GenericCanBuildFrom0")));
  }

  /**
   * Replacement strings may contain {@code \}, which is special in {@code Matcher} replacements.
   */
  @Test
  public void testBackslashInReplacement() {
    assertEquals(
        "a\\b0.equals(c0)",
        ObjectContractUtils.localizeContractCode("x0.equals(x1)", vars("a\\b0", "c0")));
  }

  /**
   * Only whole dummy names are replaced; {@code x0} inside {@code x00} or {@code ax0} is not, and a
   * dummy name with a leading zero such as {@code x00} is left unchanged.
   */
  @Test
  public void testWordBoundaries() {
    assertEquals(
        "x00 ax0 extra0 extra0",
        ObjectContractUtils.localizeContractCode("x00 ax0 x0 extra0", vars("extra0")));
  }

  /** Dummy names with no corresponding variable are left unchanged. */
  @Test
  public void testUnmappedDummyLeftUnchanged() {
    assertEquals(
        "obj0.equals(x1)", ObjectContractUtils.localizeContractCode("x0.equals(x1)", vars("obj0")));
  }

  /** Every occurrence of a dummy name is replaced. */
  @Test
  public void testRepeatedDummy() {
    assertEquals(
        "x2.equals(x2)", ObjectContractUtils.localizeContractCode("x0.equals(x0)", vars("x2")));
  }
}
