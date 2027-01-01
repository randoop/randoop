package randoop.reflection.omitinputs.p;

/** Input for testing omitmethod patterns. Overrides the method that {@link VChild} exposes. */
public class VGrandchild extends VChild {
  @Override
  public void v(String s) {}

  /**
   * An overload of {@code v} that does not override the method that {@link VChild} exposes.
   *
   * @param i an integer
   */
  public void v(Integer i) {}
}
