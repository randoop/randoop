package compileerr;

/**
 * Input for {@code OperationExtractorTest.missingFieldTypeTest}, {@code
 * OperationExtractorTest.missingFieldTypeCastTest}, {@code
 * OperationExtractorTest.missingFieldTypeHidingTest}, and {@code
 * OperationExtractorTest.missingTypeArgumentTest}, which make {@link Missing} unavailable at run
 * time.
 */
@SuppressWarnings({"UnusedVariable", "PMD.ConstantsInInterface"}) // test input
public class MissingFieldTypes {

  /** The class that the test makes unavailable. */
  public static class Missing {}

  /** A class that a test cannot name, and whose fields reflection cannot list. */
  static class Hidden {
    public int f = 1;
    public static int s = 2;
    private Missing missing;
  }

  public static class Visible extends Hidden {}

  public interface Constants {
    int f = 10;
  }

  /** The name {@code f} is ambiguous. */
  public static class Ambiguous extends Hidden implements Constants {}

  /** The name {@code f} is ambiguous, but it is not ambiguous in the superclass. */
  public static class SubVisible extends Visible implements Constants {}

  static class Generic<T> {}

  /** A class that a test cannot name, and one of whose supertypes has a missing type argument. */
  static class HiddenGeneric extends Generic<Missing> {
    public static final int C = 3;
    public static final int D = 4;
  }

  /** Declares a field that hides {@code D}, and that a test cannot access. */
  static class Hiding extends HiddenGeneric {
    private static int D;
  }

  public static class GenericChild extends Hiding {}

  /** A class that a test cannot name. */
  static class Base {
    public static final int H = 5;
  }

  /** Declares a field that hides {@code H}. Reflection cannot list the fields of this class. */
  static class UnlistableHiding extends Base {
    private static int H;
    private Missing missing;
  }

  /** The name {@code H} does not denote an accessible field. */
  public static class UnlistableChild extends UnlistableHiding {}
}
