package randoop.reflection;

import static org.hamcrest.CoreMatchers.anyOf;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.CallableOperation;
import randoop.operation.FieldGet;
import randoop.operation.FieldSet;
import randoop.operation.TypedOperation;
import randoop.reflection.accessibilitytest.InaccessibleTypesInput;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;

/**
 * Tests for {@link OperationExtractor} to ensure it is collecting the right types and operations.
 * Tests separately for a concrete class and a generic class.
 */
public class OperationExtractorTest {

  @Test
  public void concreteClassTest() throws RandoopSpecificationError {
    Class<?> c;
    try {
      c = TypeNames.getTypeForName("randoop.reflection.ConcreteClass");
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("didn't find class: " + e);
      throw new Error("Unreachable");
    }
    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    Collection<TypedOperation> operations = OperationExtractor.operations(classType);
    assertEquals(c.getName(), classType.getBinaryName());

    assertEquals(14, operations.size());

    int genericOpCount = 0;
    int wildcardOpCount = 0;
    for (TypedOperation operation : operations) {
      if (operation.isGeneric()) {
        genericOpCount++;
      }
      if (operation.hasWildcardTypes()) {
        wildcardOpCount++;
      }
    }
    assertEquals(1, genericOpCount);
    assertEquals(1, wildcardOpCount);
  }

  @Test
  public void genericClassTest() throws RandoopSpecificationError {
    Class<?> c;
    try {
      c = TypeNames.getTypeForName("randoop.reflection.GenericClass");
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("didn't find class: " + e);
      throw new Error("Unreachable");
    }
    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    assertTrue(classType.isGeneric());

    assertFalse(classType.getTypeParameters().isEmpty());
    Substitution substitution =
        new Substitution(classType.getTypeParameters(), (ReferenceType) JavaTypes.STRING_TYPE);
    classType = classType.substitute(substitution);
    final Collection<TypedOperation> operations = OperationExtractor.operations(classType);
    assertEquals(21, operations.size());
  }

  @Test
  public void memberOfGenericTest() throws RandoopSpecificationError {
    String classname = "randoop.reflection.GenericTreeWithInnerNode";
    Class<?> c;
    try {
      c = TypeNames.getTypeForName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("did not find class: " + e);
      throw new Error("Unreachable");
    }
    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    assertTrue(classType.isGeneric());
    assertFalse(classType.getTypeParameters().isEmpty());

    Substitution substitution =
        new Substitution(classType.getTypeParameters(), (ReferenceType) JavaTypes.STRING_TYPE);
    classType = classType.substitute(substitution);

    final Collection<TypedOperation> operations = OperationExtractor.operations(classType);
    assertEquals(4, operations.size());

    ClassOrInterfaceType memberType = null;
    for (TypedOperation operation : operations) {
      if (!operation.getOutputType().equals(classType)
          && !operation.getOutputType().equals(JavaTypes.VOID_TYPE)) {
        memberType = (ClassOrInterfaceType) operation.getOutputType();
      }
    }
    assertNotNull(memberType);
    assertEquals(
        "randoop.reflection.GenericTreeWithInnerNode<java.lang.String>$Node",
        memberType.getBinaryName());
    assertFalse(memberType.isGeneric());
    assertTrue(memberType.isParameterized());
  }

  @Test
  public void memberExtendingEnclosingTest() throws RandoopSpecificationError {
    String classname = "randoop.reflection.GenericWithInnerSub$Inner";
    Class<?> c;
    try {
      c = TypeNames.getTypeForName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("did not find class: " + e);
      throw new Error("Unreachable");
    }
    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    assertFalse(classType.isGeneric());
    assertTrue(classType.getTypeParameters().isEmpty());
    assertFalse(classType.isParameterized());
    final Collection<TypedOperation> operations = OperationExtractor.operations(classType);
    assertEquals(3, operations.size());
  }

  @Test
  public void partialInstantiationTest() throws RandoopSpecificationError {
    final Set<TypedOperation> operations = new LinkedHashSet<>();
    // The superclass of PartialBindingInput has a package-private type argument.
    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate(
            this.getClass().getPackage().getName());
    ReflectionManager mgr = new ReflectionManager(accessibility);

    String classname = "randoop.reflection.PartialBindingInput";
    Class<?> c;
    try {
      c = TypeNames.getTypeForName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("did not find class: " + e);
      throw new Error("Unreachable");
    }
    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    assertFalse(classType.isGeneric());
    assertFalse(classType.isParameterized());
    assertTrue(classType.getTypeParameters().isEmpty());
    final OperationExtractor extractor =
        new OperationExtractor(classType, new DefaultReflectionPredicate(), accessibility);
    mgr.apply(extractor, classType.getRuntimeClass());
    operations.addAll(extractor.getOperations());
    assertEquals(4, operations.size());
  }

  @Test
  public void inaccessibleArgumentTest() throws RandoopSpecificationError {
    String classname = "randoop.reflection.accessibilitytest.InaccessibleArgumentInput";
    Class<?> c;
    try {
      c = TypeNames.getTypeForName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("did not find class: " + e);
      throw new Error("Unreachable");
    }

    final Collection<TypedOperation> operations = OperationExtractor.operations(c);
    assertEquals(3, operations.size());
    for (TypedOperation operation : operations) {
      assertThat(
          "should be wildcard or variable",
          operation.getName(),
          anyOf(
              is(
                  equalTo(
                      "randoop.reflection.accessibilitytest.InaccessibleArgumentInput.mTypeVariable")),
              is(
                  equalTo(
                      "randoop.reflection.accessibilitytest.InaccessibleArgumentInput.mWildcard")),
              is(equalTo("java.lang.Object.getClass"))));
    }
  }

  /**
   * Returns the output type of each method that {@link OperationExtractor} returns for the given
   * class.
   *
   * @param c a class
   * @return a map from the simple name of each method of {@code c} to its output type
   */
  private static Map<String, Type> methodOutputTypes(Class<?> c) throws RandoopSpecificationError {
    Map<String, Type> result = new HashMap<>();
    for (TypedOperation operation : OperationExtractor.operations(c)) {
      if (operation.isMethodCall()) {
        String name = operation.getName();
        result.put(name.substring(name.lastIndexOf('.') + 1), operation.getOutputType());
      }
    }
    return result;
  }

  /**
   * A class, generic or not, that extends a member class of an instantiation of a generic class
   * matches the member class through that superclass, whose enclosing type supplies the type
   * arguments. A class that is not generic inherits operations that are instantiated by those type
   * arguments.
   */
  @Test
  public void memberSubclassTest() throws RandoopSpecificationError {
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();

    // InnerSubclass extends MemberSubclassOuter<Integer>.Inner.
    ClassOrInterfaceType genericInner =
        ClassOrInterfaceType.forClass(MemberSubclassOuter.Inner.class);
    Substitution substitution =
        ClassOrInterfaceType.forClass(MemberSubclassOuter.InnerSubclass.class)
            .getInstantiatingSubstitution(genericInner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(genericInner.getTypeParameters().get(0)));
    assertEquals(
        integerType, methodOutputTypes(MemberSubclassOuter.InnerSubclass.class).get("getT"));

    // GenericInnerSubclass<X> extends MemberSubclassOuter<Integer>.Inner; both its generic form and
    // an instantiation of it match the goal type through its superclass.
    GenericClassType genericInnerSubclass =
        (GenericClassType)
            ClassOrInterfaceType.forClass(MemberSubclassOuter.GenericInnerSubclass.class);
    substitution = genericInnerSubclass.getInstantiatingSubstitution(genericInner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(genericInner.getTypeParameters().get(0)));
    substitution =
        genericInnerSubclass
            .instantiate(JavaTypes.STRING_TYPE)
            .getInstantiatingSubstitution(genericInner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(genericInner.getTypeParameters().get(0)));

    // StringInnerSubclass extends MemberSubclassOuter<Integer>.StringInner, which extends
    // GenericInner<String>.
    ClassOrInterfaceType genericGenericInner =
        ClassOrInterfaceType.forClass(MemberSubclassOuter.GenericInner.class);
    substitution =
        ClassOrInterfaceType.forClass(MemberSubclassOuter.StringInnerSubclass.class)
            .getInstantiatingSubstitution(genericGenericInner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(genericGenericInner.getTypeParameters().get(0)));
    assertEquals(
        JavaTypes.STRING_TYPE, substitution.get(genericGenericInner.getTypeParameters().get(1)));
    Map<String, Type> outputTypes =
        methodOutputTypes(MemberSubclassOuter.StringInnerSubclass.class);
    assertEquals(integerType, outputTypes.get("getT"));
    assertEquals(JavaTypes.STRING_TYPE, outputTypes.get("getI"));
  }

  /** A non-public class with public static members, which subclasses inherit. */
  static class NonPublicBase {
    /** A static field. */
    public static int staticField = 0;

    /**
     * Returns the argument.
     *
     * @param x an integer
     * @return {@code x}
     */
    public static int id(int x) {
      return x;
    }
  }

  /** A public class that inherits static members from a non-public class. */
  public static class PublicSubclass extends NonPublicBase {}

  /**
   * A static method is extracted only if source code can name the class through which the method is
   * called. Source code cannot name a local or anonymous class.
   */
  @Test
  public void staticMethodOfUnnameableClassTest() throws RandoopSpecificationError {
    class Local extends NonPublicBase {}
    Object anonymous = new NonPublicBase() {};

    assertTrue(methodOutputTypes(PublicSubclass.class).containsKey("id"));
    assertFalse(methodOutputTypes(Local.class).containsKey("id"));
    assertFalse(methodOutputTypes(anonymous.getClass()).containsKey("id"));
  }

  /**
   * A static field is extracted only if source code can name the class through which the field is
   * accessed. Source code cannot name a local or anonymous class.
   */
  @Test
  public void staticFieldOfUnnameableClassTest() throws RandoopSpecificationError {
    class Local extends NonPublicBase {}
    Object anonymous = new NonPublicBase() {};

    // Each non-final field has a getter and a setter.
    assertEquals(2, numFieldOperations(PublicSubclass.class, "staticField"));
    assertEquals(0, numFieldOperations(Local.class, "staticField"));
    assertEquals(0, numFieldOperations(anonymous.getClass(), "staticField"));
  }

  /**
   * A static field is not extracted if its declaring class has a name but is inaccessible, and the
   * class that inherits it is accessible but is local or anonymous.
   */
  @Test
  public void staticFieldInheritedByUnnameableClassTest() throws RandoopSpecificationError {
    // InaccessibleTypesInput.Sub inherits staticField from a package-private class in its package.
    class Local extends InaccessibleTypesInput.Sub {}
    Object anonymous = new InaccessibleTypesInput.Sub() {};

    // Local and anonymous classes are not public, but this package can access them.
    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate(
            this.getClass().getPackage().getName());
    assertTrue(accessibility.isAccessible(Local.class));
    assertTrue(accessibility.isAccessible(anonymous.getClass()));

    // Each non-final field has a getter and a setter.
    assertEquals(
        2, numFieldOperations(InaccessibleTypesInput.Sub.class, "staticField", accessibility));
    assertEquals(0, numFieldOperations(Local.class, "staticField", accessibility));
    assertEquals(0, numFieldOperations(anonymous.getClass(), "staticField", accessibility));
  }

  /**
   * A static field is not extracted if its declaring class is a generic local class, even if the
   * inheriting class extends the raw type of the declaring class.
   */
  @Test
  public void staticFieldInheritedFromRawLocalClassTest() throws RandoopSpecificationError {
    class GenericLocal<T> {
      public static final int CONSTANT = 1;
    }
    @SuppressWarnings("rawtypes")
    class RawSub extends GenericLocal {}

    // Local classes are not public, but this package can access them.
    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate(
            this.getClass().getPackage().getName());
    assertTrue(accessibility.isAccessible(GenericLocal.class));
    assertTrue(accessibility.isAccessible(RawSub.class));

    assertEquals(0, numFieldOperations(RawSub.class, "CONSTANT", accessibility));
  }

  /**
   * A generic class with public fields.
   *
   * @param <T> the type of the instance field
   */
  public static class GenericWithFields<T> {
    /** A constant. */
    public static final int CONSTANT = 1;

    /** A field whose type is a type variable. */
    public T element;
  }

  /** A class that inherits fields from a raw type. */
  @SuppressWarnings("rawtypes")
  public static class RawSubclass extends GenericWithFields {}

  /**
   * A class provides each field that it inherits from an accessible raw type. The declaring type is
   * the raw type, and the receiver type is the inheriting class. The type of an instance field is
   * erased (JLS section 4.8).
   */
  @Test
  public void fieldInheritedFromAccessibleRawTypeTest() throws RandoopSpecificationError {
    String base = GenericWithFields.class.getName();
    String sub = RawSubclass.class.getName();
    Set<String> expected = new HashSet<>();
    expected.add(base + ".<get>(CONSTANT) : () -> int");
    expected.add(base + ".<get>(element) : (" + sub + ") -> java.lang.Object");
    expected.add(base + ".<set>(element) : (" + sub + ", java.lang.Object) -> void");

    Set<String> actual = new HashSet<>();
    for (TypedOperation operation : OperationExtractor.operations(RawSubclass.class)) {
      CallableOperation op = operation.getOperation();
      if (op instanceof FieldGet || op instanceof FieldSet) {
        actual.add(operation.toString());
      }
    }
    assertEquals(expected, actual);
  }

  /**
   * Returns the number of operations extracted from the given class that get or set the given
   * field, when only public classes and members are accessible.
   *
   * @param c a class
   * @param fieldName the simple name of a field
   * @return the number of getters and setters for the field
   * @throws RandoopSpecificationError if a specification is malformed
   */
  private static int numFieldOperations(Class<?> c, String fieldName)
      throws RandoopSpecificationError {
    return numFieldOperations(c, fieldName, AccessibilityPredicate.IS_PUBLIC);
  }

  /**
   * Returns the number of operations extracted from the given class that get or set the given
   * field.
   *
   * @param c a class
   * @param fieldName the simple name of a field
   * @param accessibility the predicate for test accessibility
   * @return the number of getters and setters for the field
   * @throws RandoopSpecificationError if a specification is malformed
   */
  private static int numFieldOperations(
      Class<?> c, String fieldName, AccessibilityPredicate accessibility)
      throws RandoopSpecificationError {
    int result = 0;
    for (TypedOperation operation :
        OperationExtractor.operations(c, new DefaultReflectionPredicate(), accessibility)) {
      CallableOperation op = operation.getOperation();
      if ((op instanceof FieldGet || op instanceof FieldSet) && op.getName().contains(fieldName)) {
        result++;
      }
    }
    return result;
  }

  /** The reflection predicate accepts a method of a local class, which has no canonical name. */
  @Test
  public void localClassMethodPredicateTest() throws NoSuchMethodException {
    class Local {
      @SuppressWarnings("unused") // used via reflection
      public void m() {}
    }

    assertTrue(new DefaultReflectionPredicate().test(Local.class.getDeclaredMethod("m")));
  }
}
