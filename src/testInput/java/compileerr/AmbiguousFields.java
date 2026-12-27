package compileerr;

import compileerr.otherpackage.CrossPackage;

/**
 * Input for {@code RandoopSystemTest.runAmbiguousFieldsTest} and {@code
 * OperationExtractorTest.ambiguousFieldTest}. The member classes inherit fields from classes that a
 * test cannot name. In some of the public member classes, the simple name of such a field is
 * ambiguous or denotes a different field.
 */
@SuppressWarnings({"UnusedVariable", "PMD.ConstantsInInterface"}) // test input
public class AmbiguousFields {

  /** A class that a test cannot name. */
  static class Hidden {
    public int f = 1;
    public static int s = 2;
    public static final int t = 3;
    public int g = 4;
    public static int u = 5;
    public static final int UNIQUE = 6;
  }

  public interface Constants {
    int f = 10;
    int s = 20;
    int t = 30;
  }

  /** The names {@code f}, {@code s}, and {@code t} are ambiguous. */
  public static class Ambiguous extends Hidden implements Constants {}

  /** An interface that a test cannot name. */
  interface HiddenInterface {
    int K = 1;
  }

  public interface PublicInterface {
    int K = 2;
  }

  /** The name {@code K} is ambiguous. */
  public static class TwoInterfaces implements HiddenInterface, PublicInterface {}

  /** Declares fields that hide fields of {@link Hidden}, and that a test cannot access. */
  static class Intermediate extends Hidden {
    private int f;
    static int s;
  }

  public static class HiddenByIntermediate extends Intermediate {}

  public static class Middle extends Hidden {}

  /** The name {@code s} is ambiguous in this class but not in {@link Middle}. */
  public static class BelowMiddle extends Middle implements Constants {}

  static class PrivateField {
    private int K;
  }

  /** The name {@code K} is not ambiguous, because a private field is not inherited. */
  public static class PrivateAndInterface extends PrivateField implements HiddenInterface {}

  static class ProtectedField {
    protected static int K = 9;
  }

  /** The name {@code K} is ambiguous only in source code that is in this package. */
  public static class ProtectedAndInterface extends ProtectedField implements HiddenInterface {}

  static class PackagePrivateField {
    static int K = 10;
  }

  /** The superclass of {@link CrossPackage}, which is in another package. */
  public static class PackagePrivateMiddle extends PackagePrivateField {}

  /**
   * The name {@code K} is not ambiguous, even in source code that is in this package. {@link
   * CrossPackage} does not inherit {@code PackagePrivateField.K}, so neither does this class.
   */
  public static class CrossAndInterface extends CrossPackage implements HiddenInterface {}

  static class GenericHidden<T> {
    public static int s = 7;
  }

  public static class GenericMiddle<T> extends GenericHidden<T> {}

  /** The name {@code s} is ambiguous in this class but not in {@link GenericMiddle}. */
  public static class GenericSub<T> extends GenericMiddle<T> implements Constants {}

  /** Like {@link GenericSub}, but its superclass is a raw type. */
  @SuppressWarnings("rawtypes") // test input
  public static class RawSub extends GenericMiddle implements Constants {}

  /** A class whose field has the name that the compiler gives to a synthetic field. */
  static class DollarField {
    public int this$0 = 8;
  }

  /** The compiler creates a synthetic field {@code this$0} in this class. */
  class InnerMiddle extends DollarField {
    /** Uses the outer instance, because otherwise some compilers omit the synthetic field. */
    AmbiguousFields outer() {
      return AmbiguousFields.this;
    }
  }

  /** The name {@code this$0} denotes the field of {@link DollarField}. */
  public static class BelowInner extends InnerMiddle {
    public BelowInner(AmbiguousFields outer) {
      outer.super();
    }
  }
}
