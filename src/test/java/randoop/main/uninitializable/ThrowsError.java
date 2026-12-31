package randoop.main.uninitializable;

/** A class whose static initializer throws an error, as when a native library is unavailable. */
public class ThrowsError {

  /** The result of a computation that fails. */
  public static final int VALUE = fail();

  /**
   * Throws an error.
   *
   * @return never returns
   */
  private static int fail() {
    throw new UnsatisfiedLinkError("no such library");
  }
}
