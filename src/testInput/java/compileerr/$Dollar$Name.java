package compileerr;

/** An input class whose name contains {@code $}, which is a legal character in an identifier. */
public class $Dollar$Name {

  /**
   * Returns the argument.
   *
   * @param x an integer
   * @return {@code x}
   */
  public static int id(int x) {
    return x;
  }

  /**
   * Returns the negation of the argument. The name of this method contains {@code $}.
   *
   * @param x an integer
   * @return {@code -x}
   */
  public static int negate$Int(int x) {
    return -x;
  }
}
