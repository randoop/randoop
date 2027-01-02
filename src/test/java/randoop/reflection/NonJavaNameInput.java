package randoop.reflection;

/** Input classes for {@link NonJavaNameTest}, which renames some of their members. */
public class NonJavaNameInput {

  /** Input class whose methods and fields have unusual names. */
  public static class Members {
    public int hyphen_field = 1;
    public static int hyphen_static_field = 2;
    public int gotX = 3;
    public int acute = 4;
    public int ign__ = 10;

    public int hyphen_method() {
      return 5;
    }

    public static int hyphen_static_method() {
      return 6;
    }

    public int gotX() {
      return 7;
    }

    public int acute() {
      return 8;
    }

    public int ign__() {
      return 11;
    }

    public int usable() {
      return 9;
    }
  }

  /** Input enum whose constants have unusual names. */
  public enum Constants {
    hyphen_constant,
    gotX,
    acute,
    ign__,
    USABLE;

    public int hyphen_method() {
      return 1;
    }

    public int usable() {
      return 2;
    }

    public static Constants makeHyphen() {
      return hyphen_constant;
    }

    public static Constants makeUsable() {
      return USABLE;
    }

    public static Constants[] makeArray() {
      return new Constants[] {hyphen_constant, USABLE};
    }
  }
}
