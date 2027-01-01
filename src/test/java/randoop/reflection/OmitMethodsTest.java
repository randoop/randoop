package randoop.reflection;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.apache.commons.io.IOUtils;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.main.RandoopClassNameError;
import randoop.main.ThrowClassNameError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.omitinputs.p.C;
import randoop.reflection.omitinputs.p.G;
import randoop.reflection.omitinputs.p.HBase;
import randoop.reflection.omitinputs.p.M1Interface;
import randoop.reflection.omitinputs.q.D;
import randoop.reflection.omitinputs.q.HOtherPackage;
import randoop.types.ClassOrInterfaceType;

/**
 * Tests for omit-methods filtering.
 *
 * <p>The classes under test, in packages {@code randoop.reflection.omitinputs.p} and {@code
 * randoop.reflection.omitinputs.q}, are:
 *
 * <pre>
 * M1Interface       declares m1()
 *   E               declares m1(), m2()
 *   G               declares m1(), m2()
 *     P             declares m2()
 *       C
 *     q.D
 * </pre>
 *
 * <p>Class {@code p.ComparableInput} implements {@code Comparable<ComparableInput>} and declares
 * {@code compareTo(ComparableInput)} and {@code compareTo(Integer)}.
 *
 * <p>Class {@code p.NChild} extends {@code p.NBase} and implements {@code p.NInterface}. {@code
 * NBase} declares {@code n()} but does not implement {@code NInterface}, which declares {@code
 * n()}.
 *
 * <p>Public class {@code p.SChild} extends non-public class {@code p.SBase}, which declares the
 * static method {@code s()}.
 *
 * <p>Class {@code p.HChild} extends {@code p.HBase}, which implements {@code p.HInterface}. Enum
 * {@code p.HEnum} also implements {@code HInterface}. All four declare {@code h()}, but a test
 * cannot call the declarations in {@code HChild} and {@code HEnum}, because their return type is
 * not public.
 *
 * <p>Class {@code q.HOtherPackage} extends {@code HBase} and overrides its protected method {@code
 * hProtected()}. A test in package {@code p} can call only the overridden method.
 *
 * <p>Class {@code p.HHidden}, and each class that {@code p.HOuter} encloses, declares {@code h()}
 * and is a subtype of {@code HInterface}. A test cannot name any of those classes.
 *
 * <p>Class {@code p.HHyphen} and its non-public member class {@code Nested} extend {@code HBase}.
 * Each declares {@code h()} and {@code hyphen_name()}.
 *
 * <p>Non-public class {@code p.RHidden} implements {@code p.RInterface}, which declares {@code
 * r()}. The implementation of {@code r()} is annotated as {@code @CheckRep}.
 */
public class OmitMethodsTest {

  /** The names of the classes under test. */
  private static final List<@ClassGetName String> CLASSNAMES =
      Arrays.asList(
          "randoop.reflection.omitinputs.p.M1Interface",
          "randoop.reflection.omitinputs.p.E",
          "randoop.reflection.omitinputs.p.G",
          "randoop.reflection.omitinputs.p.P",
          "randoop.reflection.omitinputs.p.C",
          "randoop.reflection.omitinputs.q.D");

  /** Matches the package of the classes under test, at the beginning of a signature. */
  private static final String P = "^randoop\\.reflection\\.omitinputs\\.p\\.";

  @Test
  public void testNoOmission() throws Exception {
    Collection<TypedOperation> operations = createModel(CLASSNAMES, null).getOperations();
    assertHasMethod("M1Interface.m1", operations);
    assertHasMethod("E.m1", operations);
    assertHasMethod("E.m2", operations);
    assertHasMethod("G.m1", operations);
    assertHasMethod("G.m2", operations);
    assertHasMethod("P.m2", operations);
  }

  @Test
  public void testGM1Match() throws Exception {
    Collection<TypedOperation> operations =
        createModel(CLASSNAMES, P + "G\\.m1\\(\\)").getOperations();
    assertDoesNotHaveMethod("G.m1", operations);
    // G.m1 overrides M1Interface.m1.
    assertDoesNotHaveMethod("M1Interface.m1", operations);
    assertHasMethod("E.m1", operations);
    assertHasMethod("E.m2", operations);
    assertHasMethod("G.m2", operations);
    assertHasMethod("P.m2", operations);
  }

  @Test
  public void testM1NameMatch() throws Exception {
    Collection<TypedOperation> operations = createModel(CLASSNAMES, "m1\\(\\)").getOperations();
    assertDoesNotHaveMethod("M1Interface.m1", operations);
    assertDoesNotHaveMethod("E.m1", operations);
    assertDoesNotHaveMethod("G.m1", operations);
    assertHasMethod("E.m2", operations);
    assertHasMethod("G.m2", operations);
    assertHasMethod("P.m2", operations);
  }

  @Test
  public void testGM2Match() throws Exception {
    Collection<TypedOperation> operations =
        createModel(CLASSNAMES, P + "G\\.m2\\(\\)").getOperations();
    assertDoesNotHaveMethod("G.m2", operations);
    // P.m2 overrides G.m2, so it is not omitted.
    assertHasMethod("P.m2", operations);
    assertHasMethod("E.m2", operations);
    assertHasMethod("M1Interface.m1", operations);
    assertHasMethod("G.m1", operations);
  }

  @Test
  public void testPM2Match() throws Exception {
    Collection<TypedOperation> operations =
        createModel(CLASSNAMES, P + "P\\.m2\\(\\)").getOperations();
    assertDoesNotHaveMethod("P.m2", operations);
    // P.m2 overrides G.m2.
    assertDoesNotHaveMethod("G.m2", operations);
    assertHasMethod("E.m2", operations);
    assertHasMethod("G.m1", operations);
  }

  @Test
  public void testM1InterfaceMatch() throws Exception {
    Collection<TypedOperation> operations =
        createModel(CLASSNAMES, P + "M1Interface\\.m1\\(\\)").getOperations();
    assertDoesNotHaveMethod("M1Interface.m1", operations);
    // E.m1 and G.m1 override M1Interface.m1, so they are not omitted.
    assertHasMethod("E.m1", operations);
    assertHasMethod("G.m1", operations);
  }

  @Test
  public void testPM2MatchReceiverClass() throws Exception {
    OmitMethodsPredicate predicate =
        createModel(CLASSNAMES, P + "P\\.m2\\(\\)").getOmitMethodsPredicate();
    TypedClassOperation gm2 = TypedOperation.forMethod(G.class.getMethod("m2"));
    // A G receiver might be a P, whose m2 is omitted.
    assertTrue(predicate.shouldOmit(gm2));
    assertTrue(predicate.shouldOmit(gm2, randoop.reflection.omitinputs.p.P.class));
    assertTrue(predicate.shouldOmit(gm2, C.class));
    // A call to G.m2 on a G or a D does not dispatch to P.m2.
    assertFalse(predicate.shouldOmit(gm2, G.class));
    assertFalse(predicate.shouldOmit(gm2, D.class));
  }

  @Test
  public void testInheritedMethodMatch() throws Exception {
    // P and C inherit m1 from G, but do not declare it.
    Collection<TypedOperation> operations =
        createModel(CLASSNAMES, P + "[PC]\\.m1\\(\\)").getOperations();
    assertHasMethod("M1Interface.m1", operations);
    assertHasMethod("G.m1", operations);
  }

  @Test
  public void testMethodImplementedViaInheritedMethod() throws Exception {
    // NChild implements NInterface.n via NBase.n, so a call to NInterface.n might dispatch to
    // NBase.n.
    Collection<TypedOperation> operations =
        createModel(
                Arrays.asList(
                    "randoop.reflection.omitinputs.p.NInterface",
                    "randoop.reflection.omitinputs.p.NBase",
                    "randoop.reflection.omitinputs.p.NChild"),
                P + "NBase\\.n\\(\\)")
            .getOperations();
    assertDoesNotHaveMethod("NBase.n", operations);
    assertDoesNotHaveMethod("NInterface.n", operations);
  }

  @Test
  public void testStaticMethodOfNonPublicClass() throws Exception {
    // SChild inherits s from SBase, which is not public.
    assertHasMethod(
        "s",
        createModel(Collections.singletonList("randoop.reflection.omitinputs.p.SChild"), null)
            .getOperations());
    Collection<TypedOperation> operations =
        createModel(
                Collections.singletonList("randoop.reflection.omitinputs.p.SChild"),
                P + "SBase\\.s\\(\\)")
            .getOperations();
    assertDoesNotHaveMethod("s", operations);
  }

  @Test
  public void testOverriddenMethodNotUnderTest() throws Exception {
    // M1Interface is not under test, but the omit predicate omits M1Interface.m1 anyway, because
    // G.m1 overrides it.
    OperationModel model =
        createModel(
            Collections.singletonList("randoop.reflection.omitinputs.p.G"), P + "G\\.m1\\(\\)");
    assertTrue(
        model
            .getOmitMethodsPredicate()
            .shouldOmit(TypedOperation.forMethod(M1Interface.class.getMethod("m1"))));
  }

  @Test
  public void testOverriddenGenericMethod() throws Exception {
    // ComparableInput.compareTo(ComparableInput) overrides Comparable.compareTo(T), whose erased
    // parameter type is Object.
    OperationModel model =
        createModel(
            Collections.singletonList("randoop.reflection.omitinputs.p.ComparableInput"),
            P + "ComparableInput\\.compareTo\\(randoop");
    assertTrue(
        model
            .getOmitMethodsPredicate()
            .shouldOmit(
                TypedOperation.forMethod(Comparable.class.getMethod("compareTo", Object.class))));
  }

  @Test
  public void testOverloadOfOverriddenGenericMethod() throws Exception {
    // ComparableInput.compareTo(Integer) does not override Comparable.compareTo(T).
    OperationModel model =
        createModel(
            Collections.singletonList("randoop.reflection.omitinputs.p.ComparableInput"),
            P + "ComparableInput\\.compareTo\\(java\\.lang\\.Integer\\)");
    assertFalse(
        model
            .getOmitMethodsPredicate()
            .shouldOmit(
                TypedOperation.forMethod(Comparable.class.getMethod("compareTo", Object.class))));
  }

  @Test
  public void testOverrideWithInaccessibleReturnType() throws Exception {
    List<@ClassGetName String> classnames =
        Arrays.asList(
            "randoop.reflection.omitinputs.p.HInterface",
            "randoop.reflection.omitinputs.p.HBase",
            "randoop.reflection.omitinputs.p.HChild",
            "randoop.reflection.omitinputs.p.HEnum");

    Collection<TypedOperation> operations = createModel(classnames, null).getOperations();
    assertHasMethod("HInterface.h", operations);
    assertHasMethod("HBase.h", operations);
    assertDoesNotHaveMethod("HChild.h", operations);
    assertDoesNotHaveMethod("HEnum.h", operations);

    // A call to HBase.h or HInterface.h might dispatch to HChild.h.
    operations = createModel(classnames, P + "HChild\\.h\\(\\)").getOperations();
    assertDoesNotHaveMethod("HBase.h", operations);
    assertDoesNotHaveMethod("HInterface.h", operations);

    // A call to HInterface.h, but not to HBase.h, might dispatch to HEnum.h.
    operations = createModel(classnames, P + "HEnum\\.h\\(\\)").getOperations();
    assertHasMethod("HBase.h", operations);
    assertDoesNotHaveMethod("HInterface.h", operations);
  }

  @Test
  public void testOverrideInInaccessibleClass() throws Exception {
    // Both HHidden and HNested extend HBase.
    checkOverrideInInaccessibleClass("HHidden", true);
    checkOverrideInInaccessibleClass("HOuter$HNested", true);
    checkOverrideInInaccessibleClass("HOuter$HNestedEnum", false);
    checkOverrideInInaccessibleClass("HOuter$1", false);
    checkOverrideInInaccessibleClass("HOuter$1HLocal", false);
  }

  /**
   * Checks that if an omit pattern matches the method {@code h()} of an inaccessible class under
   * test, then Randoop omits each method that it overrides, but uses nothing in the class.
   *
   * @param className the name of an inaccessible class, without its package
   * @param extendsHBase true if the class extends {@code HBase}, false if it only implements {@code
   *     HInterface}
   */
  private static void checkOverrideInInaccessibleClass(String className, boolean extendsHBase)
      throws Exception {
    @SuppressWarnings("signature:assignment") // string concatenation
    @ClassGetName String fullName = "randoop.reflection.omitinputs.p." + className;
    List<@ClassGetName String> classnames =
        Arrays.asList(
            "randoop.reflection.omitinputs.p.HInterface",
            "randoop.reflection.omitinputs.p.HBase",
            fullName);

    OperationModel model = createModel(classnames, null);
    assertHasMethod("HInterface.h", model.getOperations());
    assertHasMethod("HBase.h", model.getOperations());

    model = createModel(classnames, "^" + Pattern.quote(fullName + ".h()") + "$");
    assertDoesNotHaveMethod("HInterface.h", model.getOperations());
    if (extendsHBase) {
      assertDoesNotHaveMethod("HBase.h", model.getOperations());
    } else {
      assertHasMethod("HBase.h", model.getOperations());
    }
    Class<?> inaccessibleClass = Class.forName(fullName);
    for (ClassOrInterfaceType type : model.getClassTypes()) {
      assertFalse(type.runtimeClassIs(inaccessibleClass));
    }
    for (TypedOperation operation : model.getOperations()) {
      assertFalse(
          ((TypedClassOperation) operation).getDeclaringType().runtimeClassIs(inaccessibleClass));
    }
  }

  @Test
  public void testCheckRepOverrideInInaccessibleClass() throws Exception {
    List<@ClassGetName String> classnames =
        Arrays.asList(
            "randoop.reflection.omitinputs.p.RInterface",
            "randoop.reflection.omitinputs.p.RHidden");

    Collection<TypedOperation> operations = createModel(classnames, null).getOperations();
    assertHasMethod("RInterface.r", operations);
    assertDoesNotHaveMethod("RHidden.r", operations);

    // A call to RInterface.r might dispatch to RHidden.r.
    operations = createModel(classnames, P + "RHidden\\.r\\(\\)").getOperations();
    assertDoesNotHaveMethod("RInterface.r", operations);
    assertDoesNotHaveMethod("RHidden.r", operations);
  }

  @Test
  public void testProtectedOverrideInOtherPackage() throws Exception {
    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate("randoop.reflection.omitinputs.p");
    OmitMethodsPredicate omitPredicate =
        new OmitMethodsPredicate(
            Collections.singletonList(
                Pattern.compile(
                    "^randoop\\.reflection\\.omitinputs\\.q\\.HOtherPackage\\.hProtected\\(\\)")));
    OperationExtractor extractor =
        OperationExtractor.extract(
            new ReflectionManager(accessibility),
            ClassOrInterfaceType.forClass(HOtherPackage.class),
            new DefaultReflectionPredicate(),
            omitPredicate,
            accessibility,
            null);
    // A call to HBase.hProtected might dispatch to HOtherPackage.hProtected.
    TypedClassOperation overridden =
        TypedOperation.forMethod(HBase.class.getDeclaredMethod("hProtected"));
    assertFalse(omitPredicate.shouldOmit(overridden));
    assertTrue(
        omitPredicate
            .omittingOverriddenMethods(extractor.getOmittedOperations())
            .shouldOmit(overridden));
  }

  /**
   * Tests that a method whose name is not a Java identifier, and that a test cannot call, does not
   * affect the other methods of its class.
   */
  @Test
  public void testInaccessibleMethodWithNonJavaName() throws Exception {
    String className = "randoop.reflection.omitinputs.p.HHyphen";
    for (String name : Arrays.asList(className, className + "$Nested")) {
      Class<?> c = loadWithHyphenatedMethod(name);
      OperationExtractor extractor =
          OperationExtractor.extract(
              new ReflectionManager(IS_PUBLIC),
              ClassOrInterfaceType.forClass(c),
              new DefaultReflectionPredicate(),
              new OmitMethodsPredicate(
                  Collections.singletonList(
                      Pattern.compile("^" + Pattern.quote(name + ".h()") + "$"))),
              IS_PUBLIC,
              null);
      assertEquals(name, 1, extractor.getOmittedOperations().size());
      assertHasMethod("h", extractor.getOmittedOperations());
      if (name.equals(className)) {
        assertHasMethod("usable", extractor.getOperations());
      }
    }
  }

  /**
   * Loads {@code p.HHyphen} or its member class, after renaming its method {@code hyphen_name} to
   * {@code hyphen-name}. A Java compiler cannot create such a method, but the Kotlin compiler can.
   *
   * @param className the name of the class to load
   * @return the class
   * @throws ClassNotFoundException if the class cannot be loaded
   */
  private static Class<?> loadWithHyphenatedMethod(String className) throws ClassNotFoundException {
    ClassLoader loader =
        new ClassLoader(OmitMethodsTest.class.getClassLoader()) {
          @Override
          protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.contains(".HHyphen")) {
              return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
              return loaded;
            }
            try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
              // ISO_8859_1 maps each byte to one character and back.
              String contents = new String(IOUtils.toByteArray(in), ISO_8859_1);
              byte[] bytes = contents.replace("hyphen_name", "hyphen-name").getBytes(ISO_8859_1);
              return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
              throw new ClassNotFoundException(name, e);
            }
          }
        };
    return loader.loadClass(className);
  }

  @Test
  public void testOmittedOperations() throws RandoopSpecificationError {
    Pattern omitpattern = Pattern.compile(P + "G\\.m1\\(\\)");
    // m1 is declared in G.
    assertOmittedGM1(
        ClassOrInterfaceType.forClass(randoop.reflection.omitinputs.p.G.class), omitpattern);
    // m1 is inherited from G.
    assertOmittedGM1(
        ClassOrInterfaceType.forClass(randoop.reflection.omitinputs.p.C.class), omitpattern);
  }

  /**
   * Asserts that extracting the operations of {@code type} omits exactly {@code G.m1}, and that the
   * omitted operation has {@code type} as its declaring type.
   *
   * @param type a type whose operations to extract
   * @param omitpattern the omit pattern, which should match {@code G.m1} and nothing else
   * @throws RandoopSpecificationError if a specification is malformed
   */
  private void assertOmittedGM1(ClassOrInterfaceType type, Pattern omitpattern)
      throws RandoopSpecificationError {
    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate("randoop.reflection");
    OperationExtractor extractor =
        OperationExtractor.extract(
            new ReflectionManager(accessibility),
            type,
            new DefaultReflectionPredicate(),
            new OmitMethodsPredicate(Collections.singletonList(omitpattern)),
            accessibility,
            null);
    assertDoesNotHaveMethod("m1", extractor.getOperations());
    assertHasMethod("m2", extractor.getOperations());
    Set<TypedOperation> omitted = new TreeSet<>(extractor.getOmittedOperations());
    assertEquals(1, omitted.size());
    assertHasMethod(type.getRuntimeClass().getSimpleName() + ".m1", omitted);
  }

  /**
   * Throws an error if {@code operations} has no method with the given name.
   *
   * @param methodName a method name, qualified by its simple class name
   * @param operations a collection of operations
   */
  private static void assertHasMethod(String methodName, Collection<TypedOperation> operations) {
    if (!hasMethodNamed(operations, methodName)) {
      throw new AssertionError(String.format("Expected %s, found %s", methodName, operations));
    }
  }

  /**
   * Throws an error if {@code operations} has a method with the given name.
   *
   * @param methodName a method name, qualified by its simple class name
   * @param operations a collection of operations
   */
  private static void assertDoesNotHaveMethod(
      String methodName, Collection<TypedOperation> operations) {
    if (hasMethodNamed(operations, methodName)) {
      throw new AssertionError(
          String.format("Expected not to find %s, found %s", methodName, operations));
    }
  }

  /**
   * Returns true if {@code operations} has a method with the given name.
   *
   * @param operations a collection of operations
   * @param name a method name, qualified by its simple class name
   * @return true if {@code operations} has a method with the given name
   */
  private static boolean hasMethodNamed(Collection<TypedOperation> operations, String name) {
    for (TypedOperation operation : operations) {
      if (operation.getName().endsWith("." + name)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns an operation model for the given classes.
   *
   * @param classnames the classes under test
   * @param omitRegex the omit-methods pattern, or null to omit nothing
   * @return an operation model for the given classes
   * @throws SignatureParseException if a signature cannot be parsed
   * @throws NoSuchMethodException if a method cannot be found
   * @throws RandoopClassNameError if a class cannot be loaded
   * @throws RandoopSpecificationError if a specification is invalid
   */
  private static OperationModel createModel(
      List<@ClassGetName String> classnames, @Nullable String omitRegex)
      throws SignatureParseException,
          NoSuchMethodException,
          RandoopClassNameError,
          RandoopSpecificationError {
    List<Pattern> omitMethods =
        omitRegex == null
            ? Collections.emptyList()
            : Collections.singletonList(Pattern.compile(omitRegex));
    return OperationModel.createModel(
        IS_PUBLIC,
        new DefaultReflectionPredicate(),
        omitMethods,
        new LinkedHashSet<>(classnames),
        new LinkedHashSet<>(),
        new ThrowClassNameError(),
        new ArrayList<>(),
        null);
  }
}
