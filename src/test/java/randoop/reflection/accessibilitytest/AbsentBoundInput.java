package randoop.reflection.accessibilitytest;

/**
 * Input for {@code AccessibilityTest.absentBound}, which makes {@link Absent}, the bound of the
 * type parameter, unavailable at run time.
 */
public class AbsentBoundInput<T extends AbsentBoundInput.Absent> {

  /** The class that the test makes unavailable. */
  public static class Absent {}
}
