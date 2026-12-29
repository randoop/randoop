package compileerr;

/**
 * A generic class with inner classes. The type of an inner class object mentions the type argument
 * of the outer instance, as in {@code OuterGeneric<String>.Inner}. See issue #178.
 *
 * @param <T> the type argument on which the type of each inner class object depends
 */
public class OuterGeneric<T> {

  public OuterGeneric() {}

  /** Returns an outer instance whose static type is raw. */
  @SuppressWarnings("rawtypes")
  public static OuterGeneric makeRaw() {
    return new OuterGeneric<String>();
  }

  /** Returns an outer instance whose static type has a wildcard type argument. */
  public static OuterGeneric<? extends Number> makeWildcard() {
    return new OuterGeneric<Integer>();
  }

  /** An inner class that declares no type parameters. */
  public class Inner {

    public Inner() {}

    public String msg() {
      return "test";
    }

    /** Returns the outer instance. This method makes the compiler create the field {@code this$0}. */
    public OuterGeneric<T> getOuter() {
      return OuterGeneric.this;
    }

    /** An inner class that is nested two levels deep. */
    public class Deep {

      public Deep(T t) {}

      public String deepMsg() {
        return "deep";
      }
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

    /**
     * A generic inner class that is nested two levels deep.
     *
     * @param <W> the type of the wrapped value
     */
    public class GDeep<W> {

      private final W w;

      public GDeep(W w) {
        this.w = w;
      }

      public W getW() {
        return w;
      }
    }
  }

  /** An inner class whose constructor is generic. */
  public class GenericConstructor {

    public <V> GenericConstructor(V v1, V v2) {}
  }

  /** An inner class that a subclass in another package does not inherit. */
  class PackagePrivateInner {

    PackagePrivateInner() {}
  }
}
