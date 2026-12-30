package randoop.reflection.omitinputs.p;

/** Input for testing omitmethod patterns. The return type of {@link #h} is not accessible. */
public enum HEnum implements HInterface {
  H;

  @Override
  public HReturn h() {
    return new HReturn();
  }
}
