package compileerr;

/**
 * A generic subclass of a non-generic subclass of a generic class. If the type of a variable is the
 * raw type of this class, then every supertype is erased too, so {@link OuterGeneric} is raw even
 * though {@link OuterSubclass} extends {@code OuterGeneric<String>}.
 *
 * @param <X> an unused type parameter
 */
public class GenericOuterSubclass<X> extends OuterSubclass {

  private GenericOuterSubclass() {}

  /** Returns an outer instance whose static type is raw. */
  @SuppressWarnings("rawtypes")
  public static GenericOuterSubclass makeRawSubclass() {
    return new GenericOuterSubclass<Integer>();
  }
}
