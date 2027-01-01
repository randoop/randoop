package randoop.condition.inherited;

/** A package-private class that hides a field and overrides a method of its superclass. */
class HiddenChild extends HiddenBase {
  /** Hides {@link HiddenBase#limit}. */
  @SuppressWarnings("HidingField") // The purpose of this class is to hide a field.
  public int limit = 2;

  /** Creates a HiddenChild. */
  public HiddenChild() {}

  @Override
  public Number m() {
    return 2;
  }
}
