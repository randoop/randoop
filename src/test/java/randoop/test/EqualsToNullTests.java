package randoop.test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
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

  /** Evaluating the contract propagates an exception that {@code equals(null)} throws. */
  @Test
  public void exceptionInEqualsPropagates() {
    assertThrows(
        NullPointerException.class,
        () -> EqualsToNullRetFalse.getInstance().evaluate(new EqualsThrowsOnNull()));
  }
}
