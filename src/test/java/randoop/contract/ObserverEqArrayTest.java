package randoop.contract;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import randoop.reflection.AccessibilityPredicate;

/** Tests which arrays {@link ObserverEqArray} can represent in source code. */
public class ObserverEqArrayTest {

  /** A class that a generated test cannot name. */
  private static class Hidden {
    /** A public class that a generated test cannot name, because it cannot name the outer class. */
    public static class PublicMember {}
  }

  /**
   * Returns true if a generated test can contain an array of the given classes.
   *
   * @param classes the elements of an array
   * @return true if a generated test can contain {@code classes}
   */
  private static boolean isLiteral(Class<?>... classes) {
    return ObserverEqArray.isLiteralType(classes, AccessibilityPredicate.IS_PUBLIC);
  }

  /** A test can name each of these classes. */
  @Test
  public void accessibleClasses() {
    assertTrue(isLiteral());
    Class<?>[] classes = {
      null, String.class, List.class, int.class, void.class, long[].class, String[][].class
    };
    assertTrue(isLiteral(classes));
    assertEquals(
        "org.junit.Assert.assertArrayEquals(x0, new java.lang.Class[]{null, java.lang.String.class,"
            + " java.util.List.class, int.class, void.class, long[].class,"
            + " java.lang.String[][].class});",
        new ObserverEqArray(classes, AccessibilityPredicate.IS_PUBLIC).toCodeString());
  }

  /** A test cannot name an inaccessible class, nor an array of an inaccessible class. */
  @Test
  public void inaccessibleClasses() {
    assertFalse(isLiteral(String.class, Hidden.class));
    assertFalse(isLiteral(Hidden[].class));
    assertFalse(isLiteral(Hidden.PublicMember.class));
    assertFalse(isLiteral(Hidden.PublicMember[][].class));
    // This class is not public in java.util.Spliterators or java.util.Arrays.
    assertFalse(isLiteral(Arrays.asList(1).spliterator().getClass()));
  }

  /** A test cannot name an anonymous class. */
  @Test
  public void anonymousClass() {
    assertFalse(isLiteral(new Object() {}.getClass()));
  }

  /**
   * A test cannot name a local class, even if the test is in the same package. So, a test cannot
   * contain an array whose element type is a local class.
   */
  @Test
  public void localElementType() {
    class Local {}
    AccessibilityPredicate samePackage =
        new AccessibilityPredicate.PackageAccessibilityPredicate("randoop.contract");
    assertFalse(ObserverEqArray.isLiteralType(new Local[1], samePackage));
    assertTrue(ObserverEqArray.isLiteralType(new ObserverEqArrayTest[1], samePackage));
  }
}
