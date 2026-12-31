package compileerr;

/**
 * A non-generic subclass of a generic class. It inherits some inner classes of its superclass, and
 * it hides {@link OuterGeneric.Inner}.
 */
public class OuterSubclass extends OuterGeneric<String> {

  public OuterSubclass() {}

  /** An inner class that hides the class {@code Inner} that the superclass declares. */
  public class Inner {

    public Inner() {}

    public String subclassMsg() {
      return "subclass";
    }
  }

  /**
   * A generic inner class of a non-generic class.
   *
   * @param <X> the type of the wrapped value
   */
  public class SubclassInner<X> {

    private final X x;

    public SubclassInner(X x) {
      this.x = x;
    }

    public X getX() {
      return x;
    }
  }
}
