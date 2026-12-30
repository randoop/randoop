package randoop.reflection.omitinputs.p;

/** Input for testing omitmethod patterns. */
public class HBase implements HInterface {
  @Override
  public Object h() {
    return "HBase";
  }

  protected void hProtected() {}
}
