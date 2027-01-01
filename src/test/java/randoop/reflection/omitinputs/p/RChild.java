package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Implements {@link RInterface} via {@link RBase#r}, whose
 * parameter type is {@code Object} in this class, because {@link RBounded} is a raw type here.
 */
@SuppressWarnings("rawtypes")
public class RChild extends RBounded implements RInterface<Object> {}
