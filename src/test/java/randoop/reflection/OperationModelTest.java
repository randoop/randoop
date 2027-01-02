package randoop.reflection;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.isOneOf;
import static org.hamcrest.core.AnyOf.anyOf;
import static org.hamcrest.core.IsEqual.equalTo;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import compileerr.OuterGeneric;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.junit.Test;
import randoop.ExecutionOutcome;
import randoop.NormalExecution;
import randoop.condition.RandoopSpecificationError;
import randoop.main.ClassNameErrorHandler;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopClassNameError;
import randoop.main.RandoopUsageError;
import randoop.main.ThrowClassNameError;
import randoop.main.WarnOnBadClassName;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.supertypetest.InheritedEnum;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.JavaTypes;
import randoop.types.Type;

/** Tests of {@link randoop.reflection.OperationModel}. */
public class OperationModelTest {

  @Test
  public void linkedListTest() {
    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate();
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add("java.util.LinkedList");
    Set<@ClassGetName String> coveredClassnames = new LinkedHashSet<>();
    ClassNameErrorHandler errorHandler = new ThrowClassNameError();
    List<String> literalsFileList = new ArrayList<>();
    OperationModel model = null;
    try {
      model =
          OperationModel.createModel(
              IS_PUBLIC,
              reflectionPredicate,
              classnames,
              coveredClassnames,
              errorHandler,
              literalsFileList);
    } catch (SignatureParseException e) {
      fail("failed to parse operation: " + e.getMessage());
    } catch (NoSuchMethodException e) {
      fail("did not find method: " + e.getMessage());
    } catch (RandoopClassNameError e) {
      fail("bad class name: " + e.getMessage());
    } catch (RandoopSpecificationError e) {
      fail("bad specification: " + e.getMessage());
    }
    assertNotNull(model);

    assertEquals(2, model.getClassTypes().size());
    int genericOpCount = 0;
    int concreteOpCount = 0;
    int wildcardTypeCount = 0;
    for (TypedOperation operation : model.getOperations()) {
      if (operation.isGeneric()) {
        genericOpCount++;
      } else if (operation.hasWildcardTypes()) {
        wildcardTypeCount++;
      } else {
        concreteOpCount++;
      }
    }
    assertEquals(1, concreteOpCount);
    assertThat(
        "generic operation count (JDK7: 50, JDK8: 57, JDK11: 58, JDK21: 59)",
        genericOpCount,
        isOneOf(50, 57, 58, 59));
    assertEquals(1, wildcardTypeCount);
    assertEquals(concreteOpCount + genericOpCount + 1, model.getOperations().size());
  }

  @Test
  public void classWithInnerClassTest() {
    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate();
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add("randoop.test.ClassWithInnerClass");
    classnames.add("randoop.test.ClassWithInnerClass$A");
    Set<@ClassGetName String> coveredClassnames = new LinkedHashSet<>();
    ClassNameErrorHandler errorHandler = new WarnOnBadClassName();
    List<String> literalsFileList = new ArrayList<>();
    OperationModel model = null;
    try {
      model =
          OperationModel.createModel(
              IS_PUBLIC,
              reflectionPredicate,
              classnames,
              coveredClassnames,
              errorHandler,
              literalsFileList);
    } catch (SignatureParseException e) {
      fail("failed to parse operation: " + e.getMessage());
    } catch (NoSuchMethodException e) {
      fail("did not find method: " + e.getMessage());
    } catch (RandoopClassNameError e) {
      fail("bad class name: " + e.getMessage());
    } catch (RandoopSpecificationError e) {
      fail("bad specification: " + e.getMessage());
    }
    assertNotNull(model);
    assertEquals(3, model.getClassTypes().size());

    assertTrue(model.getOperations().size() > 1);
  }

  @Test
  public void instantiationTest() {
    OperationModel model = getOperationModel("randoop.reflection.GenericClass");
    assertNotNull(model);

    assertEquals(2, model.getClassTypes().size());

    for (ClassOrInterfaceType classType : model.getClassTypes()) {
      assertTrue(classType.isObject() || classType.isGeneric());
    }

    int genericOpCount = 0;
    int wildcardOpCount = 0;
    int concreteOpCount = 0;

    for (TypedOperation operation : model.getOperations()) {
      if (operation.isGeneric()) {
        genericOpCount++;
      } else if (operation.hasWildcardTypes()) {
        wildcardOpCount++;
      } else {
        concreteOpCount++;
      }
    }
    assertEquals(20, genericOpCount);
    assertEquals(1, wildcardOpCount);
    assertEquals(model.getOperations().size() - genericOpCount - 1, concreteOpCount);
    assertEquals(22, model.getOperations().size());
  }

  /**
   * Tests the case where an enum inherits a method from a class that has an overloaded method with
   * an incompatible type.
   */
  @Test
  public void testEnumOverloads() {
    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate();
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add("randoop.reflection.supertypetest.InheritedEnum");
    Set<@ClassGetName String> coveredClassnames = new LinkedHashSet<>();
    ClassNameErrorHandler errorHandler = new ThrowClassNameError();
    List<String> literalsFileList = new ArrayList<>();
    OperationModel model = null;
    try {
      model =
          OperationModel.createModel(
              IS_PUBLIC,
              reflectionPredicate,
              classnames,
              coveredClassnames,
              errorHandler,
              literalsFileList);
    } catch (NoSuchMethodException e) {
      fail("did not find method: " + e.getMessage());
    } catch (SignatureParseException e) {
      fail("failed to parse operation: " + e.getMessage());
    } catch (RandoopClassNameError e) {
      fail("bad class name: " + e.getMessage());
    } catch (RandoopSpecificationError e) {
      fail("bad specification: " + e.getMessage());
    }
    assertNotNull(model);

    List<TypedOperation> alphaOps = new ArrayList<>();
    for (TypedOperation operation : model.getOperations()) {
      String simpleOpName = operation.getName().substring(operation.getName().lastIndexOf('.') + 1);
      if (simpleOpName.equals("alpha")) {
        alphaOps.add(operation);
      }
    }
    assertEquals(2, alphaOps.size());

    for (TypedOperation operation : alphaOps) {
      Object[] inputs = new Object[2];
      ExecutionOutcome outcome;
      Object value;
      if (operation.getOutputType().equals(JavaTypes.STRING_TYPE)) {
        inputs[0] = InheritedEnum.ONE;
        inputs[1] = 1;
        outcome = operation.execute(inputs);
        assertTrue(outcome instanceof NormalExecution);
        value = ((NormalExecution) outcome).getRuntimeValue();
        assertEquals("one", value);

        inputs[0] = InheritedEnum.TWO;
        inputs[1] = 1;
        outcome = operation.execute(inputs);
        assertTrue(outcome instanceof NormalExecution);
        value = ((NormalExecution) outcome).getRuntimeValue();
        assertEquals("two", value);

      } else if (operation.getOutputType().equals(JavaTypes.INT_TYPE)) {
        inputs[0] = InheritedEnum.ONE;
        inputs[1] = "one";
        outcome = operation.execute(inputs);
        assertTrue(outcome instanceof NormalExecution);
        value = ((NormalExecution) outcome).getRuntimeValue();
        assertEquals(1, (int) value);

        inputs[0] = InheritedEnum.TWO;
        inputs[1] = "two";
        outcome = operation.execute(inputs);
        assertTrue(outcome instanceof NormalExecution);
        value = ((NormalExecution) outcome).getRuntimeValue();
        assertEquals(2, (int) value);
      } else {
        fail("output type should be either String or int");
      }
    }
  }

  /** Returns true if member classes are harvested. */
  @Test
  public void memberTypeTest() {
    String classname = "randoop.reflection.ClassWithMemberTypes";
    OperationModel model = getOperationModel(classname);
    assertNotNull(model);

    List<ClassOrInterfaceType> expected = new ArrayList<>();
    expected.add(ClassOrInterfaceType.forClass(ClassWithMemberTypes.class));
    expected.add(ClassOrInterfaceType.forClass(ClassWithMemberTypes.InnerEnum.class));
    expected.add(ClassOrInterfaceType.forClass(ClassWithMemberTypes.StaticClass.class));
    expected.add(ClassOrInterfaceType.forClass(ClassWithMemberTypes.InnerClass.class));
    expected.add(ClassOrInterfaceType.forClass(ClassWithMemberTypes.MemberInterface.class));
    for (ClassOrInterfaceType t : expected) {
      assertTrue("expected type " + t + " should be harvested", model.getClassTypes().contains(t));
    }

    List<ClassOrInterfaceType> notExpected = new ArrayList<>();
    notExpected.add(
        ClassOrInterfaceType.forClass(ClassWithMemberTypes.PackagePrivateInnerClass.class));
    notExpected.add(
        ClassOrInterfaceType.forClass(ClassWithMemberTypes.PackagePrivateInnerEnum.class));
    notExpected.add(
        ClassOrInterfaceType.forClass(ClassWithMemberTypes.PackagePrivateMemberInterface.class));
    notExpected.add(
        ClassOrInterfaceType.forClass(ClassWithMemberTypes.PackagePrivateStaticClass.class));
    for (ClassOrInterfaceType t : notExpected) {
      assertFalse(
          "package private type " + t + " should not be harvested",
          model.getClassTypes().contains(t));
    }
  }

  @Test
  public void memberOfGenericTypeTest() {
    String classname = "randoop.reflection.GenericTreeWithInnerNode";
    OperationModel model = getOperationModel(classname);
    assertNotNull(model);

    List<TypedOperation> operations = model.getOperations();
    for (TypedOperation operation : operations) {
      if (!operation.isConstructorCall()
          && !operation.getOutputType().isVoid()
          && !operation.getName().equals("java.lang.Object.getClass")) {
        assertTrue(
            "is member class: " + operation.getOutputType(),
            ((ClassOrInterfaceType) operation.getOutputType()).isMemberClass());
        assertFalse(operation.getOutputType().isParameterized());
        assertTrue(operation.getOutputType().isGeneric());
      }
    }
    // fail("incomplete");
  }

  @Test
  public void orderModelTest() {
    Set<@ClassGetName String> classnames1 = new LinkedHashSet<>();
    classnames1.add("randoop.reflection.ClassWithMemberTypes");
    classnames1.add("randoop.reflection.GenericTreeWithInnerNode");
    classnames1.add("randoop.reflection.supertypetest.InheritedEnum");
    classnames1.add("randoop.reflection.accessibilitytest.PublicClass");
    OperationModel model1 = getOperationModel(classnames1);
    List<TypedOperation> operations1 = model1.getOperations();

    Set<@ClassGetName String> classnames2 = new LinkedHashSet<>();
    classnames2.add("randoop.reflection.accessibilitytest.PublicClass");
    classnames2.add("randoop.reflection.GenericTreeWithInnerNode");
    classnames2.add("randoop.reflection.supertypetest.InheritedEnum");
    classnames2.add("randoop.reflection.ClassWithMemberTypes");
    OperationModel model2 = getOperationModel(classnames2);
    List<TypedOperation> operations2 = model2.getOperations();

    assertEquals(operations2.size(), operations1.size());
    assertEquals(operations1, operations2);
  }

  @Test
  public void staticFinalFieldTest() {
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add("randoop.reflection.FieldInheritingClass");
    OperationModel model = getOperationModel(classnames);
    List<TypedOperation> operations = model.getOperations();

    Set<TypedClassOperation> constantOps = new HashSet<>();
    for (TypedOperation operation : operations) {
      if (!operation.isConstructorCall() && operation instanceof TypedClassOperation) {
        TypedClassOperation op = (TypedClassOperation) operation;
        String simpleOpName = op.getName().substring(op.getName().lastIndexOf('.') + 1);
        if (simpleOpName.equals("<get>(CONSTANT)")) {
          constantOps.add(op);
        }
      }
    }
    assertEquals(2, constantOps.size());
    for (TypedClassOperation operation : constantOps) {
      assertThat(
          "declaring type should be interface",
          operation.getDeclaringType().getSimpleName(),
          anyOf(is(equalTo("ConstantFieldParent")), is(equalTo("ConstantFieldChild"))));
      assertTrue(operation.isConstantField());
    }
  }

  /**
   * Demand-driven input creation ignores {@code --omit-methods}, so it should not create a type
   * that an operation under test returns. The constructor of {@code PublicMemberOuter} returns
   * {@code PublicMemberOuter<T>}, so the raw type {@code PublicMemberOuter}, which is the type of
   * the outer instance of {@code PublicMemberOuter.Inner}, is not a SUT-parameter-only type.
   */
  @Test
  public void rawTypeOfReturnedTypeIsNotParameterOnly() {
    Type rawOuter =
        GenericClassType.forClass(TypeInstantiatorTest.PublicMemberOuter.class).getRawtype();
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add("randoop.reflection.TypeInstantiatorTest$PublicMemberOuter$Inner");
    assertTrue(sutParameterOnlyTypes(classnames).contains(rawOuter));

    classnames.add("randoop.reflection.TypeInstantiatorTest$PublicMemberOuter");
    assertFalse(sutParameterOnlyTypes(classnames).contains(rawOuter));
  }

  /**
   * The raw type of an outer instance is a SUT-parameter-only type even if a method of the inner
   * class returns the outer instance. Randoop can call {@code OuterGeneric.Inner.getOuter()} only
   * after it has created an {@code OuterGeneric}.
   */
  @Test
  public void outerInstanceThatInnerClassReturnsIsParameterOnly() {
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add("compileerr.OuterGeneric$Inner");
    Type rawOuter = GenericClassType.forClass(OuterGeneric.class).getRawtype();
    assertTrue(sutParameterOnlyTypes(classnames).contains(rawOuter));
  }

  /**
   * The raw type of a formal parameter that is not an outer instance is a SUT-parameter-only type
   * even if an operation returns an instantiation of the raw type. Randoop can call {@code
   * RawParameter.toBox()} only after it has created a {@code Box}.
   */
  @Test
  public void rawTypeOfOrdinaryParameterIsParameterOnly() {
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add("randoop.reflection.OperationModelTest$RawParameter");
    Type rawBox = GenericClassType.forClass(Box.class).getRawtype();
    assertTrue(sutParameterOnlyTypes(classnames).contains(rawBox));

    classnames.add("randoop.reflection.OperationModelTest$Box");
    assertTrue(sutParameterOnlyTypes(classnames).contains(rawBox));
  }

  /**
   * A generic class.
   *
   * @param <T> the type parameter
   */
  public static class Box<T> {
    /** Creates a Box. */
    public Box() {}
  }

  /** A class whose constructor has a formal parameter with a raw type. */
  public static class RawParameter {
    /**
     * Creates a RawParameter.
     *
     * @param box a box
     */
    @SuppressWarnings("rawtypes") // the test is about a raw type
    public RawParameter(Box box) {}

    /**
     * Returns a new box.
     *
     * @return a new box
     */
    public Box<String> toBox() {
      return new Box<>();
    }
  }

  /**
   * Returns the SUT-parameter-only types of the operation model for the given classes.
   *
   * @param classnames the names of the classes under test
   * @return the SUT-parameter-only types
   */
  private Set<Type> sutParameterOnlyTypes(Set<@ClassGetName String> classnames) {
    boolean savedCallNonSutMethods = GenInputsAbstract.call_non_sut_methods;
    GenInputsAbstract.call_non_sut_methods = true;
    try {
      return getOperationModel(classnames).getSutParameterOnlyTypes();
    } finally {
      GenInputsAbstract.call_non_sut_methods = savedCallNonSutMethods;
    }
  }

  /** Tests that the error message for a malformed signature gives the file name and line number. */
  @Test
  public void readOperationsMalformedSignature() {
    String contents = "java.lang.String.length()\njava.lang.String.foo-impl()\n";
    InputStream is = new ByteArrayInputStream(contents.getBytes(UTF_8));
    RandoopUsageError e =
        assertThrows(
            RandoopUsageError.class, () -> OperationModel.readOperations(is, "methods.txt"));
    assertTrue(e.getMessage(), e.getMessage().startsWith("methods.txt:2: "));
  }

  private OperationModel getOperationModel(@ClassGetName String classname) {
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add(classname);
    return getOperationModel(classnames);
  }

  private OperationModel getOperationModel(Set<@ClassGetName String> classnames) {
    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate();
    Set<@ClassGetName String> coveredClassnames = new LinkedHashSet<>();
    ClassNameErrorHandler errorHandler = new WarnOnBadClassName();
    List<String> literalsFileList = new ArrayList<>();
    OperationModel model = null;
    try {
      model =
          OperationModel.createModel(
              IS_PUBLIC,
              reflectionPredicate,
              classnames,
              coveredClassnames,
              errorHandler,
              literalsFileList);
    } catch (SignatureParseException e) {
      fail("failed to parse operation: " + e.getMessage());
    } catch (NoSuchMethodException e) {
      fail("did not find method: " + e.getMessage());
    } catch (RandoopClassNameError e) {
      fail("bad class name: " + e.getMessage());
    } catch (RandoopSpecificationError e) {
      fail("bad specification: " + e.getMessage());
    }
    return model;
  }
}
