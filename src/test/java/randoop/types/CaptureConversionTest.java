package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.BeforeClass;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.TypedOperation;
import randoop.types.test.CaptureTestClass;
import randoop.types.test.Container;
import randoop.types.test.Gibberish;
import randoop.types.test.Nonsense;

/** Tests capture conversion over the input types in the operations of {@link CaptureTestClass}. */
public class CaptureConversionTest {

  private static GenericClassType sourceType;
  private static GenericClassType containerType;
  private static List<TypedOperation> listOperations;
  private static List<TypedOperation> containerOperations;

  @BeforeClass
  public static void setup() {
    Class<?> c = CaptureTestClass.class;
    sourceType = GenericClassType.forClass(c);
    containerType = GenericClassType.forClass(Container.class);
    listOperations = new ArrayList<>();
    containerOperations = new ArrayList<>();
    try {
      listOperations.add(TypedOperation.forMethod(c.getMethod("a", List.class)));
      listOperations.add(TypedOperation.forMethod(c.getMethod("b", List.class)));
      listOperations.add(TypedOperation.forMethod(c.getMethod("c", List.class)));
      listOperations.add(TypedOperation.forMethod(c.getMethod("d", List.class)));
      containerOperations.add(TypedOperation.forMethod(c.getMethod("a", Container.class)));
      containerOperations.add(TypedOperation.forMethod(c.getMethod("b", Container.class)));
      containerOperations.add(TypedOperation.forMethod(c.getMethod("c", Container.class)));
    } catch (NoSuchMethodException e) {
      fail("didn't find method: " + e.getMessage());
    } catch (RandoopSpecificationError e) {
      fail("bad specification: " + e.getMessage());
    }
  }

  /**
   * List tests check capture conversion where the type parameter of the generic type is bound by
   * Object. In this case, the GLB is trivial.
   */
  @Test
  public void captureStringTest() {
    checkCapture(JDKTypes.LIST_TYPE, JavaTypes.STRING_TYPE, listOperations);
  }

  /** Tests capture when wildcard bound is not a class type. */
  @Test
  public void captureArrayTest() {
    checkCapture(
        JDKTypes.LIST_TYPE,
        ArrayType.ofComponentType(ReferenceType.forClass(Integer.class)),
        listOperations);
  }

  /**
   * A class with a field whose type is a parameterized type with a {@code ? super T} type argument.
   *
   * @param <T> a type parameter with a self-referential bound
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class SuperSelfComparable<T extends Comparable<T>> {
    /**
     * A parameterized type with a wildcard type argument, whose lower bound is a type parameter
     * with a self-referential bound.
     */
    Comparable<? super T> superT;
  }

  /** Tests capture when the wildcard bound is a type variable with a self-referential bound. */
  @Test
  public void captureSelfComparableBoundTest() throws NoSuchFieldException {
    InstantiatedType type =
        (InstantiatedType)
            Type.forType(SuperSelfComparable.class.getDeclaredField("superT").getGenericType());
    WildcardArgument wildcard = (WildcardArgument) type.getTypeArguments().get(0);
    CaptureTypeVariable capture = getCaptureVariable(type.applyCaptureConversion());
    assertEquals(wildcard.getTypeBound(), capture.getLowerTypeBound());
    assertTrue(capture.getUpperTypeBound().isObject());
  }

  /**
   * A class with a field whose type is a parameterized type with a {@code ? super T} type argument,
   * where the bounds of T and U refer to each other.
   *
   * @param <T> a type parameter whose bound refers to U
   * @param <U> a type parameter whose bound refers to T
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class SuperMutuallyComparable<T extends Comparable<U>, U extends Comparable<T>> {
    /**
     * A parameterized type with a wildcard type argument, whose lower bound is a type parameter
     * with a mutually recursive bound.
     */
    Comparable<? super T> superT;
  }

  /** Tests capture when the wildcard bound is a type variable with a mutually recursive bound. */
  @Test
  public void captureMutuallyComparableBoundTest() throws NoSuchFieldException {
    InstantiatedType type =
        (InstantiatedType)
            Type.forType(SuperMutuallyComparable.class.getDeclaredField("superT").getGenericType());
    WildcardArgument wildcard = (WildcardArgument) type.getTypeArguments().get(0);
    CaptureTypeVariable capture = getCaptureVariable(type.applyCaptureConversion());
    assertEquals(wildcard.getTypeBound(), capture.getLowerTypeBound());
    assertTrue(capture.getUpperTypeBound().isObject());
  }

  /**
   * A class with a field whose type has a wildcard type argument, whose bound contains a wildcard
   * whose bound is a type parameter.
   *
   * @param <T> a type parameter whose bound contains a wildcard
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class ExtendsSuperWildcardComparable<T extends Comparable<? super T>> {
    /** A parameterized type whose wildcard type argument has a bound that contains a wildcard. */
    List<? extends Comparable<? super T>> extendsSuperT;
  }

  /**
   * Tests capture when the wildcard bound is a parameterized type with a wildcard argument. Capture
   * conversion leaves the wildcard bound unchanged.
   */
  @Test
  public void captureNestedWildcardBoundTest() throws NoSuchFieldException {
    InstantiatedType type =
        (InstantiatedType)
            Type.forType(
                ExtendsSuperWildcardComparable.class
                    .getDeclaredField("extendsSuperT")
                    .getGenericType());
    WildcardArgument wildcard = (WildcardArgument) type.getTypeArguments().get(0);
    CaptureTypeVariable capture = getCaptureVariable(type.applyCaptureConversion());
    assertTrue(isGlbWithObject(capture.getUpperTypeBound(), wildcard.getTypeBound()));
  }

  /**
   * Returns true if {@code bound} is equivalent to {@code glb(Object, other)}: that is, if it is
   * {@code other} or the intersection of {@code Object} and {@code other}.
   *
   * @param bound a bound to test
   * @param other the bound that {@code bound} should be equivalent to
   * @return true if {@code bound} is {@code other}, possibly intersected with {@code Object}
   */
  private static boolean isGlbWithObject(ParameterBound bound, ParameterBound other) {
    ParameterBound objectBound = ParameterBound.forType(JavaTypes.OBJECT_TYPE);
    return bound.equals(other)
        || bound.equals(new IntersectionTypeBound(Arrays.asList(objectBound, other)))
        || bound.equals(new IntersectionTypeBound(Arrays.asList(other, objectBound)));
  }

  /**
   * Returns the capture variable that is the sole type argument of the given type.
   *
   * @param type a parameterized type with one type argument, which is a capture variable
   * @return the type argument of {@code type}
   */
  private static CaptureTypeVariable getCaptureVariable(InstantiatedType type) {
    TypeArgument argument = type.getTypeArguments().get(0);
    ReferenceType referenceType = ((ReferenceArgument) argument).getReferenceType();
    assertTrue(referenceType.isCaptureVariable());
    return (CaptureTypeVariable) referenceType;
  }

  /** A class with fields whose types have wildcards nested in their type arguments. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class NestedWildcards {
    /** A parameterized type whose type argument contains a wildcard but is not one. */
    List<List<?>> listOfListOfWildcard;

    /** A parameterized type with one wildcard type argument and one that contains a wildcard. */
    Map<?, List<?>> mapToListOfWildcard;
  }

  /**
   * Returns the type of the given field of {@link NestedWildcards}.
   *
   * @param name the name of the field
   * @return the type of the field
   */
  private static InstantiatedType nestedWildcardsFieldType(String name) {
    try {
      return (InstantiatedType)
          Type.forType(NestedWildcards.class.getDeclaredField(name).getGenericType());
    } catch (NoSuchFieldException e) {
      throw new Error(e);
    }
  }

  /** Tests that capture conversion leaves unchanged a type argument that is not a wildcard. */
  @Test
  public void captureNestedWildcardArgumentTest() {
    InstantiatedType type = nestedWildcardsFieldType("listOfListOfWildcard");
    assertEquals(type, type.applyCaptureConversion());
    assertFalse(type.isSubtypeOfOrEqualTo(JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE)));
  }

  /**
   * Tests that capture conversion replaces a wildcard type argument but leaves unchanged a type
   * argument that contains a wildcard.
   */
  @Test
  public void captureWildcardAndNestedWildcardArgumentsTest() {
    InstantiatedType type = nestedWildcardsFieldType("mapToListOfWildcard");
    InstantiatedType captured = type.applyCaptureConversion();
    List<TypeArgument> capturedArguments = captured.getTypeArguments();
    assertTrue(
        ((ReferenceArgument) capturedArguments.get(0)).getReferenceType().isCaptureVariable());
    assertEquals(type.getTypeArguments().get(1), capturedArguments.get(1));
  }

  /** Container tests involve a generic class with a type parameter T bound by Comparable<T>. */
  @Test
  public void captureStringContainerTest() {
    checkCapture(containerType, JavaTypes.STRING_TYPE, containerOperations);
  }

  /**
   * This test makes the wildcard bound be the class Nonsense, which does not implement
   * Comparable<Nonsense> but ends up with Container<Gibberish> where Gibberish extends Nonsense and
   * implements Comparable<Gibberish>.
   */
  @Test
  public void captureNonsenseContainerTest() {
    ClassOrInterfaceType nonsenseType = ClassOrInterfaceType.forClass(Nonsense.class);
    ClassOrInterfaceType gibberishType = ClassOrInterfaceType.forClass(Gibberish.class);
    checkCapture(containerType, nonsenseType, gibberishType, containerOperations);
  }

  @Test
  public void captureArrayContainerTest() {
    try {
      checkCapture(
          containerType,
          ArrayType.ofComponentType(ReferenceType.forClass(Integer.class)),
          containerOperations);
      fail("instantiate should throw exception");
    } catch (IllegalArgumentException e) {
      assertTrue(
          "instantiate exception mismatch: " + e.getMessage(),
          e.getMessage().contains("type argument java.lang.Integer[] does not match"));
    }
  }

  /** A field whose type has a wildcard only within a type argument. */
  public List<List<?>> nestedWildcardField;

  /** Tests that capture conversion does not convert a wildcard nested within a type argument. */
  @Test
  public void nestedWildcardTest() throws NoSuchFieldException {
    InstantiatedType nestedWildcardType =
        (InstantiatedType)
            Type.forType(
                CaptureConversionTest.class.getField("nestedWildcardField").getGenericType());
    InstantiatedType capturedType = nestedWildcardType.applyCaptureConversion();
    assertEquals(nestedWildcardType, capturedType);

    // List<List<String>> is not a subtype of List<List<?>>.
    InstantiatedType stringListListType =
        JDKTypes.LIST_TYPE.instantiate(JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE));
    assertFalse(stringListListType.isSubtypeOfOrEqualTo(capturedType));
  }

  /** A field whose type has a wildcard within the bound of a wildcard type argument. */
  public List<? extends List<?>> wildcardInBoundField;

  /** Tests that capture conversion does not convert a wildcard within the bound of a wildcard. */
  @Test
  public void wildcardInBoundTest() throws NoSuchFieldException {
    InstantiatedType wildcardInBoundType =
        (InstantiatedType)
            Type.forType(
                CaptureConversionTest.class.getField("wildcardInBoundField").getGenericType());
    WildcardArgument wildcard = (WildcardArgument) wildcardInBoundType.getTypeArguments().get(0);
    CaptureTypeVariable capture = getCaptureVariable(wildcardInBoundType.applyCaptureConversion());
    // The upper bound is List<?>, not List<CaptureN>.
    assertTrue(isGlbWithObject(capture.getUpperTypeBound(), wildcard.getTypeBound()));
  }

  /** A field whose type has a wildcard within the lower bound of a wildcard type argument. */
  public List<? super List<?>> wildcardInLowerBoundField;

  /**
   * Tests that capture conversion does not convert a wildcard within the lower bound of a wildcard.
   */
  @Test
  public void wildcardInLowerBoundTest() throws NoSuchFieldException {
    InstantiatedType wildcardInLowerBoundType =
        (InstantiatedType)
            Type.forType(
                CaptureConversionTest.class.getField("wildcardInLowerBoundField").getGenericType());
    WildcardArgument wildcard =
        (WildcardArgument) wildcardInLowerBoundType.getTypeArguments().get(0);
    CaptureTypeVariable capture =
        getCaptureVariable(wildcardInLowerBoundType.applyCaptureConversion());
    // The lower bound is List<?>, not List<CaptureN>.
    assertEquals(wildcard.getTypeBound(), capture.getLowerTypeBound());
  }

  /** A field whose type has a wildcard type argument. */
  public ArrayList<?> wildcardField;

  /**
   * Tests that a parameterized type is not a subtype of a same-class type whose type argument is a
   * capture variable.
   */
  @Test
  public void captureVariableSubtypeTest() throws NoSuchFieldException {
    InstantiatedType capturedType =
        ((InstantiatedType)
                Type.forType(
                    CaptureConversionTest.class.getField("wildcardField").getGenericType()))
            .applyCaptureConversion();
    InstantiatedType stringArrayListType =
        JDKTypes.ARRAY_LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    assertFalse(stringArrayListType.isSubtypeOfOrEqualTo(capturedType));
    assertTrue(stringArrayListType.isSubtypeOfOrEqualTo(stringArrayListType));
  }

  /**
   * A generic class with a generic member class.
   *
   * @param <T> the type parameter of the outer class
   */
  public static class Outer<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter of the member class
     */
    public class Inner<U> {}

    /** A non-generic member class. */
    public class Plain {}
  }

  /**
   * A field whose type is a member class of a generic class. {@link #wildcardInEnclosingTypeTest}
   * replaces the enclosing type by one that has a wildcard type argument.
   */
  public Outer<String>.Inner<String> memberField;

  /** A field whose type has a wildcard type argument. */
  public Outer<?> wildcardOuterField;

  /** Tests that capture conversion converts a wildcard in the enclosing type. */
  @Test
  public void wildcardInEnclosingTypeTest() throws NoSuchFieldException {
    InstantiatedType memberType =
        (InstantiatedType)
            Type.forType(CaptureConversionTest.class.getField("memberField").getGenericType());
    // Replace the enclosing type, Outer<String>, by one that has a wildcard type argument.
    memberType.enclosingType =
        (ClassOrInterfaceType)
            Type.forType(
                CaptureConversionTest.class.getField("wildcardOuterField").getGenericType());
    assertTrue(memberType.hasWildcardArgument());

    InstantiatedType capturedType = memberType.applyCaptureConversion();
    assertFalse(capturedType.hasWildcardArgument());
    assertTrue(((InstantiatedType) capturedType.enclosingType).hasCaptureVariable());
    // The capture variable is only in the enclosing type, not in a type argument of the member.
    assertFalse(memberType.hasCaptureVariable());
    assertTrue(capturedType.hasCaptureVariable());
  }

  /**
   * Tests that capture conversion of a non-generic member class whose enclosing type has a wildcard
   * does not side-effect the member type, which substitution can return unchanged.
   */
  @Test
  public void wildcardInEnclosingTypeOfNonGenericMemberTest() throws NoSuchFieldException {
    ClassOrInterfaceType wildcardOuter =
        (ClassOrInterfaceType)
            Type.forType(
                CaptureConversionTest.class.getField("wildcardOuterField").getGenericType());
    NonParameterizedType memberType = new NonParameterizedType(Outer.Plain.class);
    memberType.setEnclosingType(wildcardOuter);

    NonParameterizedType substituted = memberType.substitute(Substitution.EMPTY);
    NonParameterizedType capturedType = substituted.applyCaptureConversion();

    assertNotSame(memberType, capturedType);
    assertSame(wildcardOuter, memberType.enclosingType);
    assertTrue(((InstantiatedType) capturedType.enclosingType).hasCaptureVariable());
    assertFalse(((InstantiatedType) memberType.enclosingType).hasCaptureVariable());
    assertTrue(capturedType.hasCaptureVariable());
    assertFalse(memberType.hasCaptureVariable());
  }

  /** A field whose type has a wildcard type argument with an upper bound. */
  public List<? extends Number> numberListField;

  /** A field whose type has two wildcard type arguments. */
  public Map<?, ?> wildcardMapField;

  /**
   * Tests that capture conversion does not convert a capture variable that is already a type
   * argument, as in {@code Map<?, CAP>}. Converting it again would change the bound of the capture
   * variable, which other types share.
   */
  @Test
  public void existingCaptureVariableArgumentTest() throws NoSuchFieldException {
    InstantiatedType numberList =
        (InstantiatedType)
            Type.forType(CaptureConversionTest.class.getField("numberListField").getGenericType());
    CaptureTypeVariable capture = getCaptureVariable(numberList.applyCaptureConversion());
    ParameterBound captureUpperBound = capture.getUpperTypeBound();

    InstantiatedType wildcardMap =
        (InstantiatedType)
            Type.forType(CaptureConversionTest.class.getField("wildcardMapField").getGenericType());
    InstantiatedType mapType =
        new InstantiatedType(
            wildcardMap.getGenericClassType(),
            Arrays.asList(wildcardMap.getTypeArguments().get(0), TypeArgument.forType(capture)));

    InstantiatedType capturedType = mapType.applyCaptureConversion();
    assertSame(
        capture, ((ReferenceArgument) capturedType.getTypeArguments().get(1)).getReferenceType());
    assertSame(captureUpperBound, capture.getUpperTypeBound());
  }

  /**
   * A generic class with a generic member class whose type parameter is bounded by that of the
   * enclosing class.
   *
   * @param <T> the type parameter of the outer class
   */
  public static class BoundedOuter<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter of the member class
     */
    public class Inner<U extends T> {}
  }

  /** A field whose type has a wildcard only in its enclosing type. */
  public Outer<?>.Inner<String> wildcardOnlyInEnclosingTypeField;

  /** A field whose type has wildcards in its enclosing type and its own type arguments. */
  public BoundedOuter<? extends Number>.Inner<?> wildcardsInBothField;

  /**
   * Tests capture conversion of a member class whose generic class includes the type parameters of
   * the enclosing class, when the enclosing type has a wildcard.
   */
  @Test
  public void wildcardOnlyInEnclosingTypeTest() throws NoSuchFieldException {
    InstantiatedType memberType =
        (InstantiatedType)
            Type.forType(
                CaptureConversionTest.class
                    .getField("wildcardOnlyInEnclosingTypeField")
                    .getGenericType());
    InstantiatedType capturedType = memberType.applyCaptureConversion();
    assertFalse(capturedType.hasWildcardArgument());
    assertEquals(memberType.getTypeArguments(), capturedType.getTypeArguments());

    // Ordinary capture conversion still works.
    InstantiatedType wildcardOuter =
        (InstantiatedType)
            Type.forType(
                CaptureConversionTest.class.getField("wildcardOuterField").getGenericType());
    assertTrue(wildcardOuter.applyCaptureConversion().hasCaptureVariable());
  }

  /**
   * A generic class with a generic member class, used by no other test, so that its types are first
   * created by {@link ParameterizedType#forType(java.lang.reflect.Type)} rather than by {@link
   * ClassOrInterfaceType#forClass(Class)}.
   *
   * @param <T> the type parameter of the outer class
   */
  public static class UnprimedOuter<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter of the member class
     */
    public class Inner<U> {}
  }

  /** A field whose type is a generic member class with a wildcard in its enclosing type. */
  public UnprimedOuter<?>.Inner<String> unprimedMemberField;

  /**
   * Tests that the generic class of a member class has the type parameters of the enclosing class
   * when it is first created by {@link ParameterizedType#forType(java.lang.reflect.Type)}, as when
   * it is first created by {@link ClassOrInterfaceType#forClass(Class)}.
   */
  @Test
  public void memberGenericClassTypeParametersIndependentOfCreationOrder()
      throws NoSuchFieldException {
    InstantiatedType memberType =
        (InstantiatedType)
            ParameterizedType.forType(
                CaptureConversionTest.class.getField("unprimedMemberField").getGenericType());
    List<TypeVariable> parameters = memberType.getGenericClassType().getTypeParameters();
    assertEquals(
        Arrays.asList(
            TypeVariable.forType(UnprimedOuter.class.getTypeParameters()[0]),
            TypeVariable.forType(UnprimedOuter.Inner.class.getTypeParameters()[0])),
        parameters);
    assertEquals(
        parameters,
        ((GenericClassType) ClassOrInterfaceType.forClass(UnprimedOuter.Inner.class))
            .getTypeParameters());

    InstantiatedType capturedType = memberType.applyCaptureConversion();
    assertFalse(capturedType.hasWildcardArgument());
    assertEquals(memberType.getTypeArguments(), capturedType.getTypeArguments());
  }

  /**
   * Tests that the bound of a capture variable of a member class mentions the capture variable of
   * the enclosing type, when the bound of the type parameter mentions a type parameter of the
   * enclosing class.
   */
  @Test
  public void wildcardsInEnclosingAndMemberTypeTest() throws NoSuchFieldException {
    InstantiatedType memberType =
        (InstantiatedType)
            Type.forType(
                CaptureConversionTest.class.getField("wildcardsInBothField").getGenericType());
    InstantiatedType capturedType = memberType.applyCaptureConversion();
    assertFalse(capturedType.hasWildcardArgument());
    InstantiatedType capturedEnclosingType = (InstantiatedType) capturedType.enclosingType;
    TypeVariable enclosingCapture =
        (TypeVariable)
            ((ReferenceArgument) capturedEnclosingType.getTypeArguments().get(0))
                .getReferenceType();
    TypeVariable memberCapture =
        (TypeVariable)
            ((ReferenceArgument) capturedType.getTypeArguments().get(0)).getReferenceType();
    // The bound of U is T, which is the capture variable of the enclosing type.
    assertSame(
        enclosingCapture, ((ReferenceBound) memberCapture.getUpperTypeBound()).getBoundType());
  }

  /**
   * A generic class with generic member classes, used only by {@link
   * #wildcardOwnerAfterForClassTest}, so that the test controls when {@link
   * ClassOrInterfaceType#forClass} first creates the types of its member classes.
   *
   * @param <T> the type parameter of the outer class
   */
  public static class WildcardOwner<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter of the member class
     */
    public class Inner<U> {}

    /**
     * A generic member class whose type parameter is bounded by that of the outer class.
     *
     * @param <U> the type parameter of the member class
     */
    public class Bounded<U extends T> {}
  }

  /** A field whose type has a wildcard only in the enclosing type. */
  public WildcardOwner<?>.Inner<String> wildcardOwnerField;

  /** A field whose type has wildcards in the enclosing type and the member type. */
  public WildcardOwner<? extends Number>.Bounded<?> wildcardOwnerBoundedField;

  /**
   * Tests capture conversion of a member class whose enclosing type has a wildcard, after {@link
   * ClassOrInterfaceType#forClass} has given the cached generic class of the member class an
   * enclosing type, so that its type parameters include those of the enclosing class.
   */
  @Test
  public void wildcardOwnerAfterForClassTest() throws NoSuchFieldException {
    // Prime the cache.
    ClassOrInterfaceType.forClass(WildcardOwner.Inner.class);
    ClassOrInterfaceType.forClass(WildcardOwner.Bounded.class);

    InstantiatedType innerType =
        (InstantiatedType)
            Type.forType(
                CaptureConversionTest.class.getField("wildcardOwnerField").getGenericType());
    assertTrue(innerType.hasWildcardArgument());
    InstantiatedType capturedInner = innerType.applyCaptureConversion();
    assertFalse(capturedInner.hasWildcardArgument());
    assertEquals(innerType.getTypeArguments(), capturedInner.getTypeArguments());
    assertTrue(((InstantiatedType) capturedInner.enclosingType).hasCaptureVariable());

    InstantiatedType boundedType =
        (InstantiatedType)
            Type.forType(
                CaptureConversionTest.class.getField("wildcardOwnerBoundedField").getGenericType());
    InstantiatedType capturedBounded = boundedType.applyCaptureConversion();
    assertFalse(capturedBounded.hasWildcardArgument());
    // The upper bound of the captured type argument is the upper bound of U, T, with T replaced by
    // the captured type argument of the enclosing type.
    ReferenceType capturedOwnerArgument =
        ((InstantiatedType) capturedBounded.enclosingType).getReferenceArguments().get(0);
    ReferenceType capturedArgument = capturedBounded.getReferenceArguments().get(0);
    assertTrue(capturedOwnerArgument.isCaptureVariable());
    assertTrue(capturedArgument.isCaptureVariable());
    assertTrue(
        ((CaptureTypeVariable) capturedArgument)
            .getUpperTypeBound()
            .getTypeParameters()
            .contains(capturedOwnerArgument));
  }

  /**
   * A generic class with a member class whose type parameter's bound uses the type parameter of
   * this class.
   *
   * @param <T> the type parameter of the outer class
   */
  public static class DependentOuter<T> {
    /**
     * A generic member class whose type parameter's bound is the type parameter of the enclosing
     * class.
     *
     * @param <U> the type parameter of the member class
     */
    public class Inner<U extends T> {}
  }

  /** A field whose type has wildcard type arguments in both the member and the enclosing type. */
  public DependentOuter<?>.Inner<?> dependentWildcardField;

  /**
   * Tests that, in capture conversion, the bound of a member class's capture variable that uses a
   * type parameter of the enclosing class refers to the enclosing type's capture variable.
   */
  @Test
  public void dependentBoundUsesEnclosingCaptureTest() throws NoSuchFieldException {
    InstantiatedType memberType =
        (InstantiatedType)
            Type.forType(
                CaptureConversionTest.class.getField("dependentWildcardField").getGenericType());
    assertTrue(((InstantiatedType) memberType.enclosingType).hasWildcardArgument());

    InstantiatedType capturedType = memberType.applyCaptureConversion();
    CaptureTypeVariable outerCapture =
        getCaptureVariable((InstantiatedType) capturedType.enclosingType);
    CaptureTypeVariable innerCapture = getCaptureVariable(capturedType);
    assertTrue(
        innerCapture.getUpperTypeBound().toString(),
        innerCapture.getUpperTypeBound().getTypeParameters().contains(outerCapture));
  }

  /**
   * Checks the capture conversion by calling {@link #checkCapture(GenericClassType, ReferenceType,
   * ReferenceType, List)} where the bound type is substituted into the final type. The wildcard
   * types are carried as input types to the generic operation.
   *
   * @param genericClassType the generic class being instantiated
   * @param paramType the wildcard bound
   * @param genericOperations the set of operations with the wildcard types
   */
  private void checkCapture(
      GenericClassType genericClassType,
      ReferenceType paramType,
      List<TypedOperation> genericOperations) {
    checkCapture(genericClassType, paramType, paramType, genericOperations);
  }

  /**
   * Checks the capture conversion over a set of types with wildcard (given as the input types to
   * operations). Checks that the conversion followed by the substitution for the capture variable
   * result in the class type instantiated by the actual argument type.
   *
   * @param genericClassType the generic class being instantiated
   * @param paramType the wildcard bound
   * @param actualArgType the actual argument type
   * @param genericOperations the set of operations with the wildcard types
   */
  private void checkCapture(
      GenericClassType genericClassType,
      ReferenceType paramType,
      ReferenceType actualArgType,
      List<TypedOperation> genericOperations) {
    InstantiatedType finalType = genericClassType.instantiate(actualArgType);
    InstantiatedType instantiatedType = sourceType.instantiate(paramType);
    Substitution substitution = instantiatedType.getTypeSubstitution();
    for (TypedOperation op : genericOperations) {
      InstantiatedType argumentType = getArgumentType(op).substitute(substitution);
      InstantiatedType convertedArgumentType = argumentType.applyCaptureConversion();
      List<TypeVariable> arguments = convertedArgumentType.getTypeParameters();
      if (!arguments.isEmpty()) {
        Substitution wcSubst = new Substitution(arguments, actualArgType);
        convertedArgumentType = convertedArgumentType.substitute(wcSubst);
      }
      if (op.hasWildcardTypes()) {
        assertEquals(
            "should be instantiated type for method " + op.getName() + " argument.",
            finalType,
            convertedArgumentType);
      } else {
        assertEquals(
            "should not be converted " + op.getName(), argumentType, convertedArgumentType);
      }
    }
  }

  private InstantiatedType getArgumentType(TypedOperation op) {
    TypeTuple inputTypes = op.getInputTypes();
    assertEquals(inputTypes.size(), 2);
    return (InstantiatedType) inputTypes.get(1);
  }

  /**
   * A class whose second type parameter is bounded by the first.
   *
   * @param <B> a type parameter with a self-referential bound
   * @param <A> a type parameter bounded by {@code B}
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class DependentBound<B extends Comparable<B>, A extends B> {
    /** A field whose type has a bounded wildcard for B and an unbounded one for A. */
    DependentBound<? extends Number, ?> field;
  }

  @Test
  public void testCaptureOfDependentBoundKeepsWildcardBound() throws NoSuchFieldException {
    InstantiatedType captured =
        ((InstantiatedType)
                ClassOrInterfaceType.forType(
                    DependentBound.class.getDeclaredField("field").getGenericType()))
            .applyCaptureConversion();
    TypeVariable captureB =
        (TypeVariable) ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    TypeVariable captureA =
        (TypeVariable) ((ReferenceArgument) captured.getTypeArguments().get(1)).getReferenceType();
    // The upper bound of the capture of A is the capture of B itself, not a copy of it that lost
    // the bound Number.  A copy with the same capture ID would be equal to it, so compare identity.
    assertSame(captureB, ReferenceBound.asReferenceType(captureA.getUpperTypeBound()));
    // The capture of B is bounded by Number, so String can instantiate neither capture.
    assertFalse(captureB.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
    assertFalse(captureA.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  /** A field of type {@code List<? super String>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  private static List<? super String> superStringList;

  /**
   * Tests that a type with a wildcard argument does not instantiate its own capture conversion. A
   * capture variable stands for an unknown type, and the wildcard type {@code List<? super String>}
   * is not a {@code List} of that unknown type.
   */
  @Test
  public void testWildcardTypeIsNotInstantiationOfCapture() throws NoSuchFieldException {
    InstantiatedType superStringListType =
        (InstantiatedType)
            Type.forType(
                CaptureConversionTest.class.getDeclaredField("superStringList").getGenericType());
    InstantiatedType captured = superStringListType.applyCaptureConversion();
    assertTrue(captured.hasCaptureVariable());
    assertFalse(superStringListType.isInstantiationOf(captured));
    assertNull(superStringListType.getInstantiatingSubstitution(captured));
  }
}
