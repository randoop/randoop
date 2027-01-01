package randoop.reflection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.apache.commons.io.IOUtils;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.ExecutionOutcome;
import randoop.condition.RandoopSpecificationError;
import randoop.field.AccessibleField;
import randoop.operation.CallableOperation;
import randoop.operation.ConstructorCall;
import randoop.operation.EnumConstant;
import randoop.operation.FieldGet;
import randoop.operation.FieldSet;
import randoop.operation.MethodCall;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.accessibilitytest.AbsentBoundInput;
import randoop.reflection.accessibilitytest.InaccessibleTypesInput;
import randoop.reflection.accessibilitytest.PublicClass;
import randoop.sequence.Sequence;
import randoop.sequence.SequenceCollection;
import randoop.types.ClassOrInterfaceType;
import randoop.types.JavaTypes;
import randoop.types.NonParameterizedType;
import randoop.types.RandoopTypeException;
import randoop.types.Type;
import randoop.types.TypeTuple;

public class AccessibilityTest {

  /** Contains the files that a test creates. */
  @Rule public TemporaryFolder temporaryFolder = new TemporaryFolder();

  // TODO need to add test case for when o.getPackage()==null for objects passed to predicate

  /*
   * package private class
   * package accessibility
   * same package
   */
  @Test
  public void testStandardPackagePrivateAccessibility()
      throws ClassNotFoundException, RandoopSpecificationError {

    Class<?> c = Class.forName("randoop.reflection.accessibilitytest.PackagePrivateClass");
    ClassOrInterfaceType declaringType = new NonParameterizedType(c);

    List<Constructor<?>> expectedConstructors = new ArrayList<>();
    for (Constructor<?> co : c.getDeclaredConstructors()) {
      int mods = co.getModifiers() & Modifier.constructorModifiers();
      if (isPackageAccessible(mods)) {
        expectedConstructors.add(co);
      }
    }
    if (expectedConstructors.isEmpty()) {
      fail("should have nonempty expected constructor set");
    }

    List<Enum<?>> expectedEnums = new ArrayList<>();
    for (Class<?> ic : c.getDeclaredClasses()) {
      int mods = ic.getModifiers() & Modifier.classModifiers();
      if (ic.isEnum() && isPackageAccessible(mods)) {
        for (Object o : ic.getEnumConstants()) {
          Enum<?> e = (Enum<?>) o;
          expectedEnums.add(e);
        }
      }
    }
    if (expectedEnums.isEmpty()) {
      fail("should have nonempty expected enum set");
    }

    List<Field> expectedFields = new ArrayList<>();
    for (Field f : c.getDeclaredFields()) {
      int mods = f.getModifiers() & Modifier.fieldModifiers();
      if (isPackageAccessible(mods)) {
        expectedFields.add(f);
      }
    }

    if (expectedFields.isEmpty()) {
      fail("should have nonempty expected field set");
    }

    List<Method> expectedMethods = new ArrayList<>();
    for (Method m : c.getDeclaredMethods()) {
      int mods = m.getModifiers() & Modifier.methodModifiers();
      if (!m.isBridge() && !m.isSynthetic() && isPackageAccessible(mods)) {
        expectedMethods.add(m);
      }
    }

    if (expectedMethods.isEmpty()) {
      fail("should have nonempty expected method set");
    }

    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate(
            "randoop.reflection.accessibilitytest");

    assertTrue(accessibility.isAccessible(c));

    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate();

    assertTrue(reflectionPredicate.test(c));

    List<TypedOperation> actual = getConcreteOperations(c, reflectionPredicate, accessibility);

    int expectedCount =
        expectedMethods.size()
            + 2 * expectedFields.size()
            + expectedEnums.size()
            + expectedConstructors.size()
            + 1;
    assertEquals(expectedCount, actual.size());

    for (Enum<?> e : expectedEnums) {
      assertTrue("enum " + e.name() + " should occur", actual.contains(createEnumOperation(e)));
    }

    for (Field f : expectedFields) {
      assertTrue(
          "field " + f.toGenericString() + " should occur",
          actual.containsAll(getOperations(f, declaringType)));
    }

    try {
      for (Method m : expectedMethods) {
        assertTrue(
            "method " + m.getName() + " should occur",
            actual.contains(createMethodCall(m, declaringType)));
      }
    } catch (RandoopTypeException e) {
      fail("Type error: " + e.getMessage());
    }

    try {
      for (Constructor<?> co : expectedConstructors) {
        assertTrue(
            "constructor " + co.getName() + " should occur",
            actual.contains(createConstructorCall(co)));
      }
    } catch (RandoopTypeException e) {
      fail("Type error: " + e.getMessage());
    }
  }

  /*
   * package private class
   * public accessibility
   */
  @Test
  public void testPublicOnlyPackagePrivateAccessibility()
      throws ClassNotFoundException, RandoopSpecificationError {
    Class<?> c = Class.forName("randoop.reflection.accessibilitytest.PackagePrivateClass");
    ClassOrInterfaceType declaringType = new NonParameterizedType(c);

    List<Constructor<?>> expectedConstructors = new ArrayList<>();
    for (Constructor<?> co : c.getDeclaredConstructors()) {
      int mods = co.getModifiers() & Modifier.constructorModifiers();
      if (isPubliclyAccessible(mods)) {
        expectedConstructors.add(co);
      }
    }
    assertFalse(expectedConstructors.isEmpty());

    List<Enum<?>> expectedEnums = new ArrayList<>();
    for (Class<?> ic : c.getDeclaredClasses()) {
      int mods = ic.getModifiers() & Modifier.classModifiers();
      if (ic.isEnum() && isPubliclyAccessible(mods)) {
        for (Object o : ic.getEnumConstants()) {
          Enum<?> e = (Enum<?>) o;
          expectedEnums.add(e);
        }
      }
    }

    assertFalse(expectedEnums.isEmpty());

    List<Field> expectedFields = new ArrayList<>();
    for (Field f : c.getDeclaredFields()) {
      int mods = f.getModifiers() & Modifier.fieldModifiers();
      if (isPubliclyAccessible(mods)) {
        expectedFields.add(f);
      }
    }

    assertFalse(expectedFields.isEmpty());

    List<Method> expectedMethods = new ArrayList<>();
    for (Method m : c.getDeclaredMethods()) {
      int mods = m.getModifiers() & Modifier.methodModifiers();
      if (!m.isBridge() && !m.isSynthetic() && isPubliclyAccessible(mods)) {
        expectedMethods.add(m);
      }
    }

    assertFalse(expectedMethods.isEmpty());

    AccessibilityPredicate accessibility = IS_PUBLIC;

    assertFalse(accessibility.isAccessible(c));

    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate();

    assertTrue(reflectionPredicate.test(c));

    List<TypedOperation> actual = getConcreteOperations(c, reflectionPredicate, accessibility);

    if (!actual.isEmpty()) {
      throw new Error("Expected empty, actual (" + actual.size() + " elements): " + actual);
    }
    // assertEquals(0, actual.size());

    for (Enum<?> e : expectedEnums) {
      assertFalse(
          "enum " + e.name() + " should not occur", actual.contains(createEnumOperation(e)));
    }

    for (Field f : expectedFields) {
      assertFalse(
          "field " + f.toGenericString() + " should occur",
          actual.containsAll(getOperations(f, declaringType)));
    }

    try {
      for (Method m : expectedMethods) {
        assertFalse(
            "method " + m.getName() + " should occur",
            actual.contains(createMethodCall(m, declaringType)));
      }
    } catch (RandoopTypeException e) {
      fail("Type error: " + e.getMessage());
    }

    try {
      for (Constructor<?> co : expectedConstructors) {
        assertFalse(
            "constructor " + co.getName() + " should occur",
            actual.contains(createConstructorCall(co)));
      }
    } catch (RandoopTypeException e) {
      fail("Type error: " + e.getMessage());
    }
  }

  /*
   * public class
   * package accessibility
   * same package
   */
  @Test
  public void testStandardAccessibility() throws RandoopSpecificationError {
    Class<?> c = PublicClass.class;
    ClassOrInterfaceType declaringType = new NonParameterizedType(c);

    List<Constructor<?>> expectedConstructors = new ArrayList<>();
    for (Constructor<?> co : c.getDeclaredConstructors()) {
      int mods = co.getModifiers() & Modifier.constructorModifiers();
      if (isPackageAccessible(mods)) {
        expectedConstructors.add(co);
      }
    }

    assertFalse(expectedConstructors.isEmpty());

    List<Enum<?>> expectedEnums = new ArrayList<>();
    for (Class<?> ic : c.getDeclaredClasses()) {
      int mods = ic.getModifiers() & Modifier.classModifiers();
      if (ic.isEnum() && isPackageAccessible(mods)) {
        for (Object o : ic.getEnumConstants()) {
          Enum<?> e = (Enum<?>) o;
          expectedEnums.add(e);
        }
      }
    }

    assertFalse(expectedEnums.isEmpty());

    List<Field> expectedFields = new ArrayList<>();
    for (Field f : c.getDeclaredFields()) {
      int mods = f.getModifiers() & Modifier.fieldModifiers();
      if (isPackageAccessible(mods)) {
        expectedFields.add(f);
      }
    }

    assertFalse(expectedFields.isEmpty());

    List<Method> expectedMethods = new ArrayList<>();
    for (Method m : c.getDeclaredMethods()) {
      int mods = m.getModifiers() & Modifier.methodModifiers();
      if (!m.isBridge() && !m.isSynthetic() && isPackageAccessible(mods)) {
        expectedMethods.add(m);
      }
    }

    assertFalse(expectedMethods.isEmpty());

    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate(
            "randoop.reflection.accessibilitytest");

    assertTrue(accessibility.isAccessible(c));

    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate();

    assertTrue(reflectionPredicate.test(c));

    List<TypedOperation> actual = getConcreteOperations(c, reflectionPredicate, accessibility);

    for (Enum<?> e : expectedEnums) {
      assertTrue(
          "enum value " + e.name() + " should occur", actual.contains(createEnumOperation(e)));
    }

    for (Field f : expectedFields) {
      assertTrue(
          "field " + f.toGenericString() + " should occur",
          actual.containsAll(getOperations(f, declaringType)));
    }

    try {
      for (Method m : expectedMethods) {
        assertTrue(
            "method " + m.getName() + " should occur",
            actual.contains(createMethodCall(m, declaringType)));
      }
    } catch (RandoopTypeException e) {
      fail("Type error: " + e.getMessage());
    }

    try {
      for (Constructor<?> co : expectedConstructors) {
        assertTrue(
            "constructor " + co.getName() + " should occur",
            actual.contains(createConstructorCall(co)));
      }
    } catch (RandoopTypeException e) {
      fail("Type error: " + e.getMessage());
    }

    int expectedCount =
        expectedMethods.size()
            + 2 * expectedFields.size()
            + expectedEnums.size()
            + expectedConstructors.size()
            + 1;
    assertEquals(expectedCount, actual.size());
  }

  /*
   * public class
   * public accessibility
   */
  @Test
  public void testPublicOnlyAccessibility() throws RandoopSpecificationError {
    Class<?> c = PublicClass.class;

    List<Constructor<?>> expectedConstructors = new ArrayList<>();
    for (Constructor<?> co : c.getDeclaredConstructors()) {
      int mods = co.getModifiers() & Modifier.constructorModifiers();
      if (isPubliclyAccessible(mods)) {
        expectedConstructors.add(co);
      }
    }
    assertFalse(expectedConstructors.isEmpty());

    ClassOrInterfaceType declaringType = new NonParameterizedType(c);

    List<Enum<?>> expectedEnums = new ArrayList<>();
    for (Class<?> ic : c.getDeclaredClasses()) {
      int mods = ic.getModifiers() & Modifier.classModifiers();
      if (ic.isEnum() && isPubliclyAccessible(mods)) {
        for (Object o : ic.getEnumConstants()) {
          Enum<?> e = (Enum<?>) o;
          expectedEnums.add(e);
        }
      }
    }

    assertFalse(expectedEnums.isEmpty());

    List<Field> expectedFields = new ArrayList<>();
    for (Field f : c.getDeclaredFields()) {
      int mods = f.getModifiers() & Modifier.fieldModifiers();
      if (isPubliclyAccessible(mods)) {
        expectedFields.add(f);
      }
    }

    assertFalse(expectedFields.isEmpty());

    List<Method> expectedMethods = new ArrayList<>();
    for (Method m : c.getDeclaredMethods()) {
      int mods = m.getModifiers();
      if (!m.isBridge() && !m.isSynthetic() && Modifier.isPublic(mods)) {
        expectedMethods.add(m);
      }
    }

    assertFalse(expectedMethods.isEmpty());

    AccessibilityPredicate accessibility = IS_PUBLIC;

    assertTrue(accessibility.isAccessible(c));

    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate();

    assertTrue(reflectionPredicate.test(c));

    List<TypedOperation> actual = getConcreteOperations(c, reflectionPredicate, accessibility);

    int expectedCount =
        expectedMethods.size()
            + 2 * expectedFields.size()
            + expectedEnums.size()
            + expectedConstructors.size()
            + 1;
    assertEquals(expectedCount, actual.size());

    for (Enum<?> e : expectedEnums) {
      assertTrue("enum " + e.name() + " should occur", actual.contains(createEnumOperation(e)));
    }

    try {
      for (Field f : expectedFields) {
        assertTrue(
            "field " + f.toGenericString() + " should occur",
            actual.containsAll(getOperations(f, declaringType)));
      }

      for (Method m : expectedMethods) {
        assertTrue(
            "method " + m.getName() + " should occur",
            actual.contains(createMethodCall(m, declaringType)));
      }

      for (Constructor<?> co : expectedConstructors) {
        assertTrue(
            "constructor " + co.getName() + " should occur",
            actual.contains(createConstructorCall(co)));
      }
    } catch (RandoopTypeException e) {
      fail("Type error: " + e.getMessage());
    }
  }

  @Test
  public void checkFieldAccessibility()
      throws ClassNotFoundException,
          InstantiationException,
          IllegalAccessException,
          InvocationTargetException {
    Class<?> c = Class.forName("randoop.reflection.accessibilitytest.PackagePrivateClass");
    ClassOrInterfaceType declaringType = new NonParameterizedType(c);

    Constructor<?> con = null;
    try {
      con = c.getConstructor(int.class);
    } catch (NoSuchMethodException e) {
      fail("can't find constructor " + e);
    } catch (SecurityException e) {
      fail("can't access constructor " + e);
    }

    con.setAccessible(true);

    Object o = con.newInstance(10);

    for (Field f : c.getDeclaredFields()) {
      int mods = f.getModifiers() & Modifier.fieldModifiers();
      if (isPackageAccessible(mods)) {
        List<TypedOperation> ops = getOperations(f, declaringType);
        for (TypedOperation op : ops) {
          @SuppressWarnings("UnusedVariable")
          ExecutionOutcome result;
          if (op.getInputTypes().size() == 2) {
            Object[] input = new Object[] {o, 10};
            result = op.execute(input);
          } else {
            Object[] input = new Object[] {o};
            result = op.execute(input);
          }
        }
      }
    }
  }

  /** The predicate for a test that is in the package of {@link InaccessibleTypesInput}. */
  private static final AccessibilityPredicate SAME_PACKAGE =
      new AccessibilityPredicate.PackageAccessibilityPredicate(
          "randoop.reflection.accessibilitytest");

  /**
   * Returns a string for each operation of {@code c}: its name (without the name of the declaring
   * class), its input types, and its output type. Omits {@code getClass}.
   *
   * @param c a class
   * @param accessibility the accessibility predicate
   * @return the signatures of the operations of {@code c}
   */
  private Set<String> signatures(Class<?> c, AccessibilityPredicate accessibility)
      throws RandoopSpecificationError {
    Set<String> result = new TreeSet<>();
    for (TypedOperation op :
        OperationExtractor.operations(c, new DefaultReflectionPredicate(), accessibility)) {
      String name = op.getOperation().getName();
      if (!name.equals("getClass")) {
        String signature = name + op.getInputTypes() + " -> " + op.getOutputType();
        result.add(signature.replace(InaccessibleTypesInput.class.getName() + "$", ""));
      }
    }
    return result;
  }

  /** An accessible class provides each member that it inherits from an inaccessible class. */
  @Test
  public void inheritedFromInaccessibleClass() throws RandoopSpecificationError {
    Set<String> actual = signatures(InaccessibleTypesInput.Sub.class, IS_PUBLIC);
    Set<String> expected = new TreeSet<>();
    expected.add("<init>() -> Sub");
    expected.add("<get>(staticField)() -> int");
    expected.add("<set>(staticField)(int) -> void");
    expected.add("<get>(instanceField)(Sub) -> int");
    expected.add("<set>(instanceField)(Sub, int) -> void");
    expected.add("staticMethod() -> void");
    expected.add("finalMethod(Sub) -> int");
    assertEquals(expected, actual);
  }

  /**
   * The receiver type of an inherited member is accessible, and its other types are instantiated.
   */
  @Test
  public void inheritedFromInaccessibleGenericClass() throws RandoopSpecificationError {
    Set<String> expected = new TreeSet<>();
    expected.add("<init>() -> StringSub");
    expected.add("<get>(element)(StringSub) -> java.lang.String");
    expected.add("<set>(element)(StringSub, java.lang.String) -> void");
    expected.add("get(StringSub) -> java.lang.String");
    expected.add("put(StringSub, java.util.List<java.lang.String>) -> void");
    assertEquals(expected, signatures(InaccessibleTypesInput.StringSub.class, IS_PUBLIC));

    expected.clear();
    expected.add("<init>() -> GenericSub<U>");
    expected.add("<get>(element)(GenericSub<U>) -> U");
    expected.add("<set>(element)(GenericSub<U>, U) -> void");
    expected.add("get(GenericSub<U>) -> U");
    expected.add("put(GenericSub<U>, java.util.List<U>) -> void");
    assertEquals(expected, signatures(InaccessibleTypesInput.GenericSub.class, IS_PUBLIC));
  }

  /**
   * An accessible class provides each field that it inherits from a raw inaccessible class. The
   * type of an instance field is erased (JLS section 4.8), so a test can use the field even if the
   * erasure removes an inaccessible type argument.
   */
  @Test
  public void fieldInheritedFromInaccessibleRawClass() throws RandoopSpecificationError {
    Set<String> expected = new TreeSet<>();
    expected.add("<init>() -> RawSub");
    expected.add("<get>(staticField)() -> java.util.List<java.lang.String>");
    expected.add("<set>(staticField)(java.util.List<java.lang.String>) -> void");
    expected.add("<get>(intField)(RawSub) -> int");
    expected.add("<set>(intField)(RawSub, int) -> void");
    expected.add("<get>(element)(RawSub) -> java.lang.Object");
    expected.add("<set>(element)(RawSub, java.lang.Object) -> void");
    expected.add("<get>(elements)(RawSub) -> java.util.List[]");
    expected.add("<set>(elements)(RawSub, java.util.List[]) -> void");
    expected.add("<get>(hiddenElements)(RawSub) -> java.util.List");
    expected.add("<set>(hiddenElements)(RawSub, java.util.List) -> void");
    expected.add("ownMethod(RawSub) -> void");
    assertEquals(expected, signatures(InaccessibleTypesInput.RawSub.class, IS_PUBLIC));

    Set<String> expectedGeneric = new TreeSet<>();
    for (String signature : expected) {
      if (!signature.startsWith("ownMethod")) {
        expectedGeneric.add(signature.replace("RawSub", "GenericRawSub<U>"));
      }
    }
    assertEquals(
        expectedGeneric, signatures(InaccessibleTypesInput.GenericRawSub.class, IS_PUBLIC));
  }

  /**
   * A test can use a field whose type is a type variable, or an array of a type variable, if the
   * instantiated type is accessible, even if the erased type is not.
   */
  @Test
  public void fieldWhoseErasedTypeIsInaccessible() throws RandoopSpecificationError {
    Set<String> expected = new TreeSet<>();
    expected.add("<init>() -> VisibleSub");
    expected.add("<get>(bounded)(HiddenBound<Visible>) -> Visible");
    expected.add("<set>(bounded)(HiddenBound<Visible>, Visible) -> void");
    expected.add("<get>(boundedArray)(HiddenBound<Visible>) -> Visible[]");
    expected.add("<set>(boundedArray)(HiddenBound<Visible>, Visible[]) -> void");
    assertEquals(expected, signatures(InaccessibleTypesInput.VisibleSub.class, IS_PUBLIC));

    // The types of these fields are erased, because the superclass is raw.
    assertEquals(
        Collections.singleton("<init>() -> RawHiddenBoundSub"),
        signatures(InaccessibleTypesInput.RawHiddenBoundSub.class, IS_PUBLIC));
  }

  /**
   * An omit pattern applies to a method inherited from an inaccessible class whether the pattern
   * names the class that declares the method or the accessible class that inherits the method.
   */
  @Test
  public void omitMethodInheritedFromInaccessibleClass() throws RandoopSpecificationError {
    ClassOrInterfaceType subType = ClassOrInterfaceType.forClass(InaccessibleTypesInput.Sub.class);
    for (String className : new String[] {"Base", "Sub"}) {
      Pattern pattern =
          Pattern.compile(
              "^"
                  + Pattern.quote(InaccessibleTypesInput.class.getName() + "$" + className)
                  + "\\.finalMethod\\(\\)$");
      OperationExtractor extractor =
          OperationExtractor.extract(
              new ReflectionManager(IS_PUBLIC),
              subType,
              new DefaultReflectionPredicate(),
              new OmitMethodsPredicate(Collections.singletonList(pattern)),
              IS_PUBLIC,
              null);
      for (TypedOperation operation : extractor.getOperations()) {
        assertFalse(className, operation.getOperation().getName().equals("finalMethod"));
      }
      assertEquals(className, 1, extractor.getOmittedOperations().size());
      TypedClassOperation omitted =
          (TypedClassOperation) extractor.getOmittedOperations().iterator().next();
      assertEquals(className, subType, omitted.getDeclaringType());
    }
  }

  /** A class inherits only the members whose instantiated types are accessible. */
  @Test
  public void inheritedWithInaccessibleTypeArgument() throws RandoopSpecificationError {
    Set<String> actual = signatures(InaccessibleTypesInput.HiddenMap.class, IS_PUBLIC);
    for (String signature : actual) {
      assertFalse(signature, signature.contains("Hidden>") || signature.contains("Hidden,"));
      assertFalse(signature, signature.endsWith("-> Hidden"));
    }
    assertTrue(actual.toString(), actual.contains("size(HiddenMap) -> int"));
    assertTrue(actual.toString(), actual.contains("clear(HiddenMap) -> void"));

    actual = signatures(InaccessibleTypesInput.GenericHiddenMap.class, IS_PUBLIC);
    assertTrue(actual.toString(), actual.contains("size(GenericHiddenMap<A>) -> int"));
    assertTrue(
        actual.toString(), actual.contains("keySet(GenericHiddenMap<A>) -> java.util.Set<A>"));
    for (String signature : actual) {
      assertFalse(signature, signature.startsWith("values("));
    }
  }

  /**
   * A class is accessible only if its module exports its package to every module, because generated
   * tests are in the unnamed module. Under Java 8, {@code sun.nio.cs.UTF_8} is not public.
   */
  @Test
  public void unexportedClass() {
    Class<?> unexported = StandardCharsets.UTF_8.getClass();
    for (AccessibilityPredicate accessibility :
        new AccessibilityPredicate[] {IS_PUBLIC, SAME_PACKAGE}) {
      assertFalse(accessibility.isAccessible(unexported));
      assertFalse(accessibility.isAccessible(Type.forClass(unexported)));
      assertFalse(accessibility.isAccessible(Array.newInstance(unexported, 0).getClass()));
      assertTrue(accessibility.isAccessible(ArrayList.class));
      assertTrue(accessibility.isAccessible(Map.Entry.class));
      assertTrue(accessibility.isAccessible(int.class));
      assertTrue(accessibility.isAccessible(void.class));
      assertTrue(accessibility.isAccessible(int[].class));
      assertTrue(accessibility.isAccessible(PublicClass.class));
    }
    assertTrue(AccessibilityPredicate.IS_ANY.isAccessible(unexported));
  }

  /**
   * A class is accessible if its module exports its package to every module, but not if its module
   * only opens the package or exports it only to specific modules.
   */
  @Test
  public void openedClass() throws IOException, ReflectiveOperationException {
    assumeFalse(System.getProperty("java.version").startsWith("1.8."));
    Path sourceDir = temporaryFolder.newFolder("src").toPath();
    Path classDir = temporaryFolder.newFolder("classes").toPath();
    List<String> javacArgs = new ArrayList<>(Arrays.asList("-d", classDir.toString()));
    Path moduleInfo = sourceDir.resolve("module-info.java");
    String declaration =
        "module m { opens opened; exports exported; exports both; opens both;"
            + " exports qualified to java.logging; }";
    Files.write(moduleInfo, declaration.getBytes(StandardCharsets.UTF_8));
    javacArgs.add(moduleInfo.toString());
    for (String packageName : new String[] {"opened", "exported", "both", "qualified"}) {
      Path source = Files.createDirectory(sourceDir.resolve(packageName)).resolve("C.java");
      String code = "package " + packageName + "; public class C {}";
      Files.write(source, code.getBytes(StandardCharsets.UTF_8));
      javacArgs.add(source.toString());
    }
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    assertEquals(0, compiler.run(null, null, null, javacArgs.toArray(new String[0])));

    ClassLoader loader = moduleLoader(classDir, "m");
    for (AccessibilityPredicate accessibility :
        new AccessibilityPredicate[] {IS_PUBLIC, SAME_PACKAGE}) {
      assertFalse(accessibility.isAccessible(loader.loadClass("opened.C")));
      assertFalse(accessibility.isAccessible(loader.loadClass("qualified.C")));
      assertTrue(accessibility.isAccessible(loader.loadClass("exported.C")));
      assertTrue(accessibility.isAccessible(loader.loadClass("both.C")));
    }
  }

  /**
   * Loads a module. Uses reflection because Java 8 lacks the module API.
   *
   * @param classDir the directory that contains the compiled module
   * @param moduleName the name of the module
   * @return the class loader of the module
   * @throws ReflectiveOperationException if the module cannot be loaded
   */
  private static ClassLoader moduleLoader(Path classDir, String moduleName)
      throws ReflectiveOperationException {
    Class<?> finderClass = Class.forName("java.lang.module.ModuleFinder");
    Class<?> configurationClass = Class.forName("java.lang.module.Configuration");
    Class<?> layerClass = Class.forName("java.lang.ModuleLayer");
    Method finderOf = finderClass.getMethod("of", Path[].class);
    Object finder = finderOf.invoke(null, (Object) new Path[] {classDir});
    Object emptyFinder = finderOf.invoke(null, (Object) new Path[0]);
    Object bootLayer = layerClass.getMethod("boot").invoke(null);
    Object bootConfiguration = layerClass.getMethod("configuration").invoke(bootLayer);
    Object configuration =
        configurationClass
            .getMethod("resolve", finderClass, finderClass, Collection.class)
            .invoke(bootConfiguration, finder, emptyFinder, Collections.singleton(moduleName));
    Object layer =
        layerClass
            .getMethod("defineModulesWithOneLoader", configurationClass, ClassLoader.class)
            .invoke(bootLayer, configuration, ClassLoader.getSystemClassLoader());
    return (ClassLoader) layerClass.getMethod("findLoader", String.class).invoke(layer, moduleName);
  }

  /** Only code in the unnamed package can name a class in the unnamed package. */
  @Test
  public void classInUnnamedPackage() throws ClassNotFoundException {
    Class<?> c = Class.forName("ClassInUnnamedPackage");
    Class<?> member = Class.forName("ClassInUnnamedPackage$Member");
    assertTrue(IS_PUBLIC.isAccessible(c));
    assertTrue(IS_PUBLIC.isAccessible(member));
    AccessibilityPredicate publicFromNamedPackage =
        AccessibilityPredicate.isPublicFrom("randoop.reflection.accessibilitytest");
    for (AccessibilityPredicate accessibility :
        new AccessibilityPredicate[] {SAME_PACKAGE, publicFromNamedPackage}) {
      assertFalse(accessibility.isAccessible(c));
      assertFalse(accessibility.isAccessible(member));
      assertTrue(accessibility.isAccessible(PublicClass.class));
      assertTrue(accessibility.isAccessible(int.class));
    }
    assertFalse(
        publicFromNamedPackage.isAccessible(
            Class.forName("randoop.reflection.accessibilitytest.PackagePrivateClass")));
  }

  /** The Java 8 compiler hides some public JDK classes, but not every internal one. */
  @Test
  public void classHiddenByJava8Compiler() throws ClassNotFoundException {
    assumeTrue(System.getProperty("java.version").startsWith("1.8."));
    for (AccessibilityPredicate accessibility :
        new AccessibilityPredicate[] {IS_PUBLIC, SAME_PACKAGE}) {
      for (String name :
          new String[] {
            "com.sun.xml.internal.stream.XMLInputFactoryImpl",
            "com.sun.xml.internal.stream.XMLOutputFactoryImpl"
          }) {
        assertFalse(name, accessibility.isAccessible(Class.forName(name)));
      }
      for (String name :
          new String[] {
            "java.util.BitSet",
            "sun.util.calendar.ZoneInfo",
            "sun.nio.ch.FileChannelImpl",
            "com.sun.org.apache.xerces.internal.jaxp.DocumentBuilderFactoryImpl",
            // The extension class loader loads this class.
            "sun.net.spi.nameservice.dns.DNSNameService"
          }) {
        assertTrue(name, accessibility.isAccessible(Class.forName(name)));
      }
    }
  }

  /** Randoop uses a member that mentions an inaccessible type only if the test can name it. */
  @Test
  public void membersThatMentionInaccessibleTypes() throws RandoopSpecificationError {
    Set<String> publicSignatures = signatures(InaccessibleTypesInput.class, IS_PUBLIC);
    Set<String> packageSignatures = signatures(InaccessibleTypesInput.class, SAME_PACKAGE);
    for (String name :
        new String[] {
          "<get>(hiddenField)",
          "<set>(hiddenField)",
          "<get>(hiddenArrayField)",
          "typeArgument",
          "upperBound",
          "lowerBound",
          "boundWithTypeVariable",
          "nested",
          "enclosingType"
        }) {
      assertFalse(name, hasOperation(publicSignatures, name));
      assertTrue(name, hasOperation(packageSignatures, name));
    }
    for (Set<String> signatures : Arrays.asList(publicSignatures, packageSignatures)) {
      assertFalse(hasOperation(signatures, "<get>(privateField)"));
      for (String name :
          new String[] {
            "<get>(stringArrayField)",
            "accessibleUpperBound",
            "accessibleEnclosingType",
            "recursiveBound",
            "typeVariableWithInaccessibleBound",
            "takesMap"
          }) {
        assertTrue(name, hasOperation(signatures, name));
      }
    }
  }

  /** Whether a type is accessible depends on every class that the type mentions. */
  @Test
  public void accessibleTypes() throws ReflectiveOperationException {
    for (String name :
        new String[] {
          "typeArgument",
          "upperBound",
          "lowerBound",
          "boundWithTypeVariable",
          "nested",
          "enclosingType"
        }) {
      Type type = returnType(name);
      assertFalse(type.toString(), IS_PUBLIC.isAccessible(type));
      assertTrue(type.toString(), SAME_PACKAGE.isAccessible(type));
    }
    for (String name :
        new String[] {"accessibleUpperBound", "accessibleEnclosingType", "recursiveBound"}) {
      Type type = returnType(name);
      assertTrue(type.toString(), IS_PUBLIC.isAccessible(type));
    }

    Class<?> hidden =
        Class.forName("randoop.reflection.accessibilitytest.InaccessibleTypesInput$Hidden");
    Class<?> privateClass =
        Class.forName("randoop.reflection.accessibilitytest.InaccessibleTypesInput$Private");
    for (Type type :
        new Type[] {
          Type.forClass(hidden), Type.forClass(Array.newInstance(hidden, 0, 0).getClass())
        }) {
      assertFalse(type.toString(), IS_PUBLIC.isAccessible(type));
      assertTrue(type.toString(), SAME_PACKAGE.isAccessible(type));
    }
    assertFalse(SAME_PACKAGE.isAccessible(Type.forClass(privateClass)));
    assertFalse(
        SAME_PACKAGE.isAccessible(Type.forClass(Array.newInstance(privateClass, 0).getClass())));
    for (Class<?> c :
        new Class<?>[] {void.class, int.class, int[].class, String[][].class, Map.Entry.class}) {
      assertTrue(c.toString(), IS_PUBLIC.isAccessible(Type.forClass(c)));
      assertTrue(c.toString(), SAME_PACKAGE.isAccessible(Type.forClass(c)));
    }
  }

  /** An array class is accessible exactly when its element class is accessible. */
  @Test
  public void accessibleArrayClasses() throws ClassNotFoundException {
    AccessibilityPredicate unnamedPackage =
        new AccessibilityPredicate.PackageAccessibilityPredicate("");
    AccessibilityPredicate[] predicates = {
      IS_PUBLIC, AccessibilityPredicate.IS_NOT_PRIVATE, SAME_PACKAGE, unnamedPackage
    };
    String input = InaccessibleTypesInput.class.getName();
    for (Class<?> c :
        new Class<?>[] {
          int.class,
          String.class,
          Map.Entry.class,
          Class.forName(input + "$Hidden"),
          Class.forName(input + "$Private"),
          PrivateOuter.Member.class,
          PackagePrivateOuter.Member.class
        }) {
      for (AccessibilityPredicate predicate : predicates) {
        boolean expected = predicate.isAccessible(c);
        for (Object array : new Object[] {Array.newInstance(c, 0), Array.newInstance(c, 0, 0)}) {
          Class<?> arrayClass = array.getClass();
          assertEquals(predicate + " " + arrayClass, expected, predicate.isAccessible(arrayClass));
        }
      }
    }
    assertFalse(IS_PUBLIC.isAccessible(PackagePrivateOuter.Member[][].class));
    assertFalse(AccessibilityPredicate.IS_NOT_PRIVATE.isAccessible(PrivateOuter.Member[][].class));
  }

  /** The package of this class. */
  private static final String THIS_PACKAGE = AccessibilityTest.class.getPackage().getName();

  /** The predicates that determine whether a test in some package can name a class. */
  private static final AccessibilityPredicate[] NAMING_PREDICATES = {
    IS_PUBLIC,
    AccessibilityPredicate.isPublicFrom(THIS_PACKAGE),
    AccessibilityPredicate.IS_NOT_PRIVATE,
    new AccessibilityPredicate.PackageAccessibilityPredicate(THIS_PACKAGE)
  };

  /** An enum, one of whose constants has a class body. The class body is an anonymous class. */
  enum EnumWithConstantBody {
    /** A constant that has a class body. */
    BODY {
      @Override
      int method() {
        return 1;
      }
    },
    /** A constant that has no class body. */
    PLAIN;

    /**
     * Returns an integer.
     *
     * @return an integer
     */
    int method() {
      return 0;
    }
  }

  /**
   * A test cannot name a local class, an anonymous class, a member of such a class, or the class of
   * a lambda, even if the test is in the package of the class.
   */
  @Test
  public void unnameableClasses() throws NoSuchFieldException {
    class Local {
      class Member {}

      @SuppressWarnings("unused") // used via reflection
      List<Local> list;
    }
    Object anonymous =
        new Object() {
          class Member {}

          @Override
          public String toString() {
            return Member.class.getName();
          }
        };
    Runnable lambda = () -> {};
    Class<?>[] unnameable = {
      Local.class,
      Local.Member.class,
      anonymous.getClass(),
      anonymous.getClass().getDeclaredClasses()[0],
      EnumWithConstantBody.BODY.getClass(),
      lambda.getClass()
    };
    Type listOfLocal = Type.forType(Local.class.getDeclaredField("list").getGenericType());

    for (AccessibilityPredicate predicate : NAMING_PREDICATES) {
      for (Class<?> c : unnameable) {
        String message = predicate + " " + c;
        assertFalse(message, predicate.isAccessible(c));
        assertFalse(message, predicate.isAccessible(Array.newInstance(c, 0, 0).getClass()));
        assertFalse(message, predicate.isAccessible(Type.forClass(c)));
      }
      assertFalse(predicate.toString(), predicate.isAccessible(listOfLocal));
    }
    for (Class<?> c : unnameable) {
      assertTrue(c.toString(), AccessibilityPredicate.IS_ANY.isAccessible(c));
    }
  }

  /**
   * Randoop uses the constants and the methods of an enum even though a test cannot name the
   * anonymous class of one of the constants.
   */
  @Test
  public void enumWithConstantBody() throws RandoopSpecificationError {
    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate(THIS_PACKAGE);
    assertTrue(accessibility.isAccessible(EnumWithConstantBody.class));
    String enumName = EnumWithConstantBody.class.getName();
    Set<String> expected = new TreeSet<>();
    expected.add("BODY() -> " + enumName);
    expected.add("PLAIN() -> " + enumName);
    expected.add("method(" + enumName + ") -> int");
    assertEquals(expected, signatures(EnumWithConstantBody.class, accessibility));
  }

  /** A test cannot name a class if a class that encloses it is absent at run time. */
  @Test
  public void absentEnclosingClass() throws IOException, ClassNotFoundException {
    Path source = temporaryFolder.newFile("Outer.java").toPath();
    String code =
        "package p; public class Outer { public static class Member { public static class Inner {} }"
            + " static void m() { class Local { class Inner {} } } }";
    Files.write(source, code.getBytes(StandardCharsets.UTF_8));
    Path classDir = temporaryFolder.newFolder("classes").toPath();
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    assertEquals(0, compiler.run(null, null, null, "-d", classDir.toString(), source.toString()));
    Files.delete(classDir.resolve("p").resolve("Outer.class"));

    AccessibilityPredicate[] predicates = {
      IS_PUBLIC,
      AccessibilityPredicate.IS_NOT_PRIVATE,
      new AccessibilityPredicate.PackageAccessibilityPredicate("p")
    };
    try (URLClassLoader loader = new URLClassLoader(new URL[] {classDir.toUri().toURL()})) {
      for (String name :
          new String[] {
            "p.Outer$Member", "p.Outer$Member$Inner", "p.Outer$1Local", "p.Outer$1Local$Inner"
          }) {
        Class<?> c = loader.loadClass(name);
        for (AccessibilityPredicate predicate : predicates) {
          assertFalse(predicate + " " + name, predicate.isAccessible(c));
        }
      }
    }
  }

  /** A private class with a public member class. */
  private static class PrivateOuter {
    public static class Member {}
  }

  /** A package-private class with a public member class. */
  static class PackagePrivateOuter {
    public static class Member {}
  }

  /**
   * Returns the return type of a method of {@link InaccessibleTypesInput}.
   *
   * @param methodName the name of a method that has no parameters
   * @return the generic return type of the method
   */
  private Type returnType(String methodName) throws NoSuchMethodException {
    return Type.forType(InaccessibleTypesInput.class.getMethod(methodName).getGenericReturnType());
  }

  /**
   * {@link AccessibilityPredicate#IS_ANY} accepts a type without reading the declaration of its
   * class, which reflection cannot do if the bound of a type parameter is absent at run time.
   * {@code OperationModel.readOperations} depends on this, because a file of side-effect-free
   * methods can list a member of such a class.
   */
  @Test
  public void absentBound() throws ClassNotFoundException {
    String bounded = AbsentBoundInput.class.getName();
    String absent = AbsentBoundInput.Absent.class.getName();
    ClassLoader loader =
        new ClassLoader(AccessibilityTest.class.getClassLoader()) {
          @Override
          protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(absent)) {
              throw new ClassNotFoundException(name);
            }
            if (!name.equals(bounded)) {
              return super.loadClass(name, resolve);
            }
            try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
              byte[] bytes = IOUtils.toByteArray(in);
              return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
              throw new ClassNotFoundException(name, e);
            }
          }
        };
    Type type = ClassOrInterfaceType.forClass(loader.loadClass(bounded));
    assertTrue(AccessibilityPredicate.IS_ANY.isAccessible(type));
  }

  /** A sequence collection does not offer an inaccessible type as a type argument. */
  @Test
  public void inaccessibleTypeArgument() throws ReflectiveOperationException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(InaccessibleTypesInput.HiddenMap.class.getConstructor());
    List<Sequence> sequences =
        Collections.singletonList(
            Sequence.createSequence(constructor, new ArrayList<>(), new ArrayList<>()));
    TypedClassOperation takesMap;
    try {
      takesMap =
          TypedOperation.forMethod(InaccessibleTypesInput.class.getMethod("takesMap", Map.class));
    } catch (RandoopSpecificationError e) {
      throw new Error(e);
    }
    assertNull(
        new SequenceCollection(sequences, IS_PUBLIC).getTypeInstantiator().instantiate(takesMap));
    assertNotNull(
        new SequenceCollection(sequences, SAME_PACKAGE)
            .getTypeInstantiator()
            .instantiate(takesMap));
  }

  /**
   * Returns true if one of the signatures is for an operation with the given name.
   *
   * @param signatures the result of {@link #signatures}
   * @param name an operation name
   * @return true if one of {@code signatures} is for an operation named {@code name}
   */
  private boolean hasOperation(Set<String> signatures, String name) {
    for (String signature : signatures) {
      if (signature.startsWith(name + "(")) {
        return true;
      }
    }
    return false;
  }

  private boolean isPubliclyAccessible(int mods) {
    return Modifier.isPublic(mods);
  }

  private boolean isPackageAccessible(int mods) {
    return Modifier.isPublic(mods) || !Modifier.isPrivate(mods);
  }

  /**
   * getOperations maps a field into possible operations. Looks at modifiers to decide which kind of
   * field wrapper to create and then builds list with getter and setter.
   *
   * @param f reflective Field object
   * @return a list of getter/setter statements for the field
   */
  private List<TypedOperation> getOperations(Field f, ClassOrInterfaceType declaringType) {
    List<TypedOperation> statements = new ArrayList<>();
    Type fieldType = Type.forType(f.getGenericType());
    AccessibleField field = new AccessibleField(f, declaringType);
    List<Type> getInputTypeList = new ArrayList<>();
    List<Type> setInputTypeList = new ArrayList<>();
    if (!field.isStatic()) {
      getInputTypeList.add(declaringType);
      setInputTypeList.add(declaringType);
    }

    statements.add(
        new TypedClassOperation(
            new FieldGet(field), declaringType, new TypeTuple(getInputTypeList), fieldType));

    if (!field.isFinal()) {
      setInputTypeList.add(fieldType);
      statements.add(
          new TypedClassOperation(
              new FieldSet(field),
              declaringType,
              new TypeTuple(setInputTypeList),
              JavaTypes.VOID_TYPE));
    }
    return statements;
  }

  private List<TypedOperation> getConcreteOperations(
      Class<?> c,
      ReflectionPredicate reflectionPredicate,
      AccessibilityPredicate accessibilityPredicate)
      throws RandoopSpecificationError {
    Set<ClassOrInterfaceType> classTypes =
        DeclarationExtractor.classTypes(c, reflectionPredicate, accessibilityPredicate);
    final List<TypedOperation> operations =
        OperationExtractor.operations(classTypes, reflectionPredicate, accessibilityPredicate);
    return operations;
  }

  private TypedOperation createEnumOperation(Enum<?> e) {
    CallableOperation eOp = new EnumConstant(e);
    ClassOrInterfaceType enumType = new NonParameterizedType(e.getDeclaringClass());
    return new TypedClassOperation(eOp, enumType, new TypeTuple(), enumType);
  }

  private TypedOperation createConstructorCall(Constructor<?> con) throws RandoopTypeException {
    ConstructorCall op = new ConstructorCall(con);
    ClassOrInterfaceType declaringType = ClassOrInterfaceType.forClass(con.getDeclaringClass());
    List<Type> paramTypes = new ArrayList<>();
    for (Class<?> pc : con.getParameterTypes()) {
      paramTypes.add(Type.forClass(pc));
    }
    return new TypedClassOperation(op, declaringType, new TypeTuple(paramTypes), declaringType);
  }

  private TypedOperation createMethodCall(Method m, ClassOrInterfaceType declaringType)
      throws RandoopTypeException {
    MethodCall op = new MethodCall(m);
    List<Type> paramTypes = new ArrayList<>();
    if (!Modifier.isStatic(m.getModifiers() & Modifier.methodModifiers())) {
      paramTypes.add(declaringType);
    }
    for (Class<?> pc : m.getParameterTypes()) {
      paramTypes.add(Type.forClass(pc));
    }
    Type outputType = Type.forClass(m.getReturnType());
    return new TypedClassOperation(op, declaringType, new TypeTuple(paramTypes), outputType);
  }
}
