package compileerr;

/**
 * An input class whose methods return NaN with various static types. A generated assertion about a
 * returned value must compile for each static type.
 */
public class NaNs {

  /**
   * Returns NaN as a Number.
   *
   * @return NaN, boxed as a Double
   */
  public static Number asNumber() {
    return Double.NaN;
  }

  /**
   * Returns NaN as an Object.
   *
   * @return NaN, boxed as a Double
   */
  public static Object asObject() {
    return Double.NaN;
  }

  /**
   * Returns NaN as a Comparable.
   *
   * @return NaN, boxed as a Double
   */
  public static Comparable<Double> asComparable() {
    return Double.NaN;
  }

  /**
   * Returns NaN as a Double.
   *
   * @return NaN, boxed as a Double
   */
  public static Double asBoxedDouble() {
    return Double.NaN;
  }

  /**
   * Returns NaN as a double.
   *
   * @return NaN
   */
  public static double asPrimitiveDouble() {
    return Double.NaN;
  }

  /**
   * Returns a float NaN as a Number.
   *
   * @return NaN, boxed as a Float
   */
  public static Number floatAsNumber() {
    return Float.NaN;
  }
}
