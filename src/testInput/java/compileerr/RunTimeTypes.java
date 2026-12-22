package compileerr;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Iterator;
import java.util.List;
import java.util.function.Supplier;
import javax.xml.stream.XMLInputFactory;

/**
 * Input class for RandoopSystemTest.runRunTimeTypesTest. Each method whose name starts with "get"
 * returns a value whose run-time type differs from its declared type. Source code outside this
 * package cannot name most of the run-time types. A test can call a method whose name starts with
 * "got" only by casting the result of a "get" method to its run-time type.
 */
public class RunTimeTypes {

  // The run-time type is nameable, so a test should contain a cast to it.

  public static Object getBitSet() {
    return new BitSet();
  }

  public static void takesBitSet(BitSet bits) {
    if (bits != null) {
      gotBitSet();
    }
  }

  private static void gotBitSet() {}

  public static Object getVisible() {
    return new Visible();
  }

  public static void takesVisible(Visible visible) {
    if (visible != null) {
      gotVisible();
    }
  }

  private static void gotVisible() {}

  public static Object getVisibleArray() {
    return new Visible[0][0];
  }

  public static void takesVisibleArray(Visible[][] array) {
    if (array != null) {
      gotVisibleArray();
    }
  }

  private static void gotVisibleArray() {}

  // The run-time type is not nameable.

  /** The class is public, but its module does not export its package. */
  public static Object getUnexported() {
    return StandardCharsets.UTF_8;
  }

  /** The Java 8 compiler hides the class. Later versions do not export the package. */
  public static Object getHiddenByCompiler() {
    return XMLInputFactory.newInstance();
  }

  /** The element type is not nameable. */
  public static Object getUnexportedArray() {
    Object charset = StandardCharsets.UTF_8;
    return Array.newInstance(charset.getClass(), 1);
  }

  /** The class is a private member of a generic class. */
  public static Iterator<String> getIterator() {
    return new ArrayList<String>().iterator();
  }

  /** Only a test in the unnamed package can name the class. */
  public static Object getUnnamedPackage() throws ReflectiveOperationException {
    return Class.forName("ClassInDefaultPackage").getDeclaredConstructor(int.class).newInstance(3);
  }

  /** The class was created at run time. */
  public static Object getProxy() {
    return PackagePrivate.newProxy();
  }

  public static Object getPrivate() {
    return new Priv();
  }

  public static Object getPrivateArray() {
    return new Priv[1][1];
  }

  /** The class is public, but its enclosing class is private. */
  public static Object getMemberOfPrivate() {
    return new Priv.PublicMember();
  }

  public static Object getPackagePrivate() {
    return new PackagePrivate();
  }

  static void takesPackagePrivate(PackagePrivate packagePrivate) {
    if (packagePrivate != null) {
      gotPackagePrivate();
    }
  }

  private static void gotPackagePrivate() {}

  public static Object getLocal() {
    class Local {}
    return new Local();
  }

  public static Object getLocalArray() {
    class Local {}
    return new Local[1];
  }

  public static Object getAnonymous() {
    return new Object() {};
  }

  public static Supplier<String> getLambda() {
    return PackagePrivate.newLambda();
  }

  // The run-time type is generic, so its type arguments are not known.

  public static Object getGeneric() {
    return new ArrayList<String>();
  }

  public static Object getGenericArray() {
    return new ArrayList<?>[1];
  }

  /** The class declares no type parameters, but its enclosing class does. */
  public static Object getMemberOfGeneric() {
    return new GenericOuter<String>().new Inner();
  }

  /** A class that a test can name but cannot instantiate. */
  public static class Visible {
    /** Creates a Visible. This is private so that a test must get a Visible from a cast. */
    private Visible() {}
  }

  private static class Priv {
    public static class PublicMember {}
  }

  /** A generic class that a test can name. */
  public static class GenericOuter<T> {
    public T element;

    private GenericOuter() {}

    /** An inner class that declares no type parameters. */
    public class Inner {
      private Inner() {}
    }
  }
}

/** A class that only a test in this package can name. */
class PackagePrivate {
  PackagePrivate() {}

  static Object newProxy() {
    return Proxy.newProxyInstance(
        RunTimeTypes.class.getClassLoader(),
        new Class<?>[] {Runnable.class},
        (proxy, method, args) -> {
          switch (method.getName()) {
            case "equals":
              return proxy == args[0];
            case "hashCode":
              return 22;
            case "toString":
              return "proxy";
            default:
              return null;
          }
        });
  }

  static Supplier<String> newLambda() {
    return () -> "lambda";
  }
}
