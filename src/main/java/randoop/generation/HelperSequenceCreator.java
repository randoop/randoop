package randoop.generation;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.SIList;
import org.plumelib.util.StringsPlume;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.operation.ConstructorCall;
import randoop.operation.MethodCall;
import randoop.operation.NonreceiverTerm;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.sequence.Sequence;
import randoop.sequence.TupleSequence;
import randoop.sequence.Variable;
import randoop.types.ArrayType;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.InstantiatedType;
import randoop.types.JDKTypes;
import randoop.types.JavaTypes;
import randoop.types.ParameterBound;
import randoop.types.ParameterizedType;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceBound;
import randoop.types.ReferenceType;
import randoop.types.Type;
import randoop.types.TypeArgument;
import randoop.types.TypeTuple;
import randoop.types.WildcardArgument;
import randoop.util.Randomness;

/**
 * Contains static methods that create Sequences.
 *
 * <p>The only two methods that are currently externally used are {@link #createArraySequence} and
 * {@link #createCollection}.
 */
final class HelperSequenceCreator {

  /**
   * The maximum number of elements in an array or collection that this class creates. Each element
   * adds at least one statement to the sequence, and Randoop discards a sequence that is longer
   * than {@link GenInputsAbstract#maxsize}.
   */
  /*package*/ static final int MAX_LENGTH = 6;

  /** Do not instantiate. */
  private HelperSequenceCreator() {
    throw new UnsupportedOperationException("Do not instantiate");
  }

  /**
   * Returns a sequence that creates an object of type compatible with the given class. Wraps the
   * object in a list, and returns the list.
   *
   * <p>CURRENTLY, will return a sequence (i.e. a non-empty list) only if {@code collectionType} is
   * an array.
   *
   * @param components the component manager with existing sequences
   * @param collectionType the query type
   * @return the singleton list containing the compatible sequence
   */
  /*package*/ static SIList<Sequence> createArraySequence(
      ComponentManager components, Type collectionType) {

    if (!collectionType.isArray()) {
      return SIList.empty();
    }

    ArrayType arrayType = (ArrayType) collectionType;
    if (containsNullType(arrayType.getElementType())) {
      // Java has no syntax for the null type, so no code can create such an array.
      return SIList.empty();
    }
    Type componentType = arrayType.getComponentType();

    SIList<Sequence> candidates;
    if (componentType.isArray()) {
      candidates = createArraySequence(components, componentType);
    } else {
      // Not `isParameterized()`:  a member class with no type parameters of its own, such as
      // `Outer<String>.Inner`, is parameterized but is not an InstantiatedType; use it as the
      // component type unchanged.
      if (componentType instanceof InstantiatedType) {
        // XXX build elementType default construction sequence here, if cannot build one then stop
        InstantiatedType creationType =
            getImplementingTypeForCollection((InstantiatedType) componentType);
        // If element type is C<T extends C<T>, so use T
        if (creationType.isRecursiveType()) {
          // XXX being incautious, argument type might be parameterized
          componentType =
              ((ReferenceArgument) creationType.getTypeArguments().get(0)).getReferenceType();
          if (containsNullType(componentType)) {
            // Java has no syntax for the null type, so no code can create such an array.
            return SIList.empty();
          }
        }
      }
      candidates = components.getSequencesForType(componentType);
    }

    int length;
    if (candidates.isEmpty()) {
      // No sequences that produce appropriate component values found,
      // if null allowed, create an array containing null, otherwise create empty array
      SIList<Sequence> seqList;
      if (!GenInputsAbstract.forbid_null && !Randomness.weightedCoinFlip(0.5)) {
        seqList =
            SIList.singleton(
                new Sequence()
                    .extend(TypedOperation.createNullOrZeroInitializationForType(componentType)));
      } else {
        seqList = SIList.empty();
      }
      length = seqList.size();
      candidates = seqList;
    } else {
      length = Randomness.nextRandomInt(MAX_LENGTH + 1);
    }

    TupleSequence elementsSequence =
        TupleSequence.createElementsSequence(candidates, length, componentType);
    Sequence s = createAnArray(elementsSequence, componentType, length);
    assert s != null;
    return SIList.singleton(s);
  }

  /**
   * Returns true if the given type is the null type or contains it as an array component, a type
   * argument (including one of an enclosing type), or a wildcard bound. Java has no syntax for such
   * a type.
   *
   * @param type the type to test
   * @return true if {@code type} is or contains the null type
   */
  private static boolean containsNullType(Type type) {
    return containsNullType(type, Collections.newSetFromMap(new IdentityHashMap<>()));
  }

  /**
   * Returns true if the given type is the null type or contains it; see {@link
   * #containsNullType(Type)}.
   *
   * @param type the type to test
   * @param visited the types already examined, compared by identity, so that a type object that
   *     occurs more than once, as in both an enclosing type and a type argument, is examined once;
   *     modified by this method
   * @return true if {@code type} is or contains the null type
   */
  private static boolean containsNullType(Type type, Set<Type> visited) {
    if (!visited.add(type)) {
      // The first visit determines the result, and it found no null type, or it would have
      // returned true before visiting this type again.
      return false;
    }
    if (type.equals(JavaTypes.NULL_TYPE)) {
      return true;
    }
    if (type.isArray()) {
      return containsNullType(((ArrayType) type).getComponentType(), visited);
    }
    if (type.isClassOrInterfaceType()) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      // The type arguments of the enclosing type of a member class, as in Outer<String>.Inner, are
      // part of the type.
      ClassOrInterfaceType enclosingType = classType.getEnclosingType();
      if (enclosingType != null && containsNullType(enclosingType, visited)) {
        return true;
      }
      for (TypeArgument argument : classType.getTypeArguments()) {
        if (argument instanceof ReferenceArgument) {
          if (containsNullType(((ReferenceArgument) argument).getReferenceType(), visited)) {
            return true;
          }
        } else if (argument instanceof WildcardArgument) {
          ParameterBound bound = ((WildcardArgument) argument).getTypeBound();
          if (bound instanceof ReferenceBound
              && containsNullType(((ReferenceBound) bound).getBoundType(), visited)) {
            return true;
          }
        }
      }
    }
    return false;
  }

  /**
   * Returns the element type of the given collection type. It is the type argument of the {@code
   * Collection} supertype of {@code collectionType}, which can differ from the type arguments of
   * {@code collectionType}. For example, if {@code class Bag<K, V> extends AbstractCollection<V>},
   * then the element type of {@code Bag<Integer, String>} is {@code String}.
   *
   * @param collectionType a subtype of {@code Collection}
   * @return the element type of {@code collectionType}, which is {@code Object} if {@code
   *     collectionType} inherits from {@code Collection} via a raw type
   */
  private static ReferenceType getElementType(InstantiatedType collectionType) {
    InstantiatedType supertype = collectionType.getMatchingSupertype(JDKTypes.COLLECTION_TYPE);
    if (supertype == null) {
      return JavaTypes.OBJECT_TYPE;
    }
    TypeArgument argumentType = supertype.getTypeArguments().get(0);
    assert argumentType instanceof ReferenceArgument
        : "Type argument " + argumentType + " should be a reference type";
    return ((ReferenceArgument) argumentType).getReferenceType();
  }

  /**
   * Returns a sequence that creates a Collection. The collection is empty if no existing sequence
   * creates an element or if a generated test cannot name the element type. For example, a test
   * outside the package of {@code Entry} cannot name the element type of {@code public class
   * Registry<T> extends ArrayList<Entry>} if {@code Entry} is package-private.
   *
   * @param componentManager the component manager for selecting values
   * @param collectionType the type for collection
   * @return a sequence that creates a collection of type {@code collectionType}, or null if {@code
   *     collectionType} contains the null type or has no public default constructor
   */
  /*package*/ static @Nullable Sequence createCollection(
      ComponentManager componentManager, InstantiatedType collectionType) {

    if (containsNullType(collectionType)) {
      // Java has no syntax for the null type, so no code can create such a collection.
      return null;
    }
    ReferenceType elementType = getElementType(collectionType);

    // select implementing Collection type and instantiate
    InstantiatedType implementingType = getImplementingTypeForCollection(collectionType);

    SIList<Sequence> candidates = componentManager.getSequencesForType(elementType);
    int length = 0;
    if (!candidates.isEmpty()) {
      length = Randomness.nextRandomInt(Math.min(candidates.size(), MAX_LENGTH)) + 1;
    }
    assert !candidates.isEmpty() || length == 0 : "if there are no candidates, length must be zero";
    TupleSequence elementsSequence =
        TupleSequence.createElementsSequence(candidates, length, elementType);

    // build sequence to create a Collection object
    Sequence creationSequence = createCollectionCreationSequence(implementingType, elementType);
    if (creationSequence == null) {
      return null;
    }

    if (!componentManager.getAccessibility().isAccessible(elementType)) {
      // The code that adds an element mentions the element type, so it would not compile.
      return creationSequence;
    }

    if (!elementType.isParameterized()
        && !(elementType.isArray() && ((ArrayType) elementType).hasParameterizedElementType())) {
      // build sequence to create array of element type
      int totStatements = 0;
      List<Sequence> inputSequences = new ArrayList<>(2);
      List<Integer> variableIndices = new ArrayList<>(2);
      Sequence inputSequence = createAnArray(elementsSequence, elementType, length);
      inputSequences.add(inputSequence);
      int inputIndex = totStatements + inputSequence.getLastVariable().index;
      totStatements += inputSequence.size();
      inputSequences.add(creationSequence);
      int creationIndex = totStatements + creationSequence.getLastVariable().index;
      variableIndices.add(creationIndex);
      variableIndices.add(inputIndex);

      // call Collections.addAll(c, inputArray)
      TypedOperation addOperation = getCollectionAddAllOperation(elementType);
      return Sequence.createSequence(addOperation, inputSequences, variableIndices);
    } else {
      final TypedOperation addOperation = getAddOperation(collectionType, elementType);
      SequenceExtender addExtender =
          new SequenceExtender() {
            @Override
            public Sequence extend(Sequence addSequence, int creationIndex, int index, int i) {
              List<Variable> inputs = new ArrayList<>(2);
              inputs.add(addSequence.getVariable(creationIndex));
              inputs.add(addSequence.getVariable(index));
              return addSequence.extend(addOperation, inputs);
            }
          };
      return buildAddSequence(creationSequence, elementsSequence, addExtender);
    }
  }

  /** Extends a sequence by one or more statements that add an element to a collection or array. */
  @SuppressWarnings("PMD.ImplicitFunctionalInterface")
  private interface SequenceExtender {
    /**
     * Returns {@code addSequence}, extended by one or more statements that add one element to the
     * collection or array.
     *
     * @param addSequence the sequence to extend
     * @param creationIndex the index, in {@code addSequence}, of the variable holding the
     *     collection or array
     * @param index the index, in {@code addSequence}, of the variable holding the element to add
     * @param i the position within the collection or array at which to add the element; the
     *     collection implementation ignores it, because it appends the element via {@code add}
     * @return {@code addSequence}, extended to add the element
     */
    Sequence extend(Sequence addSequence, int creationIndex, int index, int i);
  }

  /**
   * Returns a sequence that creates a list or array. The resulting sequence consists of the two
   * given sequences, augmented by N invocations of addSequenceExtender, where N is the size of
   * elementsSequence.outputIndices.
   *
   * @param creationSequence creates an empty array or list
   * @param elementsSequence a tuple-producing sequence; produces the elements of the result
   * @param addSequenceExtender creates {@code a[i]=e} (for an array) or {@code l.add(e)} (for a
   *     list)
   * @return a sequence that creates an array or list that contains all the elements produced by
   *     elementsSequence
   */
  private static Sequence buildAddSequence(
      Sequence creationSequence,
      TupleSequence elementsSequence,
      SequenceExtender addSequenceExtender) {
    List<Sequence> inputSequences = new ArrayList<>(2);
    inputSequences.add(elementsSequence.sequence);
    inputSequences.add(creationSequence);
    Sequence addSequence = Sequence.concatenate(inputSequences);
    int creationIndex = addSequence.getLastVariable().index;
    int i = 0;
    for (int index : elementsSequence.getOutputIndices()) {
      addSequence = addSequenceExtender.extend(addSequence, creationIndex, index, i);
      i++;
    }
    return addSequence;
  }

  /**
   * Creates the creation sequence for a collection with the given type and element type.
   *
   * @param implementingType the collection type
   * @param elementType the type of the elements
   * @return a {@link Sequence} that creates a collection of {@code implementingType}
   */
  private static Sequence createCollectionCreationSequence(
      InstantiatedType implementingType, ReferenceType elementType) {
    Sequence creationSequence = new Sequence();
    List<Variable> creationInputs = new ArrayList<>(1);
    TypedOperation creationOperation;
    if (implementingType.isInstantiationOf(JDKTypes.ENUM_SET_TYPE)) {
      NonreceiverTerm classLiteral =
          new NonreceiverTerm(JavaTypes.CLASS_TYPE, elementType.getRuntimeClass());
      creationSequence =
          creationSequence.extend(TypedOperation.createNonreceiverInitialization(classLiteral));
      creationInputs.add(creationSequence.getLastVariable());
      creationOperation = getEnumSetCreation(implementingType);
    } else {
      Constructor<?> constructor = getDefaultConstructor(implementingType);
      if (constructor == null) {
        return null;
      }
      ConstructorCall op = new ConstructorCall(constructor);
      // TODO: set executableSpecification?
      creationOperation =
          new TypedClassOperation(op, implementingType, new TypeTuple(), implementingType);
    }
    return creationSequence.extend(creationOperation, creationInputs);
  }

  /**
   * Creates a sequence that builds an array of the given element type using sequences from the
   * given list of candidates.
   *
   * @param elementsSequence the sequence creating element values
   * @param elementType the type of elements for the array; neither the null type nor an array whose
   *     element type is the null type, which Java has no syntax for
   * @param length the length of the array
   * @return a sequence that creates an array with the given element type
   */
  private static Sequence createAnArray(
      TupleSequence elementsSequence, Type elementType, int length) {
    assert !elementType.equals(JavaTypes.NULL_TYPE)
            && !(elementType.isArray()
                && ((ArrayType) elementType).getElementType().equals(JavaTypes.NULL_TYPE))
        : "cannot create an array of the null type: " + elementType;

    ArrayType arrayType = ArrayType.ofComponentType(elementType);
    if (!elementType.isParameterized()
        && !(elementType.isArray() && ((ArrayType) elementType).hasParameterizedElementType())) {
      TypedOperation creationOperation =
          TypedOperation.createInitializedArrayCreation(arrayType, length);
      return Sequence.createSequence(creationOperation, elementsSequence);
    } else {
      Sequence createSequence = createGenericArrayCreationSequence(arrayType, length);
      final TypedOperation arrayElementAssignment =
          TypedOperation.createArrayElementAssignment(arrayType);
      SequenceExtender addExtender =
          new SequenceExtender() {
            @Override
            public Sequence extend(Sequence addSequence, int creationIndex, int index, int i) {
              addSequence =
                  addSequence.extend(
                      TypedOperation.createPrimitiveInitialization(JavaTypes.INT_TYPE, i));
              List<Variable> inputs = new ArrayList<>(3);
              inputs.add(addSequence.getVariable(creationIndex));
              inputs.add(addSequence.getLastVariable());
              inputs.add(addSequence.getVariable(index));
              return addSequence.extend(arrayElementAssignment, inputs);
            }
          };
      return buildAddSequence(createSequence, elementsSequence, addExtender);
    }
  }

  /**
   * Creates a {@link Sequence} for creating an array with parameterized type. Resulting code looks
   * like {@code (ElementType[])new RawElementType[dim0]}. Note that the {@code SuppressWarnings}
   * annotation is added when the assignment with the cast is output.
   *
   * @param arrayType the type of the array
   * @param length the length of the array to be created
   * @return the sequence to create an array with the given element type and length
   */
  private static Sequence createGenericArrayCreationSequence(ArrayType arrayType, int length) {

    ArrayType rawArrayType = arrayType.getRawTypeArray();

    Sequence creationSequence = new Sequence();

    // new RawElementType[length]
    List<Variable> input = new ArrayList<>(1);

    TypedOperation lengthTerm =
        TypedOperation.createNonreceiverInitialization(
            new NonreceiverTerm(JavaTypes.INT_TYPE, length));
    creationSequence = creationSequence.extend(lengthTerm, Collections.emptyList());
    input.add(creationSequence.getLastVariable());

    TypedOperation creationOperation = TypedOperation.createArrayCreation(rawArrayType);
    creationSequence = creationSequence.extend(creationOperation, input);

    TypedOperation castOperation = TypedOperation.createCast(rawArrayType, arrayType);
    input = Collections.singletonList(creationSequence.getLastVariable());
    creationSequence = creationSequence.extend(castOperation, input);
    return creationSequence;
  }

  /**
   * Gets the default constructor for a {@link ClassOrInterfaceType}. Returns null if the type has
   * none.
   *
   * @param creationType the class type
   * @return the reflection object for the default constructor of the given type; null, if there is
   *     none
   */
  private static Constructor<?> getDefaultConstructor(ClassOrInterfaceType creationType) {
    Constructor<?> constructor;
    try {
      constructor = creationType.getRuntimeClass().getConstructor();
    } catch (NoSuchMethodException e) {
      return null;
    }
    return constructor;
  }

  /**
   * Constructs an implementing type for an abstract subtype of {@code java.util.Collection} using
   * the {@link JDKTypes#getImplementingTypeForCollection(ParameterizedType)} method. Otherwise,
   * returns the given type.
   *
   * <p>Note: this should ensure that the type has some mechanism for constructing an object
   *
   * @param elementType the type
   * @return a non-abstract subtype of the given type, or the original type
   */
  private static InstantiatedType getImplementingTypeForCollection(InstantiatedType elementType) {
    InstantiatedType creationType = elementType;
    if (elementType.getGenericClassType().isSubtypeOfOrEqualTo(JDKTypes.COLLECTION_TYPE)
        && elementType.getPackage().equals(JDKTypes.COLLECTION_TYPE.getPackage())) {
      GenericClassType implementingType = JDKTypes.getImplementingTypeForCollection(elementType);
      List<TypeArgument> elementTypeArgs = elementType.getTypeArguments();
      List<ReferenceType> typeArgumentList = new ArrayList<>(elementTypeArgs.size());
      for (TypeArgument argument : elementTypeArgs) {
        if (argument instanceof ReferenceArgument) {
          typeArgumentList.add(((ReferenceArgument) argument).getReferenceType());
          continue;
        } else if (argument instanceof WildcardArgument) {
          // This is limiting because it always uses the bound.  Other instantiations are possible.
          ParameterBound bound = ((WildcardArgument) argument).getTypeBound();
          if (bound instanceof ReferenceBound) {
            typeArgumentList.add(((ReferenceBound) bound).getBoundType());
            continue;
          } else {
            throw new RandoopBug(
                String.format(
                    "can't handle wildcard with bound %s: %s",
                    StringsPlume.toStringAndClass(bound), StringsPlume.toStringAndClass(argument)));
          }
        }
        throw new RandoopBug(
            String.format(
                "unexpected argument of %s: %s",
                elementType, StringsPlume.toStringAndClass(argument)));
      }
      creationType = implementingType.instantiate(typeArgumentList);
    }
    return creationType;
  }

  /**
   * Create the operation needed to create an empty EnumSet of the given type.
   *
   * @param creationType the EnumSet type
   * @return the empty EnumSet with the given type
   */
  private static TypedOperation getEnumSetCreation(ParameterizedType creationType) {
    Class<?> enumsetClass = JDKTypes.ENUM_SET_TYPE.getRuntimeClass();
    Method method;
    try {
      method = enumsetClass.getMethod("noneOf", JavaTypes.CLASS_TYPE.getRuntimeClass());
    } catch (NoSuchMethodException e) {
      throw new RandoopBug("Can't find \"noneOf\" method for EnumSet: ", e);
    }
    MethodCall op = new MethodCall(method);
    List<Type> paramTypes = Collections.singletonList(JavaTypes.CLASS_TYPE);
    return new TypedClassOperation(op, creationType, new TypeTuple(paramTypes), creationType);
  }

  /**
   * Create a method call operation for the {@code add()} method of the given collection type.
   *
   * @param collectionType the collection type
   * @param elementType the element type of the collection
   * @return an operation to add elements to the collection type
   */
  private static TypedOperation getAddOperation(
      ParameterizedType collectionType, ReferenceType elementType) {
    Method addMethod;
    try {
      addMethod = collectionType.getRuntimeClass().getMethod("add", Object.class);
    } catch (NoSuchMethodException e) {
      throw new RandoopBug("Can't find add() method for " + collectionType, e);
    }
    MethodCall op = new MethodCall(addMethod);
    List<Type> arguments = new ArrayList<>(2);
    arguments.add(collectionType);
    arguments.add(elementType);
    // TODO: set executableSpecification
    return new TypedClassOperation(
        op, collectionType, new TypeTuple(arguments), JavaTypes.BOOLEAN_TYPE);
  }

  /**
   * Create the operation to call {@link java.util.Collections#addAll(Collection, Object[])} that
   * allows initialization of a {@link Collection} object.
   *
   * @param elementType the element type of the collection
   * @return the operation to initialize a collection from an array
   */
  private static TypedOperation getCollectionAddAllOperation(ReferenceType elementType) {
    Class<?> collectionsClass = Collections.class;
    Method method;
    try {
      method =
          collectionsClass.getMethod(
              "addAll", JDKTypes.COLLECTION_TYPE.getRuntimeClass(), (new Object[] {}).getClass());
    } catch (NoSuchMethodException e) {
      throw new RandoopBug("Can't find Collections.addAll method", e);
    }
    MethodCall op = new MethodCall(method);
    assert method.getTypeParameters().length == 1 : "method should have one type parameter";
    List<Type> paramTypes = new ArrayList<>(2);
    ParameterizedType collectionType = JDKTypes.COLLECTION_TYPE.instantiate(elementType);

    paramTypes.add(collectionType);
    paramTypes.add(ArrayType.ofComponentType(elementType));

    // TODO: set executableSpecification
    return new TypedClassOperation(
        op,
        ClassOrInterfaceType.forClass(collectionsClass),
        new TypeTuple(paramTypes),
        JavaTypes.BOOLEAN_TYPE);
  }
}
