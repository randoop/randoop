package compileerr;

import java.util.ArrayList;
import java.util.List;

/**
 * Public classes for which javac creates a bridge method, because the class inherits a public
 * method from a package-private class or overrides such a method.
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

  /** The superclass that it exposes is several levels up and depends on its type variable. */
  public static class Levels<C extends CharSequence> extends Middle<C> {}

  /** Extends a raw type, so it inherits {@code only(Object)}. */
  @SuppressWarnings("rawtypes")
  public static class RawChild extends Base {}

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

  interface WithDefault<D> {
    default D identity(D d) {
      return d;
    }
  }

  /** Inherits a default method. */
  public static class DefaultChild implements WithDefault<String> {}
}
