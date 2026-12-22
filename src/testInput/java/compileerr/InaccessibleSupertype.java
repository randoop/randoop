package compileerr;

/** Test input in which a class inherits a method from an interface that a test cannot name. */
public class InaccessibleSupertype {

  /** An interface that a test cannot name, but whose method a test can call. */
  interface InaccessibleFactory {
    <T> T create(T x);
  }

  /** An accessible class that inherits a method from an inaccessible interface. */
  public abstract static class AbstractFactory implements InaccessibleFactory {}

  /** Overrides a generic method by a method whose signature is the erasure of its signature. */
  public static class RawFactory extends AbstractFactory {
    @Override
    public Object create(Object x) {
      return x;
    }
  }
}
