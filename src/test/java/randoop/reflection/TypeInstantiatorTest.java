package randoop.reflection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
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
  public void testWildcardBoundTypeVariable()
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
  public void testWildcardBoundTypeVariableOfGenericClass()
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
   * Tests that an input type with a wildcard instantiates a type variable in the bound of a
   * wildcard in a parameter type. The input type {@code Comparator<? super String>} instantiates
   * {@code <T> void sort(T[], Comparator<? super T>)} as {@code sort(String[], Comparator<? super
   * String>)}.
   */
  @Test
  public void testWildcardInputTypeInstantiatesBoundTypeVariable()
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
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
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

    // Without String among the input types, K can still be String, which is a type argument of
    // HashMap<String, Node>, a supertype of Node.
    Set<Type> inputTypesWithoutKey = new LinkedHashSet<>();
    addTypes(listType.instantiate(nodeType), inputTypesWithoutKey);
    TypeInstantiator instantiatorWithoutKey = new TypeInstantiator(inputTypesWithoutKey);
    for (int i = 0; i < ATTEMPTS; i++) {
      TypedClassOperation operation = instantiatorWithoutKey.instantiate(kOnlyInBound);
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
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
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
   * A method whose type parameter {@code T} occurs only, and twice, in the bound of another type
   * parameter.
   *
   * @param <S> the element type
   * @param <T> the key and value type of {@code S}
   * @param list a list
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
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
   * A generic class with a member class that declares no type parameters.
   *
   * @param <T> the type parameter
   */
  public static class MemberOuter<T> {
    /** A member class whose type arguments are those of its enclosing type. */
    public class Inner {}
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
    public static <X> MemberOuter<X>.Inner make(MemberOuter<X> owner) {
      return owner.new Inner();
    }
  }

  /** A field whose type is a member class of {@code MemberOuter<String>}. */
  public MemberOuter<String>.Inner stringInner;

  /** A field whose type is a member class of {@code MemberOuter<Integer>}. */
  public MemberOuter<Integer>.Inner integerInner;

  /**
   * Tests that the goal type is matched to choose the type arguments of the enclosing type of the
   * output type, when the goal type is a member class that declares no type parameters.
   */
  @Test
  public void testInstantiateForMemberClassGoal() throws Exception {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(
        GenericClassType.forClass(MemberOuter.class).instantiate(JavaTypes.STRING_TYPE),
        inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation make =
        TypedOperation.forMethod(InnerFactory.class.getMethod("make", MemberOuter.class));
    Type stringInnerType =
        Type.forType(TypeInstantiatorTest.class.getField("stringInner").getGenericType());
    TypedClassOperation operation = instantiator.instantiate(make, stringInnerType);
    assertNotNull(operation);
    assertEquals(stringInnerType, operation.getOutputType());
    assertEquals(
        GenericClassType.forClass(MemberOuter.class).instantiate(JavaTypes.STRING_TYPE),
        operation.getInputTypes().get(0));
    // The goal type determines the type argument, though it is not that of an input type.
    Type integerInnerType =
        Type.forType(TypeInstantiatorTest.class.getField("integerInner").getGenericType());
    operation = instantiator.instantiate(make, integerInnerType);
    assertNotNull(operation);
    assertEquals(integerInnerType, operation.getOutputType());
    assertEquals(
        GenericClassType.forClass(MemberOuter.class).instantiate(INTEGER_TYPE),
        operation.getInputTypes().get(0));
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
   * instantiated with {@code S} as {@code String}, whether or not the pool can produce a {@code
   * Holder<...>}.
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
   * Tests that {@link TypeInstantiator#allExtendingSubstitutions} returns the empty list, not a
   * list that contains null, when a capture variable has no candidate types. The capture variable
   * of {@code List<? extends Integer>} has no candidates when {@code Integer} is not an input type.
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
        instantiator.allExtendingSubstitutions(captureVariables, new Substitution()));

    // A type variable with candidates precedes the capture variable.
    List<TypeVariable> typeParameters =
        new ArrayList<>(GenericClassType.forClass(ArrayList.class).getTypeParameters());
    typeParameters.addAll(captureVariables);
    assertEquals(
        Collections.emptyList(),
        instantiator.allExtendingSubstitutions(typeParameters, new Substitution()));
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
   * Adds the given type and its supertypes to the given set.
   *
   * @param type a type
   * @param inputTypes the set to which to add {@code type} and its supertypes
   */
  private static void addTypes(ClassOrInterfaceType type, Set<Type> inputTypes) {
    inputTypes.addAll(type.getSupertypesInclusive());
  }
}
