package compileerr;

import java.util.List;

/** Classes that mention a class that a test makes unavailable at run time. */
public class MissingTypes {

  /** The class that a test makes unavailable. */
  public static class Missing {}

  /** A public class, one of whose methods has a missing parameter type. */
  public static class PublicBase {
    public Object value() {
      return "base";
    }

    private void privateMethod(Missing m) {}
  }

  /** Overrides {@code value()}, so javac creates the bridge method {@code Object value()}. */
  public static class PublicBaseChild extends PublicBase {
    @Override
    public String value() {
      return "child";
    }
  }

  /** A package-private class, one of whose methods has a missing type argument. */
  static class MissingArgumentBase {
    public int count(List<Missing> list) {
      return 0;
    }
  }

  /** Has a bridge method that exposes {@code count(List<Missing>)}. */
  public static class MissingArgumentChild extends MissingArgumentBase {}

  /** A class that cannot be loaded, because its superclass is missing. */
  public static class MissingSub extends Missing {}

  /** A package-private class, some of whose methods have a type argument that cannot be loaded. */
  static class UnloadableArgumentBase {
    public int count(List<MissingSub> list) {
      return 0;
    }

    public List<MissingSub> list() {
      return null;
    }
  }

  /** Has bridge methods that expose the methods of {@code UnloadableArgumentBase}. */
  public static class UnloadableArgumentChild extends UnloadableArgumentBase {
    public String own() {
      return "own";
    }
  }

  /** A package-private class, one of whose methods has a missing parameter type. */
  static class HiddenBase {
    public String inherited() {
      return "inherited";
    }

    private void privateMethod(Missing m) {}
  }

  /** Has a bridge method that exposes {@code inherited()}. */
  public static class HiddenBaseChild extends HiddenBase {
    public String own() {
      return "own";
    }
  }

  /** The return type of an enum constant's method has a missing type argument. */
  public enum MissingOverride {
    CONSTANT {
      @Override
      public List<Missing> get() {
        return null;
      }
    };

    public List<?> get() {
      return null;
    }
  }
}
