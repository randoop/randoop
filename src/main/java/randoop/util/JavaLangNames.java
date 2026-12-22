package randoop.util;

import org.checkerframework.checker.signature.qual.ClassGetName;
import randoop.main.GenInputsAbstract;

/**
 * Names of classes in package {@code java.lang}, for use in the source code of a generated test.
 */
public final class JavaLangNames {

  /** Do not instantiate. */
  private JavaLangNames() {
    throw new UnsupportedOperationException("Do not instantiate");
  }

  /**
   * Returns a name that a generated test can use to refer to a class in package {@code java.lang}.
   * It is the simple name, unless the package of the generated test contains a class with that
   * simple name.
   *
   * @param c a top-level class in package {@code java.lang}
   * @return the simple or fully-qualified name of {@code c}
   */
  public static String nameInTest(Class<?> c) {
    return isShadowed(c.getSimpleName()) ? c.getCanonicalName() : c.getSimpleName();
  }

  /**
   * Returns true if the package of the generated tests contains a class with the given name.
   *
   * @param simpleName the simple name of a class in package {@code java.lang}
   * @return true if the package of the generated tests contains a class named {@code simpleName}
   */
  private static boolean isShadowed(String simpleName) {
    String packageName = GenInputsAbstract.junit_package_name;
    @SuppressWarnings("signature:assignment") // a package name, ".", and a simple class name
    @ClassGetName String className = packageName == null ? simpleName : packageName + "." + simpleName;
    try {
      Class.forName(className, false, JavaLangNames.class.getClassLoader());
      return true;
    } catch (ClassNotFoundException e) {
      return false;
    } catch (LinkageError e) {
      // The class exists, but it cannot be loaded.
      return true;
    }
  }
}
