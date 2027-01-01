package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns.
 *
 * @param <U> the type argument of {@link RBase}
 */
public class ROverride<U extends Number> extends RBase<U> {
  @Override
  public void r(U x) {}
}
