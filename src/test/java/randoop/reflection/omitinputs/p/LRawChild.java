package randoop.reflection.omitinputs.p;

import java.util.List;

/**
 * Input for testing omitmethod patterns. Implements {@link LInterface} via {@link LBase#l}, whose
 * parameter type in this class is the erasure of the parameter type of {@link LInterface#l}.
 */
@SuppressWarnings("rawtypes")
public class LRawChild extends LBase<List> implements LInterface {}
