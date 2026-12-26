package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static randoop.types.ExampleClassesForTests.A;
import static randoop.types.ExampleClassesForTests.B;
import static randoop.types.ExampleClassesForTests.C;
import static randoop.types.ExampleClassesForTests.ClassWithGenericInnerClass;
import static randoop.types.ExampleClassesForTests.ClassWithInnerClass;
import static randoop.types.ExampleClassesForTests.D;
import static randoop.types.ExampleClassesForTests.E;
import static randoop.types.ExampleClassesForTests.F;
import static randoop.types.ExampleClassesForTests.G;
import static randoop.types.ExampleClassesForTests.GenericWithInnerClass;
import static randoop.types.ExampleClassesForTests.H;

import compileerr.GenericOuterSubclass;
import compileerr.OuterGeneric;
import compileerr.OuterSubclass;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Test;
import randoop.types.test.ParameterInput;

public class ParameterizedTypeTest {

  @Test
  public void testAssignability() {
    Type strALType =
        GenericClassType.forClass(ArrayList.class)
            .instantiate(NonParameterizedType.forClass(String.class));
    Type intALType =
        GenericClassType.forClass(ArrayList.class)
            .instantiate(NonParameterizedType.forClass(Integer.class));
    Type objALType =
        GenericClassType.forClass(ArrayList.class)
            .instantiate(NonParameterizedType.forClass(Object.class));
    Type rawALType = NonParameterizedType.forClass(ArrayList.class);

    assertTrue(strALType.isAssignableFrom(strALType));
    assertFalse(strALType.isAssignableFrom(intALType));
    assertTrue(strALType.isAssignableFrom(rawALType));
    assertFalse(objALType.isAssignableFrom(intALType));

    Type intType = NonParameterizedType.forClass(Integer.class);
    Type intCompType =
        GenericClassType.forClass(Comparable.class)
            .instantiate(NonParameterizedType.forClass(Integer.class));
    assertTrue(intCompType.isAssignableFrom(intType));
    assertFalse(intType.isAssignableFrom(intCompType));

    Type strCompType =
        GenericClassType.forClass(Comparable.class)
            .instantiate(NonParameterizedType.forClass(String.class));
    assertTrue(intCompType.isAssignableFrom(intCompType));
    assertFalse(intCompType.isAssignableFrom(strCompType));

    Type intArrayType = ArrayType.ofComponentType(NonParameterizedType.forClass(Integer.class));
    assertFalse(intCompType.isAssignableFrom(intArrayType));

    // class A<T> implements Comparable<A<T>> {}
    InstantiatedType intAType =
        GenericClassType.forClass(A.class)
            .instantiate(NonParameterizedType.forClass(Integer.class));
    Type intACompType = GenericClassType.forClass(Comparable.class).instantiate(intAType);
    assertTrue(intACompType.isAssignableFrom(intAType));

    // class B extends A<String> {}
    InstantiatedType strAType =
        GenericClassType.forClass(A.class).instantiate(NonParameterizedType.forClass(String.class));
    Type bType = NonParameterizedType.forClass(B.class);
    Type strACompType = GenericClassType.forClass(Comparable.class).instantiate(strAType);
    assertTrue(strAType.isAssignableFrom(bType));
    assertTrue(strACompType.isAssignableFrom(bType));

    // class C extends A<Integer> {}
    Type cType = NonParameterizedType.forClass(C.class);
    assertFalse(strAType.isAssignableFrom(cType));
    assertFalse(strCompType.isAssignableFrom(cType));

    // class H<T> extends G<T> implements Comparable<H<T>> {}
    InstantiatedType strHType =
        GenericClassType.forClass(H.class).instantiate(NonParameterizedType.forClass(String.class));
    Type strHCompType = GenericClassType.forClass(Comparable.class).instantiate(strHType);
    Type strGType =
        GenericClassType.forClass(G.class).instantiate(NonParameterizedType.forClass(String.class));
    assertTrue(strGType.isAssignableFrom(strHType));
    assertTrue(strHCompType.isAssignableFrom(strHType));

    // class D<S,T> extends A<T> {}
    Type strIntDType =
        GenericClassType.forClass(D.class)
            .instantiate(
                NonParameterizedType.forClass(String.class),
                NonParameterizedType.forClass(Integer.class));
    assertTrue(intAType.isAssignableFrom(strIntDType));
    assertFalse(strAType.isAssignableFrom(strIntDType));

    // class E<S,T> {}
    Type strIntEType =
        GenericClassType.forClass(E.class)
            .instantiate(
                NonParameterizedType.forClass(String.class),
                NonParameterizedType.forClass(Integer.class));
    // class F<T,S> extends E<S,T> {}
    Type intStrFType =
        GenericClassType.forClass(F.class)
            .instantiate(
                NonParameterizedType.forClass(Integer.class),
                NonParameterizedType.forClass(String.class));
    assertTrue(strIntEType.isAssignableFrom(intStrFType));
    Type strIntFType =
        GenericClassType.forClass(F.class)
            .instantiate(
                NonParameterizedType.forClass(String.class),
                NonParameterizedType.forClass(Integer.class));
    assertFalse(strIntEType.isAssignableFrom(strIntFType));
  }

  /** A non-generic class whose superclass is raw. */
  @SuppressWarnings("rawtypes")
  static class RawListSubclass extends ArrayList {
    /** The serial version UID. */
    private static final long serialVersionUID = 1L;
  }

  /** An unchecked conversion can follow a widening reference conversion (JLS section 5.2). */
  @Test
  public void testAssignabilityFromRawSupertype() {
    InstantiatedType stringList =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    Type rawSubclass = NonParameterizedType.forClass(RawListSubclass.class);
    Type rawArrayList = NonParameterizedType.forClass(ArrayList.class);

    assertTrue(stringList.isAssignableFrom(rawSubclass));
    assertTrue(stringList.isAssignableFrom(rawArrayList));
    // Unchecked conversion is not subtyping.
    assertFalse(rawSubclass.isSubtypeOfOrEqualTo(stringList));

    InstantiatedType stringSet =
        GenericClassType.forClass(Set.class).instantiate(JavaTypes.STRING_TYPE);
    assertFalse(stringSet.isAssignableFrom(rawSubclass));
  }

  /** A subclass of the raw type {@code OuterGeneric.Inner}. */
  @SuppressWarnings("rawtypes")
  static class RawInnerSubclass extends OuterGeneric.Inner {
    /**
     * Creates a RawInnerSubclass.
     *
     * @param outer the outer instance of the superclass
     */
    RawInnerSubclass(OuterGeneric outer) {
      outer.super();
    }
  }

  /**
   * An unchecked conversion applies to an inner class that declares no type parameters, if its
   * enclosing class is generic.
   */
  @Test
  public void testAssignabilityFromRawInnerClass() {
    ClassOrInterfaceType inner = ClassOrInterfaceType.forClass(OuterGeneric.Inner.class);
    List<TypeVariable> typeParameters = inner.getTypeParameters();
    Type innerOfString = inner.substitute(new Substitution(typeParameters, JavaTypes.STRING_TYPE));
    Type innerOfInteger =
        inner.substitute(
            new Substitution(typeParameters, NonParameterizedType.forClass(Integer.class)));
    Type rawInner = inner.getRawtype();
    Type rawInnerSubclass = ClassOrInterfaceType.forClass(RawInnerSubclass.class);

    assertTrue(innerOfString.isAssignableFrom(rawInner));
    assertTrue(innerOfString.isAssignableFrom(rawInnerSubclass));
    assertFalse(innerOfString.isAssignableFrom(innerOfInteger));
    // Unchecked conversion is not subtyping.
    assertFalse(rawInnerSubclass.isSubtypeOfOrEqualTo(innerOfString));
  }

  /** Every supertype of a raw type is erased, even a supertype of a non-generic supertype. */
  @Test
  public void testAssignabilityFromRawSubclassOfNonGenericClass() {
    Type outerOfInteger =
        GenericClassType.forClass(OuterGeneric.class)
            .instantiate(NonParameterizedType.forClass(Integer.class));
    Type rawSubclass = GenericClassType.forClass(GenericOuterSubclass.class).getRawtype();

    assertTrue(outerOfInteger.isAssignableFrom(rawSubclass));
    assertFalse(
        outerOfInteger.isAssignableFrom(ClassOrInterfaceType.forClass(OuterSubclass.class)));
  }

  @Test
  public void testNames() {
    Type strALType =
        GenericClassType.forClass(ArrayList.class)
            .instantiate(NonParameterizedType.forClass(String.class));
    assertEquals("java.util.ArrayList<java.lang.String>", strALType.getBinaryName());
  }

  @Test
  public void testCompareTo() {
    Type strALType =
        GenericClassType.forClass(ArrayList.class)
            .instantiate(NonParameterizedType.forClass(String.class));
    Type intALType =
        GenericClassType.forClass(ArrayList.class)
            .instantiate(NonParameterizedType.forClass(Integer.class));
    Type rawALType = NonParameterizedType.forClass(ArrayList.class);
    assertNotEquals(0, strALType.compareTo(intALType));
    assertNotEquals(0, strALType.compareTo(rawALType));
    assertEquals(
        Integer.signum(strALType.compareTo(intALType)),
        -Integer.signum(intALType.compareTo(strALType)));
    assertEquals(
        0,
        strALType.compareTo(
            GenericClassType.forClass(ArrayList.class)
                .instantiate(NonParameterizedType.forClass(String.class))));

    Set<Type> types = new TreeSet<>(Arrays.asList(strALType, intALType, rawALType));
    assertEquals(3, types.size());
  }

  @Test
  public void testInnerClass() {
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();

    // GenericWithInnerClass.StaticInnerClass stc;
    ClassOrInterfaceType staticInnerType =
        (ClassOrInterfaceType) Type.forClass(GenericWithInnerClass.StaticInnerClass.class);
    assertTrue(staticInnerType.isReferenceType());
    assertFalse(staticInnerType.isParameterized());
    assertFalse(staticInnerType.isGeneric());
    assertFalse(staticInnerType.isPrimitive());
    assertFalse(staticInnerType.isRawtype());
    assertEquals(
        "randoop.types.ExampleClassesForTests$GenericWithInnerClass$StaticInnerClass",
        staticInnerType.getBinaryName());
    assertEquals(
        "ExampleClassesForTests$GenericWithInnerClass$StaticInnerClass",
        staticInnerType.getUnqualifiedBinaryName());
    assertEquals(
        (List<TypeVariable>) new ArrayList<TypeVariable>(), staticInnerType.getTypeParameters());
    assertEquals(
        (List<TypeArgument>) new ArrayList<TypeArgument>(), staticInnerType.getTypeArguments());

    // ClassWithGenericInnerClass.GenericNestedClass<Integer> gnc2;
    ClassOrInterfaceType genericNestedTypeOfClass =
        (ClassOrInterfaceType) Type.forClass(ClassWithGenericInnerClass.GenericNestedClass.class);
    assertTrue(genericNestedTypeOfClass.isGeneric());
    assertFalse(genericNestedTypeOfClass.isParameterized());
    assertEquals(
        "randoop.types.ExampleClassesForTests$ClassWithGenericInnerClass$GenericNestedClass<T>",
        genericNestedTypeOfClass.getBinaryName());
    assertEquals(1, genericNestedTypeOfClass.getTypeParameters().size());
    Substitution substitution =
        new Substitution(genericNestedTypeOfClass.getTypeParameters(), integerType);
    ClassOrInterfaceType instantiatedGenericNestedClass =
        genericNestedTypeOfClass.substitute(substitution);
    assertEquals(
        "randoop.types.ExampleClassesForTests$ClassWithGenericInnerClass$GenericNestedClass<java.lang.Integer>",
        instantiatedGenericNestedClass.getBinaryName());
    substitution =
        new Substitution(
            genericNestedTypeOfClass.getTypeParameters(), (ReferenceType) JavaTypes.STRING_TYPE);
    ClassOrInterfaceType instantiatedGenericNestedClass2 =
        genericNestedTypeOfClass.substitute(substitution);
    assertEquals(instantiatedGenericNestedClass, instantiatedGenericNestedClass);
    assertNotEquals(instantiatedGenericNestedClass, instantiatedGenericNestedClass2);
    assertTrue(instantiatedGenericNestedClass.isInstantiationOf(genericNestedTypeOfClass));
    assertTrue(instantiatedGenericNestedClass2.isInstantiationOf(genericNestedTypeOfClass));
    assertFalse(instantiatedGenericNestedClass.isInstantiationOf(instantiatedGenericNestedClass2));

    // GenericWithInnerClass<Integer>.InnerClass ic;
    ClassOrInterfaceType innerType =
        (ClassOrInterfaceType) Type.forClass(GenericWithInnerClass.InnerClass.class);
    assertFalse(innerType.isParameterized());
    assertTrue(innerType.isGeneric());
    assertEquals(
        "randoop.types.ExampleClassesForTests$GenericWithInnerClass<T>$InnerClass",
        innerType.getBinaryName());
    assertEquals(1, innerType.getTypeParameters().size());
    substitution = new Substitution(innerType.getTypeParameters(), integerType);
    ClassOrInterfaceType instantiatedInnerType = innerType.substitute(substitution);
    assertEquals(
        "randoop.types.ExampleClassesForTests$GenericWithInnerClass<java.lang.Integer>$InnerClass",
        instantiatedInnerType.getBinaryName());
    substitution =
        new Substitution(innerType.getTypeParameters(), (ReferenceType) JavaTypes.STRING_TYPE);
    ClassOrInterfaceType instantiatedInnerType2 = innerType.substitute(substitution);
    assertEquals(instantiatedInnerType, instantiatedInnerType);
    assertTrue(instantiatedInnerType.isInstantiationOf(innerType));
    assertTrue(instantiatedInnerType2.isInstantiationOf(innerType));

    // GenericWithInnerClass<String>.GenericNestedClass<Integer> gnc;
    ClassOrInterfaceType genericNestedType =
        (ClassOrInterfaceType) Type.forClass(GenericWithInnerClass.GenericNestedClass.class);
    assertFalse(genericNestedType.isParameterized());
    assertTrue(genericNestedType.isGeneric());
    assertEquals(
        "randoop.types.ExampleClassesForTests$GenericWithInnerClass<T>$GenericNestedClass<S>",
        genericNestedType.getBinaryName());
    assertEquals(2, genericNestedType.getTypeParameters().size());
    substitution =
        new Substitution(genericNestedType.getTypeParameters(), JavaTypes.STRING_TYPE, integerType);
    ClassOrInterfaceType instantiatedGenericNestedType = genericNestedType.substitute(substitution);
    assertEquals(
        "randoop.types.ExampleClassesForTests$GenericWithInnerClass<java.lang.String>$GenericNestedClass<java.lang.Integer>",
        instantiatedGenericNestedType.getBinaryName());
    assertEquals(
        "ExampleClassesForTests$GenericWithInnerClass<java.lang.String>$GenericNestedClass<java.lang.Integer>",
        instantiatedGenericNestedType.getUnqualifiedBinaryName());
    assertEquals(
        "randoop.types.ExampleClassesForTests.GenericWithInnerClass.GenericNestedClass",
        instantiatedGenericNestedType.getCanonicalName());
    assertEquals(
        "randoop.types.ExampleClassesForTests$GenericWithInnerClass<java.lang.String>$GenericNestedClass<java.lang.Integer>",
        instantiatedGenericNestedType.getBinaryName());
    substitution =
        new Substitution(genericNestedType.getTypeParameters(), integerType, JavaTypes.STRING_TYPE);
    ClassOrInterfaceType instantiatedGenericNestedType2 =
        genericNestedType.substitute(substitution);
    assertEquals(instantiatedGenericNestedType, instantiatedGenericNestedType);
    assertNotEquals(instantiatedGenericNestedType, instantiatedGenericNestedType2);
    assertTrue(instantiatedGenericNestedType.isInstantiationOf(genericNestedType));
    assertTrue(instantiatedGenericNestedType2.isInstantiationOf(genericNestedType));

    ClassOrInterfaceType nonparamInnerClass =
        ClassOrInterfaceType.forClass(ClassWithInnerClass.InnerClass.class);
    ClassOrInterfaceType otherNonparamInnerClass =
        ClassOrInterfaceType.forClass(ClassWithInnerClass.OtherInnerClass.class);
    assertFalse(nonparamInnerClass.isParameterized());
    assertFalse(nonparamInnerClass.isGeneric());
    assertEquals(0, nonparamInnerClass.getTypeParameters().size());
    assertEquals(
        "ExampleClassesForTests$ClassWithInnerClass$InnerClass",
        nonparamInnerClass.getUnqualifiedBinaryName());
    assertEquals(
        "randoop.types.ExampleClassesForTests.ClassWithInnerClass.InnerClass",
        nonparamInnerClass.getCanonicalName());
    assertEquals(nonparamInnerClass, nonparamInnerClass);
    assertNotEquals(nonparamInnerClass, otherNonparamInnerClass);
    assertFalse(nonparamInnerClass.isInstantiationOf(otherNonparamInnerClass));
    assertTrue(nonparamInnerClass.isInstantiationOf(nonparamInnerClass));
  }

  /**
   * Test what happens when get type parameters for cases {@code Iterable<String>} {@code
   * Iterable<T>} {@code Iterable<? extends T>} {@code Iterable<? super T>} {@code Iterable<Cap of ?
   * extends T>} {@code Iterable<Cap of ? super T>} {@code Iterable<? extends Comparable<T>}
   */
  @Test
  public void testTypeParameters() {
    Class<?> c = ParameterInput.class;
    Method m;
    try {
      m =
          c.getMethod(
              "m",
              Iterable.class,
              Iterable.class,
              Iterable.class,
              Iterable.class,
              Iterable.class,
              Iterable.class);
    } catch (NoSuchMethodException e) {
      fail("failed to load method ParameterInput.m()");
      throw new Error("Unreachable");
    }
    for (java.lang.reflect.Type type : m.getGenericParameterTypes()) {
      ParameterizedType itType = InstantiatedType.forType(type);
      if (!itType.isGeneric()) {
        assertTrue(
            "non-generic should not have type parameters: " + itType,
            itType.getTypeParameters().isEmpty());
      } else {
        assertFalse(
            "generic should have type parameters: " + itType, itType.getTypeParameters().isEmpty());
        if (itType.hasWildcard()) {
          // the capture variable should have same type parameter as the original type
          ClassOrInterfaceType capType = itType.applyCaptureConversion();
          for (TypeVariable variable : capType.getTypeParameters()) {
            if (variable instanceof CaptureTypeVariable) {
              assertEquals(capType.getTypeParameters(), variable.getTypeParameters());
            } else if (variable instanceof ExplicitTypeVariable) {
              assertTrue(itType.getTypeParameters().contains(variable));
            } else {
              fail("capture type should only have either capture or explicit variable");
            }
          }
        }
      }
    }
  }

  /**
   * A class with a field whose type has the same type variable as both type arguments.
   *
   * @param <T> a type parameter
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class SameKeyAndValue<T> {
    /** A map whose keys and values have the same type. */
    Map<T, T> map;
  }

  /** A field of type {@code Map<String, Integer>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Map<String, Integer> stringToInteger;

  @Test
  public void testConflictingInstantiatingSubstitution() throws NoSuchFieldException {
    ReferenceType sameKeyAndValue =
        (ReferenceType)
            Type.forType(SameKeyAndValue.class.getDeclaredField("map").getGenericType());
    ReferenceType stringToIntegerType =
        (ReferenceType)
            Type.forType(
                ParameterizedTypeTest.class.getDeclaredField("stringToInteger").getGenericType());
    // T cannot be both String and Integer.
    assertNull(stringToIntegerType.getInstantiatingSubstitution(sameKeyAndValue));
    // T can be String.
    InstantiatedType stringToString =
        GenericClassType.forClass(Map.class)
            .instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    assertNotNull(stringToString.getInstantiatingSubstitution(sameKeyAndValue));
  }

  /**
   * The type arguments of an instantiation must bind each type variable consistently: {@code
   * Map<String, Integer>} is not an instantiation of {@code Map<T, T>}, but {@code Map<String,
   * String>} is.
   */
  @Test
  public void testConflictingIsInstantiationOf() throws NoSuchFieldException {
    ReferenceType sameKeyAndValue =
        (ReferenceType)
            Type.forType(SameKeyAndValue.class.getDeclaredField("map").getGenericType());
    ReferenceType stringToIntegerType =
        (ReferenceType)
            Type.forType(
                ParameterizedTypeTest.class.getDeclaredField("stringToInteger").getGenericType());
    // T cannot be both String and Integer.
    assertFalse(stringToIntegerType.isInstantiationOf(sameKeyAndValue));
    // T can be String.
    InstantiatedType stringToString =
        GenericClassType.forClass(Map.class)
            .instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    assertTrue(stringToString.isInstantiationOf(sameKeyAndValue));
  }

  /** A field whose type is a list of lists of integers. */
  @SuppressWarnings("unused")
  private static List<List<Integer>> listOfIntegerLists;

  /** A field whose type is a list of lists of strings. */
  @SuppressWarnings("unused")
  private static List<List<String>> listOfStringLists;

  /** A field whose type is a collection of numbers. */
  @SuppressWarnings("unused")
  private static Collection<? extends Number> numberCollection;

  /** A field whose type is a list of collections of numbers. */
  @SuppressWarnings("unused")
  private static List<? extends Collection<? extends Number>> listOfNumberCollections;

  /** A field whose type is a collection of supertypes of integers. */
  @SuppressWarnings("unused")
  private static Collection<? super Integer> integerSuperCollection;

  /** A field whose type is a list of unknown elements. */
  @SuppressWarnings("unused")
  private static List<?> unknownList;

  /** A field whose type is a collection of unknown elements. */
  @SuppressWarnings("unused")
  private static Collection<?> unknownCollection;

  /**
   * Returns the type of the given field of this class.
   *
   * @param fieldName the name of a field declared in this class
   * @return the type of the field
   */
  private static Type fieldType(String fieldName) {
    try {
      return Type.forType(ParameterizedTypeTest.class.getDeclaredField(fieldName).getGenericType());
    } catch (NoSuchFieldException e) {
      throw new Error(e);
    }
  }

  /**
   * Tests that subtyping applies type argument containment to a supertype of another class: {@code
   * List<Integer>} is a subtype of {@code Collection<? extends Number>}.
   */
  @Test
  public void testContainmentInMatchingSupertype() {
    InstantiatedType listOfInteger =
        GenericClassType.forClass(List.class)
            .instantiate(ClassOrInterfaceType.forClass(Integer.class));
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    Type collectionOfNumbers = fieldType("numberCollection");
    assertTrue(listOfInteger.isSubtypeOfOrEqualTo(collectionOfNumbers));
    assertFalse(listOfString.isSubtypeOfOrEqualTo(collectionOfNumbers));

    Type listOfNumberCollections = fieldType("listOfNumberCollections");
    assertTrue(fieldType("listOfIntegerLists").isSubtypeOfOrEqualTo(listOfNumberCollections));
    assertFalse(fieldType("listOfStringLists").isSubtypeOfOrEqualTo(listOfNumberCollections));
  }

  /**
   * Tests containment of wildcards with different kinds of bounds, in a supertype of another class:
   * {@code ? super Integer} does not contain {@code ?}, but {@code ?} contains {@code ? super
   * Integer}. So {@code List<?>} is not a subtype of {@code Collection<? super Integer>}, but
   * {@code List<Integer>} is.
   */
  @Test
  public void testMixedWildcardContainment() {
    InstantiatedType listOfInteger =
        GenericClassType.forClass(List.class)
            .instantiate(ClassOrInterfaceType.forClass(Integer.class));
    Type integerSuperCollection = fieldType("integerSuperCollection");
    assertTrue(listOfInteger.isSubtypeOfOrEqualTo(integerSuperCollection));
    assertFalse(fieldType("unknownList").isSubtypeOfOrEqualTo(integerSuperCollection));
    assertTrue(integerSuperCollection.isSubtypeOfOrEqualTo(fieldType("unknownCollection")));
  }

  /**
   * A generic class with a generic static nested class, whose type parameter {@code T} is not in
   * scope in the nested class.
   *
   * @param <T> a type parameter
   */
  static class GenericOuter<T> {
    /**
     * A generic static nested class.
     *
     * @param <U> a type parameter
     */
    static class StaticGeneric<U> {}
  }

  @Test
  public void testStaticNestedNames() {
    ClassOrInterfaceType genericForm =
        ClassOrInterfaceType.forClass(GenericOuter.StaticGeneric.class);
    ClassOrInterfaceType instantiated =
        genericForm.substitute(
            new Substitution(genericForm.getTypeParameters(), JavaTypes.STRING_TYPE));
    assertEquals(
        "randoop.types.ParameterizedTypeTest$GenericOuter$StaticGeneric<java.lang.String>",
        instantiated.getBinaryName());
    assertEquals(
        "ParameterizedTypeTest$GenericOuter$StaticGeneric<java.lang.String>",
        instantiated.getUnqualifiedBinaryName());
  }

  /**
   * A fixed type argument of a goal type must equal the corresponding type argument: {@code
   * Map<String, Integer>} does not instantiate {@code Map<K, Long>}, but {@code Map<String, Long>}
   * does.
   */
  @Test
  public void testFixedTypeArgumentInstantiatingSubstitution() {
    GenericClassType mapType = GenericClassType.forClass(Map.class);
    TypeVariable keyParameter = mapType.getTypeParameters().get(0);
    ReferenceType integerType = (ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = (ReferenceType) JavaTypes.LONG_TYPE.toBoxedPrimitive();
    // Map<K, Long>
    InstantiatedType goalType = mapType.instantiate(keyParameter, longType);
    assertTrue(goalType.isGeneric());

    assertNull(
        mapType
            .instantiate(JavaTypes.STRING_TYPE, integerType)
            .getInstantiatingSubstitution(goalType));
    Substitution substitution =
        mapType.instantiate(JavaTypes.STRING_TYPE, longType).getInstantiatingSubstitution(goalType);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(keyParameter));
  }

  /** A field of type {@code List<List<?>>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private List<List<?>> listOfUnboundedLists;

  /** A field of type {@code List<? extends List<? super String>>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private List<? extends List<? super String>> listOfSuperStringLists;

  /** A field of type {@code List<?>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private List<?> unboundedList;

  /** A field of type {@code List<? super String>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private List<? super String> superStringList;

  /** {@code ? super String} does not contain {@code ?}, but {@code ?} contains it (JLS 4.5.1). */
  @Test
  public void testLowerBoundedWildcardDoesNotContainUnbounded() {
    Type unbounded = fieldType("unboundedList");
    Type superString = fieldType("superStringList");
    assertFalse(unbounded.isSubtypeOfOrEqualTo(superString));
    assertTrue(superString.isSubtypeOfOrEqualTo(unbounded));

    Type target = fieldType("listOfSuperStringLists");
    assertFalse(fieldType("listOfUnboundedLists").isSubtypeOfOrEqualTo(target));
    assertTrue(fieldType("listOfStringLists").isSubtypeOfOrEqualTo(target));
  }

  /** Fields whose types have wildcard type arguments with different bound directions. */
  @SuppressWarnings("unused")
  private static class WildcardFields {
    /** A list with an unbounded wildcard. */
    List<?> unbounded;

    /** A list with a lower-bounded wildcard. */
    List<? super String> superString;

    /** A list with a lower-bounded wildcard whose bound is a subtype of {@code Number}. */
    List<? super Integer> superInteger;

    /** A list with an upper-bounded wildcard. */
    List<? extends Number> extendsNumber;

    /** A list with an upper-bounded wildcard whose bound is a subtype of {@code Number}. */
    List<? extends Integer> extendsInteger;

    /** A list with a lower-bounded wildcard whose bound is a supertype of {@code Integer}. */
    List<? super Number> superNumber;
  }

  /**
   * Returns the type of the given field of {@link WildcardFields}.
   *
   * @param name the field name
   * @return the type of the field
   */
  private static ParameterizedType wildcardFieldType(String name) {
    try {
      return ParameterizedType.forType(
          WildcardFields.class.getDeclaredField(name).getGenericType());
    } catch (NoSuchFieldException e) {
      throw new Error(e);
    }
  }

  /**
   * Returns the type argument of the type of the given field of {@link WildcardFields}.
   *
   * @param name the field name
   * @return the type argument of the type of the field
   */
  private static TypeArgument wildcardFieldArgument(String name) {
    return wildcardFieldType(name).getTypeArguments().get(0);
  }

  /** Tests containment between upper-bounded and lower-bounded wildcards (JLS 4.5.1). */
  @Test
  public void testMixedDirectionWildcardContainment() {
    TypeArgument unbounded = wildcardFieldArgument("unbounded");
    TypeArgument superString = wildcardFieldArgument("superString");
    TypeArgument extendsNumber = wildcardFieldArgument("extendsNumber");
    Substitution substitution = Substitution.EMPTY;

    // Every wildcard contains itself.
    assertTrue(Subtyping.contains(unbounded, unbounded, substitution));
    assertTrue(Subtyping.contains(superString, superString, substitution));
    assertTrue(Subtyping.contains(extendsNumber, extendsNumber, substitution));
    // `?` contains `? super String` and `? extends Number`.
    assertTrue(Subtyping.contains(unbounded, superString, substitution));
    assertTrue(Subtyping.contains(unbounded, extendsNumber, substitution));
    // `? super String` does not contain `?` or `? extends Number`.
    assertFalse(Subtyping.contains(superString, unbounded, substitution));
    assertFalse(Subtyping.contains(superString, extendsNumber, substitution));
    // `? extends Number` does not contain `?` or `? super String`.
    assertFalse(Subtyping.contains(extendsNumber, unbounded, substitution));
    assertFalse(Subtyping.contains(extendsNumber, superString, substitution));
    // `? extends Number` does not contain `? super Integer`, though Integer is a subtype of Number:
    // `? super Integer` permits Object.  Comparing only the bound types would not reveal that.
    assertFalse(
        Subtyping.contains(extendsNumber, wildcardFieldArgument("superInteger"), substitution));
  }

  /** Tests containment between wildcards whose bounds have the same direction (JLS 4.5.1). */
  @Test
  public void testSameDirectionWildcardContainment() {
    TypeArgument extendsNumber = wildcardFieldArgument("extendsNumber");
    TypeArgument extendsInteger = wildcardFieldArgument("extendsInteger");
    TypeArgument superInteger = wildcardFieldArgument("superInteger");
    TypeArgument superNumber = wildcardFieldArgument("superNumber");
    Substitution substitution = Substitution.EMPTY;

    // `? extends Number` contains `? extends Integer`, because Integer <: Number, but not the
    // reverse.
    assertTrue(Subtyping.contains(extendsNumber, extendsInteger, substitution));
    assertFalse(Subtyping.contains(extendsInteger, extendsNumber, substitution));
    // `? super Integer` contains `? super Number`, because Integer <: Number, but not the reverse.
    assertTrue(Subtyping.contains(superInteger, superNumber, substitution));
    assertFalse(Subtyping.contains(superNumber, superInteger, substitution));
  }

  /**
   * A generic class with a generic inner class whose type parameter has a bound.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class OuterOfBoundedInner<T> {
    /**
     * An inner class whose type parameter has a bound.
     *
     * @param <U> the type parameter
     */
    class Inner<U extends Number> {}
  }

  /**
   * Instantiating a member class checks each type argument against the bound of its own type
   * parameter. The type arguments of the enclosing class come first.
   */
  @Test
  public void testInstantiateMemberClassChecksMatchingBounds() {
    GenericClassType innerType =
        (GenericClassType) ClassOrInterfaceType.forClass(OuterOfBoundedInner.Inner.class);
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    InstantiatedType instantiated = innerType.instantiate(JavaTypes.STRING_TYPE, integerType);
    assertEquals(
        GenericClassType.forClass(OuterOfBoundedInner.class).instantiate(JavaTypes.STRING_TYPE),
        instantiated.enclosingType);
    try {
      innerType.instantiate(integerType, JavaTypes.STRING_TYPE);
      fail("String is not within the bound of U");
    } catch (IllegalArgumentException e) {
      // expected
    }
  }

  /**
   * A class with a field whose type has a wildcard whose bound is a type variable.
   *
   * @param <T> a type parameter
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class WildcardComparator<T> {
    /** A comparator of {@code T} or of a supertype of {@code T}. */
    Comparator<? super T> comparator;
  }

  /** A field whose type has a wildcard whose bound is a member class. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Comparator<? super Map.Entry<String, String>> entryComparator;

  /**
   * The fully-qualified name of a type with a wildcard uses the fully-qualified name of the
   * wildcard's bound, so a member class in the bound is written {@code Map.Entry}, not {@code
   * Map$Entry}.
   */
  @Test
  public void testWildcardBoundFqName() throws NoSuchFieldException {
    String expected =
        "java.util.Comparator<? super java.util.Map.Entry<java.lang.String,java.lang.String>>";

    Type entryComparatorType =
        Type.forType(
            ParameterizedTypeTest.class.getDeclaredField("entryComparator").getGenericType());
    assertEquals(expected, entryComparatorType.getFqName());

    // Comparator<? super T>, with T instantiated as Map.Entry<String, String>.
    ReferenceType genericComparatorType =
        (ReferenceType)
            Type.forType(WildcardComparator.class.getDeclaredField("comparator").getGenericType());
    InstantiatedType entryType =
        GenericClassType.forClass(Map.Entry.class)
            .instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    Substitution substitution =
        new Substitution(genericComparatorType.getTypeParameters(), entryType);
    assertEquals(expected, genericComparatorType.substitute(substitution).getFqName());
  }
}
