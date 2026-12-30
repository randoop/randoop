package randoop.main.uninitializable;

/** A class whose static initializer throws an exception. */
public class BadInitializer {

  /** The result of a computation that fails. */
  public static final int VALUE = fail();

  /**
   * Throws an exception.
   *
   * @return never returns
   */
  private static int fail() {
    throw new IllegalStateException("BadInitializer cannot be initialized");
  }
}
