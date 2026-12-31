package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Inherits {@link ROverride#r}, which overrides {@link
 * RBase#r}, even though {@link ROverride} is a raw type here.
 */
@SuppressWarnings("rawtypes")
public class RRawInherit extends ROverride {}
