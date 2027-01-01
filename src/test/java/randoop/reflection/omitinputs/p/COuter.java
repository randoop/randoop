package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Each inner class extends {@code COuter}, so a type
 * parameter of {@code COuter} has different meanings in the inner class and in its superclass.
 *
 * @param <T> the parameter type of {@code r}
 * @param <U> another type parameter
 */
public class COuter<T, U> {
  public void r(T x) {}

  /** Each type argument of the superclass is the corresponding type parameter. */
  public class Same extends COuter<T, U> implements RInterface<T> {}

  /** The type arguments of the superclass are the type parameters, swapped. */
  public class Swapped extends COuter<U, T> implements RInterface<U> {}

  /** Like {@link Same}, but does not implement {@link RInterface}. */
  public class Plain extends COuter<T, U> {}
}
