package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. A test renames each method {@code hyphen_name} to {@code
 * hyphen-name}, which is not a Java identifier.
 */
public class HHyphen extends HBase {
  @Override
  public Object h() {
    return "HHyphen";
  }

  public int usable() {
    return 1;
  }

  protected int hyphen_name() {
    return 2;
  }

  /** A test cannot name this class. */
  static class Nested extends HBase {
    @Override
    public Object h() {
      return "Nested";
    }

    public int hyphen_name() {
      return 3;
    }
  }
}
