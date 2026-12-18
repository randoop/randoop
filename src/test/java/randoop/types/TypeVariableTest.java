package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.types.test.VariablesInput;

public class TypeVariableTest {
  @Test
  public void testInstantiationPredicate() throws RandoopSpecificationError {
    Class<?> c = VariablesInput.class;
    Set<Method> methods =
        new TreeSet<>(
            new Comparator<Method>() {
              @Override
              public int compare(Method o1, Method o2) {
                return o1.getName().compareTo(o2.getName());
              }
            });
    Collections.addAll(methods, c.getDeclaredMethods());
    for (Method m : methods) {
      if (!m.getName().equals("$jacocoInit")) {
        TypedClassOperation operation = TypedOperation.forMethod(m).applyCaptureConversion();

        ReferenceType parameterType = (ReferenceType) operation.getInputTypes().get(1);
        TypeVariable variable;
        if (!parameterType.isVariable()) {
          ReferenceArgument argument =
              (ReferenceArgument) ((InstantiatedType) parameterType).getTypeArguments().get(0);
          parameterType = argument.getReferenceType();
        }
        assertTrue(parameterType.isVariable());
        variable = (TypeVariable) parameterType;
        if (!(m.getName().equals("m05")
            || m.getName().equals("m06")
            || m.getName().equals("m08"))) {
          assertTrue(
              "variable " + variable + " from " + m.getName() + " should be instantiable by String",
              variable.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
        }
        if (m.getName().equals("m05") || m.getName().equals("m06") || m.getName().equals("m08")) {
          assertFalse(
              "variable "
                  + variable
                  + " from "
                  + m.getName()
                  + " should not be instantiable by String",
              variable.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
        }
        assertTrue(
            "variable " + variable + " from " + m.getName() + " should be instantiable by Integer",
            variable.canBeInstantiatedBy(JavaTypes.INT_TYPE.toBoxedPrimitive()));
      }
    }
  }

  /**
   * A type parameter whose self-referential bound contains an array type.
   *
   * @param <T> the type parameter
   */
  static class SelfArrayBound<T extends Map<T, T[]>> {}

  /** A class that satisfies the bound of {@link SelfArrayBound}. */
  @SuppressWarnings("serial")
  static class SelfArrayMap extends HashMap<SelfArrayMap, SelfArrayMap[]> {}

  /**
   * A type parameter whose bound has a wildcard bounded by an array of the type parameter.
   *
   * @param <T> the type parameter
   */
  static class ArrayWildcardBound<T extends Collection<? extends T[]>> {}

  /** A class that satisfies the bound of {@link ArrayWildcardBound}. */
  @SuppressWarnings("serial")
  static class ArrayCollection extends ArrayList<ArrayCollection[]> {}

  @Test
  public void testArrayInLazyBound() {
    TypeVariable t = GenericClassType.forClass(SelfArrayBound.class).getTypeParameters().get(0);
    assertTrue(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(SelfArrayMap.class)));
    assertFalse(t.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  @Test
  public void testArrayInWildcardInLazyBound() {
    TypeVariable t = GenericClassType.forClass(ArrayWildcardBound.class).getTypeParameters().get(0);
    assertTrue(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(ArrayCollection.class)));
    assertFalse(t.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  /**
   * A type parameter whose bound refers to an array of the type parameter.
   *
   * @param <T> the type parameter
   */
  static class ComparableToArrayBound<T extends Comparable<T[]>> {}

  /** A class that satisfies the bound of {@link ComparableToArrayBound}. */
  abstract static class ComparableToArray implements Comparable<ComparableToArray[]> {}

  /**
   * A type parameter {@code U} whose bound has a wildcard bounded by an array of a sibling.
   *
   * @param <T> the component type
   * @param <U> the type parameter
   */
  static class ArrayOfSiblingBound<T, U extends Collection<? extends T[]>> {}

  /**
   * A type parameter, to substitute for another one.
   *
   * @param <V> the type parameter
   */
  static class OneParameter<V> {}

  @Test
  public void testSelfArrayInBound() {
    TypeVariable t =
        GenericClassType.forClass(ComparableToArrayBound.class).getTypeParameters().get(0);
    assertTrue(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(ComparableToArray.class)));
    assertFalse(t.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  @Test
  public void testSubstituteArrayInBoundTwice() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(ArrayOfSiblingBound.class).getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable u = parameters.get(1);
    TypeVariable v = GenericClassType.forClass(OneParameter.class).getTypeParameters().get(0);
    TypeVariable throughV =
        (TypeVariable)
            ((TypeVariable) u.substitute(new Substitution(t, v)))
                .substitute(new Substitution(v, JavaTypes.STRING_TYPE));
    TypeVariable direct = (TypeVariable) u.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    // Check each bound explicitly, so that the test fails if both paths leave T[] unresolved.
    String expectedString = "java.util.Collection<? extends java.lang.String[]>";
    assertEquals(expectedString, direct.getUpperTypeBound().toString());
    assertEquals(expectedString, throughV.getUpperTypeBound().toString());
    ReferenceType expectedType =
        GenericClassType.forClass(Collection.class)
            .instantiate(
                new WildcardType(
                    ParameterBound.forType(ArrayType.ofComponentType(JavaTypes.STRING_TYPE)),
                    true));
    assertEquals(expectedType, ((ReferenceBound) direct.getUpperTypeBound()).getBoundType());
    assertEquals(expectedType, ((ReferenceBound) throughV.getUpperTypeBound()).getBoundType());
    // Collection<? extends String[]>, constructed independently of substitution.
    ParameterBound expected =
        new EagerReferenceBound(
            new InstantiatedType(
                GenericClassType.forClass(Collection.class),
                Collections.<TypeArgument>singletonList(
                    new WildcardArgument(
                        new WildcardType(
                            new EagerReferenceBound(
                                ArrayType.ofComponentType(JavaTypes.STRING_TYPE)),
                            true)))));
    assertEquals(expected, direct.getUpperTypeBound());
    assertEquals(expected, throughV.getUpperTypeBound());
    assertEquals(direct.getUpperTypeBound(), throughV.getUpperTypeBound());
    // The substitution reaches the component type of the array in the wildcard bound.
    ReferenceType fieldExpected = fieldType("stringArrayWildcard");
    assertEquals(fieldExpected, ((ReferenceBound) direct.getUpperTypeBound()).getBoundType());
    assertEquals(fieldExpected, ((ReferenceBound) throughV.getUpperTypeBound()).getBoundType());
  }

  /**
   * Returns the type parameter at {@code index} among those that {@code c} declares, not counting
   * those of its enclosing classes.
   *
   * @param c a generic class
   * @param index the index of the type parameter
   * @return the type parameter that {@code c} declares at {@code index}
   */
  private static TypeVariable typeParameter(Class<?> c, int index) {
    return GenericClassType.forClass(c).directTypeParameters().get(index);
  }

  /**
   * Mutually recursive type parameters.
   *
   * @param <S> a type parameter whose bound refers to {@code T}
   * @param <T> a type parameter whose bound refers to {@code S}
   */
  static class MutualBound<S extends Comparable<T>, T extends List<S>> {}

  /**
   * Mutually recursive type parameters that {@code String} satisfies.
   *
   * @param <S> a type parameter whose bound refers to {@code T}
   * @param <T> a type parameter whose bound refers to {@code S}
   */
  static class MutualComparableBound<S extends Comparable<T>, T extends Comparable<S>> {}

  /**
   * Mutually recursive type parameters.
   *
   * @param <X> a type parameter whose bound refers to {@code Y}
   * @param <Y> a type parameter whose bound refers to {@code X}
   */
  static class ComparableToListBound<X extends Comparable<Y>, Y extends List<X>> {}

  /** A class that satisfies the bounds of {@link ComparableToListBound}, with Y := ArrayList. */
  abstract static class ComparableToListOfSelf
      implements Comparable<ArrayList<ComparableToListOfSelf>> {}

  /**
   * A type parameter {@code Y} whose bound refers to a sibling with a self-referential bound.
   *
   * @param <X> a type parameter with a self-referential bound
   * @param <Y> a type parameter bounded by a list of {@code X}
   */
  static class ListOfSelfComparableBound<X extends Comparable<X>, Y extends List<X>> {}

  /** A class that is comparable to a different class. */
  abstract static class ComparableToOther implements Comparable<String> {}

  /**
   * A type parameter with a self-referential bound.
   *
   * @param <T> the type parameter
   */
  static class SelfComparableBound<T extends Comparable<T>> {}

  /**
   * A type parameter {@code Y} bounded by a list of a sibling.
   *
   * @param <X> the element type
   * @param <Y> a type parameter bounded by {@code List<X>}
   */
  static class ListBound<X, Y extends List<X>> {}

  /**
   * A class in the style of a fluent assertion library, whose type parameter {@code SELF} refers to
   * its sibling {@code ACTUAL}.
   *
   * @param <SELF> the type of this assertion
   * @param <ACTUAL> the type of the value under test
   */
  abstract static class AbstractAssert<SELF extends AbstractAssert<SELF, ACTUAL>, ACTUAL> {}

  /** A concrete instantiation of {@link AbstractAssert}. */
  static class ConcreteAssert extends AbstractAssert<ConcreteAssert, String> {}

  /**
   * Fields whose types are used in tests.
   *
   * @param <T> a type parameter with a self-referential bound
   * @param <U> a type parameter with no bound
   */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class FieldTypes<T extends Comparable<T>, U> {
    /** A wildcard type whose lower bound is a type parameter. */
    Comparable<? super T> superT;

    /** A wildcard type whose lower bound is a type parameter with no bound. */
    Comparable<? super U> superU;

    /** A wildcard type whose lower bound is a parameterized type. */
    Comparable<? super Comparable<Object>> superComparableObject;

    /** An unbounded wildcard type. */
    Comparable<?> comparableWildcard;

    /** A wildcard type whose type parameter has a self-referential bound. */
    SelfComparableBound<?> selfComparableWildcard;

    /** A wildcard type with a lower bound. */
    Comparable<? super String> superStringWildcard;

    /** A wildcard type whose bound is an array type. */
    Collection<? extends String[]> stringArrayWildcard;
  }

  @Test
  public void testLazyBoundOfCaptureWithLowerBound() {
    TypeVariable capture = captureVariable("superStringWildcard");
    ParameterBound bound = new LazyReferenceBound(capture);
    // String is the lower bound of the capture of `? super String`.
    assertTrue(
        new EagerReferenceBound(JavaTypes.STRING_TYPE).isLowerBound(bound, Substitution.EMPTY));
    assertFalse(
        new EagerReferenceBound(JavaTypes.OBJECT_TYPE).isLowerBound(bound, Substitution.EMPTY));
  }

  @Test
  public void testUpperBoundOfBound() {
    ParameterBound numberBound =
        new EagerReferenceBound(ClassOrInterfaceType.forClass(Number.class));
    // The supplied bound is compared, not the receiver.
    assertFalse(
        numberBound.isUpperBound(
            new EagerReferenceBound(JavaTypes.OBJECT_TYPE), Substitution.EMPTY));
    assertTrue(
        numberBound.isUpperBound(
            new EagerReferenceBound(JavaTypes.INT_TYPE.toBoxedPrimitive()), Substitution.EMPTY));
  }

  @Test
  public void testVariableBoundResolvedToConcreteType() {
    TypeVariable k = typeParameter(SiblingBound.class, 0);
    TypeVariable v = typeParameter(SiblingBound.class, 1);
    ReferenceType number = ClassOrInterfaceType.forClass(Number.class);
    ReferenceType integer = JavaTypes.INT_TYPE.toBoxedPrimitive();
    assertTrue(v.canBeInstantiatedBy(integer, new Substitution(k, number)));
    assertFalse(v.canBeInstantiatedBy(JavaTypes.STRING_TYPE, new Substitution(k, number)));
  }

  @Test
  public void testVariableBoundResolvedToOtherVariable() {
    TypeVariable s = typeParameter(SiblingBound.class, 0);
    TypeVariable t = typeParameter(SiblingBound.class, 1);
    TypeVariable x = typeParameter(NumberBound.class, 0);
    ReferenceType integer = JavaTypes.INT_TYPE.toBoxedPrimitive();
    // S is unknown, so it can be Integer.
    assertTrue(t.canBeInstantiatedBy(integer, new Substitution(s, s)));
    // S is replaced by X, which stands for itself.  Integer is not known to be a subtype of X,
    // though Integer is within the bound of X.
    assertFalse(t.canBeInstantiatedBy(integer, new Substitution(s, x)));
  }

  /**
   * A type parameter whose bound is a sibling type parameter that has a bound of its own.
   *
   * @param <T> a type parameter bounded by {@code Number}
   * @param <U> a type parameter bounded by {@code T}
   */
  static class NumberSiblingBound<T extends Number, U extends T> {}

  @Test
  public void testVariableBoundFixedByIdentity() {
    TypeVariable t = typeParameter(NumberSiblingBound.class, 0);
    TypeVariable u = typeParameter(NumberSiblingBound.class, 1);
    ReferenceType integer = JavaTypes.INT_TYPE.toBoxedPrimitive();
    // T is unknown, so it can be Integer.
    assertTrue(u.canBeInstantiatedBy(integer, Substitution.EMPTY));
    assertTrue(u.canBeInstantiatedBy(integer, new Substitution(t, t)));
    // withIdentityFor maps T to itself, but T stands for itself, as for an instantiated type that
    // contains T.  Integer is not known to be a subtype of T.
    Substitution fixed =
        new Substitution(t, ClassOrInterfaceType.forClass(Number.class))
            .withIdentityFor(Collections.singletonList(t));
    assertTrue(fixed.mapsToItself(t));
    assertFalse(fixed.isUnknown(t));
    assertFalse(u.canBeInstantiatedBy(integer, fixed));
  }

  @Test
  public void testVariableBoundReplacedByCopy() {
    TypeVariable t = typeParameter(NumberSiblingBound.class, 0);
    TypeVariable u = typeParameter(NumberSiblingBound.class, 1);
    ReferenceType integer = JavaTypes.INT_TYPE.toBoxedPrimitive();
    TypeVariable copy =
        t.createCopyWithBounds(t.getLowerTypeBound(), new EagerReferenceBound(integer));
    // T is replaced by a copy of it, which stands for itself.  Integer is not known to be a
    // subtype of the copy, though Integer is within the bound of the copy.
    assertFalse(u.canBeInstantiatedBy(integer, new Substitution(t, copy)));
  }

  @Test
  public void testVariableBoundFixedByReplacement() {
    TypeVariable t = typeParameter(NumberSiblingBound.class, 0);
    TypeVariable u = typeParameter(NumberSiblingBound.class, 1);
    TypeVariable x = typeParameter(List.class, 0);
    ReferenceType integer = JavaTypes.INT_TYPE.toBoxedPrimitive();
    // T has no entry, but it occurs in the replacement of X, so it stands for itself.  Integer is
    // not known to be a subtype of T.
    Substitution fixed = new Substitution(x, t);
    assertTrue(fixed.isFixed(t));
    assertFalse(fixed.mapsToItself(t));
    assertFalse(u.canBeInstantiatedBy(integer, fixed));
  }

  /**
   * Tests that a lazy bound whose type variable the substitution fixes compares a type with that
   * type variable, which stands for itself, rather than choosing a type for it. {@link
   * LazyParameterBound} produces such a bound {@code T} from the bound {@code X} and the
   * substitution {@code [X := T]}.
   */
  @Test
  public void testLazyReferenceBoundFixedVariable() {
    TypeVariable t = typeParameter(NumberSiblingBound.class, 0);
    TypeVariable u = typeParameter(NumberSiblingBound.class, 1);
    TypeVariable x = typeParameter(List.class, 0);
    ReferenceType integer = JavaTypes.INT_TYPE.toBoxedPrimitive();
    LazyReferenceBound bound = new LazyReferenceBound(t);
    // T occurs in the replacement of X, so it stands for itself.
    assertFalse(bound.isUpperBound(integer, new Substitution(x, t)));
    // The substitution instantiates U, a sibling of T, so T is an unknown, which can be Integer.
    assertTrue(bound.isUpperBound(integer, new Substitution(u, integer)));
  }

  @Test
  public void testLazyReferenceBoundUsesSubstitutionForUnknownVariable() {
    TypeVariable k = typeParameter(PartiallySubstitutedRecursiveBound.class, 0);
    TypeVariable v = typeParameter(PartiallySubstitutedRecursiveBound.class, 1);
    ReferenceType integerKeyed = ClassOrInterfaceType.forClass(IntegerKeyedMapOfSelf.class);
    ReferenceType stringKeyed = ClassOrInterfaceType.forClass(StringKeyedMapOfSelf.class);
    Substitution kIsString = new Substitution(k, JavaTypes.STRING_TYPE);
    // V is unknown, but with K := String its bound is Map<String, List<V>>, which an
    // Integer-keyed map violates.
    LazyReferenceBound bound = new LazyReferenceBound(v);
    assertFalse(bound.isUpperBound(integerKeyed, kIsString));
    assertTrue(bound.isUpperBound(stringKeyed, kIsString));
    assertFalse(bound.isLowerBound(integerKeyed, kIsString));
    assertTrue(bound.isLowerBound(stringKeyed, kIsString));
  }

  /**
   * Returns the type of a field of {@link FieldTypes}.
   *
   * @param name the name of the field
   * @return the type of the field
   */
  private static ReferenceType fieldType(String name) {
    try {
      return (ReferenceType) Type.forType(FieldTypes.class.getDeclaredField(name).getGenericType());
    } catch (NoSuchFieldException e) {
      throw new AssertionError(e);
    }
  }

  /**
   * Returns the capture variable for the single wildcard argument of the type of a field of {@link
   * FieldTypes}.
   *
   * @param name the name of the field
   * @return the capture variable for the wildcard argument of the field's type
   */
  private static TypeVariable captureVariable(String name) {
    InstantiatedType captured = ((InstantiatedType) fieldType(name)).applyCaptureConversion();
    return (TypeVariable)
        ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
  }

  @Test
  public void testCaptureVariableCopy() {
    TypeVariable capture = captureVariable("selfComparableWildcard");
    TypeVariable copy =
        capture.createCopyWithBounds(
            capture.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    assertEquals(capture, copy);
    assertEquals(capture.hashCode(), copy.hashCode());
  }

  /**
   * A class with a field whose type has a wildcard with a type parameter as its lower bound.
   *
   * @param <U> a type parameter with no bound
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class SuperWildcardField<U> {
    /** A wildcard type whose lower bound is a type parameter with no bound. */
    Comparable<? super U> superU;
  }

  @Test
  public void testSubstitutedCaptureVariableCopy() throws NoSuchFieldException {
    InstantiatedType captured =
        ((InstantiatedType)
                Type.forType(SuperWildcardField.class.getDeclaredField("superU").getGenericType()))
            .applyCaptureConversion();
    TypeVariable capture =
        (TypeVariable) ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    // Substitution changes the lower bound of the capture of `? super U`, and its wildcard.
    ReferenceType copy =
        capture.substitute(
            new Substitution(typeParameter(SuperWildcardField.class, 0), JavaTypes.STRING_TYPE));
    assertTrue(copy instanceof CaptureTypeVariable);
    assertEquals(
        new EagerReferenceBound(JavaTypes.STRING_TYPE), ((TypeVariable) copy).getLowerTypeBound());
    assertEquals(capture, copy);
    assertEquals(capture.hashCode(), copy.hashCode());
  }

  /**
   * A class with a field whose type has a wildcard whose lower bound is a type parameter whose
   * bound mentions another type parameter.
   *
   * @param <X> the element type in the bound of {@code Y}
   * @param <Y> a type parameter bounded by {@code List<X>}
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class SuperBoundedVariableField<X, Y extends List<X>> {
    /** A wildcard type whose lower bound is a type parameter with a generic bound. */
    Comparable<? super Y> superY;

    /** The bound of {@code Y}, with {@code X := String}. */
    List<String> listOfString;
  }

  @Test
  public void testSubstitutionChangesBoundOfCaptureLowerBound() throws NoSuchFieldException {
    InstantiatedType captured =
        ((InstantiatedType)
                Type.forType(
                    SuperBoundedVariableField.class.getDeclaredField("superY").getGenericType()))
            .applyCaptureConversion();
    TypeVariable capture =
        (TypeVariable) ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    // The substitution changes only the bound of Y, which is the lower bound of the capture.  The
    // substituted lower bound equals the original one, but the copy must keep it.
    ReferenceType copy =
        capture.substitute(
            new Substitution(
                typeParameter(SuperBoundedVariableField.class, 0), JavaTypes.STRING_TYPE));
    assertTrue(copy instanceof CaptureTypeVariable);
    ParameterBound lowerBound = ((TypeVariable) copy).getLowerTypeBound();
    TypeVariable y = (TypeVariable) ((ReferenceBound) lowerBound).getBoundType();
    assertEquals(
        Type.forType(
            SuperBoundedVariableField.class.getDeclaredField("listOfString").getGenericType()),
        ((ReferenceBound) y.getUpperTypeBound()).getBoundType());
  }

  @Test
  public void testIdentitySubstitutionKeyedByCaptureVariableCopy() {
    TypeVariable capture = captureVariable("selfComparableWildcard");
    TypeVariable copy =
        capture.createCopyWithBounds(
            capture.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    ParameterBound lowerBound = capture.getLowerTypeBound();
    ParameterBound upperBound = capture.getUpperTypeBound();
    // An identity mapping keyed by an equal copy with other bounds preserves the receiver's bounds.
    ReferenceType result = capture.substitute(new Substitution(copy, copy));
    assertTrue(result instanceof TypeVariable);
    assertEquals(lowerBound, ((TypeVariable) result).getLowerTypeBound());
    assertEquals(upperBound, ((TypeVariable) result).getUpperTypeBound());
    // The substitution does not change the receiver either.
    assertEquals(lowerBound, capture.getLowerTypeBound());
    assertEquals(upperBound, capture.getUpperTypeBound());
  }

  @Test
  public void testCaptureOfSuperVariableInstantiatesAnotherCapture() throws NoSuchFieldException {
    java.lang.reflect.Type fieldType =
        SuperWildcardField.class.getDeclaredField("superU").getGenericType();
    TypeVariable capture =
        typeArgument(((InstantiatedType) Type.forType(fieldType)).applyCaptureConversion(), 0);
    TypeVariable otherCapture =
        typeArgument(((InstantiatedType) Type.forType(fieldType)).applyCaptureConversion(), 0);
    // The lower bound of each capture variable is U, which is a lower bound of U.  U is not
    // recursive, so the bound is eager; ReferenceBound.hasLowerBound treats eager and lazy bounds
    // alike.
    ParameterBound captureLowerBound = capture.getLowerTypeBound();
    assertTrue(captureLowerBound instanceof EagerReferenceBound);
    assertFalse(captureLowerBound instanceof LazyReferenceBound);
    assertTrue(otherCapture.isInstantiationOf(capture));
    // A lazy bound U also has U as a lower bound.
    ParameterBound lazyU = new LazyReferenceBound(typeParameter(SuperWildcardField.class, 0));
    assertTrue(lazyU.isLowerBound(lazyU, Substitution.EMPTY));
  }

  @Test
  public void testSubstitutionOfCaptureVariableCopy() {
    TypeVariable capture = captureVariable("selfComparableWildcard");
    TypeVariable copy =
        capture.createCopyWithBounds(
            capture.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    Substitution substitution = new Substitution(capture, JavaTypes.STRING_TYPE);
    // A substitution for a capture variable applies to a copy of it with different bounds.
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(copy));
    assertEquals(JavaTypes.STRING_TYPE, copy.substitute(substitution));
  }

  /**
   * A type parameter {@code W} bounded by a sibling {@code V} whose recursive bound mentions
   * another sibling {@code K}.
   *
   * @param <K> a type parameter
   * @param <V> a type parameter bounded by {@code Map<K, List<V>>}
   * @param <W> a type parameter bounded by {@code V}
   */
  static class PartiallySubstitutedRecursiveBound<K, V extends Map<K, List<V>>, W extends V> {}

  /** A map from {@code Integer} to lists of itself. */
  abstract static class IntegerKeyedMapOfSelf
      implements Map<Integer, List<IntegerKeyedMapOfSelf>> {}

  /** A map from {@code String} to lists of itself. */
  abstract static class StringKeyedMapOfSelf implements Map<String, List<StringKeyedMapOfSelf>> {}

  @Test
  public void testVariableBoundWithPartialSubstitution() {
    TypeVariable k = typeParameter(PartiallySubstitutedRecursiveBound.class, 0);
    TypeVariable w = typeParameter(PartiallySubstitutedRecursiveBound.class, 2);
    ReferenceType integerKeyed = ClassOrInterfaceType.forClass(IntegerKeyedMapOfSelf.class);
    ReferenceType stringKeyed = ClassOrInterfaceType.forClass(StringKeyedMapOfSelf.class);
    Substitution kIsString = new Substitution(k, JavaTypes.STRING_TYPE);
    // With K := String, V's bound is Map<String, List<V>>, which IntegerKeyedMapOfSelf violates.
    assertFalse(
        w.getUpperTypeBound()
            .isUpperBound(integerKeyed, kIsString.extend(new Substitution(w, integerKeyed))));
    assertTrue(
        w.getUpperTypeBound()
            .isUpperBound(stringKeyed, kIsString.extend(new Substitution(w, stringKeyed))));
  }

  @Test
  public void testVariableBoundInstantiatedInContext() {
    TypeVariable k = typeParameter(PartiallySubstitutedRecursiveBound.class, 0);
    TypeVariable v = typeParameter(PartiallySubstitutedRecursiveBound.class, 1);
    TypeVariable w = typeParameter(PartiallySubstitutedRecursiveBound.class, 2);
    ReferenceType integerKeyed = ClassOrInterfaceType.forClass(IntegerKeyedMapOfSelf.class);
    ReferenceType stringKeyed = ClassOrInterfaceType.forClass(StringKeyedMapOfSelf.class);
    // With V := StringKeyedMapOfSelf, W can be StringKeyedMapOfSelf but not IntegerKeyedMapOfSelf.
    Substitution context =
        new Substitution(k, JavaTypes.STRING_TYPE).extend(new Substitution(v, stringKeyed));
    assertTrue(w.canBeInstantiatedBy(stringKeyed, context));
    assertFalse(w.canBeInstantiatedBy(integerKeyed, context));
  }

  /**
   * A pair.
   *
   * @param <A> the type of the first element
   * @param <B> the type of the second element
   */
  interface Pair<A, B> {}

  /**
   * A type parameter whose bound contains a generic array type.
   *
   * @param <T> a type parameter bounded by {@code Pair<T, T[]>}
   */
  static class ArrayPairBound<T extends Pair<T, T[]>> {}

  /** A class that satisfies the bound of {@link ArrayPairBound}. */
  abstract static class SelfArrayPair implements Pair<SelfArrayPair, SelfArrayPair[]> {}

  /** A class that does not satisfy the bound of {@link ArrayPairBound}. */
  abstract static class SelfStringArrayPair implements Pair<SelfStringArrayPair, String[]> {}

  @Test
  public void testGenericArrayInLazyBound() {
    TypeVariable t = typeParameter(ArrayPairBound.class, 0);
    assertTrue(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(SelfArrayPair.class)));
    assertFalse(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(SelfStringArrayPair.class)));
  }

  /**
   * A type parameter whose bound contains a fixed array type.
   *
   * @param <T> a type parameter bounded by {@code Pair<T[], String[]>}
   */
  static class FixedArrayPairBound<T extends Pair<T[], String[]>> {}

  /** A class that satisfies the bound of {@link FixedArrayPairBound}. */
  abstract static class SelfArrayStringArrayPair
      implements Pair<SelfArrayStringArrayPair[], String[]> {}

  @Test
  public void testFixedArrayInLazyBound() {
    TypeVariable t = typeParameter(FixedArrayPairBound.class, 0);
    assertTrue(
        t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(SelfArrayStringArrayPair.class)));
  }

  /**
   * A type parameter bounded by another type parameter that has no bound.
   *
   * @param <K> a type parameter
   * @param <V> a type parameter bounded by {@code K}
   */
  static class UnboundedVariableBound<K, V extends K> {}

  @Test
  public void testInstantiatedVariableBound() {
    TypeVariable k = typeParameter(UnboundedVariableBound.class, 0);
    TypeVariable v = typeParameter(UnboundedVariableBound.class, 1);
    assertTrue(
        v.canBeInstantiatedBy(JavaTypes.STRING_TYPE, new Substitution(k, JavaTypes.OBJECT_TYPE)));
    assertFalse(
        v.canBeInstantiatedBy(JavaTypes.OBJECT_TYPE, new Substitution(k, JavaTypes.STRING_TYPE)));
  }

  /**
   * A bound that the substitution replaces by a type parameter of another declaration is fixed: no
   * type is chosen for that type parameter.
   */
  @Test
  public void testVariableBoundReplacedByOtherTypeParameter() {
    TypeVariable k = typeParameter(UnboundedVariableBound.class, 0);
    TypeVariable v = typeParameter(UnboundedVariableBound.class, 1);
    // The type parameter E of List, which is unbounded.
    TypeVariable other = typeParameter(List.class, 0);
    Substitution substitution = new Substitution(Arrays.asList(k, v), other, JavaTypes.STRING_TYPE);
    // String is not known to be a subtype of E.
    assertFalse(v.getUpperTypeBound().isUpperBound(JavaTypes.STRING_TYPE, substitution));
    assertFalse(new EagerReferenceBound(k).isUpperBound(JavaTypes.STRING_TYPE, substitution));
    assertFalse(
        GenericClassType.forClass(UnboundedVariableBound.class)
            .areWithinBounds(Arrays.<ReferenceType>asList(other, JavaTypes.STRING_TYPE)));
    assertTrue(
        GenericClassType.forClass(UnboundedVariableBound.class)
            .areWithinBounds(Arrays.<ReferenceType>asList(other, other)));
    assertTrue(
        GenericClassType.forClass(UnboundedVariableBound.class)
            .areWithinBounds(
                Arrays.<ReferenceType>asList(JavaTypes.OBJECT_TYPE, JavaTypes.STRING_TYPE)));
  }

  /**
   * A class with a type parameter bounded by a sibling type parameter that has no bound.
   *
   * @param <K> a type parameter
   * @param <T> a type parameter with no bound
   * @param <V> a type parameter bounded by {@code T}
   */
  static class SiblingVariableBound<K, T, V extends T> {}

  /**
   * A bound that the substitution puts in place of another type parameter is fixed, even when the
   * substitution leaves the bound itself unchanged: no type is chosen for it.
   */
  @Test
  public void testVariableBoundThatIsReplacementIsFixed() {
    TypeVariable k = typeParameter(SiblingVariableBound.class, 0);
    TypeVariable t = typeParameter(SiblingVariableBound.class, 1);
    TypeVariable v = typeParameter(SiblingVariableBound.class, 2);
    // K := T makes T fixed.  String is not known to be a subtype of T.
    Substitution substitution = new Substitution(k, t);
    assertFalse(v.canBeInstantiatedBy(JavaTypes.STRING_TYPE, substitution));
    assertFalse(new EagerReferenceBound(t).isUpperBound(JavaTypes.STRING_TYPE, substitution));
    assertTrue(v.canBeInstantiatedBy(t, substitution));
  }

  /**
   * A lazy lower bound that the substitution replaces by a type parameter of another declaration is
   * fixed: no type is chosen for that type parameter.
   */
  @Test
  public void testLazyLowerBoundReplacedByOtherTypeParameter() {
    TypeVariable k = typeParameter(UnboundedVariableBound.class, 0);
    // The type parameter E of List, which is unbounded.
    TypeVariable other = typeParameter(List.class, 0);
    Substitution substitution = new Substitution(k, other);
    LazyReferenceBound bound = new LazyReferenceBound(k);
    // E is not known to be a subtype of String.
    assertFalse(bound.isLowerBound(JavaTypes.STRING_TYPE, substitution));
    assertTrue(bound.isLowerBound(JavaTypes.OBJECT_TYPE, substitution));
  }

  /**
   * A class with a type parameter bounded by a type parameter that is bounded by another.
   *
   * @param <A> a type parameter
   * @param <K> a type parameter bounded by {@code A}
   * @param <V> a type parameter bounded by {@code K}
   */
  static class ChainedVariableBound<A, K extends A, V extends K> {}

  /**
   * Declares a method whose parameter type has a wildcard with a lower bound.
   *
   * @param list a list
   */
  static void superIntegers(List<? super Integer> list) {}

  /**
   * A capture variable that the substitution puts in place of a type parameter is fixed, and the
   * comparison with it uses its own bounds, even when the substitution changes the bound of that
   * type parameter: for {@code <A, K extends A, V extends K>} with {@code A := Number} and {@code K
   * := CAP}, where {@code CAP} is the capture of {@code ? super Integer}, {@code Integer} is within
   * the bound of {@code V}.
   */
  @Test
  public void testReplacementCaptureVariableKeepsItsBounds() throws NoSuchMethodException {
    java.lang.reflect.Type superInteger =
        ((java.lang.reflect.ParameterizedType)
                TypeVariableTest.class.getDeclaredMethod("superIntegers", List.class)
                    .getGenericParameterTypes()[0])
            .getActualTypeArguments()[0];
    CaptureTypeVariable capture = new CaptureTypeVariable(WildcardArgument.forType(superInteger));
    TypeVariable a = typeParameter(ChainedVariableBound.class, 0);
    TypeVariable k = typeParameter(ChainedVariableBound.class, 1);
    TypeVariable v = typeParameter(ChainedVariableBound.class, 2);
    Substitution substitution =
        new Substitution(Arrays.asList(a, k), ClassOrInterfaceType.forClass(Number.class), capture);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    assertTrue(v.canBeInstantiatedBy(integerType, substitution));
    assertTrue(new EagerReferenceBound(k).isUpperBound(integerType, substitution));
    assertTrue(new LazyReferenceBound(k).isUpperBound(integerType, substitution));
    assertFalse(v.canBeInstantiatedBy(JavaTypes.STRING_TYPE, substitution));
  }

  /**
   * A type variable that the substitution puts in a variable bound stands for itself, not for an
   * unknown type.
   */
  @Test
  public void testVariableBoundReplacedByFixedVariable() {
    TypeVariable k = typeParameter(UnboundedVariableBound.class, 0);
    TypeVariable v = typeParameter(UnboundedVariableBound.class, 1);
    TypeVariable e = typeParameter(List.class, 0);
    // K is E, which stands for itself.  String is not known to be a subtype of E.
    assertFalse(v.canBeInstantiatedBy(JavaTypes.STRING_TYPE, new Substitution(k, e)));
    // K is unknown, so it can be String or a supertype of String.
    assertTrue(v.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  /** Mapping a capture variable to itself keeps a copy of it and the copy's bounds. */
  @Test
  public void testIdentitySubstitutionKeepsCaptureVariableCopy() {
    TypeVariable capture = captureVariable("selfComparableWildcard");
    TypeVariable copy =
        capture.createCopyWithBounds(
            capture.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    assertSame(copy, copy.substitute(new Substitution(capture, capture)));
  }

  @Test
  public void testSubstitutionOfTypeParameterCopy() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    // Substituting into the bound of Y creates a copy of Y whose bound is List<String>.
    TypeVariable copy = (TypeVariable) y.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    assertEquals(y, copy);
    assertEquals(y.hashCode(), copy.hashCode());
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    // A substitution for a type parameter applies to a copy of it with different bounds.
    Substitution substitution = new Substitution(y, listOfString);
    assertEquals(listOfString, substitution.get(copy));
    assertEquals(listOfString, copy.substitute(substitution));
  }

  /**
   * Returns the type that is the upper bound of the given type variable.
   *
   * @param variable a type variable whose upper bound is a {@link ReferenceBound}
   * @return the type of the upper bound of {@code variable}
   */
  private static ReferenceType upperBoundType(ReferenceType variable) {
    return ((ReferenceBound) ((TypeVariable) variable).getUpperTypeBound()).getBoundType();
  }

  /** Substitution into an array type changes the bound of its component type variable. */
  @Test
  public void testSubstitutionChangesBoundOfArrayComponent() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    ArrayType result =
        ArrayType.ofComponentType(y).substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    assertEquals(listOfString, upperBoundType((ReferenceType) result.getComponentType()));
  }

  /** Substitution into a wildcard type changes the bound of the type variable in its bound. */
  @Test
  public void testSubstitutionChangesBoundOfWildcardBound() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    WildcardType wildcard = new WildcardType(new EagerReferenceBound(y), true);
    WildcardType result = wildcard.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    assertEquals(
        listOfString, upperBoundType(((ReferenceBound) result.getTypeBound()).getBoundType()));
  }

  /** Substitution into a capture variable changes the bound of the type variable in its bound. */
  @Test
  public void testSubstitutionChangesBoundOfCaptureVariableBound() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    CaptureTypeVariable capture =
        new CaptureTypeVariable(
            new WildcardArgument(new WildcardType(new EagerReferenceBound(y), true)));
    ReferenceType result = capture.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    assertEquals(listOfString, upperBoundType(upperBoundType(result)));
  }

  /** Bounds whose types are copies of a type variable are equal and have equal hash codes. */
  @Test
  public void testBoundsOfTypeVariableCopiesAreEqual() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    TypeVariable copy = (TypeVariable) y.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    ParameterBound bound = new EagerReferenceBound(y);
    ParameterBound copyBound = new LazyReferenceBound(copy);
    assertEquals(bound, copyBound);
    assertEquals(bound.hashCode(), copyBound.hashCode());
  }

  /**
   * Substitutions that map a type variable to copies of a type variable with different bounds are
   * inconsistent, and cannot be merged.
   */
  @Test
  public void testSubstitutionsToTypeVariableCopiesAreInconsistent() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    TypeVariable copy = (TypeVariable) y.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    Substitution toY = new Substitution(x, y);
    Substitution toCopy = new Substitution(x, copy);
    assertFalse(toY.isConsistentWith(toCopy));
    assertFalse(toCopy.isConsistentWith(toY));
    try {
      toY.extend(toCopy);
      throw new AssertionError("extend should reject a copy with other bounds");
    } catch (IllegalArgumentException expected) {
      // expected
    }
    Substitution toSameY = new Substitution(x, y);
    assertTrue(toY.isConsistentWith(toSameY));
    assertEquals(toY, toY.extend(toSameY));
  }

  /**
   * Substitutions that map a type variable to equal types that contain a type variable and, at
   * another occurrence, either it or a copy of it with different bounds are inconsistent.
   */
  @Test
  public void testSubstitutionsToTypesWithRepeatedTypeVariableCopiesAreInconsistent() {
    TypeVariable k = typeParameter(VariableBound.class, 0);
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    TypeVariable copy = (TypeVariable) y.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    GenericClassType map = GenericClassType.forClass(Map.class);
    InstantiatedType mapYY = map.instantiate(y, y);
    InstantiatedType mapYCopy = map.instantiate(y, copy);
    assertEquals(mapYY, mapYCopy);
    assertTrue(TypeVariable.areIdentical(mapYY, map.instantiate(y, y)));
    assertFalse(TypeVariable.areIdentical(mapYY, mapYCopy));
    assertFalse(new Substitution(k, mapYY).isConsistentWith(new Substitution(k, mapYCopy)));
  }

  /**
   * Wildcards bounded by the two representations of the generic form of a class are identical if
   * they have the same direction.
   */
  @Test
  public void testWildcardsOfGenericFormRepresentationsAreIdentical() {
    GenericClassType list = JDKTypes.LIST_TYPE;
    InstantiatedType listOfE = list.toInstantiatedType();
    WildcardType extendsList = new WildcardType(new EagerReferenceBound(list), true);
    WildcardType extendsListOfE = new WildcardType(new EagerReferenceBound(listOfE), true);
    WildcardType superListOfE = new WildcardType(new EagerReferenceBound(listOfE), false);
    WildcardType extendsSet = new WildcardType(new EagerReferenceBound(JDKTypes.SET_TYPE), true);
    assertTrue(TypeVariable.areIdentical(extendsList, extendsListOfE));
    assertFalse(TypeVariable.areIdentical(extendsList, superListOfE));
    assertFalse(TypeVariable.areIdentical(extendsList, extendsSet));
  }

  /**
   * Arrays of the two representations of the generic form of a class, a {@link GenericClassType}
   * and an {@link InstantiatedType}, are identical, as the representations themselves are.
   */
  @Test
  public void testArraysOfGenericFormRepresentationsAreIdentical() {
    GenericClassType list = JDKTypes.LIST_TYPE;
    InstantiatedType listOfE = list.toInstantiatedType();
    assertTrue(TypeVariable.areIdentical(list, listOfE));
    assertTrue(
        TypeVariable.areIdentical(
            ArrayType.ofComponentType(list), ArrayType.ofComponentType(listOfE)));
    assertFalse(
        TypeVariable.areIdentical(
            ArrayType.ofComponentType(list), ArrayType.ofComponentType(JDKTypes.SET_TYPE)));
    assertTrue(
        TypeVariable.areIdentical(
            ArrayType.ofComponentType(JavaTypes.INT_TYPE),
            ArrayType.ofComponentType(JavaTypes.INT_TYPE)));
    assertFalse(
        TypeVariable.areIdentical(
            ArrayType.ofComponentType(JavaTypes.INT_TYPE),
            ArrayType.ofComponentType(JavaTypes.LONG_TYPE)));

    // The same holds for such arrays as type arguments.
    InstantiatedType listOfListArray = list.instantiate(ArrayType.ofComponentType(list));
    InstantiatedType listOfListOfEArray = list.instantiate(ArrayType.ofComponentType(listOfE));
    assertTrue(TypeVariable.areIdentical(listOfListArray, listOfListOfEArray));
    assertFalse(
        TypeVariable.areIdentical(
            listOfListArray, list.instantiate(ArrayType.ofComponentType(JDKTypes.SET_TYPE))));
    // A raw type is not identical to a parameterized type.
    assertFalse(TypeVariable.areIdentical(list.getRawtype(), listOfListArray));
  }

  /**
   * The capture variable of {@code ? super Number} can be a supertype of an array type, by being
   * instantiated to {@code Object}.
   */
  @Test
  public void testCaptureVariableCanBeSupertypeOfArray() {
    CaptureTypeVariable superNumber =
        new CaptureTypeVariable(
            new WildcardArgument(
                new WildcardType(
                    new EagerReferenceBound(ClassOrInterfaceType.forClass(Number.class)), false)));
    ArrayType stringArray = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);
    assertTrue(superNumber.canBeSupertypeOf(stringArray, Substitution.EMPTY));
    assertTrue(superNumber.canBeSupertypeOf(JavaTypes.STRING_TYPE, Substitution.EMPTY));

    // An upper bound of Number leaves no supertype of String[] to instantiate the capture variable.
    CaptureTypeVariable extendsNumber =
        new CaptureTypeVariable(
            new WildcardArgument(
                new WildcardType(
                    new EagerReferenceBound(ClassOrInterfaceType.forClass(Number.class)), true)));
    assertFalse(extendsNumber.canBeSupertypeOf(stringArray, Substitution.EMPTY));
  }

  @Test
  public void testMutuallyRecursiveBound() {
    TypeVariable s = typeParameter(MutualBound.class, 0);
    // S := String would need a T that is both a List<String> and the T in Comparable<T>.
    assertFalse(s.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
    assertNull(ReferenceType.getInstantiatingSubstitutionforTypeVariable(JavaTypes.STRING_TYPE, s));

    TypeVariable comparableS = typeParameter(MutualComparableBound.class, 0);
    // S := String and T := String.
    assertTrue(comparableS.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
    assertNotNull(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(
            JavaTypes.STRING_TYPE, comparableS));
  }

  @Test
  public void testMutuallyRecursiveInstantiation() {
    TypeVariable x = typeParameter(ComparableToListBound.class, 0);
    // X := ComparableToListOfSelf and Y := ArrayList<ComparableToListOfSelf>.
    assertTrue(x.canBeInstantiatedBy(ClassOrInterfaceType.forClass(ComparableToListOfSelf.class)));
    assertFalse(x.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  @Test
  public void testSiblingInBoundOfCandidate() {
    TypeVariable x = typeParameter(ListOfSelfComparableBound.class, 0);
    TypeVariable y = typeParameter(ListOfSelfComparableBound.class, 1);
    GenericClassType list = GenericClassType.forClass(List.class);
    // X := ComparableToOther does not satisfy X's bound Comparable<X>.
    assertFalse(
        y.canBeInstantiatedBy(
            list.instantiate(ClassOrInterfaceType.forClass(ComparableToOther.class))));
    assertTrue(y.canBeInstantiatedBy(list.instantiate(JavaTypes.STRING_TYPE)));
    // List<X> satisfies Y's bound, although X occurs in the replacement for Y.
    assertNotNull(
        ReferenceType.getInstantiatingSubstitutionforTypeVariable(list.instantiate(x), y));
  }

  @Test
  public void testSiblingTypeParameter() {
    TypeVariable self = typeParameter(AbstractAssert.class, 0);
    assertTrue(self.canBeInstantiatedBy(ClassOrInterfaceType.forClass(ConcreteAssert.class)));
    assertFalse(self.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  @Test
  public void testLazyReferenceBoundToUnmappedVariable() {
    LazyReferenceBound bound = new LazyReferenceBound(typeParameter(SelfComparableBound.class, 0));
    assertTrue(bound.isUpperBound(JavaTypes.STRING_TYPE, Substitution.EMPTY));
    assertFalse(bound.isUpperBound(JavaTypes.OBJECT_TYPE, Substitution.EMPTY));
  }

  @Test
  public void testLazyReferenceLowerBoundToUnmappedVariable() {
    // The bound is the unknown type variable T, with T extends Comparable<T>.  The argument is
    // within the bound if it can instantiate T.  Object cannot, because Object is not a
    // Comparable<Object>.
    LazyReferenceBound bound = new LazyReferenceBound(typeParameter(SelfComparableBound.class, 0));
    assertTrue(bound.isLowerBound(JavaTypes.STRING_TYPE, Substitution.EMPTY));
    assertFalse(bound.isLowerBound(JavaTypes.OBJECT_TYPE, Substitution.EMPTY));
  }

  /**
   * Returns a copy of the given type variable, distinct from it, whose upper bound is an eager
   * representation of the same type as the given type variable's upper bound.
   *
   * @param t a type variable
   * @return a distinct copy of {@code t} whose upper bound is resolved
   */
  private static TypeVariable copyWithResolvedBound(TypeVariable t) {
    ParameterBound bound = t.getUpperTypeBound();
    if (bound instanceof LazyParameterBound) {
      ParameterBound converted = ((LazyParameterBound) bound).toReferenceBound();
      assertNotNull(t.toString(), converted);
      bound = converted;
    }
    if (bound instanceof ReferenceBound) {
      bound = new EagerReferenceBound(((ReferenceBound) bound).getBoundType());
    }
    return t.createCopyWithBounds(t.getLowerTypeBound(), bound);
  }

  @Test
  public void testCopyWithResolvedBound() {
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    TypeVariable copy = copyWithResolvedBound(t);
    assertNotSame(t, copy);
    assertTrue(copy.getUpperTypeBound() instanceof EagerReferenceBound);
    assertEquals(t, copy);
    assertTrue(copy.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
    assertFalse(copy.canBeInstantiatedBy(JavaTypes.OBJECT_TYPE));
    // The copy's bound refers to the copy itself, not to an unknown.
    assertFalse(copy.canBeInstantiatedBy(ClassOrInterfaceType.forClass(ComparableToOther.class)));
    // Comparing the lazy bound with the copy's resolved bound terminates.
    assertTrue(t.isIdenticalTo(copy));
    assertTrue(copy.isIdenticalTo(t));
  }

  /** Comparing type variables with recursive bounds to copies of themselves terminates. */
  @Test
  public void testIdenticalToCopyOfRecursiveBound() {
    Class<?>[] classes = {
      WildcardSelfBound.class,
      ExtendsWildcardSelfBound.class,
      NestedSelfBound.class,
      MutualBound.class,
      MutualComparableBound.class,
      AbstractAssert.class
    };
    for (Class<?> c : classes) {
      TypeVariable t = typeParameter(c, 0);
      TypeVariable copy = copyWithResolvedBound(t);
      assertNotSame(c.getName(), t, copy);
      assertTrue(c.getName(), t.isIdenticalTo(copy));
      assertTrue(c.getName(), copy.isIdenticalTo(t));
    }
  }

  @Test
  public void testIdentitySubstitutionKeepsCopy() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    TypeVariable copy = (TypeVariable) y.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    assertEquals(listOfString, ((ReferenceBound) copy.getUpperTypeBound()).getBoundType());
    // A copy is the same type variable as the original.
    assertEquals(y, copy);
    assertEquals(y.hashCode(), copy.hashCode());
    // Mapping the type variable to itself keeps the copy's bound.
    TypeVariable result = (TypeVariable) copy.substitute(new Substitution(y, y));
    assertEquals(listOfString, ((ReferenceBound) result.getUpperTypeBound()).getBoundType());
  }

  /**
   * A class whose type parameter {@code Z} has a bound that mentions a type parameter whose bound
   * mentions {@code Z}, so the bound of {@code Z} is a {@link LazyParameterBound}.
   *
   * @param <X> the key type
   * @param <Y> a type parameter bounded by {@code Map<X, Z>}
   * @param <Z> a type parameter bounded by {@code List<Y>}
   */
  static class ListOfMapBound<X, Y extends Map<X, Z>, Z extends List<Y>> {}

  @Test
  public void testSubstitutionAppliesToBoundOfVariableMappedToItself() {
    TypeVariable x = typeParameter(ListOfMapBound.class, 0);
    TypeVariable y = typeParameter(ListOfMapBound.class, 1);
    TypeVariable z = typeParameter(ListOfMapBound.class, 2);
    assertTrue(z.getUpperTypeBound() instanceof LazyParameterBound);
    // The substitution maps Y to itself, but it changes the bound of Y to Map<String, Z>.
    Substitution substitution = new Substitution(Arrays.asList(x, y), JavaTypes.STRING_TYPE, y);
    TypeVariable result = (TypeVariable) z.substitute(substitution);
    InstantiatedType boundOfZ = (InstantiatedType) upperBoundType(result);
    ReferenceType argument =
        ((ReferenceArgument) boundOfZ.getTypeArguments().get(0)).getReferenceType();
    assertEquals(y, argument);
    InstantiatedType mapFromString =
        GenericClassType.forClass(Map.class).instantiate(JavaTypes.STRING_TYPE, z);
    ParameterBound boundOfArgument = ((TypeVariable) argument).getUpperTypeBound();
    assertTrue(boundOfArgument instanceof ReferenceBound);
    assertEquals(mapFromString, ((ReferenceBound) boundOfArgument).getBoundType());
  }

  @Test
  public void testSubstitutionAppliesToBoundOfMappedCopy() {
    TypeVariable x = typeParameter(ListOfMapBound.class, 0);
    TypeVariable y = typeParameter(ListOfMapBound.class, 1);
    TypeVariable z = typeParameter(ListOfMapBound.class, 2);
    // A copy of Y whose bound is Map<String, Z>.
    TypeVariable yString = (TypeVariable) y.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    InstantiatedType mapFromString =
        GenericClassType.forClass(Map.class).instantiate(JavaTypes.STRING_TYPE, z);
    assertEquals(mapFromString, upperBoundType(yString));
    // The substitution maps the copy to itself, so the bound of Y is that of the copy, which does
    // not contain X.
    Substitution substitution =
        new Substitution(Arrays.asList(x, yString), JavaTypes.INT_TYPE.toBoxedPrimitive(), yString);
    TypeVariable result = (TypeVariable) z.substitute(substitution);
    InstantiatedType boundOfZ = (InstantiatedType) upperBoundType(result);
    ReferenceType argument =
        ((ReferenceArgument) boundOfZ.getTypeArguments().get(0)).getReferenceType();
    assertEquals(y, argument);
    assertEquals(mapFromString, upperBoundType(argument));
  }

  /**
   * A class whose type parameter {@code Z} has a bound with a wildcard whose lower bound is a type
   * parameter whose bound mentions {@code Z}, so the bound of {@code Z} is a {@link
   * LazyParameterBound}.
   *
   * @param <X> the key type
   * @param <Y> a type parameter bounded by {@code Map<X, Z>}
   * @param <Z> a type parameter bounded by {@code Collection<? super Y>}
   */
  static class CollectionOfSuperMapBound<X, Y extends Map<X, Z>, Z extends Collection<? super Y>> {}

  @Test
  public void testSubstitutionAppliesToLowerBoundOfVariableMappedToItself() {
    TypeVariable x = typeParameter(CollectionOfSuperMapBound.class, 0);
    TypeVariable y = typeParameter(CollectionOfSuperMapBound.class, 1);
    TypeVariable z = typeParameter(CollectionOfSuperMapBound.class, 2);
    assertTrue(z.getUpperTypeBound() instanceof LazyParameterBound);
    // The substitution maps Y to itself, but it changes the bound of Y to Map<String, Z>.
    Substitution substitution = new Substitution(Arrays.asList(x, y), JavaTypes.STRING_TYPE, y);
    TypeVariable result = (TypeVariable) z.substitute(substitution);
    InstantiatedType boundOfZ = (InstantiatedType) upperBoundType(result);
    ParameterBound lowerBound =
        ((WildcardArgument) boundOfZ.getTypeArguments().get(0)).getTypeBound();
    assertTrue(lowerBound instanceof ReferenceBound);
    ReferenceType lowerBoundType = ((ReferenceBound) lowerBound).getBoundType();
    assertEquals(y, lowerBoundType);
    InstantiatedType mapFromString =
        GenericClassType.forClass(Map.class).instantiate(JavaTypes.STRING_TYPE, z);
    assertEquals(mapFromString, upperBoundType(lowerBoundType));
  }

  /**
   * A class whose type parameter {@code Z} has a bound with a wildcard whose upper bound is a type
   * parameter whose bound mentions {@code Z}, so the bound of {@code Z} is a {@link
   * LazyParameterBound}.
   *
   * @param <X> the key type
   * @param <Y> a type parameter bounded by {@code Map<X, Z>}
   * @param <Z> a type parameter bounded by {@code List<? extends Y>}
   */
  static class ListOfExtendsMapBound<X, Y extends Map<X, Z>, Z extends List<? extends Y>> {}

  @Test
  public void testSubstitutionAppliesToUpperBoundOfMappedCopy() {
    TypeVariable x = typeParameter(ListOfExtendsMapBound.class, 0);
    TypeVariable y = typeParameter(ListOfExtendsMapBound.class, 1);
    TypeVariable z = typeParameter(ListOfExtendsMapBound.class, 2);
    assertTrue(z.getUpperTypeBound() instanceof LazyParameterBound);
    // A copy of Y whose bound is Map<String, Z>.
    TypeVariable yString = (TypeVariable) y.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    InstantiatedType mapFromString =
        GenericClassType.forClass(Map.class).instantiate(JavaTypes.STRING_TYPE, z);
    assertEquals(mapFromString, upperBoundType(yString));
    // The substitution maps the copy to itself, so the bound of Y is that of the copy, which does
    // not contain X.
    Substitution substitution =
        new Substitution(Arrays.asList(x, yString), JavaTypes.INT_TYPE.toBoxedPrimitive(), yString);
    TypeVariable result = (TypeVariable) z.substitute(substitution);
    InstantiatedType boundOfZ = (InstantiatedType) upperBoundType(result);
    ParameterBound upperBound =
        ((WildcardArgument) boundOfZ.getTypeArguments().get(0)).getTypeBound();
    assertTrue(upperBound instanceof ReferenceBound);
    ReferenceType wildcardBoundType = ((ReferenceBound) upperBound).getBoundType();
    assertEquals(y, wildcardBoundType);
    assertEquals(mapFromString, upperBoundType(wildcardBoundType));
  }

  @Test
  public void testCopyOfSelfBoundedVariableIsIdentical() {
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    TypeVariable copy = (TypeVariable) t.substitute(new Substitution(t, t));
    assertTrue(t.isIdenticalTo(copy));
    assertTrue(copy.isIdenticalTo(t));
  }

  /**
   * A class with a generic method and a generic inner class, whose type parameters' bounds refer to
   * the class's type parameter.
   *
   * @param <E> the class's type parameter
   */
  static class Outer<E> {
    /**
     * A generic method.
     *
     * @param <T> a type parameter bounded by a list of the class's type parameter
     */
    <T extends List<E>> void m() {}

    /**
     * A generic inner class.
     *
     * @param <T> a type parameter bounded by {@code E}
     */
    class Inner<T extends E> {}
  }

  @Test
  public void testSubstituteCopyForOriginal() {
    TypeVariable e = typeParameter(Outer.class, 0);
    // Not typeParameter(Outer.Inner.class, 0), which is E if the cached GenericClassType for Inner
    // has its enclosing type set.
    TypeVariable t = TypeVariable.forType(Outer.Inner.class.getTypeParameters()[0]);
    TypeVariable copy = (TypeVariable) t.substitute(new Substitution(e, JavaTypes.STRING_TYPE));
    // The copy has other bounds than t, so that the assertion below distinguishes them.
    assertNotSame(t, copy);
    assertEquals(JavaTypes.STRING_TYPE, ReferenceBound.asReferenceType(copy.getUpperTypeBound()));
    // Substituting a copy with other bounds yields that copy.
    TypeVariable result = (TypeVariable) t.substitute(new Substitution(t, copy));
    assertEquals(JavaTypes.STRING_TYPE, ReferenceBound.asReferenceType(result.getUpperTypeBound()));
  }

  /** Substituting a copy with other bounds for a variable whose bound changes yields that copy. */
  @Test
  public void testSubstituteCopyForVariableWithChangedBound() {
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    TypeVariable copy =
        t.createCopyWithBounds(
            t.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    assertSame(copy, t.substitute(new Substitution(t, copy)));
  }

  /** Every occurrence of a type variable is compared, not only the first. */
  @Test
  public void testAreIdenticalComparesRepeatedOccurrences() {
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    TypeVariable copy =
        t.createCopyWithBounds(
            t.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    GenericClassType mapType = GenericClassType.forClass(Map.class);
    InstantiatedType mapTT = mapType.instantiate(t, t);
    InstantiatedType mapTCopy = mapType.instantiate(t, copy);
    // Copies of a type variable are equal, even though their bounds differ.
    assertEquals(mapTT, mapTCopy);
    assertTrue(TypeVariable.areIdentical(mapTT, mapType.instantiate(t, t)));
    assertFalse(TypeVariable.areIdentical(mapTT, mapTCopy));
    assertFalse(TypeVariable.areIdentical(mapTCopy, mapTT));
    assertFalse(
        TypeVariable.areIdentical(ParameterBound.forType(mapTT), ParameterBound.forType(mapTCopy)));

    // The same holds within an array type and within a wildcard bound.
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType listOfMapTT = listType.instantiate(ArrayType.ofComponentType(mapTT));
    InstantiatedType listOfMapTCopy = listType.instantiate(ArrayType.ofComponentType(mapTCopy));
    assertEquals(listOfMapTT, listOfMapTCopy);
    assertFalse(TypeVariable.areIdentical(listOfMapTT, listOfMapTCopy));
    InstantiatedType extendsTT =
        new InstantiatedType(
            listType,
            Collections.<TypeArgument>singletonList(
                new WildcardArgument(new WildcardType(new EagerReferenceBound(mapTT), true))));
    InstantiatedType extendsTCopy =
        new InstantiatedType(
            listType,
            Collections.<TypeArgument>singletonList(
                new WildcardArgument(new WildcardType(new EagerReferenceBound(mapTCopy), true))));
    assertEquals(extendsTT, extendsTCopy);
    assertFalse(TypeVariable.areIdentical(extendsTT, extendsTCopy));
  }

  /** Substituting a copy with other bounds for a capture variable yields that copy. */
  @Test
  public void testSubstituteCopyForCaptureVariableWithChangedBound() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    CaptureTypeVariable capture =
        new CaptureTypeVariable(
            new WildcardArgument(new WildcardType(new EagerReferenceBound(y), true)));
    TypeVariable copy =
        capture.createCopyWithBounds(
            capture.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    // The substitution changes the bound of the capture variable, because it maps X.
    Substitution substitution =
        new Substitution(Arrays.asList(capture, x), copy, JavaTypes.STRING_TYPE);
    assertSame(copy, capture.substitute(substitution));
  }

  /**
   * Converting a capture variable that a substitution maps a type parameter to can add a type
   * variable to the bounds of the capture variable. That type variable then occurs in a
   * replacement, so it does not stand for an unknown type, even if the substitution was queried
   * before the conversion.
   */
  @Test
  @SuppressWarnings("deprecation") // Tests the copy constructor.
  public void testIsUnknownAfterCaptureVariableConversion() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    CaptureTypeVariable capture =
        new CaptureTypeVariable(
            new WildcardArgument(
                new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true)));
    Substitution substitution = new Substitution(Arrays.asList(x, y), x, capture);
    assertTrue(substitution.isUnknown(x));
    // The conversion makes List<X> the upper bound of the capture variable.
    capture.convert(y, substitution);
    assertFalse(new Substitution(Arrays.asList(x, y), x, capture).isUnknown(x));
    assertFalse(substitution.isUnknown(x));
  }

  /**
   * As in {@link #testIsUnknownAfterCaptureVariableConversion()}, but {@code withIdentityFor}
   * resets the mapping of {@code Y} before the conversion. The result still accounts for the
   * replacement that it removed: after the conversion adds {@code X} to the bounds of the capture
   * variable, {@code X} does not stand for an unknown type in the result either.
   */
  @Test
  public void testIsUnknownAfterCaptureVariableConversionWithIdentityFor() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    CaptureTypeVariable capture =
        new CaptureTypeVariable(
            new WildcardArgument(
                new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true)));
    Substitution substitution = new Substitution(Arrays.asList(x, y), x, capture);
    Substitution masked = substitution.withIdentityFor(Collections.singletonList(y));
    assertTrue(substitution.isUnknown(x));
    assertTrue(masked.isUnknown(x));
    // The conversion makes List<X> the upper bound of the capture variable.
    capture.convert(y, substitution);
    assertFalse(substitution.isUnknown(x));
    assertFalse(masked.isUnknown(x));
  }

  /**
   * As in {@link #testIsUnknownAfterCaptureVariableConversion()}, but the substitution also maps
   * another type parameter, before {@code Y}, to a copy of the capture variable. The copy is equal
   * to the capture variable and has complete bounds, but it must not hide that the capture
   * variable's bounds are incomplete.
   */
  @Test
  public void testIsUnknownAfterCaptureVariableConversionWithCopy() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    TypeVariable e = typeParameter(List.class, 0);
    CaptureTypeVariable capture =
        new CaptureTypeVariable(
            new WildcardArgument(
                new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true)));
    TypeVariable copy =
        capture.createCopyWithBounds(capture.getLowerTypeBound(), capture.getUpperTypeBound());
    Substitution substitution = new Substitution(Arrays.asList(e, x, y), copy, x, capture);
    assertTrue(substitution.isUnknown(x));
    // The conversion makes List<X> the upper bound of the capture variable.
    capture.convert(y, substitution);
    assertFalse(substitution.isUnknown(x));
  }

  /**
   * As in {@link #testIsUnknownAfterCaptureVariableConversionWithCopy()}, but a single replacement,
   * {@code Map<copy, capture>}, contains both the copy and the capture variable. They are equal, so
   * the type parameters of the replacement include only the copy, which comes first. The
   * substitution must still account for the capture variable's incomplete bounds and for the type
   * variables that its conversion adds to them.
   */
  @Test
  public void testIsUnknownAfterCaptureVariableConversionWithCopyInOneReplacement() {
    TypeVariable x = typeParameter(ListBound.class, 0);
    TypeVariable y = typeParameter(ListBound.class, 1);
    CaptureTypeVariable capture =
        new CaptureTypeVariable(
            new WildcardArgument(
                new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true)));
    TypeVariable copy =
        capture.createCopyWithBounds(capture.getLowerTypeBound(), capture.getUpperTypeBound());
    InstantiatedType map = GenericClassType.forClass(Map.class).instantiate(copy, capture);
    Substitution substitution = new Substitution(Arrays.asList(x, y), x, map);
    assertTrue(substitution.isUnknown(x));
    // The conversion makes List<X> the upper bound of the capture variable.
    capture.convert(y, substitution);
    assertFalse(substitution.isUnknown(x));
    assertFalse(new Substitution(Arrays.asList(x, y), x, map).isUnknown(x));
  }

  /**
   * For {@link ListOfMapBound}, under {@code {X -> X, Y -> Z}}, {@code X} occurs in the bound of
   * {@code Y}, which occurs in the lazy bound of the replacement {@code Z}. So {@code X} stands for
   * itself, not for an unknown.
   */
  @Test
  public void testIsUnknownFollowsBoundsOfVariablesInLazyBound() {
    TypeVariable x = typeParameter(ListOfMapBound.class, 0);
    TypeVariable y = typeParameter(ListOfMapBound.class, 1);
    TypeVariable z = typeParameter(ListOfMapBound.class, 2);
    assertTrue(z.getUpperTypeBound() instanceof LazyParameterBound);
    assertFalse(new Substitution(Arrays.asList(x, y), x, z).isUnknown(x));
  }

  /**
   * Copies of a capture variable are not identical if their bounds contain copies of a type
   * variable with different bounds.
   */
  @Test
  public void testIsIdenticalToComparesNestedBoundsOfCaptureVariable() {
    TypeVariable y = typeParameter(ListBound.class, 1);
    TypeVariable yCopy =
        y.createCopyWithBounds(
            y.getLowerTypeBound(),
            new EagerReferenceBound(
                ((GenericClassType) ClassOrInterfaceType.forClass(List.class))
                    .instantiate(JavaTypes.STRING_TYPE)));
    CaptureTypeVariable capture =
        new CaptureTypeVariable(
            new WildcardArgument(new WildcardType(new EagerReferenceBound(y), true)));
    ParameterBound lower = capture.getLowerTypeBound();
    TypeVariable withY = capture.createCopyWithBounds(lower, new EagerReferenceBound(y));
    TypeVariable withY2 = capture.createCopyWithBounds(lower, new EagerReferenceBound(y));
    TypeVariable withYCopy = capture.createCopyWithBounds(lower, new EagerReferenceBound(yCopy));
    assertTrue(withY.isIdenticalTo(withY2));
    assertFalse(withY.isIdenticalTo(withYCopy));
  }

  /** Comparing copies of a capture variable whose bounds refer to the copies terminates. */
  @Test
  public void testIsIdenticalToSelfReferentialCaptureVariables() {
    GenericClassType comparable = JavaTypes.COMPARABLE_TYPE;
    CaptureTypeVariable capture =
        new CaptureTypeVariable(
            new WildcardArgument(
                new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true)));
    TypeVariable copy1 =
        capture.createCopyWithBounds(capture.getLowerTypeBound(), capture.getUpperTypeBound());
    TypeVariable copy2 =
        capture.createCopyWithBounds(capture.getLowerTypeBound(), capture.getUpperTypeBound());
    // Each copy is bounded by Comparable of itself.
    copy1.setUpperBound(new EagerReferenceBound(comparable.instantiate(copy1)));
    copy2.setUpperBound(new EagerReferenceBound(comparable.instantiate(copy2)));
    assertTrue(copy1.isIdenticalTo(copy2));
    TypeVariable copy3 =
        capture.createCopyWithBounds(capture.getLowerTypeBound(), capture.getUpperTypeBound());
    copy3.setUpperBound(new EagerReferenceBound(comparable.instantiate(JavaTypes.STRING_TYPE)));
    assertFalse(copy1.isIdenticalTo(copy3));
  }

  /** A substitution that maps two copies of a type variable to themselves maps it to itself. */
  @Test
  public void testIdentitySubstitutionOfTwoCopies() {
    java.lang.reflect.Type reflectionVariable = SelfComparableBound.class.getTypeParameters()[0];
    TypeVariable t1 = TypeVariable.forType(reflectionVariable);
    // `TypeVariable.forType` caches its result, so create a distinct copy with the same bounds.
    TypeVariable t2 = t1.createCopyWithBounds(t1.getLowerTypeBound(), t1.getUpperTypeBound());
    assertNotSame(t1, t2);
    assertEquals(t1, t2);
    Substitution substitution = new Substitution(Arrays.asList(t1, t2), t1, t2);
    assertTrue(substitution.mapsToItself(t1));
    assertTrue(substitution.mapsToItself(t2));
  }

  /**
   * Extending a substitution that maps a copy {@code c} of a type variable {@code t} to itself by
   * one that maps {@code t} to {@code c}, in either order, yields a substitution that replaces
   * {@code t} by {@code c}.
   */
  @Test
  public void testExtendKeepsNonIdentityEntry() {
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    TypeVariable c =
        t.createCopyWithBounds(
            t.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    Substitution identity = new Substitution(c, c);
    Substitution replacement = new Substitution(t, c);
    for (Substitution substitution :
        Arrays.asList(identity.extend(replacement), replacement.extend(identity))) {
      assertFalse(substitution.mapsToItself(t));
      assertSame(c, t.substitute(substitution));
    }
  }

  /**
   * {@link Substitution#withIdentityFor} replaces an entry that maps a type variable {@code t} to a
   * copy {@code c} of it by one that maps {@code c} to itself, and reuses an entry that already
   * does.
   */
  @Test
  public void testWithIdentityForRekeysCopy() {
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    TypeVariable c =
        t.createCopyWithBounds(
            t.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    Substitution replacement = new Substitution(t, c);
    assertFalse(replacement.mapsToItself(c));
    Substitution result = replacement.withIdentityFor(Collections.singletonList(c));
    assertTrue(result.mapsToItself(c));
    assertSame(c, result.keySet().iterator().next());
    assertSame(result, result.withIdentityFor(Collections.singletonList(c)));
  }

  /**
   * Extending a substitution that maps a type variable {@code t} to itself by one that maps it to a
   * distinct copy {@code c} with identical bounds, in either order, keeps the key and value of the
   * entry that maps {@code t} to {@code c} together.
   */
  @Test
  public void testExtendKeepsKeyAndValueTogether() {
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    TypeVariable c = t.createCopyWithBounds(t.getLowerTypeBound(), t.getUpperTypeBound());
    assertNotSame(t, c);
    Substitution identity = new Substitution(t, t);
    Substitution replacement = new Substitution(t, c);
    for (Substitution substitution :
        Arrays.asList(identity.extend(replacement), replacement.extend(identity))) {
      assertFalse(substitution.mapsToItself(t));
      assertSame(c, substitution.get(t));
    }
  }

  /**
   * {@code withMapping} does not reuse an entry whose value is the given type but whose key is
   * another copy of the given type variable.
   */
  @Test
  public void testWithMappingChecksKey() {
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    TypeVariable c =
        t.createCopyWithBounds(
            t.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    Substitution replacement = new Substitution(t, c);
    assertFalse(replacement.mapsToItself(c));
    assertTrue(replacement.withMapping(c, c).mapsToItself(c));

    // The value and the self-mapping status are unchanged, so only the test of the key makes
    // withMapping replace the entry, whose key becomes c.
    Substitution stringSubstitution = new Substitution(t, JavaTypes.STRING_TYPE);
    Substitution result = stringSubstitution.withMapping(c, JavaTypes.STRING_TYPE);
    assertSame(JavaTypes.STRING_TYPE, result.get(c));
    assertEquals(1, result.keySet().size());
    assertSame(c, result.keySet().iterator().next());
  }

  /**
   * Mapping a copy of a type variable to itself makes the substitution map it to itself, even if
   * the substitution already maps the original variable to that copy.
   */
  @Test
  public void testWithMappingOfCopyToItself() {
    java.lang.reflect.Type reflectionVariable = SelfComparableBound.class.getTypeParameters()[0];
    TypeVariable t1 = TypeVariable.forType(reflectionVariable);
    TypeVariable t2 =
        t1.createCopyWithBounds(
            t1.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    Substitution substitution = new Substitution(t1, t2);
    assertFalse(substitution.mapsToItself(t2));
    assertTrue(substitution.withMapping(t2, t2).mapsToItself(t2));
    // A mapping that is already present, with the same key, is reused.
    Substitution identity = new Substitution(t2, t2);
    assertSame(identity, identity.withMapping(t2, t2));
  }

  /**
   * A class whose type parameter T has a bound with a sibling in a nested type argument, before T.
   *
   * @param <S> a type parameter
   * @param <T> a type parameter bounded by {@code Map<List<S>, T>}
   */
  static class NestedSiblingFirst<S, T extends Map<List<S>, T>> {}

  /**
   * A class whose type parameter T has a bound with a sibling in a nested type argument, after T.
   *
   * @param <S> a type parameter
   * @param <T> a type parameter bounded by {@code Map<T, List<S>>}
   */
  static class NestedSiblingLast<S, T extends Map<T, List<S>>> {}

  @Test
  public void testLazyTypeParametersOfNestedSibling() {
    for (Class<?> c : Arrays.asList(NestedSiblingFirst.class, NestedSiblingLast.class)) {
      List<TypeVariable> parameters = GenericClassType.forClass(c).getTypeParameters();
      TypeVariable s = parameters.get(0);
      TypeVariable t = parameters.get(1);
      ParameterBound bound = t.getUpperTypeBound().substitute(new Substitution(parameters, s, t));
      // The result does not depend on the order of the type arguments.
      assertTrue(bound instanceof LazyReferenceBound);
      assertTrue(((ReferenceBound) bound).getBoundType().getTypeParameters().contains(s));
    }
  }

  // Tests of isInstantiationOf for type variables with bounds.

  /**
   * A type parameter bounded by {@code Comparable<String>}.
   *
   * @param <T> the type parameter
   */
  static class ComparableStringBound<T extends Comparable<String>> {}

  /**
   * A type parameter bounded by {@code Comparable<String>}.
   *
   * @param <T> the type parameter
   */
  static class OtherComparableStringBound<T extends Comparable<String>> {}

  /**
   * A type parameter bounded by {@code Comparable<Integer>}.
   *
   * @param <T> the type parameter
   */
  static class ComparableIntegerBound<T extends Comparable<Integer>> {}

  /**
   * A type parameter bounded by {@code Comparable<?>}.
   *
   * @param <T> the type parameter
   */
  static class ComparableWildcardBound<T extends Comparable<?>> {}

  /**
   * A type parameter bounded by {@code Collection<?>}.
   *
   * @param <T> the type parameter
   */
  static class CollectionWildcardBound<T extends Collection<?>> {}

  /**
   * A type parameter bounded by {@code Number}.
   *
   * @param <T> the type parameter
   */
  static class NumberBound<T extends Number> {}

  /**
   * A type parameter bounded by an intersection type.
   *
   * @param <T> the type parameter
   */
  static class IntersectionBound<T extends Number & Comparable<Integer>> {}

  /**
   * A type parameter bounded by an intersection type.
   *
   * @param <T> the type parameter
   */
  static class OtherIntersectionBound<T extends Number & Comparable<Integer>> {}

  /**
   * A type parameter with a self-referential bound.
   *
   * @param <T> the type parameter
   */
  static class OtherSelfComparableBound<T extends Comparable<T>> {}

  /**
   * A type parameter with a self-referential bound.
   *
   * @param <T> the type parameter
   */
  static class SelfListBound<T extends List<T>> {}

  /**
   * A type parameter bounded by an intersection type with a self-referential member.
   *
   * @param <T> the type parameter
   */
  static class NumberSelfComparableBound<T extends Number & Comparable<T>> {}

  /**
   * A type parameter bounded by another type parameter.
   *
   * @param <S> the bound of {@code T}
   * @param <T> the type parameter
   */
  static class VariableBound<S extends Comparable<Integer>, T extends S> {}

  /**
   * A type parameter bounded by {@code Integer}.
   *
   * @param <T> the type parameter
   */
  static class IntegerBound<T extends Integer> {}

  /**
   * A type parameter bounded by {@code Comparable<? super Integer>}.
   *
   * @param <T> the type parameter
   */
  static class ComparableSuperIntegerBound<T extends Comparable<? super Integer>> {}

  /**
   * A type parameter with a self-referential bound.
   *
   * @param <E> the type parameter
   */
  static class SelfEnumBound<E extends Enum<E>> {}

  /**
   * A type parameter bounded by {@code Enum<?>}.
   *
   * @param <E> the type parameter
   */
  static class EnumWildcardBound<E extends Enum<?>> {}

  /**
   * A type parameter bounded by {@code List<String>}.
   *
   * @param <T> the type parameter
   */
  static class ListStringBound<T extends List<String>> {}

  /**
   * A type parameter bounded by {@code List<?>}.
   *
   * @param <T> the type parameter
   */
  static class ListWildcardBound<T extends List<?>> {}

  /**
   * A type parameter whose self-reference occurs in a wildcard bound.
   *
   * @param <T> the type parameter
   */
  static class SelfInWildcardBound<T extends Collection<? extends Comparable<T>>> {}

  /**
   * A type parameter whose self-reference occurs in a wildcard bound.
   *
   * @param <T> the type parameter
   */
  static class OtherSelfInWildcardBound<T extends Collection<? extends Comparable<T>>> {}

  /**
   * A type parameter bounded by another type parameter that has a bound.
   *
   * @param <W> the bound of {@code V}
   * @param <V> the type parameter
   */
  static class BoundedVariableBound<W extends Number, V extends W> {}

  /**
   * A type parameter bounded by a parameterized type with a nested type argument.
   *
   * @param <T> the type parameter
   */
  static class CollectionListStringBound<T extends Collection<List<String>>> {}

  /**
   * A type parameter whose bound contains a wildcard whose bound refers to the type parameter.
   *
   * @param <T> the type parameter
   */
  static class CollectionListSelfBound<T extends Collection<? extends List<T>>> {}

  /**
   * A type parameter whose self-referential bound contains an array type.
   *
   * @param <T> the type parameter
   */
  static class OtherSelfArrayBound<T extends Map<T, T[]>> {}

  /**
   * A type parameter bounded by {@code Map<?, ?>}.
   *
   * @param <T> the type parameter
   */
  static class MapWildcardBound<T extends Map<?, ?>> {}

  /**
   * A subclass of {@link AbstractAssert} that passes its own type parameters to it.
   *
   * @param <SELF> the type of this assertion
   * @param <ACTUAL> the type of the value under test
   */
  abstract static class AbstractObjectAssert<
          SELF extends AbstractObjectAssert<SELF, ACTUAL>, ACTUAL>
      extends AbstractAssert<SELF, ACTUAL> {}

  /**
   * A type parameter bounded by an {@link AbstractAssert} whose value type is {@code String}.
   *
   * @param <SELF> the type parameter
   */
  static class StringAssertBound<SELF extends AbstractAssert<SELF, String>> {}

  /**
   * A generic interface with two type parameters.
   *
   * @param <X> the first type parameter
   * @param <Y> the second type parameter
   */
  interface Related<X, Y> {}

  /** A class that is related to itself and to {@code String}. */
  static class RelatedToString implements Related<RelatedToString, String> {}

  /**
   * A type parameter bounded by {@link RelatedToString}.
   *
   * @param <T> the type parameter
   */
  static class RelatedToStringBound<T extends RelatedToString> {}

  /**
   * A type parameter {@code V} bounded by its sibling {@code S}, whose bound refers to a sibling
   * {@code B} that does not occur in the bound of {@code V}.
   *
   * @param <S> a type parameter whose bound refers to {@code B}
   * @param <B> a type parameter
   * @param <V> a type parameter bounded by {@code S}
   */
  static class SiblingOfSiblingBound<S extends Related<S, B>, B, V extends S> {}

  /** A class that is related to itself and to {@code Integer}. */
  static class RelatedToInteger implements Related<RelatedToInteger, Integer> {}

  /**
   * A type parameter bounded by {@link RelatedToInteger}.
   *
   * @param <T> the type parameter
   */
  static class RelatedToIntegerBound<T extends RelatedToInteger> {}

  /**
   * Like {@link SiblingOfSiblingBound}, but {@code B} has a bound.
   *
   * @param <S> a type parameter whose bound refers to {@code B}
   * @param <B> a type parameter bounded by {@code Number}
   * @param <V> a type parameter bounded by {@code S}
   */
  static class SiblingOfBoundedSiblingBound<
      S extends Related<S, B>, B extends Number, V extends S> {}

  /**
   * A type parameter bounded by {@code List<? extends Integer>}.
   *
   * @param <T> the type parameter
   */
  static class ListExtendsIntegerBound<T extends List<? extends Integer>> {}

  /**
   * A type parameter bounded by {@code List<? extends String>}.
   *
   * @param <T> the type parameter
   */
  static class ListExtendsStringBound<T extends List<? extends String>> {}

  /**
   * A type parameter bounded by {@code List<? super Integer>}.
   *
   * @param <T> the type parameter
   */
  static class ListSuperIntegerBound<T extends List<? super Integer>> {}

  /**
   * A type parameter bounded by {@code List<? super Number>}.
   *
   * @param <T> the type parameter
   */
  static class ListSuperNumberBound<T extends List<? super Number>> {}

  /**
   * A type parameter bounded by {@code List<? super String>}.
   *
   * @param <T> the type parameter
   */
  static class ListSuperStringBound<T extends List<? super String>> {}

  /**
   * A type parameter bounded by {@code List<Object>}.
   *
   * @param <T> the type parameter
   */
  static class ListObjectBound<T extends List<Object>> {}

  /**
   * A type parameter bounded by {@code List<String[]>}.
   *
   * @param <T> the type parameter
   */
  static class ListStringArrayBound<T extends List<String[]>> {}

  /**
   * A type parameter bounded by {@code List<Number[]>}.
   *
   * @param <T> the type parameter
   */
  static class ListNumberArrayBound<T extends List<Number[]>> {}

  /**
   * A type parameter {@code T} whose bound has a wildcard bounded by a sibling.
   *
   * @param <B> the bound of the wildcard
   * @param <T> the type parameter
   */
  static class ExtendsSiblingBound<B extends Number, T extends List<? extends B>> {}

  /**
   * A type parameter {@code T} whose bound has a wildcard with a sibling as its lower bound.
   *
   * @param <B> the lower bound of the wildcard
   * @param <T> the type parameter
   */
  static class SuperSiblingBound<B extends Number, T extends List<? super B>> {}

  /**
   * A type parameter {@code T} whose bound has a sibling as a type argument.
   *
   * @param <S> the type argument
   * @param <T> the type parameter
   */
  static class SiblingArgumentBound<S extends Number, T extends List<S>> {}

  /**
   * A type parameter {@code T} whose bound has an array of a sibling as a type argument.
   *
   * @param <S> the component type
   * @param <T> the type parameter
   */
  static class SiblingArrayBound<S extends Comparable<S>, T extends List<S[]>> {}

  /**
   * A type parameter {@code T} whose bound has as a type argument a sibling with a self-referential
   * bound.
   *
   * @param <S> the type argument
   * @param <T> the type parameter
   */
  static class SelfComparableSiblingArgumentBound<S extends Comparable<S>, T extends List<S>> {}

  /**
   * A type parameter {@code U} bounded by a sibling with a self-referential bound.
   *
   * @param <S> the bound of {@code U}
   * @param <U> the type parameter
   */
  static class SelfComparableSiblingBound<S extends Comparable<S>, U extends S> {}

  /**
   * A type parameter whose bound has a wildcard bounded by an array of the type parameter.
   *
   * @param <T> the type parameter
   */
  static class OtherArrayWildcardBound<T extends Collection<? extends T[]>> {}

  /**
   * Returns the first type parameter of the given generic class.
   *
   * @param c a generic class
   * @return the first type parameter of {@code c}
   */
  private static TypeVariable typeParameter(Class<?> c) {
    return typeParameter(c, 0);
  }

  @Test
  public void testSameBound() {
    assertTrue(
        typeParameter(ComparableStringBound.class)
            .isInstantiationOf(typeParameter(OtherComparableStringBound.class)));
  }

  @Test
  public void testIncompatibleBound() {
    assertFalse(
        typeParameter(ComparableStringBound.class)
            .isInstantiationOf(typeParameter(ComparableIntegerBound.class)));
  }

  @Test
  public void testIntersectionBound() {
    TypeVariable t = typeParameter(IntersectionBound.class);
    assertTrue(t.isInstantiationOf(typeParameter(NumberBound.class)));
    assertTrue(t.isInstantiationOf(typeParameter(ComparableIntegerBound.class)));
    assertTrue(t.isInstantiationOf(typeParameter(OtherIntersectionBound.class)));
    assertFalse(t.isInstantiationOf(typeParameter(ComparableStringBound.class)));
    assertFalse(typeParameter(NumberBound.class).isInstantiationOf(t));
  }

  @Test
  public void testSelfReferentialBound() {
    TypeVariable t = typeParameter(SelfComparableBound.class);
    assertTrue(t.isInstantiationOf(typeParameter(OtherSelfComparableBound.class)));
    assertTrue(t.isInstantiationOf(typeParameter(ComparableWildcardBound.class)));
    assertFalse(t.isInstantiationOf(typeParameter(ComparableStringBound.class)));
    assertFalse(t.isInstantiationOf(typeParameter(NumberBound.class)));
    assertFalse(typeParameter(ComparableStringBound.class).isInstantiationOf(t));

    TypeVariable list = typeParameter(SelfListBound.class);
    assertTrue(list.isInstantiationOf(typeParameter(CollectionWildcardBound.class)));
    assertFalse(list.isInstantiationOf(typeParameter(ComparableWildcardBound.class)));
  }

  @Test
  public void testIntersectionWithSelfReferentialMember() {
    TypeVariable t = typeParameter(NumberSelfComparableBound.class);
    assertTrue(t.isInstantiationOf(typeParameter(NumberBound.class)));
    assertTrue(t.isInstantiationOf(typeParameter(ComparableWildcardBound.class)));
    assertFalse(t.isInstantiationOf(typeParameter(ComparableStringBound.class)));
  }

  @Test
  public void testVariableBound() {
    TypeVariable t = typeParameter(VariableBound.class, 1);
    assertTrue(t.isInstantiationOf(typeParameter(ComparableIntegerBound.class)));
    assertFalse(t.isInstantiationOf(typeParameter(ComparableStringBound.class)));
  }

  @Test
  public void testWildcardInBound() {
    TypeVariable comparableWildcard = typeParameter(ComparableWildcardBound.class);
    assertTrue(typeParameter(ComparableStringBound.class).isInstantiationOf(comparableWildcard));
    assertTrue(
        typeParameter(SelfEnumBound.class)
            .isInstantiationOf(typeParameter(EnumWildcardBound.class)));
    assertTrue(
        typeParameter(IntegerBound.class)
            .isInstantiationOf(typeParameter(ComparableSuperIntegerBound.class)));
    assertFalse(
        typeParameter(ComparableStringBound.class)
            .isInstantiationOf(typeParameter(ComparableSuperIntegerBound.class)));
    assertTrue(
        typeParameter(ListStringBound.class)
            .isInstantiationOf(typeParameter(CollectionWildcardBound.class)));
    assertFalse(typeParameter(NumberBound.class).isInstantiationOf(comparableWildcard));
    assertTrue(
        typeParameter(ComparableSuperIntegerBound.class).isInstantiationOf(comparableWildcard));
  }

  @Test
  public void testSelfReferenceInWildcardBound() {
    TypeVariable t = typeParameter(SelfInWildcardBound.class);
    assertTrue(t.isInstantiationOf(typeParameter(OtherSelfInWildcardBound.class)));
    assertTrue(t.isInstantiationOf(typeParameter(CollectionWildcardBound.class)));
    assertFalse(t.isInstantiationOf(typeParameter(ListWildcardBound.class)));
  }

  /**
   * A type parameter bounded by a list whose elements are lists of strings.
   *
   * @param <S> the type parameter
   */
  static class ListOfStringListsBound<S extends List<List<String>>> {}

  /**
   * A type parameter whose bound has a lower-bounded wildcard whose bound contains another type
   * parameter.
   *
   * @param <B> the element type in the wildcard bound
   * @param <T> the type parameter
   */
  static class SuperListBound<B, T extends List<? super List<B>>> {}

  /**
   * A type parameter whose bound has a lower-bounded wildcard whose bound contains another type
   * parameter, which is bounded by {@code Number}.
   *
   * @param <B> the element type in the wildcard bound
   * @param <T> the type parameter
   */
  static class SuperListNumberBound<B extends Number, T extends List<? super List<B>>> {}

  /**
   * A type parameter whose bound has a lower-bounded wildcard whose bound is an array of another
   * type parameter.
   *
   * @param <B> the component type in the wildcard bound
   * @param <T> the type parameter
   */
  static class SuperArrayBound<B, T extends List<? super B[]>> {}

  /**
   * A type parameter bounded by a list whose elements are arrays of strings.
   *
   * @param <S> the type parameter
   */
  static class ListOfStringArraysBound<S extends List<String[]>> {}

  @Test
  public void testUnknownInLowerWildcardBound() {
    TypeVariable s = typeParameter(ListOfStringListsBound.class);
    // B := String
    assertTrue(s.isInstantiationOf(typeParameter(SuperListBound.class, 1)));
    // String is not a subtype of Number.
    assertFalse(s.isInstantiationOf(typeParameter(SuperListNumberBound.class, 1)));
    // B := String
    assertTrue(
        typeParameter(ListOfStringArraysBound.class)
            .isInstantiationOf(typeParameter(SuperArrayBound.class, 1)));
    assertFalse(s.isInstantiationOf(typeParameter(SuperArrayBound.class, 1)));
  }

  @Test
  public void testInstantiationOfMutuallyRecursiveBound() {
    TypeVariable s = typeParameter(MutualBound.class, 0);
    TypeVariable t = typeParameter(MutualBound.class, 1);
    assertTrue(s.isInstantiationOf(typeParameter(ComparableWildcardBound.class)));
    assertTrue(t.isInstantiationOf(typeParameter(ListWildcardBound.class)));
    assertTrue(t.isInstantiationOf(typeParameter(CollectionWildcardBound.class)));
    assertFalse(t.isInstantiationOf(typeParameter(ComparableWildcardBound.class)));
    // MutualBound.T's bound is List<S>.  S stands for an unknown type that must satisfy its bound
    // Comparable<T>, with ListStringBound.T for T.  S would have to be String, and String is not a
    // Comparable<ListStringBound.T>.
    assertFalse(typeParameter(ListStringBound.class).isInstantiationOf(t));
  }

  @Test
  public void testBoundedVariableBound() {
    TypeVariable v = typeParameter(BoundedVariableBound.class, 1);
    assertTrue(typeParameter(NumberBound.class).isInstantiationOf(v));
    assertTrue(typeParameter(IntegerBound.class).isInstantiationOf(v));
    assertFalse(typeParameter(ComparableIntegerBound.class).isInstantiationOf(v));
    assertFalse(typeParameter(ListStringBound.class).isInstantiationOf(v));
  }

  @Test
  public void testNestedTypeArgument() {
    TypeVariable t = typeParameter(CollectionListSelfBound.class);
    assertFalse(typeParameter(CollectionListStringBound.class).isInstantiationOf(t));
    assertTrue(
        typeParameter(CollectionListStringBound.class)
            .isInstantiationOf(typeParameter(CollectionWildcardBound.class)));
  }

  @Test
  public void testArrayInBound() {
    TypeVariable t = typeParameter(SelfArrayBound.class);
    assertTrue(t.isInstantiationOf(typeParameter(OtherSelfArrayBound.class)));
    assertTrue(t.isInstantiationOf(typeParameter(MapWildcardBound.class)));
    assertFalse(t.isInstantiationOf(typeParameter(ListWildcardBound.class)));
  }

  @Test
  public void testInstantiationOfSiblingTypeParameter() {
    TypeVariable self = typeParameter(AbstractAssert.class, 0);
    assertTrue(typeParameter(AbstractObjectAssert.class, 0).isInstantiationOf(self));
    assertTrue(typeParameter(StringAssertBound.class).isInstantiationOf(self));
    assertFalse(typeParameter(SelfComparableBound.class).isInstantiationOf(self));
  }

  @Test
  public void testSiblingOfSiblingTypeParameter() {
    TypeVariable v = typeParameter(SiblingOfSiblingBound.class, 2);
    // S := RelatedToString and B := String satisfy the bounds.
    assertTrue(typeParameter(RelatedToStringBound.class).isInstantiationOf(v));
    assertFalse(typeParameter(NumberBound.class).isInstantiationOf(v));

    // B := String does not satisfy B's bound Number, but B := Integer does.
    TypeVariable bounded = typeParameter(SiblingOfBoundedSiblingBound.class, 2);
    assertFalse(typeParameter(RelatedToStringBound.class).isInstantiationOf(bounded));
    assertTrue(typeParameter(RelatedToIntegerBound.class).isInstantiationOf(bounded));
  }

  @Test
  public void testWildcardBoundedBySibling() {
    TypeVariable t = typeParameter(ExtendsSiblingBound.class, 1);
    assertTrue(typeParameter(ListExtendsIntegerBound.class).isInstantiationOf(t));
    assertFalse(typeParameter(ListExtendsStringBound.class).isInstantiationOf(t));
  }

  @Test
  public void testSuperWildcardContainment() {
    TypeVariable t = typeParameter(ListSuperIntegerBound.class);
    // List<?> can be a List<String>, which is not a List<? super Integer>.
    assertFalse(typeParameter(ListWildcardBound.class).isInstantiationOf(t));
    assertTrue(typeParameter(ListSuperNumberBound.class).isInstantiationOf(t));
  }

  @Test
  public void testWildcardInSiblingArgument() {
    TypeVariable t = typeParameter(SiblingArgumentBound.class, 1);
    // S can be the capture of ? extends Integer, but not of ? extends String.
    assertTrue(typeParameter(ListExtendsIntegerBound.class).isInstantiationOf(t));
    assertFalse(typeParameter(ListExtendsStringBound.class).isInstantiationOf(t));

    // The capture of ? extends String is a Comparable<String>, not a Comparable of itself.
    TypeVariable selfComparable = typeParameter(SelfComparableSiblingArgumentBound.class, 1);
    assertTrue(typeParameter(ListStringBound.class).isInstantiationOf(selfComparable));
    assertFalse(typeParameter(ListExtendsStringBound.class).isInstantiationOf(selfComparable));
  }

  @Test
  public void testSuperWildcardOfSibling() {
    TypeVariable t = typeParameter(SuperSiblingBound.class, 1);
    // B := Number makes ? super B contain Object.
    assertTrue(typeParameter(ListObjectBound.class).isInstantiationOf(t));
    // No B that is a Number is a subtype of String.
    assertFalse(typeParameter(ListSuperStringBound.class).isInstantiationOf(t));
    // B := Integer makes ? super B contain the capture of ? super Integer.
    assertTrue(typeParameter(ListSuperIntegerBound.class).isInstantiationOf(t));
  }

  @Test
  public void testArrayOfSibling() {
    TypeVariable t = typeParameter(SiblingArrayBound.class, 1);
    assertTrue(typeParameter(ListStringArrayBound.class).isInstantiationOf(t));
    assertFalse(typeParameter(ListNumberArrayBound.class).isInstantiationOf(t));
  }

  @Test
  public void testSiblingIsThisVariable() {
    TypeVariable u = typeParameter(SelfComparableSiblingBound.class, 1);
    // S := SelfComparableBound.T satisfies S's bound Comparable<S>.
    assertTrue(typeParameter(SelfComparableBound.class).isInstantiationOf(u));
    assertFalse(typeParameter(ComparableStringBound.class).isInstantiationOf(u));
    // U is a Comparable<S>, not a Comparable<U>.
    assertFalse(u.isInstantiationOf(typeParameter(SelfComparableBound.class)));
  }

  /**
   * As in {@link #testSiblingIsThisVariable()}, {@code T extends Comparable<T>} instantiates {@code
   * U extends S}, for {@code S extends Comparable<S>}. So {@code List<T>} instantiates {@code
   * List<U>}, by the substitution that maps {@code U} to {@code T}.
   */
  @Test
  public void testInstantiatingSubstitutionForSiblingBoundedVariable() {
    TypeVariable t = typeParameter(SelfComparableBound.class);
    TypeVariable u = typeParameter(SelfComparableSiblingBound.class, 1);
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType listOfT = listType.instantiate(t);
    InstantiatedType listOfU = listType.instantiate(u);
    Substitution substitution = listOfT.getInstantiatingSubstitution(listOfU);
    assertNotNull(substitution);
    assertEquals(t, substitution.get(u));
    assertTrue(listOfT.isInstantiationOf(listOfU));
  }

  @Test
  public void testInstantiationOfCopyWithResolvedBound() {
    TypeVariable t = typeParameter(SelfComparableBound.class);
    TypeVariable copy = copyWithResolvedBound(t);
    assertNotSame(t, copy);
    assertTrue(copy.getUpperTypeBound() instanceof ReferenceBound);
    assertTrue(copy.isInstantiationOf(t));
    assertTrue(t.isInstantiationOf(copy));
    // A variable of another declaration is compared by its bound, not by its declaration.
    TypeVariable other = typeParameter(OtherSelfComparableBound.class);
    TypeVariable otherCopy = copyWithResolvedBound(other);
    assertTrue(otherCopy.isInstantiationOf(t));
    assertTrue(t.isInstantiationOf(otherCopy));
    assertFalse(typeParameter(ComparableStringBound.class).isInstantiationOf(copy));
  }

  @Test
  public void testInstantiationOfArrayInWildcardInLazyBound() {
    TypeVariable t = typeParameter(ArrayWildcardBound.class);
    assertTrue(t.isInstantiationOf(typeParameter(OtherArrayWildcardBound.class)));
    assertFalse(
        t.canBeInstantiatedBy(
            GenericClassType.forClass(ArrayList.class).instantiate(JavaTypes.OBJECT_TYPE)));
  }

  @Test
  public void testEnclosingTypeParameterStandsForItself() throws NoSuchMethodException {
    TypeVariable t =
        TypeVariable.forType(Outer.class.getDeclaredMethod("m").getTypeParameters()[0]);
    // E is fixed in Outer, so List<String> is not known to be a List<E>.
    assertFalse(typeParameter(ListStringBound.class).isInstantiationOf(t));
  }

  @Test
  public void testPartialSubstitutionIntoNestedSiblingBound() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(NestedSiblingLast.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable t = parameters.get(1);
    // The bound of t is Map<t, List<s>>.  The substitution instantiates s but not t.
    ParameterBound bound =
        t.getUpperTypeBound().substitute(new Substitution(s, JavaTypes.STRING_TYPE));
    assertTrue(
        "bound " + bound + " should be lazy since it contains a type variable",
        bound instanceof LazyReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class)
            .instantiate(
                t, GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE)),
        ((ReferenceBound) bound).getBoundType());
  }

  /**
   * A class whose type parameter's bound contains the type parameter, but not as the last type
   * argument.
   *
   * @param <T> the type parameter
   */
  static class SelfFirstArgumentBound<T extends Map<T, String>> {}

  /**
   * A class with a type parameter.
   *
   * @param <V> the type parameter
   */
  static class Unbounded<V> {}

  /** A field whose type has a wildcard argument for a type parameter with a recursive bound. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SelfFirstArgumentBound<?> selfFirstArgumentWildcardField;

  @Test
  public void testCaptureOfMethodTypeParameter()
      throws NoSuchMethodException, RandoopSpecificationError {
    // <T extends Object & Comparable<? super T>> T min(Collection<? extends T>)
    Method min = Collections.class.getMethod("min", java.util.Collection.class);
    TypedClassOperation operation = TypedOperation.forMethod(min).applyCaptureConversion();
    InstantiatedType parameterType = (InstantiatedType) operation.getInputTypes().get(0);
    TypeVariable capture =
        (TypeVariable)
            ((ReferenceArgument) parameterType.getTypeArguments().get(0)).getReferenceType();
    // The capture variable's upper bound is T.  String can instantiate T, but Comparable<String>
    // cannot, because Comparable<String> is not a Comparable<? super Comparable<String>>.
    assertTrue(capture.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
    InstantiatedType comparableToString =
        JavaTypes.COMPARABLE_TYPE.instantiate(JavaTypes.STRING_TYPE);
    assertFalse(capture.canBeInstantiatedBy(comparableToString));
    assertFalse(
        GenericClassType.forClass(java.util.Collection.class)
            .instantiate(comparableToString)
            .isInstantiationOf(parameterType));
  }

  /**
   * A class whose type parameter's bound contains the type parameter in a wildcard bound.
   *
   * @param <T> the type parameter
   */
  static class WildcardSelfBound<T extends Comparable<? super T>> {}

  /**
   * A class whose type parameter's bound contains the type parameter as an upper wildcard bound.
   *
   * @param <T> the type parameter
   */
  static class ExtendsWildcardSelfBound<T extends Comparable<? extends T>> {}

  /** Mapping a type parameter that occurs in an upper wildcard bound of its bound terminates. */
  @Test
  public void testIdentitySubstitutionOfExtendsWildcardSelfBound() {
    TypeVariable t = typeParameter(ExtendsWildcardSelfBound.class, 0);
    ReferenceType result = t.substitute(new Substitution(t, t));
    assertEquals(t, result);
  }

  /**
   * A class whose type parameter's bound contains the type parameter in a nested type argument.
   *
   * @param <T> the type parameter
   */
  static class NestedSelfBound<T extends Comparable<List<T>>> {}

  /** A field whose type has a wildcard argument for a type parameter with a wildcard self-bound. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  WildcardSelfBound<?> wildcardSelfBoundField;

  /** A field whose type has a wildcard argument for a type parameter with a nested self-bound. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  NestedSelfBound<?> nestedSelfBoundField;

  /** A field whose type has wildcard arguments for a type parameter and its sibling. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  NestedSiblingLast<?, ?> nestedSiblingLastField;

  /**
   * Returns the capture conversion of the type of the given field of this class.
   *
   * @param fieldName the name of a field of this class, whose type has a wildcard argument
   * @return the capture conversion of the field's type
   * @throws NoSuchFieldException if this class has no field named {@code fieldName}
   */
  private static InstantiatedType capturedFieldType(String fieldName) throws NoSuchFieldException {
    InstantiatedType wildcardType =
        (InstantiatedType)
            ClassOrInterfaceType.forType(
                TypeVariableTest.class.getDeclaredField(fieldName).getGenericType());
    return wildcardType.applyCaptureConversion();
  }

  /**
   * Returns the type argument at the given index of the given type.
   *
   * @param type a parameterized type whose type argument at {@code index} is a type variable
   * @param index the index of the type argument
   * @return the type argument of {@code type} at {@code index}
   */
  private static TypeVariable typeArgument(InstantiatedType type, int index) {
    return (TypeVariable)
        ((ReferenceArgument) type.getTypeArguments().get(index)).getReferenceType();
  }

  /**
   * Returns {@code List<? super U>}, where the bound of {@code U} is {@code Integer}.
   *
   * @param <U> a type parameter whose bound is {@code Integer}
   * @return null
   */
  public static <U extends Integer> List<? super U> listSuperIntegerVariable() {
    return null;
  }

  @Test
  public void testInstantiationOfCaptureOfSuperVariable() throws NoSuchMethodException {
    InstantiatedType listType =
        (InstantiatedType)
            Type.forType(
                TypeVariableTest.class
                    .getMethod("listSuperIntegerVariable")
                    .getGenericReturnType());
    // The lower bound of the capture variable is U, which is not instantiated.
    TypeVariable capture = typeArgument(listType.applyCaptureConversion(), 0);
    // U can be Integer, a subtype of Number.
    assertTrue(NonParameterizedType.forClass(Number.class).isInstantiationOf(capture));
    assertTrue(JavaTypes.OBJECT_TYPE.isInstantiationOf(capture));
    // No subtype of Integer is a subtype of String.
    assertFalse(JavaTypes.STRING_TYPE.isInstantiationOf(capture));
  }

  /**
   * A generic method whose parameter type has a wildcard whose lower bound is a type parameter.
   *
   * @param <X> the lower bound of the wildcard
   * @param <T> the upper bound of {@code V}
   * @param <V> a type parameter bounded by {@code T}
   * @param list a list
   */
  @SuppressWarnings("PMD.UnusedFormalParameter") // used via reflection
  public static <X, T, V extends T> void superOfX(List<? super X> list) {}

  /**
   * For {@code <X, T, V extends T>} and the substitution {@code [X := Integer, T := CAP]}, where
   * {@code CAP} is the capture of {@code ? super X}, {@code Integer} can instantiate {@code V}: the
   * substitution maps the lower bound {@code X} of {@code CAP} to {@code Integer}. {@code String}
   * cannot.
   */
  @Test
  public void testFixedCaptureLowerBoundUsesMapping() throws NoSuchMethodException {
    Method m = TypeVariableTest.class.getMethod("superOfX", List.class);
    java.lang.reflect.TypeVariable<Method>[] parameters = m.getTypeParameters();
    TypeVariable x = TypeVariable.forType(parameters[0]);
    TypeVariable t = TypeVariable.forType(parameters[1]);
    TypeVariable v = TypeVariable.forType(parameters[2]);
    InstantiatedType listType = (InstantiatedType) Type.forType(m.getGenericParameterTypes()[0]);
    TypeVariable capture = typeArgument(listType.applyCaptureConversion(), 0);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    Substitution substitution = new Substitution(Arrays.asList(x, t), integerType, capture);
    assertTrue(v.canBeInstantiatedBy(integerType, substitution));
    assertFalse(v.canBeInstantiatedBy(JavaTypes.STRING_TYPE, substitution));

    // The upper-bound API, which GenericClassType.instantiate uses, agrees, for an eager and for a
    // lazy bound T.
    Substitution vIsInteger = substitution.extend(new Substitution(v, integerType));
    Substitution vIsString = substitution.extend(new Substitution(v, JavaTypes.STRING_TYPE));
    for (ParameterBound bound :
        Arrays.asList(new EagerReferenceBound(t), new LazyParameterBound(parameters[1]))) {
      assertTrue(bound.toString(), bound.isUpperBound(integerType, vIsInteger));
      assertFalse(bound.toString(), bound.isUpperBound(JavaTypes.STRING_TYPE, vIsString));
    }
  }

  /**
   * A generic method whose parameter type has a wildcard whose lower bound is a type parameter and
   * whose capture has a type parameter as its upper bound.
   *
   * @param <K> the upper bound of the capture of the wildcard
   * @param <X> the lower bound of the wildcard
   * @param <T> the upper bound of {@code V}
   * @param <V> a type parameter bounded by {@code T}
   * @param box a box
   */
  @SuppressWarnings("PMD.UnusedFormalParameter") // used via reflection
  public static <K, X, T, V extends T> void boundedSuperOfX(BoundedBox<K, ? super X> box) {}

  /**
   * For {@code <K, X, T, V extends T>} and the substitution {@code [K := String, X := Integer, T :=
   * CAP]}, where {@code CAP} is the capture of {@code ? super X} in {@code BoundedBox<K, ? super
   * X>}, {@code Integer} cannot instantiate {@code V}: the lower bound {@code Integer} of {@code
   * CAP} is not within its upper bound {@code String}. With {@code K := Object}, it can.
   */
  @Test
  public void testFixedCaptureLowerBoundOutsideUpperBound() throws NoSuchMethodException {
    Method m = TypeVariableTest.class.getMethod("boundedSuperOfX", BoundedBox.class);
    java.lang.reflect.TypeVariable<Method>[] parameters = m.getTypeParameters();
    TypeVariable k = TypeVariable.forType(parameters[0]);
    TypeVariable x = TypeVariable.forType(parameters[1]);
    TypeVariable t = TypeVariable.forType(parameters[2]);
    TypeVariable v = TypeVariable.forType(parameters[3]);
    InstantiatedType boxType = (InstantiatedType) Type.forType(m.getGenericParameterTypes()[0]);
    TypeVariable capture = typeArgument(boxType.applyCaptureConversion(), 1);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    Substitution kIsString =
        new Substitution(Arrays.asList(k, x, t), JavaTypes.STRING_TYPE, integerType, capture);
    assertFalse(v.canBeInstantiatedBy(integerType, kIsString));
    Substitution kIsObject =
        new Substitution(Arrays.asList(k, x, t), JavaTypes.OBJECT_TYPE, integerType, capture);
    assertTrue(v.canBeInstantiatedBy(integerType, kIsObject));
  }

  @Test
  public void testCaptureConversionOfSelfBoundInsideTypeArgument() throws NoSuchFieldException {
    TypeVariable v = typeParameter(Unbounded.class, 0);
    for (String fieldName : Arrays.asList("wildcardSelfBoundField", "nestedSelfBoundField")) {
      InstantiatedType capturedType = capturedFieldType(fieldName);
      TypeVariable capture = typeArgument(capturedType, 0);
      ParameterBound bound = capture.getUpperTypeBound();
      assertTrue(
          "bound " + bound + " should be lazy since it contains a type variable",
          bound instanceof LazyReferenceBound);
      assertEquals(Collections.singletonList(capture), capturedType.getTypeParameters());
      ParameterBound lowerBound = capture.getLowerTypeBound();
      // The substitution does not affect the captured type, whose bound refers to itself.  Copies
      // of a capture variable with other bounds are equal, so compare the bounds too.
      InstantiatedType substitutedType =
          capturedType.substitute(new Substitution(v, JavaTypes.STRING_TYPE));
      assertTrue(
          capturedType + " and " + substitutedType + " should be identical",
          TypeVariable.areIdentical(capturedType, substitutedType));
      // CaptureTypeVariable.equals compares only the capture IDs, so compare the bounds directly.
      // The substitution neither changes the bounds of the original capture variable nor gives the
      // capture variable in the result other bounds.
      assertSame(bound, capture.getUpperTypeBound());
      assertSame(lowerBound, capture.getLowerTypeBound());
      TypeVariable substitutedCapture = typeArgument(substitutedType, 0);
      assertTrue(TypeVariable.areIdentical(bound, substitutedCapture.getUpperTypeBound()));
      assertTrue(TypeVariable.areIdentical(lowerBound, substitutedCapture.getLowerTypeBound()));
    }
  }

  @Test
  public void testSubstituteVariableForCaptureVariable() throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("selfFirstArgumentWildcardField");
    TypeVariable capture = typeArgument(capturedType, 0);
    TypeVariable v = typeParameter(Unbounded.class, 0);
    InstantiatedType substitutedType = capturedType.substitute(new Substitution(capture, v));
    ParameterBound bound = typeArgument(substitutedType, 0).getUpperTypeBound();
    assertTrue(
        "bound " + bound + " should be lazy since it contains a type variable",
        bound instanceof LazyReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class).instantiate(v, JavaTypes.STRING_TYPE),
        ((ReferenceBound) bound).getBoundType());
  }

  @Test
  public void testSubstituteIntoSiblingOfCaptureVariable() throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("nestedSiblingLastField");
    TypeVariable captureS = typeArgument(capturedType, 0);
    TypeVariable captureT = typeArgument(capturedType, 1);
    // The bound of captureT is Map<captureT, List<captureS>>.
    ReferenceType substituted =
        captureT.substitute(new Substitution(captureS, JavaTypes.STRING_TYPE));
    ParameterBound bound = ((TypeVariable) substituted).getUpperTypeBound();
    assertTrue(
        "bound " + bound + " should be lazy since it contains a type variable",
        bound instanceof LazyReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class)
            .instantiate(
                captureT, GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE)),
        ((ReferenceBound) bound).getBoundType());
  }

  @Test
  public void testInstantiationOfCaptureVariableWithLazyBound() throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("selfFirstArgumentWildcardField");
    TypeVariable capture = typeArgument(capturedType, 0);
    TypeVariable v = typeParameter(Unbounded.class, 0);
    // The bound of v is Object, which is not within Map<v, String>.
    assertFalse(v.isInstantiationOf(capture));
    // The bound of the other capture variable is Map<otherCapture, String>, which is within
    // Map<otherCapture, String>.
    TypeVariable otherCapture =
        typeArgument(capturedFieldType("selfFirstArgumentWildcardField"), 0);
    assertTrue(otherCapture.isInstantiationOf(capture));
  }

  @Test
  public void testInstantiationOfCaptureVariableByVariableWithReflectiveBound()
      throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("selfFirstArgumentWildcardField");
    TypeVariable capture = typeArgument(capturedType, 0);
    // The bound of t is Map<t, String>, represented reflectively.  The bound of the capture
    // variable, with t substituted for it, is also Map<t, String>.
    TypeVariable t = typeParameter(SelfFirstArgumentBound.class, 0);
    assertTrue(t.getUpperTypeBound() instanceof LazyParameterBound);
    assertTrue(t.isInstantiationOf(capture));
  }

  /**
   * A class whose type parameter has the intersection bound {@code Number & Runnable}.
   *
   * @param <T> the type parameter
   */
  static class NumberRunnableBound<T extends Number & Runnable> {}

  @Test
  public void testInstantiationByVariableWithIntersectionBound() {
    TypeVariable t = typeParameter(NumberRunnableBound.class, 0);
    TypeVariable u = typeParameter(NumberBound.class, 0);
    assertTrue(t.getUpperTypeBound() instanceof IntersectionTypeBound);
    // Number & Runnable is within the bound Number.
    assertTrue(t.isInstantiationOf(u));
    // Number is not within the bound Number & Runnable.
    assertFalse(u.isInstantiationOf(t));
  }

  @Test
  public void testVariableWithNumberBoundIsNotSubtypeOfGenericClass() {
    TypeVariable u = typeParameter(NumberBound.class, 0);
    assertFalse(u.isSubtypeOfOrEqualTo(GenericClassType.forClass(List.class)));
  }

  /**
   * A class whose type parameter's bound is the type parameter's own interface.
   *
   * @param <T> the type parameter
   */
  static class SelfComparable<T extends Comparable<T>> {}

  /**
   * A generic class that is comparable to itself.
   *
   * @param <U> the type parameter
   */
  @SuppressWarnings("PMD.OverrideBothEqualsAndHashCodeOnComparable") // test input
  abstract static class Version<U> implements Comparable<Version<U>> {}

  /** A field whose type has a wildcard argument for a type parameter with a self-bound. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SelfComparable<?> selfComparableField;

  @Test
  public void testInstantiateSelfBoundWithGenericType() {
    TypeVariable v = typeParameter(Unbounded.class, 0);
    // Version<v> is within the bound Comparable<Version<v>>, which contains a type variable.
    InstantiatedType versionOfV = GenericClassType.forClass(Version.class).instantiate(v);
    InstantiatedType instantiated =
        GenericClassType.forClass(SelfComparable.class).instantiate(versionOfV);
    assertEquals(Collections.singletonList(v), instantiated.getTypeParameters());
  }

  @Test
  public void testSubtypeTestOfCaptureVariableAgainstItsBound() throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("selfComparableField");
    TypeVariable capture = typeArgument(capturedType, 0);
    // The bound of the capture variable is Comparable<capture>, which refers to the capture
    // variable.  Substituting Comparable<capture> for capture in the bound would nest it more
    // deeply with each substitution.  The subtype test terminates, and the capture variable is a
    // subtype of its bound.
    ReferenceType bound = ((ReferenceBound) capture.getUpperTypeBound()).getBoundType();
    assertTrue(
        capture + " should be a subtype of its bound " + bound,
        capture.isSubtypeOfOrEqualTo(bound));
  }

  @Test
  public void testConcreteVariableBoundInContext() {
    TypeVariable w = typeParameter(BoundedVariableBound.class, 0);
    TypeVariable v = typeParameter(BoundedVariableBound.class, 1);
    // With W := Number, V extends W is satisfied by Integer but not by String.
    Substitution context = new Substitution(w, ReferenceType.forClass(Number.class));
    assertTrue(v.canBeInstantiatedBy(JavaTypes.INT_TYPE.toBoxedPrimitive(), context));
    assertFalse(v.canBeInstantiatedBy(JavaTypes.STRING_TYPE, context));
    // Number satisfies V extends W with W := Number, but not with W := Integer.
    ReferenceType number = ReferenceType.forClass(Number.class);
    assertTrue(v.canBeInstantiatedBy(number, context));
    assertFalse(
        v.canBeInstantiatedBy(number, new Substitution(w, JavaTypes.INT_TYPE.toBoxedPrimitive())));
  }

  /**
   * A type parameter whose self-referential bound contains an array class.
   *
   * @param <T> the type parameter
   */
  static class StringArrayValueBound<T extends Map<T, String[]>> {}

  /** A class that satisfies the bound of {@link StringArrayValueBound}. */
  @SuppressWarnings("serial")
  static class StringArrayValueMap extends HashMap<StringArrayValueMap, String[]> {}

  @Test
  public void testArrayClassInSelfReferentialLazyBound() {
    TypeVariable t = typeParameter(StringArrayValueBound.class, 0);
    assertTrue(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(StringArrayValueMap.class)));
    assertFalse(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(SelfArrayMap.class)));
  }

  @Test
  public void testSubtypeTestOfCaptureVariableAgainstWildcardSelfBound()
      throws NoSuchFieldException {
    TypeVariable capture = typeArgument(capturedFieldType("wildcardSelfBoundField"), 0);
    TypeVariable otherCapture = typeArgument(capturedFieldType("wildcardSelfBoundField"), 0);
    assertNotEquals(capture, otherCapture);
    // The bound of each capture variable is Comparable<? super capture>, which refers to the
    // capture variable within a wildcard.  A subtype test of the bound against a type whose type
    // argument is a wildcard that mentions a capture variable tests that capture variable again.
    // Each subtype test terminates.
    ReferenceType bound = ((ReferenceBound) capture.getUpperTypeBound()).getBoundType();
    ReferenceType otherBound = ((ReferenceBound) otherCapture.getUpperTypeBound()).getBoundType();
    assertTrue(capture.isSubtypeOfOrEqualTo(bound));
    assertTrue(otherCapture.isSubtypeOfOrEqualTo(otherBound));
    assertFalse(capture.isSubtypeOfOrEqualTo(otherBound));
    assertFalse(otherCapture.isSubtypeOfOrEqualTo(bound));
    assertFalse(capture.isSubtypeOfOrEqualTo(otherCapture));
    // Comparable<? super Comparable<? super capture>>
    ReferenceType comparableToBound =
        new InstantiatedType(
            JavaTypes.COMPARABLE_TYPE,
            Collections.singletonList(
                new WildcardArgument(new WildcardType(new EagerReferenceBound(bound), false))));
    assertFalse(capture.isSubtypeOfOrEqualTo(comparableToBound));
    assertFalse(
        capture.isSubtypeOfOrEqualTo(JavaTypes.COMPARABLE_TYPE.instantiate(JavaTypes.STRING_TYPE)));
    assertTrue(capture.isSubtypeOfOrEqualTo(JavaTypes.OBJECT_TYPE));
  }

  /**
   * A class whose last type parameter is bounded by a type parameter bounded by another.
   *
   * @param <X> the first type parameter
   * @param <Y> the type parameter bounded by {@code X}
   * @param <Z> the type parameter bounded by {@code Y}
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class ChainedBound<X, Y extends X, Z extends Y> {
    /** A type whose last argument is a wildcard, whose capture is bounded by {@code Y}. */
    ChainedBound<X, Y, ?> lastWildcard;
  }

  @Test
  public void testSubstitutionChangesBoundOfVariableInCaptureBound() throws NoSuchFieldException {
    InstantiatedType capturedType =
        ((InstantiatedType)
                Type.forType(ChainedBound.class.getDeclaredField("lastWildcard").getGenericType()))
            .applyCaptureConversion();
    TypeVariable capture = typeArgument(capturedType, 2);
    TypeVariable x = typeParameter(ChainedBound.class, 0);
    // Substituting for X changes the bound of Y, which is the bound of the capture variable.  The
    // result is a copy of the capture variable whose bound is that copy of Y.
    ReferenceType substituted = capture.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    assertTrue(substituted instanceof TypeVariable);
    TypeVariable copy = (TypeVariable) substituted;
    assertFalse(
        copy + " should differ from " + capture + " in its bounds", copy.isIdenticalTo(capture));
    // Through the bound of Y, the copy is bounded by String.
    ReferenceType integerType = ClassOrInterfaceType.forClass(Integer.class);
    assertTrue(capture.canBeInstantiatedBy(integerType));
    assertFalse(copy.canBeInstantiatedBy(integerType));
  }

  @Test
  public void testTypeParametersAfterSubstituteIntoSiblingOfCaptureVariable()
      throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("nestedSiblingLastField");
    TypeVariable captureS = typeArgument(capturedType, 0);
    TypeVariable captureT = typeArgument(capturedType, 1);
    // The bound of captureT is Map<captureT, List<captureS>>.
    ReferenceType substituted =
        captureT.substitute(new Substitution(captureS, JavaTypes.STRING_TYPE));
    assertEquals(Collections.singletonList(substituted), substituted.getTypeParameters());
  }

  @Test
  public void testSubstituteVariableIntoFirstArgument() {
    TypeVariable t = typeParameter(SelfFirstArgumentBound.class, 0);
    TypeVariable v = typeParameter(Unbounded.class, 0);
    ParameterBound bound = t.getUpperTypeBound().substitute(new Substitution(t, v));
    assertTrue(
        "bound " + bound + " should be lazy since it contains a type variable",
        bound instanceof LazyReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class).instantiate(v, JavaTypes.STRING_TYPE),
        ((ReferenceBound) bound).getBoundType());
  }

  @Test
  public void testSubstituteConcreteTypeIntoFirstArgument() {
    TypeVariable t = typeParameter(SelfFirstArgumentBound.class, 0);
    ParameterBound bound =
        t.getUpperTypeBound().substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    assertFalse(
        "bound " + bound + " should be eager since it contains no type variable",
        bound instanceof LazyReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class)
            .instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE),
        ((ReferenceBound) bound).getBoundType());
  }

  /**
   * A class whose type parameter's bound contains the type parameter nested in a type argument.
   *
   * @param <T> the type parameter
   */
  static class SelfNestedArgumentBound<T extends Map<List<T>, String>> {}

  @Test
  public void testSubstituteVariableIntoNestedArgument() {
    TypeVariable t = typeParameter(SelfNestedArgumentBound.class, 0);
    TypeVariable v = typeParameter(Unbounded.class, 0);
    ParameterBound bound = t.getUpperTypeBound().substitute(new Substitution(t, v));
    assertTrue(
        "bound " + bound + " should be lazy since it contains a type variable",
        bound instanceof LazyReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class)
            .instantiate(
                GenericClassType.forClass(List.class).instantiate(v), JavaTypes.STRING_TYPE),
        ((ReferenceBound) bound).getBoundType());
    assertEquals(Collections.singletonList(v), bound.getTypeParameters());
  }

  @Test
  public void testSubstituteVariableIntoWildcardBound() {
    TypeVariable t = typeParameter(WildcardSelfBound.class, 0);
    TypeVariable v = typeParameter(Unbounded.class, 0);
    ParameterBound bound = t.getUpperTypeBound().substitute(new Substitution(t, v));
    assertTrue(
        "bound " + bound + " should be lazy since it contains a type variable",
        bound instanceof LazyReferenceBound);
    assertEquals(Collections.singletonList(v), bound.getTypeParameters());
    // The bound is Comparable<? super V>.
    InstantiatedType boundType = (InstantiatedType) ((ReferenceBound) bound).getBoundType();
    assertEquals(JavaTypes.COMPARABLE_TYPE, boundType.getGenericClassType());
    assertEquals(1, boundType.getTypeArguments().size());
    TypeArgument argument = boundType.getTypeArguments().get(0);
    assertTrue(argument + " should be a wildcard", argument instanceof WildcardArgument);
    WildcardArgument wildcard = (WildcardArgument) argument;
    assertFalse(wildcard + " should have a lower bound", wildcard.hasUpperBound());
    ParameterBound wildcardBound = wildcard.getTypeBound();
    assertTrue(wildcardBound instanceof ReferenceBound);
    assertEquals(v, ((ReferenceBound) wildcardBound).getBoundType());
  }

  @Test
  public void testSubstituteTypeContainingVariableIntoFirstArgument() {
    TypeVariable t = typeParameter(SelfFirstArgumentBound.class, 0);
    TypeVariable v = typeParameter(Unbounded.class, 0);
    InstantiatedType listOfV = GenericClassType.forClass(List.class).instantiate(v);
    ParameterBound bound = t.getUpperTypeBound().substitute(new Substitution(t, listOfV));
    assertTrue(
        "bound " + bound + " should be lazy since it contains a type variable",
        bound instanceof LazyReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class).instantiate(listOfV, JavaTypes.STRING_TYPE),
        ((ReferenceBound) bound).getBoundType());
    assertEquals(Collections.singletonList(v), bound.getTypeParameters());
  }

  @Test
  public void testCaptureConversionOfFirstArgumentBound() throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("selfFirstArgumentWildcardField");
    TypeVariable capture = typeArgument(capturedType, 0);
    // The capture variable's bound is Map<capture, String>, which refers to the capture variable.
    ParameterBound bound = capture.getUpperTypeBound();
    assertTrue(
        "bound " + bound + " should be lazy since it contains a type variable",
        bound instanceof LazyReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class).instantiate(capture, JavaTypes.STRING_TYPE),
        ((ReferenceBound) bound).getBoundType());
    assertEquals(Collections.singletonList(capture), capturedType.getTypeParameters());
  }

  @Test
  public void testSubtypeOfSuperWildcard() {
    TypeVariable t = typeParameter(FieldTypes.class);
    // T extends Comparable<T>, so T <: Comparable<? super T>.
    assertTrue(t.isSubtypeOfOrEqualTo(fieldType("superT")));
    // That would require Comparable<Object> <: T.
    assertFalse(t.isSubtypeOfOrEqualTo(fieldType("superComparableObject")));
    // The lower bound of the capture of `? super U` is U.
    assertTrue(typeParameter(FieldTypes.class, 1).isSubtypeOfOrEqualTo(captureVariable("superU")));
  }

  @Test
  public void testSubtypeOfVariable() {
    TypeVariable w = typeParameter(BoundedVariableBound.class, 0);
    TypeVariable v = typeParameter(BoundedVariableBound.class, 1);
    assertTrue(v.isSubtypeOfOrEqualTo(w));
    assertFalse(w.isSubtypeOfOrEqualTo(v));
  }

  @Test
  public void testCaptureVariableSubtype() {
    TypeVariable capture = captureVariable("selfComparableWildcard");
    GenericClassType comparable = GenericClassType.forClass(Comparable.class);
    assertFalse(capture.isSubtypeOfOrEqualTo(JavaTypes.STRING_TYPE));
    assertTrue(capture.isSubtypeOfOrEqualTo(fieldType("comparableWildcard")));
    assertTrue(capture.isSubtypeOfOrEqualTo(comparable.instantiate(capture)));
  }

  /** A class that is comparable to itself. */
  abstract static class ComparableToSelf implements Comparable<ComparableToSelf> {}

  /** A subclass of a class that is comparable to itself. */
  abstract static class SubclassOfComparableToSelf extends ComparableToSelf {}

  @Test
  public void testUnknownVariableBoundBySupertype() {
    // X extends Comparable<X> cannot be SubclassOfComparableToSelf, but it can be ComparableToSelf.
    ParameterBound bound = new EagerReferenceBound(typeParameter(SelfComparableBound.class));
    assertTrue(
        bound.isUpperBound(
            ClassOrInterfaceType.forClass(SubclassOfComparableToSelf.class), Substitution.EMPTY));
    assertFalse(bound.isUpperBound(JavaTypes.OBJECT_TYPE, Substitution.EMPTY));

    // The capture of ? super Number can be Number, a supertype of Integer.
    InstantiatedType listOfSuperNumber =
        GenericClassType.forClass(List.class)
            .instantiate(
                new WildcardType(
                    ParameterBound.forType(ClassOrInterfaceType.forClass(Number.class)), false));
    ReferenceType capture =
        ((ReferenceArgument) listOfSuperNumber.applyCaptureConversion().getTypeArguments().get(0))
            .getReferenceType();
    ParameterBound captureBound = new EagerReferenceBound(capture);
    assertTrue(
        captureBound.isUpperBound(
            ClassOrInterfaceType.forClass(Integer.class), Substitution.EMPTY));
    assertFalse(captureBound.isUpperBound(JavaTypes.STRING_TYPE, Substitution.EMPTY));
  }

  /**
   * A class whose type parameter T is bounded by its sibling S.
   *
   * @param <S> a type parameter
   * @param <T> a type parameter bounded by {@code S}
   */
  static class SiblingBound<S, T extends S> {}

  @Test
  public void testSubtypeOfVariableBoundedBySibling() {
    TypeVariable s = typeParameter(SiblingBound.class, 0);
    TypeVariable t = typeParameter(SiblingBound.class, 1);
    assertTrue(t.isSubtypeOfOrEqualTo(s));
    assertTrue(t.isSubtypeOfOrEqualTo(JavaTypes.OBJECT_TYPE));
    // S need not be a subtype of String.
    assertFalse(t.isSubtypeOfOrEqualTo(JavaTypes.STRING_TYPE));
  }

  /**
   * A class whose type parameter occurs more than once in its own bound.
   *
   * @param <T> a type parameter bounded by {@code Map<T, T>}
   */
  static class RepeatedSelfBound<T extends Map<T, T>> {}

  @Test
  public void testSubtypeOfVariableRepeatedInOwnBound() {
    TypeVariable t = typeParameter(RepeatedSelfBound.class, 0);
    assertTrue(t.isSubtypeOfOrEqualTo(GenericClassType.forClass(Map.class).instantiate(t, t)));
    assertTrue(t.isSubtypeOfOrEqualTo(JavaTypes.OBJECT_TYPE));
    assertFalse(t.isSubtypeOfOrEqualTo(JavaTypes.STRING_TYPE));
  }

  /** A field whose type has wildcard arguments for a type parameter and its sibling bound. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SiblingBound<?, ?> siblingBoundField;

  @Test
  public void testSubtypeOfCaptureVariableBoundedBySibling() throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("siblingBoundField");
    TypeVariable captureS = typeArgument(capturedType, 0);
    TypeVariable captureT = typeArgument(capturedType, 1);
    assertTrue(captureT.isSubtypeOfOrEqualTo(captureS));
    // The capture variable of S need not be a subtype of String.
    assertFalse(captureT.isSubtypeOfOrEqualTo(JavaTypes.STRING_TYPE));
  }

  @Test
  public void testSubtypeOfMemberOfIntersectionBound() {
    TypeVariable t = typeParameter(NumberRunnableBound.class, 0);
    // The bound of T is Number & Runnable.
    assertTrue(t.isSubtypeOfOrEqualTo(ClassOrInterfaceType.forClass(Number.class)));
    assertTrue(t.isSubtypeOfOrEqualTo(ClassOrInterfaceType.forClass(Runnable.class)));
    assertTrue(t.isSubtypeOfOrEqualTo(JavaTypes.OBJECT_TYPE));
    assertFalse(t.isSubtypeOfOrEqualTo(JavaTypes.STRING_TYPE));
  }

  /**
   * A class whose type parameter is bounded by a sibling that is bounded by {@code Integer}.
   *
   * @param <S> a type parameter bounded by {@code Integer}
   * @param <T> a type parameter bounded by {@code S}
   */
  static class IntegerSiblingBound<S extends Integer, T extends S> {}

  @Test
  public void testSubtypeOfBoundOfSibling() {
    TypeVariable t = typeParameter(IntegerSiblingBound.class, 1);
    assertTrue(t.isSubtypeOfOrEqualTo(ClassOrInterfaceType.forClass(Number.class)));
    assertFalse(t.isSubtypeOfOrEqualTo(JavaTypes.STRING_TYPE));
  }

  @Test
  public void testSubtypeOfSelfReferentialBound() {
    TypeVariable t = typeParameter(SelfComparable.class, 0);
    GenericClassType comparable = GenericClassType.forClass(Comparable.class);
    // The bound of T is Comparable<T>.
    assertTrue(t.isSubtypeOfOrEqualTo(comparable.instantiate(t)));
    assertFalse(t.isSubtypeOfOrEqualTo(comparable.instantiate(JavaTypes.STRING_TYPE)));
    assertFalse(t.isSubtypeOfOrEqualTo(ClassOrInterfaceType.forClass(Number.class)));
  }

  /**
   * A class whose type parameter is bounded like that of {@link Enum}.
   *
   * @param <E> a type parameter bounded by {@code Enum<E>}
   */
  static class EnumBound<E extends Enum<E>> {}

  @Test
  public void testSubtypeOfSupertypeOfEnumBound() {
    TypeVariable e = typeParameter(EnumBound.class, 0);
    // The bound of E is Enum<E>, which implements Serializable.
    ReferenceType enumOfE =
        ((LazyParameterBound) e.getUpperTypeBound()).toReferenceBound().getBoundType();
    assertTrue(e.isSubtypeOfOrEqualTo(enumOfE));
    assertTrue(e.isSubtypeOfOrEqualTo(ClassOrInterfaceType.forClass(java.io.Serializable.class)));
    assertFalse(
        e.isSubtypeOfOrEqualTo(
            GenericClassType.forClass(Comparable.class).instantiate(JavaTypes.STRING_TYPE)));
  }

  @Test
  public void testSubtypeOfWildcardSelfBound() {
    TypeVariable t = typeParameter(WildcardSelfBound.class, 0);
    // The bound of T is Comparable<? super T>, which is not a subtype of Comparable<T>.
    assertFalse(t.isSubtypeOfOrEqualTo(GenericClassType.forClass(Comparable.class).instantiate(t)));
  }

  /**
   * A class whose type parameter is bounded by {@code List<String>}.
   *
   * @param <T> a type parameter bounded by {@code List<String>}
   */
  static class StringListBound<T extends List<String>> {}

  /** A field of type {@code List<?>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<?> unboundedListField;

  /** A field of type {@code List<? extends Number>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? extends Number> numberListField;

  /** A field of type {@code List<? extends CharSequence>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? extends CharSequence> charSequenceListField;

  /** A field of type {@code List<? super String>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? super String> superStringListField;

  /** A field of type {@code List<? super Integer>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? super Integer> superIntegerListField;

  /** A field of type {@code Collection<?>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  Collection<?> unboundedCollectionField;

  /** A field of type {@code Collection<? extends Number>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  Collection<? extends Number> numberCollectionField;

  /**
   * Returns the type of the given field of this class.
   *
   * @param fieldName a field name of this class
   * @return the type of the field
   * @throws NoSuchFieldException if this class has no field named {@code fieldName}
   */
  private static ClassOrInterfaceType ownFieldType(String fieldName) throws NoSuchFieldException {
    return ClassOrInterfaceType.forType(
        TypeVariableTest.class.getDeclaredField(fieldName).getGenericType());
  }

  @Test
  public void testSubtypeOfWildcardInstantiation() throws NoSuchFieldException {
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    assertTrue(listOfString.isSubtypeOfOrEqualTo(ownFieldType("unboundedListField")));
    assertTrue(listOfString.isSubtypeOfOrEqualTo(ownFieldType("charSequenceListField")));
    assertTrue(listOfString.isSubtypeOfOrEqualTo(ownFieldType("superStringListField")));
    assertFalse(listOfString.isSubtypeOfOrEqualTo(ownFieldType("numberListField")));
    assertFalse(listOfString.isSubtypeOfOrEqualTo(ownFieldType("superIntegerListField")));
    // A wildcard argument is not contained by a non-wildcard argument.
    assertFalse(ownFieldType("charSequenceListField").isSubtypeOfOrEqualTo(listOfString));

    // A supertype with another rawtype is compared by containment of its type arguments.
    assertTrue(listOfString.isSubtypeOfOrEqualTo(ownFieldType("unboundedCollectionField")));
    assertFalse(listOfString.isSubtypeOfOrEqualTo(ownFieldType("numberCollectionField")));

    TypeVariable t = typeParameter(StringListBound.class, 0);
    assertTrue(t.isSubtypeOfOrEqualTo(ownFieldType("unboundedListField")));
    assertFalse(t.isSubtypeOfOrEqualTo(ownFieldType("numberListField")));
    assertTrue(t.isSubtypeOfOrEqualTo(ownFieldType("unboundedCollectionField")));
    assertFalse(t.isSubtypeOfOrEqualTo(ownFieldType("numberCollectionField")));
  }

  /** A field of type {@code List<List<?>>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<List<?>> unboundedListListField;

  /** A field of type {@code List<List<? super Integer>>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<List<? super Integer>> superIntegerListListField;

  /** A field of type {@code List<? extends List<? super Integer>>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? extends List<? super Integer>> extendsSuperIntegerListListField;

  /** A field of type {@code List<? extends List<?>>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? extends List<?>> extendsUnboundedListListField;

  /**
   * Tests that a wildcard nested in the bound of a wildcard type argument is compared by
   * containment (JLS section 4.5.1): {@code ? super Integer} does not contain {@code ?}, but {@code
   * ?} contains {@code ? super Integer}.
   */
  @Test
  public void testSubtypeOfNestedWildcard() throws NoSuchFieldException {
    ClassOrInterfaceType unboundedListList = ownFieldType("unboundedListListField");
    ClassOrInterfaceType superIntegerListList = ownFieldType("superIntegerListListField");
    ClassOrInterfaceType extendsSuperIntegerListList =
        ownFieldType("extendsSuperIntegerListListField");
    ClassOrInterfaceType extendsUnboundedListList = ownFieldType("extendsUnboundedListListField");

    assertFalse(unboundedListList.isSubtypeOfOrEqualTo(extendsSuperIntegerListList));
    assertTrue(superIntegerListList.isSubtypeOfOrEqualTo(extendsUnboundedListList));
    assertTrue(superIntegerListList.isSubtypeOfOrEqualTo(extendsSuperIntegerListList));
    assertTrue(unboundedListList.isSubtypeOfOrEqualTo(extendsUnboundedListList));
  }

  /**
   * Fields whose types have nested wildcards with a bound that mentions a type variable with a
   * recursive bound. Such a wildcard bound is a {@link LazyParameterBound}.
   *
   * @param <T> a type parameter with a self-referential bound
   */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class NestedLazyWildcardBounds<T extends Comparable<T>> {
    /**
     * A list whose elements are lists with a wildcard element type. The inner wildcard bound
     * differs from that of {@link #target}, so that comparing them converts the lazy bounds rather
     * than succeeding because the bounds are equal.
     */
    List<List<? extends ArrayList<T>>> source;

    /** A list with a wildcard element type whose bound has a wildcard. */
    List<? extends List<? extends List<T>>> target;
  }

  /**
   * Comparing nested wildcards whose bounds are lazy compares the bounds rather than throwing a
   * {@link LazyParameterBound.LazyBoundException}.
   */
  @Test
  public void testSubtypeOfNestedLazyWildcardBound() throws NoSuchFieldException {
    ClassOrInterfaceType source =
        ClassOrInterfaceType.forType(
            NestedLazyWildcardBounds.class.getDeclaredField("source").getGenericType());
    ClassOrInterfaceType target =
        ClassOrInterfaceType.forType(
            NestedLazyWildcardBounds.class.getDeclaredField("target").getGenericType());
    // Both wildcard bounds are lazy, so that this test detects a change in their representation.
    ClassOrInterfaceType sourceElement =
        (ClassOrInterfaceType)
            ((ReferenceArgument) source.getTypeArguments().get(0)).getReferenceType();
    assertTrue(
        ((WildcardArgument) sourceElement.getTypeArguments().get(0)).getTypeBound()
            instanceof LazyParameterBound);
    assertTrue(
        ((WildcardArgument) target.getTypeArguments().get(0)).getTypeBound()
            instanceof LazyParameterBound);
    assertTrue(source.isSubtypeOfOrEqualTo(target));
  }

  /**
   * A class whose type parameters have bounds that refer to each other.
   *
   * @param <T> a type parameter bounded by {@code Comparable<U>}
   * @param <U> a type parameter bounded by {@code Comparable<T>}
   */
  static class MutuallyRecursiveBounds<T extends Comparable<U>, U extends Comparable<T>> {}

  @Test
  public void testSubtypeOfBoundThatMentionsSibling() {
    TypeVariable t = typeParameter(MutuallyRecursiveBounds.class, 0);
    TypeVariable u = typeParameter(MutuallyRecursiveBounds.class, 1);
    GenericClassType comparable = GenericClassType.forClass(Comparable.class);
    // The bound of T is Comparable<U>.
    assertTrue(t.isSubtypeOfOrEqualTo(comparable.instantiate(u)));
    assertFalse(t.isSubtypeOfOrEqualTo(comparable.instantiate(t)));
    assertFalse(t.isSubtypeOfOrEqualTo(ClassOrInterfaceType.forClass(Number.class)));
  }

  /**
   * A generic interface that extends {@code Runnable}.
   *
   * @param <X> the type parameter
   */
  interface RunnableLeft<X> extends Runnable {}

  /**
   * A generic interface that extends {@code Runnable}.
   *
   * @param <X> the type parameter
   */
  interface RunnableRight<X> extends Runnable {}

  /**
   * A class whose type parameter has an intersection bound whose members refer to the type
   * parameter.
   *
   * @param <T> a type parameter bounded by {@code RunnableLeft<T> & RunnableRight<T>}
   */
  static class SelfReferentialIntersectionBound<T extends RunnableLeft<T> & RunnableRight<T>> {}

  @Test
  public void testSubtypeOfMemberOfSelfReferentialIntersectionBound() {
    TypeVariable t = typeParameter(SelfReferentialIntersectionBound.class, 0);
    assertTrue(
        t.isSubtypeOfOrEqualTo(GenericClassType.forClass(RunnableLeft.class).instantiate(t)));
    assertTrue(
        t.isSubtypeOfOrEqualTo(GenericClassType.forClass(RunnableRight.class).instantiate(t)));
    assertTrue(t.isSubtypeOfOrEqualTo(ClassOrInterfaceType.forClass(Runnable.class)));
    assertFalse(t.isSubtypeOfOrEqualTo(ClassOrInterfaceType.forClass(Number.class)));
  }

  /** A class that is a subtype of both {@code Number} and {@code Runnable}. */
  @SuppressWarnings("serial") // never instantiated
  abstract static class RunnableNumber extends Number implements Runnable {}

  @Test
  public void testLowerBoundOfIntersection() {
    ParameterBound intersection = typeParameter(NumberRunnableBound.class, 0).getUpperTypeBound();
    assertTrue(intersection instanceof IntersectionTypeBound);
    Substitution substitution = Substitution.EMPTY;
    ReferenceBound runnableNumber =
        new EagerReferenceBound(ClassOrInterfaceType.forClass(RunnableNumber.class));
    assertTrue(runnableNumber.isLowerBound(intersection, substitution));
    // Integer is a Number but not a Runnable.
    ReferenceBound integer = new EagerReferenceBound(JavaTypes.INT_TYPE.toBoxedPrimitive());
    assertFalse(integer.isLowerBound(intersection, substitution));
  }

  /**
   * A class whose type parameter's bound is a class that refers to the type parameter.
   *
   * @param <T> the type parameter
   */
  static class SelfArrayListBound<T extends ArrayList<T>> {}

  @Test
  public void testSubtypeOfSupertypeOfSelfReferentialBound() {
    TypeVariable t = typeParameter(SelfArrayListBound.class, 0);
    // T is a subtype of its bound ArrayList<T>, which is a subtype of List<T>.
    InstantiatedType listOfT = GenericClassType.forClass(List.class).instantiate(t);
    assertTrue(t + " should be a subtype of " + listOfT, t.isSubtypeOfOrEqualTo(listOfT));
  }

  @Test
  public void testLazyUpperBoundOfUnknownVariableTriesSupertypes() {
    // The unknown T, with T extends Comparable<T>, can be ComparableBase, a supertype of
    // ComparableSub, though it cannot be ComparableSub.
    LazyReferenceBound bound = new LazyReferenceBound(typeParameter(SelfComparableBound.class, 0));
    assertTrue(
        bound.isUpperBound(ClassOrInterfaceType.forClass(ComparableSub.class), Substitution.EMPTY));
  }

  @Test
  public void testLazyParameterBoundHasUpperBoundOfItsType() {
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    ParameterBound lazyBound = t.getUpperTypeBound();
    assertTrue(lazyBound instanceof LazyParameterBound);
    ReferenceType comparableOfT = GenericClassType.forClass(Comparable.class).instantiate(t);
    // Both bounds are Comparable<T>.
    assertTrue(new EagerReferenceBound(comparableOfT).isUpperBound(lazyBound, Substitution.EMPTY));
    assertFalse(
        new EagerReferenceBound(JavaTypes.STRING_TYPE).isUpperBound(lazyBound, Substitution.EMPTY));
  }

  /**
   * A class with a field whose type has a wildcard bounded below by the type parameter.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class SuperOfParameter<T> {
    /** A wildcard type whose lower bound is the type parameter. */
    Comparable<? super T> superOfT;
  }

  @Test
  public void testVariableIsSubtypeOfCaptureWithItAsLowerBound() throws NoSuchFieldException {
    TypeVariable t = typeParameter(SuperOfParameter.class, 0);
    Field field = SuperOfParameter.class.getDeclaredField("superOfT");
    InstantiatedType captured =
        ((InstantiatedType) Type.forType(field.getGenericType())).applyCaptureConversion();
    ReferenceType capture =
        ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    // T is the lower bound of the capture of `? super T`.
    assertTrue(Subtyping.isSubtypeOrEqual(t, capture, Substitution.EMPTY));
    assertFalse(Subtyping.isSubtypeOrEqual(JavaTypes.OBJECT_TYPE, capture, Substitution.EMPTY));
  }

  /**
   * A generic interface.
   *
   * @param <E> the type parameter
   */
  interface ArrayBox<E> {}

  /**
   * A class whose supertype has an array of its type parameter as a type argument.
   *
   * @param <T> the type parameter
   */
  static class ArrayOfArgumentBox<T> implements ArrayBox<T[]> {}

  /** Fields whose types are instantiations of {@link ArrayBox} and its subclass. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class ArrayBoxFields {
    /** A field whose type has a wildcard that the supertype puts in an array type. */
    ArrayOfArgumentBox<?> wildcardSource;

    /** A field whose type has a wildcard type argument. */
    ArrayBox<?> wildcardTarget;

    /** A field whose type is not a supertype of {@link #wildcardSource}. */
    ArrayBox<String> stringTarget;

    /** A field whose type has a wildcard bounded below, which the supertype puts in an array. */
    ArrayOfArgumentBox<? super String> superStringSource;

    /**
     * A field whose type is a supertype of {@link #superStringSource} only if the capture of {@code
     * ? super String} precedes the supertype lookup.
     */
    ArrayBox<? super String[]> superStringArrayTarget;
  }

  /**
   * Returns the type of the given field of {@link ArrayBoxFields}.
   *
   * @param fieldName the name of a field of {@link ArrayBoxFields}
   * @return the type of the field
   * @throws NoSuchFieldException if there is no such field
   */
  private static ReferenceType arrayBoxFieldType(String fieldName) throws NoSuchFieldException {
    return (ReferenceType)
        Type.forType(ArrayBoxFields.class.getDeclaredField(fieldName).getGenericType());
  }

  /**
   * The wildcard of a type is captured before its supertypes are computed, so that a supertype does
   * not contain an array of a wildcard.
   */
  @Test
  public void testSubtypeWithWildcardInArrayOfSupertype() throws NoSuchFieldException {
    ReferenceType source = arrayBoxFieldType("wildcardSource");
    Substitution substitution = Substitution.EMPTY;
    assertTrue(
        Subtyping.isSubtypeOrEqual(source, arrayBoxFieldType("wildcardTarget"), substitution));
    assertFalse(
        Subtyping.isSubtypeOrEqual(source, arrayBoxFieldType("stringTarget"), substitution));
    // Capturing ArrayOfArgumentBox<? super String> first keeps String as the lower bound of the
    // array component type.  Projecting it to ArrayBox<? extends Object[]> first would lose it.
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            arrayBoxFieldType("superStringSource"),
            arrayBoxFieldType("superStringArrayTarget"),
            substitution));
  }

  /**
   * Fields whose types have wildcards bounded below.
   *
   * @param <S> a type parameter that the substitutions instantiate
   * @param <U> a type parameter that stands for an unknown type
   */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class UnknownInLowerBound<S, U> {
    /** A field whose wildcard is bounded below by a list of {@code String}. */
    List<? super List<String>> superStringList;

    /** A field whose wildcard is bounded below by a set of {@code String}. */
    List<? super Set<String>> superStringSet;

    /** A field whose wildcard is bounded above. */
    List<? extends List<String>> extendsStringList;

    /** A field whose wildcard is bounded below by a list of the unknown. */
    List<? super List<U>> superUList;
  }

  /**
   * Returns the type argument, which is a capture variable, of the capture conversion of the type
   * of the given field of {@link UnknownInLowerBound}.
   *
   * @param fieldName the name of a field of {@link UnknownInLowerBound}
   * @return the type argument of the capture conversion of the field's type
   * @throws NoSuchFieldException if there is no such field
   */
  private static TypeArgument captureOfUnknownInLowerBoundField(String fieldName)
      throws NoSuchFieldException {
    InstantiatedType type =
        (InstantiatedType)
            Type.forType(UnknownInLowerBound.class.getDeclaredField(fieldName).getGenericType());
    return type.applyCaptureConversion().getTypeArguments().get(0);
  }

  /**
   * A type that contains an unknown can be a subtype of a capture variable, by being a subtype of
   * the capture variable's lower bound.
   */
  @Test
  public void testUnknownTypeCanBeSubtypeOfCaptureLowerBound() throws NoSuchFieldException {
    TypeVariable s = typeParameter(UnknownInLowerBound.class, 0);
    TypeVariable u = typeParameter(UnknownInLowerBound.class, 1);
    Substitution substitution = new Substitution(Arrays.asList(s, u), JavaTypes.STRING_TYPE, u);
    assertTrue(substitution.isUnknown(u));
    TypeArgument superUList =
        ((InstantiatedType)
                Type.forType(
                    UnknownInLowerBound.class.getDeclaredField("superUList").getGenericType()))
            .getTypeArguments()
            .get(0);
    // ? super List<U> contains the capture of ? super List<String>, by choosing String for U.
    assertTrue(
        Subtyping.contains(
            superUList, captureOfUnknownInLowerBoundField("superStringList"), substitution));
    // No choice for U makes List<U> a subtype of Set<String>.
    assertFalse(
        Subtyping.contains(
            superUList, captureOfUnknownInLowerBoundField("superStringSet"), substitution));
    // The capture of ? extends List<String> has no lower bound other than the null type.
    assertFalse(
        Subtyping.contains(
            superUList, captureOfUnknownInLowerBoundField("extendsStringList"), substitution));
  }

  /**
   * A class whose type parameter is bounded by a member class of the class itself. No other test
   * uses this class, so the first conversion of its type parameter starts from empty caches.
   *
   * @param <T> a type parameter bounded by a member class of a parameterization of this class
   */
  static class MemberOfSelfBound<T extends MemberOfSelfBound<?>.Inner> {
    /** A member class. */
    @SuppressWarnings("ClassCanBeStatic")
    class Inner {}
  }

  /**
   * A class whose type parameter is bounded by a parameterization of the class itself. No other
   * test uses this class, so the first conversion of the class starts from empty caches.
   *
   * @param <T> a type parameter bounded by a parameterization of this class
   */
  static class ColdSelfBound<T extends ColdSelfBound<?>> {}

  /**
   * Converting a type parameter whose bound mentions the declaring class does not recurse without
   * end, whether the type parameter or the class is converted first.
   */
  @Test
  public void testColdLoadOfBoundThatMentionsDeclaringClass() {
    TypeVariable t = TypeVariable.forType(MemberOfSelfBound.class.getTypeParameters()[0]);
    ReferenceType boundType = ((ReferenceBound) t.getUpperTypeBound()).getBoundType();
    assertEquals(MemberOfSelfBound.Inner.class, boundType.getRuntimeClass());
    assertSame(t, GenericClassType.forClass(MemberOfSelfBound.class).getTypeParameters().get(0));

    GenericClassType coldSelfBound = GenericClassType.forClass(ColdSelfBound.class);
    TypeVariable u = coldSelfBound.getTypeParameters().get(0);
    assertSame(u, TypeVariable.forType(ColdSelfBound.class.getTypeParameters()[0]));
    assertEquals(
        ColdSelfBound.class,
        ((ReferenceBound) u.getUpperTypeBound()).getBoundType().getRuntimeClass());
  }

  /**
   * A class whose second type parameter is bounded by a list of the first.
   *
   * @param <X> a type parameter
   * @param <Y> a type parameter bounded by a list of {@code X}
   */
  static class ListOfFirstBound<X, Y extends List<X>> {}

  /**
   * A copy of a type variable is an instantiation of another copy only if it is within the other
   * copy's bounds.
   */
  @Test
  public void testCopyWithOtherBoundIsNotInstantiation() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(ListOfFirstBound.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    TypeVariable y = parameters.get(1);
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    TypeVariable integerCopy = (TypeVariable) y.substitute(new Substitution(x, integerType));
    TypeVariable otherIntegerCopy = (TypeVariable) y.substitute(new Substitution(x, integerType));
    TypeVariable stringCopy =
        (TypeVariable) y.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    assertEquals(integerCopy, stringCopy);
    assertNotSame(integerCopy, otherIntegerCopy);
    assertTrue(integerCopy.isInstantiationOf(integerCopy));
    assertTrue(integerCopy.isInstantiationOf(otherIntegerCopy));
    assertFalse(integerCopy.isInstantiationOf(stringCopy));
    assertFalse(stringCopy.isInstantiationOf(integerCopy));
    assertNotNull(integerCopy.getInstantiatingSubstitution(otherIntegerCopy));
    assertNull(integerCopy.getInstantiatingSubstitution(stringCopy));
    assertNull(stringCopy.getInstantiatingSubstitution(integerCopy));
  }

  /**
   * A class with a field whose type has a wildcard with a lazy bound.
   *
   * @param <T> a type parameter with a self-referential bound
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class LazyWildcardBoundHolder<T extends Comparable<T>> {
    /** A field whose wildcard bound mentions {@code T}, so the bound is lazy. */
    List<? extends Comparable<T>> comparableList;
  }

  /** A lazy wildcard bound is identical to the reference bound that it converts to. */
  @Test
  public void testLazyWildcardBoundIsIdenticalToResolvedBound() throws NoSuchFieldException {
    InstantiatedType lazyForm =
        (InstantiatedType)
            Type.forType(
                LazyWildcardBoundHolder.class.getDeclaredField("comparableList").getGenericType());
    ParameterBound lazyBound =
        ((WildcardArgument) lazyForm.getTypeArguments().get(0)).getTypeBound();
    assertTrue(lazyBound instanceof LazyParameterBound);
    ReferenceBound resolvedBound = ((LazyParameterBound) lazyBound).toReferenceBound();
    assertNotNull(resolvedBound);
    InstantiatedType resolvedForm =
        new InstantiatedType(
            GenericClassType.forClass(List.class),
            Collections.singletonList(new WildcardArgument(new WildcardType(resolvedBound, true))));
    // `equals` distinguishes the representations of the wildcard bound.
    assertFalse(lazyForm.equals(resolvedForm));
    assertTrue(TypeVariable.areIdentical(lazyForm, resolvedForm));
    assertTrue(TypeVariable.areIdentical(resolvedForm, lazyForm));
    TypeVariable t = typeParameter(LazyWildcardBoundHolder.class, 0);
    assertTrue(new Substitution(t, lazyForm).isConsistentWith(new Substitution(t, resolvedForm)));
  }

  /**
   * A generic class with a member class that declares no type parameters.
   *
   * @param <T> the type parameter
   */
  static class OuterWithPlainInner<T> {
    /** A member class that declares no type parameters. */
    class Inner {}
  }

  /** Fields whose types are member classes of parameterized types. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class PlainInnerFields {
    /** A member class of {@code OuterWithPlainInner<String>}. */
    OuterWithPlainInner<String>.Inner stringInner;

    /** A member class of {@code OuterWithPlainInner<Integer>}. */
    OuterWithPlainInner<Integer>.Inner integerInner;

    /** A parameterized type that is not related to the member classes. */
    List<String> stringList;

    /** A member class of {@code OuterWithPlainInner<? extends Integer>}. */
    OuterWithPlainInner<? extends Integer>.Inner extendsIntegerInner;

    /** A member class of {@code OuterWithPlainInner<? extends Number>}. */
    OuterWithPlainInner<? extends Number>.Inner extendsNumberInner;
  }

  @Test
  public void testSubtypeOfMemberClassWithoutTypeParameters() throws NoSuchFieldException {
    ReferenceType stringInner = plainInnerFieldType("stringInner");
    ReferenceType integerInner = plainInnerFieldType("integerInner");
    ReferenceType stringList = plainInnerFieldType("stringList");
    Substitution substitution = Substitution.EMPTY;
    assertTrue(stringInner instanceof NonParameterizedType);
    assertTrue(stringInner.isParameterized());
    assertTrue(Subtyping.isSubtypeOrEqual(stringInner, stringInner, substitution));
    assertFalse(Subtyping.isSubtypeOrEqual(integerInner, stringInner, substitution));
    assertFalse(Subtyping.isSubtypeOrEqual(stringList, stringInner, substitution));
  }

  /**
   * A class whose type parameter's bound is a member class of a type that mentions a sibling type
   * parameter.
   *
   * @param <U> a type parameter
   * @param <T> a type parameter whose bound mentions {@code U}
   */
  static class PlainInnerSiblingBound<U extends Number, T extends OuterWithPlainInner<U>.Inner> {}

  @Test
  public void testMemberClassBoundWithUnmappedSibling() throws NoSuchFieldException {
    TypeVariable t = typeParameter(PlainInnerSiblingBound.class, 1);
    ReferenceType integerInner = plainInnerFieldType("integerInner");
    ReferenceType stringInner = plainInnerFieldType("stringInner");
    // U can be Integer.
    assertTrue(t.canBeInstantiatedBy(integerInner));
    // U cannot be String, which is not a Number.
    assertFalse(t.canBeInstantiatedBy(stringInner));
  }

  /**
   * A member class whose enclosing type has a wildcard argument is a subtype of whatever its
   * capture is a subtype of.
   */
  @Test
  public void testSubtypeOfMemberClassWithWildcardInEnclosingType() throws NoSuchFieldException {
    ReferenceType extendsIntegerInner = plainInnerFieldType("extendsIntegerInner");
    ReferenceType extendsNumberInner = plainInnerFieldType("extendsNumberInner");
    Substitution substitution = Substitution.EMPTY;
    // OuterWithPlainInner<? extends Number> contains the capture of ? extends Integer.
    assertTrue(Subtyping.isSubtypeOrEqual(extendsIntegerInner, extendsNumberInner, substitution));
    assertTrue(Subtyping.isSubtypeOrEqual(extendsNumberInner, extendsNumberInner, substitution));
    assertFalse(Subtyping.isSubtypeOrEqual(extendsNumberInner, extendsIntegerInner, substitution));
  }

  /** An eager bound compares the enclosing types of member classes by containment. */
  @Test
  public void testEagerBoundOfMemberClassWithWildcardOwner() throws NoSuchFieldException {
    ReferenceType extendsIntegerInner = plainInnerFieldType("extendsIntegerInner");
    ReferenceType extendsNumberInner = plainInnerFieldType("extendsNumberInner");
    ParameterBound integerBound = new EagerReferenceBound(extendsIntegerInner);
    ParameterBound numberBound = new EagerReferenceBound(extendsNumberInner);
    Substitution substitution = Substitution.EMPTY;
    assertTrue(numberBound.isUpperBound(extendsIntegerInner, substitution));
    assertTrue(numberBound.isUpperBound(extendsNumberInner, substitution));
    assertFalse(integerBound.isUpperBound(extendsNumberInner, substitution));
    assertTrue(integerBound.isLowerBound(extendsNumberInner, substitution));
    assertTrue(numberBound.isLowerBound(extendsNumberInner, substitution));
    assertFalse(numberBound.isLowerBound(extendsIntegerInner, substitution));
  }

  /**
   * Returns the type of the given field of {@link PlainInnerFields}.
   *
   * @param name the name of the field
   * @return the type of the field
   * @throws NoSuchFieldException if there is no such field
   */
  private static ReferenceType plainInnerFieldType(String name) throws NoSuchFieldException {
    return (ReferenceType)
        Type.forType(PlainInnerFields.class.getDeclaredField(name).getGenericType());
  }

  /**
   * Fields whose types are lists of member classes of parameterized types.
   *
   * @param <S> a type parameter
   * @param <U> a type parameter
   */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class PlainInnerListFields<S, U> {
    /** A list of member classes of {@code OuterWithPlainInner<String>}. */
    List<OuterWithPlainInner<String>.Inner> stringInnerList;

    /** A list of member classes of {@code OuterWithPlainInner<Integer>}. */
    List<OuterWithPlainInner<Integer>.Inner> integerInnerList;

    /** A list of member classes of {@code OuterWithPlainInner<U>}. */
    List<OuterWithPlainInner<U>.Inner> variableInnerList;
  }

  @Test
  public void testSameMemberClassWithUnknownInEnclosingType() throws NoSuchFieldException {
    ReferenceType stringInnerList = plainInnerListFieldType("stringInnerList");
    ReferenceType integerInnerList = plainInnerListFieldType("integerInnerList");
    ReferenceType variableInnerList = plainInnerListFieldType("variableInnerList");
    TypeVariable s = typeParameter(PlainInnerListFields.class, 0);
    TypeVariable u = typeParameter(PlainInnerListFields.class, 1);
    // U is a sibling of S, which the substitution instantiates, so mapping U to itself makes it an
    // unknown, which can be String.
    Substitution unknownU =
        new Substitution(s, JavaTypes.STRING_TYPE).extendWithIdentity(Collections.singletonList(u));
    assertTrue(Subtyping.isSubtypeOrEqual(stringInnerList, variableInnerList, unknownU));
    assertFalse(Subtyping.isSubtypeOrEqual(integerInnerList, stringInnerList, unknownU));
    // U stands for itself, which is not String.
    assertFalse(Subtyping.isSubtypeOrEqual(stringInnerList, variableInnerList, Substitution.EMPTY));
  }

  /**
   * Returns the type of the given field of {@link PlainInnerListFields}.
   *
   * @param name the name of the field
   * @return the type of the field
   * @throws NoSuchFieldException if there is no such field
   */
  private static ReferenceType plainInnerListFieldType(String name) throws NoSuchFieldException {
    return (ReferenceType)
        Type.forType(PlainInnerListFields.class.getDeclaredField(name).getGenericType());
  }

  /**
   * A generic class with a generic member class.
   *
   * @param <E> the type parameter
   */
  static class GenericOuter<E> {
    /**
     * A generic member class.
     *
     * @param <T> the type parameter
     */
    class GenericInner<T> {}
  }

  @Test
  public void testSubtypeComparesEnclosingTypesOfTypeArguments() {
    // ClassOrInterfaceType.forClass records the enclosing type GenericOuter<E>, so the type
    // parameters are E and T.
    GenericClassType innerType =
        (GenericClassType) ClassOrInterfaceType.forClass(GenericOuter.GenericInner.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    InstantiatedType numberInner =
        innerType.instantiate(ClassOrInterfaceType.forClass(Number.class), integerType);
    InstantiatedType integerInner = innerType.instantiate(integerType, integerType);
    // GenericOuter<Number>.GenericInner<Integer> and GenericOuter<Integer>.GenericInner<Integer>
    // differ only in their enclosing types.  They are different types, and so are lists of them.
    assertFalse(numberInner.equals(integerInner));
    GenericClassType listType = GenericClassType.forClass(List.class);
    assertFalse(
        Subtyping.isSubtypeOrEqual(
            listType.instantiate(integerInner),
            listType.instantiate(numberInner),
            Substitution.EMPTY));
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            listType.instantiate(numberInner),
            listType.instantiate(numberInner),
            Substitution.EMPTY));
  }

  @Test
  public void testLazyLowerBoundComparesEnclosingTypes() {
    GenericClassType innerType =
        (GenericClassType) ClassOrInterfaceType.forClass(GenericOuter.GenericInner.class);
    TypeVariable u = typeParameter(PlainInnerListFields.class, 1);
    ReferenceType numberType = ClassOrInterfaceType.forClass(Number.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    InstantiatedType numberInner = innerType.instantiate(numberType, u);
    InstantiatedType integerInner = innerType.instantiate(integerType, u);
    // The two types differ only in their enclosing types.
    assertFalse(numberInner.equals(integerInner));
    LazyReferenceBound bound = new LazyReferenceBound(numberInner);
    Substitution empty = Substitution.EMPTY;
    assertTrue(bound.hasLowerBound(new EagerReferenceBound(numberInner), empty));
    assertFalse(bound.hasLowerBound(new EagerReferenceBound(integerInner), empty));
  }

  @Test
  public void testAreIdenticalComparesEachTypeArgument() {
    TypeVariable y = typeParameter(ListBound.class, 1);
    TypeVariable copyY =
        y.createCopyWithBounds(
            y.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.STRING_TYPE));
    assertEquals(y, copyY);
    assertFalse(y.isIdenticalTo(copyY));
    GenericClassType mapType = GenericClassType.forClass(Map.class);
    InstantiatedType yy = mapType.instantiate(y, y);
    InstantiatedType yCopyY = mapType.instantiate(y, copyY);
    assertEquals(yy, yCopyY);
    assertTrue(TypeVariable.areIdentical(yy, mapType.instantiate(y, y)));
    // The second type argument differs in its bound, though getTypeParameters() of each type,
    // which removes duplicates, is the same.
    assertFalse(TypeVariable.areIdentical(yy, yCopyY));
  }

  /** Fields whose types have wildcards with member classes of parameterized types. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class WildcardInnerFields {
    /** A member class of {@code OuterWithPlainInner<?>}. */
    OuterWithPlainInner<?>.Inner wildcardInner;
  }

  @Test
  public void testCaptureConversionOfMemberClassDoesNotChangeType() throws NoSuchFieldException {
    java.lang.reflect.Type fieldType =
        WildcardInnerFields.class.getDeclaredField("wildcardInner").getGenericType();
    NonParameterizedType wildcardInner = (NonParameterizedType) Type.forType(fieldType);
    assertTrue(wildcardInner.hasWildcardArgument());
    NonParameterizedType captured = wildcardInner.applyCaptureConversion();
    assertFalse(captured.hasWildcardArgument());
    // Capture conversion does not change the type that it converts.
    assertTrue(wildcardInner.hasWildcardArgument());
  }

  @Test
  public void testSuperWildcardOfMemberClassWithUnknownInEnclosingType()
      throws NoSuchFieldException {
    ReferenceType stringInner = plainInnerFieldType("stringInner");
    ReferenceType stringList = plainInnerFieldType("stringList");
    InstantiatedType variableInnerList =
        (InstantiatedType) plainInnerListFieldType("variableInnerList");
    // OuterWithPlainInner<U>.Inner
    ReferenceType variableInner =
        ((ReferenceArgument) variableInnerList.getTypeArguments().get(0)).getReferenceType();
    TypeVariable s = typeParameter(PlainInnerListFields.class, 0);
    TypeVariable u = typeParameter(PlainInnerListFields.class, 1);
    Substitution unknownU =
        new Substitution(s, JavaTypes.STRING_TYPE).extendWithIdentity(Collections.singletonList(u));
    // ? super OuterWithPlainInner<U>.Inner
    WildcardArgument superVariableInner =
        new WildcardArgument(new WildcardType(new EagerReferenceBound(variableInner), false));
    // U can be String.
    assertTrue(Subtyping.contains(superVariableInner, TypeArgument.forType(stringInner), unknownU));
    // With U fixed, OuterWithPlainInner<U>.Inner is not a subtype of
    // OuterWithPlainInner<String>.Inner.
    assertFalse(
        Subtyping.contains(
            superVariableInner, TypeArgument.forType(stringInner), Substitution.EMPTY));
    assertFalse(Subtyping.contains(superVariableInner, TypeArgument.forType(stringList), unknownU));
  }

  /**
   * A class with a field whose type has a wildcard with a lazy bound, which mentions a type
   * parameter whose bound is self-referential.
   *
   * @param <T> a type parameter whose bound is self-referential
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class LazyWildcardBound<T extends Comparable<T>> {
    /** A list whose type argument is a wildcard whose bound mentions {@code T}. */
    List<? extends Comparable<T>> comparableList;
  }

  @Test
  public void testContainmentByWildcardWithLazyBound() throws NoSuchFieldException {
    TypeVariable t = typeParameter(LazyWildcardBound.class, 0);
    InstantiatedType comparableList =
        (InstantiatedType)
            Type.forType(
                LazyWildcardBound.class.getDeclaredField("comparableList").getGenericType());
    WildcardArgument wildcard = (WildcardArgument) comparableList.getTypeArguments().get(0);
    assertTrue(wildcard.getTypeBound() instanceof LazyParameterBound);
    GenericClassType listType = GenericClassType.forClass(List.class);
    // T is a subtype of its bound Comparable<T>, so ? extends Comparable<T> contains T.
    assertTrue(
        Subtyping.isSubtypeOrEqual(listType.instantiate(t), comparableList, Substitution.EMPTY));
    // String is a Comparable<String>, not a Comparable<T>.
    assertFalse(
        Subtyping.isSubtypeOrEqual(
            listType.instantiate(JavaTypes.STRING_TYPE), comparableList, Substitution.EMPTY));
    // A wildcard with a lazy bound contains itself.
    assertTrue(wildcard.contains(wildcard));
    assertTrue(comparableList.isSubtypeOfOrEqualTo(comparableList));
  }

  @Test
  public void testChainedBoundWithInstantiatedEnd() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(ChainedBound.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    TypeVariable y = parameters.get(1);
    TypeVariable z = parameters.get(2);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType numberType = ClassOrInterfaceType.forClass(Number.class);
    // The parameters are X, Y extends X, and Z extends Y.
    // With X := Number, Z and Y can both be Integer.
    assertTrue(z.canBeInstantiatedBy(integerType, new Substitution(x, numberType)));
    assertFalse(z.canBeInstantiatedBy(integerType, new Substitution(x, JavaTypes.STRING_TYPE)));
    // With Y := Number, Z can be Integer.
    assertTrue(z.canBeInstantiatedBy(integerType, new Substitution(y, numberType)));
    assertFalse(z.canBeInstantiatedBy(integerType, new Substitution(y, JavaTypes.STRING_TYPE)));
  }

  /** A field whose type has a wildcard bounded by an array type with no type variable. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  Collection<? extends List<String>[]> arrayWildcardField;

  @Test
  public void testVariableFreeArrayWildcardBound() throws NoSuchFieldException {
    TypeVariable capture = typeArgument(capturedFieldType("arrayWildcardField"), 0);
    ReferenceType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    assertTrue(capture.canBeInstantiatedBy(ArrayType.ofComponentType(listOfString)));
    assertFalse(capture.canBeInstantiatedBy(ArrayType.ofComponentType(JavaTypes.STRING_TYPE)));
  }

  /**
   * Type parameters whose bounds form a cycle through a parameterized type: {@code V}'s bound
   * mentions {@code W} and {@code A}, and {@code A extends W extends V}.
   *
   * @param <V> a type parameter whose bound refers to {@code W} and {@code A}
   * @param <W> a type parameter bounded by {@code V}
   * @param <A> a type parameter bounded by {@code W}
   */
  static class ChainedVariableBounds<V extends Pair<W, A>, W extends V, A extends W> {}

  /** A class that is a pair of itself and itself, and so can instantiate {@code V}. */
  abstract static class PairOfSelf implements Pair<PairOfSelf, PairOfSelf> {}

  /**
   * A class that cannot instantiate {@code V} in {@link ChainedVariableBounds}: that would need
   * {@code W := PairOfSelfAndOther} and {@code A := PairOfSelf}, but {@code A extends W} does not
   * hold, since {@link PairOfSelf} is not a subtype of {@link PairOfSelfAndOther}.
   */
  abstract static class PairOfSelfAndOther implements Pair<PairOfSelfAndOther, PairOfSelf> {}

  /**
   * Checking {@code V := PairOfSelfAndOther} substitutes it into the bound of {@code A}, which is
   * {@code W}, whose bound is {@code V}. The substitution must reach the bound of {@code W} within
   * the bound of {@code A}, so that {@code A := PairOfSelf} is checked against {@code
   * PairOfSelfAndOther}.
   */
  @Test
  public void testSubstitutionReachesBoundOfVariableInBound() {
    TypeVariable v = typeParameter(ChainedVariableBounds.class, 0);
    assertTrue(v.canBeInstantiatedBy(ClassOrInterfaceType.forClass(PairOfSelf.class)));
    assertFalse(v.canBeInstantiatedBy(ClassOrInterfaceType.forClass(PairOfSelfAndOther.class)));
  }

  /**
   * Type parameters, two of which are bounded by a type that contains {@code V}, whose bound
   * contains {@code K}.
   *
   * @param <K> the key type
   * @param <V> a type parameter whose bound refers to {@code K} and to itself
   * @param <W> a type parameter bounded by {@code V}
   * @param <Y> a type parameter bounded by a list of {@code V}
   */
  static class BoundsContainingKeyedMap<
      K, V extends Map<K, List<V>>, W extends V, Y extends List<V>> {}

  /** A map whose keys are integers. */
  abstract static class IntegerKeyedMap implements Map<Integer, List<IntegerKeyedMap>> {}

  /**
   * A substitution for {@code K} changes the bound of {@code V}, and so the bounds of {@code W} and
   * {@code Y}, which contain {@code V}.
   */
  @Test
  public void testSubstitutionChangesBoundOfVariableInBound() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(BoundsContainingKeyedMap.class).getTypeParameters();
    Substitution keyIsString = new Substitution(parameters.get(0), JavaTypes.STRING_TYPE);
    ReferenceType integerKeyedMap = ClassOrInterfaceType.forClass(IntegerKeyedMap.class);
    TypeVariable w = parameters.get(2);
    assertTrue(w.canBeInstantiatedBy(integerKeyedMap));
    assertFalse(((TypeVariable) w.substitute(keyIsString)).canBeInstantiatedBy(integerKeyedMap));
    TypeVariable y = parameters.get(3);
    InstantiatedType listOfIntegerKeyedMap =
        GenericClassType.forClass(List.class).instantiate(integerKeyedMap);
    assertTrue(y.canBeInstantiatedBy(listOfIntegerKeyedMap));
    assertFalse(
        ((TypeVariable) y.substitute(keyIsString)).canBeInstantiatedBy(listOfIntegerKeyedMap));
  }

  /**
   * The type parameters of a copy of a type variable, whose bound contains the original type
   * variable, start with the copy.
   */
  @Test
  public void testTypeParametersOfCopyStartWithCopy() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(BoundsContainingKeyedMap.class).getTypeParameters();
    TypeVariable original = parameters.get(1);
    TypeVariable copy =
        (TypeVariable)
            original.substitute(new Substitution(parameters.get(0), JavaTypes.STRING_TYPE));
    assertNotSame(original, copy);
    assertEquals(original, copy);
    // The bound of the copy is Map<String, List<V>>.
    InstantiatedType copyBound =
        (InstantiatedType) ((ReferenceBound) copy.getUpperTypeBound()).getBoundType();
    assertEquals(
        JavaTypes.STRING_TYPE,
        ((ReferenceArgument) copyBound.getTypeArguments().get(0)).getReferenceType());
    assertSame(copy, copy.getTypeParameters().get(0));
  }

  /**
   * A type with a wildcard bounded below.
   *
   * @param <A> a type parameter
   * @param <B> a type parameter bounded by {@code A}
   */
  static class SecondBoundedByFirst<A, B extends A> {}

  /** A field whose type has a wildcard bounded below, for a type parameter that bounds another. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SecondBoundedByFirst<? super Number, ? extends Comparable<?>> superNumberField;

  /** A field whose type has a wildcard bounded below. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  Comparable<? super Number> comparableSuperNumberField;

  /** A field whose type has a wildcard bounded below, and an unbounded wildcard bounded by it. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SecondBoundedByFirst<? super Number, ?> superNumberUnboundedField;

  /**
   * An array type can be a subtype of a capture variable through a supertype of the array, even
   * though the array type cannot instantiate the capture variable.
   */
  @Test
  public void testArraySupertypeIsWithinVariableBound() throws NoSuchFieldException {
    ReferenceType stringArray = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);
    TypeVariable captureOfSuperNumber =
        typeArgument(capturedFieldType("superNumberUnboundedField"), 0);
    assertFalse(captureOfSuperNumber.canBeInstantiatedBy(stringArray));
    // Object can instantiate the capture variable, and it is a supertype of String[].
    assertTrue(captureOfSuperNumber.canBeSupertypeOf(stringArray, Substitution.EMPTY));
    TypeVariable second = typeArgument(capturedFieldType("superNumberUnboundedField"), 1);
    assertTrue(second.canBeInstantiatedBy(stringArray));
  }

  /**
   * A subtype of the lower bound of a capture variable is within a bound that is the capture
   * variable, even though it cannot instantiate the capture variable.
   */
  @Test
  public void testSubtypeOfLowerBoundIsWithinVariableBound() throws NoSuchFieldException {
    ReferenceType integer = ClassOrInterfaceType.forClass(Integer.class);
    TypeVariable captureOfSuperNumber =
        typeArgument(capturedFieldType("comparableSuperNumberField"), 0);
    assertFalse(captureOfSuperNumber.canBeInstantiatedBy(integer));
    assertTrue(
        new EagerReferenceBound(captureOfSuperNumber).isUpperBound(integer, Substitution.EMPTY));
    // Integer <: Number <: the capture variable for the first argument.
    TypeVariable second = typeArgument(capturedFieldType("superNumberField"), 1);
    assertTrue(second.canBeInstantiatedBy(integer));
  }

  /**
   * Type parameters, one of which has a bound with a wildcard bounded below by a type variable
   * whose bound mentions another type variable.
   *
   * @param <X> a type parameter
   * @param <T> a type parameter bounded by a list of {@code X}
   * @param <U> a type parameter bounded by a map whose value is bounded below by {@code T}
   */
  static class LowerWildcardOfBoundedVariable<X, T extends List<X>, U extends Map<U, ? super T>> {}

  /** A substitution for {@code X} reaches the bound of {@code T} in the bound of {@code U}. */
  @Test
  public void testSubstitutionReachesLowerWildcardBound() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(LowerWildcardOfBoundedVariable.class).getTypeParameters();
    TypeVariable u = parameters.get(2);
    TypeVariable substituted =
        (TypeVariable) u.substitute(new Substitution(parameters.get(0), JavaTypes.STRING_TYPE));
    InstantiatedType bound =
        (InstantiatedType) ((ReferenceBound) substituted.getUpperTypeBound()).getBoundType();
    WildcardArgument wildcard = (WildcardArgument) bound.getTypeArguments().get(1);
    TypeVariable t = (TypeVariable) ((ReferenceBound) wildcard.getTypeBound()).getBoundType();
    assertEquals(
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE),
        ((ReferenceBound) t.getUpperTypeBound()).getBoundType());
  }

  /**
   * A class with a field whose type is a non-generic member class whose owner type mentions type
   * parameters.
   *
   * @param <X> the element type
   * @param <U> a type parameter bounded by {@code List<X>}
   * @param <V> a type parameter
   */
  static class MemberClassOfMapField<X, U extends List<X>, V> {
    /** A field of type {@code OuterWithPlainInner<Map<U, V>>.Inner}. */
    @SuppressWarnings("UnusedVariable") // the field is read reflectively
    OuterWithPlainInner<Map<U, V>>.Inner innerField;
  }

  @Test
  public void testCopiesInOwnerTypeOfMemberClassBoundAreCompared() throws NoSuchFieldException {
    TypeVariable x = typeParameter(MemberClassOfMapField.class, 0);
    TypeVariable u = typeParameter(MemberClassOfMapField.class, 1);
    TypeVariable v = typeParameter(MemberClassOfMapField.class, 2);
    // A copy of U whose bound is List<String>.
    TypeVariable u2 = (TypeVariable) u.substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    ClassOrInterfaceType inner =
        ClassOrInterfaceType.forType(
            MemberClassOfMapField.class.getDeclaredField("innerField").getGenericType());
    assertTrue(inner instanceof NonParameterizedType);
    // OuterWithPlainInner<Map<U, U>>.Inner and OuterWithPlainInner<Map<U, U2>>.Inner are equal,
    // but their second occurrences of U have different bounds.
    ClassOrInterfaceType sameCopies = inner.substitute(new Substitution(v, u));
    ClassOrInterfaceType differentCopies = inner.substitute(new Substitution(v, u2));
    assertEquals(sameCopies, differentCopies);
    TypeVariable withSameCopies =
        v.createCopyWithBounds(v.getLowerTypeBound(), ParameterBound.forType(sameCopies));
    TypeVariable withDifferentCopies =
        v.createCopyWithBounds(v.getLowerTypeBound(), ParameterBound.forType(differentCopies));
    TypeVariable withSameCopiesAgain =
        v.createCopyWithBounds(v.getLowerTypeBound(), ParameterBound.forType(sameCopies));
    assertTrue(withSameCopies.isIdenticalTo(withSameCopiesAgain));
    assertFalse(withSameCopies.isIdenticalTo(withDifferentCopies));
  }

  /**
   * Type parameters, one of which has a bound that mentions a non-generic member class of a generic
   * class.
   *
   * @param <K> a type parameter
   * @param <V> a type parameter whose bound mentions {@code K}
   * @param <T> a type parameter whose bound mentions {@code V} and {@code
   *     OuterWithPlainInner<String>.Inner}
   */
  static class BoundWithMemberClass<
      K, V extends Map<K, V>, T extends Map<V, OuterWithPlainInner<String>.Inner>> {}

  /**
   * A substitution for {@code K} converts a non-generic member class in the bound of {@code T}. The
   * member class keeps its owner type, {@code OuterWithPlainInner<String>}.
   */
  @Test
  public void testSubstitutionReachesBoundWithMemberClass() throws NoSuchFieldException {
    List<TypeVariable> parameters =
        GenericClassType.forClass(BoundWithMemberClass.class).getTypeParameters();
    TypeVariable t = parameters.get(2);
    TypeVariable substituted =
        (TypeVariable) t.substitute(new Substitution(parameters.get(0), JavaTypes.STRING_TYPE));
    InstantiatedType bound =
        (InstantiatedType) ((ReferenceBound) substituted.getUpperTypeBound()).getBoundType();
    ClassOrInterfaceType inner =
        (ClassOrInterfaceType)
            ((ReferenceArgument) bound.getTypeArguments().get(1)).getReferenceType();
    assertEquals(OuterWithPlainInner.Inner.class, inner.getRuntimeClass());
    // The member class keeps its parameterized enclosing type, OuterWithPlainInner<String>, as
    // written, not the declaration form OuterWithPlainInner<T>.
    assertEquals(plainInnerFieldType("stringInner"), inner);
    assertNotEquals(plainInnerFieldType("integerInner"), inner);
    // ClassOrInterfaceType.forClass(OuterWithPlainInner.Inner.class) has the generic class as its
    // owner, which is not equal.
    assertNotEquals(ClassOrInterfaceType.forClass(OuterWithPlainInner.Inner.class), inner);
    assertEquals(
        GenericClassType.forClass(OuterWithPlainInner.class).instantiate(JavaTypes.STRING_TYPE),
        inner.enclosingType);
    assertFalse(inner.isGeneric());
  }

  /**
   * Type parameters, one of which has a bound that mentions a non-generic member class whose owner
   * type mentions another type parameter.
   *
   * @param <K> a type parameter
   * @param <V> a type parameter whose bound mentions {@code K}
   * @param <T> a type parameter whose bound mentions {@code V} and {@code
   *     OuterWithPlainInner<K>.Inner}
   */
  static class BoundWithMemberClassOfVariable<
      K, V extends Map<K, V>, T extends Map<V, OuterWithPlainInner<K>.Inner>> {}

  /**
   * A substitution for {@code K} applies to the owner type of a non-generic member class in the
   * bound of {@code T}, giving {@code OuterWithPlainInner<String>.Inner}.
   */
  @Test
  public void testSubstitutionReachesOwnerOfMemberClass() throws NoSuchFieldException {
    List<TypeVariable> parameters =
        GenericClassType.forClass(BoundWithMemberClassOfVariable.class).getTypeParameters();
    TypeVariable t = parameters.get(2);
    TypeVariable substituted =
        (TypeVariable) t.substitute(new Substitution(parameters.get(0), JavaTypes.STRING_TYPE));
    InstantiatedType bound =
        (InstantiatedType) ((ReferenceBound) substituted.getUpperTypeBound()).getBoundType();
    assertEquals(
        plainInnerFieldType("stringInner"),
        ((ReferenceArgument) bound.getTypeArguments().get(1)).getReferenceType());
  }

  /**
   * A field whose type arguments are wildcards bounded below by {@code String}. (javac rejects
   * {@code SecondBoundedByFirst<?, ? super String>}.)
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SecondBoundedByFirst<? super String, ? super String> superStringSecondField;

  /**
   * The lower bound {@code String} of the capture variable for the second argument makes it a
   * supertype of {@code String} only if {@code String} is within its upper bound, the capture
   * variable for the first argument.
   */
  @Test
  public void testLowerBoundWitnessIsWithinUpperBound() throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("superStringSecondField");
    TypeVariable first = typeArgument(capturedType, 0);
    TypeVariable second = typeArgument(capturedType, 1);
    assertTrue(
        second.canBeSupertypeOf(
            JavaTypes.STRING_TYPE, new Substitution(first, JavaTypes.OBJECT_TYPE)));
    assertFalse(
        second.canBeSupertypeOf(
            JavaTypes.STRING_TYPE,
            new Substitution(first, ClassOrInterfaceType.forClass(Integer.class))));
  }

  /**
   * A class that is comparable to its own instantiations.
   *
   * @param <P> a type parameter
   */
  @SuppressWarnings("PMD.OverrideBothEqualsAndHashCodeOnComparable") // test input
  static class ComparableParent<P> implements Comparable<ComparableParent<P>> {
    @Override
    public int compareTo(ComparableParent<P> other) {
      return 0;
    }
  }

  /**
   * A generic class whose superclass is a specialized instantiation of a generic class.
   *
   * @param <X> a type parameter that does not occur in the superclass
   */
  static class SpecializingChild<X> extends ComparableParent<String> {}

  /**
   * A type parameter bounded by a self-bounded type parameter.
   *
   * @param <T> a self-bounded type parameter
   * @param <V> a type parameter bounded by {@code T}
   */
  static class ComparableChain<T extends Comparable<T>, V extends T> {}

  /**
   * {@code SpecializingChild<X>} can instantiate {@code V}, because its supertype {@code
   * ComparableParent<String>} can instantiate {@code T}. The supertypes of the generic class are
   * computed as declared, not from its raw class, which would give {@code ComparableParent<P>}.
   */
  @Test
  public void testSpecializedSupertypeOfGenericClassCanInstantiateBound() {
    TypeVariable v = typeParameter(ComparableChain.class, 1);
    assertTrue(v.canBeInstantiatedBy(GenericClassType.forClass(SpecializingChild.class)));
  }

  /**
   * The generic class {@code SpecializingChild<X>} is not a subtype of the generic class {@code
   * ComparableParent<P>}, because its supertype {@code ComparableParent<String>} has a type
   * argument other than {@code P}, which stands for itself. Each generic class is a subtype of
   * itself and of its declared supertypes.
   */
  @Test
  public void testGenericClassSubtypeOfGenericClass() {
    GenericClassType child = GenericClassType.forClass(SpecializingChild.class);
    GenericClassType parent = GenericClassType.forClass(ComparableParent.class);
    Substitution empty = Substitution.EMPTY;
    assertFalse(Subtyping.isSubtypeOrEqual(child, parent, empty));
    assertTrue(Subtyping.isSubtypeOrEqual(child, child, empty));
    assertTrue(Subtyping.isSubtypeOrEqual(parent, parent, empty));
    InstantiatedType parentOfString = parent.instantiate(JavaTypes.STRING_TYPE);
    assertTrue(Subtyping.isSubtypeOrEqual(child, parentOfString, empty));
    // ComparableParent<P> implements Comparable<ComparableParent<P>>, with the same formal P.
    InstantiatedType comparableOfParent =
        GenericClassType.forClass(Comparable.class).instantiate(parent.toInstantiatedType());
    assertTrue(Subtyping.isSubtypeOrEqual(parent, comparableOfParent, empty));
  }

  /**
   * Type parameters, one of which is bounded by a non-generic member class whose owner type
   * mentions the other.
   *
   * @param <K> a type parameter
   * @param <T> a type parameter bounded by {@code OuterWithPlainInner<K>.Inner}
   */
  static class MemberClassOfVariableBound<K, T extends OuterWithPlainInner<K>.Inner> {}

  /**
   * The bound {@code OuterWithPlainInner<K>.Inner} depends on {@code K}, and it is checked with the
   * type for {@code K}.
   */
  @Test
  public void testMemberClassBoundWithVariableInOwner() throws NoSuchFieldException {
    TypeVariable k = typeParameter(MemberClassOfVariableBound.class, 0);
    TypeVariable t = typeParameter(MemberClassOfVariableBound.class, 1);
    assertTrue(t.getUpperTypeBound().getTypeParameters().contains(k));
    ReferenceType stringInner = plainInnerFieldType("stringInner");
    ReferenceType integerInner = plainInnerFieldType("integerInner");
    Substitution kIsString = new Substitution(k, JavaTypes.STRING_TYPE);
    assertTrue(t.canBeInstantiatedBy(stringInner, kIsString));
    assertFalse(t.canBeInstantiatedBy(integerInner, kIsString));
    Substitution kIsInteger = new Substitution(k, ClassOrInterfaceType.forClass(Integer.class));
    assertFalse(t.canBeInstantiatedBy(stringInner, kIsInteger));
    assertTrue(t.canBeInstantiatedBy(integerInner, kIsInteger));
  }

  /**
   * A type variable that a substitution puts in place of {@code K} in the bound {@code
   * OuterWithPlainInner<K>.Inner} is fixed, so {@code OuterWithPlainInner<String>.Inner} is not
   * within the bound unless that type variable is {@code String}. Without a type for {@code K},
   * {@code K} stands for an unknown type, which {@code String} can be.
   */
  @Test
  public void testMemberClassBoundWithReplacementVariableInOwner() throws NoSuchFieldException {
    TypeVariable k = typeParameter(MemberClassOfVariableBound.class, 0);
    TypeVariable t = typeParameter(MemberClassOfVariableBound.class, 1);
    // An unbounded type parameter of another declaration.
    TypeVariable other = typeParameter(MemberClassOfMapField.class, 2);
    ReferenceType stringInner = plainInnerFieldType("stringInner");
    ParameterBound bound = t.getUpperTypeBound();
    assertFalse(bound.isUpperBound(stringInner, new Substitution(k, other)));
    assertTrue(bound.isUpperBound(stringInner, new Substitution(k, JavaTypes.STRING_TYPE)));
    assertTrue(bound.isUpperBound(stringInner, Substitution.EMPTY));
  }

  /**
   * A generic class with two type parameters and a non-generic member class.
   *
   * @param <X> a type parameter
   * @param <Y> a type parameter
   */
  static class TwoArgOuter<X, Y> {
    /** A non-generic member class. */
    class Inner {}
  }

  /**
   * A generic class with three type parameters and a non-generic member class.
   *
   * @param <X> a type parameter
   * @param <Y> a type parameter
   * @param <Z> a type parameter
   */
  static class ThreeArgOuter<X, Y, Z> {
    /** A non-generic member class. */
    class Inner {}
  }

  /**
   * Type parameters, the last of which is bounded by a member class whose owner type mentions the
   * others, one of which is bounded by another.
   *
   * @param <A> a type parameter
   * @param <L> a type parameter
   * @param <K> a type parameter bounded by {@code L}
   * @param <V> a type parameter bounded by {@code ThreeArgOuter<A, L, K>.Inner}
   */
  static class JointOwnerBound<A, L, K extends L, V extends ThreeArgOuter<A, L, K>.Inner> {}

  /**
   * Type parameters, the last of which is bounded by a member class whose owner type mentions the
   * others.
   *
   * @param <A> a type parameter
   * @param <K> a type parameter
   * @param <V> a type parameter bounded by {@code TwoArgOuter<A, K>.Inner}
   */
  static class PartialOwnerBound<A, K, V extends TwoArgOuter<A, K>.Inner> {}

  /**
   * Fields whose types are member classes whose owner types mention the type parameter {@code T}.
   *
   * @param <T> a type parameter
   */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  abstract static class FixedOwnerVariableFields<T> {
    /** A member class whose owner type gives {@code K} a type that is not within {@code L}. */
    ThreeArgOuter<T, String, Integer>.Inner stringIntegerInner;

    /** A member class whose owner type gives {@code K} a type that is within {@code L}. */
    ThreeArgOuter<T, String, String>.Inner stringStringInner;

    /** A member class whose owner type gives {@code A} a type other than {@code T}. */
    ThreeArgOuter<String, String, String>.Inner allStringInner;

    /** A member class whose owner type gives {@code A} the type variable {@code T}. */
    TwoArgOuter<T, String>.Inner tStringInner;

    /** A member class whose owner type gives {@code A} a type other than {@code T}. */
    TwoArgOuter<String, String>.Inner stringStringTwoInner;
  }

  /**
   * Returns the type of the given field of {@link FixedOwnerVariableFields}.
   *
   * @param fieldName a field name of {@link FixedOwnerVariableFields}
   * @return the type of the field
   */
  private static ReferenceType fixedOwnerFieldType(String fieldName) {
    try {
      return ReferenceType.forType(
          FixedOwnerVariableFields.class.getDeclaredField(fieldName).getGenericType());
    } catch (NoSuchFieldException e) {
      throw new AssertionError(e);
    }
  }

  /**
   * Returns the bound, as an {@link EagerReferenceBound}, of the last type parameter of the given
   * class.
   *
   * @param c a generic class whose last type parameter has a single bound
   * @return the bound of the last type parameter of {@code c}
   */
  private static EagerReferenceBound lastParameterBound(Class<?> c) {
    java.lang.reflect.TypeVariable<?>[] parameters = c.getTypeParameters();
    return new EagerReferenceBound(
        ReferenceType.forType(parameters[parameters.length - 1].getBounds()[0]));
  }

  /**
   * A replacement variable in the owner type of a member-class bound stays fixed, while the other
   * type variables there are still chosen and checked jointly: with {@code A} mapped to {@code T}
   * and {@code L} and {@code K} unknown, {@code ThreeArgOuter<T, String, Integer>.Inner} chooses
   * {@code String} for {@code L}, so {@code Integer} cannot be {@code K}, which is bounded by
   * {@code L}.
   */
  @Test
  public void testMemberClassBoundJointBindingsWithReplacementVariable() {
    TypeVariable a = typeParameter(JointOwnerBound.class, 0);
    TypeVariable l = typeParameter(JointOwnerBound.class, 1);
    TypeVariable k = typeParameter(JointOwnerBound.class, 2);
    TypeVariable t = typeParameter(FixedOwnerVariableFields.class, 0);
    Substitution subst = new Substitution(Arrays.asList(a, l, k), t, l, k);
    EagerReferenceBound bound = lastParameterBound(JointOwnerBound.class);
    assertFalse(bound.isUpperBound(fixedOwnerFieldType("stringIntegerInner"), subst));
    assertTrue(bound.isUpperBound(fixedOwnerFieldType("stringStringInner"), subst));
    assertFalse(bound.isUpperBound(fixedOwnerFieldType("allStringInner"), subst));
  }

  /**
   * A replacement variable in the owner type of a member-class bound does not keep an unmapped type
   * variable there from being chosen: with {@code A} mapped to {@code T} and {@code K} unmapped,
   * {@code TwoArgOuter<T, String>.Inner} is within {@code TwoArgOuter<A, K>.Inner}, choosing {@code
   * String} for {@code K}. {@code TwoArgOuter<String, String>.Inner} is not, because {@code T} is
   * fixed.
   */
  @Test
  public void testMemberClassBoundUnmappedVariableWithReplacementVariable() {
    TypeVariable a = typeParameter(PartialOwnerBound.class, 0);
    TypeVariable t = typeParameter(FixedOwnerVariableFields.class, 0);
    Substitution subst = new Substitution(a, t);
    EagerReferenceBound bound = lastParameterBound(PartialOwnerBound.class);
    assertTrue(bound.isUpperBound(fixedOwnerFieldType("tStringInner"), subst));
    assertFalse(bound.isUpperBound(fixedOwnerFieldType("stringStringTwoInner"), subst));
  }

  /** A field whose type has a wildcard bounded below by an array type. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SecondBoundedByFirst<? super String[], ?> superStringArrayField;

  /**
   * An array type is within a bound that is a capture variable if a supertype of the array type,
   * such as {@code Object}, can instantiate the capture variable.
   */
  @Test
  public void testArraySupertypeCanInstantiateVariableBound() throws NoSuchFieldException {
    ReferenceType integerArray = ArrayType.forClass(Integer[].class);
    ReferenceType stringArray = ArrayType.forClass(String[].class);
    InstantiatedType capturedType = capturedFieldType("superStringArrayField");
    TypeVariable first = typeArgument(capturedType, 0);
    TypeVariable second = typeArgument(capturedType, 1);
    assertFalse(first.canBeInstantiatedBy(integerArray));
    // Integer[] <: Object, which can instantiate the capture variable for the first argument.
    assertTrue(first.canBeSupertypeOf(integerArray, Substitution.EMPTY));
    // The upper bound of the second capture variable is the first one.
    assertTrue(second.canBeInstantiatedBy(integerArray));
    // String[] is a subtype of the lower bound of the capture variable for the first argument.
    assertTrue(first.canBeSupertypeOf(stringArray, Substitution.EMPTY));
    assertTrue(second.canBeInstantiatedBy(stringArray));
  }

  /** A field whose type has a wildcard bounded below by an array type and above by another. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SecondBoundedByFirst<Number[], ? super Integer[]> numberArraySuperIntegerArrayField;

  /**
   * An array type whose component type is a type variable is within a bound that is a capture
   * variable if an array of the type variable's bound, such as {@code Number[]}, can instantiate
   * the capture variable. {@code Object[]} cannot, so this requires examining the component type's
   * bound.
   */
  @Test
  public void testVariableComponentArraySupertypeCanInstantiateCaptureVariable()
      throws NoSuchFieldException {
    // U extends Number
    ReferenceType uArray = ArrayType.ofComponentType(typeParameter(NumberBound.class, 0));
    InstantiatedType capturedType = capturedFieldType("numberArraySuperIntegerArrayField");
    TypeVariable capture = typeArgument(capturedType, 1);
    assertFalse(capture.canBeInstantiatedBy(uArray));
    assertFalse(capture.canBeInstantiatedBy(ArrayType.forClass(Object[].class)));
    assertTrue(capture.canBeInstantiatedBy(ArrayType.forClass(Number[].class)));
    // U[] <: Number[], which is within both bounds of the capture variable.
    assertTrue(capture.canBeSupertypeOf(uArray, Substitution.EMPTY));
  }

  /**
   * A class with a field whose type has a wildcard bounded below by a type parameter whose bound
   * mentions another type parameter.
   *
   * @param <X> a type parameter
   * @param <Y> a type parameter bounded by {@code List<X>}
   */
  static class SuperOfListBounded<X, Y extends List<X>> {
    /** A field whose type has a wildcard bounded below by {@code Y}. */
    @SuppressWarnings("UnusedVariable") // the field is read reflectively
    List<? super Y> superY;
  }

  /**
   * A type can instantiate a capture variable whose lower bound is a type variable if every
   * instantiation of that type variable is a subtype of the type, even if the type cannot itself
   * instantiate that type variable.
   */
  @Test
  public void testSupertypeOfVariableLowerBoundInstantiatesCaptureVariable()
      throws NoSuchFieldException {
    InstantiatedType capturedType =
        ((InstantiatedType)
                Type.forType(SuperOfListBounded.class.getDeclaredField("superY").getGenericType()))
            .applyCaptureConversion();
    TypeVariable capture = typeArgument(capturedType, 0);
    // Every Y, which is a subtype of List<X>, is a subtype of Object.
    assertTrue(capture.canBeInstantiatedBy(JavaTypes.OBJECT_TYPE));
    // No Y is a subtype of String.
    assertFalse(capture.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  /**
   * An interface type is within a bound that is a capture variable if {@code Object}, which is a
   * supertype of every interface, can instantiate the capture variable.
   */
  @Test
  public void testObjectSupertypeOfInterfaceCanInstantiateCaptureVariable()
      throws NoSuchFieldException {
    ReferenceType runnable = ClassOrInterfaceType.forClass(Runnable.class);
    InstantiatedType capturedType = capturedFieldType("comparableSuperNumberField");
    TypeVariable capture = typeArgument(capturedType, 0);
    assertFalse(capture.canBeInstantiatedBy(runnable));
    // Runnable <: Object, which can instantiate the capture variable.
    assertTrue(capture.canBeSupertypeOf(runnable, Substitution.EMPTY));
  }

  /**
   * A type parameter bounded by a sibling with a self-referential bound.
   *
   * @param <K> a type parameter with a self-referential bound
   * @param <V> a type parameter bounded by {@code K}
   */
  static class BoundedBySelfComparable<K extends Comparable<K>, V extends K> {}

  /** A class that is comparable to itself. */
  abstract static class ComparableBase implements Comparable<ComparableBase> {}

  /**
   * A subclass of {@link ComparableBase}. It is comparable to {@link ComparableBase}, not to
   * itself.
   */
  abstract static class ComparableSub extends ComparableBase {}

  /**
   * A bound that is a type variable admits a type if a strict supertype of the type can instantiate
   * the type variable.
   */
  @Test
  public void testVariableBoundIsSupertype() {
    TypeVariable k = typeParameter(BoundedBySelfComparable.class, 0);
    TypeVariable v = typeParameter(BoundedBySelfComparable.class, 1);
    ReferenceType sub = ClassOrInterfaceType.forClass(ComparableSub.class);
    // K cannot be ComparableSub, but it can be ComparableBase, a supertype of ComparableSub.
    assertFalse(k.canBeInstantiatedBy(sub));
    assertTrue(v.canBeInstantiatedBy(sub));
    assertTrue(new EagerReferenceBound(k).isUpperBound(sub, Substitution.EMPTY));
    assertTrue(new LazyReferenceBound(k).isUpperBound(sub, Substitution.EMPTY));
    // No supertype of ComparableToOther is comparable to itself.
    ReferenceType other = ClassOrInterfaceType.forClass(ComparableToOther.class);
    assertFalse(v.canBeInstantiatedBy(other));
    assertFalse(new EagerReferenceBound(k).isUpperBound(other, Substitution.EMPTY));
    assertFalse(new LazyReferenceBound(k).isUpperBound(other, Substitution.EMPTY));
  }

  /**
   * A generic class that is comparable to itself.
   *
   * @param <X> a type parameter
   */
  abstract static class GenericComparableBase<X> implements Comparable<GenericComparableBase<X>> {}

  /**
   * A subclass of {@link GenericComparableBase}, which is not comparable to itself.
   *
   * @param <X> a type parameter
   */
  abstract static class GenericComparableSub<X> extends GenericComparableBase<X> {}

  /**
   * A strict supertype that mentions the type variables of a generic type can instantiate a type
   * variable that is a bound.
   */
  @Test
  public void testVariableBoundIsGenericSupertype() {
    TypeVariable k = typeParameter(BoundedBySelfComparable.class, 0);
    TypeVariable v = typeParameter(BoundedBySelfComparable.class, 1);
    TypeVariable x = typeParameter(Unbounded.class, 0);
    // K can be GenericComparableBase<X>, a supertype of GenericComparableSub<X>.
    InstantiatedType subOfX = GenericClassType.forClass(GenericComparableSub.class).instantiate(x);
    assertFalse(k.canBeInstantiatedBy(subOfX));
    assertTrue(v.canBeInstantiatedBy(subOfX));
    assertTrue(new EagerReferenceBound(k).isUpperBound(subOfX, Substitution.EMPTY));
    assertTrue(new LazyReferenceBound(k).isUpperBound(subOfX, Substitution.EMPTY));
  }

  /**
   * A class whose second type parameter's bound is a list with a wildcard bounded below by the
   * first type parameter, whose bound is an intersection.
   *
   * @param <B> a type parameter bounded by {@code Number & Runnable}
   * @param <T> a type parameter bounded by {@code List<? super B>}
   */
  static class ListSuperIntersectionBound<B extends Number & Runnable, T extends List<? super B>> {}

  @Test
  public void testSuperWildcardOfIntersectionBoundedVariable() {
    TypeVariable t = typeParameter(ListSuperIntersectionBound.class, 1);
    GenericClassType list = GenericClassType.forClass(List.class);
    // B can be RunnableNumber, which is a subtype of Runnable, though Runnable itself is not within
    // the bound Number & Runnable.
    assertTrue(
        t.canBeInstantiatedBy(list.instantiate(ClassOrInterfaceType.forClass(Runnable.class))));
    assertTrue(
        t.canBeInstantiatedBy(list.instantiate(NonParameterizedType.forClass(Number.class))));
    // No subtype of Number is a subtype of String.
    assertFalse(t.canBeInstantiatedBy(list.instantiate(JavaTypes.STRING_TYPE)));

    // The same comparisons, made directly with B as an unknown.
    TypeVariable b = typeParameter(ListSuperIntersectionBound.class, 0);
    // The bound of T is eager, because it does not mention T.
    ReferenceType listSuperBType = ((ReferenceBound) t.getUpperTypeBound()).getBoundType();
    Substitution unknownB =
        new Substitution(t, list.instantiate(ClassOrInterfaceType.forClass(Runnable.class)))
            .extendWithIdentity(Collections.singletonList(b));
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            list.instantiate(ClassOrInterfaceType.forClass(Runnable.class)),
            listSuperBType,
            unknownB));
    assertFalse(
        Subtyping.isSubtypeOrEqual(
            list.instantiate(JavaTypes.STRING_TYPE), listSuperBType, unknownB));
  }

  /**
   * A generic class whose generic member class extends a class instantiated by the type parameters
   * of both.
   *
   * @param <T> the type parameter of the enclosing class
   */
  static class OuterOfMap<T> {
    /**
     * A member class whose superclass mentions the type parameter of the enclosing class.
     *
     * @param <U> the type parameter of the member class
     */
    @SuppressWarnings({"serial", "ClassCanBeStatic"}) // never serialized; must be a member class
    class InnerMap<U> extends HashMap<T, U> {}
  }

  @Test
  public void testSuperclassOfMemberClassUsesEnclosingTypeArguments() {
    // ClassOrInterfaceType.forClass sets the enclosing type, whose type parameter T instantiate()
    // expects an argument for.
    GenericClassType innerMap =
        (GenericClassType) ClassOrInterfaceType.forClass(OuterOfMap.InnerMap.class);
    InstantiatedType stringIntegerInner =
        innerMap.instantiate(JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive());
    InstantiatedType expected =
        GenericClassType.forClass(HashMap.class)
            .instantiate(JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive());
    assertEquals(expected, stringIntegerInner.getSuperclass());
    assertTrue(
        stringIntegerInner.isSubtypeOfOrEqualTo(
            GenericClassType.forClass(Map.class)
                .instantiate(JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive())));
  }

  /** A class with nested classes, one of which extends the raw type of the other. */
  static class RawHolder {
    /**
     * A generic nested class.
     *
     * @param <X> the type parameter
     */
    static class Box<X> {}

    /** A nested class that extends the raw type of {@link Box}. */
    @SuppressWarnings("rawtypes") // tests a raw supertype
    static class RawChild extends Box {}
  }

  @Test
  public void testRawNestedSubclassDoesNotInstantiateGenericNestedClass() {
    ClassOrInterfaceType rawChild = ClassOrInterfaceType.forClass(RawHolder.RawChild.class);
    GenericClassType box = GenericClassType.forClass(RawHolder.Box.class);
    assertNull(rawChild.getMatchingSupertype(box));
  }

  /** A non-generic class with member classes, one of which extends the other. */
  static class NonGenericOwner {
    /**
     * A generic member class.
     *
     * @param <X> the type parameter
     */
    class Base<X> {}

    /** A member class that extends an instantiation of {@link Base}. */
    class Child extends Base<String> {}
  }

  /**
   * A method whose parameter is an instantiation of a member class of a non-generic class.
   *
   * @param <T> the type argument of the parameter type
   * @param value a value
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <T> void useBase(NonGenericOwner.Base<T> value) {}

  /**
   * A subclass of a member class of a non-generic class binds the type arguments of a goal type
   * that is an instantiation of that member class, through its supertype.
   */
  @Test
  public void testMemberSubclassBindsGoalTypeArguments() throws NoSuchMethodException {
    Method useBase =
        TypeVariableTest.class.getDeclaredMethod("useBase", NonGenericOwner.Base.class);
    ClassOrInterfaceType goal = ClassOrInterfaceType.forType(useBase.getGenericParameterTypes()[0]);
    assertTrue(goal instanceof InstantiatedType);
    TypeVariable t = TypeVariable.forType(useBase.getTypeParameters()[0]);
    ClassOrInterfaceType child = ClassOrInterfaceType.forClass(NonGenericOwner.Child.class);
    Substitution substitution = child.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(t));
    // A raw type of the member class binds nothing.
    NonParameterizedType rawBase = new NonParameterizedType(NonGenericOwner.Base.class);
    rawBase.enclosingType = ClassOrInterfaceType.forClass(NonGenericOwner.class);
    assertNull(rawBase.getInstantiatingSubstitution(goal));
  }

  /**
   * A generic class with generic member classes, one of which extends the other.
   *
   * @param <T> the type parameter
   */
  static class WildcardOuter<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class Base<U> {}

    /**
     * A generic member class that extends {@link Base}, whose type argument is the type parameter
     * of the enclosing class.
     *
     * @param <V> the type parameter
     */
    @SuppressWarnings("UnusedTypeParameter") // only the type argument of the superclass matters
    class Derived<V> extends Base<T> {}
  }

  /** A field of type {@code WildcardOuter<?>.Derived<Integer>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  WildcardOuter<?>.Derived<Integer> wildcardOuterDerivedField;

  /**
   * Matching a member class whose enclosing type has a wildcard against the generic form of its
   * superclass uses one capture of the wildcard for both the enclosing type and the type arguments.
   */
  @Test
  public void testWildcardEnclosingTypeMatchesSupertypeOnce() throws NoSuchFieldException {
    ClassOrInterfaceType derived = ownFieldType("wildcardOuterDerivedField");
    GenericClassType base =
        (GenericClassType) ClassOrInterfaceType.forClass(WildcardOuter.Base.class);
    Substitution substitution = derived.getInstantiatingSubstitution(base);
    assertNotNull(substitution);
    TypeVariable t = TypeVariable.forType(WildcardOuter.class.getTypeParameters()[0]);
    TypeVariable u = TypeVariable.forType(WildcardOuter.Base.class.getTypeParameters()[0]);
    // The superclass of the capture of WildcardOuter<?>.Derived<Integer> is
    // WildcardOuter<CAP>.Base<CAP>.  Both bindings must use the same capture variable; separate
    // capture conversions would bind T and U to different ones.
    ReferenceType tBinding = substitution.get(t);
    assertTrue(String.valueOf(tBinding), tBinding instanceof CaptureTypeVariable);
    assertSame(tBinding, substitution.get(u));
  }

  /**
   * A class whose type argument for its superclass is a parameterized type.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("serial") // not serialized
  static class Nested<T> extends ArrayList<List<T>> {}

  /**
   * A class whose type parameter's bound has a wildcard within a type argument.
   *
   * @param <K> the type parameter
   */
  static class ListOfWildcardListBound<K extends List<List<?>>> {}

  /** A field of type {@code Nested<?>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  Nested<?> nestedOfWildcardField;

  /**
   * The supertypes that {@link TypeVariable#canBeSupertypeOf} considers are those of the capture
   * conversion: {@code List<List<?>>} is not a supertype of {@code Nested<?>}, whose capture has
   * the supertype {@code List<List<CAP>>}.
   */
  @Test
  public void testCanBeSupertypeOfCapturesWildcards() throws NoSuchFieldException {
    TypeVariable k = typeParameter(ListOfWildcardListBound.class, 0);
    ReferenceType nestedOfWildcard = ownFieldType("nestedOfWildcardField");
    assertFalse(k.canBeSupertypeOf(nestedOfWildcard, Substitution.EMPTY));
  }

  /** A field of type {@code List<? extends List<String>[]>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? extends List<String>[]> extendsStringListArrayListField;

  /** A field of type {@code List<? super List<String>[]>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? super List<String>[]> superStringListArrayListField;

  /**
   * Returns the first type argument of the type of the given field of this class.
   *
   * @param fieldName a field name of this class, for a field whose type is parameterized
   * @return the first type argument of the type of the field
   * @throws NoSuchFieldException if this class has no field named {@code fieldName}
   */
  private static TypeArgument firstTypeArgument(String fieldName) throws NoSuchFieldException {
    return ((InstantiatedType) ownFieldType(fieldName)).getTypeArguments().get(0);
  }

  @Test
  public void testWildcardWithVariableFreeGenericArrayBound() throws NoSuchFieldException {
    ArrayType stringListArray =
        ArrayType.ofComponentType(
            GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE));
    TypeArgument argument = TypeArgument.forType(stringListArray);
    assertTrue(firstTypeArgument("extendsStringListArrayListField").contains(argument));
    assertTrue(firstTypeArgument("superStringListArrayListField").contains(argument));
    TypeArgument stringArray =
        TypeArgument.forType(ArrayType.ofComponentType(JavaTypes.STRING_TYPE));
    assertFalse(firstTypeArgument("extendsStringListArrayListField").contains(stringArray));
    assertFalse(firstTypeArgument("superStringListArrayListField").contains(stringArray));
  }

  /** A field of type {@code List<? extends Outer<String>.Inner<String>[]>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? extends Outer<String>.Inner<String>[]> extendsStringOuterInnerArrayListField;

  /** A field of type {@code List<? extends Outer<Object>.Inner<String>[]>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? extends Outer<Object>.Inner<String>[]> extendsObjectOuterInnerArrayListField;

  /** A field of type {@code Outer<String>.Inner<String>[]}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  Outer<String>.Inner<String>[] stringOuterInnerArrayField;

  /** A field of type {@code Outer<Object>.Inner<String>[]}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  Outer<Object>.Inner<String>[] objectOuterInnerArrayField;

  /** A generic array bound retains the owner type of its component type. */
  @Test
  public void testWildcardWithMemberClassGenericArrayBound() throws NoSuchFieldException {
    TypeArgument stringOuter =
        TypeArgument.forType(
            TypeVariableTest.class.getDeclaredField("stringOuterInnerArrayField").getGenericType());
    TypeArgument objectOuter =
        TypeArgument.forType(
            TypeVariableTest.class.getDeclaredField("objectOuterInnerArrayField").getGenericType());
    TypeArgument extendsStringOuter = firstTypeArgument("extendsStringOuterInnerArrayListField");
    TypeArgument extendsObjectOuter = firstTypeArgument("extendsObjectOuterInnerArrayListField");
    assertTrue(extendsStringOuter.contains(stringOuter));
    assertFalse(extendsStringOuter.contains(objectOuter));
    assertTrue(extendsObjectOuter.contains(objectOuter));
    assertFalse(extendsObjectOuter.contains(stringOuter));
  }

  /** A field of type {@code List<? extends Collection<?>>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? extends Collection<?>> collectionListField;

  /** A field of type {@code List<? extends Collection<? extends CharSequence>>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  List<? extends Collection<? extends CharSequence>> charSequenceCollectionListField;

  @Test
  public void testSubtypeOfWildcardWithInheritedSupertype() throws NoSuchFieldException {
    GenericClassType list = GenericClassType.forClass(List.class);
    InstantiatedType listOfListOfString = list.instantiate(list.instantiate(JavaTypes.STRING_TYPE));
    InstantiatedType listOfListOfInteger =
        list.instantiate(list.instantiate(ClassOrInterfaceType.forClass(Integer.class)));
    assertTrue(listOfListOfString.isSubtypeOfOrEqualTo(ownFieldType("collectionListField")));
    assertTrue(
        listOfListOfString.isSubtypeOfOrEqualTo(ownFieldType("charSequenceCollectionListField")));
    assertTrue(listOfListOfInteger.isSubtypeOfOrEqualTo(ownFieldType("collectionListField")));
    assertFalse(
        listOfListOfInteger.isSubtypeOfOrEqualTo(ownFieldType("charSequenceCollectionListField")));
    // The inherited supertype Collection<String> of List<String> is compared with Collection<?> by
    // containment, not equality.
    ReferenceType collectionOfWildcard =
        ((ReferenceBound)
                ((WildcardArgument) firstTypeArgument("collectionListField")).getTypeBound())
            .getBoundType();
    assertTrue(list.instantiate(JavaTypes.STRING_TYPE).isSubtypeOfOrEqualTo(collectionOfWildcard));
  }

  /**
   * A class whose type parameter's bound is an instantiation of the class, with no type variable.
   *
   * @param <T> the type parameter
   */
  static class SelfInstantiationBound<T extends SelfInstantiationBound<?>> {}

  @Test
  public void testBoundThatInstantiatesDeclaringClass() {
    // Converting the bound needs the generic class, which needs T, whose bound is being converted.
    TypeVariable t = typeParameter(SelfInstantiationBound.class, 0);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof EagerReferenceBound);
    ReferenceType boundType = ((EagerReferenceBound) bound).getBoundType();
    assertTrue(boundType.runtimeClassIs(SelfInstantiationBound.class));
    assertSame(t, TypeVariable.forType(SelfInstantiationBound.class.getTypeParameters()[0]));
  }

  @Test
  public void testIdenticalComparesEachOccurrence() {
    TypeVariable t = typeParameter(NumberBound.class, 0);
    TypeVariable tCopy =
        t.createCopyWithBounds(
            t.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.OBJECT_TYPE));
    GenericClassType mapType = GenericClassType.forClass(Map.class);
    InstantiatedType mapOfT = mapType.instantiate(t, t);
    InstantiatedType mapOfTAndCopy = mapType.instantiate(t, tCopy);
    assertEquals(mapOfT, mapOfTAndCopy);
    assertTrue(TypeVariable.areIdentical(mapOfT, mapType.instantiate(t, t)));
    // The second occurrence of T has another bound.
    assertFalse(TypeVariable.areIdentical(mapOfT, mapOfTAndCopy));
  }

  @Test
  public void testLazyBoundHasLowerBoundOfSubtypeWithSameVariables() {
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    InstantiatedType listOfT = GenericClassType.forClass(List.class).instantiate(t);
    InstantiatedType collectionOfT = GenericClassType.forClass(Collection.class).instantiate(t);
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    Substitution substitution = Substitution.EMPTY;
    LazyReferenceBound collectionBound = new LazyReferenceBound(collectionOfT);
    assertTrue(new LazyReferenceBound(listOfT).isLowerBound(collectionBound, substitution));
    assertTrue(collectionBound.isLowerBound(collectionBound, substitution));
    // List<String> is not a subtype of every instantiation of List<T>.
    assertFalse(
        new EagerReferenceBound(listOfString)
            .isLowerBound(new LazyReferenceBound(listOfT), substitution));
  }

  /** Fields whose types are member classes, nested two deep, of parameterized types. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class DeepMemberFields {
    /** A member class of a member class of {@code OuterWithMiddle<String>}. */
    OuterWithMiddle<String>.Middle.Inner stringInner;

    /** A member class of a member class of {@code OuterWithMiddle<Integer>}. */
    OuterWithMiddle<Integer>.Middle.Inner integerInner;
  }

  /**
   * A generic class with a member class, which declares no type parameters, that has a member
   * class.
   *
   * @param <T> the type parameter
   */
  static class OuterWithMiddle<T> {
    /** A member class that declares no type parameters. */
    class Middle {
      /** A member class that declares no type parameters. */
      class Inner {}
    }
  }

  @Test
  public void testMemberClassPreservesTypeArgumentsOfOuterOwner() throws NoSuchFieldException {
    ReferenceType stringInner =
        (ReferenceType)
            Type.forType(DeepMemberFields.class.getDeclaredField("stringInner").getGenericType());
    ReferenceType integerInner =
        (ReferenceType)
            Type.forType(DeepMemberFields.class.getDeclaredField("integerInner").getGenericType());
    // Middle has no type arguments of its own, but its owner OuterWithMiddle<String> does.
    assertTrue(stringInner.isParameterized());
    assertFalse(stringInner.isGeneric());
    assertFalse(Subtyping.isSubtypeOrEqual(stringInner, integerInner, Substitution.EMPTY));
  }

  @Test
  public void testParameterizedTypeIsNotSubtypeOfPlainMemberClass() throws NoSuchFieldException {
    ReferenceType stringInner = plainInnerFieldType("stringInner");
    ReferenceType stringList = plainInnerFieldType("stringList");
    Substitution substitution = Substitution.EMPTY;
    assertFalse(stringList.isSubtypeOfOrEqualTo(stringInner));
    assertFalse(new EagerReferenceBound(stringInner).isUpperBound(stringList, substitution));
    assertFalse(new EagerReferenceBound(stringList).isLowerBound(stringInner, substitution));
  }

  @Test
  public void testUnknownInPlainMemberClassInLowerBoundedWildcard() throws NoSuchFieldException {
    ReferenceType stringInnerList = plainInnerListFieldType("stringInnerList");
    InstantiatedType variableInnerList =
        (InstantiatedType) plainInnerListFieldType("variableInnerList");
    ReferenceType variableInner =
        ((ReferenceArgument) variableInnerList.getTypeArguments().get(0)).getReferenceType();
    // List<? super OuterWithPlainInner<U>.Inner>
    InstantiatedType superVariableInnerList =
        new InstantiatedType(
            GenericClassType.forClass(List.class),
            Collections.singletonList(
                new WildcardArgument(
                    new WildcardType(new EagerReferenceBound(variableInner), false))));
    TypeVariable s = typeParameter(PlainInnerListFields.class, 0);
    TypeVariable u = typeParameter(PlainInnerListFields.class, 1);
    Substitution unknownU =
        new Substitution(s, JavaTypes.STRING_TYPE).extendWithIdentity(Collections.singletonList(u));
    // U can be String.
    assertTrue(Subtyping.isSubtypeOrEqual(stringInnerList, superVariableInnerList, unknownU));
    // U stands for itself, which is not String.
    assertFalse(
        Subtyping.isSubtypeOrEqual(stringInnerList, superVariableInnerList, Substitution.EMPTY));
  }

  /**
   * A class with a type parameter that has an intersection bound, and a sibling type parameter.
   *
   * @param <S> a type parameter
   * @param <B> a type parameter whose bound is an intersection
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class IntersectionBoundWithSibling<S, B extends Number & Runnable> {
    /** A list whose type argument is a wildcard bounded below by {@code B}. */
    List<? super B> superB;
  }

  @Test
  public void testLowerBoundedWildcardOfUnknownWithIntersectionBound() throws NoSuchFieldException {
    TypeVariable s = typeParameter(IntersectionBoundWithSibling.class, 0);
    TypeVariable b = typeParameter(IntersectionBoundWithSibling.class, 1);
    ReferenceType superB =
        (ReferenceType)
            Type.forType(
                IntersectionBoundWithSibling.class.getDeclaredField("superB").getGenericType());
    Substitution unknownB =
        new Substitution(s, JavaTypes.STRING_TYPE).extendWithIdentity(Collections.singletonList(b));
    GenericClassType listType = GenericClassType.forClass(List.class);
    // Every B is a Runnable, though Runnable, which is not a Number, cannot be B.
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            listType.instantiate(ClassOrInterfaceType.forClass(Runnable.class)), superB, unknownB));
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            listType.instantiate(ClassOrInterfaceType.forClass(RunnableNumber.class)),
            superB,
            unknownB));
    // B need not be an Integer.
    assertFalse(
        Subtyping.isSubtypeOrEqual(
            listType.instantiate(JavaTypes.INT_TYPE.toBoxedPrimitive()), superB, unknownB));
  }

  @Test
  public void testEnclosingTypeParameterInParameterizedBoundStandsForItself()
      throws NoSuchMethodException {
    TypeVariable t =
        TypeVariable.forType(Outer.class.getDeclaredMethod("m").getTypeParameters()[0]);
    TypeVariable e = typeParameter(Outer.class, 0);
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    // E is fixed in Outer, so List<String> is not known to be a List<E>.
    assertFalse(t.canBeInstantiatedBy(listOfString));
    assertTrue(t.canBeInstantiatedBy(listOfString, new Substitution(e, JavaTypes.STRING_TYPE)));
  }

  /**
   * A class with two unbounded type parameters.
   *
   * @param <X> a type parameter
   * @param <Y> a type parameter
   */
  static class TwoUnbounded<X, Y> {}

  @Test
  public void testMappingToCopyWithOtherBoundsIsFixed() {
    TypeVariable x = typeParameter(TwoUnbounded.class, 0);
    TypeVariable y = typeParameter(TwoUnbounded.class, 1);
    TypeVariable copyOfX =
        x.createCopyWithBounds(
            x.getLowerTypeBound(), new EagerReferenceBound(ReferenceType.forClass(Number.class)));
    ReferenceType integer = JavaTypes.INT_TYPE.toBoxedPrimitive();

    // A type variable that the substitution maps to itself is an unknown, but a copy of it that
    // the substitution maps it to stands for itself.
    assertTrue(
        new Substitution(y, JavaTypes.STRING_TYPE)
            .extendWithIdentity(Collections.singletonList(x))
            .isUnknown(x));
    Substitution toCopy = new Substitution(Arrays.asList(x, y), copyOfX, JavaTypes.STRING_TYPE);
    assertFalse(toCopy.isUnknown(copyOfX));

    // Integer is within the bound of the copy, but is not known to be a subtype of it.
    assertFalse(new EagerReferenceBound(x).isUpperBound(integer, new Substitution(x, copyOfX)));
  }

  @Test
  public void testLazyReferenceBoundReplacementVariableIsFixed() {
    TypeVariable x = typeParameter(TwoUnbounded.class, 0);
    TypeVariable e = typeParameter(Outer.class, 0);
    // An unmapped x is an unknown, which can be String.
    assertTrue(new LazyReferenceBound(x).isUpperBound(JavaTypes.STRING_TYPE, Substitution.EMPTY));
    // With x := E, String is not known to be a subtype of E.
    assertFalse(
        new LazyReferenceBound(x).isUpperBound(JavaTypes.STRING_TYPE, new Substitution(x, e)));
  }

  @Test
  public void testWildcardContainsWildcard() {
    WildcardArgument unbounded =
        new WildcardArgument(
            new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true));
    WildcardArgument superNumber =
        new WildcardArgument(
            new WildcardType(new EagerReferenceBound(ReferenceType.forClass(Number.class)), false));
    WildcardArgument superInteger =
        new WildcardArgument(
            new WildcardType(
                new EagerReferenceBound(JavaTypes.INT_TYPE.toBoxedPrimitive()), false));
    assertTrue(unbounded.contains(superNumber));
    assertFalse(superNumber.contains(unbounded));
    assertTrue(superInteger.contains(superNumber));
    assertFalse(superNumber.contains(superInteger));

    // A lazy bound, such as Comparable<T> for T extends Comparable<T>, can be compared.
    ParameterBound selfComparable = typeParameter(SelfComparableBound.class, 0).getUpperTypeBound();
    assertTrue(selfComparable instanceof LazyParameterBound);
    WildcardArgument extendsSelfComparable =
        new WildcardArgument(new WildcardType(selfComparable, true));
    // The other wildcard has an eager bound for the same type, so that the comparison cannot
    // succeed merely because the bounds are equal, and must resolve the lazy bound.
    ReferenceBound converted = ((LazyParameterBound) selfComparable).toReferenceBound();
    assertNotNull(converted);
    WildcardArgument otherExtendsSelfComparable =
        new WildcardArgument(
            new WildcardType(new EagerReferenceBound(converted.getBoundType()), true));
    assertTrue(extendsSelfComparable.contains(otherExtendsSelfComparable));
  }

  /**
   * A generic class with a generic member class.
   *
   * @param <T> the type parameter
   */
  static class GenericOwner<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class GenericMember<U> {}
  }

  /**
   * A generic class with a member class whose type parameter is bounded by the type parameter of
   * the class.
   *
   * @param <T> the type parameter
   */
  static class BoundingOwner<T> {
    /**
     * A generic member class.
     *
     * @param <U> a type parameter bounded by {@code T}
     */
    class BoundedMember<U extends T> {}
  }

  /**
   * A generic class.
   *
   * @param <V> the type parameter
   */
  static class Box<V> {}

  /**
   * A generic class with a member class whose superclass mentions the type parameter of the class.
   *
   * @param <T> the type parameter
   */
  static class BoxOwner<T> {
    /** A member class that declares no type parameters. */
    class BoxMember extends Box<T> {}
  }

  /**
   * A generic class with a generic member class of a generic member class.
   *
   * @param <A> the type parameter
   */
  static class DeclarationFormOwner<A> {
    /**
     * A generic member class.
     *
     * @param <B> the type parameter
     */
    class Middle<B> {
      /**
       * A generic member class.
       *
       * @param <C> the type parameter
       */
      class Leaf<C> {}

      /** A field whose type's owner is {@code DeclarationFormOwner<A>.Middle<B>}. */
      Leaf<String> leaf;
    }
  }

  /**
   * A class whose type parameter's bound is a member class of a parameterized type.
   *
   * @param <T> a type parameter bounded by a member class
   */
  static class GenericMemberClassBound<T extends GenericOwner<String>.GenericMember<Integer>> {}

  /** Fields and methods whose types are member classes of parameterized types. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class OwnerFields {
    /** A member class of {@code GenericOwner<String>}. */
    GenericOwner<String>.GenericMember<Integer> stringOwner;

    /** A member class of {@code GenericOwner<Number>}. */
    GenericOwner<Number>.GenericMember<Integer> numberOwner;

    /** A member class of {@code GenericOwner<Long>}, with a wildcard argument. */
    GenericOwner<Long>.GenericMember<? extends Number> longOwnerExtendsNumber;

    /** A member class of {@code GenericOwner<String>}, with a wildcard argument. */
    GenericOwner<String>.GenericMember<? extends Number> stringOwnerExtendsNumber;

    /** A member class with a wildcard argument whose bound depends on the enclosing type. */
    BoundingOwner<String>.BoundedMember<?> wildcardBoundedMember;

    /** A member class of a type with a wildcard argument. */
    BoxOwner<? extends Number>.BoxMember wildcardOwnerMember;

    /** A box of a wildcard type. */
    Box<? extends Number> extendsNumberBox;

    /**
     * A generic method whose parameter is a member class of a generic owner type.
     *
     * @param <X> the type parameter
     * @param parameter a parameter
     */
    <X> void instantiateOwner(GenericOwner<X>.GenericMember<Integer> parameter) {}
  }

  /**
   * Returns the type of the given field of {@link OwnerFields}.
   *
   * @param name the name of a field of {@link OwnerFields}
   * @return the type of the field
   * @throws NoSuchFieldException if there is no such field
   */
  private static ReferenceType ownerFieldType(String name) throws NoSuchFieldException {
    return (ReferenceType) Type.forType(OwnerFields.class.getDeclaredField(name).getGenericType());
  }

  @Test
  public void testSubtypeComparesEnclosingTypes() throws NoSuchFieldException {
    ReferenceType stringOwner = ownerFieldType("stringOwner");
    ReferenceType numberOwner = ownerFieldType("numberOwner");
    assertTrue(stringOwner.isSubtypeOfOrEqualTo(stringOwner));
    assertFalse(stringOwner.isSubtypeOfOrEqualTo(numberOwner));
    assertTrue(stringOwner.isSubtypeOfOrEqualTo(ownerFieldType("stringOwnerExtendsNumber")));
    assertFalse(stringOwner.isSubtypeOfOrEqualTo(ownerFieldType("longOwnerExtendsNumber")));

    // The same holds for a type variable whose bound is a member class.
    TypeVariable t = typeParameter(GenericMemberClassBound.class);
    assertTrue(t.isSubtypeOfOrEqualTo(stringOwner));
    assertFalse(t.isSubtypeOfOrEqualTo(numberOwner));
  }

  @Test
  public void testCaptureBoundUsesEnclosingTypeArgument() throws NoSuchFieldException {
    InstantiatedType captured =
        ((InstantiatedType) ownerFieldType("wildcardBoundedMember")).applyCaptureConversion();
    ReferenceType capture =
        ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    // The bound of U is T, which is String in BoundingOwner<String>.
    assertTrue(capture.isSubtypeOfOrEqualTo(JavaTypes.STRING_TYPE));
  }

  @Test
  public void testSupertypeOfMemberOfWildcardOwner() throws NoSuchFieldException {
    // BoxOwner<? extends Number>.BoxMember extends Box<capture of ? extends Number>.
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            ownerFieldType("wildcardOwnerMember"),
            ownerFieldType("extendsNumberBox"),
            Substitution.EMPTY));
  }

  @Test
  public void testInstantiatingSubstitutionMatchesEnclosingType()
      throws NoSuchMethodException, NoSuchFieldException {
    Method method =
        OwnerFields.class.getDeclaredMethod("instantiateOwner", GenericOwner.GenericMember.class);
    ReferenceType goal = (ReferenceType) Type.forType(method.getGenericParameterTypes()[0]);
    TypeVariable x = TypeVariable.forType(method.getTypeParameters()[0]);
    ReferenceType stringOwner = ownerFieldType("stringOwner");
    // GenericOwner<String>.GenericMember<Integer> equals GenericOwner<X>.GenericMember<Integer>
    // except for the enclosing types, so the substitution maps X.
    Substitution substitution = stringOwner.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(x));
  }

  @Test
  public void testSubstitutionIntoEnclosingTypeOfDeclarationFormOwner()
      throws NoSuchFieldException {
    java.lang.reflect.Type leafType =
        DeclarationFormOwner.Middle.class.getDeclaredField("leaf").getGenericType();
    TypeVariable a = typeParameter(DeclarationFormOwner.class, 0);
    ParameterBound bound =
        new LazyParameterBound(leafType).substitute(new Substitution(a, JavaTypes.STRING_TYPE));
    ClassOrInterfaceType leaf = (ClassOrInterfaceType) ((ReferenceBound) bound).getBoundType();
    // The substitution changes only the enclosing type of Middle<B>, which is kept.
    ClassOrInterfaceType middle = leaf.enclosingType;
    assertNotNull(middle);
    assertEquals(
        GenericClassType.forClass(DeclarationFormOwner.class).instantiate(JavaTypes.STRING_TYPE),
        middle.enclosingType);
  }

  /**
   * Type parameters whose bounds have a wildcard whose bound is a non-generic member class of a
   * parameterized type.
   *
   * @param <X> a type parameter whose bound mentions {@code OuterWithPlainInner<String>.Inner}
   * @param <Y> a type parameter whose bound mentions {@code OuterWithPlainInner<Integer>.Inner}
   */
  static class WildcardMemberBound<
      X extends List<? extends OuterWithPlainInner<String>.Inner>,
      Y extends List<? extends OuterWithPlainInner<Integer>.Inner>> {}

  /**
   * Copies of a type variable are identical if their bounds differ only in representation: a {@link
   * LazyParameterBound} in one, and the equivalent {@link ReferenceBound} in the other. The bound
   * {@code List<? extends OuterWithPlainInner<String>.Inner>} has no type variable, so it is a
   * {@link ReferenceBound}, but a {@link LazyParameterBound} can represent the same type.
   */
  @Test
  public void testIdenticalCopiesWithLazyAndReferenceBounds() {
    TypeVariable x = typeParameter(WildcardMemberBound.class, 0);
    assertTrue(x.getUpperTypeBound() instanceof ReferenceBound);
    java.lang.reflect.TypeVariable<?>[] parameters = WildcardMemberBound.class.getTypeParameters();
    ParameterBound lazyBound = new LazyParameterBound(parameters[0].getBounds()[0]);
    TypeVariable copy = x.createCopyWithBounds(x.getLowerTypeBound(), lazyBound);
    assertTrue(x.isIdenticalTo(copy));
    assertTrue(copy.isIdenticalTo(x));

    // Likewise, the wildcard bound OuterWithPlainInner<String>.Inner, nested in the bound of X,
    // can be represented lazily or eagerly.
    java.lang.reflect.Type inner =
        ((java.lang.reflect.WildcardType)
                ((java.lang.reflect.ParameterizedType) parameters[0].getBounds()[0])
                    .getActualTypeArguments()[0])
            .getUpperBounds()[0];
    TypeVariable lazyWildcardCopy =
        x.createCopyWithBounds(
            x.getLowerTypeBound(), listOfExtendsBound(new LazyParameterBound(inner)));
    TypeVariable eagerWildcardCopy =
        x.createCopyWithBounds(
            x.getLowerTypeBound(),
            listOfExtendsBound(new EagerReferenceBound(ReferenceType.forType(inner))));
    assertTrue(lazyWildcardCopy.isIdenticalTo(eagerWildcardCopy));
    assertTrue(eagerWildcardCopy.isIdenticalTo(lazyWildcardCopy));
    assertTrue(x.isIdenticalTo(eagerWildcardCopy));
    assertTrue(x.isIdenticalTo(lazyWildcardCopy));

    // A copy whose bound has a different enclosing type, OuterWithPlainInner<Integer>, is not
    // identical.
    ParameterBound otherBound = new LazyParameterBound(parameters[1].getBounds()[0]);
    TypeVariable otherCopy = x.createCopyWithBounds(x.getLowerTypeBound(), otherBound);
    assertFalse(x.isIdenticalTo(otherCopy));
    assertFalse(copy.isIdenticalTo(otherCopy));
    assertFalse(lazyWildcardCopy.isIdenticalTo(otherCopy));
  }

  /**
   * Returns the bound {@code List<? extends T>}, where {@code T} is represented by the given bound.
   *
   * @param wildcardBound the bound of the wildcard
   * @return the bound {@code List<? extends T>}
   */
  private static ParameterBound listOfExtendsBound(ParameterBound wildcardBound) {
    return new EagerReferenceBound(
        new InstantiatedType(
            JDKTypes.LIST_TYPE,
            Collections.singletonList(
                new WildcardArgument(new WildcardType(wildcardBound, true)))));
  }

  /**
   * A class whose second type parameter is bounded by the first.
   *
   * @param <K> a type parameter
   * @param <V> a type parameter bounded by {@code K}
   */
  static class ChainedPairBound<K, V extends K> {}

  /**
   * A class whose type parameter is bounded by {@code Comparable} of itself.
   *
   * @param <X> a self-bounded type parameter
   */
  static class SelfComparableBox<X extends Comparable<X>> {}

  /** A class that is comparable to itself. */
  abstract static class ComparableBaseForFixed implements Comparable<ComparableBaseForFixed> {}

  /** A subclass of a class that is comparable to itself; it is not comparable to itself. */
  abstract static class ComparableSubForFixed extends ComparableBaseForFixed {}

  /**
   * A type variable that a substitution maps a type parameter to is fixed: no other type is chosen
   * for it.
   */
  @Test
  public void testFixedReplacementVariableIsNotInferred() {
    TypeVariable k = typeParameter(ChainedPairBound.class, 0);
    TypeVariable v = typeParameter(ChainedPairBound.class, 1);
    TypeVariable x = typeParameter(SelfComparableBox.class, 0);
    ReferenceType sub = ClassOrInterfaceType.forClass(ComparableSubForFixed.class);
    // ComparableSubForFixed is not known to be a subtype of X, though it would be if X were
    // ComparableBaseForFixed.
    assertFalse(v.canBeInstantiatedBy(sub, new Substitution(k, x)));
    // K is unknown, so it can be ComparableSubForFixed itself.
    assertTrue(v.canBeInstantiatedBy(sub, Substitution.EMPTY));
  }

  /**
   * A class whose second type parameter is bounded by the first, which has a bound.
   *
   * @param <K> a type parameter
   * @param <V> a type parameter bounded by {@code K}
   */
  static class NumberChainedBound<K extends Number, V extends K> {}

  /**
   * The search for a supertype of a type with a wildcard argument that can instantiate a type
   * variable does not create an array of a wildcard.
   */
  @Test
  public void testSupertypeSearchCapturesWildcard() throws NoSuchFieldException {
    TypeVariable v = typeParameter(NumberChainedBound.class, 1);
    assertFalse(v.canBeInstantiatedBy(arrayBoxFieldType("wildcardSource"), Substitution.EMPTY));
  }

  /**
   * A generic interface that is comparable to its {@code CharSequence}-bounded wildcard
   * parameterizations, so that {@code Carrier<? extends CharSequence>} is comparable to itself.
   * Neither {@code Carrier<String>} nor its widening {@code Carrier<?>} is comparable to itself.
   *
   * @param <X> a type parameter
   */
  interface Carrier<X> extends Comparable<Carrier<? extends CharSequence>> {}

  /**
   * A class whose only supertype that is comparable to itself is {@code Carrier<? extends
   * CharSequence>}.
   */
  abstract static class StringCarrier implements Carrier<String> {}

  /** A field of type {@code Carrier<?>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  Carrier<?> unboundedCarrierField;

  /** A field of type {@code Carrier<? extends CharSequence>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  Carrier<? extends CharSequence> charSequenceCarrierField;

  /**
   * A wildcard-parameterized supertype of a type that a supertype of the type implies can
   * instantiate a type variable that is a bound, even if widening the type to {@code C<?>} does
   * not.
   */
  @Test
  public void testVariableBoundIsWildcardSupertype() throws NoSuchFieldException {
    TypeVariable k = typeParameter(BoundedBySelfComparable.class, 0);
    TypeVariable v = typeParameter(BoundedBySelfComparable.class, 1);
    ReferenceType stringCarrier = ClassOrInterfaceType.forClass(StringCarrier.class);
    // K cannot be StringCarrier, Carrier<String>, or Carrier<?>, but it can be
    // Carrier<? extends CharSequence>, a supertype of StringCarrier.
    assertFalse(k.canBeInstantiatedBy(stringCarrier));
    assertFalse(k.canBeInstantiatedBy(ownFieldType("unboundedCarrierField")));
    assertTrue(k.canBeInstantiatedBy(ownFieldType("charSequenceCarrierField")));
    assertTrue(v.canBeInstantiatedBy(stringCarrier));
    assertTrue(new EagerReferenceBound(k).isUpperBound(stringCarrier, Substitution.EMPTY));
    assertTrue(new LazyReferenceBound(k).isUpperBound(stringCarrier, Substitution.EMPTY));
  }

  /**
   * A generic class that is comparable to any instantiation of itself.
   *
   * @param <X> a type parameter
   */
  abstract static class ComparableToWildcard<X> implements Comparable<ComparableToWildcard<?>> {}

  /**
   * A wildcard-widened form of a parameterized type can instantiate a type variable that is a
   * bound, though the type itself and its declared supertypes cannot.
   */
  @Test
  public void testVariableBoundIsWildcardWidening() {
    TypeVariable k = typeParameter(BoundedBySelfComparable.class, 0);
    TypeVariable v = typeParameter(BoundedBySelfComparable.class, 1);
    GenericClassType generic = GenericClassType.forClass(ComparableToWildcard.class);
    InstantiatedType ofString = generic.instantiate(JavaTypes.STRING_TYPE);
    // K cannot be ComparableToWildcard<String>, but it can be ComparableToWildcard<?>.
    assertFalse(k.canBeInstantiatedBy(ofString));
    assertTrue(v.canBeInstantiatedBy(ofString));
    assertTrue(new EagerReferenceBound(k).isUpperBound(ofString, Substitution.EMPTY));
    assertTrue(new LazyReferenceBound(k).isUpperBound(ofString, Substitution.EMPTY));
  }

  /**
   * When {@code K extends Comparable<K>} is an unknown, {@link Subtyping} can choose the wildcard
   * widening {@code ComparableToWildcard<?>} for it, so {@code ComparableToWildcard<String>} is a
   * subtype of {@code K}. No widening of {@code ArrayList<String>} is comparable to itself.
   */
  @Test
  public void testUnknownCanBeWildcardWidening() {
    TypeVariable k = typeParameter(BoundedBySelfComparable.class, 0);
    TypeVariable v = typeParameter(BoundedBySelfComparable.class, 1);
    InstantiatedType ofString =
        GenericClassType.forClass(ComparableToWildcard.class).instantiate(JavaTypes.STRING_TYPE);
    Substitution kIsUnknown = new Substitution(Arrays.asList(k, v), k, ofString);
    assertTrue(kIsUnknown.isUnknown(k));
    assertTrue(Subtyping.isSubtypeOrEqual(ofString, k, kIsUnknown));
    InstantiatedType arrayListOfString =
        GenericClassType.forClass(ArrayList.class).instantiate(JavaTypes.STRING_TYPE);
    assertFalse(Subtyping.isSubtypeOrEqual(arrayListOfString, k, kIsUnknown));
  }

  /**
   * A type parameter with an intersection bound.
   *
   * @param <U> a type parameter bounded by {@code Number & Runnable}
   */
  static class NumberAndRunnableBound<U extends Number & Runnable> {}

  /** A type variable with an intersection bound can be a subtype of a supertype of a member. */
  @Test
  public void testIntersectionBoundCanBeSubtype() {
    TypeVariable u = typeParameter(NumberAndRunnableBound.class, 0);
    ReferenceType number = ClassOrInterfaceType.forClass(Number.class);
    assertFalse(u.canBeInstantiatedBy(number));
    assertTrue(u.canBeSubtypeOf(number, Substitution.EMPTY));
    assertFalse(u.canBeSubtypeOf(JavaTypes.STRING_TYPE, Substitution.EMPTY));
  }

  /** A field whose type has a wildcard bounded below by a class. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SecondBoundedByFirst<? super String, ?> superStringField;

  /**
   * A type with a wildcard bounded below, for a type parameter whose bound is not {@code Object}.
   *
   * @param <A> a type parameter bounded by {@code Number}
   * @param <B> a type parameter bounded by {@code A}
   */
  static class SecondBoundedByNumberFirst<A extends Number, B extends A> {}

  /** A field whose type has a wildcard bounded below by {@code Integer}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SecondBoundedByNumberFirst<? super Integer, ?> superIntegerField;

  /**
   * An array type is within a bound that is a capture variable, if a supertype of the array type
   * can instantiate the capture variable.
   */
  @Test
  public void testArrayWithinCaptureVariableBound() throws NoSuchFieldException {
    TypeVariable second = typeArgument(capturedFieldType("superStringArrayField"), 1);
    ReferenceType integer = ClassOrInterfaceType.forClass(Integer.class);
    // The first type argument can be Object[] or Object.
    assertTrue(second.canBeInstantiatedBy(ArrayType.ofComponentType(integer)));
    assertTrue(second.canBeInstantiatedBy(ArrayType.ofComponentType(JavaTypes.STRING_TYPE)));
  }

  /**
   * An interface type is within a bound that is a capture variable, if {@code Object} can
   * instantiate the capture variable.
   */
  @Test
  public void testInterfaceWithinCaptureVariableBound() throws NoSuchFieldException {
    ReferenceType runnable = ClassOrInterfaceType.forClass(Runnable.class);
    TypeVariable second = typeArgument(capturedFieldType("superStringField"), 1);
    // The first type argument can be Object.
    assertTrue(second.canBeInstantiatedBy(runnable));
    // The first type argument cannot be Object, because its bound is Number.
    TypeVariable numberSecond = typeArgument(capturedFieldType("superIntegerField"), 1);
    assertFalse(numberSecond.canBeInstantiatedBy(runnable));
    assertTrue(numberSecond.canBeInstantiatedBy(ClassOrInterfaceType.forClass(Integer.class)));
  }

  /**
   * A parameterized type instantiates the capture conversion of a type whose second type argument
   * is bounded by its first, if the type arguments of the parameterized type are within the bounds
   * of the capture variables taken together. {@code TypeInstantiator} matches an input type against
   * the capture conversion of a parameter type in this way. For example, {@code
   * SecondBoundedByFirst<Object, Runnable>} is a legal argument for a parameter of type {@code
   * SecondBoundedByFirst<? super String, ?>}, because {@code Object} is a supertype of {@code
   * String} and {@code Runnable} is a subtype of {@code Object}.
   */
  @Test
  public void testInstantiationOfCaptureWithSiblingBound() throws NoSuchFieldException {
    GenericClassType secondBoundedByFirst = GenericClassType.forClass(SecondBoundedByFirst.class);
    ReferenceType runnable = ClassOrInterfaceType.forClass(Runnable.class);
    ReferenceType number = ClassOrInterfaceType.forClass(Number.class);
    ReferenceType integer = ClassOrInterfaceType.forClass(Integer.class);

    // SecondBoundedByFirst<CAP1 super String, CAP2 extends CAP1>
    InstantiatedType superString = capturedFieldType("superStringField");
    for (InstantiatedType inputType :
        Arrays.asList(
            secondBoundedByFirst.instantiate(JavaTypes.OBJECT_TYPE, JavaTypes.OBJECT_TYPE),
            secondBoundedByFirst.instantiate(JavaTypes.OBJECT_TYPE, runnable),
            secondBoundedByFirst.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE))) {
      assertTrue(inputType.toString(), inputType.isInstantiationOf(superString));
      assertNotNull(inputType.toString(), inputType.getInstantiatingSubstitution(superString));
    }
    // Integer is not a supertype of String.
    assertFalse(secondBoundedByFirst.instantiate(integer, integer).isInstantiationOf(superString));

    // SecondBoundedByFirst<CAP1 super Number, CAP2 extends CAP1>
    InstantiatedType superNumber = capturedFieldType("superNumberUnboundedField");
    InstantiatedType numberInteger = secondBoundedByFirst.instantiate(number, integer);
    assertTrue(numberInteger.isInstantiationOf(superNumber));
    assertNotNull(numberInteger.getInstantiatingSubstitution(superNumber));
    // Integer is not a supertype of Number.
    assertFalse(secondBoundedByFirst.instantiate(integer, integer).isInstantiationOf(superNumber));
  }

  /**
   * A type parameter whose bound has, as a type argument, a type parameter that is bounded by
   * another.
   *
   * @param <X> a type parameter
   * @param <U> a type parameter bounded by {@code X}
   * @param <V> a type parameter bounded by {@code Map<V, U>}
   */
  static class MapValueBoundedBySibling<X, U extends X, V extends Map<V, U>> {}

  /** A map whose values are integers. */
  abstract static class IntegerValuedMap implements Map<IntegerValuedMap, Integer> {}

  /**
   * A type variable in a bound that the substitution does not map is compared under the
   * substitution's mappings of the type variables in its bound.
   */
  @Test
  public void testUnmappedVariableInBoundUsesContext() {
    TypeVariable x = typeParameter(MapValueBoundedBySibling.class, 0);
    TypeVariable v = typeParameter(MapValueBoundedBySibling.class, 2);
    ReferenceType integerValuedMap = ClassOrInterfaceType.forClass(IntegerValuedMap.class);
    assertTrue(v.canBeInstantiatedBy(integerValuedMap));
    // U can be Integer when X is Number, but not when X is String.
    assertTrue(
        v.canBeInstantiatedBy(
            integerValuedMap, new Substitution(x, ClassOrInterfaceType.forClass(Number.class))));
    assertFalse(
        v.canBeInstantiatedBy(integerValuedMap, new Substitution(x, JavaTypes.STRING_TYPE)));
  }

  /**
   * A generic class.
   *
   * @param <B> a type parameter
   */
  static class ArrayArgumentBase<B> {}

  /**
   * A generic class whose superclass has an array of its type parameter as type argument.
   *
   * @param <T> a type parameter
   */
  static class ArrayArgumentSub<T> extends ArrayArgumentBase<T[]> {}

  /** A field whose type is an array of a type with a wildcard argument. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  ArrayArgumentSub<?>[] wildcardSubArrayField;

  /**
   * Computing the supertypes of an array type whose component type has a wildcard argument does not
   * create an array type of a wildcard.
   */
  @Test
  public void testWildcardComponentArrayCannotBeSupertype() throws NoSuchFieldException {
    // U extends Number
    TypeVariable u = typeParameter(NumberBound.class, 0);
    ReferenceType wildcardSubArray =
        (ReferenceType)
            Type.forType(
                TypeVariableTest.class.getDeclaredField("wildcardSubArrayField").getGenericType());
    assertFalse(u.canBeSupertypeOf(wildcardSubArray, Substitution.EMPTY));
  }

  /**
   * A generic class whose superclass has an array of its type parameter as type argument, and that
   * is comparable to an unrelated class.
   *
   * @param <T> a type parameter
   */
  abstract static class ComparableArrayArgumentSub<T> extends ArrayArgumentBase<T[]>
      implements Comparable<String> {}

  /** A field whose type has a wildcard argument. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  ComparableArrayArgumentSub<?> comparableWildcardSubField;

  /**
   * A type argument of a supertype that is unrelated to the given type is not a witness, and
   * checking it does not compute the supertypes of a type with a wildcard argument, which would
   * create an array type of a wildcard.
   */
  @Test
  public void testUnrelatedWitnessOfWildcardType() throws NoSuchFieldException {
    // T extends Comparable<T>
    TypeVariable t = typeParameter(SelfComparableBound.class, 0);
    ReferenceType wildcardSub =
        (ReferenceType)
            Type.forType(
                TypeVariableTest.class
                    .getDeclaredField("comparableWildcardSubField")
                    .getGenericType());
    assertFalse(t.canBeSupertypeOf(wildcardSub, Substitution.EMPTY));
  }

  /**
   * A class with a field whose wildcard bound mentions the class's type parameter.
   *
   * @param <T> a type parameter that the wildcard bound mentions
   */
  static class ComparableListHolder<T extends Comparable<? super T>> {
    /** A field of type {@code List<? extends Comparable<? super T>>}. */
    @SuppressWarnings("UnusedVariable") // the field is read reflectively
    List<? extends Comparable<? super T>> comparableListField;
  }

  @Test
  public void testCaptureWithBoundThatMentionsOtherVariable() throws NoSuchFieldException {
    InstantiatedType comparableList =
        (InstantiatedType)
            ClassOrInterfaceType.forType(
                ComparableListHolder.class
                    .getDeclaredField("comparableListField")
                    .getGenericType());
    // The upper bound of the capture variable, Comparable<? super T>, mentions T, which the
    // subtype test does not substitute.
    assertTrue(comparableList.applyCaptureConversion().isSubtypeOfOrEqualTo(comparableList));
  }

  /**
   * A class whose type parameter occurs more than once in its bound.
   *
   * @param <T> a type parameter whose bound mentions it twice
   */
  static class RepeatedVariableBound<T extends Map<T, T>> {}

  @Test
  public void testSubtypeWithBoundThatMentionsVariableTwice() {
    TypeVariable t = typeParameter(RepeatedVariableBound.class, 0);
    // The subtype test substitutes the other type for each occurrence of T in the bound.
    assertFalse(t.isSubtypeOfOrEqualTo(JavaTypes.STRING_TYPE));
    assertTrue(t.isSubtypeOfOrEqualTo(JavaTypes.OBJECT_TYPE));
  }

  /**
   * A generic class with a non-generic member class.
   *
   * @param <E> a type parameter
   */
  // The member class must be an inner class, so that its owner type can supply E; nothing uses E.
  @SuppressWarnings({"ClassCanBeStatic", "UnusedTypeParameter"})
  static class OuterOfComparable<E> {
    /** A non-generic member class that is comparable to strings. */
    @SuppressWarnings("ComparableType") // comparable to another type, to test bounds
    abstract class ComparableMember implements Comparable<String> {}
  }

  /**
   * A class whose type parameters are bounded by a non-generic member class and by an interface
   * that it implements.
   *
   * @param <T> a type parameter bounded by a non-generic member class
   * @param <U> a type parameter bounded by {@code Comparable<String>}
   */
  @SuppressWarnings("UnusedTypeParameter") // the type parameters are used via reflection
  static class MemberClassBound<
      T extends OuterOfComparable<String>.ComparableMember, U extends Comparable<String>> {}

  /**
   * A type variable whose bound is a non-generic member class of a generic class is an
   * instantiation of a type variable whose bound is an interface that the member class implements.
   */
  @Test
  public void testNonGenericMemberClassBoundIsInstantiation() {
    TypeVariable t = typeParameter(MemberClassBound.class, 0);
    TypeVariable u = typeParameter(MemberClassBound.class, 1);
    assertTrue(t.isInstantiationOf(u));
  }

  /**
   * The wildcard widening of a generic class type, as {@code ComparableToWildcard<?>} is of {@code
   * ComparableToWildcard<X>}, can instantiate a type variable that is a bound.
   */
  @Test
  public void testVariableBoundIsWideningOfGenericClassType() {
    TypeVariable k = typeParameter(BoundedBySelfComparable.class, 0);
    TypeVariable v = typeParameter(BoundedBySelfComparable.class, 1);
    GenericClassType generic = GenericClassType.forClass(ComparableToWildcard.class);
    assertFalse(k.canBeInstantiatedBy(generic));
    assertTrue(v.canBeInstantiatedBy(generic));
  }

  /**
   * A generic class that is comparable to any instantiation of itself, and that has a subclass.
   *
   * @param <X> a type parameter
   */
  abstract static class WildcardComparableParent<X>
      implements Comparable<WildcardComparableParent<?>> {}

  /**
   * A subclass of {@link WildcardComparableParent}.
   *
   * @param <X> a type parameter
   */
  abstract static class WildcardComparableChild<X> extends WildcardComparableParent<X> {}

  /** A field whose type is a subclass of a comparable class, with a wildcard argument. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  WildcardComparableChild<?> wildcardChildField;

  /**
   * The wildcard widening of a supertype that mentions a capture variable, as {@code
   * WildcardComparableParent<?>} is of {@code WildcardComparableParent<CAP>}, can instantiate a
   * type variable that is a bound.
   */
  @Test
  public void testVariableBoundIsWideningOfCapturedSupertype() throws NoSuchFieldException {
    TypeVariable k = typeParameter(BoundedBySelfComparable.class, 0);
    TypeVariable v = typeParameter(BoundedBySelfComparable.class, 1);
    ReferenceType wildcardChild = ownFieldType("wildcardChildField");
    assertFalse(k.canBeInstantiatedBy(wildcardChild));
    assertTrue(v.canBeInstantiatedBy(wildcardChild));
  }

  /**
   * The upper bound of a capture variable can be a subtype of a type only if the capture variable's
   * lower bound is within the upper bound.
   */
  @Test
  public void testUpperBoundWitnessIsAboveLowerBound() throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("superStringSecondField");
    TypeVariable first = typeArgument(capturedType, 0);
    TypeVariable second = typeArgument(capturedType, 1);
    // The second capture variable must be a supertype of String and a subtype of Integer.
    assertFalse(
        second.canBeSubtypeOf(
            JavaTypes.OBJECT_TYPE,
            new Substitution(first, ClassOrInterfaceType.forClass(Integer.class))));
    // The second capture variable can be String, which is a subtype of CharSequence.
    assertTrue(
        second.canBeSubtypeOf(
            JavaTypes.OBJECT_TYPE,
            new Substitution(first, ClassOrInterfaceType.forClass(CharSequence.class))));
  }

  /**
   * A generic class with a generic member class that implements an interface whose type argument is
   * the type parameter of the enclosing class.
   *
   * @param <E> a type parameter
   */
  static class GenericOuterOfGenericInner<E> {
    /**
     * A generic member class.
     *
     * @param <F> a type parameter
     */
    abstract class GenericInner<F> implements Comparable<E> {}

    /** A field whose type is a generic member class of a parameterized type. */
    @SuppressWarnings("UnusedVariable") // the field is read reflectively
    GenericOuterOfGenericInner<String>.GenericInner<Integer> stringOuterInnerField;
  }

  /**
   * The supertypes of a generic member class of a parameterized type have the type arguments of the
   * enclosing type substituted for the type parameters of the enclosing class.
   */
  @Test
  public void testSupertypesOfGenericMemberClassOfParameterizedType() throws NoSuchFieldException {
    InstantiatedType inner =
        (InstantiatedType)
            ClassOrInterfaceType.forType(
                GenericOuterOfGenericInner.class
                    .getDeclaredField("stringOuterInnerField")
                    .getGenericType());
    InstantiatedType comparableOfString =
        JavaTypes.COMPARABLE_TYPE.instantiate(JavaTypes.STRING_TYPE);
    assertEquals(Collections.singletonList(comparableOfString), inner.getInterfaces());
    assertTrue(inner.isSubtypeOfOrEqualTo(comparableOfString));
  }

  /**
   * A generic interface that is comparable to {@code ListCarrier<List<?>>}.
   *
   * @param <X> a type parameter
   */
  interface ListCarrier<X> extends Comparable<ListCarrier<List<?>>> {}

  /**
   * A generic interface whose supertype is {@code ListCarrier<List<T>>}.
   *
   * @param <T> a type parameter
   */
  interface NestedCarrier<T> extends ListCarrier<List<T>> {}

  /** Types for {@link #testUncapturedSupertypeIsNotWitness}. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class NestedCarrierFields {
    /** A {@link NestedCarrier} with a wildcard argument. */
    NestedCarrier<?> wildcardNested;
  }

  /**
   * {@code ListCarrier<List<?>>}, which its upper bound implies for {@code K extends
   * Comparable<K>}, is not a supertype of {@code NestedCarrier<?>}, whose capture implements {@code
   * ListCarrier<List<CAP>>}. So {@code K} cannot be a supertype of {@code NestedCarrier<?>}.
   */
  @Test
  public void testUncapturedSupertypeIsNotWitness() throws NoSuchFieldException {
    TypeVariable k = typeParameter(BoundedBySelfComparable.class, 0);
    ReferenceType wildcardNested =
        ReferenceType.forType(
            NestedCarrierFields.class.getDeclaredField("wildcardNested").getGenericType());
    assertFalse(k.canBeSupertypeOf(wildcardNested, Substitution.EMPTY));
  }

  /**
   * A generic class with a non-generic member class.
   *
   * @param <S> a type parameter
   */
  static class LowerOuter<S> {
    /** A non-generic member class. */
    class Inner {}
  }

  /**
   * A generic class whose second type parameter is bounded by its first.
   *
   * @param <K> the bound of {@code B}
   * @param <B> a type parameter bounded by {@code K}
   */
  static class BoundedBox<K, B extends K> {}

  /**
   * A generic class with a field whose capture conversion has a capture variable whose lower bound
   * is a member class of a parameterized type and whose upper bound is a type variable.
   *
   * @param <S> the type argument of the owner type of the lower bound; its recursive bound makes
   *     the lower bound lazy
   * @param <K> the upper bound
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class LowerMemberHolder<S extends Comparable<S>, K> {
    /** A box whose capture variable has lower bound {@code LowerOuter<S>.Inner}. */
    BoundedBox<K, ? super LowerOuter<S>.Inner> box;
  }

  /**
   * A capture variable whose lower bound, {@code LowerOuter<String>.Inner}, is not within its upper
   * bound, {@code Integer}, cannot be a subtype of {@code Object}, though both {@code Integer} and
   * the lower bound are. So the check must reject the capture variable because its lazy lower bound
   * is not within its upper bound.
   */
  @Test
  public void testLazyLowerBoundAboveUpperBound() throws NoSuchFieldException {
    InstantiatedType box =
        (InstantiatedType)
            ReferenceType.forType(LowerMemberHolder.class.getDeclaredField("box").getGenericType());
    TypeArgument captured = box.applyCaptureConversion().getTypeArguments().get(1);
    CaptureTypeVariable capture =
        (CaptureTypeVariable) ((ReferenceArgument) captured).getReferenceType();
    assertTrue(capture.getLowerTypeBound() instanceof LazyParameterBound);
    TypeVariable s = typeParameter(LowerMemberHolder.class, 0);
    TypeVariable k = typeParameter(LowerMemberHolder.class, 1);
    Substitution context =
        new Substitution(
            Arrays.asList(s, k), JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive());
    assertFalse(capture.canBeSubtypeOf(JavaTypes.OBJECT_TYPE, context));
  }

  /**
   * A generic class with a field whose capture conversion has two capture variables with the lazy
   * lower bound {@code List<T>}, the second bounded by the first.
   *
   * @param <T> a type parameter with a recursive bound, which makes the lower bounds lazy
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class LazyLowerBoundsHolder<T extends Comparable<T>> {
    /** A box whose capture variables have lower bound {@code List<T>}. */
    BoundedBox<? super List<T>, ? super List<T>> box;
  }

  /**
   * The second capture variable of {@code BoundedBox<? super List<T>, ? super List<T>>} is bounded
   * by the first. If the first is {@code Integer}, then the lower bound {@code List<T>} of the
   * second is not within its upper bound, so {@code List<T>} is not a witness that the second can
   * be a supertype of {@code List<T>}. A substitution that does not map {@code T} leaves the lower
   * bound lazy, and the check must still compare it with the upper bound.
   */
  @Test
  public void testUnchangedLazyLowerBoundIsCheckedAgainstUpperBound() throws NoSuchFieldException {
    InstantiatedType box =
        (InstantiatedType)
            ReferenceType.forType(
                LazyLowerBoundsHolder.class.getDeclaredField("box").getGenericType());
    List<TypeArgument> captured = box.applyCaptureConversion().getTypeArguments();
    TypeVariable first = (TypeVariable) ((ReferenceArgument) captured.get(0)).getReferenceType();
    TypeVariable second = (TypeVariable) ((ReferenceArgument) captured.get(1)).getReferenceType();
    assertTrue(second.getLowerTypeBound() instanceof LazyParameterBound);
    ReferenceType listOfT =
        ((LazyParameterBound) second.getLowerTypeBound()).toReferenceBound().getBoundType();
    assertFalse(
        second.canBeSupertypeOf(
            listOfT, new Substitution(first, JavaTypes.INT_TYPE.toBoxedPrimitive())));
    assertTrue(second.canBeSupertypeOf(listOfT, new Substitution(first, JavaTypes.OBJECT_TYPE)));
  }

  /**
   * A class whose type parameter has a parameterized upper bound.
   *
   * @param <B> a list of strings
   */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  private static class UpperListOfString<B extends List<String>> {
    /** A list of unknown element type. */
    List<?> wildcardList;

    /** A list whose element type is a supertype of {@code List<String>}. */
    List<? super List<String>> superListOfString;
  }

  /**
   * Tests that a variable whose upper bound is {@code List<String>} cannot be a subtype of {@code
   * List<E>}, where {@code E} is the type parameter of {@code List}, which is fixed rather than
   * unknown, but can be a subtype of {@code List<?>}.
   */
  @Test
  public void testUpperBoundNotSubtypeOfFixedArgument() throws NoSuchFieldException {
    TypeVariable b = typeParameter(UpperListOfString.class, 0);
    InstantiatedType listOfE = GenericClassType.forClass(List.class).toInstantiatedType();
    assertFalse(b.canBeSubtypeOf(listOfE, Substitution.EMPTY));
    ReferenceType wildcardList =
        ReferenceType.forType(
            UpperListOfString.class.getDeclaredField("wildcardList").getGenericType());
    assertTrue(b.canBeSubtypeOf(wildcardList, Substitution.EMPTY));
  }

  /**
   * Tests that a capture variable whose lower bound is {@code List<String>} cannot be a subtype of
   * {@code List<E>}, where {@code E} is the type parameter of {@code List}, which is fixed rather
   * than unknown, but can be a subtype of {@code List<String>} and of {@code List<?>}.
   */
  @Test
  public void testLowerBoundNotSubtypeOfFixedArgument() throws NoSuchFieldException {
    InstantiatedType superListOfString =
        (InstantiatedType)
            ReferenceType.forType(
                UpperListOfString.class.getDeclaredField("superListOfString").getGenericType());
    TypeVariable capture =
        (TypeVariable)
            ((ReferenceArgument)
                    superListOfString.applyCaptureConversion().getTypeArguments().get(0))
                .getReferenceType();
    InstantiatedType listOfE = GenericClassType.forClass(List.class).toInstantiatedType();
    assertFalse(capture.canBeSubtypeOf(listOfE, Substitution.EMPTY));
    assertTrue(
        capture.canBeSubtypeOf(
            JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE), Substitution.EMPTY));
    ReferenceType wildcardList =
        ReferenceType.forType(
            UpperListOfString.class.getDeclaredField("wildcardList").getGenericType());
    assertTrue(capture.canBeSubtypeOf(wildcardList, Substitution.EMPTY));
  }

  /**
   * A generic interface that is comparable to {@code NumberCarrier<? extends Number>}.
   *
   * @param <X> a type parameter
   */
  interface NumberCarrier<X> extends Comparable<NumberCarrier<? extends Number>> {}

  /**
   * A generic interface whose supertype is {@code NumberCarrier<Integer>}.
   *
   * @param <Y> a type parameter
   */
  interface IntegerCarrier<Y> extends NumberCarrier<Integer> {}

  /**
   * Tests that {@code IntegerCarrier<Y>} can instantiate {@code V} in {@code <K extends
   * Comparable<K>, V extends K>}, because {@code NumberCarrier<? extends Number>} can instantiate
   * {@code K}, whether {@code IntegerCarrier<Y>} is represented as a {@link GenericClassType} or as
   * an {@link InstantiatedType}.
   */
  @Test
  public void testGenericClassWitnessUsesDeclaredSupertypes() {
    TypeVariable v = typeParameter(BoundedBySelfComparable.class, 1);
    GenericClassType integerCarrier = GenericClassType.forClass(IntegerCarrier.class);
    assertTrue(v.canBeInstantiatedBy(integerCarrier.toInstantiatedType()));
    assertTrue(v.canBeInstantiatedBy(integerCarrier));
  }

  /**
   * A generic interface for {@link #testWildcardUpperBoundIsSupertypeOfNonGenericClass()}.
   *
   * @param <X> a type parameter
   */
  interface WildcardTag<X> {}

  /** A non-generic class that implements {@code WildcardTag<StringBuilder>}. */
  static class StringBuilderTag implements WildcardTag<StringBuilder> {}

  /** A non-generic class that implements {@code WildcardTag<String>}. */
  static class StringTag implements WildcardTag<String> {}

  /**
   * A class whose type parameter is bounded by a wildcard parameterization.
   *
   * @param <T> a type parameter bounded by {@code WildcardTag<? extends CharSequence>}
   */
  static class WildcardTagHolder<T extends WildcardTag<? extends CharSequence>> {}

  /** A field whose type has a wildcard bounded below by {@code StringTag}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  WildcardTagHolder<? super StringTag> superStringTagField;

  /**
   * The upper bound of a variable, {@code WildcardTag<? extends CharSequence>}, can instantiate it
   * as a supertype of a non-generic class that implements {@code WildcardTag<StringBuilder>}, by
   * containment of the type arguments. This holds both for the capture of {@code ? super StringTag}
   * in {@code WildcardTagHolder<? super StringTag>} and for the type parameter {@code T} of {@code
   * WildcardTagHolder}.
   */
  @Test
  public void testWildcardUpperBoundIsSupertypeOfNonGenericClass() throws NoSuchFieldException {
    // A capture variable with lower bound StringTag and upper bound
    // WildcardTag<? extends CharSequence>.
    TypeVariable capture = typeArgument(capturedFieldType("superStringTagField"), 0);
    ReferenceType stringBuilderTag = ClassOrInterfaceType.forClass(StringBuilderTag.class);
    ReferenceType stringTag = ClassOrInterfaceType.forClass(StringTag.class);
    assertFalse(capture.canBeInstantiatedBy(stringBuilderTag));
    assertTrue(capture.canBeSupertypeOf(stringBuilderTag, Substitution.EMPTY));
    assertTrue(capture.canBeSupertypeOf(stringTag, Substitution.EMPTY));
    TypeVariable t = typeParameter(WildcardTagHolder.class);
    assertTrue(t.canBeSupertypeOf(stringBuilderTag, Substitution.EMPTY));
  }

  /**
   * A class with a field whose type has a wildcard bounded below by a parameterized type that
   * mentions a type parameter.
   *
   * @param <X> a type parameter
   * @param <S> a sibling of {@code X}
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class SuperListHolder<X, S> {
    /** A wildcard type whose lower bound mentions {@code X}. */
    Comparable<? super List<X>> superListOfX;
  }

  /** Fields whose types are compared with that of {@link SuperListHolder#superListOfX}. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class SuperListFields {
    /** A wildcard type whose lower bound is {@code List<String>}. */
    Comparable<? super List<String>> superListOfString;

    /** A wildcard type whose lower bound is {@code ArrayList<String>}. */
    Comparable<? super ArrayList<String>> superArrayListOfString;
  }

  /**
   * A type that contains an unknown can be a subtype of a capture variable through the lower bound
   * of the capture variable. For sibling type parameters {@code X} and {@code S} and the
   * substitution {@code [X := X, S := Integer]}, {@code Comparable<? super List<String>>} is a
   * subtype of {@code Comparable<? super List<X>>}, by choosing {@code String} for {@code X}: the
   * capture of {@code ? super List<String>} is a supertype of {@code List<String>}. It is not a
   * subtype of {@code Comparable<? super List<X>>} with no substitution, nor is {@code Comparable<?
   * super ArrayList<String>>} for either substitution.
   */
  @Test
  public void testUnknownIsSubtypeOfCaptureThroughLowerBound() throws NoSuchFieldException {
    ReferenceType superListOfX =
        (ReferenceType)
            Type.forType(SuperListHolder.class.getDeclaredField("superListOfX").getGenericType());
    ReferenceType superListOfString =
        (ReferenceType)
            Type.forType(
                SuperListFields.class.getDeclaredField("superListOfString").getGenericType());
    ReferenceType superArrayListOfString =
        (ReferenceType)
            Type.forType(
                SuperListFields.class.getDeclaredField("superArrayListOfString").getGenericType());
    TypeVariable x = typeParameter(SuperListHolder.class, 0);
    TypeVariable s = typeParameter(SuperListHolder.class, 1);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    Substitution substitution =
        new Substitution(Arrays.asList(x, s), Arrays.asList(x, integerType));
    assertTrue(Subtyping.isSubtypeOrEqual(superListOfString, superListOfX, substitution));
    assertFalse(Subtyping.isSubtypeOrEqual(superListOfString, superListOfX, Substitution.EMPTY));
    assertFalse(Subtyping.isSubtypeOrEqual(superArrayListOfString, superListOfX, substitution));
  }

  /**
   * A generic class that is comparable to one parameterized type of itself.
   *
   * @param <X> the type parameter
   */
  abstract static class StringComparableBase<X>
      implements Comparable<StringComparableBase<String>> {}

  /**
   * A generic class whose superclass is a parameterized type, not the generic form of its class.
   *
   * @param <Y> the type parameter
   */
  abstract static class StringComparableSub<Y> extends StringComparableBase<String> {}

  /**
   * A generic class whose superclass is a member class of a parameterized type that mentions its
   * first type parameter.
   *
   * @param <Y> the type parameter in the superclass
   * @param <Z> a type parameter that is not in the superclass
   */
  abstract static class PlainInnerSub<Y, Z> extends OuterWithPlainInner<Y>.Inner {
    /**
     * Creates a member of the given enclosing instance.
     *
     * @param outer the enclosing instance of the superclass
     */
    PlainInnerSub(OuterWithPlainInner<Y> outer) {
      outer.super();
    }
  }

  /**
   * A class with a type parameter that is comparable to itself.
   *
   * @param <U> a type parameter that is comparable to itself
   * @param <S> another type parameter
   */
  static class SelfComparableHolder<U extends Comparable<U>, S> {}

  /**
   * The generic form of a class is a subtype of an unknown if one of its declared supertypes
   * satisfies the bound of the unknown, whether the generic form is represented as a {@link
   * GenericClassType} or as an {@link InstantiatedType}. Under {@code [U := U, S := Integer]}, in
   * which {@code U extends Comparable<U>} is an unknown, {@code U} can be {@code
   * StringComparableBase<String>}, the superclass of {@code StringComparableSub<Y>}. It cannot be
   * the generic form {@code StringComparableBase<X>}.
   */
  @Test
  public void testGenericClassTypeIsSubtypeOfUnknownThroughSupertype() {
    GenericClassType sub = GenericClassType.forClass(StringComparableSub.class);
    TypeVariable u = typeParameter(SelfComparableHolder.class, 0);
    TypeVariable s = typeParameter(SelfComparableHolder.class, 1);
    Substitution substitution =
        new Substitution(
            Arrays.asList(u, s), Arrays.asList(u, JavaTypes.INT_TYPE.toBoxedPrimitive()));
    assertTrue(substitution.isUnknown(u));
    assertTrue(Subtyping.isSubtypeOrEqual(sub.toInstantiatedType(), u, substitution));
    assertTrue(Subtyping.isSubtypeOrEqual(sub, u, substitution));
  }

  /**
   * The generic form of a class whose type parameter is an unknown can be a subtype of a member
   * class of a parameterized type, whether the generic form is represented as a {@link
   * GenericClassType} or as an {@link InstantiatedType}. Under {@code [Y := Y, Z := Integer]}, in
   * which {@code Y} is an unknown, the wildcard {@code ? super PlainInnerSub<Y, Z>} contains {@code
   * OuterWithPlainInner<String>.Inner}, by choosing {@code String} for {@code Y}.
   */
  @Test
  public void testGenericClassTypeWithUnknownCanBeSubtypeOfMemberClass()
      throws NoSuchFieldException {
    GenericClassType sub = GenericClassType.forClass(PlainInnerSub.class);
    TypeVariable y = typeParameter(PlainInnerSub.class, 0);
    TypeVariable z = typeParameter(PlainInnerSub.class, 1);
    Substitution substitution =
        new Substitution(
            Arrays.asList(y, z), Arrays.asList(y, JavaTypes.INT_TYPE.toBoxedPrimitive()));
    assertTrue(substitution.isUnknown(y));
    TypeArgument stringInner = TypeArgument.forType(plainInnerFieldType("stringInner"));
    for (ReferenceType subType : Arrays.<ReferenceType>asList(sub.toInstantiatedType(), sub)) {
      TypeArgument superSub =
          new WildcardArgument(new WildcardType(new EagerReferenceBound(subType), false));
      assertTrue(
          subType.getClass().getSimpleName(),
          Subtyping.contains(superSub, stringInner, substitution));
    }
  }

  /**
   * A generic interface whose type parameter has a recursive bound.
   *
   * @param <T> a type that is comparable to itself
   */
  interface SelfBoundedHolder<T extends Comparable<T>> {}

  /**
   * The capture variable {@code A} of {@code SelfBoundedHolder<? extends ComparableSub>} has the
   * upper bound {@code Comparable<A> & ComparableSub}. The member {@code Comparable<A>} mentions
   * {@code A}, but the member {@code ComparableSub} establishes that {@code A} is a subtype of
   * {@code ComparableBase}.
   */
  @Test
  public void testCaptureVariableIsSubtypeThroughIntersectionMember() {
    GenericClassType holder =
        (GenericClassType) ClassOrInterfaceType.forClass(SelfBoundedHolder.class);
    ClassOrInterfaceType sub = ClassOrInterfaceType.forClass(ComparableSub.class);
    InstantiatedType wildcardHolder =
        new InstantiatedType(
            holder,
            Collections.singletonList(
                new WildcardArgument(new WildcardType(new EagerReferenceBound(sub), true))));
    TypeVariable capture =
        (TypeVariable)
            ((ReferenceArgument) wildcardHolder.applyCaptureConversion().getTypeArguments().get(0))
                .getReferenceType();
    assertTrue(
        capture.canBeSubtypeOf(
            ClassOrInterfaceType.forClass(ComparableBase.class), Substitution.EMPTY));
    assertTrue(capture.canBeSubtypeOf(sub, Substitution.EMPTY));
    assertFalse(capture.canBeSubtypeOf(JavaTypes.STRING_TYPE, Substitution.EMPTY));
  }

  /**
   * A type variable whose upper bound is a subtype of a parameterized bound is within that bound,
   * as {@code T extends Comparable<T>} is within {@code Comparable<T>}. An unbounded type variable
   * is not.
   */
  @Test
  public void testTypeVariableWithinParameterizedBound() {
    TypeVariable selfBounded = typeParameter(SelfBoundedHolder.class, 0);
    GenericClassType comparable =
        (GenericClassType) ClassOrInterfaceType.forClass(Comparable.class);
    InstantiatedType comparableOfSelfBounded = comparable.instantiate(selfBounded);
    assertTrue(
        new EagerReferenceBound(comparableOfSelfBounded)
            .isUpperBound(selfBounded, Substitution.EMPTY));

    TypeVariable unbounded = typeParameter(List.class, 0);
    assertFalse(
        new EagerReferenceBound(comparable.instantiate(unbounded))
            .isUpperBound(unbounded, Substitution.EMPTY));
  }

  /**
   * A class whose type parameter is bounded by an instantiation of {@link MutualB}, whose type
   * parameter is bounded by an instantiation of this class.
   *
   * @param <T> a type parameter
   */
  static class MutualA<T extends MutualB<?>> {}

  /**
   * A class whose type parameter is bounded by an instantiation of {@link MutualA}.
   *
   * @param <U> a type parameter
   */
  static class MutualB<U extends MutualA<?>> {}

  /** A field whose type arguments are unbounded wildcards. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SecondBoundedByFirst<?, ?> unboundedPairField;

  /**
   * A substitution that maps only capture variables can map the capture variable that bounds
   * another to a type variable. That type variable is fixed, so a type is within the bound only if
   * it is a subtype of that type variable.
   */
  @Test
  public void testCaptureOnlySubstitutionToTypeVariableIsFixed() throws NoSuchFieldException {
    InstantiatedType capturedType = capturedFieldType("unboundedPairField");
    TypeVariable first = typeArgument(capturedType, 0);
    TypeVariable second = typeArgument(capturedType, 1);
    // An unbounded type parameter.
    TypeVariable e = typeParameter(MemberClassOfVariableBound.class, 0);
    ReferenceType integerType = ClassOrInterfaceType.forClass(Integer.class);
    assertFalse(second.canBeInstantiatedBy(integerType, new Substitution(first, e)));
    assertTrue(
        second.canBeInstantiatedBy(
            integerType, new Substitution(first, ClassOrInterfaceType.forClass(Number.class))));
  }

  /**
   * Creating a type variable whose bound mentions another class whose type parameter's bound
   * mentions the first class creates both type variables, and neither is returned before its bound
   * is set.
   */
  @Test
  public void testMutuallyRecursiveBoundsAreComplete() {
    TypeVariable t = TypeVariable.forType(MutualA.class.getTypeParameters()[0]);
    TypeVariable u = TypeVariable.forType(MutualB.class.getTypeParameters()[0]);
    assertFalse(t.getUpperTypeBound().isObject());
    assertFalse(u.getUpperTypeBound().isObject());
    assertSame(t, TypeVariable.forType(MutualA.class.getTypeParameters()[0]));
    assertSame(u, TypeVariable.forType(MutualB.class.getTypeParameters()[0]));
    assertSame(t, GenericClassType.forClass(MutualA.class).getTypeParameters().get(0));
    assertSame(u, GenericClassType.forClass(MutualB.class).getTypeParameters().get(0));
  }

  /**
   * The substitution is applied once to a bound that is a type variable: a type variable that it
   * puts in the bound is not replaced again, even if the substitution also maps it.
   */
  @Test
  public void testReplacementVariableIsNotSubstitutedAgain() {
    TypeVariable k = typeParameter(ChainedPairBound.class, 0);
    TypeVariable v = typeParameter(ChainedPairBound.class, 1);
    TypeVariable x = typeParameter(SelfComparableBox.class, 0);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    // With K := X and X := Integer, the bound of V is X, and Integer is not known to be a subtype
    // of X.
    Substitution chained = new Substitution(Arrays.asList(k, x), Arrays.asList(x, integerType));
    assertFalse(v.canBeInstantiatedBy(integerType, chained));
    // Likewise, with K := List<X> and X := Integer, the bound of V is List<X>, not List<Integer>.
    ReferenceType integerList = JDKTypes.ARRAY_LIST_TYPE.instantiate(integerType);
    Substitution compound =
        new Substitution(
            Arrays.asList(k, x), Arrays.asList(JDKTypes.LIST_TYPE.instantiate(x), integerType));
    assertFalse(v.canBeInstantiatedBy(integerList, compound));
    // A direct mapping is still applied.
    assertTrue(v.canBeInstantiatedBy(integerType, new Substitution(k, integerType)));
    assertTrue(
        v.canBeInstantiatedBy(
            integerList, new Substitution(k, JDKTypes.LIST_TYPE.instantiate(integerType))));
  }

  /**
   * A method whose type parameters are bounded by maps.
   *
   * @param <U> a type parameter that occurs twice in the bound of {@code V}
   * @param <V> a type parameter bounded by a map whose keys and values have the same type
   * @param <W> a type parameter bounded by a map whose keys and values have different types
   * @param <X> a type parameter bounded by a map whose keys and values have the same type
   */
  @SuppressWarnings("UnusedTypeParameter") // the type parameters are used via reflection
  static <U, V extends Map<U, U>, W extends Map<String, Integer>, X extends Map<String, String>>
      void sameKeyAndValue() {}

  /**
   * A type variable instantiates another only if a single type for each unknown in the bound of the
   * other works for all of its occurrences: {@code W extends Map<String, Integer>} does not
   * instantiate {@code V extends Map<U, U>}, but {@code X extends Map<String, String>} does.
   */
  @Test
  public void testTypeVariableInstantiationBindsUnknownOnce() throws NoSuchMethodException {
    java.lang.reflect.TypeVariable<Method>[] parameters =
        TypeVariableTest.class.getDeclaredMethod("sameKeyAndValue").getTypeParameters();
    TypeVariable v = TypeVariable.forType(parameters[1]);
    TypeVariable w = TypeVariable.forType(parameters[2]);
    TypeVariable x = TypeVariable.forType(parameters[3]);
    assertFalse(w.isInstantiationOf(v));
    assertTrue(x.isInstantiationOf(v));
  }
}
