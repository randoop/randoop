package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Not public.
 *
 * @param <T> the parameter type of {@code v}
 */
class VBase<T> implements VInterface<T> {
  @Override
  public void v(T t) {}
}
