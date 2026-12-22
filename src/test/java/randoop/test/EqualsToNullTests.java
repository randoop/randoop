package randoop.test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import randoop.contract.EqualsToNullRetFalse;

/** Tests the contract {@link EqualsToNullRetFalse}. */
public class EqualsToNullTests {

  /** A class whose {@code equals} method incorrectly returns true for a null argument. */
  private static class EqualToEverything {
    @Override
    public boolean equals(Object obj) {
      return true;
    }

    @Override
    public int hashCode() {
      return 0;
    }
  }

  /** A class whose {@code equals} method incorrectly throws an exception for a null argument. */
  private static class EqualsThrowsOnNull {
    @Override
    public boolean equals(Object obj) {
      return obj.getClass() == EqualsThrowsOnNull.class;
    }

    @Override
    public int hashCode() {
      return 0;
    }
  }

  /** The contract holds for an object whose {@code equals} method is correct. */
  @Test
  public void correctEqualsSatisfiesContract() {
    assertTrue(EqualsToNullRetFalse.getInstance().evaluate("x"));
  }

  /** The contract fails for an object that is equal to null. */
  @Test
  public void equalToNullViolatesContract() {
    assertFalse(EqualsToNullRetFalse.getInstance().evaluate(new EqualToEverything()));
  }

  /** The contract fails for an object whose {@code equals(null)} throws an exception. */
  @Test
  public void exceptionInEqualsViolatesContract() {
    assertFalse(EqualsToNullRetFalse.getInstance().evaluate(new EqualsThrowsOnNull()));
  }

  /**
   * The generated code calls {@code equals(Object)}, as {@code evaluate} does, even if the class
   * under test overloads {@code equals}.
   */
  @Test
  public void codeCallsEqualsObject() {
    String code = EqualsToNullRetFalse.getInstance().toCodeString();
    assertTrue(code, code.contains("!x0.equals((java.lang.Object) null)"));
  }
}
