package compileerr;

/**
 * A generic class that has a subclass of its raw type. If the static type of a receiver is that
 * subclass, then the type of each member is its erasure, such as {@code Object} for {@code T}.
 *
 * @param <T> the type of the value
 */
public class RawReceiver<T> {

  /** The value, whose type is erased for a receiver of type {@link RawSubclass}. */
  public T value;

  private RawReceiver(T value) {
    this.value = value;
  }

  /** Returns a receiver whose static type is parameterized. */
  public static RawReceiver<String> makeString() {
    return new RawReceiver<>("parameterized");
  }

  /** Returns a receiver whose static type is a subclass of the raw type. */
  public static RawSubclass makeRawSubclass() {
    return new RawSubclass();
  }

  public T get() {
    return value;
  }

  /** A subclass of the raw type {@link RawReceiver}. */
  @SuppressWarnings({"rawtypes", "unchecked"})
  public static class RawSubclass extends RawReceiver {

    private RawSubclass() {
      super("raw");
    }
  }
}
