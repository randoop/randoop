package compileerr;

/**
 * Test input with a generic method that accepts an argument even before its type parameter is
 * instantiated: {@code Box<Object>} is a subtype of {@code Box<? super T>} for every {@code T}. A
 * call to the method must nonetheless instantiate {@code T}, because the result's type mentions it.
 */
public class GenericMutator {

  /** Do not instantiate. */
  private GenericMutator() {}

  /**
   * A mutable container.
   *
   * @param <E> the type of the contents
   */
  public static class Box<E> {

    /** The contents. */
    private E contents;

    /**
     * Creates a box.
     *
     * @param contents the contents
     */
    public Box(E contents) {
      this.contents = contents;
    }

    /**
     * Replaces the contents.
     *
     * @param newContents the new contents
     */
    public void set(E newContents) {
      this.contents = newContents;
    }
  }

  /**
   * Returns a new box that contains null.
   *
   * @param <T> the type of the contents of the result
   * @param first a box, which this method empties
   * @param second a box, which this method empties
   * @return a new box that contains null
   */
  public static <T> Box<T> empty(Box<? super T> first, Box<? super T> second) {
    first.contents = null;
    second.contents = null;
    return new Box<>(null);
  }

  /**
   * Empties a box. Only a wildcard's bound mentions the type parameter.
   *
   * @param <T> a type that the box can contain
   * @param box a box, which this method empties
   * @param unused ignored
   */
  public static <T> void clear(Box<? super T> box, Box<? super T> unused) {
    box.contents = null;
  }
}
