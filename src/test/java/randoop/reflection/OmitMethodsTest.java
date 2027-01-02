package randoop.reflection;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.apache.commons.io.IOUtils;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.condition.RandoopSpecificationError;
import randoop.main.RandoopClassNameError;
import randoop.main.ThrowClassNameError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.omitinputs.p.C;
import randoop.reflection.omitinputs.p.G;
import randoop.reflection.omitinputs.p.HBase;
import randoop.reflection.omitinputs.p.LBase;
import randoop.reflection.omitinputs.p.LChild;
import randoop.reflection.omitinputs.p.LInterface;
import randoop.reflection.omitinputs.p.LOverloadChild;
import randoop.reflection.omitinputs.p.LRawChild;
import randoop.reflection.omitinputs.p.M1Interface;
import randoop.reflection.omitinputs.p.RInterface;
import randoop.reflection.omitinputs.p.ROverride;
import randoop.reflection.omitinputs.p.RRawInheritInterface;
import randoop.reflection.omitinputs.p.RRawOverrideInterface;
import randoop.reflection.omitinputs.p.UBase;
import randoop.reflection.omitinputs.p.UChild;
import randoop.reflection.omitinputs.p.UGenericChild;
import randoop.reflection.omitinputs.p.UGenericInterface;
import randoop.reflection.omitinputs.p.UInterface;
import randoop.reflection.omitinputs.p.UOverride;
import randoop.reflection.omitinputs.p.VGrandchild;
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
 * <p>Class {@code p.TChild} extends {@code p.TBase<String>} and implements {@code
 * p.TInterface<String>}. {@code TBase<T>} declares {@code t(T)} but does not implement {@code
 * TInterface<T>}, which declares {@code t(T)}.
 *
 * <p>Class {@code p.RChild} extends the raw type {@code p.RBounded} and implements {@code
 * p.RInterface<Object>}. {@code RBounded<U extends Number>} extends {@code p.RBase<U>}. {@code
 * RBase<T>} declares {@code r(T)} but does not implement {@code RInterface<T>}, which declares
 * {@code r(T)}.
 *
 * <p>Class {@code p.RGenericChild} extends the raw type {@code p.RGeneric}. {@code RGeneric<T>}
 * extends the non-generic class {@code p.RString}, which implements {@code RInterface<String>}.
 * {@code RString} and {@code RGenericChild} declare {@code r(String)}.
 *
 * <p>Classes {@code p.RRawOverride} and {@code p.RRawInherit} extend the raw type {@code
 * p.ROverride}. {@code ROverride<U extends Number>} extends {@code RBase<U>} and declares {@code
 * r(U)}. {@code RRawOverride} declares {@code r(Number)}. Classes {@code p.RRawOverrideInterface}
 * and {@code p.RRawInheritInterface} are similar, but also implement {@code RInterface<Object>}.
 * {@code RRawOverrideInterface} also declares {@code r(Integer)}.
 *
 * <p>Class {@code p.RInnerChild} extends the raw type {@code p.ROuter.Inner} and implements {@code
 * RInterface<Object>}. {@code Inner} is an inner class of {@code ROuter<T>}; it has no type
 * parameters and extends {@code RBase<String>}.
 *
 * <p>Class {@code p.COuter<T, U>} declares {@code r(T)} but does not implement {@code
 * RInterface<T>}. Its inner classes {@code Same}, {@code Swapped}, and {@code Plain} extend {@code
 * COuter}. Class {@code p.CChild} extends {@code COuter<String, Integer>.Plain} and implements
 * {@code RInterface<String>}.
 *
 * <p>Class {@code p.UBase<T>} declares the generic method {@code <U extends T> u(U)}. Classes
 * {@code p.UChild}, {@code p.UGenericChild}, and {@code p.UOverride} extend {@code UBase<String>}.
 * {@code UChild} implements {@code p.UInterface}, which declares {@code u(String)}. {@code
 * UGenericChild} implements {@code p.UGenericInterface}, which declares {@code <V extends String>
 * u(V)}. {@code UOverride} declares {@code u(String)}.
 *
 * <p>Class {@code p.LBase<T>} declares {@code l(T)}. Classes {@code p.LChild}, {@code p.LRawChild},
 * and {@code p.LOverloadChild} extend {@code LBase<List<String>>}, {@code LBase<List>}, and {@code
 * LBase<List<Integer>>}, respectively. Each implements {@code p.LInterface}, which declares {@code
 * l(List<String>)}.
 *
 * <p>Public class {@code p.VChild} extends non-public class {@code p.VBase<String>}, which
 * implements {@code v(T)} of {@code p.VInterface<T>}. {@code VChild} has a visibility bridge,
 * {@code v(Object)}. {@code p.VGrandchild} extends {@code VChild} and declares {@code v(String)}
 * and {@code v(Integer)}.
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
 * <p>Non-public class {@code p.RHidden} implements {@code p.NInterface}, which declares {@code
 * n()}. The implementation of {@code n()} is annotated as {@code @CheckRep}.
 */
public class OmitMethodsTest {

  /** The directory for the class files that a test compiles. */
  @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder();

  /** The names of the classes under test. */
  private static final List<@ClassGetName String> CLASSNAMES =
      Arrays.asList(
          "randoop.reflection.omitinputs.p.M1Interface",
          "randoop.reflection.omitinputs.p.E",
          "randoop.reflection.omitinputs.p.G",
          "randoop.reflection.omitinputs.p.P",
          "randoop.reflection.omitinputs.p.C",
          "randoop.reflection.omitinputs.q.D");

  /** The names of {@code p.VInterface} and of the public classes that implement it. */
  private static final List<@ClassGetName String> V_CLASSNAMES =
      Arrays.asList(
          "randoop.reflection.omitinputs.p.VInterface",
          "randoop.reflection.omitinputs.p.VChild",
          "randoop.reflection.omitinputs.p.VGrandchild");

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
  public void testGenericMethodImplementedViaInheritedMethod() throws Exception {
    // TChild implements TInterface<String>.t via TBase<String>.t.
    Collection<TypedOperation> operations =
        createModel(
                Arrays.asList(
                    "randoop.reflection.omitinputs.p.TInterface",
                    "randoop.reflection.omitinputs.p.TBase",
                    "randoop.reflection.omitinputs.p.TChild"),
                P + "TBase\\.t\\(")
            .getOperations();
    assertDoesNotHaveMethod("TBase<T>.t", operations);
    assertDoesNotHaveMethod("TInterface<T>.t", operations);
  }

  @Test
  public void testMethodInheritedViaRawType() throws Exception {
    // RChild implements RInterface<Object>.r via RBase.r, because the supertypes of a raw type are
    // erased.
    Collection<TypedOperation> operations =
        createModel(
                Arrays.asList(
                    "randoop.reflection.omitinputs.p.RInterface",
                    "randoop.reflection.omitinputs.p.RBase",
                    "randoop.reflection.omitinputs.p.RChild"),
                P + "RBase\\.r\\(")
            .getOperations();
    assertDoesNotHaveMethod("RBase<T>.r", operations);
    assertDoesNotHaveMethod("RInterface<T>.r", operations);
  }

  @Test
  public void testMethodOverriddenViaRawType() throws Exception {
    // The raw type RGeneric extends the non-generic class RString, which implements
    // RInterface<String>.
    Collection<TypedOperation> operations =
        createModel(
                Arrays.asList(
                    "randoop.reflection.omitinputs.p.RInterface",
                    "randoop.reflection.omitinputs.p.RString",
                    "randoop.reflection.omitinputs.p.RGenericChild"),
                P + "RGenericChild\\.r\\(")
            .getOperations();
    assertDoesNotHaveMethod("RGenericChild.r", operations);
    assertDoesNotHaveMethod("RString.r", operations);
    assertDoesNotHaveMethod("RInterface<T>.r", operations);
  }

  @Test
  public void testMethodOverriddenViaBridgeOfRawType() throws Exception {
    // A call to RBase.r dispatches to the bridge method ROverride.r(Object), which calls
    // RRawOverride.r(Number).
    Collection<TypedOperation> operations =
        createModel(
                Arrays.asList(
                    "randoop.reflection.omitinputs.p.RBase",
                    "randoop.reflection.omitinputs.p.RRawOverride"),
                P + "RRawOverride\\.r\\(")
            .getOperations();
    assertDoesNotHaveMethod("RRawOverride.r", operations);
    assertDoesNotHaveMethod("RBase<T>.r", operations);
  }

  @Test
  public void testOverridingMethodInheritedViaRawType() throws Exception {
    // RRawInherit inherits ROverride.r, which overrides RBase.r.  ROverride is not under test.
    Collection<TypedOperation> operations =
        createModel(
                Arrays.asList(
                    "randoop.reflection.omitinputs.p.RBase",
                    "randoop.reflection.omitinputs.p.RRawInherit"),
                P + "ROverride\\.r\\(")
            .getOperations();
    assertDoesNotHaveMethod("RRawInherit.r", operations);
    assertDoesNotHaveMethod("RBase<T>.r", operations);
  }

  @Test
  public void testInterfaceOfReceiverImplementedViaRawType() throws Exception {
    // A call to RInterface.r dispatches to the bridge method ROverride.r(Object), which calls
    // RRawOverrideInterface.r(Number) or ROverride.r(Number).  Only the receiver class implements
    // RInterface.
    TypedClassOperation interfaceR =
        TypedOperation.forMethod(RInterface.class.getMethod("r", Object.class));
    assertTrue(
        omittingOverriddenMethods(
                TypedOperation.forMethod(
                    RRawOverrideInterface.class.getDeclaredMethod("r", Number.class)),
                RRawOverrideInterface.class)
            .shouldOmit(interfaceR));
    assertTrue(
        omittingOverriddenMethods(
                TypedOperation.forMethod(ROverride.class.getDeclaredMethod("r", Number.class)),
                RRawInheritInterface.class)
            .shouldOmit(interfaceR));
    // r(Integer) is an overload that overrides nothing.
    assertFalse(
        omittingOverriddenMethods(
                TypedOperation.forMethod(
                    RRawOverrideInterface.class.getDeclaredMethod("r", Integer.class)),
                RRawOverrideInterface.class)
            .shouldOmit(interfaceR));
  }

  @Test
  public void testMethodInheritedViaRawInnerClass() throws Exception {
    // RInnerChild implements RInterface<Object>.r via RBase.r.  ROuter.Inner has no type
    // parameters, but it is a raw type because ROuter is raw, so its supertypes are erased.
    Collection<TypedOperation> operations =
        createModel(
                Arrays.asList(
                    "randoop.reflection.omitinputs.p.RInterface",
                    "randoop.reflection.omitinputs.p.RBase",
                    "randoop.reflection.omitinputs.p.RInnerChild"),
                P + "RBase\\.r\\(")
            .getOperations();
    assertDoesNotHaveMethod("RBase<T>.r", operations);
    assertDoesNotHaveMethod("RInterface<T>.r", operations);
  }

  @Test
  public void testMethodInheritedFromEnclosingClass() throws Exception {
    // Each class implements RInterface.r via COuter.r.
    for (@ClassGetName String classname :
        Arrays.asList(
            "randoop.reflection.omitinputs.p.COuter$Same",
            "randoop.reflection.omitinputs.p.COuter$Swapped",
            "randoop.reflection.omitinputs.p.CChild")) {
      OperationModel model = createModel(Collections.singletonList(classname), P + "COuter\\.r\\(");
      assertTrue(
          classname,
          model
              .getOmitMethodsPredicate()
              .shouldOmit(TypedOperation.forMethod(RInterface.class.getMethod("r", Object.class))));
    }
  }

  @Test
  public void testInheritedGenericMethod() throws Exception {
    TypedClassOperation baseU = TypedOperation.forMethod(UBase.class.getMethod("u", Object.class));
    // UBase.u is generic and UInterface.u is not, so UBase.u does not implement UInterface.u.
    assertFalse(
        omittingOverriddenMethods(baseU, UChild.class)
            .shouldOmit(TypedOperation.forMethod(UInterface.class.getMethod("u", String.class))));
    // UGenericChild implements UGenericInterface.u via UBase.u.
    assertTrue(
        omittingOverriddenMethods(baseU, UGenericChild.class)
            .shouldOmit(
                TypedOperation.forMethod(UGenericInterface.class.getMethod("u", String.class))));
  }

  @Test
  public void testParameterizedParameterType() throws Exception {
    TypedClassOperation baseL = TypedOperation.forMethod(LBase.class.getMethod("l", Object.class));
    TypedClassOperation interfaceL =
        TypedOperation.forMethod(LInterface.class.getMethod("l", List.class));
    assertTrue(omittingOverriddenMethods(baseL, LChild.class).shouldOmit(interfaceL));
    assertTrue(omittingOverriddenMethods(baseL, LRawChild.class).shouldOmit(interfaceL));
    // LBase.l(List<Integer>) does not implement LInterface.l(List<String>).
    assertEquals("LInterface", ((LInterface) new LOverloadChild()).l(Collections.emptyList()));
    assertFalse(omittingOverriddenMethods(baseL, LOverloadChild.class).shouldOmit(interfaceL));
  }

  @Test
  public void testGenericMethodOverriddenByNonGenericMethod() throws Exception {
    TypedClassOperation overrideU =
        TypedOperation.forMethod(UOverride.class.getMethod("u", String.class));
    assertTrue(
        omittingOverriddenMethods(overrideU, UOverride.class)
            .shouldOmit(TypedOperation.forMethod(UBase.class.getMethod("u", Object.class))));
  }

  /**
   * Tests a class hierarchy in which the full text of a type argument would exhaust memory. Each of
   * the classes {@code D1} through {@code D11} uses its type parameter 8 times in the type argument
   * that it passes to its superclass, so the full text of the type argument of {@code D0} has more
   * than 8<sup>11</sup> characters.
   */
  @Test
  public void testDeepHierarchy() throws Exception {
    Path dir = temporaryFolder.getRoot().toPath();
    String d0 = "class D0<T> { public void d(int i) {} public void d(T t) {} }";
    // The running time of javac is exponential in the depth of the hierarchy. Therefore, compile
    // the lower half of the hierarchy against a placeholder for D5, whose class file the second
    // compilation overwrites.
    UnreadableTypesTest.compile(
        dir,
        "LowerHalf",
        "import java.util.Map;",
        d0,
        "class D5<T> extends D0<Map<T, T>> {}",
        deepClasses(6, 11),
        "class Leaf extends D11<String> {",
        "  @Override public void d(int i) {}",
        "  @Override public void d(Map m) {}",
        "}");
    UnreadableTypesTest.compile(dir, "UpperHalf", "import java.util.Map;", d0, deepClasses(1, 5));

    try (URLClassLoader loader = new URLClassLoader(new URL[] {dir.toUri().toURL()})) {
      Class<?> base = loader.loadClass("D0");
      Class<?> leaf = loader.loadClass("Leaf");
      TypedClassOperation baseInt = TypedOperation.forMethod(base.getMethod("d", int.class));
      TypedClassOperation baseT = TypedOperation.forMethod(base.getMethod("d", Object.class));
      OmitMethodsPredicate omitInt =
          omittingOverriddenMethods(TypedOperation.forMethod(leaf.getMethod("d", int.class)), leaf);
      assertTrue(omitInt.shouldOmit(baseInt));
      assertFalse(omitInt.shouldOmit(baseT));
      OmitMethodsPredicate omitMap =
          omittingOverriddenMethods(TypedOperation.forMethod(leaf.getMethod("d", Map.class)), leaf);
      assertTrue(omitMap.shouldOmit(baseT));
      assertFalse(omitMap.shouldOmit(baseInt));
    }
  }

  /**
   * Returns the declarations of classes {@code D<first>} through {@code D<last>}. Each class {@code
   * Di<T>} extends class {@code Dj}, where j = i-1, and uses {@code T} 8 times in the type argument
   * of {@code Dj}.
   *
   * @param first the number of the first class to declare
   * @param last the number of the last class to declare
   * @return Java source code for the classes
   */
  private static String deepClasses(int first, int last) {
    String map2 = "Map<T, T>";
    String map4 = "Map<" + map2 + ", " + map2 + ">";
    String map8 = "Map<" + map4 + ", " + map4 + ">";
    StringBuilder result = new StringBuilder();
    for (int i = first; i <= last; i++) {
      result.append(String.format("class D%d<T> extends D%d<%s> {}%n", i, i - 1, map8));
    }
    return result.toString();
  }

  /**
   * Returns a predicate that omits only the methods that {@code operation} overrides as a member of
   * {@code receiverClass}.
   *
   * @param operation a method call
   * @param receiverClass the class that declares or inherits the method
   * @return a predicate that omits the methods that {@code operation} overrides
   */
  private static OmitMethodsPredicate omittingOverriddenMethods(
      TypedClassOperation operation, Class<?> receiverClass) {
    return OmitMethodsPredicate.NO_OMISSION.omittingOverriddenMethods(
        Collections.singletonList(
            operation.getOperationForType(ClassOrInterfaceType.forClass(receiverClass))));
  }

  @Test
  public void testOverriddenVisibilityBridge() throws Exception {
    // A call to VChild.v or VInterface.v might dispatch to VGrandchild.v(String).
    for (String regex :
        Arrays.asList("VGrandchild\\.v\\(", "VGrandchild\\.v\\(java\\.lang\\.String\\)")) {
      Collection<TypedOperation> operations = createModel(V_CLASSNAMES, P + regex).getOperations();
      assertDoesNotHaveMethod("VChild.v", operations);
      assertDoesNotHaveMethod("VInterface<T>.v", operations);
    }
  }

  @Test
  public void testOverloadOfVisibilityBridge() throws Exception {
    // VGrandchild.v(Integer) does not override the method that VChild exposes.
    Collection<TypedOperation> operations =
        createModel(V_CLASSNAMES, P + "VGrandchild\\.v\\(java\\.lang\\.Integer\\)").getOperations();
    assertHasMethod("VGrandchild.v", operations);
    assertHasMethod("VChild.v", operations);
    assertHasMethod("VInterface<T>.v", operations);
  }

  @Test
  public void testOmittedVisibilityBridge() throws Exception {
    // A call to VInterface.v might dispatch to VChild's visibility bridge.
    OperationModel model = createModel(V_CLASSNAMES, P + "VChild\\.v\\(");
    Collection<TypedOperation> operations = model.getOperations();
    assertDoesNotHaveMethod("VChild.v", operations);
    assertDoesNotHaveMethod("VInterface<T>.v", operations);
    // VGrandchild.v(String) overrides VChild.v, so it is not omitted.
    assertFalse(
        model
            .getOmitMethodsPredicate()
            .shouldOmit(TypedOperation.forMethod(VGrandchild.class.getMethod("v", String.class))));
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
            "randoop.reflection.omitinputs.p.NInterface",
            "randoop.reflection.omitinputs.p.RHidden");

    Collection<TypedOperation> operations = createModel(classnames, null).getOperations();
    assertHasMethod("NInterface.n", operations);
    assertDoesNotHaveMethod("RHidden.n", operations);

    // A call to NInterface.n might dispatch to RHidden.n.
    operations = createModel(classnames, P + "RHidden\\.n\\(\\)").getOperations();
    assertDoesNotHaveMethod("NInterface.n", operations);
    assertDoesNotHaveMethod("RHidden.n", operations);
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
