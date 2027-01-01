package randoop.reflection;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.types.ArrayType;
import randoop.types.ClassOrInterfaceType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceBound;
import randoop.types.ReferenceType;
import randoop.types.Type;
import randoop.types.TypeArgument;
import randoop.types.WildcardArgument;

/** Interface for predicates that check whether a class or class member is considered accessible. */
public abstract class AccessibilityPredicate {

  /** A predicate that returns true for public elements, for tests in the unnamed package. */
  public static AccessibilityPredicate IS_PUBLIC = new PublicAccessibilityPredicate("");

  /** A predicate that returns true for non-private elements. */
  public static AccessibilityPredicate IS_NOT_PRIVATE = new NotPrivateAccessibilityPredicate();

  /** A predicate that always returns true. */
  public static AccessibilityPredicate IS_ANY = new AnyAccessibilityPredicate();

  /** The method {@code Class.getModule()}, or null under Java 8, which has no modules. */
  private static final @Nullable Method GET_MODULE;

  static {
    Method getModule = null;
    try {
      getModule = Class.class.getMethod("getModule");
    } catch (NoSuchMethodException e) {
      // This is Java 8.
    }
    GET_MODULE = getModule;
  }

  /**
   * Maps each named module to the packages that it exports to every module. Caches the result of
   * {@link #exportedPackages}.
   */
  private static final Map<Object, Set<String>> exportedPackagesCache = new ConcurrentHashMap<>();

  /**
   * Under Java 8, finds the JDK classes that the compiler can find; null if there is no compiler.
   * Null under other versions of Java.
   */
  @SuppressWarnings("resourceleak:required.method.not.called") // in use until Randoop exits
  private static final @Nullable JavaFileManager JAVA_8_FILE_MANAGER = createJava8FileManager();

  /** Under Java 8, caches the result of {@link #isVisibleToJava8Compiler}. */
  private static final Map<Class<?>, Boolean> visibleToJava8Compiler = new ConcurrentHashMap<>();

  /**
   * Returns a new file manager of the Java 8 compiler.
   *
   * @return a new file manager of the Java 8 compiler, or null if there is no compiler or if this
   *     is not Java 8
   */
  private static @Nullable JavaFileManager createJava8FileManager() {
    JavaCompiler compiler = GET_MODULE == null ? ToolProvider.getSystemJavaCompiler() : null;
    return compiler == null ? null : compiler.getStandardFileManager(null, null, null);
  }

  /**
   * Returns a predicate that returns true for public elements that a test in the given package can
   * name.
   *
   * @param packageName the name of the package that contains the tests; the empty string for the
   *     unnamed package
   * @return a predicate that returns true for public elements that a test in {@code packageName}
   *     can name
   */
  public static AccessibilityPredicate isPublicFrom(String packageName) {
    return new PublicAccessibilityPredicate(packageName);
  }

  /**
   * Returns a predicate that is true of each element that the generated tests can access. It
   * depends on {@link GenInputsAbstract#junit_package_name} and {@link
   * GenInputsAbstract#only_test_public_members}.
   *
   * @return the predicate for elements that the generated tests can access
   */
  public static AccessibilityPredicate forGeneratedTests() {
    String packageName = GenInputsAbstract.junit_package_name;
    if (packageName == null) {
      return IS_PUBLIC;
    }
    return GenInputsAbstract.only_test_public_members
        ? isPublicFrom(packageName)
        : new PackageAccessibilityPredicate(packageName);
  }

  /** Creates an AccessibilityPredicate. */
  public AccessibilityPredicate() {}

  /**
   * Returns true if source code in the package {@code packageName} of the unnamed module can name a
   * class that is not an array class, ignoring the access modifiers of the class itself. Each
   * generated test is in the unnamed module. For a member class, returns true if this predicate
   * considers the declaring class accessible. For any other class, returns false in these cases:
   *
   * <ul>
   *   <li>The class is a local class or an anonymous class.
   *   <li>The class is hidden, such as the class of a lambda. A hidden class exists only at run
   *       time.
   *   <li>The module of the class does not export the package of the class to every module. For
   *       example, {@code sun.nio.cs.UTF_8} is public, but its module does not export its package.
   *   <li>The compiler hides the class. This occurs only under Java 8.
   *   <li>The class is in the unnamed package, but {@code packageName} is a named package.
   * </ul>
   *
   * <p>Also returns false if a class that encloses the class is absent at run time.
   *
   * @param c a class that is not an array class
   * @param packageName the name of the package that contains the source code; the empty string for
   *     the unnamed package
   * @return true if source code in {@code packageName} can name {@code c}
   */
  final boolean isNameableFrom(Class<?> c, String packageName) {
    if (c.isPrimitive()) {
      return true;
    }
    try {
      Class<?> declaringClass = c.getDeclaringClass();
      if (declaringClass != null) {
        return isAccessible(declaringClass);
      }
      if (c.getEnclosingClass() != null) {
        // The class is local or anonymous, because it has an enclosing class but is not a member.
        return false;
      }
    } catch (LinkageError e) {
      // A class that encloses c is absent at run time.
      return false;
    }
    if (c.getName().indexOf('/') != -1) {
      // The class is hidden.  Java 8 lacks method Class.isHidden(), but in every version of Java,
      // the name of such a class contains a slash, as in "p.C$$Lambda/0x00007f1234567890".
      return false;
    }
    if (c.getName().indexOf('.') == -1) {
      return packageName.isEmpty();
    }
    return GET_MODULE == null ? isVisibleToJava8Compiler(c) : isExported(c);
  }

  /**
   * Returns true if the module of a class exports the package of the class to every module.
   *
   * <p>This method uses the declaration of the module, as the compiler does. It does not call
   * {@code Module.isExported(String)}, which also returns true for a package that the module opens
   * but does not export. The compiler rejects a reference to a class in such a package.
   *
   * <p>This method ignores an export to only the unnamed module, such as one that the user requests
   * with {@code --add-exports java.base/sun.nio.cs=ALL-UNNAMED}. Under Java 9-16, {@code
   * --illegal-access=permit} makes the JVM, but not the compiler, export many JDK-internal packages
   * to the unnamed module.
   *
   * @param c a class that is not in the unnamed package
   * @return true if the module of {@code c} exports the package of {@code c} to every module
   */
  @RequiresNonNull("GET_MODULE")
  private static boolean isExported(Class<?> c) {
    try {
      @SuppressWarnings("nullness:assignment") // Class.getModule() never returns null
      @NonNull Object module = GET_MODULE.invoke(c);
      Set<String> exportedPackages = exportedPackagesCache.get(module);
      if (exportedPackages == null) {
        Object descriptor = invokeGetter(module, "getDescriptor");
        if (descriptor == null) {
          // The unnamed module exports all its packages.
          return true;
        }
        exportedPackages = exportedPackages(descriptor);
        exportedPackagesCache.put(module, exportedPackages);
      }
      String className = c.getName();
      return exportedPackages.contains(className.substring(0, className.lastIndexOf('.')));
    } catch (ReflectiveOperationException e) {
      throw new RandoopBug("Cannot determine whether a module exports " + c, e);
    }
  }

  /**
   * Returns the names of the packages that a named module exports to every module.
   *
   * @param descriptor the {@code ModuleDescriptor} of a named module
   * @return the names of the packages that the module exports to every module
   * @throws ReflectiveOperationException if a method of {@code ModuleDescriptor} cannot be called
   */
  private static Set<String> exportedPackages(Object descriptor)
      throws ReflectiveOperationException {
    Set<String> result = new HashSet<>();
    if (Boolean.TRUE.equals(invokeGetter(descriptor, "isAutomatic"))) {
      // An automatic module exports all its packages, but its descriptor lists no exports.
      for (Object packageName : invokeSetGetter(descriptor, "packages")) {
        result.add((String) packageName);
      }
      return result;
    }
    for (Object export : invokeSetGetter(descriptor, "exports")) {
      if (Boolean.FALSE.equals(invokeGetter(export, "isQualified"))) {
        @SuppressWarnings("nullness:assignment") // Exports.source() never returns null
        @NonNull String packageName = (String) invokeGetter(export, "source");
        result.add(packageName);
      }
    }
    return result;
  }

  /**
   * Calls a public method that has no formal parameters. Randoop calls the methods of the module
   * API reflectively, because Java 8 lacks them.
   *
   * @param receiver the receiver, whose class is public
   * @param methodName the name of the method
   * @return the result of the method
   * @throws ReflectiveOperationException if the method cannot be called
   */
  private static @Nullable Object invokeGetter(Object receiver, String methodName)
      throws ReflectiveOperationException {
    return receiver.getClass().getMethod(methodName).invoke(receiver);
  }

  /**
   * Calls a public method that has no formal parameters and that returns a non-null set of non-null
   * elements.
   *
   * @param receiver the receiver, whose class is public
   * @param methodName the name of the method
   * @return the result of the method
   * @throws ReflectiveOperationException if the method cannot be called
   */
  @SuppressWarnings({"unchecked", "nullness:return"}) // see method documentation
  private static Set<Object> invokeSetGetter(Object receiver, String methodName)
      throws ReflectiveOperationException {
    return (Set<Object>) invokeGetter(receiver, methodName);
  }

  /**
   * Returns true unless the class is a JDK class that the Java 8 compiler hides, such as {@code
   * com.sun.xml.internal.stream.XMLInputFactoryImpl}. The compiler reads the JDK classes from file
   * {@code ct.sym}, which omits some of the classes that exist at run time. Call this method only
   * under Java 8.
   *
   * @param c a class
   * @return false if {@code c} is a JDK class that the compiler hides
   */
  private static boolean isVisibleToJava8Compiler(Class<?> c) {
    ClassLoader loader = c.getClassLoader();
    // Identify the extension class loader by its class.  It is not necessarily the parent of the
    // system class loader, because the user can set property `java.system.class.loader`.
    boolean isJdkClass =
        loader == null || loader.getClass().getName().equals("sun.misc.Launcher$ExtClassLoader");
    JavaFileManager fileManager = JAVA_8_FILE_MANAGER;
    if (!isJdkClass || fileManager == null) {
      return true;
    }
    return visibleToJava8Compiler.computeIfAbsent(
        c,
        __ -> {
          try {
            return fileManager.getJavaFileForInput(
                    StandardLocation.PLATFORM_CLASS_PATH, c.getName(), JavaFileObject.Kind.CLASS)
                != null;
          } catch (IOException e) {
            throw new RandoopBug("Cannot determine whether the compiler hides " + c, e);
          }
        });
  }

  /**
   * Returns true if this AccessibilityPredicate considers a {@link Class} accessible. Except for
   * {@link #IS_ANY}, no predicate considers a class accessible if a generated test cannot name the
   * class because of its module or package, or because the class is a local class, an anonymous
   * class, a hidden class, or a member of such a class.
   *
   * <p>An array class is accessible if and only if its element class is accessible. (Reflection
   * reports that an array class has no declaring class and no package.)
   *
   * @param c the class object to check
   * @return true if this considers the class to be accessible
   */
  public abstract boolean isAccessible(Class<?> c);

  /**
   * Returns true if this AccessibilityPredicate considers a {@link Method} or {@link Constructor}
   * accessible. Does not test the accessibility of the containing class.
   *
   * @param e the method/constructor object to check
   * @return true if this considers the method/constructor to be accessible
   */
  public abstract boolean isAccessible(Executable e);

  /**
   * Returns true if this AccessibilityPredicate considers a {@link Field} accessible. Does not test
   * the accessibility of the containing class.
   *
   * @param f the field object to check
   * @return true if this considers the field to be accessible
   */
  public abstract boolean isAccessible(Field f);

  /**
   * Returns true if this AccessibilityPredicate considers accessible every class that a {@link
   * Type} mentions, so that a generated test can name the type. The classes that a type mentions
   * include those in an array element type, a type argument, a wildcard bound, and an enclosing
   * type. For example, if {@code Hidden} is not accessible, then neither are {@code Hidden[]},
   * {@code List<? extends Hidden>}, and {@code Outer<Hidden>.Inner}.
   *
   * <p>A type variable is accessible even if its bound mentions an inaccessible class. An
   * accessible type can instantiate the type variable, and a test that names that type does not
   * name the bound.
   *
   * @param type the type to check
   * @return true if this considers every class that {@code type} mentions to be accessible
   */
  public boolean isAccessible(Type type) {
    if (type.isArray()) {
      return isAccessible(((ArrayType) type).getComponentType());
    }
    if (type.isVariable() || type.equals(JavaTypes.NULL_TYPE)) {
      return true;
    }
    if (type instanceof ClassOrInterfaceType) {
      for (TypeArgument argument : ((ClassOrInterfaceType) type).getTypeArgumentsWithEnclosing()) {
        if (!isAccessible(argument)) {
          return false;
        }
      }
    }
    return isAccessible(type.getRuntimeClass());
  }

  /**
   * Returns true if this AccessibilityPredicate considers accessible every class that a type
   * argument mentions, so that a generated test can name the type argument.
   *
   * @param argument the type argument to check
   * @return true if this considers every class that {@code argument} mentions to be accessible
   */
  public boolean isAccessible(TypeArgument argument) {
    if (argument instanceof WildcardArgument) {
      ReferenceType boundType =
          ReferenceBound.asReferenceType(((WildcardArgument) argument).getTypeBound());
      // The bound of a wildcard is a single type, so it always has a reference type.
      return boundType != null && isAccessible(boundType);
    }
    return isAccessible(((ReferenceArgument) argument).getReferenceType());
  }

  /** AnyAccessibilityPredicate is an {@link AccessibilityPredicate} that always returns true. */
  private static final class AnyAccessibilityPredicate extends AccessibilityPredicate {

    /** Creates a new AnyAccessibilityPredicate. */
    private AnyAccessibilityPredicate() {
      super();
    }

    /**
     * {@inheritDoc}
     *
     * @return true
     */
    @Override
    public boolean isAccessible(Class<?> c) {
      return true;
    }

    /**
     * {@inheritDoc}
     *
     * @return true
     */
    @Override
    public boolean isAccessible(Executable e) {
      return true;
    }

    /**
     * {@inheritDoc}
     *
     * @return true
     */
    @Override
    public boolean isAccessible(Field f) {
      return true;
    }

    /**
     * {@inheritDoc}
     *
     * <p>This implementation does not read the declaration of any class that {@code type} mentions,
     * because reflection throws an exception if the declaration mentions a type that is absent at
     * run time.
     *
     * @return true
     */
    @Override
    public boolean isAccessible(Type type) {
      return true;
    }

    @Override
    public String toString() {
      return "AnyAccessibilityPredicate";
    }
  }

  /**
   * PublicAccessibilityPredicate is an {@link AccessibilityPredicate} that returns true in the case
   * that the class/method/constructor/field is public.
   */
  private static final class PublicAccessibilityPredicate extends AccessibilityPredicate {

    /**
     * The name of the package that contains the tests; the empty string for the unnamed package.
     */
    private final String packageName;

    /**
     * Creates a new PublicAccessibilityPredicate.
     *
     * @param packageName the name of the package that contains the tests; the empty string for the
     *     unnamed package
     */
    private PublicAccessibilityPredicate(String packageName) {
      super();
      this.packageName = packageName;
    }

    /**
     * {@inheritDoc}
     *
     * @return true if class is declared public, false otherwise
     */
    @Override
    public boolean isAccessible(Class<?> c) {
      if (c.isArray()) {
        return isAccessible(c.getComponentType());
      }
      return isNameableFrom(c, packageName)
          && isAccessible(c.getModifiers() & Modifier.classModifiers());
    }

    /**
     * {@inheritDoc}
     *
     * @return true if method/constructor is declared public, false otherwise
     */
    @Override
    public boolean isAccessible(Executable e) {
      return isAccessible(e.getModifiers());
    }

    /**
     * {@inheritDoc}
     *
     * @return true if field is declared public, false otherwise
     */
    @Override
    public boolean isAccessible(Field f) {
      return isAccessible(f.getModifiers() & Modifier.fieldModifiers());
    }

    /**
     * Returns true if the provided modifiers indicate public bit is set.
     *
     * @param mods Java modifier bits
     * @return true if the public bit is set
     */
    private boolean isAccessible(int mods) {
      return Modifier.isPublic(mods);
    }

    @Override
    public String toString() {
      return "PublicAccessibilityPredicate";
    }
  }

  /**
   * A predicate that tests for accessibility of a class, method, constructor, or field relative to
   * a particular package.
   *
   * <ul>
   *   <li>A top-level class is accessible from the package if it is public, or if it is
   *       package-private in the given package.
   *   <li>An element is accessible from the package if it is either public, or, if in the same
   *       package, then not private.
   * </ul>
   *
   * <p>The predicate is used to determine what can be accessed from a Randoop-generated JUnit test
   * in the given package. So, this class does not implement Java's full accessibility rules; those
   * for subclasses and default-accessibility are not relevant to this predicate.
   */
  public static final class PackageAccessibilityPredicate extends AccessibilityPredicate {

    /** The package name from which to test accessibility of elements. */
    private final String packageName;

    /**
     * Create a predicate that tests accessibility. Class members must either be public, or
     * accessible relative to the given package {@code packageName}.
     *
     * @param packageName the package to use for package accessibility test
     */
    public PackageAccessibilityPredicate(String packageName) {
      super();
      this.packageName = packageName;
    }

    /**
     * {@inheritDoc}
     *
     * @return true if class is public or package private in {@code packageName}, false otherwise
     */
    @Override
    public boolean isAccessible(Class<?> c) {
      if (c.isArray()) {
        return isAccessible(c.getComponentType());
      }
      return isNameableFrom(c, packageName)
          && isAccessible(c.getModifiers() & Modifier.classModifiers(), c.getPackage());
    }

    /**
     * {@inheritDoc}
     *
     * @return true if method/constructor is public or a member of a class in {@code packageName}
     *     and not private, false otherwise
     */
    @Override
    public boolean isAccessible(Executable e) {
      int mods = e.getModifiers();
      return isAccessible(mods, e.getDeclaringClass().getPackage());
    }

    /**
     * {@inheritDoc}
     *
     * @return true if field is public or member of a class in {@code packageName} and not private,
     *     false otherwise
     */
    @Override
    public boolean isAccessible(Field f) {
      int mods = f.getModifiers() & Modifier.fieldModifiers();
      return isAccessible(mods, f.getDeclaringClass().getPackage());
    }

    /**
     * Test accessibility as indicated by the modifier bit string and/or package.
     *
     * @param mods the modifier bit string
     * @param otherPackage the package to test for relative accessibility, or null for the unnamed
     *     package
     * @return true if public set in modifiers or if otherPackage is the same as packageName and
     *     private is not set in modifiers, false otherwise
     */
    private boolean isAccessible(int mods, @Nullable Package otherPackage) {
      String otherPackageName = (otherPackage == null) ? "" : otherPackage.getName();
      return Modifier.isPublic(mods)
          || (packageName.equals(otherPackageName) && !Modifier.isPrivate(mods));
    }

    @Override
    public String toString() {
      return "PackageAccessibilityPredicate(" + packageName + ")";
    }
  }

  /**
   * NotPrivateAccessibilityPredicate is an {@link AccessibilityPredicate} that returns true in the
   * case that the class/method/constructor/field is not declared to be private.
   */
  private static final class NotPrivateAccessibilityPredicate extends AccessibilityPredicate {

    /** Creates a new NotPrivateAccessibilityPredicate. */
    private NotPrivateAccessibilityPredicate() {
      super();
    }

    /**
     * {@inheritDoc}
     *
     * @return true if the class access modifier is not private, and false, otherwise
     */
    @Override
    public boolean isAccessible(Class<?> c) {
      if (c.isArray()) {
        return isAccessible(c.getComponentType());
      }
      return isNameableFrom(c, "") && isAccessible(c.getModifiers() & Modifier.classModifiers());
    }

    /**
     * {@inheritDoc}
     *
     * @return true if the method/constructor access modifier is not private, and false, otherwise
     */
    @Override
    public boolean isAccessible(Executable e) {
      return isAccessible(e.getModifiers());
    }

    /**
     * {@inheritDoc}
     *
     * @return true if the field access modifier is not private, and false, otherwise
     */
    @Override
    public boolean isAccessible(Field f) {
      return isAccessible(f.getModifiers() & Modifier.fieldModifiers());
    }

    /**
     * Returns true if the {@link java.lang.reflect.Modifier Modifier} value does not have private
     * set.
     *
     * @param mods the modifiers value
     * @return true if the private bit is not set, false otherwise
     */
    private boolean isAccessible(int mods) {
      return !Modifier.isPrivate(mods);
    }

    @Override
    public String toString() {
      return "NotPrivateAccessibilityPredicate";
    }
  }
}
