package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Overrides {@link RBase#r} only via {@link ROverride#r},
 * because {@link ROverride} is a raw type here.
 */
@SuppressWarnings("rawtypes")
public class RRawOverride extends ROverride {
  @Override
  public void r(Number x) {}
}
