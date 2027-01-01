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

  /** A package-private class, some of whose methods have a type argument that cannot be loaded. */
  static class UnloadableArgumentBase {
    public int count(List<MissingTypesChild> list) {
      return 0;
    }

    public List<MissingTypesChild> list() {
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

  /**
   * A package-private class that declares overloaded methods, and one of whose methods has a missing
   * parameter type.
   */
  static class OverloadedBase {
    public <T> String overloaded(T x) {
      return "generic";
    }

    public String overloaded(Integer x) {
      return "integer";
    }

    private void privateMethod(Missing m) {}
  }

  /** Has bridge methods that expose the methods named {@code overloaded}. */
  public static class OverloadedBaseChild extends OverloadedBase {}

  /** A generic class, one of whose methods has a missing parameter type. */
  public static class Generic<T> {
    public T get() {
      return null;
    }

    private void privateMethod(Missing m) {}
  }

  /** A package-private class, one of whose methods has a missing type argument. */
  static class AddBase {
    public void add(Object x, List<Missing> list) {}
  }

  /** Has a bridge method that exposes {@code add(Object, List)}, which this class overloads. */
  public static class AddChild extends AddBase {
    public void add(String x, List<Missing> list) {}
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

  /** The return type of an enum constant's method has a type argument that the JVM cannot load. */
  public enum UnloadableOverride {
    CONSTANT {
      @Override
      public List<MissingTypesChild> get() {
        return null;
      }
    };

    public List<?> get() {
      return null;
    }
  }
}

/**
 * A class whose superclass is missing, so the JVM cannot load the class. If this class were nested
 * in {@link MissingTypes}, then Java 8 and Java 11 could not determine the declaring class of any
 * other nested class.
 */
class MissingTypesChild extends MissingTypes.Missing {}
