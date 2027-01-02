package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import org.junit.Test;

public class InstantiatedTypeTest {

  /**
   * A generic class with a generic member class.
   *
   * @param <T> the type parameter
   */
  static class Outer<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}

    /** A field whose type has the owner type {@code Outer<T>}, the generic form of Outer. */
    @SuppressWarnings("unused")
    Inner<String> innerOfString;

    /**
     * Another generic member class, unrelated to {@link Inner}.
     *
     * @param <V> the type parameter
     */
    class Other<V> {}

    /**
     * A generic member class whose superclass has an array of the enclosing class's type parameter
     * as its type argument.
     *
     * @param <U> the type parameter
     */
    class ArrayParentInner<U> extends ArrayParent<T[]> {}

    /**
     * A generic member class whose type parameter is bounded by the enclosing class's.
     *
     * @param <U> the type parameter
     */
    class BoundedInner<U extends T> {}

    /** A non-generic member class. */
    class A {}

    /** A non-generic member class, unrelated to {@link A}. */
    class B {}

    /** A non-generic member class that has a generic member class. */
    class Middle {
      /**
       * A generic member class of a non-generic member class.
       *
       * @param <W> the type parameter
       */
      class Deep<W> {}
    }

    /**
     * A generic member class that has a non-generic member class.
     *
     * @param <M> the type parameter
     */
    class GenericMiddle<M> {
      /** A non-generic member class of a generic member class. */
      class Leaf {}
    }

    /**
     * A generic member class whose superclass is a non-generic member class.
     *
     * @param <C> the type parameter
     */
    class ChildOfA<C> extends A {}

    /**
     * A generic member class whose superclass is a raw generic member class.
     *
     * @param <R> the type parameter
     */
    @SuppressWarnings("rawtypes") // tests a raw superclass
    class RawInnerChild<R> extends Inner {}

    /** A field whose type is {@code Outer<T>.Inner<Integer>}. */
    @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
    private Inner<Integer> innerOfInteger;
  }

  /**
   * A generic class that is the superclass of {@link Outer.ArrayParentInner}.
   *
   * @param <P> the type parameter
   */
  static class ArrayParent<P> {}

  /** A field whose type is a member type, with an owner that has a wildcard. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private Outer<?>.ArrayParentInner<String> wildcardOwnerArrayParentInner;

  /** A field of type {@code ArrayParent<? extends Object[]>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private ArrayParent<? extends Object[]> objectArrayArrayParent;

  /**
   * The superclass of {@code Outer<?>.ArrayParentInner<String>} can be computed, although the
   * wildcard cannot be substituted for {@code T} in {@code ArrayParent<T[]>}: it is the upward
   * projection {@code ArrayParent<? extends Object[]>}. The superclass of {@code
   * Outer<String>.ArrayParentInner<Integer>} is {@code ArrayParent<String[]>}.
   */
  @Test
  public void superclassOfWildcardOwnerWithArrayTest() throws NoSuchFieldException {
    ClassOrInterfaceType wildcardOwner = ownFieldType("wildcardOwnerArrayParentInner");
    ClassOrInterfaceType wildcardSuperclass = wildcardOwner.getSuperclass();
    assertEquals(ownFieldType("objectArrayArrayParent"), wildcardSuperclass);
    assertTrue(wildcardOwner.isSubtypeOfOrEqualTo(wildcardSuperclass));

    GenericClassType inner =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.ArrayParentInner.class);
    InstantiatedType concrete =
        inner.instantiate(JavaTypes.STRING_TYPE, ReferenceType.forClass(Integer.class));
    GenericClassType arrayParent =
        (GenericClassType) ClassOrInterfaceType.forClass(ArrayParent.class);
    assertEquals(
        arrayParent.instantiate(ArrayType.ofComponentType(JavaTypes.STRING_TYPE)),
        concrete.getSuperclass());
  }

  /** A field whose type is a member type with a wildcard whose bound comes from the owner. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private Outer<Number>.BoundedInner<?> numberOwnerBoundedInner;

  /**
   * Capture conversion of {@code Outer<Number>.BoundedInner<?>}, where {@code BoundedInner<U
   * extends T>}, gives the capture variable the upper bound {@code Number}.
   */
  @Test
  public void captureConversionUsesOwnerBindingsTest() throws NoSuchFieldException {
    ClassOrInterfaceType converted =
        ownFieldType("numberOwnerBoundedInner").applyCaptureConversion();
    TypeVariable capture =
        (TypeVariable) ((ReferenceArgument) converted.getTypeArguments().get(0)).getReferenceType();
    assertTrue(capture.isCaptureVariable());
    assertEquals(
        ReferenceType.forClass(Number.class),
        ((ReferenceBound) capture.getUpperTypeBound()).getBoundType());
  }

  @Test
  public void equalsComparesEnclosingTypeTest() {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);

    InstantiatedType innerOfStringOuter = inner.instantiate(JavaTypes.STRING_TYPE, integerType);
    InstantiatedType innerOfObjectOuter = inner.instantiate(JavaTypes.OBJECT_TYPE, integerType);
    assertNotEquals(innerOfStringOuter, innerOfObjectOuter);

    InstantiatedType innerOfStringOuter2 = inner.instantiate(JavaTypes.STRING_TYPE, integerType);
    assertEquals(innerOfStringOuter, innerOfStringOuter2);
    assertEquals(innerOfStringOuter.hashCode(), innerOfStringOuter2.hashCode());
  }

  @Test
  public void isInstantiationOfComparesEnclosingTypeTest() {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    List<TypeVariable> innerParameters = inner.getTypeParameters();

    InstantiatedType innerOfStringOuter = inner.instantiate(JavaTypes.STRING_TYPE, integerType);
    InstantiatedType innerOfObjectOuter = inner.instantiate(JavaTypes.OBJECT_TYPE, integerType);
    assertTrue(innerOfStringOuter.isInstantiationOf(innerOfStringOuter));
    assertFalse(innerOfStringOuter.isInstantiationOf(innerOfObjectOuter));

    // Outer<T>.Inner<Integer>, whose enclosing type is generic.
    InstantiatedType innerOfGenericOuter =
        inner.substitute(new Substitution(innerParameters.get(1), integerType));
    assertTrue(innerOfStringOuter.isInstantiationOf(innerOfGenericOuter));
  }

  @Test
  public void isInstantiationOfSharesEnclosingBindingsTest() {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    List<TypeVariable> innerParameters = inner.getTypeParameters();
    // Outer<T>.Inner<T>
    InstantiatedType innerSharedVariable =
        inner.substitute(new Substitution(innerParameters.get(1), innerParameters.get(0)));

    InstantiatedType innerOfStringString =
        inner.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    InstantiatedType innerOfStringInteger = inner.instantiate(JavaTypes.STRING_TYPE, integerType);
    assertTrue(innerOfStringString.isInstantiationOf(innerSharedVariable));
    assertFalse(innerOfStringInteger.isInstantiationOf(innerSharedVariable));
  }

  /** A field whose type is a reflected member type, with an owner that has a wildcard. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Outer<?>.Inner<Integer> reflectedWildcardOwner;

  @Test
  public void captureConversionOfWildcardOwnerTest() throws NoSuchFieldException {
    ClassOrInterfaceType reflected =
        ClassOrInterfaceType.forType(
            InstantiatedTypeTest.class.getDeclaredField("reflectedWildcardOwner").getGenericType());
    assertTrue(reflected.hasWildcardArgument());
    ClassOrInterfaceType converted = reflected.applyCaptureConversion();
    assertFalse(converted.hasWildcardArgument());
    assertEquals(
        ReferenceType.forClass(Integer.class),
        ((ReferenceArgument) converted.getTypeArguments().get(0)).getReferenceType());
  }

  /** A field whose type is a reflected member type of a different member class. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Outer<String>.Other<Integer> reflectedOther;

  @Test
  public void isInstantiationOfChecksMemberClassTest() throws NoSuchFieldException {
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    ClassOrInterfaceType reflected =
        ClassOrInterfaceType.forType(
            InstantiatedTypeTest.class.getDeclaredField("reflectedOther").getGenericType());
    assertFalse(reflected.isInstantiationOf(inner));
    assertNull(reflected.getMatchingSupertype(inner));
  }

  @Test
  public void getInstantiatingSubstitutionRejectsUnrelatedMemberTest() {
    ClassOrInterfaceType a = ClassOrInterfaceType.forClass(Outer.A.class);
    ClassOrInterfaceType b = ClassOrInterfaceType.forClass(Outer.B.class);
    TypeVariable outerParameter =
        ((GenericClassType) ClassOrInterfaceType.forClass(Outer.class)).getTypeParameters().get(0);
    // Outer<String>.A
    ClassOrInterfaceType aOfString =
        a.substitute(new Substitution(outerParameter, JavaTypes.STRING_TYPE));
    // b is Outer<T>.B
    assertTrue(b.isGeneric());
    assertNull(aOfString.getInstantiatingSubstitution(b));
    // a is Outer<T>.A
    Substitution substitution = aOfString.getInstantiatingSubstitution(a);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(outerParameter));
  }

  /** A field whose type is a reflected member type, with an owner that has no type parameters. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Outer<String>.Middle.Deep<Integer> reflectedDeep;

  @Test
  public void reflectedOwnerWithoutTypeParametersTest() throws NoSuchFieldException {
    ClassOrInterfaceType reflected =
        ClassOrInterfaceType.forType(
            InstantiatedTypeTest.class.getDeclaredField("reflectedDeep").getGenericType());
    GenericClassType deep =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.Middle.Deep.class);
    InstantiatedType constructed =
        deep.instantiate(JavaTypes.STRING_TYPE, ReferenceType.forClass(Integer.class));
    assertEquals(constructed, reflected);
    assertEquals(constructed.hashCode(), reflected.hashCode());
  }

  /** A field whose type is a member class of a generic member class of {@code Outer<String>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Outer<String>.GenericMiddle<Integer>.Leaf stringOuterLeaf;

  /** A field of the same type as {@link #stringOuterLeaf}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Outer<String>.GenericMiddle<Integer>.Leaf stringOuterLeaf2;

  /**
   * A field whose type differs from that of {@link #stringOuterLeaf} only in the outermost type.
   */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Outer<Long>.GenericMiddle<Integer>.Leaf longOuterLeaf;

  /**
   * Returns the type of the given field of this class.
   *
   * @param fieldName the name of a field of this class
   * @return the type of the field
   * @throws NoSuchFieldException if there is no such field
   */
  private static ClassOrInterfaceType ownFieldType(String fieldName) throws NoSuchFieldException {
    return ClassOrInterfaceType.forType(
        InstantiatedTypeTest.class.getDeclaredField(fieldName).getGenericType());
  }

  @Test
  public void ownerOfGenericIntermediateOwnerTest() throws NoSuchFieldException {
    ClassOrInterfaceType stringLeaf = ownFieldType("stringOuterLeaf");
    ClassOrInterfaceType stringLeaf2 = ownFieldType("stringOuterLeaf2");
    ClassOrInterfaceType longLeaf = ownFieldType("longOuterLeaf");
    assertEquals(stringLeaf, stringLeaf2);
    assertEquals(stringLeaf.hashCode(), stringLeaf2.hashCode());
    assertNotEquals(stringLeaf, longLeaf);
  }

  /**
   * A generic class whose type parameter's bound mentions a member class of this class, with a
   * wildcard owner type.
   *
   * @param <T> the type parameter
   */
  static class SelfReferentialOwner<T extends Comparable<SelfReferentialOwner<?>.Inner>> {
    /** A non-generic member class. */
    class Inner {}
  }

  /**
   * Creating the type parameter of {@link SelfReferentialOwner} converts its bound, which contains
   * {@code SelfReferentialOwner<?>.Inner}. That conversion does not create the type parameter
   * again, which would recurse without end.
   */
  @Test
  public void ownerTypeInBoundOfOwnTypeParameterTest() {
    GenericClassType owner =
        (GenericClassType) ClassOrInterfaceType.forClass(SelfReferentialOwner.class);
    List<TypeVariable> parameters = owner.getTypeParameters();
    assertEquals(1, parameters.size());
    assertFalse(parameters.get(0).getUpperTypeBound().isObject());
  }

  /** A non-generic class with a generic member class. */
  static class NonGenericOuter {
    /**
     * A generic member class of a non-generic class.
     *
     * @param <E> the type parameter
     */
    class Member<E> {}
  }

  /** Fields and methods whose types are used in the tests. */
  @SuppressWarnings("unused")
  abstract static class TypeHolder {
    /** A member class whose owner type, as written, is a {@code Class}. */
    NonGenericOuter.Member<String> memberOfNonGenericOuter;

    /** A map whose keys and values have different types. */
    java.util.Map<String, Integer> stringToInteger;

    /** A map whose keys and values have the same type. */
    java.util.Map<String, String> stringToString;

    /** A list whose type argument is an array of lists with a wildcard. */
    List<List<?>[]> wildcardArrayArgument;

    /** A list with the wildcard nested inside two array dimensions. */
    List<List<?>[][]> nestedWildcardArrayArgument;

    /** A list whose array type argument contains no wildcard. */
    List<List<String>[]> concreteArrayArgument;

    /**
     * A method whose parameter is a map whose keys and values have the same type.
     *
     * @param <K> the type of the keys and values
     * @param map a map
     */
    abstract <K> void sameKeyAndValue(java.util.Map<K, K> map);
  }

  /**
   * Returns the Randoop type of the given field of {@link TypeHolder}.
   *
   * @param fieldName the name of a field of {@link TypeHolder}
   * @return the type of the field
   */
  private static Type fieldType(String fieldName) {
    try {
      return Type.forType(TypeHolder.class.getDeclaredField(fieldName).getGenericType());
    } catch (NoSuchFieldException e) {
      throw new Error(e);
    }
  }

  /** An array type argument can contain a wildcard in its component type. */
  @Test
  public void hasWildcardInArrayTypeArgumentTest() {
    assertTrue(fieldType("wildcardArrayArgument").hasWildcard());
    assertTrue(fieldType("nestedWildcardArrayArgument").hasWildcard());
    assertFalse(fieldType("concreteArrayArgument").hasWildcard());
  }

  @Test
  public void equalsReflectionAndInstantiationOfMemberOfNonGenericClassTest() {
    Type fromReflection = fieldType("memberOfNonGenericOuter");
    InstantiatedType fromInstantiation =
        ((GenericClassType) ClassOrInterfaceType.forClass(NonGenericOuter.Member.class))
            .instantiate(JavaTypes.STRING_TYPE);
    assertEquals(fromReflection, fromInstantiation);
    assertEquals(fromInstantiation, fromReflection);
    assertEquals(fromReflection.hashCode(), fromInstantiation.hashCode());
  }

  @Test
  public void equalsReflectionAndInstantiationWithGenericFormOwnerTest() {
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable t = inner.getTypeParameters().get(0);
    // Outer<T>.Inner<String>, where T is the type parameter of Outer.
    InstantiatedType fromInstantiation = inner.instantiate(t, JavaTypes.STRING_TYPE);
    // The owner type of this reflection type is Outer<T>, the generic form of Outer.
    java.lang.reflect.Type reflectionType;
    try {
      reflectionType = Outer.class.getDeclaredField("innerOfString").getGenericType();
    } catch (NoSuchFieldException e) {
      throw new Error(e);
    }
    Type fromReflection = Type.forType(reflectionType);
    assertEquals(fromReflection, fromInstantiation);
    assertEquals(fromInstantiation, fromReflection);
    assertEquals(fromReflection.hashCode(), fromInstantiation.hashCode());
    // As type arguments, which are invariant, the two representations are the same type.
    InstantiatedType listOfReflection =
        JDKTypes.LIST_TYPE.instantiate((ReferenceType) fromReflection);
    InstantiatedType listOfInstantiation = JDKTypes.LIST_TYPE.instantiate(fromInstantiation);
    assertTrue(listOfReflection.isSubtypeOfOrEqualTo(listOfInstantiation));
    assertTrue(listOfInstantiation.isSubtypeOfOrEqualTo(listOfReflection));
  }

  /** A field whose type is a member type, with an owner that has a bounded wildcard. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private Outer<? extends Number>.Inner<String> numberWildcardOwnerInner;

  /** A field whose type is a member type, with an owner that has an unbounded wildcard. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private Outer<?>.Inner<String> wildcardOwnerInner;

  /**
   * {@code Outer<T>.Inner<String>}, where {@code T} is the unbounded type parameter of {@code
   * Outer}, is a subtype of {@code Outer<?>.Inner<String>} but not of {@code Outer<? extends
   * Number>.Inner<String>}, whether it is created by reflection or by instantiation.
   */
  @Test
  public void genericFormOwnerSubtypeOfWildcardOwnerTest() throws NoSuchFieldException {
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable t = inner.getTypeParameters().get(0);
    InstantiatedType fromInstantiation = inner.instantiate(t, JavaTypes.STRING_TYPE);
    Type fromReflection =
        Type.forType(Outer.class.getDeclaredField("innerOfString").getGenericType());
    ClassOrInterfaceType numberWildcardOwner = ownFieldType("numberWildcardOwnerInner");
    ClassOrInterfaceType wildcardOwner = ownFieldType("wildcardOwnerInner");
    assertFalse(fromInstantiation.isSubtypeOfOrEqualTo(numberWildcardOwner));
    assertTrue(fromInstantiation.isSubtypeOfOrEqualTo(wildcardOwner));
    assertFalse(fromReflection.isSubtypeOfOrEqualTo(numberWildcardOwner));
    assertTrue(fromReflection.isSubtypeOfOrEqualTo(wildcardOwner));
  }

  @Test
  public void getInstantiatingSubstitutionConflictingArgumentsTest() throws NoSuchMethodException {
    ReferenceType goalType =
        (ReferenceType)
            Type.forType(
                TypeHolder.class.getDeclaredMethod("sameKeyAndValue", java.util.Map.class)
                    .getGenericParameterTypes()[0]);
    InstantiatedType stringToInteger = (InstantiatedType) fieldType("stringToInteger");
    InstantiatedType stringToString = (InstantiatedType) fieldType("stringToString");
    // Map<String, Integer> would map K to both String and Integer.
    assertNull(stringToInteger.getInstantiatingSubstitution(goalType));
    Substitution substitution = stringToString.getInstantiatingSubstitution(goalType);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(goalType.getTypeParameters().get(0)));
  }

  /**
   * Tests that getInstantiatingSubstitution takes time polynomial, not exponential, in the depth of
   * nesting of the type arguments, and that it still rejects a nested type argument of another
   * class.
   */
  @Test(timeout = 60000)
  public void getInstantiatingSubstitutionDeeplyNestedTest() {
    GenericClassType listType = GenericClassType.forClass(List.class);
    GenericClassType arrayListType = GenericClassType.forClass(ArrayList.class);
    TypeVariable e = listType.getTypeParameters().get(0);
    ReferenceType concrete = JavaTypes.STRING_TYPE;
    ReferenceType generic = e;
    for (int i = 0; i < 30; i++) {
      concrete = listType.instantiate(concrete);
      generic = listType.instantiate(generic);
    }
    Substitution substitution = concrete.getInstantiatingSubstitution(generic);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(e));

    // List<ArrayList<String>> does not instantiate List<List<E>>, though ArrayList<String> is a
    // subtype of List<String>.
    InstantiatedType listOfArrayList =
        listType.instantiate(arrayListType.instantiate(JavaTypes.STRING_TYPE));
    InstantiatedType listOfListOfE = listType.instantiate(listType.instantiate(e));
    assertNull(listOfArrayList.getInstantiatingSubstitution(listOfListOfE));
  }

  /** A field whose type is a member class, with a wildcard, of {@code Outer<String>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private Outer<String>.Inner<?> stringOuterWildcardInner;

  /** A field whose type is a member class, with a wildcard, of {@code Outer<Integer>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private Outer<Integer>.Inner<?> integerOuterWildcardInner;

  /** A field whose type is a member class, with a wildcard, of {@code Outer<?>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private Outer<?>.Inner<?> wildcardOuterWildcardInner;

  @Test
  public void isSubtypeOfOrEqualToComparesEnclosingTypeTest() throws NoSuchFieldException {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);

    // Outer<String>.Inner<Integer> and Outer<Integer>.Inner<Integer>
    InstantiatedType innerOfStringOuter = inner.instantiate(JavaTypes.STRING_TYPE, integerType);
    InstantiatedType innerOfIntegerOuter = inner.instantiate(integerType, integerType);
    ClassOrInterfaceType stringOuterWildcardInner = ownFieldType("stringOuterWildcardInner");
    ClassOrInterfaceType integerOuterWildcardInner = ownFieldType("integerOuterWildcardInner");
    ClassOrInterfaceType wildcardOuterWildcardInner = ownFieldType("wildcardOuterWildcardInner");

    assertTrue(innerOfStringOuter.isSubtypeOfOrEqualTo(innerOfStringOuter));
    assertFalse(innerOfIntegerOuter.isSubtypeOfOrEqualTo(innerOfStringOuter));
    assertTrue(innerOfStringOuter.isSubtypeOfOrEqualTo(stringOuterWildcardInner));
    assertFalse(innerOfIntegerOuter.isSubtypeOfOrEqualTo(stringOuterWildcardInner));
    assertTrue(stringOuterWildcardInner.isSubtypeOfOrEqualTo(stringOuterWildcardInner));
    assertFalse(integerOuterWildcardInner.isSubtypeOfOrEqualTo(stringOuterWildcardInner));
    assertTrue(integerOuterWildcardInner.isSubtypeOfOrEqualTo(wildcardOuterWildcardInner));
    assertTrue(innerOfIntegerOuter.isSubtypeOfOrEqualTo(wildcardOuterWildcardInner));
    // Every instantiation is a subtype of the generic form.
    assertTrue(innerOfIntegerOuter.isSubtypeOfOrEqualTo(inner));
  }

  /** A field whose type is a member class of {@code Outer<? extends Number>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private Outer<? extends Number>.Inner<Integer> numberOuterInner;

  /**
   * An enclosing type in declaration form, such as {@code Outer<T>}, is related to a wildcard
   * instantiation by containment of its type parameter: for an unbounded {@code T}, it is a subtype
   * of {@code Outer<?>} but not of {@code Outer<? extends Number>}.
   */
  @Test
  public void isSubtypeOfOrEqualToDeclarationFormEnclosingTypeTest() throws NoSuchFieldException {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    // Outer<T>.Inner<Integer>, whose enclosing type is the GenericClassType for Outer
    ClassOrInterfaceType genericOuterInner =
        ClassOrInterfaceType.forType(
            Outer.class.getDeclaredField("innerOfInteger").getGenericType());
    // Outer<T>.Inner<Integer>, whose enclosing type is an InstantiatedType
    InstantiatedType instantiatedGenericOuterInner =
        inner.instantiate(inner.getTypeParameters().get(0), integerType);
    InstantiatedType integerOuterInner = inner.instantiate(integerType, integerType);
    ClassOrInterfaceType numberOuterInner = ownFieldType("numberOuterInner");
    ClassOrInterfaceType wildcardOuterWildcardInner = ownFieldType("wildcardOuterWildcardInner");

    assertFalse(genericOuterInner.isSubtypeOfOrEqualTo(numberOuterInner));
    assertFalse(instantiatedGenericOuterInner.isSubtypeOfOrEqualTo(numberOuterInner));
    assertTrue(integerOuterInner.isSubtypeOfOrEqualTo(numberOuterInner));
    assertTrue(genericOuterInner.isSubtypeOfOrEqualTo(wildcardOuterWildcardInner));

    GenericClassType outer = (GenericClassType) ClassOrInterfaceType.forClass(Outer.class);
    assertFalse(outer.isSubtypeOfOrEqualTo(numberOuterInner.enclosingType));
    assertTrue(outer.isSubtypeOfOrEqualTo(wildcardOuterWildcardInner.enclosingType));
    // Outer<T>.Inner<U> and Outer<?>.Inner<?>
    assertTrue(inner.isSubtypeOfOrEqualTo(wildcardOuterWildcardInner));
  }

  /** A field whose type is a reflected member type. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Outer<String>.Inner<Integer> reflectedInner;

  @Test
  public void reflectedMemberTypeEqualsConstructedTest() throws NoSuchFieldException {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    InstantiatedType constructed = inner.instantiate(JavaTypes.STRING_TYPE, integerType);

    ClassOrInterfaceType reflected =
        ClassOrInterfaceType.forType(
            InstantiatedTypeTest.class.getDeclaredField("reflectedInner").getGenericType());
    assertEquals(constructed, reflected);
    assertEquals(constructed.hashCode(), reflected.hashCode());
  }

  @Test
  public void getInstantiatingSubstitutionUnifiesEnclosingTypeTest() {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    List<TypeVariable> innerParameters = inner.getTypeParameters();
    TypeVariable outerParameter = innerParameters.get(0);

    InstantiatedType innerOfStringOuter = inner.instantiate(JavaTypes.STRING_TYPE, integerType);
    // Outer<T>.Inner<Integer>
    InstantiatedType innerOfGenericOuter =
        inner.substitute(new Substitution(innerParameters.get(1), integerType));

    Substitution substitution =
        innerOfStringOuter.getInstantiatingSubstitution(innerOfGenericOuter);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(outerParameter));

    // Outer<Object>.Inner<U> does not unify with Outer<String>.Inner<Integer>.
    InstantiatedType innerOfObjectOuterGeneric =
        inner.substitute(new Substitution(outerParameter, JavaTypes.OBJECT_TYPE));
    assertNull(innerOfStringOuter.getInstantiatingSubstitution(innerOfObjectOuterGeneric));
  }

  /**
   * A type variable that the enclosing types match without binding it must still match after a type
   * argument binds it: {@code Outer<T>.Inner<String>} does not instantiate {@code
   * Outer<T>.Inner<T>}, because {@code [T := String]} makes the goal type {@code
   * Outer<String>.Inner<String>}.
   */
  @Test
  public void getInstantiatingSubstitutionRechecksEnclosingTypeTest() {
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable outerParameter = inner.getTypeParameters().get(0);
    // Outer<T>.Inner<T>
    InstantiatedType goal = inner.instantiate(outerParameter, outerParameter);
    // Outer<T>.Inner<String>
    InstantiatedType innerOfStringGenericOuter =
        inner.instantiate(outerParameter, JavaTypes.STRING_TYPE);
    assertNull(innerOfStringGenericOuter.getInstantiatingSubstitution(goal));

    // Outer<String>.Inner<String>
    InstantiatedType innerOfStringStringOuter =
        inner.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    Substitution substitution = innerOfStringStringOuter.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(outerParameter));
  }

  /**
   * A list whose elements are arrays of its type parameter.
   *
   * @param <X> the component type of the elements
   */
  @SuppressWarnings("serial")
  private static class ArrayElements<X> extends ArrayList<X[]> {}

  /**
   * A list whose elements are lists of its type parameter.
   *
   * @param <X> the element type of the elements
   */
  @SuppressWarnings("serial")
  private static class ListElements<X> extends ArrayList<List<X>> {}

  /**
   * A list whose type parameter has a bound.
   *
   * @param <X> the element type
   */
  @SuppressWarnings("serial")
  private static class NumberElements<X extends Number> extends ArrayList<X> {}

  /** A field whose type has a wildcard argument for a type parameter that has a bound. */
  @SuppressWarnings("unused")
  private static NumberElements<?> wildcardNumberElements;

  /** A field whose type has a wildcard argument and a superclass with an array of it. */
  @SuppressWarnings("unused")
  private static ArrayElements<?> wildcardArrayElements;

  /** A field whose type has a wildcard argument and a superclass with a list of it. */
  @SuppressWarnings("unused")
  private static ListElements<?> wildcardListElements;

  /** A field whose type is {@code ArrayList<?>}. */
  @SuppressWarnings("unused")
  private static ArrayList<?> wildcardArrayList;

  /** A field whose type is {@code ArrayList<? extends Object[]>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? extends Object[]> objectArrayArrayList;

  /** A field whose type is {@code ArrayList<List<?>>}. */
  @SuppressWarnings("unused")
  private static ArrayList<List<?>> wildcardListArrayList;

  /** A field whose type is {@code ArrayList<? extends List<?>>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? extends List<?>> boundedWildcardListArrayList;

  /**
   * Tests the superclass of {@code ArrayElements<?>}, where {@code ArrayElements<X> extends
   * ArrayList<X[]>}. Substituting the wildcard for {@code X} would yield {@code ArrayList<?[]>},
   * which is not a type. The superclass is {@code ArrayList<? extends Object[]>}.
   */
  @Test
  public void superclassWithArrayOfWildcardTest() throws NoSuchFieldException {
    ClassOrInterfaceType type = ownFieldType("wildcardArrayElements");
    ClassOrInterfaceType objectArrayArrayList = ownFieldType("objectArrayArrayList");
    assertEquals(objectArrayArrayList, type.getSuperclass());
    assertTrue(type.isSubtypeOfOrEqualTo(objectArrayArrayList));
    assertTrue(type.isSubtypeOfOrEqualTo(ownFieldType("wildcardArrayList")));
    assertTrue(type.isSubtypeOfOrEqualTo(JavaTypes.SERIALIZABLE_TYPE));
  }

  /**
   * Tests the superclass of {@code ListElements<?>}, where {@code ListElements<X> extends
   * ArrayList<List<X>>}. The superclass of {@code ListElements<CAP>}, the capture conversion of
   * {@code ListElements<?>}, is {@code ArrayList<List<CAP>>}, which is a subtype of {@code
   * ArrayList<? extends List<?>>} but not of {@code ArrayList<List<?>>}.
   */
  @Test
  public void superclassWithListOfWildcardTest() throws NoSuchFieldException {
    ClassOrInterfaceType type = ownFieldType("wildcardListElements");
    ClassOrInterfaceType boundedWildcardListArrayList =
        ownFieldType("boundedWildcardListArrayList");
    assertEquals(boundedWildcardListArrayList, type.getSuperclass());
    assertTrue(type.isSubtypeOfOrEqualTo(boundedWildcardListArrayList));
    assertTrue(type.isSubtypeOfOrEqualTo(ownFieldType("wildcardArrayList")));
    assertFalse(type.isSubtypeOfOrEqualTo(ownFieldType("wildcardListArrayList")));
  }

  /**
   * A list whose elements are arrays of its type parameter, which has a bound.
   *
   * @param <X> the component type of the elements
   */
  @SuppressWarnings("serial")
  private static class NumberArrayElements<X extends Number> extends ArrayList<X[]> {}

  /** A field whose type has a wildcard argument for a type parameter with a bound. */
  @SuppressWarnings("unused")
  private static NumberArrayElements<?> wildcardNumberArrayElements;

  /** A field whose type has a bounded wildcard argument. */
  @SuppressWarnings("unused")
  private static ArrayElements<? extends Integer> integerWildcardArrayElements;

  /** A field whose type is {@code ArrayList<? extends Number[]>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? extends Number[]> numberArrayArrayList;

  /** A field whose type is {@code ArrayList<? extends Integer[]>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? extends Integer[]> integerArrayArrayList;

  /**
   * Tests that the superclass of a wildcard-parameterized type keeps the bound of the type
   * parameter or of the wildcard, for an array of the type parameter. The superclass of {@code
   * NumberArrayElements<?>}, where {@code NumberArrayElements<X extends Number> extends
   * ArrayList<X[]>}, is {@code ArrayList<? extends Number[]>}, and the superclass of {@code
   * ArrayElements<? extends Integer>} is {@code ArrayList<? extends Integer[]>}.
   */
  @Test
  public void superclassWithArrayOfBoundedWildcardTest() throws NoSuchFieldException {
    ClassOrInterfaceType numberType = ownFieldType("wildcardNumberArrayElements");
    ClassOrInterfaceType numberArrayArrayList = ownFieldType("numberArrayArrayList");
    assertEquals(numberArrayArrayList, numberType.getSuperclass());
    assertTrue(numberType.isSubtypeOfOrEqualTo(numberArrayArrayList));

    ClassOrInterfaceType integerType = ownFieldType("integerWildcardArrayElements");
    ClassOrInterfaceType integerArrayArrayList = ownFieldType("integerArrayArrayList");
    assertEquals(integerArrayArrayList, integerType.getSuperclass());
    assertTrue(integerType.isSubtypeOfOrEqualTo(integerArrayArrayList));
    assertTrue(integerType.isSubtypeOfOrEqualTo(numberArrayArrayList));
  }

  /**
   * A list whose elements are lists whose elements are bounded by its type parameter.
   *
   * @param <X> the bound of the element type of the elements
   */
  @SuppressWarnings("serial")
  private static class UpperBoundedListElements<X> extends ArrayList<List<? extends X>> {}

  /**
   * A list whose elements are lists whose elements are bounded below by its type parameter.
   *
   * @param <X> the lower bound of the element type of the elements
   */
  @SuppressWarnings("serial")
  private static class LowerBoundedListElements<X> extends ArrayList<List<? super X>> {}

  /** A field whose type has an upper-bounded wildcard argument. */
  @SuppressWarnings("unused")
  private static UpperBoundedListElements<? extends Number> numberUpperBoundedListElements;

  /** A field whose type has a lower-bounded wildcard argument. */
  @SuppressWarnings("unused")
  private static LowerBoundedListElements<? super Integer> integerLowerBoundedListElements;

  /** A field whose type is {@code ArrayList<? extends List<? extends Number>>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? extends List<? extends Number>> numberListArrayList;

  /** A field whose type is {@code ArrayList<? extends List<? super Integer>>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? extends List<? super Integer>> superIntegerListArrayList;

  /**
   * Tests that the superclass of a wildcard-parameterized type keeps the bound of a wildcard in its
   * superclass's type argument. The superclass of {@code UpperBoundedListElements<? extends
   * Number>}, where {@code UpperBoundedListElements<X> extends ArrayList<List<? extends X>>}, is
   * {@code ArrayList<? extends List<? extends Number>>}. The superclass of {@code
   * LowerBoundedListElements<? super Integer>}, where {@code LowerBoundedListElements<X> extends
   * ArrayList<List<? super X>>}, is {@code ArrayList<? extends List<? super Integer>>}.
   */
  @Test
  public void superclassWithBoundedWildcardOfWildcardTest() throws NoSuchFieldException {
    ClassOrInterfaceType upperType = ownFieldType("numberUpperBoundedListElements");
    ClassOrInterfaceType numberListArrayList = ownFieldType("numberListArrayList");
    assertEquals(numberListArrayList, upperType.getSuperclass());
    assertTrue(upperType.isSubtypeOfOrEqualTo(numberListArrayList));

    ClassOrInterfaceType lowerType = ownFieldType("integerLowerBoundedListElements");
    ClassOrInterfaceType superIntegerListArrayList = ownFieldType("superIntegerListArrayList");
    assertEquals(superIntegerListArrayList, lowerType.getSuperclass());
    assertTrue(lowerType.isSubtypeOfOrEqualTo(superIntegerListArrayList));
  }

  /**
   * A list whose elements are lists of its second type parameter, whose bound is its first.
   *
   * @param <X> the bound of {@code Y}
   * @param <Y> the element type of the elements
   */
  @SuppressWarnings("serial")
  private static class BoundedListElements<X, Y extends X> extends ArrayList<List<Y>> {}

  /** A field whose first type argument is a wildcard, which only the bound of Y mentions. */
  @SuppressWarnings("unused")
  private static BoundedListElements<? super String, String> wildcardBoundListElements;

  /** A field whose type is {@code ArrayList<List<String>>}. */
  @SuppressWarnings("unused")
  private static ArrayList<List<String>> stringListArrayList;

  /**
   * Tests the superclass of {@code BoundedListElements<? super String, String>}, where {@code
   * BoundedListElements<X, Y extends X> extends ArrayList<List<Y>>}. The type argument {@code
   * List<Y>} does not mention {@code X}, though the bound of {@code Y} does, so the superclass is
   * {@code ArrayList<List<String>>}.
   */
  @Test
  public void superclassWithVariableBoundedByWildcardTest() throws NoSuchFieldException {
    ClassOrInterfaceType type = ownFieldType("wildcardBoundListElements");
    ClassOrInterfaceType stringListArrayList = ownFieldType("stringListArrayList");
    assertEquals(stringListArrayList, type.getSuperclass());
    assertTrue(type.isSubtypeOfOrEqualTo(stringListArrayList));
  }

  /**
   * A map whose keys have its type parameter's type and whose values are a static nested class.
   *
   * @param <X> the key type
   */
  @SuppressWarnings("serial")
  private static class StaticNestedValues<X> extends HashMap<X, StaticNestedValues.Value> {
    /** A static nested class of a generic class. */
    private static class Value {}
  }

  /** A field whose type has a wildcard argument and a superclass with a static nested class. */
  @SuppressWarnings("unused")
  private static StaticNestedValues<?> wildcardStaticNestedValues;

  /** A field whose type is {@code HashMap<?, StaticNestedValues.Value>}. */
  @SuppressWarnings("unused")
  private static HashMap<?, StaticNestedValues.Value> wildcardStaticNestedHashMap;

  /**
   * Tests the superclass of {@code StaticNestedValues<?>}, where {@code StaticNestedValues<X>
   * extends HashMap<X, StaticNestedValues.Value>}. The type argument {@code
   * StaticNestedValues.Value} does not mention {@code X}, because {@code Value} is a static nested
   * class, so the superclass is {@code HashMap<?, StaticNestedValues.Value>}.
   */
  @Test
  public void superclassWithStaticNestedClassTest() throws NoSuchFieldException {
    ClassOrInterfaceType type = ownFieldType("wildcardStaticNestedValues");
    ClassOrInterfaceType wildcardStaticNestedHashMap = ownFieldType("wildcardStaticNestedHashMap");
    assertEquals(wildcardStaticNestedHashMap, type.getSuperclass());
    assertTrue(type.isSubtypeOfOrEqualTo(wildcardStaticNestedHashMap));
  }

  /**
   * A class that is comparable to the rawtype of itself.
   *
   * @param <T> a type parameter that the supertype does not use
   */
  @SuppressWarnings("rawtypes")
  private static class RawComparable<T> implements Comparable<RawComparable> {
    @Override
    public int compareTo(RawComparable other) {
      return 0;
    }
  }

  /** A field whose type is a parameterization of {@link RawComparable}. */
  @SuppressWarnings("unused")
  private static RawComparable<String> stringRawComparable;

  /** A field whose type is a parameterization of {@link RawComparable} by a wildcard. */
  @SuppressWarnings("unused")
  private static RawComparable<?> wildcardRawComparable;

  /** A field whose type is {@code Comparable<RawComparable>}, whose type argument is raw. */
  @SuppressWarnings({"unused", "rawtypes"})
  private static Comparable<RawComparable> rawComparableComparable;

  /**
   * Tests that a raw type argument of a supertype is unaffected by the type arguments of the
   * subtype, including a wildcard. The interface of {@code RawComparable<String>}, where {@code
   * RawComparable<T> implements Comparable<RawComparable>}, is {@code Comparable<RawComparable>},
   * not {@code Comparable<RawComparable<String>>}.
   */
  @Test
  public void rawTypeArgumentOfSupertypeTest() throws NoSuchFieldException {
    ClassOrInterfaceType rawComparableComparable = ownFieldType("rawComparableComparable");
    TypeArgument argument = ((InstantiatedType) rawComparableComparable).getTypeArguments().get(0);
    assertTrue(((ReferenceArgument) argument).getReferenceType().isRawtype());

    for (String fieldName : new String[] {"stringRawComparable", "wildcardRawComparable"}) {
      ClassOrInterfaceType type = ownFieldType(fieldName);
      List<ClassOrInterfaceType> interfaces = type.getInterfaces();
      assertEquals(fieldName, 1, interfaces.size());
      assertEquals(fieldName, rawComparableComparable, interfaces.get(0));
      assertTrue(fieldName, type.isSubtypeOfOrEqualTo(rawComparableComparable));
    }
  }

  /**
   * A class whose member classes extend lists of its type parameter or of arrays of it.
   *
   * @param <T> the element type, or the component type of the elements
   */
  @SuppressWarnings("UnusedVariable") // the member classes are used via field types
  private static class ListsOuter<T> {
    /** A member class with no type parameters of its own, whose elements are arrays. */
    @SuppressWarnings("serial")
    class ArrayInner extends ArrayList<T[]> {}

    /** A member class with no type parameters of its own. */
    @SuppressWarnings("serial")
    class ListInner extends ArrayList<T> {}

    /**
     * A member class that declares a type parameter, whose elements are arrays.
     *
     * @param <U> a type parameter that the superclass does not use
     */
    @SuppressWarnings("serial")
    class GenericArrayInner<U> extends ArrayList<T[]> {}

    /** A member class whose elements are comparators. */
    @SuppressWarnings("serial")
    class ComparatorInner extends ArrayList<Comparator<? super T>> {}

    /**
     * A member class whose type parameter is bounded by the type parameter of the enclosing class.
     *
     * @param <U> the element type
     */
    @SuppressWarnings("serial")
    class BoundedInner<U extends T> extends ArrayList<U> {}

    /** A member class that is not generic and that encloses a member class. */
    class Middle {
      /** A member class of a member class, whose elements are arrays. */
      @SuppressWarnings("serial")
      class DeepArrayInner extends ArrayList<T[]> {}
    }
  }

  /**
   * A class whose type parameter has a bound that mentions the type parameter.
   *
   * @param <T> the component type of the elements of the member class
   */
  @SuppressWarnings("UnusedVariable") // the member class is used via a field type
  private static class ComparableOuter<T extends Comparable<T>> {
    /** A member class whose elements are arrays. */
    @SuppressWarnings("serial")
    class ArrayInner extends ArrayList<T[]> {}
  }

  /**
   * A class whose type parameter has a bound that mentions an array of the type parameter.
   *
   * @param <T> the component type of the elements of the member class
   */
  @SuppressWarnings("UnusedVariable") // the member class is used via a field type
  private static class ArrayComparableOuter<T extends Comparable<T[]>> {
    /** A member class whose elements are arrays. */
    @SuppressWarnings("serial")
    class ArrayInner extends ArrayList<T[]> {}
  }

  /** A field whose type's enclosing type has a wildcard argument. */
  @SuppressWarnings("unused")
  private static ListsOuter<?>.ArrayInner wildcardArrayInner;

  /** A field whose type's enclosing type has a bounded wildcard argument. */
  @SuppressWarnings("unused")
  private static ListsOuter<? extends Number>.ListInner numberListInner;

  /** A field whose type's enclosing type has a lower-bounded wildcard argument. */
  @SuppressWarnings("unused")
  private static ListsOuter<? super Integer>.ListInner superIntegerListInner;

  /** A field whose type's enclosing type has a lower-bounded wildcard argument. */
  @SuppressWarnings("unused")
  private static ListsOuter<? super Integer>.ComparatorInner superIntegerComparatorInner;

  /** A field whose type's enclosing type's enclosing type has a wildcard argument. */
  @SuppressWarnings("unused")
  private static ListsOuter<?>.Middle.DeepArrayInner wildcardDeepArrayInner;

  /**
   * A field whose type has a type parameter that is bounded by a type parameter of the enclosing
   * class, whose enclosing type has a bounded wildcard argument.
   */
  @SuppressWarnings("unused")
  private static ListsOuter<? extends Number>.BoundedInner<?> numberBoundedInner;

  /** A field whose type's enclosing type has a wildcard argument with a recursive bound. */
  @SuppressWarnings("unused")
  private static ComparableOuter<?>.ArrayInner wildcardComparableArrayInner;

  /**
   * A field whose type's enclosing type has a wildcard argument with a bound that mentions an array
   * of the type parameter.
   */
  @SuppressWarnings("unused")
  private static ArrayComparableOuter<?>.ArrayInner wildcardArrayComparableArrayInner;

  /** A field whose type is generic and whose enclosing type has a wildcard argument. */
  @SuppressWarnings("unused")
  private static ListsOuter<?>.GenericArrayInner<String> wildcardGenericArrayInner;

  /** A field whose type's enclosing type has no wildcard argument. */
  @SuppressWarnings("unused")
  private static ListsOuter<String>.ArrayInner stringArrayInner;

  /** A field whose type is {@code ArrayList<? extends Number>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? extends Number> numberArrayList;

  /** A field whose type is {@code ArrayList<? super Integer>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? super Integer> superIntegerArrayList;

  /** A field whose type is {@code ArrayList<? extends Comparator<? super Integer>>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? extends Comparator<? super Integer>> superIntegerComparatorArrayList;

  /** A field whose type is {@code ArrayList<? extends Comparable<?>[]>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? extends Comparable<?>[]> comparableArrayArrayList;

  /** A field whose type is {@code ArrayList<? extends Comparable<? extends Object[]>[]>}. */
  @SuppressWarnings("unused")
  private static ArrayList<? extends Comparable<? extends Object[]>[]>
      arrayComparableArrayArrayList;

  /** A field whose type is {@code ArrayList<String[]>}. */
  @SuppressWarnings("unused")
  private static ArrayList<String[]> stringArrayArrayList;

  /**
   * Tests the superclass of a member class whose enclosing type has a wildcard argument. The
   * superclass of {@code ListsOuter<?>.ArrayInner}, where {@code ArrayInner extends
   * ArrayList<T[]>}, is {@code ArrayList<? extends Object[]>}, as for a generic member class such
   * as {@code ListsOuter<?>.GenericArrayInner<String>}. The superclass of {@code ListsOuter<?
   * extends Number>.ListInner}, where {@code ListInner extends ArrayList<T>}, is {@code ArrayList<?
   * extends Number>}. The same holds for a lower-bounded wildcard, as in {@code ListsOuter<? super
   * Integer>.ListInner}, and for a member class of a member class, as in {@code
   * ListsOuter<?>.Middle.DeepArrayInner}.
   */
  @Test
  public void superclassOfMemberOfWildcardTypeTest() throws NoSuchFieldException {
    ClassOrInterfaceType objectArrayArrayList = ownFieldType("objectArrayArrayList");
    for (String fieldName :
        new String[] {
          "wildcardArrayInner", "wildcardGenericArrayInner", "wildcardDeepArrayInner"
        }) {
      assertSuperclass(fieldName, objectArrayArrayList);
    }
    assertSuperclass("numberListInner", ownFieldType("numberArrayList"));
    assertSuperclass("superIntegerListInner", ownFieldType("superIntegerArrayList"));
    assertSuperclass(
        "superIntegerComparatorInner", ownFieldType("superIntegerComparatorArrayList"));
    assertSuperclass("stringArrayInner", ownFieldType("stringArrayArrayList"));
  }

  /**
   * Tests the superclass of a type with a wildcard argument, where the superclass mentions a type
   * parameter that has a declared bound. The superclass of {@code NumberElements<?>}, where {@code
   * NumberElements<X extends Number> extends ArrayList<X>}, is {@code ArrayList<? extends Number>}.
   * The declared bound can mention a type parameter: the superclass of {@code ListsOuter<? extends
   * Number>.BoundedInner<?>}, where {@code BoundedInner<U extends T> extends ArrayList<U>}, is also
   * {@code ArrayList<? extends Number>}.
   */
  @Test
  public void superclassWithTypeParameterBoundTest() throws NoSuchFieldException {
    assertSuperclass("wildcardNumberElements", ownFieldType("numberArrayList"));
    assertSuperclass("numberBoundedInner", ownFieldType("numberArrayList"));
    assertSuperclass("wildcardComparableArrayInner", ownFieldType("comparableArrayArrayList"));
    assertSuperclass(
        "wildcardArrayComparableArrayInner", ownFieldType("arrayComparableArrayArrayList"));
  }

  /**
   * Asserts that the type of the given field of this class has the given superclass, and is a
   * subtype of it.
   *
   * @param fieldName the name of a field of this class
   * @param superclass the expected superclass of the type of the field
   * @throws NoSuchFieldException if there is no such field
   */
  private static void assertSuperclass(String fieldName, ClassOrInterfaceType superclass)
      throws NoSuchFieldException {
    ClassOrInterfaceType type = ownFieldType(fieldName);
    assertEquals(fieldName, superclass, type.getSuperclass());
    assertTrue(fieldName, type.isSubtypeOfOrEqualTo(superclass));
  }

  /** A field of type {@code Comparator<? super String>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  private static Comparator<? super String> superStringComparator;

  /** A field of type {@code Comparator<? extends String>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  private static Comparator<? extends String> extendsStringComparator;

  /**
   * Tests that {@code isInstantiationOf} and {@code getInstantiatingSubstitution} agree for a type
   * argument that is a wildcard whose bound is a type variable: {@code Comparator<? super String>}
   * instantiates {@code Comparator<? super T>}, but {@code Comparator<? extends String>} does not.
   */
  @Test
  public void wildcardInstantiatesWildcardWithTypeVariableBoundTest()
      throws NoSuchFieldException, NoSuchMethodException {
    InstantiatedType superString =
        (InstantiatedType)
            ClassOrInterfaceType.forType(
                InstantiatedTypeTest.class
                    .getDeclaredField("superStringComparator")
                    .getGenericType());
    InstantiatedType extendsString =
        (InstantiatedType)
            ClassOrInterfaceType.forType(
                InstantiatedTypeTest.class
                    .getDeclaredField("extendsStringComparator")
                    .getGenericType());
    // Comparator<? super T>, the second parameter type of <T> void Arrays.sort(T[], Comparator<?
    // super T>).
    InstantiatedType superT =
        (InstantiatedType)
            ClassOrInterfaceType.forType(
                Arrays.class.getMethod("sort", Object[].class, Comparator.class)
                    .getGenericParameterTypes()[1]);
    TypeVariable t = superT.getTypeParameters().get(0);

    assertTrue(superString.isInstantiationOf(superT));
    Substitution substitution = superString.getInstantiatingSubstitution(superT);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(t));

    assertFalse(extendsString.isInstantiationOf(superT));
    assertNull(extendsString.getInstantiatingSubstitution(superT));
  }

  /**
   * An instantiated type whose superclass is a non-generic member class, such as {@code
   * Outer<String>.A}, instantiates a goal type that is that member class with a generic enclosing
   * type, such as {@code Outer<T>.A}.
   */
  @Test
  public void getInstantiatingSubstitutionNonGenericMemberSuperclassTest() {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    GenericClassType childOfA =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.ChildOfA.class);
    // Outer<String>.ChildOfA<Integer>, whose superclass is Outer<String>.A
    InstantiatedType receiver = childOfA.instantiate(JavaTypes.STRING_TYPE, integerType);
    // Outer<T>.A
    ClassOrInterfaceType a = ClassOrInterfaceType.forClass(Outer.A.class);
    assertTrue(a instanceof NonParameterizedType);
    TypeVariable outerParameter =
        ((GenericClassType) ClassOrInterfaceType.forClass(Outer.class)).getTypeParameters().get(0);
    Substitution substitution = receiver.getInstantiatingSubstitution(a);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(outerParameter));

    // Outer<Long>.A
    ClassOrInterfaceType aOfLong =
        a.substitute(new Substitution(outerParameter, ReferenceType.forClass(Long.class)));
    assertNull(receiver.getInstantiatingSubstitution(aOfLong));
  }

  /**
   * A type whose superclass is raw, such as raw {@code Inner}, does not instantiate a goal type
   * that has type arguments, such as {@code Outer<T>.Inner<Integer>}.
   */
  @Test
  public void getInstantiatingSubstitutionRawMemberSuperclassTest() {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    GenericClassType rawInnerChild =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.RawInnerChild.class);
    // Outer<String>.RawInnerChild<Integer>, whose superclass is raw Inner
    InstantiatedType receiver = rawInnerChild.instantiate(JavaTypes.STRING_TYPE, integerType);
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    // Outer<T>.Inner<Integer>
    InstantiatedType goal =
        inner.substitute(new Substitution(inner.getTypeParameters().get(1), integerType));
    assertNull(receiver.getInstantiatingSubstitution(goal));
  }

  /**
   * An owner type in declaration form, such as {@code Outer<T>}, is the same whether it is
   * represented by the generic class, as from reflection, or by an instantiated type, as from a
   * substitution. An owner that has a copy of {@code T} with another bound differs.
   */
  @Test
  public void areIdenticalDeclarationFormOwnersTest() throws NoSuchFieldException {
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable t = inner.getTypeParameters().get(0);
    // Outer<T>.Inner<String>, whose enclosing type is the GenericClassType for Outer.
    ReferenceType fromReflection =
        (ReferenceType)
            Type.forType(Outer.class.getDeclaredField("innerOfString").getGenericType());
    // Outer<T>.Inner<String>, whose enclosing type is an InstantiatedType.
    InstantiatedType fromInstantiation = inner.instantiate(t, JavaTypes.STRING_TYPE);
    assertTrue(TypeVariable.areIdentical(fromReflection, fromInstantiation));
    assertTrue(TypeVariable.areIdentical(fromInstantiation, fromReflection));

    TypeVariable boundedCopy =
        t.createCopyWithBounds(
            t.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.STRING_TYPE));
    InstantiatedType withBoundedCopy = inner.instantiate(boundedCopy, JavaTypes.STRING_TYPE);
    assertFalse(TypeVariable.areIdentical(fromReflection, withBoundedCopy));
    assertFalse(TypeVariable.areIdentical(withBoundedCopy, fromReflection));
  }

  /**
   * A type variable that occurs in both the enclosing type and a type argument must be instantiated
   * by the same type in both.
   */
  @Test
  public void isInstantiationOfRequiresConsistentEnclosingTypeTest() {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    List<TypeVariable> innerParameters = inner.getTypeParameters();
    TypeVariable outerParameter = innerParameters.get(0);
    // Outer<T>.Inner<T>
    InstantiatedType sameArguments =
        inner.substitute(new Substitution(innerParameters.get(1), outerParameter));

    InstantiatedType stringInteger = inner.instantiate(JavaTypes.STRING_TYPE, integerType);
    InstantiatedType stringString = inner.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    assertFalse(stringInteger.isInstantiationOf(sameArguments));
    assertNull(stringInteger.getInstantiatingSubstitution(sameArguments));
    assertTrue(stringString.isInstantiationOf(sameArguments));
  }

  /**
   * A type argument contains the same type, even if the enclosing types are represented
   * differently, but not a type with a different enclosing type.
   */
  @Test
  public void referenceArgumentContainsEquivalentEnclosingTypeTest() throws NoSuchFieldException {
    GenericClassType inner = (GenericClassType) ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable t = inner.getTypeParameters().get(0);
    // Outer<T>.Inner<String>, whose enclosing type is the GenericClassType for Outer.
    java.lang.reflect.Type reflectionType =
        Outer.class.getDeclaredField("innerOfString").getGenericType();
    ReferenceType fromReflection = (ReferenceType) Type.forType(reflectionType);
    // Outer<T>.Inner<String>, whose enclosing type is an InstantiatedType.
    InstantiatedType fromInstantiation = inner.instantiate(t, JavaTypes.STRING_TYPE);
    TypeArgument reflectionArgument = TypeArgument.forType(fromReflection);
    TypeArgument instantiationArgument = TypeArgument.forType(fromInstantiation);
    assertTrue(reflectionArgument.contains(instantiationArgument));
    assertTrue(instantiationArgument.contains(reflectionArgument));

    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    TypeArgument stringOuter =
        TypeArgument.forType(inner.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE));
    TypeArgument integerOuter =
        TypeArgument.forType(inner.instantiate(integerType, JavaTypes.STRING_TYPE));
    assertTrue(stringOuter.contains(stringOuter));
    assertFalse(stringOuter.contains(integerOuter));
    assertFalse(integerOuter.contains(stringOuter));
    assertFalse(stringOuter.contains(instantiationArgument));
  }

  /**
   * A generic class whose interface has a type argument that mentions its type parameter.
   *
   * @param <T> the type parameter
   */
  abstract static class ListSupplier<T> implements java.util.function.Supplier<List<T>> {}

  /** Fields whose types are used by {@link #wildcardReceiverSupertypeTest}. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  abstract static class ListSupplierFields {
    /** A wildcard-parameterized {@link ListSupplier}. */
    ListSupplier<? extends Number> numberSupplier;

    /** A supplier of lists of a wildcard type. */
    java.util.function.Supplier<List<? extends Number>> wildcardListSupplier;

    /** A supplier of a wildcard list type. */
    java.util.function.Supplier<? extends List<? extends Number>> wildcardSupplier;
  }

  /**
   * Returns the type of the given field of {@link ListSupplierFields}.
   *
   * @param fieldName a field name of {@link ListSupplierFields}
   * @return the type of the field
   * @throws NoSuchFieldException if there is no such field
   */
  private static ClassOrInterfaceType listSupplierFieldType(String fieldName)
      throws NoSuchFieldException {
    return ClassOrInterfaceType.forType(
        ListSupplierFields.class.getDeclaredField(fieldName).getGenericType());
  }

  /**
   * A type with wildcard arguments is a subtype of a type only if its capture conversion is. {@code
   * ListSupplier<? extends Number>} is a {@code Supplier<List<CAP>>}, which is not a {@code
   * Supplier<List<? extends Number>>}, but is a {@code Supplier<? extends List<? extends Number>>}.
   */
  @Test
  public void wildcardReceiverSupertypeTest() throws NoSuchFieldException {
    ClassOrInterfaceType numberSupplier = listSupplierFieldType("numberSupplier");
    assertFalse(numberSupplier.isSubtypeOfOrEqualTo(listSupplierFieldType("wildcardListSupplier")));
    assertTrue(numberSupplier.isSubtypeOfOrEqualTo(listSupplierFieldType("wildcardSupplier")));
    assertTrue(numberSupplier.isSubtypeOfOrEqualTo(numberSupplier));
  }

  /**
   * A parameterized type instantiates a parameterized type of another generic class only through
   * its supertype of that class: {@code ArrayList<String>} instantiates {@code List<K>} with {@code
   * K := String}, but {@code HashMap<String, String>} does not instantiate {@code Map<K, Integer>}.
   */
  @Test
  public void instantiatingSubstitutionOfOtherGenericClassTest() {
    GenericClassType map = GenericClassType.forClass(java.util.Map.class);
    TypeVariable k = map.getTypeParameters().get(0);
    InstantiatedType mapOfKToInteger = map.instantiate(k, JavaTypes.INT_TYPE.toBoxedPrimitive());
    InstantiatedType stringMap =
        GenericClassType.forClass(HashMap.class)
            .instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    assertNull(stringMap.getInstantiatingSubstitution(mapOfKToInteger));

    InstantiatedType listOfK = GenericClassType.forClass(List.class).instantiate(k);
    InstantiatedType stringList =
        GenericClassType.forClass(ArrayList.class).instantiate(JavaTypes.STRING_TYPE);
    Substitution substitution = stringList.getInstantiatingSubstitution(listOfK);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(k));
    // The type argument String of the supertype List<String> is not a List.
    InstantiatedType listOfListOfK = GenericClassType.forClass(List.class).instantiate(listOfK);
    assertNull(stringList.getInstantiatingSubstitution(listOfListOfK));
  }

  /**
   * A generic class with two type parameters.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  static class BoundPair<A, B> {}

  /**
   * A subclass of {@code BoundPair<String, Integer>}.
   *
   * @param <C> a type parameter
   */
  static class StringIntegerPair<C> extends BoundPair<String, Integer> {}

  /**
   * A subclass of {@code BoundPair<Number, Integer>}.
   *
   * @param <C> a type parameter
   */
  static class NumberIntegerPair<C> extends BoundPair<Number, Integer> {}

  /**
   * A subclass of {@code BoundPair<String, List<C>>}.
   *
   * @param <C> a type parameter
   */
  static class StringListPair<C> extends BoundPair<String, List<C>> {}

  /**
   * A subclass of {@code BoundPair<Object, List<C>>}.
   *
   * @param <C> a type parameter
   */
  static class ObjectListPair<C> extends BoundPair<Object, List<C>> {}

  /**
   * A method whose parameter type mentions a type parameter whose bound is another one.
   *
   * @param <X> the first type argument
   * @param <Y> the second type argument, a subtype of the first
   * @param pair a pair
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod", "PMD.UnusedFormalParameter"})
  private static <X, Y extends X> void takePair(BoundPair<X, Y> pair) {}

  /**
   * The bindings of a match are checked against bounds that mention other bound type variables:
   * neither {@code BoundPair<String, Integer>} nor a subclass of it instantiates {@code
   * BoundPair<X, Y>} where {@code Y extends X}, but a subclass of {@code BoundPair<Number,
   * Integer>} does.
   */
  @Test
  public void instantiatingSubstitutionChecksDependentBoundsTest() throws NoSuchMethodException {
    InstantiatedType goal =
        (InstantiatedType)
            Type.forType(
                InstantiatedTypeTest.class.getDeclaredMethod("takePair", BoundPair.class)
                    .getGenericParameterTypes()[0]);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = JavaTypes.LONG_TYPE.toBoxedPrimitive();
    InstantiatedType stringInteger =
        GenericClassType.forClass(BoundPair.class).instantiate(JavaTypes.STRING_TYPE, integerType);
    assertNull(stringInteger.getInstantiatingSubstitution(goal));
    InstantiatedType stringIntegerChild =
        GenericClassType.forClass(StringIntegerPair.class).instantiate(longType);
    assertNull(stringIntegerChild.getInstantiatingSubstitution(goal));
    InstantiatedType numberIntegerChild =
        GenericClassType.forClass(NumberIntegerPair.class).instantiate(longType);
    assertNotNull(numberIntegerChild.getInstantiatingSubstitution(goal));
  }

  /**
   * A generic class whose type parameter has a bound, with a generic member class.
   *
   * @param <T> a type parameter bounded by {@code Number}
   */
  static class NumberOuter<T extends Number> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}
  }

  /** A field whose type is a member class of {@code NumberOuter<?>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private NumberOuter<?>.Inner<String> wildcardNumberOuterInner;

  /** A field whose type is a member class of {@code NumberOuter<? extends Number>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private NumberOuter<? extends Number>.Inner<String> extendsNumberOuterInner;

  /**
   * The capture conversion of {@code NumberOuter<?>} is {@code NumberOuter<CAP>}, where {@code CAP}
   * extends {@code Number}, so {@code NumberOuter<?>.Inner<String>} is a subtype of {@code
   * NumberOuter<? extends Number>.Inner<String>}, though only the enclosing type has a wildcard
   * argument.
   */
  @Test
  public void enclosingWildcardIsCapturedForSubtypingTest() throws NoSuchFieldException {
    InstantiatedType wildcardOwner =
        (InstantiatedType)
            Type.forType(
                InstantiatedTypeTest.class
                    .getDeclaredField("wildcardNumberOuterInner")
                    .getGenericType());
    InstantiatedType extendsNumberOwner =
        (InstantiatedType)
            Type.forType(
                InstantiatedTypeTest.class
                    .getDeclaredField("extendsNumberOuterInner")
                    .getGenericType());
    assertTrue(wildcardOwner.isSubtypeOfOrEqualTo(extendsNumberOwner));
    assertTrue(extendsNumberOwner.isAssignableFrom(wildcardOwner));
    assertTrue(extendsNumberOwner.isSubtypeOfOrEqualTo(wildcardOwner));
  }

  /**
   * A binding to a type with a type variable is checked against bounds that mention other bound
   * type variables: no choice of {@code C} makes {@code List<C>} a subtype of {@code String}, so
   * {@code StringListPair<C>} does not instantiate {@code BoundPair<X, Y>} where {@code Y extends
   * X}, but {@code ObjectListPair<C>} does.
   */
  @Test
  public void instantiatingSubstitutionChecksDependentBoundsOfGenericBindingTest()
      throws NoSuchMethodException {
    InstantiatedType goal =
        (InstantiatedType)
            Type.forType(
                InstantiatedTypeTest.class.getDeclaredMethod("takePair", BoundPair.class)
                    .getGenericParameterTypes()[0]);
    GenericClassType stringList = GenericClassType.forClass(StringListPair.class);
    assertNull(
        stringList
            .instantiate(stringList.getTypeParameters().get(0))
            .getInstantiatingSubstitution(goal));
    GenericClassType objectList = GenericClassType.forClass(ObjectListPair.class);
    assertNotNull(
        objectList
            .instantiate(objectList.getTypeParameters().get(0))
            .getInstantiatingSubstitution(goal));
  }

  /**
   * A generic class whose second type parameter is bounded by the first, with a generic member
   * class whose type parameter is bounded by the second.
   *
   * @param <A> a type parameter
   * @param <T> a type parameter bounded by {@code A}
   */
  static class ChainedOuter<A, T extends A> {
    /**
     * A generic member class.
     *
     * @param <U> a type parameter bounded by {@code T}
     */
    class Inner<U extends T> {}

    /**
     * A generic member class with an unbounded type parameter.
     *
     * @param <C> a type parameter
     */
    class Plain<C> {}

    /** A field whose type has an owner type in declaration form. */
    @SuppressWarnings("UnusedVariable") // the test reads the field reflectively
    Plain<Integer> plainField;
  }

  /** Declares a method whose return type the capture test uses. */
  abstract static class ChainedOuterHolder {
    /**
     * Returns a member type of a parameterized type with a bounded wildcard.
     *
     * @return a member type
     */
    abstract ChainedOuter<Number, ? extends Integer>.Inner<?> wildcardInner();
  }

  /**
   * Capture conversion of a member class gives a wildcard of the member class a bound that is the
   * capture variable of the owner type, with that capture variable's bounds: for {@code
   * ChainedOuter<Number, ? extends Integer>.Inner<?>}, the bound of the capture of {@code ?} is the
   * capture of {@code ? extends Integer}, whose upper bound is {@code Number & Integer}.
   */
  @Test
  public void testMemberCaptureKeepsOwnerCaptureBounds() throws NoSuchMethodException {
    InstantiatedType type =
        (InstantiatedType)
            Type.forType(
                ChainedOuterHolder.class.getDeclaredMethod("wildcardInner").getGenericReturnType());
    InstantiatedType captured = type.applyCaptureConversion();
    TypeVariable memberCapture =
        (TypeVariable) ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    TypeVariable ownerCapture =
        (TypeVariable)
            ((ReferenceArgument) captured.getEnclosingType().getTypeArguments().get(1))
                .getReferenceType();
    ReferenceType memberBound = ((ReferenceBound) memberCapture.getUpperTypeBound()).getBoundType();
    assertSame(ownerCapture, memberBound);
  }

  /**
   * Substituting into a declaration-form owner type substitutes into the bounds of the type
   * parameters that the substitution does not map: for {@code ChainedOuter<A, T extends A>} and
   * {@code A := Number}, {@code T} has the bound {@code Number}.
   */
  @Test
  public void testSubstituteIntoOwnerBounds() throws NoSuchFieldException {
    ClassOrInterfaceType field =
        (ClassOrInterfaceType)
            Type.forType(ChainedOuter.class.getDeclaredField("plainField").getGenericType());
    TypeVariable a = GenericClassType.forClass(ChainedOuter.class).getTypeParameters().get(0);
    ReferenceType numberType = ClassOrInterfaceType.forClass(Number.class);
    ClassOrInterfaceType substituted = field.substitute(new Substitution(a, numberType));
    ClassOrInterfaceType owner = substituted.getEnclosingType();
    assertNotNull(owner);
    TypeVariable t =
        (TypeVariable) ((ReferenceArgument) owner.getTypeArguments().get(1)).getReferenceType();
    assertEquals(numberType, ((ReferenceBound) t.getUpperTypeBound()).getBoundType());
  }
}
