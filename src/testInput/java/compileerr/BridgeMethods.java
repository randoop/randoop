package compileerr;

import java.util.ArrayList;
import java.util.List;

/**
 * Public classes, each of which inherits or overrides a public method of a package-private class
 * or interface. javac creates a bridge method in each public class except {@link DefaultChild}.
 *
 * <p>The type variables have bounds so that Randoop does not instantiate them by a package-private
 * supertype of one of these classes.
 */
public class BridgeMethods {

  /** A package-private generic class. */
  static class Base<A> {
    public A only(A a) {
      return a;
    }

    public A put(A a) {
      return a;
    }
  }

  /** Lies between {@link Base} and a public class, and overrides a method of {@link Base}. */
  static class Middle<B> extends Base<List<B>> {
    @Override
    public List<B> put(List<B> list) {
      return list;
    }
  }

  /**
   * Its bridge method {@code only(Object)} exposes a method that is declared several levels up and
   * whose type, as a member of this class, depends on the type variable of this class.
   */
  public static class Levels<C extends CharSequence> extends Middle<C> {}

  /** A public class between {@link Base} and another public class. */
  public static class PublicMiddle<B extends CharSequence> extends Base<List<B>> {}

  /** Overrides a method of {@link Base}, which is above a public superclass. */
  public static class PublicMiddleChild extends PublicMiddle<String> {
    @Override
    public List<String> put(List<String> list) {
      return list;
    }
  }

  /** A generic class whose type variable an inner class uses. */
  public static class Outer<Q extends CharSequence> {
    class Inner {
      public Q only(Q q) {
        return q;
      }

      public Q put(Q q) {
        return q;
      }
    }
  }

  /** Extends an inner class of a parameterized type, which supplies the type argument. */
  public static class InnerChild extends Outer<String>.Inner {
    public InnerChild(Outer<String> outer) {
      outer.super();
    }

    @Override
    public String put(String s) {
      return s;
    }
  }

  /** Extends a raw type, so it inherits {@code only(Object)}. */
  @SuppressWarnings("rawtypes")
  public static class RawChild extends Base {}

  /** Inherits {@code only(Object)}. */
  public static class RawGrandchild<E extends CharSequence> extends RawChild {}

  /** Extends a raw type, so {@code only(String)} overloads {@code only(Object)}. */
  @SuppressWarnings("rawtypes")
  public static class RawOverloadingChild extends Base {
    public int only(String s) {
      return 1;
    }
  }

  static class GenericMethodBase<K> {
    public <T extends CharSequence> List<T> wrap(K k, T t) {
      List<T> result = new ArrayList<>();
      result.add(t);
      return result;
    }

    public <T extends K> T narrow(K k, T t) {
      return t;
    }
  }

  public static class GenericMethodChild extends GenericMethodBase<CharSequence> {}

  static class RecursiveBoundBase<K> {
    public <T extends Comparable<? super T>> T first(K k, T t) {
      return t;
    }
  }

  /** Overrides a generic method, using an array of a type variable as the type argument. */
  public static class RecursiveBoundChild<E extends CharSequence> extends RecursiveBoundBase<E[]> {
    @Override
    public <T extends Comparable<? super T>> T first(E[] k, T t) {
      return t;
    }
  }

  static class CovariantBase {
    public Object value() {
      return "value";
    }
  }

  static class CovariantMiddle extends CovariantBase {
    @Override
    public String value() {
      return "middle";
    }
  }

  /** Inherits {@code String value()}. */
  public static class CovariantGrandchild extends CovariantMiddle {}

  /** Declares {@code String value()}. */
  public static class CovariantChild extends CovariantBase {
    @Override
    public String value() {
      return "child";
    }
  }

  static class OverloadedBase {
    public int count(Object o) {
      return 0;
    }
  }

  /** {@code count(String)} overloads {@code count(Object)} rather than overriding it. */
  public static class OverloadingChild extends OverloadedBase {
    public int count(String s) {
      return 1;
    }
  }

  static class GenericOverloadedBase {
    public <T extends CharSequence> T pick(T value) {
      return value;
    }

    public <T extends CharSequence> T sole(T value) {
      return value;
    }
  }

  /**
   * {@code pick(String)} overloads {@code pick(T)}, and has an incompatible return type. Given a
   * {@code String}, the compiler chooses {@code pick(String)} unless the call casts the argument.
   */
  public static class GenericOverloadingChild extends GenericOverloadedBase {
    public int pick(String value) {
      return 1;
    }
  }

  /**
   * {@code sole(CharSequence)} overrides {@code sole(T)}. The signature of the former is the
   * erasure of the signature of the latter, so Java does not require the return type to be {@code
   * T}.
   */
  public static class ErasedOverrideChild extends GenericOverloadingChild {
    @Override
    public CharSequence sole(CharSequence value) {
      return value;
    }
  }

  /**
   * A raw view of this class makes {@link BridgeBase} a raw type, even though the non-generic class
   * {@link BridgeSub}, which contains the visibility bridge, is between the two classes.
   */
  public static class GenericBridgeSubChild<E extends CharSequence> extends BridgeSub {}

  static class Hidden {}

  static class HiddenBase<K> {
    public K make() {
      return null;
    }

    public List<Hidden> list() {
      return new ArrayList<>();
    }

    public int size(List<K> list) {
      return list.size();
    }
  }

  /** Each method that it inherits has a type that mentions a package-private class. */
  public static class HiddenChild extends HiddenBase<Hidden> {}

  static class UncheckedBase<K, E> {
    public <T extends CharSequence> T same(List<K> list, T t) {
      return t;
    }

    public <T extends CharSequence> T[] array(List<K> list, T t) {
      return null;
    }

    public E element(List<K> list, E e) {
      return e;
    }
  }

  /** A test outside this package can call each method that it inherits only with a raw list. */
  public static class UncheckedChild extends UncheckedBase<Hidden, String> {}

  @SuppressWarnings("unchecked")
  static class ArrayBase<T> {
    /** Returns an array that is not a {@code T[]} unless {@code T} is {@code Object}. */
    public T[] objects() {
      return (T[]) new Object[0];
    }

    /** Returns an array that is not a {@code T[][]} unless {@code T} is {@code Object}. */
    public T[][] nested() {
      return (T[][]) new Object[0][];
    }

    /** Returns an array that is a {@code T[]} if {@code T} is {@code String}. */
    public T[] strings() {
      return (T[]) new String[0];
    }
  }

  /** Assigning the result of {@code objects()} or {@code nested()} to its type throws. */
  public static class ArrayChild extends ArrayBase<String> {}

  interface WithDefault<D> {
    default D identity(D d) {
      return d;
    }
  }

  /** Inherits a default method. */
  public static class DefaultChild implements WithDefault<String> {}
}
