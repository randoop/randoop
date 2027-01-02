package randoop.compile;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.security.ProtectionDomain;
import java.util.HashMap;
import java.util.Iterator;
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
    // A class cannot be defined before its superclass and its interfaces. Therefore, repeatedly try
    // to define every remaining class, until none remains or none can be defined.
    Map<String, byte[]> remaining = new HashMap<>(byteCodes);
    try {
      while (!remaining.isEmpty()) {
        boolean progress = false;
        Iterator<Map.Entry<String, byte[]>> iterator = remaining.entrySet().iterator();
        while (iterator.hasNext()) {
          Map.Entry<String, byte[]> entry = iterator.next();
          Class<?> c = defineIfPossible(neighbor, entry.getKey(), entry.getValue());
          if (c == null) {
            continue;
          }
          if (entry.getKey().equals(className)) {
            result = c;
          }
          iterator.remove();
          progress = true;
        }
        if (!progress) {
          Log.logPrintf(
              "Cannot define %s in the package of %s: cannot find a class that one of %s uses%n",
              className, neighbor, remaining.keySet());
          return null;
        }
      }
    } catch (ReflectiveOperationException e) {
      Log.logPrintf("Cannot define %s in the package of %s: %s%n", className, neighbor, e);
      return null;
    }
    return result;
  }

  /**
   * Defines a class in the run-time package of {@code neighbor}, unless a class that it depends on
   * is not yet defined.
   *
   * @param neighbor a class that is not an array class or a primitive type
   * @param className the binary name of the class to define
   * @param byteCode the byte code of the class to define
   * @return the new class, or null if it depends on a class that is not defined
   * @throws ReflectiveOperationException if the class cannot be defined for another reason
   */
  private static @Nullable Class<?> defineIfPossible(
      Class<?> neighbor, String className, byte[] byteCode) throws ReflectiveOperationException {
    try {
      return define(neighbor, className, byteCode);
    } catch (InvocationTargetException e) {
      if (!(e.getCause() instanceof NoClassDefFoundError)) {
        throw e;
      }
      // `Lookup.defineClass` might also link the class. If only linking failed, then the class is
      // defined, and defining it again would fail. The JVM links it again when it is first used.
      return findClass(neighbor, className);
    }
  }

  /**
   * Returns the class with the given name, according to the class loader of {@code neighbor}.
   *
   * @param neighbor a class
   * @param className the binary name of a class
   * @return the class named {@code className}, or null if it cannot be loaded
   */
  @SuppressWarnings("signature:argument") // the binary name of a non-array class
  private static @Nullable Class<?> findClass(Class<?> neighbor, String className) {
    try {
      return Class.forName(className, false, neighbor.getClassLoader());
    } catch (ClassNotFoundException | LinkageError e) {
      return null;
    }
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
