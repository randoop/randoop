package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Declares a generic method.
 *
 * @param <T> the bound of the type parameter of {@code u}
 */
public class UBase<T> {
  public <U extends T> String u(U x) {
    return "UBase";
  }
}
