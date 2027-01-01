package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Like {@link RRawInherit}, but also implements {@link
 * RInterface}, which no superclass implements.
 */
@SuppressWarnings("rawtypes")
public class RRawInheritInterface extends ROverride implements RInterface<Object> {}
