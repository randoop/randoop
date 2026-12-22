package randoop.reflection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import compileerr.BridgeMethods;
import compileerr.BridgeSub;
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
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.TypedOperation;
import randoop.reflection.accessibilitytest.PackageSubclass;
import randoop.types.ClassOrInterfaceType;
import randoop.types.NonParameterizedType;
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

  /** Tests a class that extends a raw type, whose methods have erased types. */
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

  /** Tests that Randoop calls a visibility bridge that a method of the class overloads. */
  @Test
  public void testOverloading() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.OverloadingChild.class,
        "count(java.lang.Object) -> int",
        "count(java.lang.String) -> int");
  }

  /** Tests that the types of a visibility bridge do not mention a package-private class. */
  @Test
  public void testInaccessibleTypeArgument() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.HiddenChild.class,
        "list() -> java.util.List",
        "make() -> java.lang.Object",
        "size(java.util.List) -> int");
  }

  /** Tests that Randoop calls a default method of a package-private interface. */
  @Test
  public void testDefaultMethod() throws RandoopSpecificationError {
    assertMethods(
        BridgeMethods.DefaultChild.class, "identity(java.lang.String) -> java.lang.String");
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
    assertEquals(Arrays.asList(expected), actual);
  }

  private Set<TypedOperation> getConcreteOperations(Class<?> c) throws RandoopSpecificationError {
    return new LinkedHashSet<>(OperationExtractor.operations(c));
  }
}
