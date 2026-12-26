package randoop.reflection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.types.ArrayType;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.InstantiatedType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeVariable;

/** Tests {@link TypeInstantiator}. */
public class TypeInstantiatorTest {

  /** The number of times that each test instantiates its operation. */
  private static final int ATTEMPTS = 50;

  /** The {@code Integer} type. */
  private static final ClassOrInterfaceType INTEGER_TYPE =
      ClassOrInterfaceType.forClass(Integer.class);

  /**
   * Tests that the types chosen for two wildcards whose bounds contain the same type variable are
   * consistent. {@code <T> void copy(List<? super T> dest, List<? extends T> src)} must not be
   * instantiated as {@code copy(List<Integer>, List<String>)}.
   */
  @Test
  public void testTypeVariableInWildcardBounds()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    for (ClassOrInterfaceType elementType :
        new ClassOrInterfaceType[] {JavaTypes.STRING_TYPE, INTEGER_TYPE}) {
      addTypes(elementType, inputTypes);
      addTypes(GenericClassType.forClass(ArrayList.class).instantiate(elementType), inputTypes);
    }
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation copy =
        TypedOperation.forMethod(Collections.class.getMethod("copy", List.class, List.class));

    int instantiated = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(copy);
      if (operation == null) {
        continue;
      }
      instantiated++;
      ReferenceType destElementType = typeArgument(operation.getInputTypes().get(0), 0);
      ReferenceType srcElementType = typeArgument(operation.getInputTypes().get(1), 0);
      assertTrue(
          "ill-typed instantiation " + operation,
          srcElementType.isSubtypeOfOrEqualTo(destElementType));
    }
    assertTrue("no instantiation of " + copy, instantiated > 0);
  }

  /**
   * Tests that the types chosen for two wildcards whose bounds contain the same type variable are
   * consistent, when the operation's declaring type is generic. {@code <U> Comparator<T>
   * thenComparing(Function<? super T, ? extends U>, Comparator<? super U>)} must not be
   * instantiated with a {@code Function<String, Integer>} and a {@code Comparator<String>}.
   */
  @Test
  public void testTypeVariableInWildcardBoundsOfGenericClass()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    GenericClassType comparatorType = GenericClassType.forClass(Comparator.class);
    GenericClassType functionType = GenericClassType.forClass(Function.class);
    for (ClassOrInterfaceType elementType :
        new ClassOrInterfaceType[] {JavaTypes.STRING_TYPE, INTEGER_TYPE}) {
      addTypes(elementType, inputTypes);
      addTypes(comparatorType.instantiate(elementType), inputTypes);
      addTypes(functionType.instantiate(elementType, elementType), inputTypes);
    }
    addTypes(functionType.instantiate(JavaTypes.STRING_TYPE, INTEGER_TYPE), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation thenComparing =
        TypedOperation.forMethod(
            Comparator.class.getMethod("thenComparing", Function.class, Comparator.class));

    int instantiated = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(thenComparing);
      if (operation == null) {
        continue;
      }
      instantiated++;
      // The input types are the receiver, the key extractor, and the key comparator.
      ReferenceType receiverElementType = typeArgument(operation.getInputTypes().get(0), 0);
      ReferenceType extractorInputType = typeArgument(operation.getInputTypes().get(1), 0);
      ReferenceType keyType = typeArgument(operation.getInputTypes().get(1), 1);
      ReferenceType comparedType = typeArgument(operation.getInputTypes().get(2), 0);
      assertTrue(
          "ill-typed instantiation " + operation,
          receiverElementType.isSubtypeOfOrEqualTo(extractorInputType));
      assertTrue(
          "ill-typed instantiation " + operation, keyType.isSubtypeOfOrEqualTo(comparedType));
    }
    assertTrue("no instantiation of " + thenComparing, instantiated > 0);
  }

  /** A field of type {@code Comparator<? super String>}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  private static Comparator<? super String> superStringComparator;

  /**
   * Tests that an instantiation contains no capture variable. Capture conversion turns {@code new
   * TreeMap<K, V>(Comparator<? super K>)} into an operation whose parameter type is {@code
   * Comparator<CaptureN>}. An input type {@code Comparator<? super String>} must not instantiate
   * that parameter type, because the result would declare a variable of type {@code
   * Comparator<CaptureN>}, which cannot be written in Java source code.
   */
  @Test
  public void testWildcardInputTypeDoesNotInstantiateCaptureVariable()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(INTEGER_TYPE, inputTypes);
    addTypes(
        GenericClassType.forClass(TreeMap.class).instantiate(JavaTypes.STRING_TYPE, INTEGER_TYPE),
        inputTypes);
    addTypes(fieldType("superStringComparator"), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation constructor =
        TypedOperation.forConstructor(TreeMap.class.getConstructor(Comparator.class));

    int instantiated = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(constructor);
      if (operation == null) {
        continue;
      }
      instantiated++;
      assertFalse(
          "capture variable in instantiation " + operation,
          operation.getInputTypes().hasCaptureVariable()
              || operation.getOutputType().hasCaptureVariable());
    }
    assertTrue("no instantiation of " + constructor, instantiated > 0);
  }

  /**
   * Returns the type of the given field of this class.
   *
   * @param fieldName a field name of this class
   * @return the type of the field
   * @throws NoSuchFieldException if this class has no such field
   */
  private static ClassOrInterfaceType fieldType(String fieldName) throws NoSuchFieldException {
    return (ClassOrInterfaceType)
        Type.forType(TypeInstantiatorTest.class.getDeclaredField(fieldName).getGenericType());
  }

  /**
   * A generic class with a non-generic member class.
   *
   * @param <T> the type parameter
   */
  public static class Outer<T> {
    /** A non-generic member class of a generic class. */
    public class A {}

    /**
     * A method whose parameter type is a member class of the declaring type.
     *
     * @param a an {@code A}
     */
    public void take(A a) {}
  }

  /**
   * A method whose parameter type is a member class of a type with a wildcard.
   *
   * @param a an {@code A}
   */
  public static void takeWildcard(Outer<?>.A a) {}

  /**
   * A generic method whose parameter type is a member class of a generic type.
   *
   * @param <S> the type argument of the enclosing type of the parameter type
   * @param a an {@code A}
   */
  public static <S> void takeGeneric(Outer<S>.A a) {}

  /** A field of type {@code Outer<String>.A}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  private static Outer<String>.A stringA;

  /** A field of type {@code Outer<?>.A}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  private static Outer<?>.A wildcardA;

  /** A field of type {@code Outer<Integer>.A}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private static Outer<Integer>.A integerA;

  /**
   * Tests instantiating a method whose parameter type is a member class of the declaring type.
   * {@code Outer<T>.take(A)} is instantiated as {@code Outer<String>.take(Outer<String>.A)}.
   */
  @Test
  public void testMemberClassOfDeclaringType()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    ClassOrInterfaceType stringAType = fieldType("stringA");
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(GenericClassType.forClass(Outer.class).instantiate(JavaTypes.STRING_TYPE), inputTypes);
    addTypes(stringAType, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation take =
        TypedOperation.forMethod(Outer.class.getMethod("take", Outer.A.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(take);
      assertNotNull("no instantiation of " + take, operation);
      assertEquals(stringAType, operation.getInputTypes().get(1));
    }
  }

  /**
   * Tests instantiating a method whose parameter type is a member class of a type with a wildcard.
   * The input type {@code Outer<?>.A} matches the parameter type of {@code
   * takeWildcard(Outer<?>.A)}.
   */
  @Test
  public void testMemberClassOfWildcardType()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    ClassOrInterfaceType wildcardAType = fieldType("wildcardA");
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(wildcardAType, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation takeWildcard =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getMethod("takeWildcard", Outer.A.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(takeWildcard);
      assertNotNull("no instantiation of " + takeWildcard, operation);
      assertEquals(wildcardAType, operation.getInputTypes().get(0));
    }
  }

  /**
   * Tests instantiating a generic method whose parameter type is a member class of a generic type.
   * The input type {@code Outer<String>.A} instantiates {@code <S> takeGeneric(Outer<S>.A)} as
   * {@code takeGeneric(Outer<String>.A)}.
   */
  @Test
  public void testMemberClassOfGenericType()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    ClassOrInterfaceType stringAType = fieldType("stringA");
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(stringAType, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation takeGeneric =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getMethod("takeGeneric", Outer.A.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(takeGeneric);
      assertNotNull("no instantiation of " + takeGeneric, operation);
      assertEquals(stringAType, operation.getInputTypes().get(0));
    }
  }

  /**
   * A generic method whose return type is a member class of a parameterized type.
   *
   * @param <S> a type parameter that occurs only in the parameter type
   * @param s an object
   * @return null
   */
  public static <S> @Nullable Outer<String>.A makeStringA(S s) {
    return null;
  }

  /**
   * Tests instantiating a generic method whose return type, {@code Outer<String>.A}, is assignable
   * to the goal type {@code Outer<?>.A}, though no substitution makes it equal to the goal type.
   * The method's return type is not assignable to {@code Outer<Integer>.A}, so no instantiation of
   * the method has that goal type.
   */
  @Test
  public void testMemberClassOutputTypeAssignableToWildcardGoal()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    ClassOrInterfaceType wildcardAType = fieldType("wildcardA");
    ClassOrInterfaceType stringAType = fieldType("stringA");
    ClassOrInterfaceType integerAType = fieldType("integerA");
    // The conversions keep the enclosing types, which distinguish the types.
    assertNotEquals(wildcardAType, stringAType);
    assertNotEquals(integerAType, stringAType);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation makeStringA =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getMethod("makeStringA", Object.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(makeStringA, wildcardAType);
      assertNotNull("no instantiation of " + makeStringA, operation);
      assertEquals(stringAType, operation.getOutputType());
      assertNull(instantiator.instantiate(makeStringA, integerAType));
    }
  }

  /**
   * A generic method whose return type is a parameterized type of the class of its parameter type.
   *
   * @param <T> the element type
   * @param list a list
   * @return {@code list}
   */
  public static <T> List<T> copyOf(List<T> list) {
    return list;
  }

  /** A field of type {@code List<? extends Number>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private static List<? extends Number> numberWildcardList;

  /** A field of type {@code List<? extends CharSequence>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private static List<? extends CharSequence> charSequenceWildcardList;

  /**
   * Tests instantiating a generic method for a goal type with a wildcard. No substitution makes the
   * return type {@code List<T>} of {@code <T> List<T> copyOf(List<T>)} equal to {@code List<?
   * extends Number>}, and {@code List<T>} is not assignable to it, but the instantiation {@code
   * List<Integer> copyOf(List<Integer>)} is. No instantiation of the method is assignable to {@code
   * List<? extends CharSequence>}, because the only list in the input types is {@code
   * List<Integer>}.
   */
  @Test
  public void testOutputTypeInstantiationAssignableToWildcardGoal()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    ClassOrInterfaceType numberWildcardListType = fieldType("numberWildcardList");
    ClassOrInterfaceType charSequenceWildcardListType = fieldType("charSequenceWildcardList");
    InstantiatedType integerListType =
        GenericClassType.forClass(List.class).instantiate(INTEGER_TYPE);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(integerListType, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation copyOf =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getMethod("copyOf", List.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(copyOf, numberWildcardListType);
      assertNotNull("no instantiation of " + copyOf, operation);
      assertEquals(integerListType, operation.getOutputType());
      assertNull(instantiator.instantiate(copyOf, charSequenceWildcardListType));
    }
  }

  /**
   * Tests instantiating a generic method for a goal type with a wildcard when several input types
   * could instantiate the method. For {@code <T> List<T> copyOf(List<T>)} and the input types
   * {@code List<Integer>} and {@code List<String>}, each instantiation for the goal type {@code
   * List<? extends Number>} chooses {@code Integer} for {@code T}, never {@code String}, and each
   * instantiation for the goal type {@code List<? extends CharSequence>} chooses {@code String}.
   */
  @Test
  public void testWildcardGoalChoosesAssignableInstantiation()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    ClassOrInterfaceType numberWildcardListType = fieldType("numberWildcardList");
    ClassOrInterfaceType charSequenceWildcardListType = fieldType("charSequenceWildcardList");
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType integerListType = listType.instantiate(INTEGER_TYPE);
    InstantiatedType stringListType = listType.instantiate(JavaTypes.STRING_TYPE);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(integerListType, inputTypes);
    addTypes(stringListType, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation copyOf =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getMethod("copyOf", List.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation numberOperation =
          instantiator.instantiate(copyOf, numberWildcardListType);
      assertNotNull(
          "no instantiation of " + copyOf + " for " + numberWildcardListType, numberOperation);
      assertEquals(integerListType, numberOperation.getOutputType());
      TypedClassOperation charSequenceOperation =
          instantiator.instantiate(copyOf, charSequenceWildcardListType);
      assertNotNull(
          "no instantiation of " + copyOf + " for " + charSequenceWildcardListType,
          charSequenceOperation);
      assertEquals(stringListType, charSequenceOperation.getOutputType());
    }
  }

  /**
   * Tests that an input type with a wildcard matches a parameter type with the same wildcard. The
   * parameter type of {@code new TreeMap<String, Integer>(Comparator<? super K>)} is {@code
   * Comparator<? super String>}, and so is the only comparator input type.
   */
  @Test
  public void testWildcardInputTypeMatchesWildcardParameterType()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    ClassOrInterfaceType superStringComparatorType = fieldType("superStringComparator");
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(superStringComparatorType, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation constructor =
        TypedOperation.forConstructor(TreeMap.class.getConstructor(Comparator.class));

    int instantiated = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(constructor);
      if (operation == null) {
        continue;
      }
      instantiated++;
      assertEquals(superStringComparatorType, operation.getInputTypes().get(0));
    }
    assertTrue("no instantiation of " + constructor, instantiated > 0);
  }

  /**
   * A method whose parameter type has a wildcard and no type variable.
   *
   * @param comparator a comparator
   */
  public static void useSuperStringComparator(Comparator<? super String> comparator) {}

  /**
   * Tests that an input type with a wildcard matches a parameter type with the same wildcard, in a
   * method with no type parameters. After capture conversion, the parameter type of {@code
   * useSuperStringComparator(Comparator<? super String>)} is {@code Comparator<CaptureN>}.
   */
  @Test
  public void testWildcardInputTypeMatchesNonGenericWildcardParameterType()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    ClassOrInterfaceType superStringComparatorType = fieldType("superStringComparator");
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(superStringComparatorType, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation method =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getMethod("useSuperStringComparator", Comparator.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(method);
      assertNotNull("no instantiation of " + method, operation);
      assertEquals(superStringComparatorType, operation.getInputTypes().get(0));
    }
  }

  /**
   * Tests that an input type with a wildcard instantiates a type variable in the bound of a
   * wildcard in a parameter type. The input type {@code Comparator<? super String>} instantiates
   * {@code <T> void sort(T[], Comparator<? super T>)} as {@code sort(String[], Comparator<? super
   * String>)}.
   */
  @Test
  public void testWildcardInputTypeInstantiatesTypeVariableInWildcardBound()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    ClassOrInterfaceType superStringComparatorType = fieldType("superStringComparator");
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(superStringComparatorType, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation sort =
        TypedOperation.forMethod(Arrays.class.getMethod("sort", Object[].class, Comparator.class));

    int instantiated = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(sort);
      if (operation == null) {
        continue;
      }
      instantiated++;
      assertEquals(
          ArrayType.ofComponentType(JavaTypes.STRING_TYPE), operation.getInputTypes().get(0));
      assertEquals(superStringComparatorType, operation.getInputTypes().get(1));
    }
    assertTrue("no instantiation of " + sort, instantiated > 0);
  }

  /** A map whose values are of the map's own type. */
  private static class Node extends HashMap<String, Node> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261025;
  }

  /**
   * A method whose type parameter {@code K} occurs only in the bound of another type parameter.
   *
   * @param <K> the key type of {@code V}
   * @param <V> the element type
   * @param list a list
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <K, V extends Map<K, V>> void kOnlyInBound(List<V> list) {}

  /**
   * Tests a type variable that occurs only in the bound of another type variable. In {@code <K, V
   * extends Map<K, V>> void kOnlyInBound(List<V> list)}, the bound of {@code V} mentions {@code K},
   * which occurs in no parameter type, so {@code K} is not instantiated when an input type is
   * matched to {@code List<V>}. Among the input types, only {@code List<Node>} has an element type
   * that is a {@code Map<K, V>} for some {@code K}.
   */
  @Test
  public void testBoundMentionsUninstantiatedVariable()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    ClassOrInterfaceType nodeType = ClassOrInterfaceType.forClass(Node.class);
    GenericClassType listType = GenericClassType.forClass(List.class);
    addTypes(
        GenericClassType.forClass(Collection.class)
            .instantiate(
                GenericClassType.forClass(Comparable.class).instantiate(JavaTypes.STRING_TYPE)),
        inputTypes);
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    for (ClassOrInterfaceType elementType :
        new ClassOrInterfaceType[] {
          JavaTypes.STRING_TYPE, INTEGER_TYPE, JavaTypes.OBJECT_TYPE, nodeType
        }) {
      addTypes(listType.instantiate(elementType), inputTypes);
    }
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation kOnlyInBound =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("kOnlyInBound", List.class));

    int instantiated = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(kOnlyInBound);
      if (operation == null) {
        continue;
      }
      instantiated++;
      assertEquals(nodeType, typeArgument(operation.getInputTypes().get(0), 0));
    }
    assertTrue("no instantiation of " + kOnlyInBound, instantiated > 0);

    // Even without String among the input types, String is a candidate for K, because it is a type
    // argument of HashMap<String, Node> and Map<String, Node>, supertypes of Node.
    Set<Type> inputTypesWithoutKey = new LinkedHashSet<>();
    addTypes(listType.instantiate(nodeType), inputTypesWithoutKey);
    TypeInstantiator instantiatorWithoutKey = new TypeInstantiator(inputTypesWithoutKey);
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiatorWithoutKey.instantiate(kOnlyInBound);
      assertNotNull("no instantiation of " + kOnlyInBound, operation);
      assertEquals(nodeType, typeArgument(operation.getInputTypes().get(0), 0));
    }

    // String is not a Map<K, String> for any K, so List<String> cannot instantiate List<V>.
    Set<Type> incompatibleInputTypes = new LinkedHashSet<>();
    addTypes(listType.instantiate(JavaTypes.STRING_TYPE), incompatibleInputTypes);
    TypeInstantiator incompatibleInstantiator = new TypeInstantiator(incompatibleInputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull("ill-typed instantiation", incompatibleInstantiator.instantiate(kOnlyInBound));
    }
  }

  /** A private key class, which a generated test might not be able to name. */
  private static class PrivateKey {}

  /** A map whose keys are of a private class and whose values are of the map's own type. */
  private static class PrivateKeyNode extends HashMap<PrivateKey, PrivateKeyNode> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261201;
  }

  /**
   * Tests that a non-public type argument of a supertype is a candidate for a type variable whose
   * type a generated test does not name. In {@code <K, V extends Map<K, V>> void
   * kOnlyInBound(List<V> list)}, {@code K} does not occur in the output type, so {@code
   * PrivateKey}, a type argument of {@code HashMap<PrivateKey, PrivateKeyNode>}, is a candidate for
   * it.
   */
  @Test
  public void testBoundMentionsUninstantiatedVariablePrivateKey()
      throws NoSuchMethodException, RandoopSpecificationError {
    ClassOrInterfaceType nodeType = ClassOrInterfaceType.forClass(PrivateKeyNode.class);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(GenericClassType.forClass(List.class).instantiate(nodeType), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation kOnlyInBound =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("kOnlyInBound", List.class));
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(kOnlyInBound);
      assertNotNull("no instantiation of " + kOnlyInBound, operation);
      assertEquals(nodeType, typeArgument(operation.getInputTypes().get(0), 0));
    }
  }

  /** An enum that is not an input type in {@link #testBoundVariableFromTypeArgument}. */
  private enum Color {
    /** The only constant. */
    RED
  }

  /**
   * A method whose type parameter {@code E} occurs only in the bounds of other type parameters.
   *
   * @param <E> an enum type
   * @param <T> the element type
   * @param list a list
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <E extends Enum<E>, T extends E> void consumeEnum(List<? super T> list) {}

  /**
   * Tests a type variable that occurs only in bounds, whose only possible type is a type argument
   * of an input type rather than an input type itself. {@code <E extends Enum<E>, T extends E> void
   * consumeEnum(List<? super T>)} can be instantiated with a {@code List<Color>}, by choosing
   * {@code Color} for {@code E} and {@code T}, though {@code Color} is not an input type.
   */
  @Test
  public void testBoundVariableFromTypeArgument()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    ClassOrInterfaceType colorType = ClassOrInterfaceType.forClass(Color.class);
    addTypes(GenericClassType.forClass(List.class).instantiate(colorType), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation consumeEnum =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("consumeEnum", List.class));

    int instantiated = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(consumeEnum);
      if (operation == null) {
        continue;
      }
      instantiated++;
      assertEquals(colorType, typeArgument(operation.getInputTypes().get(0), 0));
    }
    assertTrue("no instantiation of " + consumeEnum, instantiated > 0);
  }

  /**
   * Tests that each operation is instantiated when the input types allow only one choice. The tests
   * with several choices succeed if any one choice is instantiated, so they would not detect that a
   * valid choice is always rejected.
   */
  @Test
  public void testSingleValidChoice() throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation copy =
        TypedOperation.forMethod(Collections.class.getMethod("copy", List.class, List.class));
    for (ClassOrInterfaceType elementType :
        new ClassOrInterfaceType[] {JavaTypes.STRING_TYPE, INTEGER_TYPE}) {
      Set<Type> inputTypes = new LinkedHashSet<>();
      addTypes(elementType, inputTypes);
      addTypes(GenericClassType.forClass(ArrayList.class).instantiate(elementType), inputTypes);
      TypedClassOperation operation =
          assertSomeInstantiation(new TypeInstantiator(inputTypes), copy);
      Type listType = GenericClassType.forClass(List.class).instantiate(elementType);
      assertEquals(listType, operation.getInputTypes().get(0));
      assertEquals(listType, operation.getInputTypes().get(1));
    }

    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(
        GenericClassType.forClass(List.class)
            .instantiate(ClassOrInterfaceType.forClass(Node.class)),
        inputTypes);
    // The bound `V extends Map<K, V>` requires that K be String, since Node extends
    // HashMap<String, Node>.  The candidate types for K include the input types, such as String.
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    TypedClassOperation operation =
        assertSomeInstantiation(
            new TypeInstantiator(inputTypes),
            TypedOperation.forMethod(
                TypeInstantiatorTest.class.getDeclaredMethod("kOnlyInBound", List.class)));
    assertEquals(
        ClassOrInterfaceType.forClass(Node.class),
        typeArgument(operation.getInputTypes().get(0), 0));
  }

  /**
   * Returns the first instantiation of the given operation by the given instantiator in {@link
   * #ATTEMPTS} attempts, and fails if every attempt fails.
   *
   * @param instantiator a type instantiator
   * @param operation the operation to instantiate
   * @return the first instantiation of {@code operation}
   */
  private static TypedClassOperation assertSomeInstantiation(
      TypeInstantiator instantiator, TypedClassOperation operation) {
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation result = instantiator.instantiate(operation);
      if (result != null) {
        return result;
      }
    }
    throw new AssertionError("no instantiation of " + operation);
  }

  /** Declares fields whose types, and their supertypes, are the input types for the tests. */
  @SuppressWarnings("UnusedVariable") // the fields' types are used, via reflection
  private static class InputTypes {
    /** A collection of comparables. */
    Collection<Comparable<String>> comparableCollection;

    /** A string. */
    String string;

    /** A list of strings. */
    List<String> strings;

    /** A list of integers. */
    List<Integer> integers;

    /** A list of objects. */
    List<Object> objects;

    /** A list of nodes. */
    List<Node> nodes;
  }

  /**
   * A method in which only {@code T} is related to the bound of a capture variable.
   *
   * @param <T> the element type of {@code c}
   * @param <A> an unrelated type
   * @param <B> an unrelated type
   * @param <C> an unrelated type
   * @param <D> an unrelated type
   * @param c a collection
   * @param a an A
   * @param b a B
   * @param cc a C
   * @param d a D
   * @return a list
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <T, A, B, C, D> List<T> unrelatedVariables(
      Collection<? extends T> c, A a, B b, C cc, D d) {
    return null;
  }

  /**
   * A method in which {@code V} and {@code K} are related by a bound that mentions no instantiated
   * type variable, and the other type variables are unrelated.
   *
   * @param <K> a type parameter
   * @param <V> a type parameter bounded by {@code K}
   * @param <A> an unrelated type
   * @param <B> an unrelated type
   * @param <C> an unrelated type
   * @param <D> an unrelated type
   * @param k a K
   * @param v a V
   * @param a an A
   * @param b a B
   * @param c a C
   * @param d a D
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <K, V extends K, A, B, C, D> void relatedThenUnrelatedVariables(
      K k, V v, A a, B b, C c, D d) {}

  /**
   * A method in which the bound of the type of a parameter mentions the type variable of an earlier
   * parameter.
   *
   * @param <U> the element type of {@code list}
   * @param <T> the type of {@code t}
   * @param list a list
   * @param t a comparable
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <U, T extends Comparable<U>> void boundMentionsEarlierVariable(
      List<U> list, T t) {}

  /**
   * A method in which the bound of the return type mentions the type variable of a parameter.
   *
   * @param <U> the element type of {@code list}
   * @param <T> the return type
   * @param list a list
   * @return a comparable
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <U, T extends Comparable<U>> T returnBoundMentionsEarlierVariable(List<U> list) {
    return null;
  }

  /**
   * Returns the types of the fields of {@link InputTypes}, and all their supertypes.
   *
   * @return the types of the fields of {@link InputTypes}, and all their supertypes
   */
  private static Set<Type> inputTypes() {
    Set<Type> result = new LinkedHashSet<>();
    result.add(JavaTypes.OBJECT_TYPE);
    for (java.lang.reflect.Field f : InputTypes.class.getDeclaredFields()) {
      if (!f.isSynthetic()) {
        Type type = Type.forType(f.getGenericType());
        result.add(type);
        if (type instanceof ClassOrInterfaceType) {
          result.addAll(((ClassOrInterfaceType) type).getSupertypesInclusive());
        }
      }
    }
    return result;
  }

  /**
   * In {@code <T> Collection<T> unmodifiableCollection(Collection<? extends T> c)}, the element
   * type of the argument must be a subtype of {@code T}.
   */
  @Test
  public void testCaptureBoundRefersToTypeParameter() throws Exception {
    Method m = Collections.class.getMethod("unmodifiableCollection", Collection.class);
    TypedClassOperation operation = TypedOperation.forMethod(m);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes());
    int instantiations = 0;
    for (int i = 0; i < 100; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(operation);
      if (instantiated == null) {
        continue;
      }
      instantiations++;
      ReferenceType argElementType = typeArgument(instantiated.getInputTypes().get(0), 0);
      ReferenceType resultElementType = typeArgument(instantiated.getOutputType(), 0);
      assertTrue(
          "bad instantiation: " + instantiated,
          argElementType.isSubtypeOfOrEqualTo(resultElementType));
    }
    assertTrue("no instantiation found", instantiations > 0);
  }

  /**
   * A class in which only {@code T} and {@code U} are related by a bound.
   *
   * @param <T> a type parameter whose bound mentions {@code U}
   * @param <U> a type parameter that occurs in the bound of {@code T}
   * @param <A> an unrelated type
   * @param <B> an unrelated type
   * @param <C> an unrelated type
   * @param <D> an unrelated type
   */
  @SuppressWarnings("UnusedTypeParameter") // the type parameters are used via reflection
  static class UnrelatedClassVariables<T extends Comparable<U>, U, A, B, C, D> {
    /** Creates an object. */
    public UnrelatedClassVariables() {}
  }

  /**
   * Returns {@code Comparable<type>}.
   *
   * @param type a type
   * @return {@code Comparable<type>}
   */
  private static ReferenceType comparableOf(ReferenceType type) {
    return JavaTypes.COMPARABLE_TYPE.substitute(
        new Substitution(JavaTypes.COMPARABLE_TYPE.getTypeParameters(), type));
  }

  /**
   * In {@code UnrelatedClassVariables<T extends Comparable<U>, U, A, B, C, D>}, only {@code T} and
   * {@code U} are related by a bound. When the instantiator creates a new instantiation of the
   * class, it enumerates the instantiations of {@code T} and {@code U} together, and selects the
   * instantiations of the other variables once, independently, rather than enumerating every
   * combination of instantiations of all the variables.
   */
  @Test(timeout = 10000)
  public void testUnrelatedVariablesAreSelectedIndependently() throws Exception {
    List<TypeVariable> parameters =
        GenericClassType.forClass(UnrelatedClassVariables.class).getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable u = parameters.get(1);
    List<TypeVariable> independent = parameters.subList(2, parameters.size());
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes());

    // Among the input types, String and Comparable<String> are the subtypes of Comparable<U> for
    // some U, and U must be String for both.
    Set<List<ReferenceType>> expectedRelatedTypes = new HashSet<>();
    expectedRelatedTypes.add(Arrays.asList(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE));
    expectedRelatedTypes.add(
        Arrays.asList(comparableOf(JavaTypes.STRING_TYPE), JavaTypes.STRING_TYPE));

    // Only T and U enter the joint enumeration:  every substitution has the same types for the
    // independent variables, and a distinct pair of types for T and U.
    List<Substitution> substitutions =
        instantiator.extendingSubstitutions(parameters, Substitution.EMPTY);
    assertFalse("no substitution found", substitutions.isEmpty());
    Substitution first = substitutions.get(0);
    Set<List<ReferenceType>> relatedTypes = new HashSet<>();
    for (Substitution substitution : substitutions) {
      for (TypeVariable variable : independent) {
        assertNotNull(substitution.get(variable));
        assertEquals(first.get(variable), substitution.get(variable));
      }
      ReferenceType tType = substitution.get(t);
      ReferenceType uType = substitution.get(u);
      assertNotNull(tType);
      assertNotNull(uType);
      assertTrue(
          "bad substitution: " + substitution, tType.isSubtypeOfOrEqualTo(comparableOf(uType)));
      assertTrue(
          "duplicate types for T and U: " + substitution,
          relatedTypes.add(Arrays.asList(tType, uType)));
    }
    // The joint enumeration finds every pair of types for T and U, not just some valid pairs.
    assertEquals(expectedRelatedTypes, relatedTypes);

    TypedClassOperation constructor =
        TypedOperation.forConstructor(UnrelatedClassVariables.class.getDeclaredConstructor());
    int instantiations = 0;
    for (int i = 0; i < 100; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(constructor);
      if (instantiated == null) {
        continue;
      }
      instantiations++;
      ReferenceType tType = typeArgument(instantiated.getOutputType(), 0);
      ReferenceType uType = typeArgument(instantiated.getOutputType(), 1);
      assertTrue(
          "bad instantiation: " + instantiated, tType.isSubtypeOfOrEqualTo(comparableOf(uType)));
      assertTrue(
          "unexpected instantiation: " + instantiated,
          expectedRelatedTypes.contains(Arrays.asList(tType, uType)));
    }
    assertTrue("no instantiation found", instantiations > 0);
  }

  /**
   * In {@code <T, A, B, C, D> List<T> unrelatedVariables(Collection<? extends T> c, A a, B b, C cc,
   * D d)}, only {@code T} is related to the bound of the capture variable. This is a smoke test for
   * a method with many independent type variables: the candidate types for {@code T} are filtered
   * by the bound of the capture variable before the search for an instantiation starts, so every
   * combination of candidate types satisfies the bounds.
   */
  @Test(timeout = 10000)
  public void testUnrelatedMethodVariables() throws Exception {
    Method m =
        TypeInstantiatorTest.class.getDeclaredMethod(
            "unrelatedVariables",
            Collection.class,
            Object.class,
            Object.class,
            Object.class,
            Object.class);
    TypedClassOperation operation = TypedOperation.forMethod(m);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes());
    int instantiations = 0;
    for (int i = 0; i < 100; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(operation);
      if (instantiated == null) {
        continue;
      }
      instantiations++;
      ReferenceType argElementType = typeArgument(instantiated.getInputTypes().get(0), 0);
      ReferenceType resultElementType = typeArgument(instantiated.getOutputType(), 0);
      assertTrue(
          "bad instantiation: " + instantiated,
          argElementType.isSubtypeOfOrEqualTo(resultElementType));
    }
    assertTrue("no instantiation found", instantiations > 0);
  }

  /**
   * In {@code <K, V extends K, A, B, C, D> void relatedThenUnrelatedVariables(K k, V v, A a, B b, C
   * c, D d)}, no type variable is instantiated before the search for an instantiation of the
   * method's type variables, which instantiates {@code K} and {@code V} first. Most pairs of
   * candidate types for {@code K} and {@code V} violate the bound of {@code V}. The search abandons
   * each such pair without trying the combinations of candidate types for {@code A} through {@code
   * D}, which are more numerous than the number of partial substitutions that the search checks. So
   * the search always succeeds.
   *
   * <p>The search tries the candidate types in a random order, so in most of the attempts below,
   * the first pair that it tries violates the bound of {@code V}. A search that did not abandon
   * that pair would check combinations of candidate types for {@code A} through {@code D} until it
   * reached its limit on checked substitutions, and would return null, which the test rejects.
   */
  @Test
  public void testSearchAbandonsPartialSubstitutionThatViolatesBound() throws Exception {
    Method m =
        TypeInstantiatorTest.class.getDeclaredMethod(
            "relatedThenUnrelatedVariables",
            Object.class,
            Object.class,
            Object.class,
            Object.class,
            Object.class,
            Object.class);
    TypedClassOperation operation = TypedOperation.forMethod(m);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes());
    for (int i = 0; i < 100; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(operation);
      assertNotNull("no instantiation found", instantiated);
      ReferenceType kType = (ReferenceType) instantiated.getInputTypes().get(0);
      ReferenceType vType = (ReferenceType) instantiated.getInputTypes().get(1);
      assertTrue("bad instantiation: " + instantiated, vType.isSubtypeOfOrEqualTo(kType));
    }
  }

  /**
   * In {@code <U, T extends Comparable<U>> void boundMentionsEarlierVariable(List<U> list, T t)},
   * {@code U} is instantiated by the type of {@code list}, and the bound of {@code T} mentions
   * {@code U}.
   */
  @Test
  public void testBoundMentionsEarlierVariable() throws Exception {
    Method m =
        TypeInstantiatorTest.class.getDeclaredMethod(
            "boundMentionsEarlierVariable", List.class, Comparable.class);
    TypedClassOperation operation = TypedOperation.forMethod(m);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes());
    int instantiations = 0;
    for (int i = 0; i < 100; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(operation);
      if (instantiated == null) {
        continue;
      }
      instantiations++;
      ReferenceType elementType = typeArgument(instantiated.getInputTypes().get(0), 0);
      ReferenceType comparableType = (ReferenceType) instantiated.getInputTypes().get(1);
      assertTrue(
          "bad instantiation: " + instantiated,
          comparableType.isSubtypeOfOrEqualTo(
              JavaTypes.COMPARABLE_TYPE.substitute(
                  new Substitution(JavaTypes.COMPARABLE_TYPE.getTypeParameters(), elementType))));
    }
    assertTrue("no instantiation found", instantiations > 0);
  }

  /**
   * In {@code <U, T extends Comparable<U>> T returnBoundMentionsEarlierVariable(List<U> list)},
   * {@code U} is instantiated by the type of {@code list}, and the bound of the return type {@code
   * T} mentions {@code U}.
   */
  @Test
  public void testReturnBoundMentionsEarlierVariable() throws Exception {
    Method m =
        TypeInstantiatorTest.class.getDeclaredMethod(
            "returnBoundMentionsEarlierVariable", List.class);
    TypedClassOperation operation = TypedOperation.forMethod(m);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes());
    int instantiations = 0;
    for (int i = 0; i < 100; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(operation);
      if (instantiated == null) {
        continue;
      }
      instantiations++;
      ReferenceType elementType = typeArgument(instantiated.getInputTypes().get(0), 0);
      ReferenceType comparableType = (ReferenceType) instantiated.getOutputType();
      assertTrue(
          "bad instantiation: " + instantiated,
          comparableType.isSubtypeOfOrEqualTo(
              JavaTypes.COMPARABLE_TYPE.substitute(
                  new Substitution(JavaTypes.COMPARABLE_TYPE.getTypeParameters(), elementType))));
    }
    assertTrue("no instantiation found", instantiations > 0);
  }

  /**
   * A method whose parameter type has a wildcard whose lower bound is a bounded type parameter.
   *
   * @param <T> the element type
   * @param list a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Number> void consume(List<? super T> list) {}

  /**
   * Tests a wildcard whose lower bound is a type variable that is not yet instantiated when the
   * parameter type is matched. {@code <T extends Number> void consume(List<? super T>)} can be
   * instantiated with a {@code List<Object>}, by choosing {@code Number} for {@code T}, though
   * {@code Object} cannot instantiate {@code T}.
   */
  @Test
  public void testWildcardLowerBoundUninstantiatedVariable()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(INTEGER_TYPE, inputTypes);
    addTypes(GenericClassType.forClass(List.class).instantiate(JavaTypes.OBJECT_TYPE), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation consume =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("consume", List.class));

    int instantiated = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(consume);
      if (operation == null) {
        continue;
      }
      instantiated++;
      assertEquals(JavaTypes.OBJECT_TYPE, typeArgument(operation.getInputTypes().get(0), 0));
    }
    assertTrue("no instantiation of " + consume, instantiated > 0);
  }

  /**
   * A method whose type parameter {@code T} occurs only, and twice, in the bound of another type
   * parameter.
   *
   * @param <S> the element type
   * @param <T> the key and value type of {@code S}
   * @param list a list
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <S extends Map<T, T>, T> void repeatedInBound(List<S> list) {}

  /**
   * Tests that the occurrences of a type variable that occurs only in the bound of another type
   * variable are instantiated consistently. In {@code <S extends Map<T, T>, T> void
   * repeatedInBound(List<S> list)}, {@code S} must not be instantiated as {@code HashMap<String,
   * Integer>}, for which no single type for {@code T} satisfies the bound.
   */
  @Test
  public void testBoundRepeatsUninstantiatedVariable()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    GenericClassType listType = GenericClassType.forClass(List.class);
    GenericClassType hashMapType = GenericClassType.forClass(HashMap.class);
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(INTEGER_TYPE, inputTypes);
    InstantiatedType consistentMap =
        hashMapType.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    InstantiatedType inconsistentMap = hashMapType.instantiate(JavaTypes.STRING_TYPE, INTEGER_TYPE);
    addTypes(listType.instantiate(inconsistentMap), inputTypes);
    addTypes(listType.instantiate(consistentMap), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation repeatedInBound =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("repeatedInBound", List.class));

    int instantiated = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(repeatedInBound);
      if (operation == null) {
        continue;
      }
      instantiated++;
      assertEquals(consistentMap, typeArgument(operation.getInputTypes().get(0), 0));
    }
    assertTrue("no instantiation of " + repeatedInBound, instantiated > 0);
  }

  /**
   * A generic class with a bounded type parameter and a static factory of its member class.
   *
   * @param <T> the type parameter
   */
  public static class BoundedMemberOuter<T extends Number> {
    /** A member class whose type arguments are those of its enclosing type. */
    public class Inner {}

    /**
     * Returns null.
     *
     * @param <X> the type argument of the enclosing type of the result
     * @param <U> the type of the argument
     * @param ignored an argument
     * @return null
     */
    public static <X extends Number, U> BoundedMemberOuter<X>.@Nullable Inner make(U ignored) {
      return null;
    }
  }

  /** A field whose type is a member class of {@code BoundedMemberOuter<Integer>}. */
  public BoundedMemberOuter<Integer>.@Nullable Inner integerBoundedInner;

  /**
   * Tests that the goal type supplies the type arguments of the declaring class of a static factory
   * of a member class that declares no type parameters. The input types contain no type within the
   * bound of the type parameter of the declaring class.
   */
  @Test
  public void testInstantiateStaticFactoryInBoundedDeclaringClass() throws Exception {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.OBJECT_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation make =
        TypedOperation.forMethod(BoundedMemberOuter.class.getMethod("make", Object.class));
    Type integerInnerType =
        Type.forType(TypeInstantiatorTest.class.getField("integerBoundedInner").getGenericType());
    TypedClassOperation operation = instantiator.instantiate(make, integerInnerType);
    assertNotNull(operation);
    assertEquals(integerInnerType, operation.getOutputType());
  }

  /**
   * A generic class with a bounded type parameter and a static factory of a member class of its
   * member class.
   *
   * @param <T> the type parameter
   */
  public static class BoundedDeepOuter<T extends Number> {
    /** A member class that declares no type parameters. */
    public class Middle {
      /** A member class whose type arguments are those of the enclosing type of its owner. */
      public class Deep {}
    }

    /**
     * Returns null.
     *
     * @param <X> the type argument of the outermost enclosing type of the result
     * @param <U> the type of the argument
     * @param ignored an argument
     * @return null
     */
    public static <X extends Number, U> BoundedDeepOuter<X>.Middle.@Nullable Deep make(U ignored) {
      return null;
    }
  }

  /**
   * A field whose type is a member class of a member class of {@code BoundedDeepOuter<Integer>}.
   */
  public BoundedDeepOuter<Integer>.Middle.@Nullable Deep integerBoundedDeep;

  /**
   * Tests that the goal type supplies the type arguments of the declaring class of a static factory
   * of a member class, when the enclosing type whose class declares the factory is two levels out
   * from the goal type. The input types contain no type within the bound of the type parameter of
   * the declaring class.
   */
  @Test
  public void testInstantiateStaticFactoryInBoundedOuterDeclaringClass() throws Exception {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.OBJECT_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation make =
        TypedOperation.forMethod(BoundedDeepOuter.class.getMethod("make", Object.class));
    Type integerDeepType =
        Type.forType(TypeInstantiatorTest.class.getField("integerBoundedDeep").getGenericType());
    TypedClassOperation operation = instantiator.instantiate(make, integerDeepType);
    assertNotNull(operation);
    assertEquals(integerDeepType, operation.getOutputType());
  }

  /**
   * A method whose second parameter type has a wildcard whose lower bound is the type variable of
   * the first parameter type.
   *
   * @param <T> the element type
   * @param list a list
   * @param comparator a comparator
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <T extends Number> void numberAndComparator(
      List<T> list, Comparator<? super T> comparator) {}

  /**
   * Tests that matching an input type to a parameter type uses the types already chosen for the
   * earlier parameter types. In {@code <T extends Number> void numberAndComparator(List<T>,
   * Comparator<? super T>)}, once {@code T} is {@code Integer}, {@code
   * Comparator<Comparable<Integer>>} instantiates the second parameter type, even though {@code
   * Comparable<Integer>} cannot instantiate {@code T}.
   */
  @Test
  public void testMatchUsesEarlierChoices()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    GenericClassType comparableType = GenericClassType.forClass(Comparable.class);
    InstantiatedType comparatorOfComparable =
        GenericClassType.forClass(Comparator.class)
            .instantiate(comparableType.instantiate(INTEGER_TYPE));
    addTypes(INTEGER_TYPE, inputTypes);
    addTypes(GenericClassType.forClass(List.class).instantiate(INTEGER_TYPE), inputTypes);
    addTypes(comparatorOfComparable, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation numberAndComparator =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod(
                "numberAndComparator", List.class, Comparator.class));

    int instantiated = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(numberAndComparator);
      if (operation == null) {
        continue;
      }
      instantiated++;
      assertEquals(INTEGER_TYPE, typeArgument(operation.getInputTypes().get(0), 0));
      assertEquals(comparatorOfComparable, operation.getInputTypes().get(1));
    }
    assertTrue("no instantiation of " + numberAndComparator, instantiated > 0);
  }

  /**
   * A method whose return type mentions only a type variable whose bound mentions another type
   * variable.
   *
   * @param <T> the result element type
   * @param <U> the argument element type
   * @param list a list
   * @return a list
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <T extends Comparable<U>, U> List<T> comparableToElements(List<U> list) {
    return Collections.emptyList();
  }

  /**
   * Tests that instantiating an operation for a goal type checks the bounds of the type variables
   * that the goal type determines, once the type variables in those bounds are chosen. For the goal
   * type {@code List<String>}, {@code <T extends Comparable<U>, U> List<T>
   * comparableToElements(List<U>)} must not be instantiated with a {@code List<Integer>} argument,
   * because {@code String} is not a {@code Comparable<Integer>}.
   */
  @Test
  public void testGoalTypeChecksBoundsOfDeterminedVariables()
      throws NoSuchMethodException, RandoopSpecificationError {
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType listOfString = listType.instantiate(JavaTypes.STRING_TYPE);
    TypedClassOperation comparableToElements =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("comparableToElements", List.class));

    // With only List<Integer> as an argument, there is no instantiation.
    Set<Type> integerInputTypes = new LinkedHashSet<>();
    addTypes(INTEGER_TYPE, integerInputTypes);
    addTypes(listType.instantiate(INTEGER_TYPE), integerInputTypes);
    TypeInstantiator integerInstantiator = new TypeInstantiator(integerInputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(integerInstantiator.instantiate(comparableToElements, listOfString));
    }

    Set<Type> inputTypes = new LinkedHashSet<>(integerInputTypes);
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(listOfString, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(comparableToElements, listOfString);
      assertNotNull("no instantiation of " + comparableToElements, operation);
      assertEquals(listOfString, operation.getOutputType());
      assertEquals(listOfString, operation.getInputTypes().get(0));
    }
  }

  /**
   * A method in whose signature the type variable {@code U} occurs only in the bounds of other type
   * variables.
   *
   * @param <T> the key type
   * @param <S> the value type
   * @param <U> a type variable that occurs only in bounds
   * @return a map
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Comparable<U>, S extends Comparable<U>, U> Map<T, S> sharedBound() {
    return Collections.emptyMap();
  }

  /**
   * Tests that instantiating an operation for a goal type chooses a type for each type variable
   * that occurs only in bounds, even if the goal type determines the whole signature. For the goal
   * type {@code Map<String, Integer>}, {@code <T extends Comparable<U>, S extends Comparable<U>, U>
   * Map<T, S> sharedBound()} has no instantiation, because no {@code U} makes both {@code String}
   * and {@code Integer} a {@code Comparable<U>}.
   */
  @Test
  public void testGoalTypeChecksVariablesOnlyInBounds()
      throws NoSuchMethodException, RandoopSpecificationError {
    GenericClassType mapType = GenericClassType.forClass(Map.class);
    TypedClassOperation sharedBound =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("sharedBound"));

    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(INTEGER_TYPE, inputTypes);
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);

    InstantiatedType stringToInteger = mapType.instantiate(JavaTypes.STRING_TYPE, INTEGER_TYPE);
    InstantiatedType stringToString =
        mapType.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(instantiator.instantiate(sharedBound, stringToInteger));
      TypedClassOperation operation = instantiator.instantiate(sharedBound, stringToString);
      assertNotNull(operation);
      assertEquals(stringToString, operation.getOutputType());
    }
  }

  /** A class that is comparable to strings. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class Ranked implements Comparable<String> {
    @Override
    public int compareTo(String other) {
      return 0;
    }
  }

  /** Another class that is comparable to strings. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class RankedToo implements Comparable<String> {
    @Override
    public int compareTo(String other) {
      return 0;
    }
  }

  /**
   * A method whose return type mentions only a type variable whose bound mentions another type
   * variable, which occurs nowhere else.
   *
   * @param <T> the result element type
   * @param <U> the type that the elements are comparable to
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Comparable<U>, U> List<T> comparableList() {
    return Collections.emptyList();
  }

  /**
   * Tests that instantiating an operation for a goal type derives the type of a type variable that
   * occurs only in bounds from the types that the goal type determines, even if it is not an input
   * type. For the goal type {@code List<Ranked>}, {@code <T extends Comparable<U>, U> List<T>
   * comparableList()} is instantiated with {@code String} for {@code U}, because {@code Ranked} is
   * a {@code Comparable<String>}. Incompatible shared bounds still have no instantiation.
   */
  @Test
  public void testGoalTypeImpliesVariableOnlyInBounds()
      throws NoSuchMethodException, RandoopSpecificationError {
    ClassOrInterfaceType rankedType = ClassOrInterfaceType.forClass(Ranked.class);
    ClassOrInterfaceType rankedTooType = ClassOrInterfaceType.forClass(RankedToo.class);
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());

    TypedClassOperation comparableList =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("comparableList"));
    InstantiatedType listOfRanked = GenericClassType.forClass(List.class).instantiate(rankedType);

    TypedClassOperation sharedBound =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("sharedBound"));
    GenericClassType mapType = GenericClassType.forClass(Map.class);
    InstantiatedType rankedToRankedToo = mapType.instantiate(rankedType, rankedTooType);
    InstantiatedType rankedToInteger = mapType.instantiate(rankedType, INTEGER_TYPE);

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(comparableList, listOfRanked);
      assertNotNull(operation);
      assertEquals(listOfRanked, operation.getOutputType());

      operation = instantiator.instantiate(sharedBound, rankedToRankedToo);
      assertNotNull(operation);
      assertEquals(rankedToRankedToo, operation.getOutputType());

      // No U makes both Ranked and Integer a Comparable<U>.
      assertNull(instantiator.instantiate(sharedBound, rankedToInteger));
    }
  }

  /** A class that is comparable to strings, and to which {@link Top} is comparable. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  public static class Middle implements Comparable<String> {
    @Override
    public int compareTo(String other) {
      return 0;
    }
  }

  /** A class that is comparable to {@link Middle}. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class Top implements Comparable<Middle> {
    @Override
    public int compareTo(Middle other) {
      return 0;
    }
  }

  /**
   * A method whose return type mentions only a type variable whose bound mentions another type
   * variable, whose own bound mentions a third.
   *
   * @param <V> the type that {@code U} is comparable to
   * @param <U> the type that the elements are comparable to
   * @param <T> the result element type
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <V, U extends Comparable<V>, T extends Comparable<U>>
      List<T> chainedComparableList() {
    return Collections.emptyList();
  }

  /**
   * Tests that the types that the goal type implies propagate along a chain of bounds. For the goal
   * type {@code List<Top>}, {@code <V, U extends Comparable<V>, T extends Comparable<U>> List<T>
   * chainedComparableList()} is instantiated with {@code Middle} for {@code U}, because {@code Top}
   * is a {@code Comparable<Middle>}, and with {@code String} for {@code V}, because {@code Middle}
   * is a {@code Comparable<String>}. Neither is an input type.
   */
  @Test
  public void testGoalTypeImpliesVariablesThroughChainedBounds()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation chainedComparableList =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("chainedComparableList"));
    InstantiatedType listOfTop =
        GenericClassType.forClass(List.class).instantiate(ClassOrInterfaceType.forClass(Top.class));
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(chainedComparableList, listOfTop);
      assertNotNull(operation);
      assertEquals(listOfTop, operation.getOutputType());
    }
  }

  /** A private class, which a generated test cannot name. */
  private static class Hidden {}

  /** A class that is comparable to {@link Hidden}, and to which {@link HiddenTop} is comparable. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  public static class HiddenMiddle implements Comparable<Hidden> {
    @Override
    public int compareTo(Hidden other) {
      return 0;
    }
  }

  /** A class that is comparable to {@link HiddenMiddle}. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class HiddenTop implements Comparable<HiddenMiddle> {
    @Override
    public int compareTo(HiddenMiddle other) {
      return 0;
    }
  }

  /**
   * Tests that a type that a generated test cannot name propagates along a chain of bounds to a
   * type variable that occurs only in bounds, whose type the test does not name. For the goal type
   * {@code List<HiddenTop>}, {@code <V, U extends Comparable<V>, T extends Comparable<U>> List<T>
   * chainedComparableList()} is instantiated with {@code HiddenMiddle} for {@code U} and with the
   * private class {@code Hidden} for {@code V}.
   */
  @Test
  public void testUnnameableTypePropagatesThroughChainedBounds()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation chainedComparableList =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("chainedComparableList"));
    InstantiatedType listOfHiddenTop =
        GenericClassType.forClass(List.class)
            .instantiate(ClassOrInterfaceType.forClass(HiddenTop.class));
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation =
          instantiator.instantiate(chainedComparableList, listOfHiddenTop);
      assertNotNull(operation);
      assertEquals(listOfHiddenTop, operation.getOutputType());
    }
  }

  /**
   * A method whose type variables have bounds that form a cycle.
   *
   * @param <A> the key type
   * @param <B> the value type
   * @param <C> the type that {@code B} is comparable to
   * @return a map
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <A extends Comparable<B>, B extends Comparable<C>, C extends Comparable<A>>
      Map<A, B> cyclicComparableMap() {
    return Collections.emptyMap();
  }

  /**
   * A class that is comparable to a larger instantiation of itself, so a chain of bounds through it
   * implies ever larger types.
   *
   * @param <X> the type parameter
   */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  public static class Growing<X> implements Comparable<Growing<Growing<X>>> {
    @Override
    public int compareTo(Growing<Growing<X>> other) {
      return 0;
    }
  }

  /**
   * Tests that propagating candidate types along bounds that imply ever larger types terminates. No
   * types satisfy the bounds of {@code <A extends Comparable<B>, B extends Comparable<C>, C extends
   * Comparable<A>> Map<A, B> cyclicComparableMap()} when the only input type is {@code
   * Growing<Object>}, which implies {@code Growing<Growing<Object>>} for {@code B}, which implies a
   * larger type for {@code C}, which implies a larger type for {@code A}, and so on. The seed type
   * argument is {@code Object}, which is not comparable, so it cannot close the cycle as {@code
   * String} would, with {@code String} for each of {@code A}, {@code B}, and {@code C}.
   */
  @Test(timeout = 10000)
  public void testGrowingBoundWitnessesTerminate()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(
        GenericClassType.forClass(Growing.class).instantiate(JavaTypes.OBJECT_TYPE), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation cyclicComparableMap =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("cyclicComparableMap"));
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(instantiator.instantiate(cyclicComparableMap));
    }
  }

  /** A class that is comparable to integers. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class IntegerRanked implements Comparable<Integer> {
    @Override
    public int compareTo(Integer other) {
      return 0;
    }
  }

  /** A class that is comparable to doubles. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class DoubleRanked implements Comparable<Double> {
    @Override
    public int compareTo(Double other) {
      return 0;
    }
  }

  /**
   * A method whose return type mentions only type variables whose bounds mention type variables
   * that share an upper bound, which occurs nowhere else.
   *
   * @param <V> the common upper bound of {@code A} and {@code B}
   * @param <A> the type that the keys are comparable to
   * @param <B> the type that the values are comparable to
   * @param <T> the key type
   * @param <S> the value type
   * @return a map
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <
          V extends Number,
          A extends V,
          B extends V,
          T extends Comparable<A>,
          S extends Comparable<B>>
      Map<T, S> comparableToCommonUpperBound() {
    return Collections.emptyMap();
  }

  /**
   * Tests that a type that the goal type implies for a type variable implies supertypes of it for
   * the upper bound of that type variable. For the goal type {@code Map<IntegerRanked,
   * DoubleRanked>}, {@code <V extends Number, A extends V, B extends V, T extends Comparable<A>, S
   * extends Comparable<B>> Map<T, S> comparableToCommonUpperBound()} is instantiated with {@code
   * Integer} for {@code A}, {@code Double} for {@code B}, and {@code Number} for {@code V}. None of
   * them is an input type.
   */
  @Test
  public void testGoalTypeImpliesUpperBoundOfImpliedTypes()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation comparableToCommonUpperBound =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("comparableToCommonUpperBound"));
    InstantiatedType goalType =
        GenericClassType.forClass(Map.class)
            .instantiate(
                ClassOrInterfaceType.forClass(IntegerRanked.class),
                ClassOrInterfaceType.forClass(DoubleRanked.class));
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation =
          instantiator.instantiate(comparableToCommonUpperBound, goalType);
      assertNotNull(operation);
      assertEquals(goalType, operation.getOutputType());
    }
  }

  /** A class that is comparable to array lists of integers. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class IntegerListRanked implements Comparable<ArrayList<Integer>> {
    @Override
    public int compareTo(ArrayList<Integer> other) {
      return 0;
    }
  }

  /** A class that is comparable to array lists of strings. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class StringListRanked implements Comparable<ArrayList<String>> {
    @Override
    public int compareTo(ArrayList<String> other) {
      return 0;
    }
  }

  /**
   * A method whose return type mentions only type variables whose bounds mention type variables
   * that share an upper bound, which occurs nowhere else and whose own bound has no type variables.
   *
   * @param <V> the common upper bound of {@code A} and {@code B}
   * @param <A> the type that the keys are comparable to
   * @param <B> the type that the values are comparable to
   * @param <T> the key type
   * @param <S> the value type
   * @return a map
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <
          V extends List<?>,
          A extends V,
          B extends V,
          T extends Comparable<A>,
          S extends Comparable<B>>
      Map<T, S> comparableToCommonListBound() {
    return Collections.emptyMap();
  }

  /**
   * Tests that the declared upper bound of a type variable is a candidate for it when the types of
   * the type variables that it bounds are only provisional. For the goal type {@code
   * Map<IntegerListRanked, StringListRanked>}, {@code <V extends List<?>, A extends V, B extends V,
   * T extends Comparable<A>, S extends Comparable<B>> Map<T, S> comparableToCommonListBound()} is
   * instantiated with {@code ArrayList<Integer>} for {@code A}, {@code ArrayList<String>} for
   * {@code B}, and {@code List<?>} for {@code V}: no supertype of either array list type satisfies
   * both bounds.
   */
  @Test
  public void testGoalTypeImpliesDeclaredUpperBoundOfImpliedTypes()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation comparableToCommonListBound =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("comparableToCommonListBound"));
    InstantiatedType goalType =
        GenericClassType.forClass(Map.class)
            .instantiate(
                ClassOrInterfaceType.forClass(IntegerListRanked.class),
                ClassOrInterfaceType.forClass(StringListRanked.class));
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation =
          instantiator.instantiate(comparableToCommonListBound, goalType);
      assertNotNull(operation);
      assertEquals(goalType, operation.getOutputType());
    }
  }

  /** A class that a generated test cannot name. */
  private static class HiddenBase {}

  /** A public class whose superclass a generated test cannot name. */
  public static class VisibleLeaf extends HiddenBase {}

  /** A public class that is comparable to {@link VisibleLeaf}. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  public static class LeafRanked implements Comparable<VisibleLeaf> {
    @Override
    public int compareTo(VisibleLeaf other) {
      return 0;
    }
  }

  /**
   * A method whose output type is an upper bound of a type variable that the bound of the input
   * type mentions.
   *
   * @param <V> the output type
   * @param <A> the type that the input is comparable to
   * @param <T> the input type
   * @param ranked an input
   * @return null
   */
  @SuppressWarnings({
    "UnusedMethod", // used via reflection
    "PMD.UnusedPrivateMethod", // used via reflection
    "PMD.UnusedFormalParameter" // only the signature is used
  })
  private static <V, A extends V, T extends Comparable<A>> @Nullable V widenRanked(T ranked) {
    return null;
  }

  /**
   * Tests that a type that a generated test cannot name is not a candidate for a type variable that
   * is the upper bound of another type variable. For {@code <V, A extends V, T extends
   * Comparable<A>> V widenRanked(T)} and the input type {@code LeafRanked}, {@code A} can be {@code
   * VisibleLeaf}, so {@code V} can be {@code VisibleLeaf} or {@code Object}, but not the private
   * superclass {@code HiddenBase} of {@code VisibleLeaf}.
   */
  @Test
  public void testUpperBoundCandidatesAreNameable()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(ClassOrInterfaceType.forClass(LeafRanked.class), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation widenRanked =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("widenRanked", Comparable.class));
    ClassOrInterfaceType hiddenBase = ClassOrInterfaceType.forClass(HiddenBase.class);
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(widenRanked);
      assertNotNull(operation);
      assertFalse(operation.getOutputType().equals(hiddenBase));
    }
  }

  /** A class that is comparable to arrays of strings. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class ArrayRanked implements Comparable<String[]> {
    @Override
    public int compareTo(String[] other) {
      return 0;
    }
  }

  /**
   * A method whose return type mentions only a type variable whose bound mentions another type
   * variable as the component type of an array type, which occurs nowhere else.
   *
   * @param <T> the result element type
   * @param <U> the component type of the arrays that the elements are comparable to
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Comparable<U[]>, U> List<T> arrayComparableList() {
    return Collections.emptyList();
  }

  /**
   * Tests that instantiating an operation for a goal type derives the type of a type variable that
   * occurs only in bounds, as the component type of an array type. For the goal type {@code
   * List<ArrayRanked>}, {@code <T extends Comparable<U[]>, U> List<T> arrayComparableList()} is
   * instantiated with {@code String} for {@code U}, because {@code ArrayRanked} is a {@code
   * Comparable<String[]>}. For the goal type {@code List<Ranked>}, there is no instantiation,
   * because {@code String} is not an array type.
   */
  @Test
  public void testGoalTypeImpliesArrayComponentOnlyInBounds()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation arrayComparableList =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("arrayComparableList"));
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType listOfArrayRanked =
        listType.instantiate(ClassOrInterfaceType.forClass(ArrayRanked.class));
    InstantiatedType listOfRanked =
        listType.instantiate(ClassOrInterfaceType.forClass(Ranked.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation =
          instantiator.instantiate(arrayComparableList, listOfArrayRanked);
      assertNotNull(operation);
      assertEquals(listOfArrayRanked, operation.getOutputType());
      assertNull(instantiator.instantiate(arrayComparableList, listOfRanked));
    }
  }

  /** A serializable class that is comparable to strings. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class SerializableRanked implements Comparable<String>, Serializable {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261122;

    @Override
    public int compareTo(String other) {
      return 0;
    }
  }

  /**
   * A method whose return type mentions only a type variable with an intersection bound, one of
   * whose members mentions another type variable, which occurs nowhere else.
   *
   * @param <T> the result element type
   * @param <U> the type that the elements are comparable to
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Comparable<U> & Serializable, U> List<T> serializableComparableList() {
    return Collections.emptyList();
  }

  /**
   * Tests that instantiating an operation for a goal type derives the type of a type variable that
   * occurs only in a member of an intersection bound. For the goal type {@code
   * List<SerializableRanked>}, {@code <T extends Comparable<U> & Serializable, U> List<T>
   * serializableComparableList()} is instantiated with {@code String} for {@code U}. For the goal
   * type {@code List<Ranked>}, there is no instantiation, because {@code Ranked} is not {@code
   * Serializable}.
   */
  @Test
  public void testGoalTypeImpliesVariableInIntersectionBound()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation serializableComparableList =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("serializableComparableList"));
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType listOfSerializableRanked =
        listType.instantiate(ClassOrInterfaceType.forClass(SerializableRanked.class));
    InstantiatedType listOfRanked =
        listType.instantiate(ClassOrInterfaceType.forClass(Ranked.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation =
          instantiator.instantiate(serializableComparableList, listOfSerializableRanked);
      assertNotNull(operation);
      assertEquals(listOfSerializableRanked, operation.getOutputType());
      assertNull(instantiator.instantiate(serializableComparableList, listOfRanked));
    }
  }

  /** A serializable class that is comparable to lists of strings. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class SerializableListRanked implements Comparable<List<String>>, Serializable {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261123;

    @Override
    public int compareTo(List<String> other) {
      return 0;
    }
  }

  /**
   * A method whose return type mentions only a type variable with an intersection bound, one of
   * whose members mentions another type variable, nested in a type argument, which occurs nowhere
   * else.
   *
   * @param <T> the result element type
   * @param <U> the element type of the lists that the elements are comparable to
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Comparable<List<U>> & Serializable, U>
      List<T> serializableListComparableList() {
    return Collections.emptyList();
  }

  /**
   * Tests that instantiating an operation for a goal type infers the type of a type variable
   * through a member of an intersection bound, when that type is not among the types related to the
   * goal type. For the goal type {@code List<SerializableListRanked>}, {@code <T extends
   * Comparable<List<U>> & Serializable, U> List<T> serializableListComparableList()} is
   * instantiated with {@code String} for {@code U}. For the goal type {@code
   * List<SerializableRanked>}, there is no instantiation.
   */
  @Test
  public void testGoalTypeInfersVariableThroughIntersectionBound()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation serializableListComparableList =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("serializableListComparableList"));
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType listOfSerializableListRanked =
        listType.instantiate(ClassOrInterfaceType.forClass(SerializableListRanked.class));
    InstantiatedType listOfSerializableRanked =
        listType.instantiate(ClassOrInterfaceType.forClass(SerializableRanked.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation =
          instantiator.instantiate(serializableListComparableList, listOfSerializableListRanked);
      assertNotNull(operation);
      assertEquals(listOfSerializableListRanked, operation.getOutputType());
      // SerializableRanked is Comparable<String>, and String is not a List<U>.
      assertNull(
          instantiator.instantiate(serializableListComparableList, listOfSerializableRanked));
    }
  }

  /** A serializable class that is comparable to lists of strings and their subtypes. */
  @SuppressWarnings({
    "ComparableType", // comparable to another type, to test bounds
    "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests bounds, not equality or ordering
  })
  static class SerializableWildcardListRanked
      implements Comparable<List<? extends String>>, Serializable {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261130;

    @Override
    public int compareTo(List<? extends String> other) {
      return 0;
    }
  }

  /**
   * A method whose return type mentions only a type variable with an intersection bound, one of
   * whose members mentions another type variable, as the bound of a wildcard, which occurs nowhere
   * else.
   *
   * @param <T> the result element type
   * @param <U> the bound of the elements of the lists that the elements are comparable to
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Comparable<List<? extends U>> & Serializable, U>
      List<T> serializableWildcardListComparableList() {
    return Collections.emptyList();
  }

  /**
   * Tests that instantiating an operation for a goal type infers the type of a type variable from a
   * member of an intersection bound, when that type is not a type related to the goal type. For the
   * goal type {@code List<SerializableWildcardListRanked>}, {@code <T extends Comparable<List<?
   * extends U>> & Serializable, U> List<T> serializableWildcardListComparableList()} is
   * instantiated with {@code String} for {@code U}. The types related to {@code
   * SerializableWildcardListRanked} include {@code List<? extends String>} but not {@code String},
   * the bound of a wildcard; only matching the member {@code Comparable<List<? extends U>>} of the
   * bound of {@code T} with the supertype {@code Comparable<List<? extends String>>} yields it.
   *
   * <p>For the goal type {@code List<SerializableListRanked>}, there is no instantiation: {@code
   * SerializableListRanked} implements {@code Comparable<List<String>>}, and although {@code
   * List<String>} is a subtype of {@code List<? extends String>}, type arguments are invariant, so
   * {@code Comparable<List<String>>} is not {@code Comparable<List<? extends U>>} for any {@code
   * U}.
   */
  @Test
  public void testGoalTypeInfersWildcardBoundThroughIntersectionBound()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation operation =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("serializableWildcardListComparableList"));
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType goalType =
        listType.instantiate(ClassOrInterfaceType.forClass(SerializableWildcardListRanked.class));
    InstantiatedType listOfSerializableListRanked =
        listType.instantiate(ClassOrInterfaceType.forClass(SerializableListRanked.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation instance = instantiator.instantiate(operation, goalType);
      assertNotNull(instance);
      assertEquals(goalType, instance.getOutputType());
      assertNull(instantiator.instantiate(operation, listOfSerializableListRanked));
    }
  }

  /**
   * A method whose return type mentions only a type variable whose bound mentions another type
   * variable, nested in a type argument, which occurs nowhere else.
   *
   * @param <U> the element type of the lists that the elements are comparable to
   * @param <T> the result element type
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <U, T extends Comparable<List<U>>> List<T> listComparableList() {
    return Collections.emptyList();
  }

  /**
   * Tests that instantiating an operation for a goal type infers the type of a type variable from a
   * goal type argument that is itself an instantiation of the bound's generic class. For the goal
   * type {@code List<Comparable<List<String>>>}, {@code <U, T extends Comparable<List<U>>> List<T>
   * listComparableList()} is instantiated with {@code String} for {@code U}, even when there are no
   * input types.
   */
  @Test
  public void testGoalTypeArgumentOfBoundClassInfersVariable()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation listComparableList =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("listComparableList"));
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType goalType =
        listType.instantiate(
            GenericClassType.forClass(Comparable.class)
                .instantiate(listType.instantiate(JavaTypes.STRING_TYPE)));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(listComparableList, goalType);
      assertNotNull(operation);
      assertEquals(goalType, operation.getOutputType());
    }
  }

  /**
   * A method whose return type mentions only a type variable whose bound mentions two other type
   * variables, which occur nowhere else.
   *
   * @param <T> the result element type
   * @param <K> the key type of {@code T}
   * @param <V> the value type of {@code T}
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Map<K, V>, K, V> List<T> mapList() {
    return Collections.emptyList();
  }

  /**
   * Tests that instantiating an operation for a goal type derives the types of type variables that
   * occur only in a bound that mentions several of them. For the goal type {@code
   * List<HashMap<String, Integer>>}, {@code <T extends Map<K, V>, K, V> List<T> mapList()} is
   * instantiated with {@code String} for {@code K} and {@code Integer} for {@code V}, though
   * neither is an input type.
   */
  @Test
  public void testGoalTypeImpliesSeveralVariablesOnlyInBound()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation mapList =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("mapList"));
    InstantiatedType listOfMap =
        GenericClassType.forClass(List.class)
            .instantiate(
                GenericClassType.forClass(HashMap.class)
                    .instantiate(JavaTypes.STRING_TYPE, INTEGER_TYPE));
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(mapList, listOfMap);
      assertNotNull(operation);
      assertEquals(listOfMap, operation.getOutputType());
    }
  }

  /**
   * A generic class with an inner class that declares no type parameters.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  static class MemberOuter<T> {
    /** An inner class that declares no type parameters. */
    class Inner {}
  }

  /** A field whose type is a list of a member class of a parameterized type. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private static List<MemberOuter<String>.Inner> stringInnerList;

  /**
   * A method whose return type mentions only a type variable whose bound is a member class whose
   * enclosing type mentions another type variable.
   *
   * @param <U> the type argument of the enclosing type of the bound of {@code T}
   * @param <T> the element type
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <U, T extends MemberOuter<U>.Inner> List<T> memberClassBound() {
    return Collections.emptyList();
  }

  /**
   * Tests that instantiating an operation for a goal type derives a type variable that occurs only
   * in the enclosing type of a member-class bound. For the goal type {@code
   * List<MemberOuter<String>.Inner>}, {@code <U, T extends MemberOuter<U>.Inner> List<T>
   * memberClassBound()} is instantiated with {@code String} for {@code U}, though {@code String} is
   * not an input type.
   */
  @Test
  public void testGoalTypeImpliesVariableInMemberClassBound()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.OBJECT_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation memberClassBound =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("memberClassBound"));
    ReferenceType goalType =
        (ReferenceType)
            Type.forType(
                TypeInstantiatorTest.class.getDeclaredField("stringInnerList").getGenericType());

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(memberClassBound, goalType);
      assertNotNull(operation);
      assertEquals(goalType, operation.getOutputType());
    }
  }

  /** A field whose type is a list of a member class of a type whose type argument is an array. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private static List<MemberOuter<String[]>.Inner> stringArrayInnerList;

  /**
   * A method whose return type mentions only a type variable whose bound is a member class whose
   * enclosing type mentions an array of another type variable.
   *
   * @param <U> the component type of the type argument of the enclosing type of the bound of {@code
   *     T}
   * @param <T> the element type
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <U, T extends MemberOuter<U[]>.Inner> List<T> arrayMemberClassBound() {
    return Collections.emptyList();
  }

  /**
   * Like {@link #testGoalTypeImpliesVariableInMemberClassBound}, but the type variable occurs as an
   * array component in the enclosing type of the bound. For the goal type {@code
   * List<MemberOuter<String[]>.Inner>}, {@code <U, T extends MemberOuter<U[]>.Inner> List<T>
   * arrayMemberClassBound()} is instantiated with {@code String} for {@code U}. The types that
   * occur in the goal type include {@code String[]} but not, at the top level, {@code String}, so
   * matching the bound with the goal's element type must supply {@code String}.
   */
  @Test
  public void testGoalTypeImpliesArrayComponentInMemberClassBound()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.OBJECT_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation arrayMemberClassBound =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("arrayMemberClassBound"));
    ReferenceType goalType =
        (ReferenceType)
            Type.forType(
                TypeInstantiatorTest.class
                    .getDeclaredField("stringArrayInnerList")
                    .getGenericType());

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(arrayMemberClassBound, goalType);
      assertNotNull(operation);
      assertEquals(goalType, operation.getOutputType());
    }
  }

  /**
   * A method whose return type mentions only type variables that are bounded by another type
   * variable, which occurs nowhere else.
   *
   * @param <U> a type variable that occurs only in bounds
   * @param <T> the key type
   * @param <S> the value type
   * @return a map
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <U, T extends U, S extends U> Map<T, S> commonUpperBound() {
    return Collections.emptyMap();
  }

  /**
   * Tests that instantiating an operation for a goal type considers a common supertype of the types
   * that the goal type determines, for a type variable that is their upper bound. For the goal type
   * {@code Map<String, Integer>}, {@code <U, T extends U, S extends U> Map<T, S>
   * commonUpperBound()} is instantiated, with a common supertype such as {@code Object} for {@code
   * U}, even though there are no input types.
   */
  @Test
  public void testGoalTypeImpliesCommonUpperBound()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation commonUpperBound =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("commonUpperBound"));
    GenericClassType mapType = GenericClassType.forClass(Map.class);
    InstantiatedType stringToInteger = mapType.instantiate(JavaTypes.STRING_TYPE, INTEGER_TYPE);
    InstantiatedType stringToString =
        mapType.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(commonUpperBound, stringToInteger);
      assertNotNull(operation);
      assertEquals(stringToInteger, operation.getOutputType());

      operation = instantiator.instantiate(commonUpperBound, stringToString);
      assertNotNull(operation);
      assertEquals(stringToString, operation.getOutputType());
    }
  }

  /**
   * A method whose return type mentions only type variables that are bounded by another type
   * variable, which occurs nowhere else and whose bound only arrays and a few interfaces satisfy.
   *
   * @param <U> a type variable that occurs only in bounds
   * @param <T> the key type
   * @param <S> the value type
   * @return a map
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <U extends Cloneable & Serializable, T extends U, S extends U>
      Map<T, S> commonArrayUpperBound() {
    return Collections.emptyMap();
  }

  /**
   * Tests that the common supertypes considered for a type variable that is an upper bound include
   * the covariant supertypes of array types. For the goal type {@code Map<String[], Integer[]>},
   * {@code <U extends Cloneable & Serializable, T extends U, S extends U> Map<T, S>
   * commonArrayUpperBound()} is instantiated with {@code Object[]} for {@code U}, the only
   * candidate that is a supertype of both array types and within the bound of {@code U}.
   */
  @Test
  public void testGoalTypeImpliesCommonArrayUpperBound()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(new LinkedHashSet<>());
    TypedClassOperation commonArrayUpperBound =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("commonArrayUpperBound"));
    GenericClassType mapType = GenericClassType.forClass(Map.class);
    InstantiatedType goalType =
        mapType.instantiate(
            ArrayType.ofComponentType(JavaTypes.STRING_TYPE),
            ArrayType.ofComponentType(INTEGER_TYPE));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(commonArrayUpperBound, goalType);
      assertNotNull(operation);
      assertEquals(goalType, operation.getOutputType());
    }
  }

  /**
   * A generic class with a method whose type parameter has a bound that mentions the type parameter
   * of the class.
   *
   * @param <U> the type parameter
   */
  static class Box<U> {
    /**
     * Returns a list.
     *
     * @param <T> the element type
     * @return a list
     */
    <T extends Comparable<U>> List<T> make() {
      return Collections.emptyList();
    }

    /**
     * Takes a value.
     *
     * @param <T> the type of the value
     * @param t a value
     */
    @SuppressWarnings({"UnusedMethod", "PMD.UnusedFormalParameter"})
    <T extends U> void take(T t) {}
  }

  /**
   * Tests that instantiating a method checks the bound of a method type parameter against the
   * chosen receiver type. For {@code Box<U>.<T extends U> void take(T)}, the type chosen for {@code
   * T} must be a subtype of the type argument of the receiver type.
   */
  @Test
  public void testReceiverTypeConstrainsMethodTypeParameter()
      throws NoSuchMethodException, RandoopSpecificationError {
    GenericClassType boxType = GenericClassType.forClass(Box.class);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(boxType.instantiate(JavaTypes.STRING_TYPE), inputTypes);
    addTypes(INTEGER_TYPE, inputTypes);
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation take =
        TypedOperation.forMethod(Box.class.getDeclaredMethod("take", Object.class));

    int instantiations = 0;
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(take);
      if (operation == null) {
        continue;
      }
      instantiations++;
      ReferenceType receiverArgument = typeArgument(operation.getInputTypes().get(0), 0);
      ReferenceType argumentType = (ReferenceType) operation.getInputTypes().get(1);
      assertTrue(
          "bad instantiation: " + operation, argumentType.isSubtypeOfOrEqualTo(receiverArgument));
    }
    assertTrue("no instantiation found", instantiations > 0);
  }

  /**
   * Tests that instantiating an operation for a goal type chooses a receiver type that satisfies
   * the bounds of the type variables that the goal type determines. For the goal type {@code
   * List<String>}, {@code Box<U>.<T extends Comparable<U>> List<T> make()} is instantiated only
   * with the receiver type {@code Box<String>}, not {@code Box<Integer>}, because {@code String} is
   * not a {@code Comparable<Integer>}.
   */
  @Test
  public void testGoalTypeConstrainsReceiverType()
      throws NoSuchMethodException, RandoopSpecificationError {
    GenericClassType boxType = GenericClassType.forClass(Box.class);
    InstantiatedType boxOfString = boxType.instantiate(JavaTypes.STRING_TYPE);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(boxType.instantiate(INTEGER_TYPE), inputTypes);
    addTypes(boxOfString, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation make = TypedOperation.forMethod(Box.class.getDeclaredMethod("make"));
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(make, listOfString);
      assertNotNull(operation);
      assertEquals(listOfString, operation.getOutputType());
      assertEquals(boxOfString, operation.getInputTypes().get(0));
    }
  }

  /**
   * A method whose parameter type mentions a type variable twice.
   *
   * @param <T> the key and value type
   * @param map a map
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <T> void sameKeyAndValue(Map<T, T> map) {}

  /**
   * Tests that an input type that matches each type argument of a parameter type separately, but
   * that maps a type variable to two different types, is rejected without preventing the choice of
   * another input type. {@code <T> void sameKeyAndValue(Map<T, T>)} is instantiated only as {@code
   * sameKeyAndValue(Map<String, String>)}, not with {@code Map<String, Integer>}.
   */
  @Test
  public void testConflictingMatchIsRejected()
      throws NoSuchMethodException, RandoopSpecificationError {
    GenericClassType hashMapType = GenericClassType.forClass(HashMap.class);
    TypedClassOperation sameKeyAndValue =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("sameKeyAndValue", Map.class));

    // With only the conflicting map, there is no instantiation.  Otherwise, a match that kept only
    // one of the bindings of T, such as T := String, would yield sameKeyAndValue(Map<String,
    // String>), which the test below cannot distinguish from a match of the valid alternative.
    Set<Type> conflictingInputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, conflictingInputTypes);
    addTypes(INTEGER_TYPE, conflictingInputTypes);
    addTypes(hashMapType.instantiate(JavaTypes.STRING_TYPE, INTEGER_TYPE), conflictingInputTypes);
    TypeInstantiator conflictingInstantiator = new TypeInstantiator(conflictingInputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(conflictingInstantiator.instantiate(sameKeyAndValue));
    }

    Set<Type> inputTypes = new LinkedHashSet<>(conflictingInputTypes);
    addTypes(hashMapType.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(sameKeyAndValue);
      assertNotNull(operation);
      assertEquals(JavaTypes.STRING_TYPE, typeArgument(operation.getInputTypes().get(0), 0));
      assertEquals(JavaTypes.STRING_TYPE, typeArgument(operation.getInputTypes().get(0), 1));
    }
  }

  /**
   * Tests that {@code <T> void sameKeyAndValue(Map<T, T>)} is not instantiated when the only map
   * among the input types is {@code HashMap<String, Integer>}, which maps {@code T} to two
   * different types. Unlike {@link #testConflictingMatchIsRejected()}, no other map can supply a
   * valid instantiation, so a match that kept only the first binding of {@code T} would be
   * detected.
   */
  @Test
  public void testOnlyConflictingMatchIsRejected()
      throws NoSuchMethodException, RandoopSpecificationError {
    GenericClassType hashMapType = GenericClassType.forClass(HashMap.class);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(hashMapType.instantiate(JavaTypes.STRING_TYPE, INTEGER_TYPE), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation sameKeyAndValue =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("sameKeyAndValue", Map.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(instantiator.instantiate(sameKeyAndValue));
    }
  }

  /**
   * A method whose type parameter {@code T} occurs only in the bound of the type parameter of its
   * return type.
   *
   * @param <S> the element type
   * @param <T> the key and value type of the value type of {@code S}
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <S extends Map<S, Map<T, T>>, T> List<S> make() {
    return new ArrayList<>();
  }

  /** A map whose value type has different key and value types, so it is not a {@code Map<T, T>}. */
  private static class Mixed extends HashMap<Mixed, Map<String, Integer>> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261126;
  }

  /** A map whose value type has the same key and value types, {@code Map<String, String>}. */
  private static class Same extends HashMap<Same, Map<String, String>> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261126;
  }

  /**
   * Tests that goal-directed instantiation chooses a type for a type variable that occurs only in
   * the bound of a type variable that the goal type instantiates. In {@code <S extends Map<S,
   * Map<T, T>>, T> List<S> make()}, no type for {@code T} makes {@code Mixed} satisfy the bound of
   * {@code S}, but {@code String} makes {@code Same} satisfy it.
   */
  @Test
  public void testGoalBoundMentionsUninstantiatedVariable()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(INTEGER_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation make =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("make"));
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType mixedList = listType.instantiate(ClassOrInterfaceType.forClass(Mixed.class));
    InstantiatedType sameList = listType.instantiate(ClassOrInterfaceType.forClass(Same.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(instantiator.instantiate(make, mixedList));
      TypedClassOperation operation = instantiator.instantiate(make, sameList);
      assertNotNull("no instantiation of " + make + " for " + sameList, operation);
      assertEquals(sameList, operation.getOutputType());
    }
  }

  /**
   * An interface whose type argument must match that of {@link Right} in {@link #makeBoth()}.
   *
   * @param <T> the type parameter
   */
  private interface Left<T> {}

  /**
   * An interface whose type argument must match that of {@link Left} in {@link #makeBoth()}.
   *
   * @param <T> the type parameter
   */
  private interface Right<T> {}

  /** A class that implements {@link Left} and {@link Right} with the same type argument. */
  private static class SameLeftRight implements Left<String>, Right<String> {}

  /** A class that implements {@link Left} and {@link Right} with different type arguments. */
  private static class MixedLeftRight implements Left<String>, Right<Integer> {}

  /**
   * A method whose type parameter {@code T} occurs only in the intersection bound of the type
   * parameter of its return type.
   *
   * @param <S> the element type
   * @param <T> the type argument of both interfaces in the bound of {@code S}
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <S extends Left<T> & Right<T>, T> List<S> makeBoth() {
    return new ArrayList<>();
  }

  /**
   * Tests that goal-directed instantiation rejects a type for a type variable when no single type
   * for a type variable that occurs only in its bound satisfies the bound. In {@code <S extends
   * Left<T> & Right<T>, T> List<S> makeBoth()}, each member of the bound of {@code S} is satisfied
   * by {@code MixedLeftRight} for some {@code T}, but no single {@code T} satisfies both.
   */
  @Test
  public void testGoalIntersectionBoundMentionsUninstantiatedVariable()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(INTEGER_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation makeBoth =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("makeBoth"));
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType mixedList =
        listType.instantiate(ClassOrInterfaceType.forClass(MixedLeftRight.class));
    InstantiatedType sameList =
        listType.instantiate(ClassOrInterfaceType.forClass(SameLeftRight.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(instantiator.instantiate(makeBoth, mixedList));
      TypedClassOperation operation = instantiator.instantiate(makeBoth, sameList);
      assertNotNull("no instantiation of " + makeBoth + " for " + sameList, operation);
      assertEquals(sameList, operation.getOutputType());
    }
  }

  /** A list of strings, which is an {@code Iterable<String>}. */
  private static class Strings extends ArrayList<String> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261128;
  }

  /**
   * A method whose type parameter {@code K} occurs in its parameter type and in the bound of the
   * type parameter of its return type.
   *
   * @param <K> the element type of {@code S}
   * @param <S> the element type of the result
   * @param xs a list
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <K, S extends Iterable<K>> List<S> fromList(List<K> xs) {
    return new ArrayList<>();
  }

  /**
   * Tests that goal-directed instantiation checks the bound of a type variable that the goal type
   * instantiates against the type chosen for a type variable of a parameter type. In {@code <K, S
   * extends Iterable<K>> List<S> fromList(List<K>)}, if the goal type is {@code List<Strings>},
   * then {@code K} must be {@code String}.
   */
  @Test
  public void testGoalBoundMentionsParameterTypeVariable()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation fromList =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("fromList", List.class));
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType stringsList =
        listType.instantiate(ClassOrInterfaceType.forClass(Strings.class));

    // The only list input type is List<Integer>, so K cannot be String.
    Set<Type> integerInputTypes = new LinkedHashSet<>();
    addTypes(listType.instantiate(INTEGER_TYPE), integerInputTypes);
    TypeInstantiator integerInstantiator = new TypeInstantiator(integerInputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(integerInstantiator.instantiate(fromList, stringsList));
    }

    Set<Type> stringInputTypes = new LinkedHashSet<>();
    addTypes(listType.instantiate(JavaTypes.STRING_TYPE), stringInputTypes);
    TypeInstantiator stringInstantiator = new TypeInstantiator(stringInputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = stringInstantiator.instantiate(fromList, stringsList);
      assertNotNull("no instantiation of " + fromList + " for " + stringsList, operation);
      assertEquals(stringsList, operation.getOutputType());
      assertEquals(JavaTypes.STRING_TYPE, typeArgument(operation.getInputTypes().get(0), 0));
    }
  }

  /** A comparable class, which is the type argument of the input type in {@link #makeChain}. */
  @SuppressWarnings("PMD.OverrideBothEqualsAndHashCodeOnComparable") // test input
  public static class Base implements Comparable<Base> {
    @Override
    public int compareTo(Base other) {
      return 0;
    }
  }

  /** A subclass of {@link Base}, which is not itself {@code Comparable<Derived>}. */
  public static class Derived extends Base {}

  /** A list of {@link Derived}, which is an {@code Iterable<Derived>}. */
  public static class Deriveds extends ArrayList<Derived> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261130;
  }

  /**
   * A method in which {@code U} occurs only in the bound of {@code S}, and whose bound mentions
   * {@code T}, which occurs in the parameter type.
   *
   * @param <T> the element type of the argument
   * @param <U> the element type of {@code S}
   * @param <S> the element type of the result
   * @param xs a list
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Comparable<T>, U extends T, S extends Iterable<U>> List<S> makeChain(
      List<T> xs) {
    return new ArrayList<>();
  }

  /**
   * Tests that goal-directed instantiation does not require a candidate for a type variable that
   * occurs in a parameter type before matching the input types. In {@code <T extends Comparable<T>,
   * U extends T, S extends Iterable<U>> List<S> makeChain(List<T>)}, for the goal type {@code
   * List<Deriveds>}, matching the input type {@code List<Base>} gives {@code T = Base}, {@code U =
   * Derived}, and {@code S = Deriveds}, though neither {@code Base} nor {@code Derived} is an input
   * type. (These classes are public so that {@code Derived}, a type argument of a supertype of
   * {@code Deriveds}, is a candidate for {@code U}.)
   */
  @Test
  public void testGoalBoundChainMentionsParameterTypeVariable()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation makeChain =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("makeChain", List.class));
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType derivedsList =
        listType.instantiate(ClassOrInterfaceType.forClass(Deriveds.class));
    ClassOrInterfaceType baseType = ClassOrInterfaceType.forClass(Base.class);

    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(listType.instantiate(baseType), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(makeChain, derivedsList);
      assertNotNull("no instantiation of " + makeChain + " for " + derivedsList, operation);
      assertEquals(derivedsList, operation.getOutputType());
      assertEquals(baseType, typeArgument(operation.getInputTypes().get(0), 0));
    }
  }

  /**
   * A method whose type parameter {@code K} occurs only in the bound of the type parameter of its
   * return type.
   *
   * @param <K> the element type of {@code S}
   * @param <S> the element type of the result
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <K, S extends Iterable<K>> List<S> makeIterables() {
    return new ArrayList<>();
  }

  /**
   * Tests that goal-directed instantiation infers a type for a type variable that occurs only in a
   * bound from the goal type, even if that type is not an input type. In {@code <K, S extends
   * Iterable<K>> List<S> makeIterables()}, the goal type {@code List<Strings>} determines that
   * {@code K} is {@code String}.
   */
  @Test
  public void testGoalDeterminesVariableOnlyInBounds()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.OBJECT_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation makeIterables =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("makeIterables"));
    InstantiatedType stringsList =
        GenericClassType.forClass(List.class)
            .instantiate(ClassOrInterfaceType.forClass(Strings.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(makeIterables, stringsList);
      assertNotNull("no instantiation of " + makeIterables + " for " + stringsList, operation);
      assertEquals(stringsList, operation.getOutputType());
    }
  }

  /**
   * A generic class with a method whose type parameter's bound mentions the class's type parameter.
   *
   * @param <K> the element type of the iterables that {@link #make} makes
   */
  private static class Maker<K> {
    /**
     * Makes a list of iterables.
     *
     * @param <S> the element type of the result
     * @return a list
     */
    @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
    <S extends Iterable<K>> List<S> make() {
      return new ArrayList<>();
    }
  }

  /**
   * Tests that goal-directed instantiation checks the bound of a type variable that the goal type
   * instantiates against the type chosen for a type parameter of the operation's declaring class.
   * In {@code Maker<K>.<S extends Iterable<K>> List<S> make()}, if the goal type is {@code
   * List<Strings>}, then the receiver must be a {@code Maker<String>}.
   */
  @Test
  public void testGoalBoundMentionsDeclaringClassTypeVariable()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation make = TypedOperation.forMethod(Maker.class.getDeclaredMethod("make"));
    GenericClassType makerType = GenericClassType.forClass(Maker.class);
    InstantiatedType stringsList =
        GenericClassType.forClass(List.class)
            .instantiate(ClassOrInterfaceType.forClass(Strings.class));

    // The only Maker input type is Maker<Integer>, so K cannot be String.
    Set<Type> integerInputTypes = new LinkedHashSet<>();
    addTypes(INTEGER_TYPE, integerInputTypes);
    addTypes(makerType.instantiate(INTEGER_TYPE), integerInputTypes);
    TypeInstantiator integerInstantiator = new TypeInstantiator(integerInputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(integerInstantiator.instantiate(make, stringsList));
    }

    Set<Type> stringInputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, stringInputTypes);
    addTypes(makerType.instantiate(JavaTypes.STRING_TYPE), stringInputTypes);
    TypeInstantiator stringInstantiator = new TypeInstantiator(stringInputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = stringInstantiator.instantiate(make, stringsList);
      assertNotNull("no instantiation of " + make + " for " + stringsList, operation);
      assertEquals(stringsList, operation.getOutputType());
      assertEquals(JavaTypes.STRING_TYPE, typeArgument(operation.getInputTypes().get(0), 0));
    }
  }

  /**
   * A generic class with static generic methods whose return types are not parameterized.
   *
   * @param <T> the type parameter
   */
  public static class Holder<T> {
    /**
     * Returns the size of the given list. The return type is a primitive type.
     *
     * @param <S> the element type
     * @param list a list
     * @return the size of {@code list}
     */
    public static <S> int size(List<S> list) {
      return list.size();
    }

    /**
     * Returns the first element of the given list. The return type is a type variable.
     *
     * @param <S> the element type
     * @param list a list
     * @return the first element of {@code list}
     */
    public static <S> S first(List<S> list) {
      return list.get(0);
    }
  }

  /**
   * Tests instantiating a static generic method of a generic class whose return type is not a
   * parameterized type. {@code Holder.size(List<S>)} and {@code Holder.first(List<S>)} are
   * instantiated with {@code S} as {@code String}, both when no input type is an instantiation of
   * {@code Holder} and when one is (such as {@code Holder<String>}).
   */
  @Test
  public void testStaticMethodOfGenericClass()
      throws NoSuchMethodException, RandoopSpecificationError {
    InstantiatedType stringList =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(stringList, inputTypes);
    checkStaticMethodsOfHolder(inputTypes, stringList);
    addTypes(
        GenericClassType.forClass(Holder.class).instantiate(JavaTypes.STRING_TYPE), inputTypes);
    checkStaticMethodsOfHolder(inputTypes, stringList);
  }

  /**
   * Checks that the static methods of {@link Holder} are instantiated from the given input types.
   *
   * @param inputTypes a set of input types that contains {@code String} and {@code stringList}
   * @param stringList the type {@code List<String>}
   * @throws NoSuchMethodException if a method of {@link Holder} is not found
   * @throws RandoopSpecificationError if a method of {@link Holder} has an invalid specification
   */
  private static void checkStaticMethodsOfHolder(Set<Type> inputTypes, InstantiatedType stringList)
      throws NoSuchMethodException, RandoopSpecificationError {
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);

    Map<String, Type> outputTypes = new LinkedHashMap<>();
    outputTypes.put("size", JavaTypes.INT_TYPE);
    outputTypes.put("first", JavaTypes.STRING_TYPE);
    for (Map.Entry<String, Type> entry : outputTypes.entrySet()) {
      TypedClassOperation method =
          TypedOperation.forMethod(Holder.class.getMethod(entry.getKey(), List.class));
      for (int i = 0; i < ATTEMPTS; i++) {
        TypedClassOperation operation = instantiator.instantiate(method);
        assertNotNull("no instantiation of " + method, operation);
        assertEquals(stringList, operation.getInputTypes().get(0));
        assertEquals(entry.getValue(), operation.getOutputType());
      }
    }
  }

  /** A field whose type has a wildcard; used to obtain a capture variable. */
  @SuppressWarnings("unused")
  private static List<? extends Integer> integers;

  /**
   * Tests that {@link TypeInstantiator#extendingSubstitutions} returns the empty list, not a list
   * that contains null, when a capture variable has no candidate types. The capture variable of
   * {@code List<? extends Integer>} has no candidates when {@code Integer} is not an input type.
   */
  @Test
  public void testCaptureVariableWithoutCandidates() throws NoSuchFieldException {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);

    InstantiatedType capturedType =
        ((InstantiatedType)
                Type.forType(
                    TypeInstantiatorTest.class.getDeclaredField("integers").getGenericType()))
            .applyCaptureConversion();
    List<TypeVariable> captureVariables = capturedType.getTypeParameters();
    assertEquals(1, captureVariables.size());
    assertTrue(captureVariables.get(0).isCaptureVariable());

    // The capture variable is the only type parameter.
    assertEquals(
        Collections.emptyList(),
        instantiator.extendingSubstitutions(captureVariables, Substitution.EMPTY));

    // A type variable with candidates precedes the capture variable.
    List<TypeVariable> typeParameters =
        new ArrayList<>(GenericClassType.forClass(ArrayList.class).getTypeParameters());
    typeParameters.addAll(captureVariables);
    assertEquals(
        Collections.emptyList(),
        instantiator.extendingSubstitutions(typeParameters, Substitution.EMPTY));
  }

  /**
   * A generic class with a member class that declares no type parameters.
   *
   * @param <T> the type parameter
   */
  public static class PublicMemberOuter<T> {
    /** A member class whose type arguments are those of its enclosing type. */
    public class Inner {}

    /**
     * A member class that declares a type parameter.
     *
     * @param <U> the type parameter
     */
    public class GenericInner<U> {
      /**
       * Creates a GenericInner.
       *
       * @param u ignored
       */
      public GenericInner(U u) {}
    }

    /**
     * A member class whose type parameter has a bound that mentions the type parameter of the
     * enclosing class.
     *
     * @param <U> the type parameter
     */
    public class BoundedInner<U extends Number & Comparable<T>> {
      /**
       * Creates a BoundedInner.
       *
       * @param u ignored
       */
      public BoundedInner(U u) {}
    }
  }

  /** A class with a generic factory of member classes. */
  public static class InnerFactory {
    /**
     * Returns a member of the given object.
     *
     * @param <X> the type argument of the enclosing type
     * @param owner the enclosing object
     * @return a member of {@code owner}
     */
    public static <X> PublicMemberOuter<X>.Inner make(PublicMemberOuter<X> owner) {
      return owner.new Inner();
    }
  }

  /** A field whose type is a member class of {@code PublicMemberOuter<String>}. */
  public PublicMemberOuter<String>.Inner stringInner;

  /** A field whose type is a member class of {@code PublicMemberOuter<Integer>}. */
  public PublicMemberOuter<Integer>.Inner integerInner;

  /**
   * Tests that the goal type is matched to choose the type arguments of the enclosing type of the
   * output type, when the goal type is a member class that declares no type parameters.
   */
  @Test
  public void testInstantiateForMemberClassGoal() throws Exception {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(
        GenericClassType.forClass(PublicMemberOuter.class).instantiate(JavaTypes.STRING_TYPE),
        inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation make =
        TypedOperation.forMethod(InnerFactory.class.getMethod("make", PublicMemberOuter.class));
    Type stringInnerType =
        Type.forType(TypeInstantiatorTest.class.getField("stringInner").getGenericType());
    TypedClassOperation operation = instantiator.instantiate(make, stringInnerType);
    assertNotNull(operation);
    assertEquals(stringInnerType, operation.getOutputType());
    assertEquals(
        GenericClassType.forClass(PublicMemberOuter.class).instantiate(JavaTypes.STRING_TYPE),
        operation.getInputTypes().get(0));
    // The goal type determines the type argument, though it is not that of an input type.
    Type integerInnerType =
        Type.forType(TypeInstantiatorTest.class.getField("integerInner").getGenericType());
    operation = instantiator.instantiate(make, integerInnerType);
    assertNotNull(operation);
    assertEquals(integerInnerType, operation.getOutputType());
    assertEquals(
        GenericClassType.forClass(PublicMemberOuter.class).instantiate(INTEGER_TYPE),
        operation.getInputTypes().get(0));
  }

  /**
   * Tests that the constructor of an inner class is instantiated for an outer instance that the
   * input types can supply. The input types contain {@code PublicMemberOuter<String>} but not
   * {@code PublicMemberOuter<Integer>}, so no {@code PublicMemberOuter<Integer>.Inner} can be
   * created.
   */
  @Test
  public void testInnerClassConstructorUsesExistingOuterType() {
    ClassOrInterfaceType outerOfString =
        GenericClassType.forClass(PublicMemberOuter.class).instantiate(JavaTypes.STRING_TYPE);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(INTEGER_TYPE, inputTypes);
    addTypes(outerOfString, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);

    for (Class<?> inner :
        new Class<?>[] {PublicMemberOuter.Inner.class, PublicMemberOuter.GenericInner.class}) {
      TypedClassOperation constructor =
          TypedOperation.forConstructor(inner.getDeclaredConstructors()[0]);
      Set<Type> lastInputTypes = new HashSet<>();
      for (int i = 0; i < ATTEMPTS; i++) {
        TypedClassOperation operation = instantiator.instantiate(constructor);
        assertNotNull("no instantiation of " + constructor, operation);
        assertEquals(outerOfString, operation.getInputTypes().get(0));
        lastInputTypes.add(operation.getInputTypes().get(operation.getInputTypes().size() - 1));
      }
      if (inner.equals(PublicMemberOuter.GenericInner.class)) {
        // The outer instance does not restrict the type argument of the inner class itself.
        assertTrue(lastInputTypes.toString(), lastInputTypes.contains(INTEGER_TYPE));
        assertTrue(lastInputTypes.toString(), lastInputTypes.contains(JavaTypes.STRING_TYPE));
      }
    }
  }

  /**
   * Tests that the constructor of an inner class is instantiated even if no input type is an
   * instantiation of the outer class. Demand-driven input creation might create the outer instance,
   * or an input type might be the raw outer class.
   */
  @Test
  public void testInnerClassConstructorWithoutExistingOuterType() {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation constructor =
        TypedOperation.forConstructor(PublicMemberOuter.Inner.class.getDeclaredConstructors()[0]);
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNotNull("no instantiation of " + constructor, instantiator.instantiate(constructor));
    }
  }

  /**
   * Tests that the constructor of an inner class is instantiated even if the bounds of the inner
   * class rule out some or all of the outer types that the input types can supply. No input type is
   * both a {@code Number} and a {@code Comparable<String>}, so {@code PublicMemberOuter<String>}
   * cannot be the outer type.
   */
  @Test
  public void testInnerClassConstructorRejectsExistingOuterType() {
    GenericClassType genericOuter = GenericClassType.forClass(PublicMemberOuter.class);
    ClassOrInterfaceType outerOfInteger = genericOuter.instantiate(INTEGER_TYPE);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(INTEGER_TYPE, inputTypes);
    addTypes(genericOuter.instantiate(JavaTypes.STRING_TYPE), inputTypes);
    addTypes(genericOuter.getRawtype(), inputTypes);
    TypedClassOperation constructor =
        TypedOperation.forConstructor(
            PublicMemberOuter.BoundedInner.class.getDeclaredConstructors()[0]);

    // In the first iteration, only the raw type can supply the outer instance.  In the second
    // iteration, PublicMemberOuter<Integer> can too.
    for (boolean addOuterOfInteger : new boolean[] {false, true}) {
      if (addOuterOfInteger) {
        addTypes(outerOfInteger, inputTypes);
      }
      TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
      for (int i = 0; i < ATTEMPTS; i++) {
        TypedClassOperation operation = instantiator.instantiate(constructor);
        assertNotNull("no instantiation of " + constructor, operation);
        assertEquals(outerOfInteger, operation.getInputTypes().get(0));
        assertEquals(INTEGER_TYPE, operation.getInputTypes().get(1));
      }
    }
  }

  /**
   * A method in whose signature the type variables {@code K} and {@code V} occur only in the bound
   * of another type variable.
   *
   * @param <K> the key type
   * @param <V> the value type
   * @param <T> the element type
   * @return a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <K, V, T extends Map<K, V>> List<T> listOfMaps() {
    return Collections.emptyList();
  }

  /**
   * Tests that instantiating an operation for a goal type finds types for the type variables that
   * occur only in a bound that mentions several of them, even if those types are not input types.
   * For the goal type {@code List<HashMap<String, Integer>>}, {@code <K, V, T extends Map<K, V>>
   * List<T> listOfMaps()} is instantiated with {@code K} as {@code String} and {@code V} as {@code
   * Integer}.
   */
  @Test
  public void testGoalTypeFindsTypesForVariablesInSharedBound()
      throws NoSuchMethodException, RandoopSpecificationError {
    GenericClassType listType = GenericClassType.forClass(List.class);
    GenericClassType hashMapType = GenericClassType.forClass(HashMap.class);
    TypedClassOperation listOfMaps =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("listOfMaps"));

    Set<Type> inputTypes = new LinkedHashSet<>();
    inputTypes.add(JavaTypes.OBJECT_TYPE);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);

    InstantiatedType goalType =
        listType.instantiate(hashMapType.instantiate(JavaTypes.STRING_TYPE, INTEGER_TYPE));
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(listOfMaps, goalType);
      assertNotNull(operation);
      assertEquals(goalType, operation.getOutputType());
    }
  }

  /**
   * A generic static nested class.
   *
   * @param <T> a type parameter
   */
  @SuppressWarnings("UnusedTypeParameter") // only the type is of interest
  private static class Target<T> {}

  /** A non-generic static nested class, whose enclosing class is that of {@link Target}. */
  private static class Noise {}

  /**
   * Does nothing.
   *
   * @param <T> the type argument of the parameter type
   * @param target a target
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T> void useTarget(Target<T> target) {}

  /**
   * Tests that a non-generic nested class does not instantiate a generic nested class of the same
   * enclosing class. In {@code <T> void useTarget(Target<T>)}, the parameter type must be
   * instantiated as the input type {@code Target<String>}, not by way of the input type {@code
   * Noise}.
   */
  @Test
  public void testNonGenericSiblingDoesNotInstantiate()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    InstantiatedType targetType =
        GenericClassType.forClass(Target.class).instantiate(JavaTypes.STRING_TYPE);
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(targetType, inputTypes);
    addTypes(ClassOrInterfaceType.forClass(Noise.class), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation useTarget =
        TypedOperation.forMethod(
            TypeInstantiatorTest.class.getDeclaredMethod("useTarget", Target.class));

    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(useTarget);
      assertNotNull("no instantiation of " + useTarget, operation);
      assertEquals(targetType, operation.getInputTypes().get(0));
    }
  }

  /**
   * Tests that {@link TypeInstantiator#extendingSubstitutions} returns a list that contains only
   * the given substitution, not the empty list, when there are no type parameters to instantiate.
   */
  @Test
  public void testNoTypeParameters() {
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes());
    Substitution substitution =
        new Substitution(
            GenericClassType.forClass(ArrayList.class).getTypeParameters(), JavaTypes.STRING_TYPE);
    assertEquals(
        Collections.singletonList(substitution),
        instantiator.extendingSubstitutions(Collections.emptyList(), substitution));
  }

  /**
   * A method whose type parameter {@code K} occurs in its return type and in the bound of the type
   * parameter of its parameter type.
   *
   * @param <K> the element type of {@code S}
   * @param <S> the element type of the argument
   * @param iterables a list of iterables
   * @return an element of an iterable
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <K, S extends Iterable<K>> @Nullable K firstOf(List<S> iterables) {
    return null;
  }

  /**
   * Returns the operation for {@link #firstOf}.
   *
   * @return the operation for {@link #firstOf}
   * @throws NoSuchMethodException if {@link #firstOf} does not exist
   * @throws RandoopSpecificationError if the specification of {@link #firstOf} is invalid
   */
  private static TypedClassOperation firstOfOperation()
      throws NoSuchMethodException, RandoopSpecificationError {
    return TypedOperation.forMethod(
        TypeInstantiatorTest.class.getDeclaredMethod("firstOf", List.class));
  }

  /**
   * Tests that a type argument of the type of a constrained type variable is a candidate, even if
   * it is not an input type. In {@code <K, S extends Iterable<K>> K firstOf(List<S>)}, if {@code S}
   * is {@code Iterable<String>}, then {@code K} must be {@code String}.
   */
  @Test
  public void testCandidateFromTypeArgumentOfConstrainedType()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation firstOf = firstOfOperation();
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(
        GenericClassType.forClass(List.class)
            .instantiate(
                GenericClassType.forClass(Iterable.class).instantiate(JavaTypes.STRING_TYPE)),
        inputTypes);
    assertFalse(inputTypes.contains(JavaTypes.STRING_TYPE));
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(firstOf);
      assertNotNull("no instantiation of " + firstOf, operation);
      assertEquals(JavaTypes.STRING_TYPE, operation.getOutputType());
    }
  }

  /** An iterable whose element type is a private class. */
  public static class Registry implements Iterable<Registry.Hidden> {
    /** A class that code outside {@link TypeInstantiatorTest} cannot name. */
    private static class Hidden {}

    @Override
    public Iterator<Hidden> iterator() {
      return Collections.emptyIterator();
    }
  }

  /**
   * Tests that a type argument of the type of a constrained type variable is not a candidate if a
   * generated test might not be able to name it. In {@code <K, S extends Iterable<K>> K
   * firstOf(List<S>)}, if {@code S} is {@code Registry}, then {@code K} must be the private class
   * {@code Registry.Hidden}, so the operation is not instantiated unless {@code Registry.Hidden} is
   * an input type.
   */
  @Test
  public void testCandidateFromTypeArgumentMustBeAccessible()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation firstOf = firstOfOperation();
    ClassOrInterfaceType registryType = ClassOrInterfaceType.forClass(Registry.class);
    ClassOrInterfaceType hiddenType = ClassOrInterfaceType.forClass(Registry.Hidden.class);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(GenericClassType.forClass(List.class).instantiate(registryType), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(instantiator.instantiate(firstOf));
    }

    addTypes(hiddenType, inputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiator.instantiate(firstOf);
      assertNotNull("no instantiation of " + firstOf, operation);
      assertEquals(hiddenType, operation.getOutputType());
    }
  }

  /**
   * Returns the given type argument of the given parameterized type.
   *
   * @param type a parameterized type, such as {@code List<String>}
   * @param index the index of a type argument of {@code type}
   * @return the type argument of {@code type} at {@code index}
   */
  private static ReferenceType typeArgument(Type type, int index) {
    return ((ReferenceArgument) ((InstantiatedType) type).getTypeArguments().get(index))
        .getReferenceType();
  }

  /**
   * A list whose element type is an array of its type parameter.
   *
   * @param <X> the component type of the elements
   */
  private static class ArrayList2<X> extends ArrayList<X[]> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261128;
  }

  /** A field whose type's type argument has a wildcard argument. */
  @SuppressWarnings("unused")
  private static List<ArrayList2<?>> wildcardArrayLists;

  /**
   * A method whose type parameter occurs only in the bound of a wildcard.
   *
   * @param <T> the element type
   * @param list a list
   * @return an element of the list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T> @Nullable T pick(List<? extends T> list) {
    return null;
  }

  /**
   * Tests instantiating a type variable whose constrained type variable is instantiated to a type
   * with a wildcard argument, whose supertype has an array of its type parameter. In {@code <T> T
   * pick(List<? extends T>)}, if the capture of {@code ? extends T} is {@code ArrayList2<?>}, then
   * the supertype {@code ArrayList<X[]>} of {@code ArrayList2<?>} must not be computed by
   * substituting the wildcard for {@code X}.
   */
  @Test
  public void testConstrainedTypeWithWildcardArgument()
      throws NoSuchFieldException, NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation pick =
        TypedOperation.forMethod(TypeInstantiatorTest.class.getDeclaredMethod("pick", List.class));
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(
        (ClassOrInterfaceType)
            Type.forType(
                TypeInstantiatorTest.class.getDeclaredField("wildcardArrayLists").getGenericType()),
        inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNotNull("no instantiation of " + pick, instantiator.instantiate(pick));
    }
  }

  /**
   * Adds the given type and its supertypes to the given set.
   *
   * @param type a type
   * @param inputTypes the set to which to add {@code type} and its supertypes
   */
  private static void addTypes(ClassOrInterfaceType type, Set<Type> inputTypes) {
    inputTypes.addAll(type.getSupertypesInclusive());
  }
}
