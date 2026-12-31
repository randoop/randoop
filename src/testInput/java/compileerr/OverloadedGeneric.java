package compileerr;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Declares overloaded generic methods and constructors. For each method, some argument makes javac
 * choose a different overload than Randoop called, unless the call contains type arguments or
 * casts. The overloads have different return types, so the wrong choice does not compile.
 */
public class OverloadedGeneric {

  public static class Box<T> {}

  public static class SubBox<T> extends Box<T> {}

  public static class IntBox extends SubBox<Integer> {}

  /** A comparable number. All instances are equal. */
  public static class Zero extends Number implements Comparable<Zero> {
    @Override
    public int intValue() {
      return 0;
    }

    @Override
    public long longValue() {
      return 0;
    }

    @Override
    public float floatValue() {
      return 0;
    }

    @Override
    public double doubleValue() {
      return 0;
    }

    @Override
    public int compareTo(Zero other) {
      return 0;
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof Zero;
    }

    @Override
    public int hashCode() {
      return 0;
    }
  }

  public static Box<String> stringBox() {
    return new Box<>();
  }

  public static Integer[] integerArray() {
    return new Integer[] {1};
  }

  public static SubBox<? extends Number> wildcardBox() {
    return new SubBox<Integer>();
  }

  // Type arguments suffice.

  public static <T> Box<T> not(T value) {
    return new Box<>();
  }

  public static <T> Box<T> not(Box<T> value) {
    return new Box<>();
  }

  // Type arguments do not suffice, because Java ignores them for a method that is not generic.

  public static <T> Box<T> nonGenericOverload(T value) {
    return new Box<>();
  }

  public static String nonGenericOverload(Zero value) {
    return "Zero";
  }

  public static String nonGenericOverload(Box<Integer> value) {
    return "Box";
  }

  // Type arguments do not suffice, because each overload has one type parameter.

  public static <T> Box<T> bounded(T value) {
    return new Box<>();
  }

  public static <T extends Comparable<T>> List<T> bounded(T value) {
    return new ArrayList<>();
  }

  public static <T extends Number & Comparable<T>> String bounded(T value) {
    return "Number";
  }

  // The type argument for T can be a capture variable.

  public static <T, B extends Box<T>> B captured(B value) {
    return value;
  }

  public static <T, B extends SubBox<T>> String captured(B value) {
    return "SubBox";
  }

  // Varargs, and arrays.

  @SafeVarargs
  public static <T> Box<T> varargs(T... values) {
    return new Box<>();
  }

  public static String varargs(Integer... values) {
    return "Integer...";
  }

  public static <T> int varargs(T value) {
    return 1;
  }

  // Generic constructors. Randoop does not detect the wrong choice, but the coverage goals do.

  public static class Constructors<E> {
    public final boolean isBox;

    public <T> Constructors(T value) {
      isBox = false;
    }

    public <T> Constructors(Box<T> value) {
      isBox = true;
    }
  }

  // The compiler rejects each call to the first constructor as ambiguous.

  public static class AmbiguousConstructor {
    @SuppressWarnings("rawtypes")
    public AmbiguousConstructor(List value) {}

    public <T> AmbiguousConstructor(Collection<T> value) {}
  }

  public static class ListFactory {
    public static int length(List<String> value) {
      return value.size();
    }

    public static List<String> make() {
      return new ArrayList<>();
    }
  }

  public static List<String> stringList() {
    return new ArrayList<>();
  }

  // The compiler rejects a call as ambiguous unless the call casts the receiver to an interface.

  public interface Quiet<T> {
    void inherited(T value);
  }

  public interface Loud {
    void inherited(String value) throws IOException;
  }

  public abstract static class QuietAndLoud implements Quiet<String>, Loud {}

  public static QuietAndLoud quietAndLoud() {
    return new QuietAndLoud() {
      @Override
      public void inherited(String value) {}
    };
  }

  // An overload that is inherited, or is declared in an interface.

  public interface Interface {
    default <T> String fromInterface(Box<T> value) {
      return "Interface";
    }
  }

  public static class Super {
    public <T> String fromSuper(Box<T> value) {
      return "Super";
    }
  }

  public static class Sub extends Super implements Interface {
    public <T> Box<T> fromSuper(T value) {
      return new Box<>();
    }

    public <T> Box<T> fromInterface(T value) {
      return new Box<>();
    }
  }

  // An overrider whose erased parameter types differ from those of the overridden method, and whose
  // return type is not assignable to that of the overridden method.

  public interface KeyedFactory<K> {
    <R> R create(K key, R value);
  }

  public static class StringKeyedFactory implements KeyedFactory<String> {
    @Override
    public Object create(String key, Object value) {
      return value;
    }
  }

  // Overloads that a parameter whose type is a type parameter of the class makes ambiguous. For a
  // receiver of raw type, the compiler chooses `element(Number)` if the argument is a number.

  public static class Element<E> {
    public Box<E> element(E value) {
      return new Box<>();
    }

    public String element(Number value) {
      return "Number";
    }
  }

  public static class SubElement<E> extends Element<E> {
    public int element(String value) {
      return 1;
    }
  }

  @SuppressWarnings("rawtypes")
  public static Element rawElement() {
    return new Element<Integer>();
  }
}
