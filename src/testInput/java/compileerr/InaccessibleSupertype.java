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

  /** A class that a test cannot name, but whose fields a test can access via a subclass. */
  static class InaccessibleFields<T> {
    public T instanceField;
    public static int staticField;
    public T notHidden;
  }

  /** Hides fields of an inaccessible class. */
  public static class HidingFields extends InaccessibleFields<String> {
    public Object instanceField;
    public static int staticField;
  }

  /** No accessible superclass provides the hidden fields of the inaccessible class. */
  public static class HidingFieldsSubclass extends HidingFields {}

  /** Inherits fields from an inaccessible class. */
  public static class InheritingFields extends InaccessibleFields<String> {}

  /** Hides a field that its accessible superclass inherits. */
  public static class HidingInheritedField extends InheritingFields {
    public Object instanceField;
  }

  /** An accessible superclass provides the hidden field of the inaccessible class. */
  public static class HidingInheritedFieldSubclass extends HidingInheritedField {}
}
