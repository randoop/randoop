package randoop.reflection.accessibilitytest;

/**
 * Input for {@code OperationExtractorTest.ambiguousFieldTest}. Each public class inherits a field
 * that a test cannot name through that class, because the simple name is ambiguous or denotes a
 * different field.
 */
@SuppressWarnings({"UnusedVariable", "PMD.ConstantsInInterface"}) // test input
public class AmbiguousFieldsInput {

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
}
