package randoop.reflection;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import org.checkerframework.checker.nullness.qual.Nullable;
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

  /** A predicate that returns true for public elements. */
  public static AccessibilityPredicate IS_PUBLIC = new PublicAccessibilityPredicate();

  /** A predicate that returns true for non-private elements. */
  public static AccessibilityPredicate IS_NOT_PRIVATE = new NotPrivateAccessibilityPredicate();

  /** A predicate that always returns true. */
  public static AccessibilityPredicate IS_ANY = new AnyAccessibilityPredicate();

  /** The method {@code Class.getModule()}, or null under Java 8, which has no modules. */
  private static final @Nullable Method GET_MODULE;

  /** The method {@code Module.isExported(String)}, or null under Java 8, which has no modules. */
  private static final @Nullable Method IS_EXPORTED;

  static {
    Method getModule = null;
    Method isExported = null;
    try {
      getModule = Class.class.getMethod("getModule");
      isExported = getModule.getReturnType().getMethod("isExported", String.class);
    } catch (NoSuchMethodException e) {
      // This is Java 8.
    }
    GET_MODULE = getModule;
    IS_EXPORTED = isExported;
  }

  /** Creates an AccessibilityPredicate. */
  public AccessibilityPredicate() {}

  /**
   * Returns true if the module of a class exports the package of the class to every module. A
   * generated test is in the unnamed module, so it cannot name a class in any other package. For
   * example, {@code sun.nio.cs.UTF_8} is public, but its module does not export its package. Under
   * Java 8, returns true.
   *
   * @param c a class
   * @return true if the module of {@code c} exports the package of {@code c} to every module
   */
  private static boolean isExported(Class<?> c) {
    Package pkg = c.getPackage();
    if (GET_MODULE == null || IS_EXPORTED == null || pkg == null) {
      return true;
    }
    try {
      Object module = GET_MODULE.invoke(c);
      return Boolean.TRUE.equals(IS_EXPORTED.invoke(module, pkg.getName()));
    } catch (ReflectiveOperationException e) {
      throw new RandoopBug("Cannot determine whether a module exports " + pkg, e);
    }
  }

  /**
   * Returns true if this AccessibilityPredicate considers a {@link Class} accessible. Except for
   * {@link #IS_ANY}, no predicate considers a class accessible if its module does not export its
   * package.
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
  public final boolean isAccessible(Type type) {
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
   * argument mentions.
   *
   * @param argument the type argument to check
   * @return true if this considers every class that {@code argument} mentions to be accessible
   */
  private boolean isAccessible(TypeArgument argument) {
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

    /** Creates a new PublicAccessibilityPredicate. */
    private PublicAccessibilityPredicate() {
      super();
    }

    /**
     * {@inheritDoc}
     *
     * @return true if class is declared public, false otherwise
     */
    @Override
    public boolean isAccessible(Class<?> c) {
      Class<?> declaringClass = c.getDeclaringClass();
      return (declaringClass == null ? isExported(c) : isAccessible(declaringClass))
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
     * <p>A class in the unnamed package is accessible only from the unnamed package, because no
     * code in a named package can name it.
     *
     * @return true if class is public or package private in {@code packageName}, false otherwise
     */
    @Override
    public boolean isAccessible(Class<?> c) {
      Class<?> declaringClass = c.getDeclaringClass();
      return (declaringClass == null
              ? isExported(c) && (packageName.isEmpty() || !isInUnnamedPackage(c))
              : isAccessible(declaringClass))
          && isAccessible(c.getModifiers() & Modifier.classModifiers(), c.getPackage());
    }

    /**
     * Returns true if a class or interface is in the unnamed package.
     *
     * @param c a class
     * @return true if {@code c} is a class or interface in the unnamed package; false if it is in a
     *     named package or is a primitive type, {@code void}, or an array type
     */
    private static boolean isInUnnamedPackage(Class<?> c) {
      return !c.isPrimitive() && !c.isArray() && c.getName().indexOf('.') == -1;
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
     * @param otherPackage the package to test for relative accessibility
     * @return true if public set in modifiers or if otherPackage is the same as packageName and
     *     private is not set in modifiers, false otherwise
     */
    private boolean isAccessible(int mods, Package otherPackage) {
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
      Class<?> declaringClass = c.getDeclaringClass();
      return (declaringClass == null ? isExported(c) : isAccessible(declaringClass))
          && isAccessible(c.getModifiers() & Modifier.classModifiers());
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
