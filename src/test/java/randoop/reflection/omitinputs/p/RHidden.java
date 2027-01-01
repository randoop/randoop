package randoop.reflection.omitinputs.p;

import randoop.CheckRep;

/** Input for testing omitmethod patterns. A test cannot name this class. */
class RHidden implements RInterface {
  @CheckRep
  @Override
  public boolean r() {
    return true;
  }
}
