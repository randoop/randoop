package randoop.reflection.omitinputs.p;

import java.util.List;

/**
 * Input for testing omitmethod patterns. {@link LBase#l} does not implement {@link LInterface#l},
 * because their parameter types have different type arguments.
 */
public class LOverloadChild extends LBase<List<Integer>> implements LInterface {}
