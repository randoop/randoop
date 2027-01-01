package randoop.reflection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_NOT_PRIVATE;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.lang.reflect.GenericSignatureFormatError;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Collections;
import java.util.Currency;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.plumelib.util.CollectionsPlume;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.sequence.Sequence;
import randoop.sequence.SequenceCollection;
import randoop.types.ClassOrInterfaceType;
import randoop.types.JavaTypes;
import randoop.types.Type;
import randoop.types.UnreadableTypes;

/**
 * Tests that Randoop recognizes a type whose declaration reflection cannot read. The tests compile
 * the classes {@code Absent} and {@code AbsentOuter} and then delete their class files.
 */
public class UnreadableTypesTest {

  /** The readable classes that {@link ReflectionManager} should visit within {@code Fields}. */
  private static final List<String> READABLE_NESTED =
      Arrays.asList(
          "Fields$ReadableNested",
          "Fields$Nested$ReadableInUnreadable",
          "Fields$NestedBound$ReadableInBound");

  /** Omits the method {@code omitted()} of {@code Util} and of {@code GenericUtil}. */
  private static final OmitMethodsPredicate OMIT_UTIL =
      new OmitMethodsPredicate(Arrays.asList(Pattern.compile("Util\\.omitted\\(\\)")));

  /** The directory that contains the classes that {@link #loader} loads. */
  @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder();

  /** Loads the classes that {@link #setUp} compiles. */
  private URLClassLoader loader;

  /** Compiles the classes, and deletes the class files of the absent classes. */
  @Before
  public void setUp() throws Exception {
    Path dir = temporaryFolder.getRoot().toPath();
    Path source = dir.resolve("Fields.java");
    Files.write(
        source,
        Arrays.asList(
            "import java.util.List;",
            "class Absent {}",
            "class AbsentOuter { static class Nested {} }",
            "class ChildOfNested extends AbsentOuter.Nested {}",
            "interface Tag<T> {}",
            "class InterfaceArgument implements Comparable<InterfaceArgument>, Tag<Absent> {",
            "  public int compareTo(InterfaceArgument other) { return 0; }",
            "  class Inner {}",
            "}",
            "abstract class SuperclassArgument extends java.util.AbstractList<Absent> {}",
            "class Child extends InterfaceArgument {}",
            "class GenericArgument<T> implements Tag<Absent> {}",
            "class Bound<T extends Absent> { class Inner {} static class Nested {} enum E { A } }",
            "class Outer<T> { class Inner {} }",
            "class Cell<T> {",
            "  T get() { return null; }",
            "  static <U> U id(U u) { return u; }",
            "  static <C extends Cell<?>> C sameCell(C c) { return c; }",
            "}",
            "class InterfaceArgumentCell extends Cell<InterfaceArgument> {}",
            "class ChildOfInterfaceArgumentCell extends InterfaceArgumentCell {}",
            "class StringCell extends Cell<String> {}",
            "class Base {",
            "  public static int inheritedStatic() { return 1; }",
            "  public int omitted() { return 2; }",
            "  public int inherited() { return 3; }",
            "}",
            "interface Constants { int INHERITED_CONSTANT = 4; }",
            "class GenericBase<T> { public static int genericStatic() { return 5; } }",
            "class Middle extends GenericBase<String> {}",
            "class Util extends Base implements Constants, Tag<Absent> {",
            "  public static final int CONSTANT = 6;",
            "  public int field;",
            "  public Util() {}",
            "  public static int declaredStatic() { return 7; }",
            "  public static Util create() { return null; }",
            "  public int omitted() { return 8; }",
            "}",
            "class GenericUtil<T extends Absent> extends Base {",
            "  public static int declaredStatic() { return 9; }",
            "  public int omitted() { return 10; }",
            "}",
            "class ChildOfAbsent extends Absent {}",
            "class AbsentInPrivate extends Base {",
            "  public int omitted() { return 15; }",
            "  private void privateMethod(Absent a) {}",
            "}",
            "class AbsentInPrivateChild extends AbsentInPrivate {",
            "  public int omitted() { return 16; }",
            "}",
            "class AbsentInPublic extends Base {",
            "  public int omitted() { return 17; }",
            "  public void publicMethod(Absent a) {}",
            "}",
            "class AbsentInPublicChild extends AbsentInPublic {",
            "  public int omitted() { return 18; }",
            "}",
            "class LinkageErrorArgument extends Base implements Tag<ChildOfAbsent> {",
            "  public int omitted() { return 19; }",
            "}",
            "class Parameters {",
            "  public <C extends Comparable<Absent>> void absentBound(C c) {}",
            "  public void linkageErrorArgument(List<ChildOfAbsent> l) {}",
            "}",
            "class ParametersChild extends Parameters {",
            "  public <C extends Comparable<Absent>> void absentBound(C c) {}",
            "  public void linkageErrorArgument(List<ChildOfAbsent> l) {}",
            "}",
            "class MiddleUtil extends Middle implements Tag<Absent> {}",
            "enum EnumUtil implements Tag<Absent> { A; public static int inEnum() { return 11; } }",
            "class Expansive<T> extends Cell<Expansive<Expansive<T>>> {}",
            "public class Fields {",
            "  public InterfaceArgument interfaceArgument;",
            "  public ChildOfNested absentOuter;",
            "  public GenericArgument<String> genericArgument;",
            "  public Bound<?>.Inner innerOfBound;",
            "  public SuperclassArgument superclassArgument;",
            "  public Child child;",
            "  public InterfaceArgumentCell supertypeArgument;",
            "  public ChildOfInterfaceArgumentCell childSupertypeArgument;",
            "  public List<InterfaceArgumentCell> nestedSupertypeArgument;",
            "  public Expansive<InterfaceArgument> expansiveArgument;",
            "  public Bound<?> bound;",
            "  @SuppressWarnings(\"rawtypes\") public Bound rawBound;",
            "  public InterfaceArgument[][] array;",
            "  public List<InterfaceArgument> typeArgument;",
            "  public List<? extends InterfaceArgument> wildcardBound;",
            "  public Outer<InterfaceArgument>.Inner enclosingArgument;",
            "  public InterfaceArgument.Inner inner;",
            "  public Bound.Nested nested;",
            "  public Bound.E nestedEnum;",
            "  public int primitive;",
            "  public int[] primitiveArray;",
            "  public List<? super String> present;",
            "  public Outer<String>.Inner presentInner;",
            "  public StringCell presentSupertypeArgument;",
            "  public Cell<? extends Comparable<String>> extendsComparable;",
            "  public Cell<? super Comparable<String>> superComparable;",
            "  public Cell<?> unboundedCell;",
            "  public Expansive<String> expansive;",
            "  public static class Nested implements Tag<Absent> {",
            "    public Absent absent() { return null; }",
            "    public static class ReadableInUnreadable {}",
            "  }",
            "  public static class NestedBound<T extends Absent> {",
            "    public class Inner {}",
            "    public static class ReadableInBound {}",
            "  }",
            "  public static class NestedLinkageError implements Tag<Absent> {",
            "    public static class ChildOfAbsent extends Absent {}",
            "  }",
            "  public enum NestedEnum implements Tag<Absent> {",
            "    A;",
            "    public static int inEnum(java.util.Locale l) { return 12; }",
            "    public static class InEnum {}",
            "  }",
            "  public static class NestedUtil implements Tag<Absent> {",
            "    public static java.util.Currency staticField;",
            "    public java.util.Random instanceField;",
            "    public static int staticMethod(java.util.BitSet b) { return 13; }",
            "    public int instanceMethod(java.util.Calendar c) { return 14; }",
            "  }",
            "  public static class ReadableNested {}",
            "  public static Nested readsAbsent() { return null; }",
            "  public static String doesNotReadAbsent() { return null; }",
            "}"));
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    assertEquals(0, compiler.run(null, null, null, "-d", dir.toString(), source.toString()));
    Files.delete(dir.resolve("Absent.class"));
    Files.delete(dir.resolve("AbsentOuter.class"));
    loader = new URLClassLoader(new URL[] {dir.toUri().toURL()});
  }

  /** Closes {@link #loader}. */
  @After
  public void tearDown() throws Exception {
    loader.close();
  }

  /**
   * Returns the type of a field of the class {@code Fields}.
   *
   * @param name the name of a field
   * @return the type of the field
   */
  private Type fieldType(String name) throws Exception {
    return Type.forType(loader.loadClass("Fields").getField(name).getGenericType());
  }

  /** Tests types whose declarations reflection cannot read. */
  @Test
  public void testUnreadable() throws Exception {
    for (String name :
        Arrays.asList(
            "interfaceArgument",
            "superclassArgument",
            "genericArgument",
            "child",
            "expansiveArgument",
            "bound",
            "innerOfBound",
            "array",
            "typeArgument",
            "wildcardBound",
            "enclosingArgument")) {
      assertEquals(
          name,
          "java.lang.TypeNotPresentException: Type Absent not present",
          UnreadableTypes.findReadError(fieldType(name)));
    }
    assertEquals(
        "java.lang.NoClassDefFoundError: AbsentOuter",
        UnreadableTypes.findReadError(fieldType("absentOuter")));
    // The generic form of a class, whose type arguments are type variables.
    assertNotNull(
        UnreadableTypes.findReadError(
            ClassOrInterfaceType.forClass(loader.loadClass("GenericArgument"))));
  }

  /**
   * Tests types whose declarations reflection can read. A class is readable even if reflection
   * cannot read the supertypes of the class in which it is nested, or, for a static nested class,
   * the type parameters of that class. The raw type of a class is readable even if reflection
   * cannot read the type parameters of the class. A class is readable even if a type argument of a
   * supertype is unreadable.
   */
  @Test
  public void testReadable() throws Exception {
    for (String name :
        Arrays.asList(
            "inner",
            "nested",
            "nestedEnum",
            "rawBound",
            "primitive",
            "primitiveArray",
            "present",
            "presentInner",
            "presentSupertypeArgument",
            "supertypeArgument",
            "childSupertypeArgument",
            "nestedSupertypeArgument",
            "expansive")) {
      assertNull(name, UnreadableTypes.findReadError(fieldType(name)));
    }
    assertNull(UnreadableTypes.findReadError(JavaTypes.VOID_TYPE));
    assertNull(UnreadableTypes.findReadError(JavaTypes.NULL_TYPE));
    assertNull(UnreadableTypes.findReadError(JavaTypes.COMPARABLE_TYPE));
    assertNull(UnreadableTypes.findReadError(ClassOrInterfaceType.forClass(Enum.class)));
  }

  /**
   * Tests that Randoop can test the assignability of a type whose supertype has an unreadable type
   * argument. Comparing that type argument with the bound of a wildcard reads the supertypes of the
   * type argument, which fails.
   */
  @Test
  public void testAssignability() throws Exception {
    for (String name : Arrays.asList("supertypeArgument", "childSupertypeArgument")) {
      Type type = fieldType(name);
      assertFalse(name, fieldType("extendsComparable").isAssignableFrom(type));
      assertFalse(name, fieldType("superComparable").isAssignableFrom(type));
      assertTrue(name, fieldType("unboundedCell").isAssignableFrom(type));
    }
  }

  /**
   * Tests that the name of a static nested class does not depend on the type parameters of the
   * class that encloses it.
   */
  @Test
  public void testNameOfStaticNestedClass() throws Exception {
    assertEquals("Bound$Nested", fieldType("nested").toString());
    assertEquals("Bound$E", fieldType("nestedEnum").toString());
  }

  /**
   * Tests that {@link DeclarationExtractor} collects the raw type of an unreadable class, and that
   * it visits the other nested classes of a class that has an unreadable nested class, and the
   * readable classes that are nested in the unreadable nested class. The set is sorted, as it is in
   * Randoop, because comparing an unreadable generic type to itself fails.
   */
  @Test
  public void testDeclarationExtractor() throws Exception {
    Set<ClassOrInterfaceType> classTypes = new TreeSet<>();
    ReflectionManager manager = new ReflectionManager(IS_PUBLIC);
    manager.apply(
        new DeclarationExtractor(classTypes, new DefaultReflectionPredicate()),
        loader.loadClass("Fields"));
    Set<ClassOrInterfaceType> expected = new TreeSet<>();
    expected.add(ClassOrInterfaceType.forClass(loader.loadClass("Fields")));
    for (String className :
        Arrays.asList(
            "Fields$Nested",
            "Fields$NestedBound",
            "Fields$NestedBound$Inner",
            "Fields$NestedEnum",
            "Fields$NestedLinkageError",
            "Fields$NestedUtil")) {
      expected.add(ClassOrInterfaceType.forType(loader.loadClass(className)));
    }
    for (String className : READABLE_NESTED) {
      expected.add(ClassOrInterfaceType.forClass(loader.loadClass(className)));
    }
    assertEquals(expected, classTypes);
  }

  /**
   * Tests that {@link TypeExtractor} visits the other nested classes of a class that has an
   * unreadable nested class, and the readable classes that are nested in the unreadable nested
   * class. Of the other members of an unreadable nested class, it visits only those that {@link
   * OperationExtractor} uses, which are static.
   */
  @Test
  public void testTypeExtractor() throws Exception {
    Set<Type> inputTypes = new LinkedHashSet<>();
    new ReflectionManager(IS_PUBLIC)
        .apply(new TypeExtractor(inputTypes, IS_PUBLIC), loader.loadClass("Fields"));
    for (String className : READABLE_NESTED) {
      assertTrue(className, inputTypes.contains(Type.forClass(loader.loadClass(className))));
    }
    for (Class<?> c : Arrays.asList(BitSet.class, Currency.class, Locale.class)) {
      assertTrue(c.getName(), inputTypes.contains(Type.forClass(c)));
    }
    for (Class<?> c : Arrays.asList(Calendar.class, Random.class)) {
      assertFalse(c.getName(), inputTypes.contains(Type.forClass(c)));
    }
  }

  /** Tests that {@link OperationExtractor} omits only an operation that has an unreadable type. */
  @Test
  public void testOperationExtractor() throws Exception {
    List<String> names =
        CollectionsPlume.mapList(
            TypedOperation::getName, OperationExtractor.operations(loader.loadClass("Fields")));
    assertTrue(names.toString(), names.contains("Fields.doesNotReadAbsent"));
    assertFalse(names.toString(), names.contains("Fields.readsAbsent"));
  }

  /**
   * Tests that, for an unreadable class, {@link OperationExtractor} uses only the static members
   * that no generic class declares and whose types are readable.
   */
  @Test
  public void testOperationExtractorUnreadableClass() throws Exception {
    assertEquals(
        Arrays.asList(
            "Base.inheritedStatic",
            "Constants.<get>(INHERITED_CONSTANT)",
            "Util.<get>(CONSTANT)",
            "Util.declaredStatic"),
        operationNames(extract("Util")));
    // GenericUtil inherits this method from Base, which is not generic.
    assertEquals(Arrays.asList("Base.inheritedStatic"), operationNames(extract("GenericUtil")));
    assertEquals(Arrays.asList(), operationNames(extract("MiddleUtil")));
    assertEquals(Arrays.asList("EnumUtil.inEnum"), operationNames(extract("EnumUtil")));
  }

  /**
   * Tests that {@link OperationExtractor} does not abort if a supertype has the wrong number of
   * type arguments, because {@code Generic} was recompiled with another type parameter. A test
   * cannot name the field {@code HIDDEN} through {@code Visible}, so the extractor reads the
   * supertypes of {@code Visible}.
   */
  @Test
  public void testWrongNumberOfTypeArguments() throws Exception {
    Path dir = temporaryFolder.newFolder().toPath();
    compile(
        dir,
        "Visible",
        "package mismatch;",
        "class Generic<T> {}",
        "class Declaring extends Generic<String> { public static final int HIDDEN = 1; }",
        "class Hiding extends Declaring { private static int HIDDEN; }",
        "public class Visible extends Hiding { public static int usable() { return 2; } }");
    compile(dir, "Generic", "package mismatch;", "class Generic<T, U> {}");
    try (URLClassLoader mismatchLoader = new URLClassLoader(new URL[] {dir.toUri().toURL()})) {
      List<String> names =
          CollectionsPlume.mapList(
              TypedOperation::getName,
              OperationExtractor.operations(mismatchLoader.loadClass("mismatch.Visible")));
      assertEquals(Arrays.asList("mismatch.Visible.usable"), names);
    }
  }

  /**
   * Compiles a source file, and writes its class files under the directory that contains it.
   *
   * @param dir the directory in which to write the source file and the class files
   * @param className the simple name of a class, which determines the name of the source file
   * @param lines the lines of the source file
   */
  private static void compile(Path dir, String className, String... lines) throws Exception {
    Path source = dir.resolve(className + ".java");
    Files.write(source, Arrays.asList(lines));
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    assertEquals(0, compiler.run(null, null, null, "-d", dir.toString(), source.toString()));
  }

  /**
   * Compiles the class {@code Bridges}, deletes the class file of {@code Bridges.AbsentArg}, and
   * returns a class loader for the other classes. Each member class of {@code Bridges} whose name
   * ends with "Child" contains a visibility bridge {@code exposed()}. The name of the class tells
   * whether a private or a public method mentions {@code AbsentArg}, and whether the class or its
   * superclass declares that method.
   *
   * @return a class loader for the compiled classes
   */
  private URLClassLoader bridgeLoader() throws Exception {
    Path dir = temporaryFolder.newFolder().toPath();
    compile(
        dir,
        "Bridges",
        "public class Bridges {",
        "  static class AbsentArg {}",
        "  public interface Exposed { void exposed(); }",
        "  static class Base { public void exposed() {} }",
        "  static class PrivateBase {",
        "    public void exposed() {}",
        "    private void privateMethod(AbsentArg a) {}",
        "  }",
        "  static class PublicBase {",
        "    public void exposed() {}",
        "    public static void publicMethod(AbsentArg a) {}",
        "  }",
        "  public static class PrivateInChild extends Base implements Exposed {",
        "    private void privateMethod(AbsentArg a) {}",
        "  }",
        "  public static class PrivateInBaseChild extends PrivateBase implements Exposed {}",
        "  public static class PublicInBaseChild extends PublicBase {}",
        "  public static class PrivateInChildSub extends PrivateInChild {}",
        "  public static class PrivateInBaseChildSub extends PrivateInBaseChild {}",
        "}");
    Files.delete(dir.resolve("Bridges$AbsentArg.class"));
    return new URLClassLoader(new URL[] {dir.toUri().toURL()});
  }

  /**
   * Tests that {@link DefaultReflectionPredicate#getExposedMethod} recognizes a visibility bridge
   * even if reflection cannot list the non-public methods of the class that declares the bridge, or
   * of the superclass that declares the exposed method.
   */
  @Test
  public void testVisibilityBridgeAbsentClassInPrivateMethod() throws Exception {
    try (URLClassLoader bridgeLoader = bridgeLoader()) {
      Method inChild = bridgeLoader.loadClass("Bridges$PrivateInChild").getMethod("exposed");
      assertTrue(inChild.isBridge());
      assertEquals(
          bridgeLoader.loadClass("Bridges$Base").getMethod("exposed"),
          DefaultReflectionPredicate.getExposedMethod(inChild));

      Method inBase = bridgeLoader.loadClass("Bridges$PrivateInBaseChild").getMethod("exposed");
      assertTrue(inBase.isBridge());
      assertEquals(
          bridgeLoader.loadClass("Bridges$PrivateBase").getMethod("exposed"),
          DefaultReflectionPredicate.getExposedMethod(inBase));
    }
  }

  /**
   * Tests that {@link DefaultReflectionPredicate#getExposedMethod} returns null, rather than
   * throwing an exception, if reflection cannot list even the public methods of a superclass.
   */
  @Test
  public void testVisibilityBridgeAbsentClassInPublicMethod() throws Exception {
    try (URLClassLoader bridgeLoader = bridgeLoader()) {
      Method bridge =
          bridgeLoader.loadClass("Bridges$PublicInBaseChild").getDeclaredMethod("exposed");
      assertTrue(bridge.isBridge());
      assertNull(DefaultReflectionPredicate.getExposedMethod(bridge));
    }
  }

  /**
   * Tests that {@link DefaultReflectionPredicate#getExposedMethod} distinguishes a visibility
   * bridge from the bridge of an overriding method, even if reflection cannot read the return type
   * or a parameter type of the superclass method, because a type argument is a class whose
   * superclass is absent.
   */
  @Test
  public void testVisibilityBridgeLinkageErrorInSignature() throws Exception {
    Path dir = temporaryFolder.newFolder().toPath();
    compile(
        dir,
        "SignatureChild",
        "import java.util.List;",
        "class AbsentSuper {}",
        "class ChildOfAbsent extends AbsentSuper {}",
        "class SignatureBase<T> {",
        "  public List<ChildOfAbsent> inReturn(T x) { return null; }",
        "  public void inParameter(T x, List<ChildOfAbsent> l) {}",
        // The type of x is not T, because the JDK 8 javac creates no visibility bridge for a method
        // whose erased parameter types differ in the subclass.
        "  public void exposed(Object x, List<ChildOfAbsent> l) {}",
        "}",
        "public class SignatureChild extends SignatureBase<String> {",
        "  @Override public List<ChildOfAbsent> inReturn(String x) { return null; }",
        "  @Override public void inParameter(String x, List<ChildOfAbsent> l) {}",
        "  public void exposed(int overload, List<ChildOfAbsent> l) {}",
        "  private void exposed(Integer overload, List<ChildOfAbsent> l) {}",
        "  public static void exposed(Long overload, List<ChildOfAbsent> l) {}",
        "}");
    Files.delete(dir.resolve("AbsentSuper.class"));
    try (URLClassLoader signatureLoader = new URLClassLoader(new URL[] {dir.toUri().toURL()})) {
      Class<?> child = signatureLoader.loadClass("SignatureChild");
      Method inReturn = child.getDeclaredMethod("inReturn", Object.class);
      assertTrue(inReturn.isBridge());
      assertNull(DefaultReflectionPredicate.getExposedMethod(inReturn));

      Method inParameter = child.getDeclaredMethod("inParameter", Object.class, List.class);
      assertTrue(inParameter.isBridge());
      assertNull(DefaultReflectionPredicate.getExposedMethod(inParameter));

      Method exposed = child.getDeclaredMethod("exposed", Object.class, List.class);
      assertTrue(exposed.isBridge());
      assertEquals(
          signatureLoader
              .loadClass("SignatureBase")
              .getDeclaredMethod("exposed", Object.class, List.class),
          DefaultReflectionPredicate.getExposedMethod(exposed));
    }
  }

  /**
   * Tests that Randoop omits an interface method that an omitted visibility bridge implements, even
   * if reflection cannot list the non-public methods of the class that declares the bridge, or of
   * its superclass.
   */
  @Test
  public void testOmittedVisibilityBridgeAbsentClassInPrivateMethod() throws Exception {
    try (URLClassLoader bridgeLoader = bridgeLoader()) {
      TypedClassOperation implemented =
          TypedOperation.forMethod(bridgeLoader.loadClass("Bridges$Exposed").getMethod("exposed"));
      for (String className : Arrays.asList("PrivateInChild", "PrivateInBaseChild")) {
        OmitMethodsPredicate omitBridge =
            new OmitMethodsPredicate(
                Arrays.asList(Pattern.compile("\\$" + className + "\\.exposed\\(\\)")));
        // The subclass inherits the bridge.
        OperationExtractor extractor =
            OperationExtractor.extract(
                new ReflectionManager(IS_PUBLIC),
                ClassOrInterfaceType.forClass(
                    bridgeLoader.loadClass("Bridges$" + className + "Sub")),
                new DefaultReflectionPredicate(),
                omitBridge,
                IS_PUBLIC,
                null);
        OmitMethodsPredicate predicate =
            omitBridge.omittingOverriddenMethods(extractor.getOmittedOperations());
        assertTrue(className, predicate.shouldOmit(implemented));
      }
    }
  }

  /**
   * Tests that Randoop omits a public method that an omitted method overrides, even if reflection
   * cannot list the methods of the superclass because a private method mentions an absent class.
   */
  @Test
  public void testOverriddenMethodAbsentClassInPrivateMethod() throws Exception {
    assertOmitsOverridden("AbsentInPrivateChild", "AbsentInPrivate", "omitted");
    assertOmitsOverridden("AbsentInPrivateChild", "Base", "omitted");
  }

  /**
   * Tests that Randoop omits an overridden method of one superclass, even if reflection cannot list
   * even the public methods of another superclass.
   */
  @Test
  public void testOverriddenMethodAbsentClassInPublicMethod() throws Exception {
    assertOmitsOverridden("AbsentInPublicChild", "Base", "omitted");
  }

  /**
   * Tests that Randoop omits an overridden method, even if a type argument of a supertype is a
   * class whose superclass is absent.
   */
  @Test
  public void testOverriddenMethodLinkageErrorInSupertype() throws Exception {
    assertOmitsOverridden("LinkageErrorArgument", "Base", "omitted");
  }

  /** Tests that Randoop omits an overridden method whose parameter type has an unreadable bound. */
  @Test
  public void testOverriddenMethodAbsentClassInBound() throws Exception {
    assertOmitsOverridden("ParametersChild", "Parameters", "absentBound", Comparable.class);
  }

  /**
   * Tests that Randoop omits an overridden method, even if a type argument of a parameter type is a
   * class whose superclass is absent.
   */
  @Test
  public void testOverriddenMethodLinkageErrorInParameterType() throws Exception {
    assertOmitsOverridden("ParametersChild", "Parameters", "linkageErrorArgument", List.class);
  }

  /**
   * Asserts that omitting a method of {@code subclass} also omits the method of {@code superclass}
   * that it overrides.
   *
   * @param subclass the name of a class
   * @param superclass the name of a superclass of {@code subclass}
   * @param methodName the name of a public method that both classes declare
   * @param parameterTypes the erased parameter types of the method
   */
  private void assertOmitsOverridden(
      String subclass, String superclass, String methodName, Class<?>... parameterTypes)
      throws Exception {
    TypedClassOperation omitted =
        TypedOperation.forErasure(
            loader.loadClass(subclass).getDeclaredMethod(methodName, parameterTypes));
    TypedClassOperation overridden =
        TypedOperation.forErasure(
            loader.loadClass(superclass).getMethod(methodName, parameterTypes));
    OmitMethodsPredicate predicate =
        OmitMethodsPredicate.NO_OMISSION.omittingOverriddenMethods(Collections.singleton(omitted));
    assertTrue(superclass, predicate.shouldOmit(overridden));
  }

  /**
   * Tests that Randoop omits a method that an omitted method of an unreadable class overrides, but
   * not the other methods of the superclass.
   */
  @Test
  public void testOmittedMethodOfUnreadableClass() throws Exception {
    Class<?> base = loader.loadClass("Base");
    TypedClassOperation overridden = TypedOperation.forMethod(base.getMethod("omitted"));
    TypedClassOperation notOverridden = TypedOperation.forMethod(base.getMethod("inherited"));
    for (String className : Arrays.asList("Util", "GenericUtil")) {
      OmitMethodsPredicate predicate =
          OMIT_UTIL.omittingOverriddenMethods(extract(className).getOmittedOperations());
      assertTrue(className, predicate.shouldOmit(overridden));
      assertFalse(className, predicate.shouldOmit(notOverridden));
    }
  }

  /**
   * Tests that Randoop omits a method that an omitted method overrides, if the omitted method's
   * class extends a raw type whose generic signature is malformed.
   */
  @Test
  public void testMalformedSignatureOfRawSupertype() throws Exception {
    Path dir = temporaryFolder.newFolder().toPath();
    compile(
        dir,
        "RawUtil",
        "class RawBase { public void m(String s) {} }",
        "class Malformed<T> extends RawBase {}",
        "@SuppressWarnings(\"rawtypes\")",
        "public class RawUtil extends Malformed { @Override public void m(String s) {} }");
    // Corrupt the Signature attribute.  ISO_8859_1 maps each byte to one character.
    Path classFile = dir.resolve("Malformed.class");
    String contents = new String(Files.readAllBytes(classFile), StandardCharsets.ISO_8859_1);
    String corrupted = contents.replace("<T:Ljava/lang/Object;>", "<T;Ljava/lang/Object;>");
    assertFalse(contents.equals(corrupted));
    Files.write(classFile, corrupted.getBytes(StandardCharsets.ISO_8859_1));
    try (URLClassLoader malformedLoader = new URLClassLoader(new URL[] {dir.toUri().toURL()})) {
      assertThrows(
          GenericSignatureFormatError.class,
          () -> malformedLoader.loadClass("Malformed").getTypeParameters());
      TypedClassOperation omitted =
          TypedOperation.forMethod(
              malformedLoader.loadClass("RawUtil").getDeclaredMethod("m", String.class));
      TypedClassOperation overridden =
          TypedOperation.forMethod(
              malformedLoader.loadClass("RawBase").getDeclaredMethod("m", String.class));
      OmitMethodsPredicate predicate =
          OmitMethodsPredicate.NO_OMISSION.omittingOverriddenMethods(Arrays.asList(omitted));
      assertTrue(predicate.shouldOmit(overridden));
    }
  }

  /**
   * Tests that Randoop omits a method that an omitted method overrides, if a superclass of the
   * omitted method's class is nested in a class that is not present.
   */
  @Test
  public void testSupertypeNestedInAbsentClass() throws Exception {
    Path dir = temporaryFolder.newFolder().toPath();
    compile(
        dir,
        "NestedUtil",
        "interface Top { void m(String s); }",
        "class Enclosing {",
        "  public static class Nested implements Top { @Override public void m(String s) {} }",
        "}",
        "public class NestedUtil extends Enclosing.Nested {",
        "  @Override public void m(String s) {}",
        "}");
    Files.delete(dir.resolve("Enclosing.class"));
    try (URLClassLoader nestedLoader = new URLClassLoader(new URL[] {dir.toUri().toURL()})) {
      assertThrows(
          NoClassDefFoundError.class,
          () -> nestedLoader.loadClass("Enclosing$Nested").isMemberClass());
      TypedClassOperation omitted =
          TypedOperation.forMethod(
              nestedLoader.loadClass("NestedUtil").getDeclaredMethod("m", String.class));
      TypedClassOperation overridden =
          TypedOperation.forMethod(
              nestedLoader.loadClass("Top").getDeclaredMethod("m", String.class));
      OmitMethodsPredicate predicate =
          OmitMethodsPredicate.NO_OMISSION.omittingOverriddenMethods(Arrays.asList(omitted));
      assertTrue(predicate.shouldOmit(overridden));
    }
  }

  /**
   * Tests that Randoop omits a method that an omitted method overrides, if an overload of the
   * overridden method has a generic signature that mentions a class nested in a class that is not
   * present. Reading the parameter types of {@code f} fails, and so does reading the bound of the
   * type parameter of {@code g}. The supertypes of {@code OverloadUtil} are unreadable, but those
   * of its superclass are readable.
   */
  @Test
  public void testUnreadableOverload() throws Exception {
    Path dir = temporaryFolder.newFolder().toPath();
    compile(
        dir,
        "OverloadUtil",
        "class Missing {}",
        "interface OverloadTag<T> {}",
        "class Enclosing { public static class Nested<T> {} }",
        "class Ancestor {",
        "  public void f(String s) {}",
        "  public void f(Enclosing.Nested<String> n) {}",
        "  public void g(String s) {}",
        "  public <U extends Enclosing.Nested<String>> void g(U u) {}",
        "}",
        "class Parent extends Ancestor {",
        "  @Override public void f(String s) {}",
        "  @Override public void g(String s) {}",
        "}",
        "public class OverloadUtil extends Parent implements OverloadTag<Missing> {",
        "  @Override public void f(String s) {}",
        "  @Override public void g(String s) {}",
        "}");
    Files.delete(dir.resolve("Missing.class"));
    Files.delete(dir.resolve("Enclosing.class"));
    try (URLClassLoader overloadLoader = new URLClassLoader(new URL[] {dir.toUri().toURL()})) {
      for (String methodName : Arrays.asList("f", "g")) {
        TypedClassOperation omitted =
            TypedOperation.forMethod(
                overloadLoader
                    .loadClass("OverloadUtil")
                    .getDeclaredMethod(methodName, String.class));
        OmitMethodsPredicate predicate =
            OmitMethodsPredicate.NO_OMISSION.omittingOverriddenMethods(Arrays.asList(omitted));
        for (String className : Arrays.asList("Parent", "Ancestor")) {
          TypedClassOperation overridden =
              TypedOperation.forMethod(
                  overloadLoader.loadClass(className).getDeclaredMethod(methodName, String.class));
          assertTrue(className + "." + methodName, predicate.shouldOmit(overridden));
        }
      }
    }
  }

  /**
   * Tests that Randoop omits a visibility bridge that an omitted method overrides, but not an
   * overload of the omitted method, if the visibility bridge exposes a method of a class that is
   * nested in a class that is not present.
   */
  @Test
  public void testVisibilityBridgeNestedInAbsentClass() throws Exception {
    Path dir = temporaryFolder.newFolder().toPath();
    // BridgeMiddle is generic because if it extended Enclosing.Base<String>, then the Java 8
    // compiler would not create a visibility bridge for remove(K).
    compile(
        dir,
        "BridgeMiddle",
        "class Enclosing { static class Base<K> { public void remove(K k) {} } }",
        "public class BridgeMiddle<T> extends Enclosing.Base<T> {",
        "  public void remove(Integer i) {}",
        "}",
        "class BridgeUtil extends BridgeMiddle<String> {",
        "  @Override public void remove(String s) {}",
        "}");
    Files.delete(dir.resolve("Enclosing.class"));
    try (URLClassLoader bridgeLoader = new URLClassLoader(new URL[] {dir.toUri().toURL()})) {
      Class<?> middle = bridgeLoader.loadClass("BridgeMiddle");
      assertTrue(middle.getDeclaredMethod("remove", Object.class).isBridge());
      TypedClassOperation omitted =
          TypedOperation.forMethod(
              bridgeLoader.loadClass("BridgeUtil").getDeclaredMethod("remove", String.class));
      OmitMethodsPredicate predicate =
          OmitMethodsPredicate.NO_OMISSION.omittingOverriddenMethods(Arrays.asList(omitted));
      assertTrue(
          predicate.shouldOmit(
              TypedOperation.forErasure(middle.getDeclaredMethod("remove", Object.class))));
      assertFalse(
          predicate.shouldOmit(
              TypedOperation.forErasure(middle.getDeclaredMethod("remove", Integer.class))));
    }
  }

  /**
   * Returns an extractor that has visited an unreadable class and that omits the methods that match
   * {@link #OMIT_UTIL}. The extractor ignores private members, such as the field {@code
   * $jacocoData} that JaCoCo adds to a class when these tests run under Java 8.
   *
   * @param className the name of an unreadable class
   * @return an extractor that has visited the class
   */
  private OperationExtractor extract(String className)
      throws ClassNotFoundException, RandoopSpecificationError {
    return OperationExtractor.extract(
        new ReflectionManager(IS_NOT_PRIVATE),
        ClassOrInterfaceType.forType(loader.loadClass(className)),
        new DefaultReflectionPredicate(),
        OMIT_UTIL,
        IS_NOT_PRIVATE,
        null);
  }

  /**
   * Returns the sorted names of the operations that {@code extractor} extracted.
   *
   * @param extractor an extractor that has visited a class
   * @return the names of the operations
   */
  private static List<String> operationNames(OperationExtractor extractor) {
    List<String> result =
        CollectionsPlume.mapList(TypedOperation::getName, extractor.getOperations());
    Collections.sort(result);
    return result;
  }

  /**
   * Tests that {@link TypeInstantiator} does not instantiate an operation by a type whose
   * declaration reflection cannot read. The type argument can come from a supertype of an input
   * type.
   */
  @Test
  public void testTypeInstantiator() throws Exception {
    Class<?> cell = loader.loadClass("Cell");
    TypedClassOperation get = TypedOperation.forMethod(cell.getDeclaredMethod("get"));
    assertNull(instantiate(get, "InterfaceArgumentCell"));
    assertEquals(JavaTypes.STRING_TYPE, instantiate(get, "StringCell").getOutputType());

    TypedClassOperation id = TypedOperation.forMethod(cell.getDeclaredMethod("id", Object.class));
    Type interfaceArgument = Type.forClass(loader.loadClass("InterfaceArgument"));
    TypeInstantiator instantiator =
        new TypeInstantiator(new LinkedHashSet<>(Arrays.asList(interfaceArgument)));
    assertNull(instantiator.instantiate(id));
    assertNull(instantiator.instantiate(id, interfaceArgument));
  }

  /**
   * Tests that the type instantiator of a {@link SequenceCollection} always chooses a readable type
   * argument if there is one. The collection contains a value of type {@code
   * InterfaceArgumentCell}, which is a readable type that has an unreadable supertype {@code
   * Cell<InterfaceArgument>}.
   */
  @Test
  public void testTypeInstantiatorOfSequenceCollection() throws Exception {
    Class<?> cell = loader.loadClass("Cell");
    Class<?> readable = loader.loadClass("InterfaceArgumentCell");
    SequenceCollection collection = new SequenceCollection();
    collection.add(
        new Sequence()
            .extend(
                TypedOperation.forConstructor(readable.getDeclaredConstructor()),
                Collections.emptyList()));
    TypedClassOperation sameCell =
        TypedOperation.forMethod(cell.getDeclaredMethod("sameCell", cell));
    // The type instantiator chooses at random, so try many times.
    for (int i = 0; i < 100; i++) {
      TypedClassOperation instantiated = collection.getTypeInstantiator().instantiate(sameCell);
      assertNotNull("attempt " + i, instantiated);
      assertEquals(Type.forClass(readable), instantiated.getOutputType());
    }
  }

  /**
   * Returns an instantiation of {@code operation} by a {@link TypeInstantiator} whose input types
   * are a class and its supertypes.
   *
   * @param operation a generic operation
   * @param className the name of a class
   * @return the instantiation, or null if there is none
   */
  private TypedClassOperation instantiate(TypedClassOperation operation, String className)
      throws Exception {
    ClassOrInterfaceType type = ClassOrInterfaceType.forClass(loader.loadClass(className));
    return new TypeInstantiator(new LinkedHashSet<>(type.getSupertypesInclusive()))
        .instantiate(operation);
  }
}
