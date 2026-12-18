package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.Test;

/** Tests {@link ReferenceBound} and its subclasses. */
public class ReferenceBoundTest {

  /**
   * Returns {@code List<? super U>}, where the bound of {@code U} is {@code Integer}.
   *
   * @param <U> a type parameter whose bound is {@code Integer}
   * @return null
   */
  public static <U extends Integer> List<? super U> listSuperIntegerVariable() {
    return null;
  }

  /**
   * Returns {@code List<? super T>}, where the bound of {@code T} is {@code Object}.
   *
   * @param <T> a type parameter whose bound is {@code Object}
   * @return null
   */
  public static <T> List<? super T> listSuperVariable() {
    return null;
  }

  /**
   * Returns {@code List<? extends U>}, where the bound of {@code U} is {@code Number}.
   *
   * @param <U> a type parameter whose bound is {@code Number}
   * @return null
   */
  public static <U extends Number> List<? extends U> listExtendsNumberVariable() {
    return null;
  }

  /**
   * Returns {@code List<? super U>}, where the bound of {@code U} is {@code Comparable<T>}.
   *
   * @param <T> a type parameter
   * @param <U> a type parameter whose bound is {@code Comparable<T>}
   * @return null
   */
  public static <T, U extends Comparable<T>> List<? super U> listSuperComparableVariable() {
    return null;
  }

  /**
   * Returns {@code List<? super U>}, where the bound of {@code U} is {@code Number & Runnable}.
   *
   * @param <U> a type parameter whose bound is {@code Number & Runnable}
   * @return null
   */
  public static <U extends Number & Runnable> List<? super U> listSuperIntersectionVariable() {
    return null;
  }

  /**
   * A generic interface, used to make a lower bound whose check depends on itself.
   *
   * @param <T> the type parameter
   */
  interface SuperCycle<T> {}

  /**
   * A class that is a subtype of {@code SuperCycle<? super SuperCycleImpl>} only if that same
   * subtype relationship holds, because its supertype is {@code SuperCycle<SuperCycle<? super
   * SuperCycleImpl>>}.
   */
  static class SuperCycleImpl implements SuperCycle<SuperCycle<? super SuperCycleImpl>> {}

  /**
   * Returns {@code SuperCycle<? super SuperCycleImpl>}.
   *
   * @return null
   */
  public static SuperCycle<? super SuperCycleImpl> superCycle() {
    return null;
  }

  /**
   * A generic interface with two type parameters, used to make a lower bound whose check depends on
   * itself through its first type argument.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  interface PairSuperCycle<A, B> {}

  /**
   * A class whose supertype is {@code PairSuperCycle<PairSuperCycle<? super PairSuperCycleImpl,
   * String>, Integer>}. Checking that it is a lower bound of {@code PairSuperCycle<? super
   * PairSuperCycleImpl, String>} repeats that check for the first type argument, but the second
   * type argument, {@code Integer}, does not match {@code String}.
   */
  static class PairSuperCycleImpl
      implements PairSuperCycle<PairSuperCycle<? super PairSuperCycleImpl, String>, Integer> {}

  /**
   * Returns {@code PairSuperCycle<? super PairSuperCycleImpl, String>}.
   *
   * @return null
   */
  public static PairSuperCycle<? super PairSuperCycleImpl, String> pairSuperCycle() {
    return null;
  }

  /**
   * Returns the given method of this class.
   *
   * @param methodName the name of a method of this class that has no parameters
   * @return the method of this class named {@code methodName}
   * @throws NoSuchMethodException if this class has no such method
   */
  private static Method method(String methodName) throws NoSuchMethodException {
    return ReferenceBoundTest.class.getMethod(methodName);
  }

  /**
   * Returns the type parameter at the given index of the given method of this class.
   *
   * @param methodName the name of a method of this class that has type parameters
   * @param index the index of the type parameter
   * @return the type parameter at {@code index} of the method named {@code methodName}
   * @throws NoSuchMethodException if this class has no such method
   */
  private static TypeVariable typeParameter(String methodName, int index)
      throws NoSuchMethodException {
    return TypeVariable.forType(method(methodName).getTypeParameters()[index]);
  }

  /**
   * Returns the capture variable of the type argument of the return type of the given method of
   * this class.
   *
   * @param methodName the name of a method of this class whose return type is {@code List<W>} for
   *     some wildcard {@code W}
   * @return the capture variable of the wildcard in the return type of the method
   * @throws NoSuchMethodException if this class has no such method
   */
  private static TypeVariable captureVariable(String methodName) throws NoSuchMethodException {
    InstantiatedType listType =
        (InstantiatedType) Type.forType(method(methodName).getGenericReturnType());
    return (TypeVariable)
        ((ReferenceArgument) listType.applyCaptureConversion().getTypeArguments().get(0))
            .getReferenceType();
  }

  /**
   * A lower-bound check that depends on itself terminates, and fails, as javac rejects the subtype
   * relationship: {@code SuperCycleImpl} is a lower bound of {@code SuperCycle<? super
   * SuperCycleImpl>} only if {@code SuperCycleImpl} is a subtype of it, which repeats the check.
   */
  @Test
  public void testLowerBoundCheckThatDependsOnItself() throws NoSuchMethodException {
    ReferenceBound bound =
        new EagerReferenceBound(ClassOrInterfaceType.forClass(SuperCycleImpl.class));
    ReferenceType superCycle =
        (ReferenceType) Type.forType(method("superCycle").getGenericReturnType());
    assertFalse(bound.isLowerBound(superCycle, Substitution.EMPTY));
    assertFalse(
        bound.isLowerBound(
            GenericClassType.forClass(SuperCycle.class).instantiate(JavaTypes.STRING_TYPE),
            Substitution.EMPTY));
  }

  /**
   * A check that depends on itself, and that another part of the check makes fail too, fails each
   * time that it is made.
   */
  @Test
  public void testLowerBoundCheckThatDependsOnItselfAndFails() throws NoSuchMethodException {
    ReferenceBound bound =
        new EagerReferenceBound(ClassOrInterfaceType.forClass(PairSuperCycleImpl.class));
    ReferenceType pairSuperCycle =
        (ReferenceType) Type.forType(method("pairSuperCycle").getGenericReturnType());
    assertFalse(bound.isLowerBound(pairSuperCycle, Substitution.EMPTY));
    assertFalse(bound.isLowerBound(pairSuperCycle, Substitution.EMPTY));
  }

  @Test
  public void testEagerAndLazyEquality() {
    ReferenceType boundType = NonParameterizedType.forClass(Object.class);
    ReferenceBound eager = new EagerReferenceBound(boundType);
    ReferenceBound lazy = new LazyReferenceBound(boundType);

    // Equality is symmetric across the two subclasses.
    assertTrue(eager.equals(lazy));
    assertTrue(lazy.equals(eager));
    assertEquals(eager.hashCode(), lazy.hashCode());
  }

  @Test
  public void testEqualityOfSameSubclass() {
    ReferenceType boundType = NonParameterizedType.forClass(Number.class);
    ReferenceType otherBoundType = NonParameterizedType.forClass(Object.class);

    assertEquals(new EagerReferenceBound(boundType), new EagerReferenceBound(boundType));
    assertEquals(
        new EagerReferenceBound(boundType).hashCode(),
        new EagerReferenceBound(boundType).hashCode());
    assertEquals(new LazyReferenceBound(boundType), new LazyReferenceBound(boundType));
    assertEquals(
        new LazyReferenceBound(boundType).hashCode(), new LazyReferenceBound(boundType).hashCode());

    assertFalse(new EagerReferenceBound(boundType).equals(new LazyReferenceBound(otherBoundType)));
    assertFalse(new LazyReferenceBound(otherBoundType).equals(new EagerReferenceBound(boundType)));
  }

  /**
   * Returns {@code List<? extends String[]>}.
   *
   * @return null
   */
  public static List<? extends String[]> listExtendsStringArray() {
    return null;
  }

  @Test
  public void testArrayClassWildcardBound() throws NoSuchMethodException {
    InstantiatedType listType =
        (InstantiatedType)
            Type.forType(
                ReferenceBoundTest.class
                    .getMethod("listExtendsStringArray")
                    .getGenericReturnType());
    ArrayType stringArray = ArrayType.forClass(String[].class);
    // Reflection represents String[] in the wildcard bound as a Class, which is an array type.
    WildcardArgument wildcard = (WildcardArgument) listType.getTypeArguments().get(0);
    assertEquals(stringArray, ((ReferenceBound) wildcard.getTypeBound()).getBoundType());

    TypeVariable captureVariable =
        (TypeVariable)
            ((ReferenceArgument) listType.applyCaptureConversion().getTypeArguments().get(0))
                .getReferenceType();
    assertNotNull(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(stringArray, captureVariable));
    // Object[] is not a subtype of String[].
    assertNull(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(
            ArrayType.forClass(Object[].class), captureVariable));
  }

  @Test
  public void testArrayClassBound() {
    ParameterBound bound = ParameterBound.forType(Collections.emptySet(), String[].class);
    Type argType = ArrayType.forClass(String[].class);
    Substitution empty = Substitution.EMPTY;
    assertTrue(bound.isUpperBound(argType, empty));
    assertTrue(bound.isLowerBound(argType, empty));
  }

  /**
   * A type parameter whose bound has a wildcard bounded by an array class.
   *
   * @param <T> the type parameter
   */
  static class WildcardArrayClassBound<T extends List<? extends String[]>> {}

  /** A class that satisfies the bound of {@link WildcardArrayClassBound}. */
  @SuppressWarnings("serial")
  static class ArrayClassList extends ArrayList<String[]> {}

  @Test
  public void testWildcardArrayClassBound() {
    TypeVariable t =
        GenericClassType.forClass(WildcardArrayClassBound.class).getTypeParameters().get(0);
    assertTrue(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(ArrayClassList.class)));
  }

  @Test
  public void testVariableIsLowerBound() throws NoSuchMethodException {
    TypeVariable u = typeParameter("listSuperIntegerVariable", 0);
    TypeVariable captureVariable = captureVariable("listSuperIntegerVariable");
    Substitution substitution = Substitution.EMPTY;
    ReferenceBound bound = new EagerReferenceBound(u);
    assertTrue(bound.isLowerBound(JavaTypes.OBJECT_TYPE, substitution));
    assertTrue(bound.isLowerBound(NonParameterizedType.forClass(Number.class), substitution));
    // U is a subtype of Integer, which is not a subtype of String.
    assertFalse(bound.isLowerBound(JavaTypes.STRING_TYPE, substitution));
    // U is a subtype of the capture variable of `? super U`.
    assertTrue(bound.isLowerBound(captureVariable, substitution));
  }

  @Test
  public void testVariableIsLowerBoundWithSubstitutedBound() throws NoSuchMethodException {
    TypeVariable t = typeParameter("listSuperComparableVariable", 0);
    TypeVariable u = typeParameter("listSuperComparableVariable", 1);
    ReferenceBound bound = new EagerReferenceBound(u);
    Substitution substitution = new Substitution(t, JavaTypes.STRING_TYPE);
    GenericClassType comparable = GenericClassType.forClass(Comparable.class);
    // U is a subtype of Comparable<T>, which the substitution makes Comparable<String>.
    assertTrue(bound.isLowerBound(comparable.instantiate(JavaTypes.STRING_TYPE), substitution));
    assertFalse(
        bound.isLowerBound(
            comparable.instantiate(JavaTypes.INT_TYPE.toBoxedPrimitive()), substitution));
  }

  @Test
  public void testVariableIsUpperBound() throws NoSuchMethodException {
    TypeVariable u = typeParameter("listExtendsNumberVariable", 0);
    Substitution substitution = Substitution.EMPTY;
    ReferenceBound bound = new EagerReferenceBound(u);
    assertTrue(bound.isUpperBound(u, substitution));
    // The substitution does not map U, so U can be chosen as Number, a supertype of Integer.
    assertTrue(bound.isUpperBound(JavaTypes.INT_TYPE.toBoxedPrimitive(), substitution));
    // U extends Number, so it cannot be a supertype of String.
    assertFalse(bound.isUpperBound(JavaTypes.STRING_TYPE, substitution));
  }

  @Test
  public void testCaptureOfSuperVariable() throws NoSuchMethodException {
    // The capture variable of List<? super U> has lower bound U, where U extends Integer.
    TypeVariable captureVariable = captureVariable("listSuperIntegerVariable");
    assertTrue(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(
                NonParameterizedType.forClass(Number.class), captureVariable)
            != null);
    // No supertype of U, where U extends Integer, is String.
    assertTrue(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(
                JavaTypes.STRING_TYPE, captureVariable)
            == null);
  }

  @Test
  public void testCaptureOfSuperVariableInstantiatedBySupertypeOfBound()
      throws NoSuchMethodException {
    // The capture variable of List<? super U> has lower bound U, where U extends Integer.  Number
    // can instantiate it, because U can be Integer, a subtype of Number, though Number cannot
    // instantiate U.
    TypeVariable captureVariable = captureVariable("listSuperIntegerVariable");
    assertTrue(captureVariable.canBeInstantiatedBy(NonParameterizedType.forClass(Number.class)));
    assertTrue(captureVariable.canBeInstantiatedBy(JavaTypes.INT_TYPE.toBoxedPrimitive()));
    // No subtype of Integer is a subtype of String.
    assertFalse(captureVariable.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  @Test
  public void testCaptureOfSuperUnboundedVariable() throws NoSuchMethodException {
    // The capture variable of List<? super T> has lower bound T, where T extends Object.
    TypeVariable captureVariable = captureVariable("listSuperVariable");
    // T is not a subtype of String, but T can be chosen as String, as when
    // Collections.sort(List<T>, Comparator<? super T>) receives a Comparator<String>.
    assertTrue(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(
                JavaTypes.STRING_TYPE, captureVariable)
            != null);
  }

  @Test
  public void testCaptureOfSuperIntersectionVariable() throws NoSuchMethodException {
    // The capture variable of List<? super U> has lower bound U, where U extends Number & Runnable.
    TypeVariable captureVariable = captureVariable("listSuperIntersectionVariable");
    // U is a subtype of each member of its bound.
    assertTrue(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(
                NonParameterizedType.forClass(Number.class), captureVariable)
            != null);
    assertTrue(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(
                NonParameterizedType.forClass(Runnable.class), captureVariable)
            != null);
    // No supertype of U is String.
    assertTrue(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(
                JavaTypes.STRING_TYPE, captureVariable)
            == null);
  }

  @Test
  public void testArraySubtypeOfCaptureOfSuperArray() {
    // A capture variable of `? super String[]` has lower bound String[].
    ArrayType stringArray = ArrayType.forClass(String[].class);
    TypeVariable captureVariable =
        new CaptureTypeVariable(
            new WildcardArgument(new WildcardType(new EagerReferenceBound(stringArray), false)));
    assertTrue(stringArray.isSubtypeOfOrEqualTo(captureVariable));
    // Object[] is not a subtype of String[].
    assertFalse(ArrayType.forClass(Object[].class).isSubtypeOfOrEqualTo(captureVariable));
  }

  @Test
  public void testCaptureOfExtendsVariable() throws NoSuchMethodException {
    // The capture variable of List<? extends U> has upper bound U, where U extends Number.
    TypeVariable captureVariable = captureVariable("listExtendsNumberVariable");
    TypeVariable u = typeParameter("listExtendsNumberVariable", 0);
    assertTrue(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(u, captureVariable) != null);
    // U can be chosen as Number, a supertype of Integer.
    assertTrue(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(
                JavaTypes.INT_TYPE.toBoxedPrimitive(), captureVariable)
            != null);
    // U extends Number, so it cannot be a supertype of String.
    assertTrue(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(
                JavaTypes.STRING_TYPE, captureVariable)
            == null);
  }

  /**
   * A class with fields whose types mention its type parameter.
   *
   * @param <T> a type parameter
   */
  private static class ListArrayHolder<T> {
    /** A list. */
    List<T> list;

    /** An array of lists. */
    List<T>[] lists;
  }

  /**
   * Tests that, when a substitution maps {@code T} to {@code E}, the type parameter of {@code
   * List}, which then stands for itself, {@code List<String>[]} is not within the upper bound
   * {@code List<T>[]}, as {@code List<String>} is not within the upper bound {@code List<T>}; but
   * {@code List<E>[]} is.
   */
  @Test
  public void testArrayUpperBoundKeepsFixedVariable() throws NoSuchFieldException {
    TypeVariable t = GenericClassType.forClass(ListArrayHolder.class).getTypeParameters().get(0);
    TypeVariable e = JDKTypes.LIST_TYPE.getTypeParameters().get(0);
    Substitution subst = new Substitution(t, e);
    ReferenceType listOfT =
        ReferenceType.forType(ListArrayHolder.class.getDeclaredField("list").getGenericType());
    ReferenceType arrayOfListOfT =
        ReferenceType.forType(ListArrayHolder.class.getDeclaredField("lists").getGenericType());
    InstantiatedType listOfString = JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    assertFalse(new EagerReferenceBound(listOfT).isUpperBound(listOfString, subst));
    assertFalse(
        new EagerReferenceBound(arrayOfListOfT)
            .isUpperBound(ArrayType.ofComponentType(listOfString), subst));
    assertTrue(
        new EagerReferenceBound(arrayOfListOfT)
            .isUpperBound(ArrayType.ofComponentType(JDKTypes.LIST_TYPE.instantiate(e)), subst));
  }

  /**
   * A class with fields whose types mention its bounded type parameter.
   *
   * @param <F> a type parameter
   * @param <S> a sibling of {@code F}
   */
  private static class NumberVariableLists<F extends Number, S> {
    /** A list whose element type is a subtype of {@code F}. */
    List<? extends F> extendsF;

    /** A list of {@code F}. */
    List<F> listOfF;

    /** A list whose element type is a subtype of {@code Number}. */
    List<? extends Number> extendsNumber;
  }

  /**
   * Tests that {@code List<Integer>} is not a lower bound of {@code List<? extends F>}, where
   * {@code F extends Number} stands for itself, but {@code List<F>} is, and {@code List<Integer>}
   * is a lower bound of {@code List<? extends Number>}.
   */
  @Test
  public void testLowerBoundOfWildcardWithFixedVariable() throws NoSuchFieldException {
    ReferenceType extendsF = fieldType(NumberVariableLists.class, "extendsF");
    ReferenceType listOfF = fieldType(NumberVariableLists.class, "listOfF");
    ReferenceType extendsNumber = fieldType(NumberVariableLists.class, "extendsNumber");
    InstantiatedType listOfInteger =
        JDKTypes.LIST_TYPE.instantiate(JavaTypes.INT_TYPE.toBoxedPrimitive());
    Substitution empty = Substitution.EMPTY;
    assertFalse(new EagerReferenceBound(listOfInteger).isLowerBound(extendsF, empty));
    assertTrue(new EagerReferenceBound(listOfF).isLowerBound(extendsF, empty));
    assertTrue(new EagerReferenceBound(listOfInteger).isLowerBound(extendsNumber, empty));

    // A substitution that instantiates S, a sibling of F, would make F an unknown.  But F in the
    // argument type stands for itself.
    List<TypeVariable> parameters =
        GenericClassType.forClass(NumberVariableLists.class).getTypeParameters();
    Substitution siblingInstantiated =
        new Substitution(parameters, parameters.get(0), JavaTypes.STRING_TYPE);
    assertFalse(new EagerReferenceBound(listOfInteger).isLowerBound(extendsF, siblingInstantiated));
    assertTrue(new EagerReferenceBound(listOfF).isLowerBound(extendsF, siblingInstantiated));
  }

  /**
   * A generic class with two type parameters.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  public static class Pair<A, B> {}

  /**
   * A class with fields whose types mention its type parameter {@code X}. A substitution that
   * instantiates {@code S}, a sibling of {@code X}, makes {@code X} an unknown.
   *
   * @param <X> a type parameter
   * @param <S> a sibling of {@code X}
   */
  private static class UnknownHolder<X, S> {
    /** A list of {@code X}. */
    List<X> listOfX;

    /** A pair of {@code X} and a list with a wildcard argument. */
    Pair<X, List<?>> xAndWildcardList;

    /** A pair of {@code X} and {@code X}. */
    Pair<X, X> xAndX;

    /** A pair of {@code X} and {@code String}. */
    Pair<X, String> xAndString;

    /** A map from {@code X} to {@code X}. */
    java.util.Map<X, X> mapXToX;

    /** A list of maps from {@code X} to {@code X}. */
    List<java.util.Map<X, X>> listOfMapXToX;

    /** A map from {@code X} to a subtype of {@code X}. */
    java.util.Map<X, ? extends X> mapXToExtendsX;

    /** A subclass of a pair of {@code X} and a subtype of {@code X}. */
    PairChild<X, ? extends X> childOfXAndExtendsX;

    /** A subclass of a pair of {@code X} and a list of a subtype of a subtype of {@code X}. */
    PairListChild<X, ? extends X> listChildOfXAndExtendsX;

    /**
     * A subclass of a pair of {@code X} and a list of lists of a subtype of a subtype of {@code X}.
     */
    PairListListChild<X, ? extends X> listListChildOfXAndExtendsX;

    /** A list of arrays of maps from {@code X} to {@code X}. */
    List<java.util.Map<X, X>[]> listOfMapXToXArray;
  }

  /**
   * A subclass of {@link Pair} whose second type argument is a list with a wildcard argument.
   *
   * @param <A> the first type parameter
   * @param <B> the bound of the wildcard in the second type argument
   */
  public static class PairListChild<A, B> extends Pair<A, List<? extends B>> {}

  /**
   * A subclass of {@link Pair} whose second type argument is a list of lists with a wildcard
   * argument.
   *
   * @param <A> the first type parameter
   * @param <B> the bound of the wildcard in the second type argument
   */
  public static class PairListListChild<A, B> extends Pair<A, List<List<? extends B>>> {}

  /**
   * A subclass of {@link Pair} with the same type arguments.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  public static class PairChild<A, B> extends Pair<A, B> {}

  /**
   * A class with a field whose type mentions its type parameters {@code X} and {@code Y}. A
   * substitution that instantiates {@code S}, a sibling of them, makes them unknowns.
   *
   * @param <X> a type parameter
   * @param <Y> a type parameter
   * @param <S> a sibling of {@code X} and {@code Y}
   */
  private static class TwoUnknownHolder<X, Y, S> {
    /** A map from {@code X} to a map from {@code X} to {@code Y}. */
    java.util.Map<X, java.util.Map<X, Y>> mapXToMapXY;
  }

  /**
   * A class with fields whose types mention its type parameters, which stand for themselves.
   *
   * @param <F> a type parameter
   * @param <Y> a type parameter whose bound is {@code F}
   * @param <M> a type parameter whose bound is a map from {@code String} to {@code Integer}
   * @param <N> a type parameter whose bound is a map from {@code String} to {@code String}
   */
  private static class RigidHolder<
      F,
      Y extends F,
      M extends java.util.Map<String, Integer>,
      N extends java.util.Map<String, String>> {
    /** A list of {@code F}. */
    List<F> listOfF;

    /** A pair of {@code F} and {@code Y}. */
    Pair<F, Y> fAndY;

    /** A pair of {@code F} and {@code String}. */
    Pair<F, String> fAndString;

    /** A map from {@code String} to {@code Integer}. */
    M stringToInteger;

    /** A map from {@code String} to {@code String}. */
    N stringToString;
  }

  /**
   * Returns the substitution that instantiates the second type parameter of {@code c} by {@code
   * String} and maps the first to itself, which makes the first an unknown.
   *
   * @param c a class with two type parameters
   * @return the substitution that makes the first type parameter of {@code c} an unknown
   */
  private static Substitution firstUnknown(Class<?> c) {
    List<TypeVariable> parameters = GenericClassType.forClass(c).getTypeParameters();
    return new Substitution(parameters, parameters.get(0), JavaTypes.STRING_TYPE);
  }

  /**
   * Returns {@code List<? super Integer>}.
   *
   * @return null
   */
  public static List<? super Integer> listSuperInteger() {
    return null;
  }

  /**
   * Returns {@code Pair<String, List<?>>}.
   *
   * @return null
   */
  public static Pair<String, List<?>> stringAndWildcardList() {
    return null;
  }

  /**
   * Returns {@code Pair<String, List<Integer>>}.
   *
   * @return null
   */
  public static Pair<String, List<Integer>> stringAndIntegerList() {
    return null;
  }

  /**
   * Tests that {@code List<X>}, for an unknown {@code X}, is a lower bound of {@code List<F>} by
   * choosing {@code F} for {@code X}, where {@code F} stands for itself, but {@code List<String>}
   * is not.
   */
  @Test
  public void testLowerBoundChoosesTypeParameterForUnknown() throws NoSuchFieldException {
    Substitution subst = firstUnknown(UnknownHolder.class);
    ReferenceType listOfF = fieldType(RigidHolder.class, "listOfF");
    assertTrue(
        new EagerReferenceBound(fieldType(UnknownHolder.class, "listOfX"))
            .isLowerBound(listOfF, subst));
    assertFalse(
        new EagerReferenceBound(JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE))
            .isLowerBound(listOfF, subst));
  }

  /**
   * Tests that {@code Pair<String, Integer>} is not a lower bound of {@code Pair<F, Y>}, where
   * {@code Y extends F}, though each of {@code String} and {@code Integer} alone is within the
   * bound of the type variable that it would instantiate.
   */
  @Test
  public void testLowerBoundRequiresConsistentMatch() throws NoSuchFieldException {
    InstantiatedType stringAndInteger =
        GenericClassType.forClass(Pair.class)
            .instantiate(JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive());
    assertFalse(
        new EagerReferenceBound(stringAndInteger)
            .isLowerBound(fieldType(RigidHolder.class, "fAndY"), Substitution.EMPTY));
  }

  /**
   * Tests that {@code Pair<X, List<?>>}, for an unknown {@code X}, is a lower bound of {@code
   * Pair<String, List<?>>}, but not of {@code Pair<String, List<Integer>>}.
   */
  @Test
  public void testLowerBoundWithNestedWildcardChoosesUnknown() throws Exception {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound bound =
        new EagerReferenceBound(fieldType(UnknownHolder.class, "xAndWildcardList"));
    assertTrue(bound.isLowerBound(returnType("stringAndWildcardList"), subst));
    assertFalse(bound.isLowerBound(returnType("stringAndIntegerList"), subst));
  }

  /**
   * Tests that {@code Pair<X, X>}, for an unknown {@code X}, is not a lower bound of {@code Pair<X,
   * String>}: choosing {@code String} for {@code X} makes {@code Pair<X, X>} {@code Pair<String,
   * String>}.
   */
  @Test
  public void testLowerBoundChoiceForUnknownMatchesWholeType() throws NoSuchFieldException {
    assertFalse(
        new EagerReferenceBound(fieldType(UnknownHolder.class, "xAndX"))
            .isLowerBound(
                fieldType(UnknownHolder.class, "xAndString"), firstUnknown(UnknownHolder.class)));
  }

  /**
   * Tests that {@code List<X>}, for an unknown {@code X}, is a lower bound of {@code List<? super
   * Integer>}, by choosing {@code Integer} for {@code X}, but that {@code List<X>} is not when
   * {@code X} stands for itself.
   */
  @Test
  public void testLowerBoundOfSuperWildcardChoosesUnknown() throws Exception {
    EagerReferenceBound bound = new EagerReferenceBound(fieldType(UnknownHolder.class, "listOfX"));
    ReferenceType listSuperInteger = returnType("listSuperInteger");
    assertTrue(bound.isLowerBound(listSuperInteger, firstUnknown(UnknownHolder.class)));
    assertFalse(bound.isLowerBound(listSuperInteger, Substitution.EMPTY));
  }

  /**
   * Tests that, for an unknown {@code X}, {@code M extends Map<String, Integer>} is not within the
   * upper bound {@code Map<X, X>}, because no one choice for {@code X} is both {@code String} and
   * {@code Integer}, but {@code N extends Map<String, String>} is.
   */
  @Test
  public void testVariableWithinUpperBoundBindsUnknownOnce() throws NoSuchFieldException {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound bound = new EagerReferenceBound(fieldType(UnknownHolder.class, "mapXToX"));
    assertFalse(bound.isUpperBound(fieldType(RigidHolder.class, "stringToInteger"), subst));
    assertTrue(bound.isUpperBound(fieldType(RigidHolder.class, "stringToString"), subst));
  }

  /**
   * A class with fields whose types are type variables whose upper bounds are maps, either through
   * another type variable or through a bound that mentions the type variable itself.
   *
   * @param <M> a type parameter whose bound is a map from {@code String} to {@code Integer}
   * @param <I> a type parameter whose bound is {@code M}
   * @param <N> a type parameter whose bound is a map from {@code String} to {@code String}
   * @param <J> a type parameter whose bound is {@code N}
   * @param <L> a type parameter whose bound is a map from {@code String} to a list of {@code L}
   */
  private static class IndirectHolder<
      M extends java.util.Map<String, Integer>,
      I extends M,
      N extends java.util.Map<String, String>,
      J extends N,
      L extends java.util.Map<String, List<L>>> {
    /** A value whose type is bounded by a map from {@code String} to {@code Integer}. */
    I indirectStringToInteger;

    /** A value whose type is bounded by a map from {@code String} to {@code String}. */
    J indirectStringToString;

    /** A value whose type is bounded by a map from {@code String} to a list of its type. */
    L stringToListOfSelf;
  }

  /**
   * Tests that, for an unknown {@code X}, a type variable whose upper bound is a type variable
   * whose upper bound is {@code Map<String, Integer>} is not within the upper bound {@code Map<X,
   * X>}, nor is a type variable {@code L} whose upper bound is {@code Map<String, List<L>>}, but
   * one whose upper bound is, indirectly, {@code Map<String, String>} is.
   */
  @Test
  public void testIndirectVariableWithinUpperBoundBindsUnknownOnce() throws NoSuchFieldException {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound bound = new EagerReferenceBound(fieldType(UnknownHolder.class, "mapXToX"));
    assertFalse(
        bound.isUpperBound(fieldType(IndirectHolder.class, "indirectStringToInteger"), subst));
    assertFalse(bound.isUpperBound(fieldType(IndirectHolder.class, "stringToListOfSelf"), subst));
    assertTrue(
        bound.isUpperBound(fieldType(IndirectHolder.class, "indirectStringToString"), subst));
  }

  /**
   * Returns {@code List<? super Map<String, Integer>>}.
   *
   * @return null
   */
  public static List<? super java.util.Map<String, Integer>> listSuperMapStringToInteger() {
    return null;
  }

  /**
   * Returns {@code List<? super Map<String, String>>}.
   *
   * @return null
   */
  public static List<? super java.util.Map<String, String>> listSuperMapStringToString() {
    return null;
  }

  /**
   * Tests that, for an unknown {@code X}, the bound {@code List<Map<X, X>>} is not a lower bound of
   * the bound {@code List<? super Map<String, Integer>>}, because no one choice for {@code X} is
   * both {@code String} and {@code Integer}, but is a lower bound of the bound {@code List<? super
   * Map<String, String>>}. This compares bounds, as {@link ReferenceBound#hasLowerBound} does.
   */
  @Test
  public void testHasLowerBoundOfSuperWildcardBindsUnknownOnce() throws Exception {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound lowerBound =
        new EagerReferenceBound(fieldType(UnknownHolder.class, "listOfMapXToX"));
    assertFalse(
        new EagerReferenceBound(returnType("listSuperMapStringToInteger"))
            .hasLowerBound(lowerBound, subst));
    assertTrue(
        new EagerReferenceBound(returnType("listSuperMapStringToString"))
            .hasLowerBound(lowerBound, subst));
  }

  /**
   * Returns {@code Pair<String, ? extends Number>}.
   *
   * @return null
   */
  public static Pair<String, ? extends Number> stringAndExtendsNumber() {
    return null;
  }

  /**
   * Returns {@code Pair<String, ? extends CharSequence>}.
   *
   * @return null
   */
  public static Pair<String, ? extends CharSequence> stringAndExtendsCharSequence() {
    return null;
  }

  /**
   * Tests that, for an unknown {@code X}, the bound {@code PairChild<X, ? extends X>} is a lower
   * bound of the bound {@code Pair<String, ? extends CharSequence>}, but not of the bound {@code
   * Pair<String, ? extends Number>}: the first type argument requires {@code X} to be {@code
   * String}, and the capture of {@code ? extends X} in the inherited supertype {@code Pair<X, CAP>}
   * is then a subtype of {@code String}, which is not a {@code Number}.
   */
  @Test
  public void testHasLowerBoundChecksUnknownInInheritedCapture() throws Exception {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound lowerBound =
        new EagerReferenceBound(fieldType(UnknownHolder.class, "childOfXAndExtendsX"));
    assertTrue(
        new EagerReferenceBound(returnType("stringAndExtendsCharSequence"))
            .hasLowerBound(lowerBound, subst));
    assertFalse(
        new EagerReferenceBound(returnType("stringAndExtendsNumber"))
            .hasLowerBound(lowerBound, subst));
  }

  /**
   * Returns {@code Pair<String, ? extends List<? extends Number>>}.
   *
   * @return null
   */
  public static Pair<String, ? extends List<? extends Number>> stringAndExtendsListOfNumber() {
    return null;
  }

  /**
   * Returns {@code Pair<String, ? extends List<? extends CharSequence>>}.
   *
   * @return null
   */
  public static Pair<String, ? extends List<? extends CharSequence>>
      stringAndExtendsListOfCharSequence() {
    return null;
  }

  /**
   * Tests that, for an unknown {@code X}, the bound {@code PairListChild<X, ? extends X>} is a
   * lower bound of the bound {@code Pair<String, ? extends List<? extends CharSequence>>}, but not
   * of the bound {@code Pair<String, ? extends List<? extends Number>>}: the first type argument
   * requires {@code X} to be {@code String}, and the capture of {@code ? extends X}, which is
   * within the wildcard of the inherited supertype {@code Pair<X, List<? extends CAP>>}, is then a
   * subtype of {@code String}, which is not a {@code Number}.
   */
  @Test
  public void testHasLowerBoundChecksUnknownInCaptureWithinWildcard() throws Exception {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound lowerBound =
        new EagerReferenceBound(fieldType(UnknownHolder.class, "listChildOfXAndExtendsX"));
    assertTrue(
        new EagerReferenceBound(returnType("stringAndExtendsListOfCharSequence"))
            .hasLowerBound(lowerBound, subst));
    assertFalse(
        new EagerReferenceBound(returnType("stringAndExtendsListOfNumber"))
            .hasLowerBound(lowerBound, subst));
  }

  /**
   * Returns {@code Pair<String, ? extends List<? extends List<? extends Number>>>}.
   *
   * @return null
   */
  public static Pair<String, ? extends List<? extends List<? extends Number>>>
      stringAndExtendsListOfListOfNumber() {
    return null;
  }

  /**
   * Returns {@code Pair<String, ? extends List<? extends List<? extends CharSequence>>>}.
   *
   * @return null
   */
  public static Pair<String, ? extends List<? extends List<? extends CharSequence>>>
      stringAndExtendsListOfListOfCharSequence() {
    return null;
  }

  /**
   * Tests that, for an unknown {@code X}, the bound {@code PairListListChild<X, ? extends X>} is a
   * lower bound of the bound {@code Pair<String, ? extends List<? extends List<? extends
   * CharSequence>>>}, but not of the bound {@code Pair<String, ? extends List<? extends List<?
   * extends Number>>>}: the capture of {@code ? extends X} is within a wildcard that is within a
   * non-wildcard type argument of the inherited supertype {@code Pair<X, List<List<? extends
   * CAP>>>}.
   */
  @Test
  public void testHasLowerBoundChecksUnknownInCaptureWithinReferenceArgument() throws Exception {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound lowerBound =
        new EagerReferenceBound(fieldType(UnknownHolder.class, "listListChildOfXAndExtendsX"));
    assertTrue(
        new EagerReferenceBound(returnType("stringAndExtendsListOfListOfCharSequence"))
            .hasLowerBound(lowerBound, subst));
    assertFalse(
        new EagerReferenceBound(returnType("stringAndExtendsListOfListOfNumber"))
            .hasLowerBound(lowerBound, subst));
  }

  /**
   * Returns {@code List<? super Map<String, Integer>[]>}.
   *
   * @return null
   */
  public static List<? super java.util.Map<String, Integer>[]> listSuperMapStringToIntegerArray() {
    return null;
  }

  /**
   * Returns {@code List<? super Map<String, String>[]>}.
   *
   * @return null
   */
  public static List<? super java.util.Map<String, String>[]> listSuperMapStringToStringArray() {
    return null;
  }

  /**
   * Tests that, for an unknown {@code X}, the bound {@code List<Map<X, X>[]>} is not a lower bound
   * of the bound {@code List<? super Map<String, Integer>[]>}, because no one choice for {@code X}
   * is both {@code String} and {@code Integer}, but is a lower bound of the bound {@code List<?
   * super Map<String, String>[]>}.
   */
  @Test
  public void testHasLowerBoundOfSuperArrayWildcardBindsUnknownOnce() throws Exception {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound lowerBound =
        new EagerReferenceBound(fieldType(UnknownHolder.class, "listOfMapXToXArray"));
    assertFalse(
        new EagerReferenceBound(returnType("listSuperMapStringToIntegerArray"))
            .hasLowerBound(lowerBound, subst));
    assertTrue(
        new EagerReferenceBound(returnType("listSuperMapStringToStringArray"))
            .hasLowerBound(lowerBound, subst));
  }

  /**
   * Returns {@code Pair<? super Integer, ? extends Number>}.
   *
   * @return null
   */
  public static Pair<? super Integer, ? extends Number> superIntegerAndExtendsNumber() {
    return null;
  }

  /**
   * Returns {@code Pair<? super Integer, ? extends Long>}.
   *
   * @return null
   */
  public static Pair<? super Integer, ? extends Long> superIntegerAndExtendsLong() {
    return null;
  }

  /**
   * Tests that, for an unknown {@code X}, {@code List<Map<X, X>>} is not a lower bound of {@code
   * List<? super Map<String, Integer>>}, because no one choice for {@code X} is both {@code String}
   * and {@code Integer}, but is a lower bound of {@code List<? super Map<String, String>>}.
   */
  @Test
  public void testLowerBoundOfSuperWildcardBindsUnknownOnce() throws Exception {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound bound =
        new EagerReferenceBound(fieldType(UnknownHolder.class, "listOfMapXToX"));
    assertFalse(bound.isLowerBound(returnType("listSuperMapStringToInteger"), subst));
    assertTrue(bound.isLowerBound(returnType("listSuperMapStringToString"), subst));
  }

  /**
   * Tests that, for an unknown {@code X}, {@code Pair<X, X>} is a lower bound of {@code Pair<?
   * super Integer, ? extends Number>}, by choosing {@code Integer} for {@code X}, but not of {@code
   * Pair<? super Integer, ? extends Long>}, and not when {@code X} stands for itself.
   */
  @Test
  public void testLowerBoundChoosesUnknownWithinBothWildcards() throws Exception {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound bound = new EagerReferenceBound(fieldType(UnknownHolder.class, "xAndX"));
    ReferenceType superIntegerAndExtendsNumber = returnType("superIntegerAndExtendsNumber");
    assertTrue(bound.isLowerBound(superIntegerAndExtendsNumber, subst));
    assertFalse(bound.isLowerBound(returnType("superIntegerAndExtendsLong"), subst));
    assertFalse(bound.isLowerBound(superIntegerAndExtendsNumber, Substitution.EMPTY));
  }

  /**
   * Returns {@code Pair<? extends String, ? extends Integer>}.
   *
   * @return null
   */
  public static Pair<? extends String, ? extends Integer> extendsStringAndExtendsInteger() {
    return null;
  }

  /**
   * Returns {@code Pair<? extends Integer, ? extends Runnable>}.
   *
   * @return null
   */
  public static Pair<? extends Integer, ? extends Runnable> extendsIntegerAndExtendsRunnable() {
    return null;
  }

  /**
   * Returns {@code Pair<? extends String, ? extends CharSequence>}.
   *
   * @return null
   */
  public static Pair<? extends String, ? extends CharSequence>
      extendsStringAndExtendsCharSequence() {
    return null;
  }

  /**
   * Returns {@code Pair<? extends Number, ? extends Comparable<Integer>>}.
   *
   * @return null
   */
  public static Pair<? extends Number, ? extends Comparable<Integer>>
      extendsNumberAndExtendsComparable() {
    return null;
  }

  /**
   * Tests that, for an unknown {@code X}, {@code Pair<X, X>} is not a lower bound of {@code Pair<?
   * extends String, ? extends Integer>} or of {@code Pair<? extends Integer, ? extends Runnable>},
   * since no type is a subtype of both upper bounds, but is a lower bound of {@code Pair<? extends
   * String, ? extends CharSequence>}, by choosing {@code String} for {@code X}, and of {@code
   * Pair<? extends Number, ? extends Comparable<Integer>>}, by choosing {@code Integer} for {@code
   * X}. {@code Integer} is a candidate choice because it is the type argument of the wildcard bound
   * {@code Comparable<Integer>}.
   */
  @Test
  public void testLowerBoundRejectsDisjointWildcardUpperBounds() throws Exception {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound bound = new EagerReferenceBound(fieldType(UnknownHolder.class, "xAndX"));
    assertFalse(bound.isLowerBound(returnType("extendsStringAndExtendsInteger"), subst));
    assertFalse(bound.isLowerBound(returnType("extendsIntegerAndExtendsRunnable"), subst));
    assertTrue(bound.isLowerBound(returnType("extendsStringAndExtendsCharSequence"), subst));
    assertTrue(bound.isLowerBound(returnType("extendsNumberAndExtendsComparable"), subst));
  }

  /**
   * Returns {@code Map<String, ? extends Number>}.
   *
   * @return null
   */
  public static java.util.Map<String, ? extends Number> stringToExtendsNumber() {
    return null;
  }

  /**
   * Returns {@code Map<String, ? extends CharSequence>}.
   *
   * @return null
   */
  public static java.util.Map<String, ? extends CharSequence> stringToExtendsCharSequence() {
    return null;
  }

  /**
   * Tests that, for an unknown {@code X}, {@code Map<X, ? extends X>} is a lower bound of {@code
   * Map<String, ? extends CharSequence>}, but not of {@code Map<String, ? extends Number>}: the key
   * requires {@code X} to be {@code String}, which is not a {@code Number}.
   */
  @Test
  public void testLowerBoundChecksUnknownInSourceWildcard() throws Exception {
    Substitution subst = firstUnknown(UnknownHolder.class);
    EagerReferenceBound bound =
        new EagerReferenceBound(fieldType(UnknownHolder.class, "mapXToExtendsX"));
    assertTrue(bound.isLowerBound(returnType("stringToExtendsCharSequence"), subst));
    assertFalse(bound.isLowerBound(returnType("stringToExtendsNumber"), subst));
  }

  /**
   * Returns {@code Map<String, ? extends Map<Integer, Long>>}.
   *
   * @return null
   */
  public static java.util.Map<String, ? extends java.util.Map<Integer, Long>>
      stringToExtendsMapIntegerToLong() {
    return null;
  }

  /**
   * Returns {@code Map<String, ? extends Map<String, Long>>}.
   *
   * @return null
   */
  public static java.util.Map<String, ? extends java.util.Map<String, Long>>
      stringToExtendsMapStringToLong() {
    return null;
  }

  /**
   * Tests that, for unknowns {@code X} and {@code Y}, {@code Map<X, Map<X, Y>>} is a lower bound of
   * {@code Map<String, ? extends Map<String, Long>>}, by choosing {@code String} for {@code X} and
   * {@code Long} for {@code Y}, but not of {@code Map<String, ? extends Map<Integer, Long>>}: the
   * key requires {@code X} to be {@code String}, and no choice of {@code Y} makes {@code
   * Map<String, Y>} a {@code Map<Integer, Long>}.
   */
  @Test
  public void testLowerBoundChecksWildcardWithRemainingUnknown() throws Exception {
    List<TypeVariable> parameters =
        GenericClassType.forClass(TwoUnknownHolder.class).getTypeParameters();
    Substitution subst =
        new Substitution(parameters, parameters.get(0), parameters.get(1), JavaTypes.STRING_TYPE);
    EagerReferenceBound bound =
        new EagerReferenceBound(fieldType(TwoUnknownHolder.class, "mapXToMapXY"));
    assertTrue(bound.isLowerBound(returnType("stringToExtendsMapStringToLong"), subst));
    assertFalse(bound.isLowerBound(returnType("stringToExtendsMapIntegerToLong"), subst));
  }

  /**
   * A class with a field whose type is a two-dimensional array that mentions its type parameter.
   *
   * @param <T> a type parameter
   */
  private static class ListArrayArrayHolder<T> {
    /** A two-dimensional array of lists. */
    List<T>[][] listArrays;
  }

  /**
   * Tests that, when a substitution maps {@code T} to {@code E}, the type parameter of {@code
   * List}, {@code List<String>[][]} is not within the upper bound {@code List<T>[][]}, but {@code
   * List<E>[][]} is.
   */
  @Test
  public void testTwoDimensionalArrayUpperBoundKeepsFixedVariable() throws NoSuchFieldException {
    TypeVariable t =
        GenericClassType.forClass(ListArrayArrayHolder.class).getTypeParameters().get(0);
    TypeVariable e = JDKTypes.LIST_TYPE.getTypeParameters().get(0);
    Substitution subst = new Substitution(t, e);
    EagerReferenceBound bound =
        new EagerReferenceBound(fieldType(ListArrayArrayHolder.class, "listArrays"));
    InstantiatedType listOfString = JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    assertFalse(
        bound.isUpperBound(
            ArrayType.ofComponentType(ArrayType.ofComponentType(listOfString)), subst));
    assertTrue(
        bound.isUpperBound(
            ArrayType.ofComponentType(ArrayType.ofComponentType(JDKTypes.LIST_TYPE.instantiate(e))),
            subst));
  }

  /**
   * A class with a field whose type mentions both of its type parameters.
   *
   * @param <T> a type parameter
   * @param <X> a type parameter
   */
  private static class PairHolder<T, X> {
    /** A pair of {@code T} and {@code X}. */
    Pair<T, X> tAndX;
  }

  /**
   * Tests that, for the substitution {@code [T := F]}, which does not map {@code X}, {@code Pair<F,
   * String>} is within the upper bound {@code Pair<T, X>}, which is {@code Pair<F, X>} after
   * substitution.
   */
  @Test
  public void testUpperBoundWithFixedAndUnmappedVariables() throws NoSuchFieldException {
    TypeVariable t = GenericClassType.forClass(PairHolder.class).getTypeParameters().get(0);
    TypeVariable f = GenericClassType.forClass(RigidHolder.class).getTypeParameters().get(0);
    assertTrue(
        new EagerReferenceBound(fieldType(PairHolder.class, "tAndX"))
            .isUpperBound(fieldType(RigidHolder.class, "fAndString"), new Substitution(t, f)));
  }

  /**
   * Tests that a class that extends {@code Outer<String>.Inner} is within the upper bound {@code
   * Outer<X>.Inner}, for an unknown {@code X}, even if an interface of the class mentions a class
   * that is not on the classpath. The test compiles the classes and then deletes the class file of
   * the missing class.
   */
  @Test
  public void testMemberClassUpperBoundIgnoresMissingInterface() throws Exception {
    Path dir = Files.createTempDirectory("missing-interface");
    Files.write(dir.resolve("Missing.java"), Collections.singletonList("public class Missing {}"));
    Files.write(
        dir.resolve("Outer.java"),
        Collections.singletonList("public class Outer<T> { public class Inner {} }"));
    Files.write(
        dir.resolve("Holder.java"),
        Collections.singletonList("public class Holder<X, S> { public Outer<X>.Inner inner; }"));
    Files.write(
        dir.resolve("Child.java"),
        Arrays.asList(
            "public class Child extends Outer<String>.Inner",
            "    implements java.util.function.Supplier<Missing> {",
            "  public Child(Outer<String> outer) {",
            "    outer.super();",
            "  }",
            "  public Missing get() { return null; }",
            "}"));
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    List<String> arguments = new ArrayList<>(Arrays.asList("-d", dir.toString()));
    for (String name : Arrays.asList("Missing", "Outer", "Holder", "Child")) {
      arguments.add(dir.resolve(name + ".java").toString());
    }
    assertEquals(0, compiler.run(null, null, null, arguments.toArray(new String[0])));
    Files.delete(dir.resolve("Missing.class"));
    try (URLClassLoader loader = new URLClassLoader(new URL[] {dir.toUri().toURL()})) {
      Class<?> holder = loader.loadClass("Holder");
      ClassOrInterfaceType child = ClassOrInterfaceType.forClass(loader.loadClass("Child"));
      assertTrue(
          new EagerReferenceBound(fieldType(holder, "inner"))
              .isUpperBound(child, firstUnknown(holder)));
    }
  }

  /**
   * Returns the return type of the method of this class with the given name.
   *
   * @param methodName the name of a method of this class that has no parameters
   * @return the return type of the method
   * @throws NoSuchMethodException if this class has no such method
   */
  private static ReferenceType returnType(String methodName) throws NoSuchMethodException {
    return ReferenceType.forType(method(methodName).getGenericReturnType());
  }

  /**
   * Returns the type of the given field.
   *
   * @param c a class
   * @param name the name of a field of {@code c}
   * @return the type of the field
   * @throws NoSuchFieldException if {@code c} has no field named {@code name}
   */
  private static ReferenceType fieldType(Class<?> c, String name) throws NoSuchFieldException {
    return ReferenceType.forType(c.getDeclaredField(name).getGenericType());
  }

  /**
   * A class with two sibling type parameters.
   *
   * @param <S> a type parameter
   * @param <U> a type parameter
   */
  @SuppressWarnings("unused")
  private static class Siblings<S, U> {}

  /**
   * For sibling type parameters {@code S} and {@code U} and the substitution {@code [S := Integer,
   * U := U]}, {@code U} is an unknown, so {@code List<U>} is a lower bound of {@code List<String>},
   * by choosing {@code String} for {@code U}. But {@code List<String>} is not a lower bound of
   * {@code List<U>}, whose type variable stands for itself.
   */
  @Test
  public void testCompoundLowerBoundWithUnknown() {
    List<TypeVariable> parameters = GenericClassType.forClass(Siblings.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable u = parameters.get(1);
    Substitution uIsUnknown =
        new Substitution(Arrays.asList(s, u), ReferenceType.forClass(Integer.class), u);
    assertTrue(uIsUnknown.isUnknown(u));
    GenericClassType list = GenericClassType.forClass(List.class);
    EagerReferenceBound listOfU = new EagerReferenceBound(list.instantiate(u));
    EagerReferenceBound listOfString =
        new EagerReferenceBound(list.instantiate(JavaTypes.STRING_TYPE));
    assertTrue(listOfString.hasLowerBound(listOfU, uIsUnknown));
    assertFalse(listOfU.hasLowerBound(listOfString, uIsUnknown));
  }

  /**
   * For sibling type parameters {@code S} and {@code U} and the substitution {@code [S := Integer,
   * U := U]}, {@code Map<U, U>} is a lower bound of {@code Map<String, String>}, by choosing {@code
   * String} for {@code U}, but not of {@code Map<String, Integer>}, since no single choice for
   * {@code U} is both {@code String} and {@code Integer}.
   */
  @Test
  public void testCompoundLowerBoundWithRepeatedUnknown() {
    List<TypeVariable> parameters = GenericClassType.forClass(Siblings.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable u = parameters.get(1);
    Substitution uIsUnknown =
        new Substitution(Arrays.asList(s, u), ReferenceType.forClass(Integer.class), u);
    GenericClassType map = GenericClassType.forClass(java.util.Map.class);
    EagerReferenceBound mapOfUU = new EagerReferenceBound(map.instantiate(u, u));
    EagerReferenceBound mapOfStringString =
        new EagerReferenceBound(map.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE));
    EagerReferenceBound mapOfStringInteger =
        new EagerReferenceBound(
            map.instantiate(JavaTypes.STRING_TYPE, ReferenceType.forClass(Integer.class)));
    assertTrue(mapOfStringString.hasLowerBound(mapOfUU, uIsUnknown));
    assertFalse(mapOfStringInteger.hasLowerBound(mapOfUU, uIsUnknown));
  }

  /** Fields whose types are maps with a wildcard value type. */
  @SuppressWarnings("unused") // the fields are read reflectively
  private static class WildcardValueMaps {
    /** A field whose type is {@code Map<String, ? extends Number>}. */
    java.util.Map<String, ? extends Number> stringToNumber;

    /** A field whose type is {@code Map<String, ? extends CharSequence>}. */
    java.util.Map<String, ? extends CharSequence> stringToCharSequence;
  }

  /**
   * For sibling type parameters {@code S} and {@code U} and the substitution {@code [S := Integer,
   * U := U]}, {@code Map<U, U>} is a lower bound of {@code Map<String, ? extends CharSequence>}, by
   * choosing {@code String} for {@code U}, but not of {@code Map<String, ? extends Number>}: the
   * key requires {@code String} for {@code U}, which {@code ? extends Number} does not contain.
   */
  @Test
  public void testCompoundLowerBoundWithUnknownInWildcardPosition() throws NoSuchFieldException {
    List<TypeVariable> parameters = GenericClassType.forClass(Siblings.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable u = parameters.get(1);
    Substitution uIsUnknown =
        new Substitution(Arrays.asList(s, u), ReferenceType.forClass(Integer.class), u);
    GenericClassType map = GenericClassType.forClass(java.util.Map.class);
    EagerReferenceBound mapOfUU = new EagerReferenceBound(map.instantiate(u, u));
    EagerReferenceBound stringToCharSequence =
        new EagerReferenceBound(fieldType(WildcardValueMaps.class, "stringToCharSequence"));
    EagerReferenceBound stringToNumber =
        new EagerReferenceBound(fieldType(WildcardValueMaps.class, "stringToNumber"));
    assertTrue(stringToCharSequence.hasLowerBound(mapOfUU, uIsUnknown));
    assertFalse(stringToNumber.hasLowerBound(mapOfUU, uIsUnknown));
  }

  /**
   * A class with sibling type parameters, one of which bounds another.
   *
   * @param <S> a type parameter
   * @param <X> a type parameter
   * @param <Y> a type parameter, bounded by {@code X}
   */
  @SuppressWarnings("unused")
  private static class DependentSiblings<S, X, Y extends X> {}

  /**
   * For sibling type parameters {@code <S, X, Y extends X>} and the substitution {@code [S :=
   * Object, X := X, Y := Y]}, {@code Map<X, Y>} is a lower bound of {@code Map<Number, Integer>},
   * by choosing {@code Number} for {@code X} and {@code Integer} for {@code Y}, but not of {@code
   * Map<String, Integer>}: {@code X} must be {@code String}, and {@code Integer} is not within the
   * bound {@code X} of {@code Y}.
   */
  @Test
  public void testCompoundLowerBoundWithDependentUnknowns() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(DependentSiblings.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable x = parameters.get(1);
    TypeVariable y = parameters.get(2);
    Substitution unknowns = new Substitution(Arrays.asList(s, x, y), JavaTypes.OBJECT_TYPE, x, y);
    assertTrue(unknowns.isUnknown(x));
    assertTrue(unknowns.isUnknown(y));
    GenericClassType map = GenericClassType.forClass(java.util.Map.class);
    EagerReferenceBound mapOfXY = new EagerReferenceBound(map.instantiate(x, y));
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    EagerReferenceBound mapOfNumberInteger =
        new EagerReferenceBound(map.instantiate(ReferenceType.forClass(Number.class), integerType));
    EagerReferenceBound mapOfStringInteger =
        new EagerReferenceBound(map.instantiate(JavaTypes.STRING_TYPE, integerType));
    assertTrue(mapOfNumberInteger.hasLowerBound(mapOfXY, unknowns));
    assertFalse(mapOfStringInteger.hasLowerBound(mapOfXY, unknowns));
  }
}
