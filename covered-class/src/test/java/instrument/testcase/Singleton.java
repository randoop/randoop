package instrument.testcase;

/** A class whose static initializer calls its own private constructor. */
public class Singleton {

  /** The only instance of this class. */
  private static final Singleton INSTANCE = new Singleton();

  /** Creates a Singleton. */
  private Singleton() {}

  /**
   * Returns the only instance of this class.
   *
   * @return the only instance of this class
   */
  public static Singleton getInstance() {
    return INSTANCE;
  }
}
