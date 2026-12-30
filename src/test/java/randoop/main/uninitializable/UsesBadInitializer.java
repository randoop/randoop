package randoop.main.uninitializable;

/** A class whose static initializer uses a class that cannot be initialized. */
public class UsesBadInitializer {

  /** A value from a class that cannot be initialized. */
  public static final int VALUE = BadInitializer.VALUE;
}
