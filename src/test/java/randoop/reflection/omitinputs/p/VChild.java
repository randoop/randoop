package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. The compiler creates a visibility bridge, {@code
 * v(Object)}, that exposes {@link VBase#v}.
 */
public class VChild extends VBase<String> {}
