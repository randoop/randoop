package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Comparator;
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

  /**
   * The superclass of {@code Outer<?>.ArrayParentInner<String>} can be computed without first
   * applying capture conversion to it: {@code getSuperclass} substitutes the capture of the
   * enclosing type's wildcard for {@code T} in {@code ArrayParent<T[]>}, giving {@code
   * ArrayParent<CAP[]>}. The superclass of {@code Outer<String>.ArrayParentInner<Integer>} is
   * {@code ArrayParent<String[]>}.
   */
  @Test
  public void superclassOfWildcardOwnerWithArrayTest() throws NoSuchFieldException {
    ClassOrInterfaceType wildcardOwner = ownFieldType("wildcardOwnerArrayParentInner");
    ClassOrInterfaceType wildcardSuperclass = wildcardOwner.getSuperclass();
    assertTrue(wildcardSuperclass.runtimeClassIs(ArrayParent.class));
    List<TypeArgument> superclassArguments = wildcardSuperclass.getTypeArguments();
    assertEquals(1, superclassArguments.size());
    ReferenceType superclassArgument =
        ((ReferenceArgument) superclassArguments.get(0)).getReferenceType();
    assertTrue(superclassArgument instanceof ArrayType);
    assertTrue(((ArrayType) superclassArgument).getComponentType() instanceof CaptureTypeVariable);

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
  @SuppressWarnings("UnusedVariable")
  private Outer<?>.Inner<Integer> reflectedWildcardOwner;

  @Test
  public void captureConversionOfWildcardOwnerTest() throws NoSuchFieldException {
    // Sets the enclosing type of the cached generic class.
    ClassOrInterfaceType.forClass(Outer.Inner.class);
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
  @SuppressWarnings("UnusedVariable")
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
  @SuppressWarnings("UnusedVariable")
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
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private Outer<String>.GenericMiddle<Integer>.Leaf stringOuterLeaf;

  /** A field of the same type as {@link #stringOuterLeaf}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
  private Outer<String>.GenericMiddle<Integer>.Leaf stringOuterLeaf2;

  /**
   * A field whose type differs from that of {@link #stringOuterLeaf} only in the outermost type.
   */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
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

  /** A field whose type is a reflected member type. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"})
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
}
