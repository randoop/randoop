package randoop.reflection.omitinputs.p;

/** Input for testing omitmethod patterns. A test cannot name any class that this class encloses. */
public class HOuter {

  /** A nested class. */
  static class HNested extends HBase {
    @Override
    public Object h() {
      return "HNested";
    }
  }

  /** A nested enum. */
  enum HNestedEnum implements HInterface {
    /** The only constant. */
    H;

    @Override
    public Object h() {
      return "HNestedEnum";
    }
  }

  /**
   * Returns an instance of an anonymous class.
   *
   * @return an instance of class {@code HOuter$1}
   */
  public static HInterface anonymous() {
    return new HInterface() {
      @Override
      public Object h() {
        return "anonymous";
      }
    };
  }

  /**
   * Returns an instance of a local class.
   *
   * @return an instance of class {@code HOuter$1HLocal}
   */
  public static HInterface local() {
    class HLocal implements HInterface {
      @Override
      public Object h() {
        return "HLocal";
      }
    }
    return new HLocal();
  }
}
