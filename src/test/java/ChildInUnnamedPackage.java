import randoop.condition.inherited.PublicMiddle;

/**
 * A class in the unnamed package that inherits from a package-private class, for use by {@code
 * randoop.condition.InheritedPostconditionTest}.
 */
public class ChildInUnnamedPackage extends PublicMiddle {

  /** Creates a ChildInUnnamedPackage. */
  public ChildInUnnamedPackage() {}

  @Override
  public Integer m() {
    return 2;
  }
}
