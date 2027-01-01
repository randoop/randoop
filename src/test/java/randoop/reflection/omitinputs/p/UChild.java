package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. {@link UBase#u} does not implement {@link UInterface#u},
 * because only the former is generic.
 */
public class UChild extends UBase<String> implements UInterface {}
