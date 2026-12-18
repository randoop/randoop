package randoop.types;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/**
 * Tests subtyping between parameterized types whose type arguments are wildcards, which uses the
 * containment relation of <a
 * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.5.1">JLS section
 * 4.5.1</a>.
 */
public class WildcardContainmentTest {

  /**
   * A generic class whose type parameter has a bound.
   *
   * @param <T> the type parameter
   */
  public static class NumberBox<T extends Number> {}

  /**
   * A generic class whose supertype has a nested type argument that mentions the type parameter.
   *
   * @param <T> the type parameter
   */
  public static class Nested<T> extends ArrayList<List<T>> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261109;
  }

  /**
   * A generic class whose type parameter has an intersection bound.
   *
   * @param <T> the type parameter
   */
  public static class IntersectionBox<T extends Number & Runnable> {}

  /**
   * A generic class with generic member classes.
   *
   * @param <T> the type parameter
   */
  public static class Outer<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    public class Inner1<U> {}

    /**
     * Another generic member class.
     *
     * @param <U> the type parameter
     */
    public class Inner2<U> {}

    /**
     * A generic member class whose type parameter has a bound.
     *
     * @param <U> the type parameter
     */
    public class NumberInner<U extends Number> {}
  }

  /**
   * A generic subclass of {@code ArrayList}.
   *
   * @param <X> the type parameter
   */
  public static class Child<X> extends ArrayList<X> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261110;
  }

  /** A field of type {@code Outer<String>.Inner1<Integer>}. */
  public Outer<String>.Inner1<Integer> inner1;

  /** A field of type {@code Outer<String>.Inner2<Integer>}. */
  public Outer<String>.Inner2<Integer> inner2;

  /** A field of type {@code Outer<String>.NumberInner<?>}. */
  public Outer<String>.NumberInner<?> numberInnerQ;

  /** A field of type {@code Outer<String>.NumberInner<? extends Number>}. */
  public Outer<String>.NumberInner<? extends Number> numberInnerExtendsNumber;

  /** A field of type {@code ArrayList<?>}. */
  public ArrayList<?> arrayListQ;

  /**
   * Returns {@code Child<? extends T[]>}, whose wildcard has a lazy bound.
   *
   * @param <T> the type parameter
   * @return null
   */
  public <T> Child<? extends T[]> childExtendsArray() {
    return null;
  }

  /**
   * Returns {@code List<? extends U>}, where the bound of {@code U} is an unbounded type variable.
   *
   * @param <T> an unbounded type parameter
   * @param <U> a type parameter whose bound is {@code T}
   * @return null
   */
  public <T, U extends T> List<? extends U> listExtendsUnboundedVariable() {
    return null;
  }

  /**
   * Returns {@code List<U>}, where the bound of {@code U} is an unbounded type variable.
   *
   * @param <T> an unbounded type parameter
   * @param <U> a type parameter whose bound is {@code T}
   * @return null
   */
  public <T, U extends T> List<U> listUnboundedVariable() {
    return null;
  }

  /**
   * Returns {@code List<? extends U>}, where the bound of {@code U} is a type variable whose bound
   * is {@code Integer}.
   *
   * @param <T> a type parameter whose bound is {@code Integer}
   * @param <U> a type parameter whose bound is {@code T}
   * @return null
   */
  public <T extends Integer, U extends T> List<? extends U> listExtendsIntegerVariable() {
    return null;
  }

  /**
   * Returns {@code List<U>}, where the bound of {@code U} is a type variable whose bound is {@code
   * Integer}.
   *
   * @param <T> a type parameter whose bound is {@code Integer}
   * @param <U> a type parameter whose bound is {@code T}
   * @return null
   */
  public <T extends Integer, U extends T> List<U> listIntegerVariable() {
    return null;
  }

  /**
   * Returns {@code List<T>}, where the bounds of {@code T} and {@code U} refer to each other.
   *
   * @param <T> a type parameter whose bound is {@code Comparable<U>}
   * @param <U> a type parameter whose bound is {@code Comparable<T>}
   * @return null
   */
  public <T extends Comparable<U>, U extends Comparable<T>> List<T> listMutuallyRecursive() {
    return null;
  }

  /**
   * A generic interface that extends {@code Runnable}.
   *
   * @param <X> the type parameter
   */
  public interface Left<X> extends Runnable {}

  /**
   * A generic interface that extends {@code Runnable}.
   *
   * @param <X> the type parameter
   */
  public interface Right<X> extends Runnable {}

  /**
   * Returns {@code List<T>}, where {@code T} has an intersection bound whose members are generic in
   * {@code T}.
   *
   * @param <T> a type parameter whose bound is {@code Left<T> & Right<T>}
   * @return null
   */
  public <T extends Left<T> & Right<T>> List<T> listLazyIntersection() {
    return null;
  }

  /** A field of type {@code List<? extends Comparable<?>>}. */
  public List<? extends Comparable<?>> listExtendsComparableQ;

  /** A field of type {@code List<? extends Runnable>}. */
  public List<? extends Runnable> listExtendsRunnable;

  /** A field of type {@code List<Integer>}. */
  public List<Integer> listInteger;

  /** A field of type {@code List<Number>}. */
  public List<Number> listNumber;

  /** A field of type {@code List<Object>}. */
  public List<Object> listObject;

  /** A field of type {@code List<?>}. */
  public List<?> listQ;

  /** A field of type {@code List<? extends Number>}. */
  public List<? extends Number> listExtendsNumber;

  /** A field of type {@code List<? extends Integer>}. */
  public List<? extends Integer> listExtendsInteger;

  /** A field of type {@code List<? super Integer>}. */
  public List<? super Integer> listSuperInteger;

  /** A field of type {@code List<? super Number>}. */
  public List<? super Number> listSuperNumber;

  /** A field of type {@code List<List<Integer>>}. */
  public List<List<Integer>> listListInteger;

  /** A field of type {@code List<List<?>>}. */
  public List<List<?>> listListQ;

  /** A field of type {@code Nested<?>}. */
  public Nested<?> nestedQ;

  /** A field of type {@code Nested<Integer>}. */
  public Nested<Integer> nestedInteger;

  /** A field of type {@code ArrayList<Integer>}. */
  public ArrayList<Integer> arrayListInteger;

  /** A field of type {@code Collection<?>}. */
  public Collection<?> collectionQ;

  /** A field of type {@code Collection<? extends Number>}. */
  public Collection<? extends Number> collectionExtendsNumber;

  /** A field of type {@code Collection<String>}. */
  public Collection<String> collectionString;

  /** A field of type {@code List<String[]>}. */
  public List<String[]> listStringArray;

  /** A field of type {@code List<Object[]>}. */
  public List<Object[]> listObjectArray;

  /** A field of type {@code List<? extends String[]>}. */
  public List<? extends String[]> listExtendsStringArray;

  /** A field of type {@code List<? extends Object[]>}. */
  public List<? extends Object[]> listExtendsObjectArray;

  /** A field of type {@code List<? super String[]>}. */
  public List<? super String[]> listSuperStringArray;

  /** A field of type {@code Enum<?>}. */
  public Enum<?> enumQ;

  /** A field of type {@code Enum<? extends Enum<?>>}. */
  public Enum<? extends Enum<?>> enumExtendsEnumQ;

  /** A field of type {@code IntersectionBox<?>}. */
  public IntersectionBox<?> intersectionBoxQ;

  /** A field of type {@code IntersectionBox<? extends Number>}. */
  public IntersectionBox<? extends Number> intersectionBoxExtendsNumber;

  /** A field of type {@code NumberBox<?>}. */
  public NumberBox<?> numberBoxQ;

  /** A field of type {@code NumberBox<? extends Number>}. */
  public NumberBox<? extends Number> numberBoxExtendsNumber;

  /**
   * Returns the type of the field of this class named {@code fieldName}.
   *
   * @param fieldName the name of a field of this class
   * @return the type of the field
   */
  private static Type type(String fieldName) {
    try {
      return Type.forType(WildcardContainmentTest.class.getField(fieldName).getGenericType());
    } catch (NoSuchFieldException e) {
      throw new Error(e);
    }
  }

  /**
   * Returns true if the type of one field is a subtype of the type of another field.
   *
   * @param subField the name of a field of this class, whose type is the possible subtype
   * @param superField the name of a field of this class, whose type is the possible supertype
   * @return true if the type of {@code subField} is a subtype of the type of {@code superField}
   */
  private static boolean isSubtype(String subField, String superField) {
    return type(subField).isSubtypeOfOrEqualTo(type(superField));
  }

  /**
   * Returns the first type argument of the type of the field of this class that has the given name.
   *
   * @param fieldName the name of a field of this class, whose type is parameterized
   * @return the first type argument of the type of the field
   */
  private static TypeArgument argument(String fieldName) {
    return ((InstantiatedType) type(fieldName)).getTypeArguments().get(0);
  }

  /**
   * Returns true if the first type argument of the type of one field contains the first type
   * argument of the type of another field.
   *
   * @param containingField the name of the field whose type argument is the possible container
   * @param containedField the name of the field whose type argument is possibly contained
   * @return true if the type argument of {@code containingField} contains that of {@code
   *     containedField}
   */
  private static boolean contains(String containingField, String containedField) {
    return argument(containingField).contains(argument(containedField));
  }

  /**
   * Returns the return type of the method of this class named {@code methodName}.
   *
   * @param methodName the name of a method of this class that has no parameters
   * @return the return type of the method
   */
  private static Type returnType(String methodName) {
    try {
      return Type.forType(
          WildcardContainmentTest.class.getMethod(methodName).getGenericReturnType());
    } catch (NoSuchMethodException e) {
      throw new Error(e);
    }
  }

  @Test
  public void typeArgumentInWildcardTest() {
    assertTrue(isSubtype("listInteger", "listQ"));
    assertTrue(isSubtype("listInteger", "listExtendsNumber"));
    assertTrue(isSubtype("listInteger", "listSuperInteger"));
    assertTrue(isSubtype("listNumber", "listSuperInteger"));
    assertTrue(isSubtype("listObject", "listSuperNumber"));
    assertFalse(isSubtype("listObject", "listExtendsNumber"));
    assertFalse(isSubtype("listInteger", "listSuperNumber"));
    assertFalse(isSubtype("listInteger", "listNumber"));
  }

  @Test
  public void wildcardInWildcardTest() {
    assertTrue(isSubtype("listQ", "listQ"));
    assertTrue(isSubtype("listExtendsInteger", "listExtendsNumber"));
    assertTrue(isSubtype("listExtendsNumber", "listQ"));
    assertTrue(isSubtype("listSuperInteger", "listQ"));
    assertTrue(isSubtype("listSuperNumber", "listSuperInteger"));
    assertFalse(isSubtype("listSuperInteger", "listSuperNumber"));
    assertFalse(isSubtype("listQ", "listExtendsNumber"));
    assertFalse(isSubtype("listQ", "listSuperInteger"));
    assertFalse(isSubtype("listExtendsNumber", "listExtendsInteger"));
    assertFalse(isSubtype("listExtendsInteger", "listInteger"));
  }

  @Test
  public void nestedTypeArgumentTest() {
    // A type argument that is not a wildcard contains only itself.
    assertFalse(isSubtype("listListInteger", "listListQ"));
    assertTrue(isSubtype("listListQ", "listListQ"));
  }

  @Test
  public void directContainmentTest() {
    // A concrete type argument contains only itself.
    assertTrue(contains("listInteger", "listInteger"));
    assertFalse(contains("listInteger", "listNumber"));
    assertFalse(contains("listInteger", "listExtendsInteger"));
    // An upper-bounded wildcard contains the subtypes of its bound.
    assertTrue(contains("listExtendsNumber", "listInteger"));
    assertTrue(contains("listExtendsNumber", "listNumber"));
    assertFalse(contains("listExtendsNumber", "listObject"));
    assertTrue(contains("listQ", "listObject"));
    assertTrue(contains("listExtendsNumber", "listExtendsInteger"));
    assertTrue(contains("listExtendsNumber", "listExtendsNumber"));
    // A lower-bounded wildcard contains the supertypes of its bound.
    assertTrue(contains("listSuperInteger", "listInteger"));
    assertTrue(contains("listSuperInteger", "listNumber"));
    assertTrue(contains("listSuperInteger", "listObject"));
    assertFalse(contains("listSuperNumber", "listInteger"));
    assertTrue(contains("listSuperInteger", "listSuperNumber"));
    assertFalse(contains("listSuperNumber", "listSuperInteger"));
  }

  @Test
  public void nestedSupertypeArgumentTest() {
    assertTrue(isSubtype("nestedInteger", "listListInteger"));
    // The supertype of Nested<?> is List<List<CAP#1>>, which is not a subtype of List<List<?>>.
    assertFalse(isSubtype("nestedQ", "listListQ"));
  }

  @Test
  public void supertypeTest() {
    assertTrue(isSubtype("arrayListInteger", "collectionQ"));
    assertTrue(isSubtype("arrayListInteger", "collectionExtendsNumber"));
    assertFalse(isSubtype("arrayListInteger", "collectionString"));
  }

  /**
   * A method whose parameters are lower-bounded wildcards with type-variable bounds.
   *
   * @param <T> a type parameter
   * @param <U> a type parameter that is a subtype of T
   * @param superT a list whose type argument is {@code ? super T}
   * @param superU a list whose type argument is {@code ? super U}
   */
  public static <T, U extends T> void superVariables(
      List<? super T> superT, List<? super U> superU) {}

  @Test
  public void lowerBoundTypeVariableTest() throws NoSuchMethodException {
    java.lang.reflect.Type[] parameterTypes =
        WildcardContainmentTest.class
            .getMethod("superVariables", List.class, List.class)
            .getGenericParameterTypes();
    Type superT = Type.forType(parameterTypes[0]);
    Type superU = Type.forType(parameterTypes[1]);
    // The capture of `? super T` has lower bound T, and U is a subtype of T.
    assertTrue(superT.isSubtypeOfOrEqualTo(superU));
    assertTrue(superT.isSubtypeOfOrEqualTo(superT));
    assertFalse(superU.isSubtypeOfOrEqualTo(superT));
  }

  @Test
  public void distinctMemberClassTest() {
    assertFalse(isSubtype("inner1", "inner2"));
    assertFalse(isSubtype("inner2", "inner1"));
    assertTrue(isSubtype("inner1", "inner1"));
  }

  @Test
  public void lazyBoundTest() throws NoSuchMethodException {
    Type childExtendsArray =
        Type.forType(
            WildcardContainmentTest.class.getMethod("childExtendsArray").getGenericReturnType());
    assertTrue(childExtendsArray.isSubtypeOfOrEqualTo(type("arrayListQ")));
  }

  /**
   * A method whose type parameter has a recursive bound.
   *
   * @param <T> a type parameter with a recursive bound
   */
  public static <T extends Comparable<T>> void recursiveBound() {}

  /**
   * Returns a wildcard argument whose bound is a {@link LazyReferenceBound}, as a substitution
   * creates for a bound type that contains a type variable.
   *
   * @param boundType the type of the bound
   * @param hasUpperBound true if the wildcard has an upper bound ({@code ? extends}), false if it
   *     has a lower bound ({@code ? super})
   * @return the wildcard argument
   */
  private static WildcardArgument lazyWildcard(ReferenceType boundType, boolean hasUpperBound) {
    return new WildcardArgument(new WildcardType(new LazyReferenceBound(boundType), hasUpperBound));
  }

  @Test(timeout = 10000)
  public void lazyBoundContainmentTest() throws NoSuchMethodException {
    TypeVariable t =
        TypeVariable.forType(
            WildcardContainmentTest.class.getMethod("recursiveBound").getTypeParameters()[0]);
    ReferenceType listT = GenericClassType.forClass(List.class).instantiate(t);
    ReferenceType arrayListT = JDKTypes.ARRAY_LIST_TYPE.instantiate(t);
    WildcardArgument extendsListT = lazyWildcard(listT, true);
    WildcardArgument extendsArrayListT = lazyWildcard(arrayListT, true);
    WildcardArgument superListT = lazyWildcard(listT, false);
    WildcardArgument superArrayListT = lazyWildcard(arrayListT, false);
    // ArrayList<T> is a subtype of List<T>.
    assertTrue(extendsListT.contains(extendsArrayListT));
    assertFalse(extendsArrayListT.contains(extendsListT));
    assertTrue(superArrayListT.contains(superListT));
    assertFalse(superListT.contains(superArrayListT));
  }

  @Test
  public void captureConversionTest() {
    // The capture variable of NumberBox<?> has upper bound Number, from the type parameter.
    assertTrue(isSubtype("numberBoxQ", "numberBoxExtendsNumber"));
    assertTrue(isSubtype("numberBoxExtendsNumber", "numberBoxQ"));
  }

  @Test
  public void memberClassCaptureConversionTest() {
    // The capture variable of Outer<String>.NumberInner<?> has upper bound Number, from the type
    // parameter of the member class.
    assertTrue(isSubtype("numberInnerQ", "numberInnerExtendsNumber"));
    assertTrue(isSubtype("numberInnerExtendsNumber", "numberInnerQ"));
  }

  @Test
  public void recursiveBoundCaptureTest() {
    // The capture variable C of Enum<?> has upper bound Enum<C>, which is a subtype of Enum<?>.
    assertTrue(isSubtype("enumQ", "enumExtendsEnumQ"));
  }

  @Test
  public void intersectionBoundCaptureTest() {
    // The capture variable of IntersectionBox<?> has upper bound Number & Runnable.
    assertTrue(isSubtype("intersectionBoxQ", "intersectionBoxExtendsNumber"));
  }

  @Test
  public void typeVariableBoundTest() {
    Type listExtendsNumber = type("listExtendsNumber");
    // U extends T, where T is unbounded:  U is not a subtype of Number.
    assertFalse(returnType("listExtendsUnboundedVariable").isSubtypeOfOrEqualTo(listExtendsNumber));
    assertFalse(returnType("listUnboundedVariable").isSubtypeOfOrEqualTo(listExtendsNumber));
    // U extends T, where T extends Integer:  U is a subtype of Number.
    assertTrue(returnType("listExtendsIntegerVariable").isSubtypeOfOrEqualTo(listExtendsNumber));
    assertTrue(returnType("listIntegerVariable").isSubtypeOfOrEqualTo(listExtendsNumber));
  }

  @Test
  public void mutuallyRecursiveBoundTest() {
    // T extends Comparable<U>, where U extends Comparable<T>:  T is a subtype of Comparable<?>.
    assertTrue(
        returnType("listMutuallyRecursive").isSubtypeOfOrEqualTo(type("listExtendsComparableQ")));
    assertFalse(
        returnType("listMutuallyRecursive").isSubtypeOfOrEqualTo(type("listExtendsNumber")));
  }

  @Test
  public void lazyIntersectionBoundTest() {
    // T extends Left<T> & Right<T>, both of which extend Runnable:  T is a subtype of Runnable.
    assertTrue(
        returnType("listLazyIntersection").isSubtypeOfOrEqualTo(type("listExtendsRunnable")));
    assertFalse(returnType("listLazyIntersection").isSubtypeOfOrEqualTo(type("listExtendsNumber")));
  }

  @Test
  public void rawTypeArgumentTest() {
    // A raw type is not the same type as the generic form of its class.
    ReferenceArgument genericForm =
        ReferenceArgument.forType(GenericClassType.forClass(List.class));
    ReferenceArgument raw = ReferenceArgument.forType(ClassOrInterfaceType.forType(List.class));
    assertTrue(genericForm.contains(genericForm));
    assertTrue(raw.contains(raw));
    assertFalse(genericForm.contains(raw));
    assertFalse(raw.contains(genericForm));
  }

  @Test
  public void arrayBoundTest() {
    assertTrue(isSubtype("listStringArray", "listExtendsStringArray"));
    assertTrue(isSubtype("listStringArray", "listExtendsObjectArray"));
    assertTrue(isSubtype("listStringArray", "listSuperStringArray"));
    assertTrue(isSubtype("listObjectArray", "listSuperStringArray"));
    assertTrue(isSubtype("listExtendsStringArray", "listExtendsObjectArray"));
    assertFalse(isSubtype("listObjectArray", "listExtendsStringArray"));
    assertFalse(isSubtype("listExtendsObjectArray", "listExtendsStringArray"));
  }

  /**
   * A generic class with two type parameters.
   *
   * @param <X> the first type parameter
   * @param <Y> the second type parameter
   */
  @SuppressWarnings("unused")
  public static class Base<X, Y> {}

  /**
   * A generic class whose supertype has a nested type argument that mentions a type parameter.
   *
   * @param <P> the type parameter that occurs in a nested type argument of the supertype
   * @param <Q> the type parameter that is a type argument of the supertype
   */
  public static class Pair<P, Q> extends Base<List<P>, Q> {}

  /**
   * A class whose second type parameter is an unknown when only the first is instantiated.
   *
   * @param <A> the type parameter that is instantiated
   * @param <B> the type parameter that is an unknown
   */
  @SuppressWarnings("unused")
  public static class UnknownHolder<A, B> {
    /** A list whose wildcard has a lower bound that mentions {@code B}. */
    List<? super Pair<?, B>> superPair;
  }

  /** A field whose first type argument has a wildcard type argument. */
  @SuppressWarnings("unused")
  public static Base<List<?>, String> nestedWildcardBase;

  /** A field whose first type argument is a wildcard. */
  @SuppressWarnings("unused")
  public static Base<? extends List<?>, String> wildcardBase;

  /**
   * Containment with an unknown in a wildcard's lower bound captures the bound type before finding
   * its supertype. The supertype of {@code Pair<?, B>} is {@code Base<List<CAP>, B>}, which no
   * choice of {@code B} makes a subtype of {@code Base<List<?>, String>}.
   */
  @Test
  public void unknownInLowerBoundCapturesBeforeSupertypeSearchTest() throws Exception {
    List<TypeVariable> holderParameters =
        GenericClassType.forClass(UnknownHolder.class).getTypeParameters();
    // B is an unknown, because the substitution instantiates its sibling A.
    Substitution substitution =
        new Substitution(holderParameters.get(0), JavaTypes.STRING_TYPE)
            .extendWithIdentity(Collections.singletonList(holderParameters.get(1)));
    InstantiatedType superPairList =
        (InstantiatedType)
            Type.forType(UnknownHolder.class.getDeclaredField("superPair").getGenericType());
    TypeArgument superPair = superPairList.getTypeArguments().get(0);
    TypeArgument nestedWildcard =
        TypeArgument.forType(
            WildcardContainmentTest.class.getDeclaredField("nestedWildcardBase").getGenericType());
    TypeArgument wildcard =
        TypeArgument.forType(
            WildcardContainmentTest.class.getDeclaredField("wildcardBase").getGenericType());
    assertFalse(Subtyping.contains(superPair, nestedWildcard, substitution));
    // With B := String, Pair<?, String> is a subtype of Base<? extends List<?>, String>.
    assertTrue(Subtyping.contains(superPair, wildcard, substitution));
  }

  /**
   * A class whose first type parameter is an unknown when only the second is instantiated.
   *
   * @param <X> the type parameter that is an unknown
   * @param <S> the type parameter that is instantiated
   */
  @SuppressWarnings("unused")
  public static class SiblingHolder<X, S> {
    /** A list whose wildcard has a lower bound with a wildcard bounded by {@code X}. */
    List<? super ArrayList<? extends X>> superArrayListOfX;

    /** A list whose wildcard has the lower bound {@code X}. */
    List<? super X> superX;
  }

  /** A field whose type is a list with an upper-bounded wildcard. */
  @SuppressWarnings("unused")
  public static List<? extends String> extendsStringList;

  /** A field whose type is a list of strings. */
  @SuppressWarnings("unused")
  public static List<String> stringList;

  /** A field whose type is a list with a wildcard bounded below by {@code String}. */
  @SuppressWarnings("unused")
  public static List<? super String> superStringList;

  /** A field whose type is a list with a wildcard bounded below by {@code Object}. */
  @SuppressWarnings("unused")
  public static List<? super Object> superObjectList;

  /**
   * Returns the substitution that instantiates the second type parameter of {@link SiblingHolder},
   * so that the first one, {@code X}, is an unknown.
   *
   * @return a substitution in which {@code X} is an unknown
   */
  private static Substitution unknownXSubstitution() {
    List<TypeVariable> holderParameters =
        GenericClassType.forClass(SiblingHolder.class).getTypeParameters();
    return new Substitution(holderParameters.get(1), JavaTypes.STRING_TYPE)
        .extendWithIdentity(Collections.singletonList(holderParameters.get(0)));
  }

  /**
   * Containment with an unknown in the bound of a wildcard that a supertype forwards unchanged. The
   * supertype of {@code ArrayList<? extends X>} is {@code List<? extends X>}, which contains {@code
   * List<? extends String>} by choosing {@code String} for {@code X}; so {@code ? super ArrayList<?
   * extends X>} contains {@code List<? extends String>}. The capture of {@code ArrayList<? extends
   * X>}, whose supertype is {@code List<CAP>}, does not show that. No choice of {@code X} makes
   * {@code ? super ArrayList<? extends X>} contain {@code List<String>}.
   */
  @Test
  public void unknownInForwardedWildcardBoundTest() throws Exception {
    Substitution substitution = unknownXSubstitution();
    TypeArgument superArrayListOfX =
        ((InstantiatedType)
                Type.forType(
                    SiblingHolder.class.getDeclaredField("superArrayListOfX").getGenericType()))
            .getTypeArguments()
            .get(0);
    TypeArgument extendsString =
        TypeArgument.forType(
            WildcardContainmentTest.class.getDeclaredField("extendsStringList").getGenericType());
    TypeArgument string =
        TypeArgument.forType(
            WildcardContainmentTest.class.getDeclaredField("stringList").getGenericType());
    assertTrue(Subtyping.contains(superArrayListOfX, extendsString, substitution));
    assertFalse(Subtyping.contains(superArrayListOfX, extendsString, Substitution.EMPTY));
    assertFalse(Subtyping.contains(superArrayListOfX, string, substitution));
  }

  /**
   * A type variable that occurs only in the bound whose upper bound is checked stands for itself,
   * even if the substitution makes it an unknown. {@code List<? super String>} is not an upper
   * bound of {@code List<? super X>}, though choosing {@code String} for {@code X} would make it
   * one.
   */
  @Test
  public void candidateVariableStandsForItselfTest() throws Exception {
    Substitution substitution = unknownXSubstitution();
    ReferenceType superX =
        (ReferenceType)
            Type.forType(SiblingHolder.class.getDeclaredField("superX").getGenericType());
    ReferenceType superString =
        (ReferenceType)
            Type.forType(
                WildcardContainmentTest.class.getDeclaredField("superStringList").getGenericType());
    ReferenceType superObject =
        (ReferenceType)
            Type.forType(
                WildcardContainmentTest.class.getDeclaredField("superObjectList").getGenericType());
    ParameterBound upperBound = new EagerReferenceBound(superString);
    assertFalse(upperBound.isUpperBound(new EagerReferenceBound(superX), substitution));
    assertTrue(upperBound.isUpperBound(new EagerReferenceBound(superString), substitution));
    assertTrue(upperBound.isUpperBound(new EagerReferenceBound(superObject), substitution));
  }

  /**
   * A comparison that depends on itself terminates, and fails: nothing but the comparison itself
   * would establish the subtype relationship, which javac rejects. For {@code SuperCycleImpl
   * implements SuperCycle<SuperCycle<? super SuperCycleImpl>>}, the comparison of {@code
   * SuperCycleImpl} with {@code SuperCycle<? super SuperCycleImpl>} repeats itself through the
   * wildcard. By contrast, {@code SuperCycleImpl} is a subtype of {@code SuperCycle<?>}, which does
   * not depend on itself. For {@code PairSuperCycleImpl}, the second type argument, {@code
   * Integer}, also does not match {@code String}.
   */
  @Test(timeout = 10000)
  public void subtypeCheckThatDependsOnItselfTest() throws NoSuchMethodException {
    ReferenceType superCycleImpl =
        ClassOrInterfaceType.forClass(ReferenceBoundTest.SuperCycleImpl.class);
    ReferenceType superCycle =
        (ReferenceType)
            Type.forType(ReferenceBoundTest.class.getMethod("superCycle").getGenericReturnType());
    assertFalse(Subtyping.isSubtypeOrEqual(superCycleImpl, superCycle, Substitution.EMPTY));
    // A comparison left in progress by the first call would change the result of this call.
    assertFalse(Subtyping.isSubtypeOrEqual(superCycleImpl, superCycle, Substitution.EMPTY));
    ReferenceType superCycleOfWildcard =
        GenericClassType.forClass(ReferenceBoundTest.SuperCycle.class)
            .instantiate(new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true));
    assertTrue(
        Subtyping.isSubtypeOrEqual(superCycleImpl, superCycleOfWildcard, Substitution.EMPTY));

    ReferenceType pairSuperCycleImpl =
        ClassOrInterfaceType.forClass(ReferenceBoundTest.PairSuperCycleImpl.class);
    ReferenceType pairSuperCycle =
        (ReferenceType)
            Type.forType(
                ReferenceBoundTest.class.getMethod("pairSuperCycle").getGenericReturnType());
    assertFalse(Subtyping.isSubtypeOrEqual(pairSuperCycleImpl, pairSuperCycle, Substitution.EMPTY));
    // A comparison left in progress by the first call would make this call return true.
    assertFalse(Subtyping.isSubtypeOrEqual(pairSuperCycleImpl, pairSuperCycle, Substitution.EMPTY));
  }
}
