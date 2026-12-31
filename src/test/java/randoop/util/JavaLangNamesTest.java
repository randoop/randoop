package randoop.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.regex.Pattern;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import randoop.contract.CompareToAntiSymmetric;
import randoop.contract.CompareToSubs;
import randoop.contract.PrimValue;
import randoop.main.GenInputsAbstract;
import randoop.output.JUnitCreator;
import randoop.output.NameGenerator;
import randoop.sequence.Value;

/** Tests for {@link JavaLangNames} and for the code that uses it. */
public class JavaLangNamesTest {

  /** The value of {@link GenInputsAbstract#junit_package_name} before each test. */
  private @Nullable String originalPackageName;

  @Before
  public void savePackageName() {
    originalPackageName = GenInputsAbstract.junit_package_name;
  }

  @After
  public void restorePackageName() {
    GenInputsAbstract.junit_package_name = originalPackageName;
  }

  /**
   * Has the same simple name as a class in the unnamed package. It stands in for a class in package
   * {@code java.lang}, because no class in the unnamed package has the same simple name as a class
   * in package {@code java.lang}.
   */
  private static class ClassInDefaultPackage {}

  @Test
  public void testNameInTest() {
    GenInputsAbstract.junit_package_name = "compileerr.shadow";
    assertEquals("java.lang.System", JavaLangNames.nameInTest(System.class));
    assertEquals("Integer", JavaLangNames.nameInTest(Integer.class));

    GenInputsAbstract.junit_package_name = "compileerr";
    assertEquals("System", JavaLangNames.nameInTest(System.class));

    // A class in the unnamed package shadows a name only in the unnamed package.
    assertEquals("ClassInDefaultPackage", JavaLangNames.nameInTest(ClassInDefaultPackage.class));
    GenInputsAbstract.junit_package_name = null;
    assertEquals(
        ClassInDefaultPackage.class.getName(),
        JavaLangNames.nameInTest(ClassInDefaultPackage.class));
    assertEquals("System", JavaLangNames.nameInTest(System.class));
  }

  /** Tests code that system test {@code runShadowedJavaLangTest} might not generate. */
  @Test
  public void testGeneratedCode() {
    GenInputsAbstract.junit_package_name = "compileerr.shadow";
    assertEquals("java.lang.Double.NaN", Value.toCodeString(Double.NaN));
    assertEquals("java.lang.Float.NEGATIVE_INFINITY", Value.toCodeString(Float.NEGATIVE_INFINITY));
    assertEquals(
        "org.junit.Assert.assertTrue(java.lang.Float.isNaN(x0));",
        new PrimValue(Float.NaN, PrimValue.EqualityMode.EQUALSEQUALS).toCodeString());
    checkQualified(CompareToAntiSymmetric.getInstance().toCodeString(), "Math");
    checkQualified(CompareToSubs.getInstance().toCodeString(), "Math");

    JUnitCreator creator = JUnitCreator.getTestCreator("compileerr.shadow", null, null, null, null);
    String testClass =
        creator.createTestClass("T0", new NameGenerator("test"), new ArrayList<>()).toString();
    checkQualified(testClass, "AssertionError");
    String driver = creator.createTestDriver("Driver", Collections.singletonList("T0"), 0);
    checkQualified(driver, "Runtime");
    checkQualified(driver, "String");
  }

  /**
   * Tests that every use of a class in {@code java.lang} is qualified.
   *
   * @param code source code that uses the class
   * @param simpleName the simple name of the class
   */
  private static void checkQualified(String code, String simpleName) {
    assertTrue(code, code.contains("java.lang." + simpleName));
    assertFalse(code, Pattern.compile("(?<![.\\w])" + simpleName + "\\b").matcher(code).find());
  }
}
