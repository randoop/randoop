package randoop.reflection.omitinputs.p;

/** Input for testing omitmethod patterns. Overrides a generic method by a non-generic method. */
public class UOverride extends UBase<String> {
  @Override
  public String u(String x) {
    return "UOverride";
  }
}
