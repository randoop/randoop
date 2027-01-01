package randoop.condition.inherited;

/** A public class through which a class in another package can inherit from {@link HiddenBase}. */
public class PublicMiddle extends HiddenBase {
  /** Creates a PublicMiddle. */
  public PublicMiddle() {}

  /**
   * Returns true.
   *
   * @return true
   */
  public static boolean yes() {
    return true;
  }
}
