package randoop.compile;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.security.ProtectionDomain;
import java.util.Map;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.util.Log;

/**
 * Defines classes in the run-time package of an existing class.
 *
 * <p>A run-time package is determined by a package name and a class loader. Code can access a
 * package-private class only from the same run-time package, so it is not sufficient for the code
 * to be in a package of the same name.
 */
public final class PackageClassDefiner {

  /** Do not instantiate. */
  private PackageClassDefiner() {
    throw new Error("Do not instantiate");
  }

  /** The method {@code MethodHandles.privateLookupIn}, or null under Java 8, which lacks it. */
  private static final @Nullable Method PRIVATE_LOOKUP_IN = findPrivateLookupIn();

  /**
   * Returns the method {@code MethodHandles.privateLookupIn}.
   *
   * @return the method {@code MethodHandles.privateLookupIn}, or null under Java 8
   */
  private static @Nullable Method findPrivateLookupIn() {
    try {
      return MethodHandles.class.getMethod(
          "privateLookupIn", Class.class, MethodHandles.Lookup.class);
    } catch (NoSuchMethodException e) {
      // This is Java 8.
      return null;
    }
  }

  /**
   * Returns true if Randoop is permitted to define a class in the run-time package of {@code
   * neighbor}. Returns false for a class of the JDK.
   *
   * @param neighbor a class that is not an array class or a primitive type
   * @return true if Randoop can define a class in the run-time package of {@code neighbor}
   */
  @SuppressWarnings("nullness:argument") // a static method's receiver is null
  public static boolean canDefine(Class<?> neighbor) {
    if (neighbor.getClassLoader() == null) {
      return false;
    }
    if (PRIVATE_LOOKUP_IN == null) {
      return true;
    }
    try {
      PRIVATE_LOOKUP_IN.invoke(null, neighbor, MethodHandles.lookup());
      return true;
    } catch (ReflectiveOperationException e) {
      // The module of `neighbor` does not open its package to Randoop.
      return false;
    }
  }

  /**
   * Defines classes in the run-time package of {@code neighbor}.
   *
   * @param neighbor a class that is not an array class or a primitive type
   * @param byteCodes the byte code of each class, indexed by the binary name of the class; each
   *     class is in the package of {@code neighbor}, and no class of that name exists
   * @param className the binary name of the class to return; a key in {@code byteCodes}
   * @return the class named {@code className}, or null if the classes cannot be defined
   */
  /*package*/ static @Nullable Class<?> define(
      Class<?> neighbor, Map<String, byte[]> byteCodes, String className) {
    if (!canDefine(neighbor)) {
      return null;
    }
    Class<?> result = null;
    try {
      for (Map.Entry<String, byte[]> entry : byteCodes.entrySet()) {
        Class<?> c = define(neighbor, entry.getKey(), entry.getValue());
        if (entry.getKey().equals(className)) {
          result = c;
        }
      }
    } catch (ReflectiveOperationException e) {
      Log.logPrintf("Cannot define %s in the package of %s: %s%n", className, neighbor, e);
      return null;
    }
    return result;
  }

  /**
   * Defines a class in the run-time package of {@code neighbor}.
   *
   * @param neighbor a class that is not an array class or a primitive type
   * @param className the binary name of the class to define
   * @param byteCode the byte code of the class to define
   * @return the new class
   * @throws ReflectiveOperationException if the class cannot be defined
   */
  @SuppressWarnings("nullness") // the reflective calls do not return null
  private static Class<?> define(Class<?> neighbor, String className, byte[] byteCode)
      throws ReflectiveOperationException {
    if (PRIVATE_LOOKUP_IN != null) {
      Object lookup = PRIVATE_LOOKUP_IN.invoke(null, neighbor, MethodHandles.lookup());
      Method defineClass = MethodHandles.Lookup.class.getMethod("defineClass", byte[].class);
      return (Class<?>) defineClass.invoke(lookup, (Object) byteCode);
    }
    Method defineClass =
        ClassLoader.class.getDeclaredMethod(
            "defineClass",
            String.class,
            byte[].class,
            int.class,
            int.class,
            ProtectionDomain.class);
    defineClass.setAccessible(true);
    return (Class<?>)
        defineClass.invoke(
            neighbor.getClassLoader(),
            className,
            byteCode,
            0,
            byteCode.length,
            neighbor.getProtectionDomain());
  }
}
