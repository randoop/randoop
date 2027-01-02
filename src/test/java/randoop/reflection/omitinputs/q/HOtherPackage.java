package randoop.reflection.omitinputs.q;

import randoop.reflection.omitinputs.p.HBase;

/** Input for testing omitmethod patterns. Method {@link #hProtected} is not accessible in p. */
public class HOtherPackage extends HBase {
  @Override
  protected void hProtected() {}
}
