package compileerr;

import java.util.List;

/**
 * Input for the tests in {@code OperationExtractorTest} whose names start with "missing", which
 * make {@link Missing} unavailable at run time.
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

  /** Declares a field that hides {@code f} of {@link Hidden}. */
  public static class PublicHiding extends Visible {
    public int f = 11;
  }

  /** Declares a field that hides {@code f}. Reflection cannot list the fields of this class. */
  static class UnlistableIntermediate extends Visible {
    private int f;
    private Missing missing;
  }

  /** The name {@code f} does not denote an accessible field, but it does in {@link Visible}. */
  public static class BelowUnlistable extends UnlistableIntermediate {}

  public interface StaticConstants {
    int s = 20;
  }

  interface Tag<T> {}

  /**
   * The name {@code s} is ambiguous, but it is not ambiguous in the superclass. Reflection cannot
   * read the interfaces of this class.
   */
  public static class UnreadableInterface extends Visible
      implements StaticConstants, Tag<Missing> {}

  /** An interface that a test cannot name. */
  interface HiddenConstants {
    int K = 21;
  }

  public interface PublicConstants extends HiddenConstants {}

  /** An interface that a test cannot name. */
  interface MoreHiddenConstants {
    int L = 22;
  }

  public interface GenericConstants<T> extends MoreHiddenConstants {}

  /** A class that a test cannot name. */
  static class HiddenKL {
    public static final int K = 23;
    public static final int L = 24;
  }

  /**
   * The names {@code K} and {@code L} are ambiguous, but each is not ambiguous in an interface.
   * Reflection cannot read the interfaces of this class.
   */
  public static class UnreadableTag extends HiddenKL
      implements PublicConstants, GenericConstants<String>, Tag<Missing> {}

  public static class GenericKL<T> extends HiddenKL {}

  /**
   * The names {@code K} and {@code L} are ambiguous, but they are not ambiguous in the superclass.
   * Reflection cannot read the superclass of this class.
   */
  public static class UnreadableSuperclass extends GenericKL<Missing>
      implements PublicConstants, GenericConstants<String> {}

  /** A class that a test cannot name, and one of whose fields has a missing type argument. */
  static class HiddenList {
    public List<Missing> list;
    public int present = 12;
  }

  public static class ListChild extends HiddenList {}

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
