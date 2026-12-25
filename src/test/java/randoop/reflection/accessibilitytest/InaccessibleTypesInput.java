package randoop.reflection.accessibilitytest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import randoop.reflection.AccessibilityTest;

/** Input class for {@link AccessibilityTest}. */
@SuppressWarnings({"UnusedMethod", "UnusedVariable"}) // test input
public class InaccessibleTypesInput {

  /** A type that only this package can name. */
  static class Hidden {}

  /** An accessible subclass of {@link Hidden}. */
  public static class Visible extends Hidden {}

  /** A type that only this class can name. */
  private static class Private {}

  /** A generic class with a member class that is not generic. */
  public static class Outer<T> {
    public class Inner {}
  }

  public Hidden hiddenField;
  public Hidden[] hiddenArrayField;
  public Private privateField;
  public String[] stringArrayField;

  public List<Hidden> typeArgument() {
    return null;
  }

  public List<? extends Hidden> upperBound() {
    return null;
  }

  public List<? super Hidden> lowerBound() {
    return null;
  }

  public <T> List<? extends Map<T, Hidden>> boundWithTypeVariable() {
    return null;
  }

  public List<List<Hidden>[]> nested() {
    return null;
  }

  public Outer<Hidden>.Inner enclosingType() {
    return null;
  }

  public List<? extends Number> accessibleUpperBound() {
    return null;
  }

  public Outer<String>.Inner accessibleEnclosingType() {
    return null;
  }

  public <E extends Enum<E>> List<? extends Comparable<E>> recursiveBound() {
    return null;
  }

  public <T extends Hidden> void typeVariableWithInaccessibleBound(T t) {}

  public static <K, V> void takesMap(Map<K, V> map) {}

  /** A class with accessible members that an accessible class inherits. */
  static class Base {
    public static int staticField = 0;
    public int instanceField = 0;

    public static void staticMethod() {}

    public final int finalMethod() {
      return 0;
    }
  }

  /** An accessible class that inherits from an inaccessible class. */
  public static class Sub extends Base {
    public Sub() {}
  }

  /** A generic class with accessible members that an accessible class inherits. */
  static class GenericBase<T> {
    public T element;

    public final T get() {
      return element;
    }

    public final void put(List<T> elements) {}
  }

  /** An accessible class that inherits from an instantiation of an inaccessible class. */
  public static class StringSub extends GenericBase<String> {
    public StringSub() {}
  }

  /** An accessible generic class that inherits from an inaccessible class. */
  public static class GenericSub<U> extends GenericBase<U> {
    public GenericSub() {}
  }

  /** A generic class whose fields an accessible class inherits. */
  static class RawBase<T> {
    public static List<String> staticField;
    public int intField;
    public T element;
    public List<T>[] elements;
    public static List<Hidden> staticHiddenElements;
    public List<Hidden> hiddenElements;
  }

  /** An accessible class whose superclass is a raw inaccessible type. */
  @SuppressWarnings("rawtypes") // test input
  public static class RawSub extends RawBase {
    public RawSub() {}

    public void ownMethod() {}
  }

  /** An accessible generic class whose superclass is a raw inaccessible type. */
  @SuppressWarnings("rawtypes") // test input
  public static class GenericRawSub<U> extends RawBase {
    public GenericRawSub() {}
  }

  /** An accessible generic class whose fields have a type whose erasure is inaccessible. */
  public static class HiddenBound<T extends Hidden> {
    public T bounded;
    public T[] boundedArray;
  }

  /** An accessible class that inherits fields whose instantiated types are accessible. */
  public static class VisibleSub extends HiddenBound<Visible> {
    public VisibleSub() {}
  }

  /** A generic class whose fields have a type whose erasure is inaccessible. */
  static class InaccessibleHiddenBound<T extends Hidden> {
    public T bounded;
    public T[] boundedArray;
  }

  /** An accessible class that inherits fields whose erased types are inaccessible. */
  @SuppressWarnings("rawtypes") // test input
  public static class RawHiddenBoundSub extends InaccessibleHiddenBound {
    public RawHiddenBoundSub() {}
  }

  /** An accessible class whose superclass has inaccessible type arguments. */
  public static class HiddenMap extends HashMap<Hidden, Hidden> {
    private static final long serialVersionUID = 0;

    public HiddenMap() {}
  }

  /** An accessible generic class whose superclass has an inaccessible type argument. */
  public static class GenericHiddenMap<A> extends HashMap<A, Hidden> {
    private static final long serialVersionUID = 0;

    public GenericHiddenMap() {}
  }
}
