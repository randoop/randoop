package compileerr;

/**
 * An abstract generic class with inner classes. Its only concrete subclass, {@link
 * RawOuterSubclass}, extends the raw type.
 *
 * @param <T> the type argument on which the type of each inner class object depends
 */
public abstract class AbstractOuter<T> {

  public AbstractOuter() {}

  /** An inner class that declares no type parameters. */
  public class Inner {

    public Inner() {}

    public String msg() {
      return "test";
    }
  }

  /**
   * An inner class that declares its own type parameter.
   *
   * @param <U> the type of the wrapped value
   */
  public class GInner<U> {

    private final U u;

    public GInner(U u) {
      this.u = u;
    }

    public U getU() {
      return u;
    }
  }
}
