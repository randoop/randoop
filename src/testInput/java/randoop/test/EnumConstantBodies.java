package randoop.test;

import java.util.List;
import java.util.function.Supplier;

/**
 * Enums with a constant whose body declares a method that is not a simple override of a method that
 * the enum declares.
 */
public class EnumConstantBodies {

  private EnumConstantBodies() {}

  /** The body of a constant overloads a method of the enum. */
  public enum Overload {
    /** The constant whose body has the helper methods. */
    A {
      @Override
      public int foo() {
        return foo(3) + foo("x") + foo(4L);
      }

      int foo(int x) {
        return x;
      }

      public int foo(String s) {
        return s.length();
      }

      private int foo(long x) {
        return (int) x;
      }

      public int notInEnum() {
        return 5;
      }

      @Override
      public int count(String... strings) {
        return count("x", "y", "z");
      }

      public int count(String s1, String s2, String s3) {
        return 3;
      }
    },
    /** A constant without a body. */
    B;

    public int foo() {
      return 1;
    }

    public int count(String... strings) {
      return strings.length;
    }
  }

  /** The body of a constant overrides a method whose signature contains a type variable. */
  public enum GenericMethod {
    /** The constant that overrides the methods. */
    A {
      @Override
      public <U> U id(U u) {
        return u;
      }

      @Override
      public <U extends Comparable<U>> U max(U[] array) {
        return array[0];
      }
    },
    /** A constant without a body. */
    B;

    public <T> T id(T t) {
      return t;
    }

    public <T extends Comparable<T>> T max(T[] array) {
      return array[array.length - 1];
    }
  }

  /** The body of a constant overrides a method, and the parameter type of the overrider is raw. */
  public enum RawParameter {
    /** The constant that overrides the method. */
    A {
      @Override
      @SuppressWarnings("rawtypes")
      public int len(List list) {
        return 0;
      }
    },
    /** A constant without a body. */
    B;

    public int len(List<String> list) {
      return 1;
    }
  }

  /**
   * An interface that {@link Inheriting} implements.
   *
   * @param <E> the type of an element
   */
  public interface Container<E> {
    E get();

    void put(E element);

    void putAll(List<E> elements);

    <T> T echo(T t);

    default void notOverridden() {}
  }

  /** Only the body of each constant implements the methods that the enum inherits. */
  public enum Inheriting implements Container<CharSequence> {
    /** A constant that implements the methods. */
    A {
      @Override
      public String get() {
        return "A";
      }

      @Override
      public void put(CharSequence element) {}

      void put(String element) {}

      @Override
      @SuppressWarnings("rawtypes")
      public void putAll(List elements) {}

      @Override
      public <U> U echo(U u) {
        return u;
      }

      @Override
      public String toString() {
        return "a";
      }

      String toString(int i) {
        return "a" + i;
      }
    },
    /** Another constant that implements the methods. */
    B {
      @Override
      public CharSequence get() {
        return "B";
      }

      @Override
      public void put(CharSequence element) {}

      @Override
      public void putAll(List<CharSequence> elements) {}

      @Override
      public <U> U echo(U u) {
        return u;
      }
    }
  }

  /** The return type or the visibility of an overrider differs from that of the enum's method. */
  public enum Covariant implements Supplier<CharSequence> {
    /** The constant that overrides the methods. */
    A {
      @Override
      public String get() {
        return "A";
      }

      @Override
      public int scale() {
        return 2;
      }

      @Override
      public int scale(int factor) {
        return 2 * factor;
      }

      @Override
      public Integer value() {
        return 3;
      }
    };

    @Override
    public CharSequence get() {
      return "";
    }

    int scale() {
      return 1;
    }

    public int scale(int factor) {
      return factor;
    }

    public abstract Number value();
  }

  /** An interface that {@link TwoInterfaces} implements. */
  public interface ObjectGetter {
    Object get();
  }

  /**
   * An interface that {@link TwoInterfaces} implements. The erasure of the return type of {@code
   * get} is {@code Object}.
   *
   * @param <E> the type of the result of {@code get}
   */
  public interface TypedGetter<E> {
    E get();
  }

  /** The body of a constant overrides 2 methods that the enum inherits. */
  public enum TwoInterfaces implements ObjectGetter, TypedGetter<String> {
    /** The constant that overrides the methods. */
    A {
      @Override
      public String get() {
        return "A";
      }
    }
  }
}
