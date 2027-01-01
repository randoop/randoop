package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Does not implement {@link LInterface}.
 *
 * @param <T> the parameter type of {@code l}
 */
public class LBase<T> {
  public String l(T x) {
    return "LBase";
  }
}
