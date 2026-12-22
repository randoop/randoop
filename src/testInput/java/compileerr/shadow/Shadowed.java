package compileerr.shadow;

/**
 * A test of this class uses classes of package {@code java.lang}. This package contains a class with
 * the same simple name as each of them.
 */
public class Shadowed implements java.lang.Comparable<Shadowed> {

  public double doubleNaN() {
    return 0.0d / 0.0d;
  }

  public double doublePositiveInfinity() {
    return 1.0d / 0.0d;
  }

  public double doubleNegativeInfinity() {
    return -1.0d / 0.0d;
  }

  public float floatNaN() {
    return 0.0f / 0.0f;
  }

  public float floatPositiveInfinity() {
    return 1.0f / 0.0f;
  }

  public float floatNegativeInfinity() {
    return -1.0f / 0.0f;
  }

  /** With {@code --cast-to-run-time-type}, a test casts the result to {@code Shadowed}. */
  public java.lang.Object asObject() {
    return this;
  }

  /** Violates the contract that {@code compareTo} is anti-symmetric. */
  @Override
  public int compareTo(Shadowed other) {
    return other == this ? 0 : 1;
  }
}
