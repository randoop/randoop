package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Like {@link RRawOverride}, but also implements {@link
 * RInterface}, which no superclass implements. {@code r(Number)} implements {@link RInterface#r}
 * only via {@link RBase#r}.
 */
@SuppressWarnings("rawtypes")
public class RRawOverrideInterface extends ROverride implements RInterface<Object> {
  @Override
  public void r(Number x) {}

  public void r(Integer x) {}
}
