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

  /** A class that a test can name, but not with every type argument. */
  public static class GenericFields<E, F> {
    public int intField;
    public F genericField;

    /** An inner class, whose enclosing type has type arguments. */
    public class Inner {
      public F innerField;
    }
  }

  /** Hides fields of a class that has an inaccessible type argument. */
  public static class HidingGenericFields extends GenericFields<InaccessibleFactory, String> {
    public int intField;
    public Object genericField;
  }

  /** A test must name an accessible supertype of this class to access a hidden field. */
  public static class HidingGenericFieldsSubclass extends HidingGenericFields {}

  /** Hides a field of an inner class whose enclosing type has an inaccessible type argument. */
  public static class HidingInnerField extends GenericFields<InaccessibleFactory, String>.Inner {
    public Object innerField;

    HidingInnerField(GenericFields<InaccessibleFactory, String> outer) {
      outer.super();
    }
  }

  /** A test must name an inner class to access a hidden field. */
  public static class HidingInnerFieldSubclass extends HidingInnerField {
    HidingInnerFieldSubclass(GenericFields<InaccessibleFactory, String> outer) {
      super(outer);
    }
  }
}
