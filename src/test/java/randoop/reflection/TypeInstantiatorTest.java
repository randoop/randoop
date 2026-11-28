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
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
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

    // Without String among the input types, no type for K satisfies the bound of V.
    Set<Type> inputTypesWithoutKey = new LinkedHashSet<>();
    addTypes(listType.instantiate(nodeType), inputTypesWithoutKey);
    TypeInstantiator instantiatorWithoutKey = new TypeInstantiator(inputTypesWithoutKey);
    for (int i = 0; i < ATTEMPTS; i++) {
      assertNull(instantiatorWithoutKey.instantiate(kOnlyInBound));
    }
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

    // Only T and U enter the joint enumeration:  every substitution has the same types for the
    // independent variables, and a distinct pair of types for T and U.
    List<Substitution> substitutions =
        instantiator.allExtendingSubstitutions(parameters, new Substitution());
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
    }
    assertTrue("no instantiation found", instantiations > 0);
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
   * Tests that {@link TypeInstantiator#allExtendingSubstitutions} returns a list that contains only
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
        instantiator.allExtendingSubstitutions(Collections.emptyList(), substitution));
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
