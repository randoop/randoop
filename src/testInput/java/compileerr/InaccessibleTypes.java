package compileerr;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Input class for RandoopSystemTest.runInaccessibleTypesTest. A public class whose public members
 * mention types that a test in another package cannot name.
 */
public class InaccessibleTypes {

  /** A type that no other class can name. */
  private static class Priv {}

  /** An accessible subclass of an inaccessible class. */
  public static class PrivSub extends Priv {}

  /** A field whose type is inaccessible. */
  public Priv privField = new Priv();

  /** A field whose type argument is inaccessible. */
  public static List<Priv> privList = new ArrayList<>();

  public InaccessibleTypes() {}

  /** The bound of the wildcard in the return type is inaccessible. */
  public List<? extends Priv> getPrivs() {
    return new ArrayList<>();
  }

  /** The bound of the wildcard in the parameter type is inaccessible. */
  public int countPrivs(List<? super Priv> privs) {
    return privs == null ? 0 : privs.size();
  }

  /** Any type argument for {@code T} is an accessible type. */
  public static <T> List<T> listOf(T element) {
    List<T> result = new ArrayList<>();
    result.add(element);
    return result;
  }

  /** A type argument for {@code K} or {@code V} must not be {@code Priv}. */
  public static <K, V> int sizeOf(Map<K, V> map) {
    return map.size();
  }

  /** An accessible class that inherits methods whose instantiated types are inaccessible. */
  public static class PrivMap extends HashMap<Priv, Priv> {
    private static final long serialVersionUID = 0;

    public PrivMap() {}
  }

  /** An accessible class whose field has a type whose erasure is inaccessible. */
  public static class PrivBound<T extends Priv> {
    public T bounded;
  }

  /** An accessible class that inherits a field whose instantiated type is accessible. */
  public static class PrivBoundSub extends PrivBound<PrivSub> {
    public PrivBoundSub() {
      bounded = new PrivSub();
    }
  }

  /** An accessible class that inherits accessible members from an inaccessible class. */
  public static class Sub extends InaccessibleClass {
    public Sub() {}
  }

  /** An accessible class that inherits accessible members from an inaccessible generic class. */
  public static class StringSub extends InaccessibleGeneric<String> {
    public StringSub() {
      element = "element";
    }
  }

  /** An accessible generic class that inherits from an inaccessible generic class. */
  public static class GenericSub<U> extends InaccessibleGeneric<U> {
    public GenericSub(U element) {
      this.element = element;
    }
  }

  /** An accessible class that inherits fields from a raw inaccessible class. */
  @SuppressWarnings({"rawtypes", "unchecked"}) // test input
  public static class RawSub extends InaccessibleFields {
    public RawSub() {
      element = "element";
      elements = new ArrayList();
    }

    public int ownMethod() {
      return 88;
    }
  }
}

/** A generic class that is not accessible outside this package and that declares no methods. */
class InaccessibleFields<T> {
  public int count = 99;
  public T element;
  public List<T> elements;
}

/** An enum that is not accessible outside this package. */
enum InaccessibleEnum {
  ONE,
  TWO {
    @Override
    public int value() {
      return 2;
    }
  };

  public int value() {
    return 1;
  }
}

/** A class that is not accessible outside this package, but that has an accessible subclass. */
class InaccessibleClass {
  /** A static field that source code can use through {@link InaccessibleTypes.Sub}. */
  public static int staticField = 22;

  /** An instance field that source code can use through {@link InaccessibleTypes.Sub}. */
  public int instanceField = 33;

  InaccessibleClass() {}

  public static int staticMethod() {
    return 44;
  }

  /** The compiler creates no bridge method for a final method. */
  public final int finalMethod() {
    return 55;
  }
}

/** A class that is not accessible outside this package and has no accessible subclass. */
class InaccessibleUtilities {
  private InaccessibleUtilities() {}

  public static int utility() {
    return 66;
  }
}

/** A generic class that is not accessible outside this package. */
class InaccessibleGeneric<T> {
  public T element;

  InaccessibleGeneric() {}

  public static int genericStaticMethod() {
    return 77;
  }

  public final T getElement() {
    return element;
  }

  public final int countElements(List<T> elements) {
    return elements == null ? 0 : elements.size();
  }
}
