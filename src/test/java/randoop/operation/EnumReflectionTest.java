package randoop.operation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Test;
import randoop.ExecutionOutcome;
import randoop.NormalExecution;
import randoop.condition.RandoopSpecificationError;
import randoop.reflection.DeclarationExtractor;
import randoop.reflection.DefaultReflectionPredicate;
import randoop.reflection.OperationExtractor;
import randoop.test.ClassWithInnerEnum;
import randoop.test.Coin;
import randoop.test.EnumAsPredicate;
import randoop.test.EnumConstantBodies;
import randoop.test.OperatorEnum;
import randoop.test.PlayingCard;
import randoop.test.SimpleEnum;
import randoop.types.ClassOrInterfaceType;
import randoop.types.InstantiatedType;
import randoop.types.NonParameterizedType;
import randoop.types.RandoopTypeException;
import randoop.types.Type;
import randoop.types.TypeTuple;

/**
 * EnumReflectionTest consists of tests of reflection classes to verify what is collected from enums
 * and classes using enums. In particular, want to collect enum constants, methods of enum (esp. if
 * abstract), enums that are inner types.
 */
public class EnumReflectionTest {

  /**
   * simpleEnum tests that for a simple enum (constants and no explicit methods) that we just get
   * the constant values and no methods. Uses randoop.test.SimpleEnum, which is a basic enum with
   * four values: ONE, TWO, THREE, and FOUR.
   */
  @Test
  public void simpleEnumTest() throws RandoopSpecificationError {
    Class<?> se = SimpleEnum.class;
    ClassOrInterfaceType declaringType = new NonParameterizedType(se);

    @SuppressWarnings("unchecked")
    List<Enum<?>> include = asList(se.getEnumConstants());
    @SuppressWarnings("unchecked")
    List<Method> exclude = Arrays.asList(se.getMethods());
    List<TypedOperation> actual = getConcreteOperations(se);

    assertEquals(include.size(), actual.size());

    for (Enum<?> e : include) {
      assertTrue(
          "enum constant " + e.name() + " should occur", actual.contains(createEnumOperation(e)));
    }
    for (Method m : exclude) {
      assertFalse(
          "method " + m.toGenericString() + " should not occur in simple enum",
          actual.contains(createMethodCall(m, declaringType)));
    }
  }

  private List<Enum<?>> asList(Object[] enumConstants) {
    List<Enum<?>> list = new ArrayList<>();
    for (Object obj : enumConstants) {
      if (obj instanceof Enum) {
        list.add((Enum<?>) obj);
      }
    }
    return list;
  }

  /**
   * innerEnum tests that Reflection.getStatements is collecting simple enum constants from a class.
   * Uses randoop.test.PlayingCard, which has two public enums, one private enum, and one enum with
   * package access.
   */
  @SuppressWarnings("unchecked")
  @Test
  public void innerEnumTest() throws RandoopSpecificationError {
    Class<?> pc = PlayingCard.class;

    List<Enum<?>> include = new ArrayList<>();
    List<Enum<?>> exclude = new ArrayList<>();
    for (Class<?> c : pc.getDeclaredClasses()) {
      int mods = c.getModifiers();
      if (c.isEnum()) {
        if (Modifier.isPublic(mods)) {
          include.addAll(asList(c.getEnumConstants()));
        } else {
          exclude.addAll(asList(c.getEnumConstants()));
        }
      }
    }

    List<TypedOperation> actual = getConcreteOperations(pc);

    for (Enum<?> e : include) {
      assertTrue(
          "enum constant " + e.name() + " should occur", actual.contains(createEnumOperation(e)));
    }
    for (Enum<?> e : exclude) {
      assertFalse(
          "enum constant " + e.name() + " should not occur",
          actual.contains(createEnumOperation(e)));
    }

    assertEquals(include.size() + 8, actual.size());
  }

  @Test
  public void innerEnumWithMethodsTest() throws RandoopSpecificationError {
    Class<?> cwim = ClassWithInnerEnum.class;

    List<TypedOperation> include = new ArrayList<>();
    List<TypedOperation> exclude = new ArrayList<>();
    for (Class<?> c : cwim.getDeclaredClasses()) {
      if (c.isEnum()) {
        ClassOrInterfaceType enumType = ClassOrInterfaceType.forClass(c);
        for (Object obj : c.getEnumConstants()) {
          Enum<?> e = (Enum<?>) obj;
          include.add(createEnumOperation(e));
        }
        for (Method m : c.getDeclaredMethods()) {
          if (Modifier.isPublic(m.getModifiers())) {
            if (!m.getName().equals("values") && !m.getName().equals("valueOf")) {
              include.add(createMethodCall(m, enumType));
            } else {
              exclude.add(createMethodCall(m, enumType));
            }
          }
        }
      }
    }

    // TODO test that declaring class of operations for inner enum is enum

    List<TypedOperation> actual = getConcreteOperations(cwim);
    assertEquals(14, actual.size());

    for (TypedOperation op : include) {
      assertTrue("operation " + op + " should occur", actual.contains(op));
    }
    for (TypedOperation op : exclude) {
      assertFalse("operation " + op + " should not occur", actual.contains(op));
    }
  }

  @SuppressWarnings("GetClassOnEnum")
  @Test
  public void enumAsPredicateTest() throws RandoopSpecificationError {
    Class<?> c = EnumAsPredicate.class;
    assertTrue(c.isEnum());

    ClassOrInterfaceType enumType = ClassOrInterfaceType.forClass(c);
    List<ClassOrInterfaceType> interfaces = enumType.getInterfaces();
    assertEquals(interfaces.size(), 1);
    InstantiatedType interfaceType = (InstantiatedType) interfaces.get(0);

    List<TypedOperation> include = new ArrayList<>();
    List<TypedOperation> exclude = new ArrayList<>();
    Map<String, Set<TypedClassOperation>> overrideMap = new LinkedHashMap<>();
    for (Object obj : c.getEnumConstants()) {
      Enum<?> e = (Enum<?>) obj;
      include.add(createEnumOperation(e));
      for (Method m : e.getClass().getDeclaredMethods()) {
        Set<TypedClassOperation> opSet = overrideMap.get(m.getName());
        if (opSet == null) {
          opSet = new HashSet<>();
        }
        opSet.add(createMethodCall(m, enumType));
        overrideMap.put(m.getName(), opSet);
      }
    }
    for (Method m : c.getDeclaredMethods()) {
      if (Modifier.isPublic(m.getModifiers())) {
        if (!m.getName().equals("values") && !m.getName().equals("valueOf")) {
          include.add(createMethodCall(m, enumType));
        } else {
          exclude.add(createMethodCall(m, enumType));
        }
      }
    }

    for (Method publicMethod : c.getMethods()) {
      Set<TypedClassOperation> opSet = overrideMap.get(publicMethod.getName());
      if (opSet != null) {
        TypedClassOperation actualEnumOp =
            createMethodCall(publicMethod, enumType)
                .substitute(interfaceType.getTypeSubstitution());
        include.add(actualEnumOp);
      }
    }

    List<TypedOperation> actual = getConcreteOperations(c);
    assertEquals(5, actual.size());

    for (TypedOperation op : actual) {
      if (op.getName().equals("test")) {
        // noinspection UnnecessaryBoxing
        checkOutcome(op, new Object[] {EnumAsPredicate.ONE, Integer.valueOf(0)}, false);
        // noinspection UnnecessaryBoxing
        checkOutcome(op, new Object[] {EnumAsPredicate.TWO, Integer.valueOf(0)}, true);
      }
    }

    for (TypedOperation op : include) {
      assertTrue(String.format("operation %n%s%nshould occur", op), actual.contains(op));
    }
    for (TypedOperation op : exclude) {
      assertFalse(String.format("operation %n%s%n should not occur", op), actual.contains(op));
    }
  }

  private void checkOutcome(TypedOperation op, Object[] input, Object expected) {
    ExecutionOutcome outcome = op.execute(input);
    assertTrue(
        "should have normal execution, outcome: " + outcome, outcome instanceof NormalExecution);
    NormalExecution exec = (NormalExecution) outcome;
    assertEquals(expected, exec.getRuntimeValue());
  }

  /**
   * valueEnum tests Reflection.getStatements for an enum with a field. Uses randoop.test.Coin,
   * which has a private int field, a private constructor, and one public accessor method. Expect
   * that should return the constants and accessor. Note that compiler ensures constructor access is
   * at least package level.
   */
  @Test
  public void valueEnum() throws RandoopSpecificationError {
    Class<?> coin = Coin.class;
    ClassOrInterfaceType declaringType = new NonParameterizedType(coin);

    List<TypedOperation> actual = getConcreteOperations(coin);

    int count = 0;
    for (Object obj : coin.getEnumConstants()) {
      Enum<?> e = (Enum<?>) obj;
      assertTrue(
          "enum constant " + e.name() + " should occur", actual.contains(createEnumOperation(e)));
      count++;
    }

    for (Constructor<?> con : coin.getDeclaredConstructors()) {
      try {
        assertFalse(
            "enum constructor " + con.getName() + "should not occur",
            actual.contains(createConstructorCall(con)));
      } catch (RandoopTypeException e) {
        fail("type error: " + e);
      }
    }

    for (Method publicMethod : coin.getMethods()) {
      TypedOperation mc = createMethodCall(publicMethod, declaringType);
      if (publicMethod.getName().equals("value")) {
        assertTrue(
            "enum method " + publicMethod.toGenericString() + " should occur", actual.contains(mc));
        count++;
      } else {
        assertFalse(
            "enum method " + publicMethod.toGenericString() + " should not occur",
            actual.contains(mc));
      }
    }
    assertEquals(count, actual.size());
  }

  /**
   * abstractMethodEnum tests Reflection.getStatements for an enum with an abstract method and
   * overridden Object methods. Uses randoop.test.Operator that has four constants, one abstract
   * method eval and each constant implements eval and toString.
   */
  @SuppressWarnings("GetClassOnEnum")
  @Test
  public void abstractMethodEnum() throws RandoopSpecificationError {
    Class<?> op = OperatorEnum.class;
    ClassOrInterfaceType declaringType = new NonParameterizedType(op);

    List<TypedOperation> actual = getConcreteOperations(op);
    Set<String> overrides = new TreeSet<>();
    int count = 0;
    for (Object obj : op.getEnumConstants()) {
      Enum<?> e = (Enum<?>) obj;
      assertTrue(
          "enum constant " + e.name() + " should occur", actual.contains(createEnumOperation(e)));
      count++;
      for (Method m : e.getClass().getDeclaredMethods()) {
        overrides.add(m.getName());
      }
    }

    for (Method publicMethod : op.getMethods()) {
      TypedOperation mc = createMethodCall(publicMethod, declaringType);
      if (overrides.contains(publicMethod.getName())) {
        assertTrue("enum method " + mc + " should occur", actual.contains(mc));
        count++;
      } else {
        assertFalse("enum method " + mc + " should not occur", actual.contains(mc));
      }
    }

    assertEquals(count, actual.size());
  }

  /** The body of a constant declares a method that overloads a method of the enum. */
  @Test
  public void constantBodyOverloads() throws RandoopSpecificationError {
    assertOperations(
        EnumConstantBodies.Overload.class,
        "Overload.A : () -> Overload",
        "Overload.B : () -> Overload",
        "Overload.count : (Overload, java.lang.String[]) -> int",
        "Overload.foo : (Overload) -> int");
  }

  /** The body of a constant overrides a generic method of the enum. */
  @Test
  public void constantBodyOverridesGenericMethod() throws RandoopSpecificationError {
    assertOperations(
        EnumConstantBodies.GenericMethod.class,
        "GenericMethod.A : () -> GenericMethod",
        "GenericMethod.B : () -> GenericMethod",
        "GenericMethod.id : (GenericMethod, T) -> T",
        "GenericMethod.max : (GenericMethod, T[]) -> T extends java.lang.Comparable<T>");
  }

  /** The body of a constant overrides a method, but declares a raw parameter type. */
  @Test
  public void constantBodyHasRawParameter() throws RandoopSpecificationError {
    assertOperations(
        EnumConstantBodies.RawParameter.class,
        "RawParameter.A : () -> RawParameter",
        "RawParameter.B : () -> RawParameter",
        "RawParameter.len : (RawParameter, java.util.List<java.lang.String>) -> int");
  }

  /**
   * Only the body of a constant implements a method that the enum inherits. Each operation is a
   * member of the enum, and no operation calls an inherited method that no constant overrides.
   */
  @Test
  public void constantBodyImplementsInheritedMethod() throws RandoopSpecificationError {
    assertOperations(
        EnumConstantBodies.Inheriting.class,
        "Inheriting.A : () -> Inheriting",
        "Inheriting.B : () -> Inheriting",
        "Inheriting.echo : (Inheriting, T) -> T",
        "Inheriting.get : (Inheriting) -> java.lang.CharSequence",
        "Inheriting.put : (Inheriting, java.lang.CharSequence) -> void",
        "Inheriting.putAll : (Inheriting, java.util.List<java.lang.CharSequence>) -> void",
        "Inheriting.toString : (Inheriting) -> java.lang.String");
  }

  /**
   * The body of a constant overrides a method with a more specific return type or with wider
   * visibility. Each operation has the return type of the enum's method, and no operation calls a
   * bridge method or a method that is not public in the enum.
   */
  @Test
  public void constantBodyChangesReturnTypeOrVisibility() throws RandoopSpecificationError {
    assertOperations(
        EnumConstantBodies.Covariant.class,
        "Covariant.A : () -> Covariant",
        "Covariant.get : (Covariant) -> java.lang.CharSequence",
        "Covariant.scale : (Covariant, int) -> int",
        "Covariant.value : (Covariant) -> java.lang.Number");
  }

  /**
   * The body of a constant overrides 2 inherited methods whose return types have the same erasure.
   * The operation has the more specific return type.
   */
  @Test
  public void constantBodyOverridesTwoInheritedMethods() throws RandoopSpecificationError {
    assertOperations(
        EnumConstantBodies.TwoInterfaces.class,
        "TwoInterfaces.A : () -> TwoInterfaces",
        "TwoInterfaces.get : (TwoInterfaces) -> java.lang.String");
  }

  /**
   * {@link TypedOperation#forMethod} accepts a method that overrides no method of the enum. A user
   * can name such a method in the file for {@code --side-effect-free-methods}.
   */
  @SuppressWarnings("GetClassOnEnum")
  @Test
  public void constantBodyMethodNotInEnum()
      throws NoSuchMethodException, RandoopSpecificationError {
    Method method = EnumConstantBodies.Overload.A.getClass().getDeclaredMethod("notInEnum");
    TypedOperation operation = TypedOperation.forMethod(method);
    assertEquals(method, ((MethodCall) operation.getOperation()).getMethod());
  }

  /**
   * Asserts that the operations of {@code c} are {@code expected}.
   *
   * @param c a member class of {@link EnumConstantBodies}
   * @param expected the operations, in the form "name : (input types) -> output type" and in
   *     alphabetical order; each name omits the prefix "randoop.test.EnumConstantBodies$"
   */
  private void assertOperations(Class<?> c, String... expected) throws RandoopSpecificationError {
    List<String> actual = new ArrayList<>();
    for (TypedOperation operation : getConcreteOperations(c)) {
      actual.add(
          (operation.getName()
                  + " : "
                  + operation.getInputTypes()
                  + " -> "
                  + operation.getOutputType())
              .replace(EnumConstantBodies.class.getName() + "$", "")
              .replace(EnumConstantBodies.class.getName() + ".", ""));
    }
    Collections.sort(actual);
    assertEquals(
        String.join(System.lineSeparator(), expected), String.join(System.lineSeparator(), actual));
  }

  private List<TypedOperation> getConcreteOperations(Class<?> c) throws RandoopSpecificationError {
    Set<ClassOrInterfaceType> classTypes =
        DeclarationExtractor.classTypes(c, new DefaultReflectionPredicate(), IS_PUBLIC);
    return OperationExtractor.operations(classTypes);
  }

  private TypedClassOperation createEnumOperation(Enum<?> e) {
    CallableOperation eOp = new EnumConstant(e);
    ClassOrInterfaceType enumType = new NonParameterizedType(e.getDeclaringClass());
    return new TypedClassOperation(eOp, enumType, new TypeTuple(), enumType);
  }

  private TypedClassOperation createConstructorCall(Constructor<?> con)
      throws RandoopTypeException {
    ConstructorCall op = new ConstructorCall(con);
    ClassOrInterfaceType declaringType = ClassOrInterfaceType.forClass(con.getDeclaringClass());
    List<Type> paramTypes = new ArrayList<>();
    for (java.lang.reflect.Type pc : con.getGenericParameterTypes()) {
      paramTypes.add(Type.forType(pc));
    }
    return new TypedClassOperation(op, declaringType, new TypeTuple(paramTypes), declaringType);
  }

  private TypedClassOperation createMethodCall(Method m, ClassOrInterfaceType declaringType) {
    MethodCall op = new MethodCall(m);
    List<Type> paramTypes = new ArrayList<>();
    paramTypes.add(declaringType);
    for (java.lang.reflect.Type t : m.getGenericParameterTypes()) {
      paramTypes.add(Type.forType(t));
    }
    Type outputType = Type.forType(m.getGenericReturnType());
    return new TypedClassOperation(op, declaringType, new TypeTuple(paramTypes), outputType);
  }
}
