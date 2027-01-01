package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns.
 *
 * @param <T> an unused type parameter
 */
public class ROuter<T> {
  /** An inner class that has no type parameters, but is raw if its enclosing class is raw. */
  public class Inner extends RBase<String> {}
}
