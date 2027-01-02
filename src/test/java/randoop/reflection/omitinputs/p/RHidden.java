package randoop.reflection.omitinputs.p;

import randoop.CheckRep;

/** Input for testing omitmethod patterns. A test cannot name this class. */
class RHidden implements NInterface {
  @CheckRep
  @Override
  public void n() {}
}
