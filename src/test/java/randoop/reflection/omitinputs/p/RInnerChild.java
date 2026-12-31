package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Implements {@code r(T)} of {@link RInterface} via {@link
 * RBase}, because {@link ROuter.Inner} is a raw type here.
 */
@SuppressWarnings("rawtypes")
public class RInnerChild extends ROuter.Inner implements RInterface<Object> {
  public RInnerChild(ROuter outer) {
    outer.super();
  }
}
