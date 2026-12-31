package randoop.generation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.util.AbstractCollection;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import org.plumelib.util.SIList;
import randoop.DummyVisitor;
import randoop.NormalExecution;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.EnumConstant;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.test.DummyCheckGenerator;
import randoop.types.ArrayType;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.InstantiatedType;
import randoop.types.JDKTypes;
import randoop.types.JavaTypes;
import randoop.types.ParameterizedType;
import randoop.types.ReferenceType;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.util.Randomness;

/** Tests to check Collection generation. */
public class CollectionGenerationTest {

  /**
   * A collection that has two type parameters, the second of which is the element type.
   *
   * @param <K> a type that is not the element type
   * @param <V> the element type
   */
  public static class Bag<K, V> extends AbstractCollection<V> {
    /** The elements. */
    private final List<V> elements = new ArrayList<>();

    /** Creates an empty Bag. */
    public Bag() {}

    @Override
    public boolean add(V element) {
      return elements.add(element);
    }

    @Override
    public Iterator<V> iterator() {
      return elements.iterator();
    }

    @Override
    public int size() {
      return elements.size();
    }
  }

  /**
   * A collection of strings, whose type parameter is not the element type.
   *
   * @param <T> a type that is not the element type
   */
  @SuppressWarnings("serial")
  public static class StringList<T> extends ArrayList<String> {
    /** Creates an empty StringList. */
    public StringList() {}
  }

  /**
   * A collection of lists.
   *
   * @param <T> the element type of an element
   */
  @SuppressWarnings("serial")
  public static class ListOfLists<T> extends ArrayList<List<T>> {
    /** Creates an empty ListOfLists. */
    public ListOfLists() {}
  }

  /**
   * A collection that does not specify its element type.
   *
   * @param <K> a type that is not the element type
   * @param <V> a type that is not the element type
   */
  @SuppressWarnings({"rawtypes", "serial"})
  public static class RawList<K, V> extends ArrayList {
    /** Creates an empty RawList. */
    public RawList() {}
  }

  /** A class that a generated test cannot name if the test is in a different package. */
  static class PackagePrivateElement {}

  /**
   * A public collection whose element type is not public.
   *
   * @param <T> a type that is not the element type
   */
  @SuppressWarnings("serial")
  public static class PublicList<T> extends ArrayList<PackagePrivateElement> {
    /** Creates an empty PublicList. */
    public PublicList() {}
  }

  /**
   * Returns the collection that a helper sequence creates.
   *
   * @param collectionType the type of the collection to create
   * @return the value that a helper sequence for {@code collectionType} creates
   */
  private Collection<?> createAndExecute(InstantiatedType collectionType)
      throws RandoopSpecificationError {
    ComponentManager componentManager = setupComponentManager();
    componentManager.addGeneratedSequence(
        HelperSequenceCreator.createCollection(
            componentManager, JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE)));
    Sequence sequence = HelperSequenceCreator.createCollection(componentManager, collectionType);
    assertNotNull(sequence);
    ExecutableSequence es = new ExecutableSequence(sequence);
    es.execute(new DummyVisitor(), new DummyCheckGenerator());
    assertTrue(es.toCodeString(), es.isNormalExecution());
    for (int i = 0; i < sequence.size(); i++) {
      Object value = ((NormalExecution) es.getResult(i)).getRuntimeValue();
      if (collectionType.getRuntimeClass().isInstance(value)) {
        return (Collection<?>) value;
      }
    }
    throw new AssertionError("no collection in " + es.toCodeString());
  }

  /** The element type is not the first type argument of the collection type. */
  @Test
  public void testElementTypeIsSecondTypeArgument() throws RandoopSpecificationError {
    InstantiatedType bagType =
        ((GenericClassType) ClassOrInterfaceType.forClass(Bag.class))
            .instantiate(ClassOrInterfaceType.forClass(Integer.class), JavaTypes.STRING_TYPE);
    Collection<?> bag = createAndExecute(bagType);
    assertFalse(bag.isEmpty());
    for (Object element : bag) {
      assertTrue(String.valueOf(element), element == null || element instanceof String);
    }
  }

  /** The element type is not a type argument of the collection type. */
  @Test
  public void testElementTypeIsNotTypeArgument() throws RandoopSpecificationError {
    InstantiatedType stringListType =
        ((GenericClassType) ClassOrInterfaceType.forClass(StringList.class))
            .instantiate(ClassOrInterfaceType.forClass(Integer.class));
    Collection<?> stringList = createAndExecute(stringListType);
    assertFalse(stringList.isEmpty());
    for (Object element : stringList) {
      assertTrue(String.valueOf(element), element == null || element instanceof String);
    }
  }

  /** The element type mentions a type argument of the collection type. */
  @Test
  public void testElementTypeContainsTypeArgument() throws RandoopSpecificationError {
    InstantiatedType listOfListsType =
        ((GenericClassType) ClassOrInterfaceType.forClass(ListOfLists.class))
            .instantiate(JavaTypes.STRING_TYPE);
    Collection<?> listOfLists = createAndExecute(listOfListsType);
    assertFalse(listOfLists.isEmpty());
    for (Object element : listOfLists) {
      assertTrue(String.valueOf(element), element == null || element instanceof List);
    }
  }

  /** The collection type inherits from {@code Collection} via a raw type. */
  @Test
  public void testRawSupertype() throws RandoopSpecificationError {
    InstantiatedType rawListType =
        ((GenericClassType) ClassOrInterfaceType.forClass(RawList.class))
            .instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    assertFalse(createAndExecute(rawListType).isEmpty());
  }

  /**
   * A generated test cannot name the element type, so the helper sequence creates an empty
   * collection and does not mention the element type.
   */
  @Test
  public void testInaccessibleElementType() throws RandoopSpecificationError {
    InstantiatedType publicListType =
        ((GenericClassType) ClassOrInterfaceType.forClass(PublicList.class))
            .instantiate(JavaTypes.STRING_TYPE);
    Sequence sequence =
        HelperSequenceCreator.createCollection(setupComponentManager(), publicListType);
    assertNotNull(sequence);
    String code = sequence.toCodeString();
    assertFalse(code, code.contains("PackagePrivateElement"));
    assertTrue(createAndExecute(publicListType).isEmpty());
  }

  private ComponentManager setupComponentManager() {
    Set<Sequence> components = new LinkedHashSet<>();
    components.addAll(SeedSequences.defaultSeeds());
    Class<?> enumClass = Day.class;
    ClassOrInterfaceType enumType = ClassOrInterfaceType.forClass(enumClass);
    for (Object obj : enumClass.getEnumConstants()) {
      Enum<?> e = (Enum<?>) obj;
      TypedOperation op =
          new TypedClassOperation(new EnumConstant(e), enumType, new TypeTuple(), enumType);
      components.add(new Sequence().extend(op));
    }
    return new ComponentManager(components, IS_PUBLIC);
  }

  /** The number of elements in a collection is limited, even if there are many candidates. */
  @Test
  public void testCollectionLength() throws RandoopSpecificationError {
    ComponentManager componentManager = setupComponentManager();
    for (int i = 0; i < 1000; i++) {
      componentManager.addGeneratedSequence(
          new Sequence()
              .extend(
                  TypedOperation.createPrimitiveInitialization(JavaTypes.STRING_TYPE, "s" + i)));
    }
    InstantiatedType collectionType = JDKTypes.ARRAY_LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    for (int i = 0; i < 100; i++) {
      Sequence sequence = HelperSequenceCreator.createCollection(componentManager, collectionType);
      assertNotNull(sequence);
      ExecutableSequence es = new ExecutableSequence(sequence);
      es.execute(new DummyVisitor(), new DummyCheckGenerator());
      assertTrue(es.toCodeString(), es.isNormalExecution());
      int creationIndex = sequence.size() - 2;
      assertEquals(collectionType, sequence.getStatement(creationIndex).getOutputType());
      Collection<?> collection =
          (Collection<?>) ((NormalExecution) es.getResult(creationIndex)).getRuntimeValue();
      assertFalse(collection.isEmpty());
      assertTrue(
          "size " + collection.size(), collection.size() <= HelperSequenceCreator.MAX_LENGTH);
    }
  }

  @Test
  public void testConcreteCollection() throws RandoopSpecificationError {
    ComponentManager componentManager = setupComponentManager();
    ReferenceType elementType = JavaTypes.STRING_TYPE;
    ArrayType arrayType = ArrayType.ofComponentType(elementType);
    InstantiatedType collectionType = JDKTypes.ARRAY_DEQUE_TYPE.instantiate(elementType);
    Sequence sequence = HelperSequenceCreator.createCollection(componentManager, collectionType);
    assertNotNull(sequence);

    Set<Type> outputTypeSet = new HashSet<>();
    for (int i = 0; i < sequence.size(); i++) {
      Type outputType = sequence.getStatement(i).getOutputType();
      outputTypeSet.add(outputType);
      assertTrue(
          outputType.equals(collectionType)
              || outputType.equals(elementType)
              || outputType.equals(arrayType)
              || outputType.equals(JavaTypes.BOOLEAN_TYPE));
    }
    assertEquals(4, outputTypeSet.size());

    ExecutableSequence es = new ExecutableSequence(sequence);
    es.execute(new DummyVisitor(), new DummyCheckGenerator());
  }

  @Test
  public void testAbstractCollection() {
    ComponentManager componentManager = setupComponentManager();
    ReferenceType elementType = JavaTypes.STRING_TYPE;
    ArrayType arrayType = ArrayType.ofComponentType(elementType);
    InstantiatedType collectionType = JDKTypes.SET_TYPE.instantiate(elementType);
    Sequence sequence = HelperSequenceCreator.createCollection(componentManager, collectionType);
    assertNotNull(sequence);

    Set<Type> outputTypeSet = new HashSet<>();
    for (int i = 0; i < sequence.size(); i++) {
      Type outputType = sequence.getStatement(i).getOutputType();
      outputTypeSet.add(outputType);
      assertTrue(
          "statement type should be one of four types, got " + outputType,
          outputType.isSubtypeOfOrEqualTo(collectionType)
              || outputType.equals(elementType)
              || outputType.equals(arrayType)
              || outputType.equals(JavaTypes.BOOLEAN_TYPE));
    }
    assertEquals(4, outputTypeSet.size());
  }

  @Test
  public void testEnumSetCollection() {
    ComponentManager componentManager = setupComponentManager();
    ReferenceType enumType = ClassOrInterfaceType.forClass(Day.class);
    ArrayType arrayType = ArrayType.ofComponentType(enumType);
    InstantiatedType collectionType = JDKTypes.ENUM_SET_TYPE.instantiate(enumType);
    Sequence sequence = HelperSequenceCreator.createCollection(componentManager, collectionType);
    assertNotNull(sequence);

    Set<Type> outputTypeSet = new HashSet<>();
    for (int i = 0; i < sequence.size(); i++) {
      Type outputType = sequence.getStatement(i).getOutputType();
      outputTypeSet.add(outputType);
      assertTrue(
          "statement type should be one of five types, got " + outputType,
          outputType.isSubtypeOfOrEqualTo(collectionType)
              || outputType.equals(enumType)
              || outputType.equals(arrayType)
              || outputType.equals(JavaTypes.BOOLEAN_TYPE)
              || outputType.equals(JavaTypes.CLASS_TYPE));
    }
    assertEquals(5, outputTypeSet.size());
  }

  @Test
  public void testParameterizedElementCollection() {
    ComponentManager componentManager = setupComponentManager();
    InstantiatedType elementType = JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    componentManager.addGeneratedSequence(
        HelperSequenceCreator.createCollection(componentManager, elementType));
    ParameterizedType concreteElementType =
        JDKTypes.ARRAY_LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    ArrayType arrayType = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);

    InstantiatedType collectionType = JDKTypes.LIST_TYPE.instantiate(elementType);
    Sequence sequence = HelperSequenceCreator.createCollection(componentManager, collectionType);
    assertNotNull(sequence);

    Set<Type> outputTypeSet = new HashSet<>();
    for (int i = 0; i < sequence.size(); i++) {
      Type outputType = sequence.getStatement(i).getOutputType();
      outputTypeSet.add(outputType);
      assertTrue(
          "statement type should be one of five types, got " + outputType,
          outputType.isSubtypeOfOrEqualTo(collectionType)
              || outputType.equals(concreteElementType)
              || outputType.equals(arrayType)
              || outputType.equals(JavaTypes.STRING_TYPE)
              || outputType.equals(JavaTypes.BOOLEAN_TYPE)
              || outputType.equals(JavaTypes.CLASS_TYPE));
    }
    assertEquals(5, outputTypeSet.size());
  }

  @Test
  public void testParameterizedArray() {
    Randomness.setSeed(999997);
    ComponentManager componentManager = setupComponentManager();
    InstantiatedType elementType = JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    componentManager.addGeneratedSequence(
        HelperSequenceCreator.createCollection(componentManager, elementType));
    componentManager.addGeneratedSequence(
        HelperSequenceCreator.createCollection(componentManager, elementType));
    InstantiatedType concreteElementType =
        JDKTypes.ARRAY_LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    ArrayType arrayType = ArrayType.ofComponentType(elementType);
    ArrayType rawArrayType = ArrayType.ofComponentType(JDKTypes.LIST_TYPE.getRawtype());
    ArrayType strArrayType = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);
    SIList<Sequence> sequenceList =
        HelperSequenceCreator.createArraySequence(componentManager, arrayType);
    Sequence sequence = sequenceList.get(0);
    assertNotNull(sequence);

    Set<Type> outputTypeSet = new HashSet<>();
    for (int i = 0; i < sequence.size(); i++) {
      Type outputType = sequence.getStatement(i).getOutputType();
      outputTypeSet.add(outputType);
      assertTrue(
          "statement type should be one of 8 types, got " + outputType,
          outputType.equals(concreteElementType)
              || outputType.equals(arrayType)
              || outputType.equals(rawArrayType)
              || outputType.equals(JavaTypes.INT_TYPE)
              || outputType.isString()
              || outputType.equals(strArrayType)
              || outputType.equals(JavaTypes.BOOLEAN_TYPE)
              || outputType.isVoid());
    }
    assertEquals(8, outputTypeSet.size());
  }

  @Test
  public void testGenericArrayOfArray() {
    Randomness.setSeed(104729);
    ComponentManager componentManager = setupComponentManager();
    InstantiatedType elementType = JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    componentManager.addGeneratedSequence(
        HelperSequenceCreator.createCollection(componentManager, elementType));
    ArrayType arrayType = ArrayType.ofComponentType(elementType);
    componentManager.addGeneratedSequence(
        HelperSequenceCreator.createArraySequence(componentManager, arrayType).get(0));

    InstantiatedType concreteElementType =
        JDKTypes.ARRAY_LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);

    ArrayType arrayOfArrayType = ArrayType.ofComponentType(arrayType);

    assertTrue(arrayType.hasParameterizedElementType());
    assertTrue(arrayOfArrayType.hasParameterizedElementType());

    ArrayType rawArrayType = arrayType.getRawTypeArray();
    ArrayType rawArrayOfArrayType = arrayOfArrayType.getRawTypeArray();
    ArrayType strArrayType = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);

    // Returns a list containing a single sequence
    SIList<Sequence> sequenceList =
        HelperSequenceCreator.createArraySequence(componentManager, arrayOfArrayType);
    Sequence firstSequence = sequenceList.get(0);
    assertNotNull(firstSequence);

    Set<Type> outputTypeSet = new HashSet<>();
    for (int i = 0; i < firstSequence.size(); i++) {
      Type outputType = firstSequence.getStatement(i).getOutputType();
      outputTypeSet.add(outputType);
      assertTrue(
          "statement type should be one of ten types, got " + outputType,
          outputType.equals(concreteElementType)
              || outputType.equals(arrayType)
              || outputType.equals(arrayOfArrayType)
              || outputType.equals(rawArrayType)
              || outputType.equals(rawArrayOfArrayType)
              || outputType.equals(JavaTypes.INT_TYPE)
              || outputType.isString()
              || outputType.equals(strArrayType)
              || outputType.equals(JavaTypes.BOOLEAN_TYPE)
              || outputType.isVoid());
    }

    if (outputTypeSet.size() != 6 && outputTypeSet.size() != 10) {
      System.out.println("outputTypeSet: " + outputTypeSet);
      System.out.println("sequenceList.size(): " + sequenceList.size());
      for (int i = 0; i < sequenceList.size(); i++) {
        Sequence sequence = sequenceList.get(i);
        System.out.println("");
        System.out.println("TEST:");
        System.out.println(sequence);
      }
    }
    // TODO: This is brittle because it creates a single sequence and hard-codes expectations
    // for that.  This should create a full test suite and check the types in it.
    // assertThat("should be ten output types", outputTypeSet.size(), anyOf(is(equalTo(10)),
    // is(equalTo(6))));
  }

  /**
   * Inspired by jfreechart case in Defects4J where Randoop is trying to create an array of type
   * Comparable<org.jfree.chart.plot.PlotOrientation>[]. Tests that Comparable<String>[] is replaced
   * with String[]
   */
  @Test
  public void testInterfaceArray() {
    Randomness.setSeed(931979);

    ComponentManager componentManager = setupComponentManager();
    ParameterizedType elementType = JavaTypes.COMPARABLE_TYPE.instantiate(JavaTypes.STRING_TYPE);
    ArrayType arrayType = ArrayType.ofComponentType(elementType);
    ArrayType strArrayType = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);

    SIList<Sequence> sequenceList;
    Sequence firstSequence;
    // Don't generate an empty array.
    do {
      sequenceList = HelperSequenceCreator.createArraySequence(componentManager, arrayType);
      firstSequence = sequenceList.get(0);
      assertNotNull(firstSequence);
    } while (firstSequence.isEmpty());

    Set<Type> outputTypeSet = new HashSet<>();
    for (int i = 0; i < firstSequence.size(); i++) {
      Type outputType = firstSequence.getStatement(i).getOutputType();
      outputTypeSet.add(outputType);
      assertTrue(
          "statement type should be String or String[], got " + outputType,
          !outputType.equals(elementType)
              || outputType.equals(JavaTypes.STRING_TYPE)
              || outputType.equals(strArrayType));
    }
    // The two types are String and String[].
    assertEquals(2, outputTypeSet.size());
  }
}
