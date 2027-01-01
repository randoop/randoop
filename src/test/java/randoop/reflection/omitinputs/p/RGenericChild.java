package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Overrides {@code r(String)} of {@link RInterface}, even
 * though {@link RGeneric} is a raw type here.
 */
@SuppressWarnings("rawtypes")
public class RGenericChild extends RGeneric {
  @Override
  public void r(String x) {}
}
