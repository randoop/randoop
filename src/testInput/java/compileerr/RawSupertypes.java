package compileerr;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;

/**
 * Contains classes that extend or implement a raw type. A member that such a class inherits from
 * the raw type has an erased type (JLS section 4.8).
 */
@SuppressWarnings({"rawtypes", "unchecked", "serial"})
public class RawSupertypes {

  /** Inherits the default method {@code forEachRemaining} from a raw interface. */
  public static class RawIterator implements Iterator {
    private int next = 0;

    public RawIterator() {}

    @Override
    public boolean hasNext() {
      return next < 3;
    }

    @Override
    public Object next() {
      return next++;
    }

    public int position() {
      return next;
    }
  }

  /** Inherits every method from a raw class. */
  public static class RawMap extends HashMap {
    public RawMap() {}

    public int mapSize() {
      return size();
    }
  }

  /**
   * A class whose members mention its type parameter.
   *
   * @param <T> the type of the value
   */
  public static class Base<T extends CharSequence> {
    public T value;

    public T get() {
      return value;
    }

    public void set(T value) {
      this.value = value;
    }

    public List<T> toList() {
      List<T> result = new ArrayList<>();
      result.add(value);
      return result;
    }

    public <S extends T> S same(S s) {
      return s;
    }

    public static <U> List<U> listOf(U u) {
      List<U> result = new ArrayList<>();
      result.add(u);
      return result;
    }
  }

  /** Inherits every member from a raw class. */
  public static class RawSub extends Base {
    public RawSub() {}
  }

  /** Inherits every member from a raw class, indirectly. */
  public static class RawSubSub extends RawSub {
    public RawSubSub() {}
  }

  /** Hides a field that it would otherwise inherit from a raw class. */
  public static class HidingSub extends RawSub {
    public int value = 1;

    public HidingSub() {}
  }

  /** Inherits a field that hides a field of a raw class. */
  public static class HidingSubSub extends HidingSub {
    public HidingSubSub() {}
  }

  /**
   * A class that a test cannot name.
   *
   * @param <T> the type of the item
   */
  static class InaccessibleBase<T> {
    public T item;
  }

  /** Inherits a field from a raw class that a test cannot name. */
  public static class InaccessibleRawSub extends InaccessibleBase {
    public InaccessibleRawSub() {}
  }

  /** Hides a field of a raw class that a test cannot name. */
  public static class HidingInaccessibleRawSub extends InaccessibleRawSub {
    public int item = 1;

    public HidingInaccessibleRawSub() {}
  }

  /**
   * A generic class that inherits every member from a raw class.
   *
   * @param <X> the type of the item
   */
  public static class GenericRawSub<X> extends Base {
    public GenericRawSub() {}

    public X identity(X x) {
      return x;
    }
  }

  /**
   * A class that is not a subclass of a raw type. A test must not call a method of raw {@code Base}
   * on an instance of this class, because the call would not compile.
   */
  public static class StringSub extends Base<String> {
    public StringSub() {}
  }

  /** An enum that implements a raw interface, with a constant that implements its method. */
  public enum RawEnum implements Comparator {
    FORWARD {
      @Override
      public int compare(Object o1, Object o2) {
        return 1;
      }
    },
    BACKWARD {
      @Override
      public int compare(Object o1, Object o2) {
        return -1;
      }
    };

    public int sign() {
      return ordinal();
    }
  }
}
