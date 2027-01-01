package randoop.condition.inherited;

/** A class that is inaccessible from other packages, except via {@link PublicMiddle}. */
class HiddenBase {
  /** A field that each subclass inherits. */
  public int limit = 1;

  /**
   * Returns a number.
   *
   * @return a number
   */
  public Number m() {
    return 1;
  }
}
