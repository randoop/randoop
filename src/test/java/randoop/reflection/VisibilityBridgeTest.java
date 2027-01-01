package randoop.reflection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import compileerr.BridgeMethods;
import compileerr.BridgeSub;
import compileerr.MissingTypes;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import org.apache.commons.io.IOUtils;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.Test;
import randoop.ExceptionalExecution;
import randoop.ExecutionOutcome;
import randoop.NormalExecution;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.MethodCall;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.accessibilitytest.PackageSubclass;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.JavaTypes;
import randoop.types.NonParameterizedType;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeTuple;

/**
 * A test to ensure that reflective collection of methods includes the visibility bridge, which is a
 * bridge method that fakes the "inheritance" of a public method from a package private class.
 */
public class VisibilityBridgeTest {

  /**
   * Represents a method signature: its name, parameter types, and return type. This is needed
   * because we can't use equals() to compare a method of superclass directly to a method of
   * subclass. This method has an equals() method, permitting list search.
   */
  private static class MethodSignatureForTest {
    private Type returnType;
    private String name;
    private TypeTuple parameterTypes;

    MethodSignatureForTest(Method m, ClassOrInterfaceType declaringType) {
      this.returnType = Type.forClass(m.getReturnType());
      this.name = m.getName();
      List<Type> paramTypes = new ArrayList<>();
      if (!Modifier.isStatic(m.getModifiers() & Modifier.methodModifiers())) {
        paramTypes.add(declaringType);
      }
      for (Class<?> p : m.getParameterTypes()) {
        paramTypes.add(new NonParameterizedType(p));
      }
      this.parameterTypes = new TypeTuple(paramTypes);
    }

    MethodSignatureForTest(TypedOperation op) {
      this.returnType = op.getOutputType();
      this.parameterTypes = op.getInputTypes();
      this.name = op.getOperation().getName();
    }

    @Override
    public boolean equals(@Nullable Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof MethodSignatureForTest)) {
        return false;
      }
      MethodSignatureForTest m = (MethodSignatureForTest) obj;
      return this.returnType.equals(m.returnType)
          && this.name.equals(m.name)
          && this.parameterTypes.equals(m.parameterTypes);
    }

    @Override
    public int hashCode() {
      return Objects.hash(returnType, name, parameterTypes);
    }

    @Override
    public String toString() {
      return name + " : " + parameterTypes + " -> " + returnType;
    }

    public String getName() {
      return name;
    }
  }

  /**
   * This test is simply to ensure that reflective collection of methods includes the visibility
   * bridge, which looks like an "inherited" public method of package private class.
   */
  @Test
  public void testVisibilityBridge() throws ClassNotFoundException, RandoopSpecificationError {
    Class<?> sub = PackageSubclass.class;
    ClassOrInterfaceType declaringType = new NonParameterizedType(sub);

    // should only inherit public non-synthetic methods of package private superclass
    List<MethodSignatureForTest> superclassMethods = new ArrayList<>();
    Class<?> sup = Class.forName("randoop.reflection.accessibilitytest.PackagePrivateBase");
    for (Method m : sup.getDeclaredMethods()) {
      if (Modifier.isPublic(m.getModifiers()) && !m.isBridge() && !m.isSynthetic()) {
        superclassMethods.add(new MethodSignatureForTest(m, declaringType));
      }
    }

    List<MethodSignatureForTest> subclassMethods = new ArrayList<>();
    for (TypedOperation op : getConcreteOperations(sub)) {
      if (op.isMethodCall()) {
        subclassMethods.add(new MethodSignatureForTest(op));
      }
    }

    for (MethodSignatureForTest m : superclassMethods) {
      assertTrue(
          "superclass method "
              + m.getName()
              + " should occur in subclassMethods: "
              + subclassMethods,
          subclassMethods.contains(m));
    }
  }

  /** Tests that Randoop calls a visibility bridge with its source-level types. */
  @Test
  public void testInstantiatedSuperclass() throws RandoopSpecificationError {
    assertMethods(
        BridgeSub.class,
        "only(java.lang.String) -> java.lang.String",
        "put(java.lang.String) -> java.lang.String");
  }

  /**
   * Tests a class whose bridge exposes a method from several levels up, where the type argument
   * depends on a type variable of the class.
   */
  @Test
  public void testSeveralLevels() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.Levels.class,
        "only(java.util.List<C>) -> java.util.List<C>",
        "put(java.util.List<C>) -> java.util.List<C>");
  }

  /**
   * Regression guard: tests a class that extends a raw type. The erased types of the bridge method
   * are correct, because the inherited methods have erased types.
   */
  @Test
  public void testRawSuperclass() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.RawChild.class,
        "only(java.lang.Object) -> java.lang.Object",
        "put(java.lang.Object) -> java.lang.Object");
    assertMethods(
        BridgeMethods.RawOverloadingChild.class,
        "only(java.lang.Object) -> java.lang.Object",
        "only(java.lang.String) -> int",
        "put(java.lang.Object) -> java.lang.Object");
  }

  /** Tests a bridge that exposes a generic method. */
  @Test
  public void testGenericMethod() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.GenericMethodChild.class,
        "narrow(java.lang.CharSequence, T extends java.lang.CharSequence)"
            + " -> T extends java.lang.CharSequence",
        "wrap(java.lang.CharSequence, T extends java.lang.CharSequence) -> java.util.List<T>");
  }

  /** Tests that Randoop does not call a bridge to a method with a covariant return type. */
  @Test
  public void testCovariantReturnType() throws RandoopSpecificationError {
    assertMethods(BridgeMethods.CovariantGrandchild.class, "value() -> java.lang.String");
    assertMethods(BridgeMethods.CovariantChild.class, "value() -> java.lang.String");
  }

  /**
   * Regression guard: tests that Randoop calls a visibility bridge even if a method of the class
   * overloads it. The erased types of the bridge method are correct, because the class whose method
   * it exposes is not generic.
   */
  @Test
  public void testOverloading() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.OverloadingChild.class,
        "count(java.lang.Object) -> int",
        "count(java.lang.String) -> int");
  }

  /**
   * Regression guard: tests that the types of a visibility bridge do not mention a package-private
   * class, even if those of the exposed method do.
   */
  @Test
  public void testInaccessibleTypeArgument() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.HiddenChild.class,
        "list() -> java.util.List",
        "make() -> java.lang.Object",
        "size(java.util.List) -> int");
  }

  /**
   * Tests the return type of a visibility bridge that has an erased parameter type. A call passes a
   * raw argument, so the compiler erases a return type that is a type variable of the method.
   */
  @Test
  public void testUncheckedCall() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.UncheckedChild.class,
        "array(java.util.List, T extends java.lang.CharSequence) -> java.lang.CharSequence[]",
        "element(java.util.List, java.lang.String) -> java.lang.String",
        "same(java.util.List, T extends java.lang.CharSequence) -> java.lang.CharSequence");
  }

  /**
   * Tests that executing a bridge to a method that returns an array of a type variable performs the
   * cast that a call in source code performs.
   */
  @Test
  public void testGenericArrayReturnType() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.ArrayChild.class,
        "nested() -> java.lang.String[][]",
        "objects() -> java.lang.String[]",
        "strings() -> java.lang.String[]");
    for (TypedOperation op : getConcreteOperations(BridgeMethods.ArrayChild.class)) {
      String name = op.getOperation().getName();
      if (!op.isMethodCall() || name.equals("getClass")) {
        continue;
      }
      ExecutionOutcome outcome = op.execute(new Object[] {new BridgeMethods.ArrayChild()});
      if (name.equals("strings")) {
        assertTrue(outcome.toString(), outcome instanceof NormalExecution);
      } else {
        assertTrue(outcome.toString(), outcome instanceof ExceptionalExecution);
        Throwable exception = ((ExceptionalExecution) outcome).getException();
        assertTrue(exception.toString(), exception instanceof ClassCastException);
      }
    }
  }

  /**
   * Regression guard: tests that Randoop calls a default method of a package-private interface.
   * javac creates no visibility bridge for such a method.
   */
  @Test
  public void testDefaultMethod() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.DefaultChild.class, "identity(java.lang.String) -> java.lang.String");
  }

  /** Tests that Randoop does not call a bridge to an override if a superclass is public. */
  @Test
  public void testPublicMiddle() throws RandoopSpecificationError {
    List<String> methods = methodSignatures(BridgeMethods.PublicMiddleChild.class);
    assertTrue(
        methods.toString(),
        methods.contains(
            "put(java.util.List<java.lang.String>) -> java.util.List<java.lang.String>"));
    assertFalse(methods.toString(), methods.contains("put(java.lang.Object) -> java.lang.Object"));
  }

  /** Tests that Randoop does not call a bridge to an override of a generic method. */
  @Test
  public void testGenericOverride() throws RandoopSpecificationError {
    List<String> methods = methodSignatures(BridgeMethods.RecursiveBoundChild.class);
    assertEquals(methods.toString(), 1, methods.size());
  }

  /** Tests a class whose superclass is an inner class of a parameterized type. */
  @Test
  public void testInnerSuperclass() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.InnerChild.class,
        "only(java.lang.String) -> java.lang.String",
        "put(java.lang.String) -> java.lang.String");
    // The bridge method put(CharSequence) delegates to an override, so it is not a visibility
    // bridge.
    // If Randoop used it, its operation would be a duplicate of the one for put(String).
    for (Method m : BridgeMethods.InnerChild.class.getDeclaredMethods()) {
      if (m.isBridge() && m.getName().equals("put")) {
        assertNull(DefaultReflectionPredicate.getExposedMethod(m));
      }
    }
  }

  /**
   * Tests that Randoop uses a class even if a method of its public superclass mentions a class that
   * is missing at run time.
   */
  @Test
  public void testMissingClassInPublicSuperclass()
      throws ClassNotFoundException, RandoopSpecificationError {
    assertMethods(
        loadWithoutMissing(MissingTypes.PublicBaseChild.class.getName()),
        "value() -> java.lang.String");
  }

  /**
   * Tests that Randoop calls a visibility bridge with its erased types if the exposed method has a
   * type argument that is missing at run time.
   */
  @Test
  public void testMissingTypeArgument() throws ClassNotFoundException, RandoopSpecificationError {
    assertMethods(
        loadWithoutMissing(MissingTypes.MissingArgumentChild.class.getName()),
        "count(java.util.List) -> int");
  }

  /**
   * Tests that Randoop calls a visibility bridge with its erased types, and uses the other methods
   * of its class, if the exposed method has a type argument whose superclass is missing at run
   * time. Reading such a type argument throws NoClassDefFoundError rather than
   * TypeNotPresentException.
   */
  @Test
  public void testUnloadableTypeArgument()
      throws ClassNotFoundException, RandoopSpecificationError {
    assertMethods(
        loadWithoutMissing(MissingTypes.UnloadableArgumentChild.class.getName()),
        "count(java.util.List) -> int",
        "list() -> java.util.List",
        "own() -> java.lang.String");
  }

  /**
   * Tests that Randoop uses a visibility bridge, and the other methods of its class, even if a
   * private method of the package-private superclass mentions a class that is missing at run time.
   */
  @Test
  public void testMissingClassInHiddenSuperclass()
      throws ClassNotFoundException, RandoopSpecificationError {
    assertMethods(
        loadWithoutMissing(MissingTypes.HiddenBaseChild.class.getName()),
        "inherited() -> java.lang.String",
        "own() -> java.lang.String");
  }

  /**
   * Tests that Randoop uses a visibility bridge that its class overloads with a more specific
   * method, even if the exposed method has a type argument that is missing at run time. The
   * superclass is not generic, so the more specific method does not override the exposed method.
   */
  @Test
  public void testMissingTypeArgumentInOverload() throws ReflectiveOperationException {
    Class<?> child = loadWithoutMissing(MissingTypes.AddChild.class.getName());
    Method bridge = child.getMethod("add", Object.class, List.class);
    assertTrue(bridge.isBridge());
    assertEquals(
        child.getSuperclass().getMethod("add", Object.class, List.class),
        DefaultReflectionPredicate.getExposedMethod(bridge));
  }

  /**
   * Tests that the code for a call chooses the right overload, even if a private method of the
   * class that declares the overloads mentions a class that is missing at run time.
   */
  @Test
  public void testMissingClassInOverloadedClass()
      throws ReflectiveOperationException, RandoopSpecificationError {
    Class<?> child = loadWithoutMissing(MissingTypes.OverloadedBaseChild.class.getName());
    assertEquals(
        "(java.lang.String) (java.lang.Object) "
            + "overloadedBaseChild0.overloaded((java.lang.Object) (java.lang.Integer) 0)",
        callCode(
            child.getMethod("overloaded", Object.class), ReferenceType.forClass(Integer.class)));
  }

  /**
   * Tests that the code for a call casts a receiver of raw type, even if a private method of the
   * class of the receiver mentions a class that is missing at run time.
   */
  @Test
  public void testMissingClassInRawReceiver()
      throws ReflectiveOperationException, RandoopSpecificationError {
    Class<?> generic = loadWithoutMissing(MissingTypes.Generic.class.getName());
    assertEquals(
        "((compileerr.MissingTypes.Generic<java.lang.String>) generic0).get()",
        callCode(generic.getMethod("get"), JavaTypes.STRING_TYPE));
  }

  /**
   * Returns the code for a call to {@code method} whose arguments are null or zero. The type of the
   * receiver variable is the class that declares {@code method}, as a raw type if the class is
   * generic.
   *
   * @param method an instance method; it or its class has exactly one type parameter
   * @param typeArgument the type argument for the type parameter
   * @return the code for the call
   */
  private static String callCode(Method method, ReferenceType typeArgument)
      throws RandoopSpecificationError {
    TypedClassOperation operation = TypedOperation.forMethod(method);
    operation = operation.substitute(new Substitution(operation.getTypeParameters(), typeArgument));
    Sequence sequence = new Sequence();
    List<Variable> inputs = new ArrayList<>();
    for (int i = 0; i < operation.getInputTypes().size(); i++) {
      Type type =
          i == 0
              ? new NonParameterizedType(method.getDeclaringClass())
              : operation.getInputTypes().get(i);
      sequence =
          sequence.extend(
              TypedOperation.createNullOrZeroInitializationForType(type),
              Collections.<Variable>emptyList());
    }
    for (int i = 0; i < sequence.size(); i++) {
      inputs.add(sequence.getVariable(i));
    }
    StringBuilder code = new StringBuilder();
    operation.appendCode(inputs, code);
    return code.toString();
  }

  /**
   * Tests that the operation for a method of an enum constant's anonymous class calls the enum's
   * method, even if the return type of the former has a type argument that is missing at run time.
   */
  @Test
  public void testMissingTypeInEnumConstant()
      throws ReflectiveOperationException, RandoopSpecificationError {
    Class<?> enumClass = loadWithoutMissing(MissingTypes.MissingOverride.class.getName());
    Method overrider = enumClass.getEnumConstants()[0].getClass().getDeclaredMethod("get");
    assertThrows(TypeNotPresentException.class, overrider::getGenericReturnType);
    TypedOperation operation = TypedOperation.forMethod(overrider);
    assertEquals(enumClass.getMethod("get"), ((MethodCall) operation.getOperation()).getMethod());
    assertEquals(
        Type.forType(enumClass.getMethod("get").getGenericReturnType()).toString(),
        operation.getOutputType().toString());
  }

  /**
   * Tests that Randoop uses an enum even if the return type of a method of an enum constant's
   * anonymous class has a type argument that is missing at run time, or that the JVM cannot load.
   */
  @Test
  public void testEnumWithMissingType() throws ClassNotFoundException, RandoopSpecificationError {
    for (Class<?> c :
        Arrays.asList(MissingTypes.MissingOverride.class, MissingTypes.UnloadableOverride.class)) {
      Class<?> enumClass = loadWithoutMissing(c.getName());
      Set<Type> types = new LinkedHashSet<>();
      new ReflectionManager(IS_PUBLIC).apply(new TypeExtractor(types, IS_PUBLIC), enumClass);
      assertEquals(Collections.singleton(Type.forClass(enumClass)), types);
      assertMethods(enumClass, "get() -> java.util.List<?>");
    }
  }

  /**
   * Loads a member class of {@link MissingTypes} such that {@link MissingTypes.Missing} is absent.
   *
   * @param className the binary name of a member class of {@link MissingTypes}
   * @return the class, loaded by a class loader that cannot load {@link MissingTypes.Missing}
   */
  private static Class<?> loadWithoutMissing(String className) throws ClassNotFoundException {
    String prefix = MissingTypes.class.getName();
    String missing = MissingTypes.Missing.class.getName();
    ClassLoader loader =
        new ClassLoader(VisibilityBridgeTest.class.getClassLoader()) {
          @Override
          protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(missing)) {
              throw new ClassNotFoundException(name);
            }
            if (!name.startsWith(prefix)) {
              return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
              return loaded;
            }
            try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
              byte[] bytes = IOUtils.toByteArray(in);
              return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
              throw new ClassNotFoundException(name, e);
            }
          }
        };
    return loader.loadClass(className);
  }

  /**
   * Asserts that the methods that Randoop calls on the given class, other than {@code getClass},
   * are the given ones.
   *
   * @param c a class
   * @param expected the expected methods, each as its name, its parameter types without the
   *     receiver, and its return type
   */
  private void assertMethods(Class<?> c, String... expected) throws RandoopSpecificationError {
    assertEquals(Arrays.asList(expected), methodSignatures(c));
  }

  /**
   * Returns the methods that Randoop calls on the given class, other than {@code getClass}.
   *
   * @param c a class
   * @return the sorted methods, each as its name, its parameter types without the receiver, and its
   *     return type
   */
  private List<String> methodSignatures(Class<?> c) throws RandoopSpecificationError {
    List<String> actual = new ArrayList<>();
    for (TypedOperation op : getConcreteOperations(c)) {
      String name = op.getOperation().getName();
      if (op.isMethodCall() && !name.equals("getClass")) {
        StringJoiner params = new StringJoiner(", ", "(", ")");
        TypeTuple inputTypes = op.getInputTypes();
        for (int i = 1; i < inputTypes.size(); i++) {
          params.add(inputTypes.get(i).toString());
        }
        actual.add(name + params + " -> " + op.getOutputType());
      }
    }
    Collections.sort(actual);
    return actual;
  }

  private Set<TypedOperation> getConcreteOperations(Class<?> c) throws RandoopSpecificationError {
    return new LinkedHashSet<>(OperationExtractor.operations(c));
  }
}
