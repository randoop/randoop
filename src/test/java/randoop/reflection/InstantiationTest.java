package randoop.reflection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.junit.After;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.main.ClassNameErrorHandler;
import randoop.main.RandoopClassNameError;
import randoop.main.ThrowClassNameError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.intersectiontypes.AccessibleInterval;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.InstantiatedType;
import randoop.types.JDKTypes;
import randoop.types.JavaTypes;
import randoop.types.ParameterBound;
import randoop.types.ParameterizedType;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.types.TypeVariable;
import randoop.util.Randomness;

/** Tests instantiation of type parameters by OperationModel. */
public class InstantiationTest {

  /**
   * Resets the random seed, which some tests of this class set and then advance, so that the random
   * choices of a later test do not depend on which tests of this class ran before it, even if a
   * test fails.
   */
  @After
  public void resetSeed() {
    Randomness.setSeed(0);
  }

  @SuppressWarnings("signature:argument") // string concatenation
  @Test
  public void testGenericBounds() {
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    String packageName = "randoop.reflection";
    classnames.add(packageName + "." + "GenericBounds");
    classnames.add(packageName + "." + "TW");
    classnames.add(packageName + "." + "SW");
    classnames.add(packageName + "." + "UW");
    classnames.add(packageName + "." + "VW");
    classnames.add(packageName + "." + "WW");
    classnames.add(packageName + "." + "XW");
    classnames.add(packageName + "." + "YW");
    classnames.add(packageName + "." + "RML");

    String classname = packageName + "." + "GenericBounds";
    Set<String> methodNames = new LinkedHashSet<>();
    methodNames.add(classname + "." + "m00");
    methodNames.add(classname + "." + "m01");
    methodNames.add(classname + "." + "m02");
    methodNames.add(classname + "." + "m03");
    methodNames.add(classname + "." + "m04");
    methodNames.add(classname + "." + "m05");
    methodNames.add(classname + "." + "m06");
    methodNames.add(classname + "." + "m07");
    methodNames.add(classname + "." + "m08");
    //    methodNames.add("m09");
    System.out.println("Note: test for m09 is disabled until have constraint propagation working");
    methodNames.add(classname + "." + "m10");
    methodNames.add(classname + "." + "m11");
    methodNames.add(classname + "." + "m12");
    methodNames.add("randoop.reflection.RML.getZ");
    methodNames.add("randoop.reflection.RML.setZ");
    methodNames.add("java.lang.Object.getClass");

    OperationModel model = createModel(classnames, packageName);

    Set<TypedOperation> classOperations = new LinkedHashSet<>();
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    getOperations(model, classOperations, inputTypes);

    int expectedClassCount = classnames.size() + 1;
    assertEquals(expectedClassCount, model.getClassTypes().size());

    int methodCount = 0;
    for (TypedOperation operation : classOperations) {
      if (operation.isMethodCall()) {
        assertTrue(
            "method name " + operation.getName() + " should be in expected list",
            methodNames.contains(operation.getName()));
        methodCount++;
      }
    }
    assertEquals(methodNames.size(), methodCount);
  }

  /*
   * This test fails if {@code D_BST} is removed since model always chooses {@code String} for
   * parameter to {@code BST} and without {@code D_BST} there is no class that implements {@code
   * C_BST<String>}.
   *
   * <p>It should be possible for it to pass with {@code B_BST}.
   */
  /*
  @Test
  public void testOperationInstantiation() {
    Set<String> classnames = new LinkedHashSet<>();
    String packageName = "randoop.reflection";
    classnames.add(packageName + "." + "BST");
    classnames.add(packageName + "." + "B_BST");
    classnames.add(packageName + "." + "D_BST");

    OperationModel model = createModel(classnames, packageName);

    int expectedClassCount = classnames.size() + 1;
    assertEquals(expectedClassCount, model.getClassTypes().size());

    Set<TypedOperation> classOperations = new LinkedHashSet<>();
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    getOperations(model, classOperations, inputTypes);

    int methodCount = 0;
    for (TypedOperation operation : classOperations) {
      if (operation.isMethodCall()) {
        methodCount++;
        if (!operation.getName().equals("m")) {
          fail("should only have method m, got " + operation.getName());
        }
      }
    }
    // XXX this should be 1, but running on Travis-CI using 1.8.0_101 misses the method,
    //    while running on my machine with 1.8.0_102 finds it.
    assertThat("expect one method", methodCount, isOneOf(0, 1));
  }
  */
  /*
  @Test
  public void testRecursiveInstantiation() {
    Set<String> classnames = new LinkedHashSet<>();
    String packageName = "randoop.reflection";
    classnames.add(packageName + "." + "BMB");
    classnames.add(packageName + "." + "AI");
    classnames.add(packageName + "." + "AT");

    OperationModel model = createModel(classnames, packageName);

    int expectedClassCount = classnames.size() + 1;
    assertEquals(expectedClassCount, model.getClassTypes().size());

    for (ClassOrInterfaceType type : model.getClassTypes()) {
      assertThat(
          "class name one of BMB, AI, AT, or Object",
          type.getSimpleName(),
          isOneOf("BMB", "AI", "AT", "Object"));
    }
  }
  */
  /*
  @Test
  public void testSortedSet() {
    Set<String> classnames = new LinkedHashSet<>();
    String packageName = "randoop.reflection";
    classnames.add(packageName + "." + "OrderedSet");
    classnames.add(packageName + "." + "SetUtility");
    OperationModel model = createModel(classnames, packageName);
    int expectedClassCount = classnames.size() + 1;
    assertEquals(expectedClassCount, model.getClassTypes().size());

    Set<TypedOperation> classOperations = new LinkedHashSet<>();
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    try {
      addTypes(Type.forName("randoop.reflection.StringComparator"), inputTypes);
    } catch (ClassNotFoundException  | NoClassDefFoundError e) {
      fail("cannot build type for comparator");
    }
    Set<String> nullOKNames = new HashSet<>();
    nullOKNames.add("forEach");
    nullOKNames.add("removeIf");
    getOperations(model, classOperations, inputTypes, nullOKNames);

    int count = 0;
    for (TypedOperation operation : classOperations) {
      assertFalse("should not be generic " + operation, operation.getInputTypes().isGeneric());
      assertFalse("should not have wildcards" + operation, operation.getInputTypes().hasWildcardArgument());
      count++;
    }
    assertEquals(24, count);

  }
  */

  /** Based on issue #1889: a type parameter bounded by its declaring type applied to a wildcard. */
  @Test
  public void testWildcardBoundInstantiation() {
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add("randoop.reflection.WildcardBoundBuilder");
    classnames.add("randoop.reflection.ConcreteWildcardBoundBuilder");
    OperationModel model = createModel(classnames, "randoop.reflection");

    Set<TypedOperation> classOperations = new LinkedHashSet<>();
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    getOperations(model, classOperations, inputTypes);

    // WildcardBoundBuilder<ConcreteWildcardBoundBuilder>
    InstantiatedType expectedType =
        GenericClassType.forClass(WildcardBoundBuilder.class)
            .instantiate(ClassOrInterfaceType.forClass(ConcreteWildcardBoundBuilder.class));
    boolean foundCreate = false;
    for (TypedOperation operation : classOperations) {
      if (operation.getName().endsWith(".create")
          && ((TypedClassOperation) operation).getDeclaringType().getRuntimeClass()
              == WildcardBoundBuilder.class) {
        // The operation is an instantiation of the generic create, not the generic one itself.
        assertFalse(operation + " should be instantiated", operation.isGeneric());
        assertEquals(
            operation + " should return WildcardBoundBuilder<ConcreteWildcardBoundBuilder>",
            GenericClassType.forClass(WildcardBoundBuilder.class)
                .instantiate(ClassOrInterfaceType.forClass(ConcreteWildcardBoundBuilder.class)),
            operation.getOutputType());
        foundCreate = true;
        // The receiver and return types are specialized, not erased.
        assertEquals(expectedType, operation.getInputTypes().get(0));
        assertEquals(expectedType, operation.getOutputType());
      }
    }
    assertTrue("should instantiate WildcardBoundBuilder.create", foundCreate);
  }

  /** Based on a case from imglib2. */
  @Test
  public void testIntersectionType() {
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add("randoop.reflection.intersectiontypes.ExtendedBase");
    Package pkg = randoop.reflection.intersectiontypes.ExtendedBase.class.getPackage();
    assertNotNull(pkg);
    OperationModel model = createModel(classnames, pkg.getName());

    Set<TypedOperation> classOperations = new LinkedHashSet<>();
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    addTypes(ClassOrInterfaceType.forClass(AccessibleInterval.class), inputTypes);
    Set<String> nullOKNames = new HashSet<>();
    getOperations(model, classOperations, inputTypes, nullOKNames);

    assertFalse(classOperations.isEmpty());
    for (TypedOperation operation : classOperations) {
      assertFalse("should not be generic " + operation, operation.getInputTypes().isGeneric(false));
      assertFalse(
          "should not have wildcards" + operation, operation.getInputTypes().hasWildcardArgument());
    }
  }

  /** Based on a case from Apache Commons Collections. */
  @Test
  public void testCaptureConvInstantiation() {
    Set<@ClassGetName String> classnames = new LinkedHashSet<>();
    classnames.add("randoop.reflection.CaptureInstantiationCase");
    OperationModel model = createModel(classnames, "randoop.reflection");
    Set<TypedOperation> classOperations = new LinkedHashSet<>();
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    addTypes(ClassOrInterfaceType.forClass(AnIterable.class), inputTypes);
    Substitution subst;
    GenericClassType predicateType =
        GenericClassType.forClass(CaptureInstantiationCase.LocalPredicate.class);
    subst = new Substitution(predicateType.getTypeParameters(), JavaTypes.SERIALIZABLE_TYPE);
    addTypes(predicateType.substitute(subst), inputTypes);
    GenericClassType onePredicateType =
        GenericClassType.forClass(CaptureInstantiationCase.OnePredicate.class);
    subst = new Substitution(onePredicateType.getTypeParameters(), JavaTypes.SERIALIZABLE_TYPE);
    InstantiatedType oneSerializablePredicateType = onePredicateType.substitute(subst);
    addTypes(oneSerializablePredicateType, inputTypes);
    subst =
        new Substitution(
            JDKTypes.TREE_SET_TYPE.getTypeParameters(),
            (ReferenceType) oneSerializablePredicateType);
    addTypes(JDKTypes.TREE_SET_TYPE.substitute(subst), inputTypes);
    subst =
        new Substitution(
            predicateType.getTypeParameters(), (ReferenceType) oneSerializablePredicateType);
    addTypes(predicateType.substitute(subst), inputTypes);

    Set<String> nullOKNames = new HashSet<>();
    getOperations(model, classOperations, inputTypes, nullOKNames);
    assertFalse(classOperations.isEmpty());
    for (TypedOperation operation : classOperations) {
      if (operation.getName().equals("filter")) {
        assertFalse(operation.isGeneric());
      }
      if (operation.getName().equals("oneOf")) {
        assertFalse(operation.isGeneric());
      }
    }
  }

  /**
   * Tests the instantiation of type variables whose bounds mention other type variables of the same
   * method: each instantiation succeeds and satisfies the bounds, whatever the random choices.
   */
  @Test
  public void testRelatedBoundsInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation widen =
        TypedOperation.forMethod(RelatedBoundsCase.class.getMethod("widen", Object.class));
    TypedClassOperation chain =
        TypedOperation.forMethod(
            RelatedBoundsCase.class.getMethod("chain", Object.class, Object.class));

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);

      // <K, V extends K> K widen(V)
      TypedClassOperation widenInstance = instantiator.instantiate(widen);
      assertNotNull("instantiation failed for " + widen, widenInstance);
      assertFalse(
          widenInstance + " should not be generic",
          widenInstance.isGeneric(/* ignoreWildcards= */ true));
      Type k = widenInstance.getOutputType();
      Type v = widenInstance.getInputTypes().get(0);
      assertTrue(v + " should be a subtype of " + k, v.isSubtypeOfOrEqualTo(k));

      // <A, B extends A, C extends B> A chain(B, C)
      TypedClassOperation chainInstance = instantiator.instantiate(chain);
      assertNotNull("instantiation failed for " + chain, chainInstance);
      assertFalse(
          chainInstance + " should not be generic",
          chainInstance.isGeneric(/* ignoreWildcards= */ true));
      Type a = chainInstance.getOutputType();
      Type b = chainInstance.getInputTypes().get(0);
      Type c = chainInstance.getInputTypes().get(1);
      assertTrue(b + " should be a subtype of " + a, b.isSubtypeOfOrEqualTo(a));
      assertTrue(c + " should be a subtype of " + b, c.isSubtypeOfOrEqualTo(b));
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests that the instantiation of {@code <K, V> Map<K, V> unmodifiableMap(Map<? extends K, ?
   * extends V>)} respects the bounds of the capture variables that it instantiates from an input
   * type: the key type of the argument is a subtype of the key type of the result, even though many
   * candidate types for {@code K} are incompatible with it.
   */
  @Test
  public void testCaptureBoundsInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    addTypes(
        JDKTypes.HASH_MAP_TYPE.instantiate(
            JavaTypes.INT_TYPE.toBoxedPrimitive(), JavaTypes.STRING_TYPE),
        inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation unmodifiableMap =
        TypedOperation.forMethod(Collections.class.getMethod("unmodifiableMap", Map.class));

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(unmodifiableMap);
      assertNotNull("instantiation failed for " + unmodifiableMap, instance);
      InstantiatedType argType = (InstantiatedType) instance.getInputTypes().get(0);
      InstantiatedType resultType = (InstantiatedType) instance.getOutputType();
      for (int i = 0; i < 2; i++) {
        Type argTypeArgument =
            ((ReferenceArgument) argType.getTypeArguments().get(i)).getReferenceType();
        Type resultTypeArgument =
            ((ReferenceArgument) resultType.getTypeArguments().get(i)).getReferenceType();
        assertTrue(
            argTypeArgument + " should be a subtype of " + resultTypeArgument,
            argTypeArgument.isSubtypeOfOrEqualTo(resultTypeArgument));
      }
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests that a type variable that occurs only in wildcard bounds can be instantiated by a type
   * argument of an input type, even if that type argument is not itself an input type.
   */
  @Test
  public void testInferredTypeArgumentInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    // The input types include List<Integer>, but not Integer.
    InstantiatedType integerList =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.INT_TYPE.toBoxedPrimitive());
    addTypes(integerList, inputTypes);
    assertFalse(inputTypes.contains(JavaTypes.INT_TYPE.toBoxedPrimitive()));
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    // <T> void copy(List<? super T>, List<? extends T>)
    Method copyMethod = Collections.class.getMethod("copy", List.class, List.class);
    TypedClassOperation copy = TypedOperation.forMethod(copyMethod);
    TypeVariable t = TypeVariable.forType(copyMethod.getTypeParameters()[0]);
    for (int seed = 0; seed < 10; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation copyInstance = instantiator.instantiate(copy);
      assertNotNull("instantiation failed for " + copy, copyInstance);
      assertFalse(copyInstance.isGeneric(/* ignoreWildcards= */ true));
      // The inferred signature accepts the available List<Integer> for both parameters.
      for (int i = 0; i < 2; i++) {
        Type parameterType = copyInstance.getInputTypes().get(i);
        assertTrue(
            parameterType + " should accept " + integerList,
            parameterType.isAssignableFrom(integerList));
      }
      // The parameter types do not show whether T is instantiated, because T occurs only in the
      // bounds of the wildcards, so check the substitution.
      Randomness.setSeed(seed);
      Substitution substitution =
          instantiator.selectOperationSubstitution(
              copy.applyCaptureConversion(), copy, Substitution.EMPTY);
      assertNotNull("no substitution for " + copy, substitution);
      assertEquals(JavaTypes.INT_TYPE.toBoxedPrimitive(), substitution.get(t));
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests that a parameter type that would map a type variable to two different types does not
   * cause an exception.
   */
  @Test
  public void testConflictingInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(
        GenericClassType.forClass(java.util.Map.class)
            .instantiate(JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive()),
        inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation sameKeyAndValue =
        TypedOperation.forMethod(
            RelatedBoundsCase.class.getMethod("sameKeyAndValue", java.util.Map.class));
    for (int seed = 0; seed < 10; seed++) {
      Randomness.setSeed(seed);
      // Map<String, Integer> is the only Map in the input types, and it is not a Map<X, X>.
      assertNull(instantiator.instantiate(sameKeyAndValue));
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests the instantiation of a type variable that is instantiated by matching a parameterized
   * parameter type, and whose bound mentions two type variables that remain to be instantiated: the
   * instantiation satisfies that bound, whatever the random choices.
   */
  @Test
  public void testMatchedVariableBoundInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    InstantiatedType mapType =
        JDKTypes.HASH_MAP_TYPE.instantiate(
            JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive());
    InstantiatedType listOfMaps = JDKTypes.ARRAY_LIST_TYPE.instantiate(mapType);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    addTypes(listOfMaps, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    // <K, V, M extends Map<K, V>> Map<K, V> someMap(Collection<M>)
    TypedClassOperation someMap =
        TypedOperation.forMethod(RelatedBoundsCase.class.getMethod("someMap", Collection.class));

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(someMap);
      assertNotNull("instantiation failed for " + someMap, instance);
      // M := HashMap<String, Integer> satisfies M extends Map<K, V> only if K := String and
      // V := Integer.
      assertEquals(JDKTypes.COLLECTION_TYPE.instantiate(mapType), instance.getInputTypes().get(0));
      assertEquals(
          JDKTypes.MAP_TYPE.instantiate(
              JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive()),
          instance.getOutputType());
    }
    Randomness.setSeed(0);
  }

  /**
   * As {@link #testMatchedVariableBoundInstantiation()}, but the type arguments of the matched type
   * are not input types: they are candidates because they are type arguments of the matched type,
   * whose bound mentions two uninstantiated type variables.
   */
  @Test
  public void testMatchedVariableJointBoundArgumentInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    InstantiatedType mapType =
        JDKTypes.HASH_MAP_TYPE.instantiate(
            JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive());
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JDKTypes.ARRAY_LIST_TYPE.instantiate(mapType), inputTypes);
    assertFalse(inputTypes.contains(JavaTypes.STRING_TYPE));
    assertFalse(inputTypes.contains(JavaTypes.INT_TYPE.toBoxedPrimitive()));
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    // <K, V, M extends Map<K, V>> Map<K, V> someMap(Collection<M>)
    TypedClassOperation someMap =
        TypedOperation.forMethod(RelatedBoundsCase.class.getMethod("someMap", Collection.class));

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(someMap);
      assertNotNull("instantiation failed for " + someMap, instance);
      // M := HashMap<String, Integer> satisfies M extends Map<K, V> only if K := String and
      // V := Integer.  String and Integer are not input types, so TypeInstantiator can obtain them
      // only from the type arguments of HashMap<String, Integer>.
      assertEquals(JDKTypes.COLLECTION_TYPE.instantiate(mapType), instance.getInputTypes().get(0));
      assertEquals(
          JDKTypes.MAP_TYPE.instantiate(
              JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive()),
          instance.getOutputType());
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests the instantiation of a type variable that occurs only in the bound of a type variable
   * that is instantiated by matching a parameterized parameter type, when the only suitable type is
   * a type argument of a supertype of the matched type, and is not an input type.
   */
  @Test
  public void testBoundArgumentInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    ClassOrInterfaceType nodeType = ClassOrInterfaceType.forClass(RelatedBoundsCase.Node.class);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JDKTypes.ARRAY_LIST_TYPE.instantiate(nodeType), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    // <K, V extends Map<K, V>> K selfMapKey(List<V>)
    TypedClassOperation selfMapKey =
        TypedOperation.forMethod(RelatedBoundsCase.class.getMethod("selfMapKey", List.class));

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(selfMapKey);
      assertNotNull("instantiation failed for " + selfMapKey, instance);
      // V := Node satisfies V extends Map<K, V> only if K := Key.
      assertEquals(JDKTypes.LIST_TYPE.instantiate(nodeType), instance.getInputTypes().get(0));
      assertEquals(
          ClassOrInterfaceType.forClass(RelatedBoundsCase.Key.class), instance.getOutputType());
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests the instantiation of a type variable that occurs only in the enclosing type in the bound
   * of a type variable that is instantiated by matching a parameterized parameter type, when the
   * only suitable type is a type argument of that enclosing type, and is not an input type.
   */
  @Test
  public void testOwnerArgumentInstantiation()
      throws NoSuchMethodException, NoSuchFieldException, RandoopSpecificationError {
    InstantiatedType innerListType =
        (InstantiatedType)
            Type.forType(RelatedBoundsCase.class.getField("innerList").getGenericType());
    ReferenceType innerType =
        ((ReferenceArgument) innerListType.getTypeArguments().get(0)).getReferenceType();
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(innerListType, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    // <K, V extends Outer<K>.Inner> K ownerKey(List<V>)
    TypedClassOperation ownerKey =
        TypedOperation.forMethod(RelatedBoundsCase.class.getMethod("ownerKey", List.class));

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(ownerKey);
      assertNotNull("instantiation failed for " + ownerKey, instance);
      // V := Outer<Key>.Inner satisfies V extends Outer<K>.Inner only if K := Key.
      assertEquals(JDKTypes.LIST_TYPE.instantiate(innerType), instance.getInputTypes().get(0));
      assertEquals(
          ClassOrInterfaceType.forClass(RelatedBoundsCase.Key.class), instance.getOutputType());
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests the instantiation of a type variable whose upper bound is a type variable that must be
   * instantiated by a proper supertype of the type of the first type variable.
   */
  @Test
  public void testSupertypeBoundInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    ClassOrInterfaceType derivedType =
        ClassOrInterfaceType.forClass(RelatedBoundsCase.Derived.class);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JDKTypes.ARRAY_LIST_TYPE.instantiate(derivedType), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    // <T extends Comparable<T>, V extends T> T comparableSupertype(List<V>)
    TypedClassOperation comparableSupertype =
        TypedOperation.forMethod(
            RelatedBoundsCase.class.getMethod("comparableSupertype", List.class));

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(comparableSupertype);
      assertNotNull("instantiation failed for " + comparableSupertype, instance);
      // Derived is not Comparable<Derived>, so T := Base.
      assertEquals(JDKTypes.LIST_TYPE.instantiate(derivedType), instance.getInputTypes().get(0));
      assertEquals(
          ClassOrInterfaceType.forClass(RelatedBoundsCase.Base.class), instance.getOutputType());
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests that a type variable whose upper bound is a type variable is not instantiated by a
   * supertype that a generated test cannot name. For {@code <T extends Comparable<T>, V extends T>
   * T comparableSupertype(List<V>)} and the input type {@code List<PublicLeaf>}, only {@code
   * HiddenBase}, which is not public, satisfies the bound of {@code T}.
   */
  @Test
  public void testHiddenSupertypeIsNotCandidate()
      throws NoSuchMethodException, RandoopSpecificationError {
    ClassOrInterfaceType leafType =
        ClassOrInterfaceType.forClass(RelatedBoundsCase.PublicLeaf.class);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JDKTypes.ARRAY_LIST_TYPE.instantiate(leafType), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation comparableSupertype =
        TypedOperation.forMethod(
            RelatedBoundsCase.class.getMethod("comparableSupertype", List.class));

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      assertNull(instantiator.instantiate(comparableSupertype));
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests that a type argument of a supertype of the type of another type variable is not a
   * candidate for a type variable in the result type, if a generated test cannot name it. For
   * {@code <K, V, M extends Map<K, V>> K someKey(Collection<M>)} and the input type {@code
   * List<HiddenMap>}, where {@code HiddenMap} extends {@code HashMap<HiddenMap, String>} and is not
   * public, only {@code HiddenMap} satisfies the bound of {@code M} as the type of {@code K}.
   */
  @Test
  public void testHiddenRelatedTypeIsNotResultType()
      throws NoSuchMethodException, RandoopSpecificationError {
    ClassOrInterfaceType hiddenMap =
        ClassOrInterfaceType.forClass(RelatedBoundsCase.HiddenMap.class);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JDKTypes.ARRAY_LIST_TYPE.instantiate(hiddenMap), inputTypes);
    assertFalse(inputTypes.contains(hiddenMap));
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation someKey =
        TypedOperation.forMethod(RelatedBoundsCase.class.getMethod("someKey", Collection.class));

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      assertNull(instantiator.instantiate(someKey));
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests the instantiation of {@code <T extends Object & Comparable<? super T>> T max(Collection<?
   * extends T>)}, in which the upper bound of the capture variable of the wildcard is a type
   * variable whose bound mentions that type variable.
   */
  @Test
  public void testRecursivelyBoundedCaptureInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JDKTypes.ARRAY_LIST_TYPE.instantiate(JavaTypes.STRING_TYPE), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation max =
        TypedOperation.forMethod(Collections.class.getMethod("max", Collection.class));

    TypedClassOperation instance = instantiator.instantiate(max);
    assertNotNull("instantiation failed for " + max, instance);
    assertEquals(JavaTypes.STRING_TYPE, instance.getOutputType());
    // The capture variable for the wildcard is instantiated, too.
    assertEquals(
        GenericClassType.forClass(Collection.class).instantiate(JavaTypes.STRING_TYPE),
        instance.getInputTypes().get(0));
  }

  /**
   * Tests that an operation is instantiated when one input type instantiates a parameter type
   * consistently, even if many input types map a type variable of the parameter type to two
   * different types.
   */
  @Test
  public void testConsistentAmongConflictingInstantiations()
      throws NoSuchMethodException, RandoopSpecificationError {
    List<ReferenceType> typeArguments = new ArrayList<>();
    typeArguments.add(JavaTypes.STRING_TYPE);
    typeArguments.add(JavaTypes.OBJECT_TYPE);
    typeArguments.add(JavaTypes.INT_TYPE.toBoxedPrimitive());
    typeArguments.add(JavaTypes.LONG_TYPE.toBoxedPrimitive());
    typeArguments.add(JavaTypes.DOUBLE_TYPE.toBoxedPrimitive());
    typeArguments.add(JavaTypes.BOOLEAN_TYPE.toBoxedPrimitive());
    GenericClassType mapType = GenericClassType.forClass(java.util.Map.class);
    Set<Type> inputTypes = new LinkedHashSet<>();
    // Each Map<K, V> with K != V is not a Map<X, X>.
    for (ReferenceType keyType : typeArguments) {
      for (ReferenceType valueType : typeArguments) {
        if (!keyType.equals(valueType)) {
          addTypes(mapType.instantiate(keyType, valueType), inputTypes);
        }
      }
    }
    InstantiatedType stringToString =
        mapType.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    addTypes(stringToString, inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation sameKeyAndValue =
        TypedOperation.forMethod(
            RelatedBoundsCase.class.getMethod("sameKeyAndValue", java.util.Map.class));
    for (int seed = 0; seed < 10; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(sameKeyAndValue);
      assertNotNull("seed " + seed, instance);
      assertEquals(stringToString, instance.getInputTypes().get(0));
    }
    Randomness.setSeed(0);
  }

  /* disabled until fix type parameter management
  @Test
  public void testLazyConversionInstantiation() {
    Set<String> classnames = new LinkedHashSet<>();
    classnames.add("randoop.reflection.LazyConversionInstantiationCase");
    OperationModel model = createModel(classnames, "randoop.reflection");
    Set<TypedOperation> classOperations = new LinkedHashSet<>();
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    Substitution substitution = new Substitution(JDKTypes.TREE_SET_TYPE.getTypeParameters(), (ReferenceType)JavaTypes.STRING_TYPE);
    addTypes(JDKTypes.TREE_SET_TYPE.substitute(substitution), inputTypes);

    Set<String> nullOKNames = new HashSet<>();
    getOperations(model, classOperations, inputTypes, nullOKNames);
    assertFalse(classOperations.isEmpty());

  }
  */

  private OperationModel createModel(Set<@ClassGetName String> classnames, String packageName) {
    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate(packageName);
    ReflectionPredicate reflectionPredicate = new DefaultReflectionPredicate();
    Set<@ClassGetName String> coveredClassnames = new LinkedHashSet<>();
    ClassNameErrorHandler errorHandler = new ThrowClassNameError();
    List<String> literalsFileList = new ArrayList<>();
    OperationModel model = null;
    try {
      model =
          OperationModel.createModel(
              accessibility,
              reflectionPredicate,
              classnames,
              coveredClassnames,
              errorHandler,
              literalsFileList);
    } catch (SignatureParseException e) {
      fail("failed to parse operation: " + e.getMessage());
    } catch (NoSuchMethodException e) {
      fail("did not find method: " + e.getMessage());
    } catch (RandoopClassNameError e) {
      fail("bad class name: " + e.getMessage());
    } catch (RandoopSpecificationError e) {
      fail("bad specification: " + e.getMessage());
    }
    assertNotNull(model);
    return model;
  }

  private void getOperations(
      OperationModel model, Set<TypedOperation> classOperations, Set<Type> inputTypes) {
    getOperations(model, classOperations, inputTypes, new HashSet<String>());
  }

  private void getOperations(
      OperationModel model,
      Set<TypedOperation> classOperations,
      Set<Type> inputTypes,
      Set<String> nullOKNames) {
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);

    Set<TypedClassOperation> genericConstructors = new LinkedHashSet<>();
    // prime the type set by including types from non-generic constructors
    for (TypedOperation operation : model.getOperations()) {
      if (operation.isConstructorCall()) {
        if (operation.isGeneric()) { //
          genericConstructors.add((TypedClassOperation) operation);
        } else {
          addTypes(operation, inputTypes);
        }
      }
    }

    // instantiate generic constructors
    for (TypedClassOperation operation : genericConstructors) {
      TypedClassOperation classOperation = instantiator.instantiate(operation);
      assertNotNull(
          "instantiation of constructor " + operation + " should not be null", classOperation);
      addTypes(classOperation, inputTypes);
    }

    for (TypedOperation operation : model.getOperations()) {
      if (operation.isGeneric()) {
        if (!nullOKNames.contains(operation.getName())) {
          TypedClassOperation classOperation =
              instantiator.instantiate((TypedClassOperation) operation);
          if (!operation.getName().equals("randoop.reflection.GenericBounds.m09")) {
            assertNotNull("instantiation failed for method " + operation, classOperation);
            addTypes(classOperation, inputTypes);
            if (classOperation.isMethodCall()) {
              classOperations.add(classOperation);
            }
          }
        }
      } else {
        if (operation.isMethodCall()) {
          classOperations.add(operation);
        }
      }
    }
  }

  private void addTypes(TypedOperation operation, Set<Type> typeSet) {
    Type outputType = operation.getOutputType();
    if (outputType.isClassOrInterfaceType()) {
      addTypes(outputType, typeSet);
    }
  }

  private void addTypes(Type type, Set<Type> typeSet) {
    if (type.isClassOrInterfaceType()) {
      ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
      if (!(classType.isGeneric() || classType.hasWildcard())) {
        typeSet.addAll(classType.getSupertypesInclusive());
      }
    }
  }

  /**
   * A generic class with a member class.
   *
   * @param <E> the type parameter
   */
  private static class Outer<E> {
    /** A member class with no type parameters of its own. */
    class Inner {}

    /** Another member class with no type parameters of its own, unrelated to {@link Inner}. */
    class Other {}

    /** A member class whose superclass mentions the type parameter of the enclosing class. */
    abstract class ListInner extends java.util.AbstractList<E> {}

    /** A member class with no type parameters of its own, which has a member class. */
    class Mid {
      /** A member class two levels in, with no type parameters of its own. */
      class Deep {}
    }

    /**
     * A member class with a type parameter of its own.
     *
     * @param <U> a type parameter
     */
    class Holder<U> {}

    /**
     * A member class with a type parameter of its own, whose superclass is a member class.
     *
     * @param <U> a type parameter
     */
    class Child<U> extends Inner {}

    /**
     * A member class with a type parameter of its own.
     *
     * @param <T> the type parameter
     */
    class GenericMember<T> {}

    /** A member class with no type parameters of its own, which has a member class. */
    class Middle {
      /** A member class of a member class, with no type parameters of its own. */
      class Deep {}
    }

    /**
     * A method whose parameter type is the generic form of a member class.
     *
     * @param inner an inner object
     */
    @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
    void take(Inner inner) {}
  }

  /**
   * A method whose parameter type is generic only through its enclosing type.
   *
   * @param <E> the type parameter of the enclosing type
   * @param inner an inner object
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <E> void innerParameter(Outer<E>.Inner inner) {}

  /**
   * A method in which the enclosing type of the bound of {@code M} mentions {@code S}, which occurs
   * nowhere else.
   *
   * @param <S> the type argument of the enclosing type of the bound of {@code M}
   * @param <M> the type of the members
   * @param members a list of inner objects
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <S, M extends Outer<S>.Inner> void consumeMember(List<M> members) {}

  /**
   * In {@code <S, M extends Outer<S>.Inner> void consumeMember(List<M>)}, once {@code M} is
   * instantiated to {@code Outer<String>.Inner}, {@code S} can be instantiated to {@code String},
   * the type argument of the enclosing type, even though {@code String} is not an input type.
   */
  @Test
  public void testEnclosingTypeArgumentInstantiation() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("consumeMember", List.class);
    TypedClassOperation operation = TypedOperation.forMethod(m);
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable outerParameter = GenericClassType.forClass(Outer.class).getTypeParameters().get(0);
    ClassOrInterfaceType stringInner =
        genericInner.substitute(new Substitution(outerParameter, JavaTypes.STRING_TYPE));
    Set<Type> inputTypes = new LinkedHashSet<>();
    inputTypes.add(JavaTypes.OBJECT_TYPE);
    addTypes(JDKTypes.ARRAY_LIST_TYPE.instantiate(stringInner), inputTypes);
    assertFalse(inputTypes.contains(JavaTypes.STRING_TYPE));
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypeVariable s = TypeVariable.forType(m.getTypeParameters()[0]);
    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(operation);
      assertNotNull("instantiation failed for " + operation, instance);
      assertEquals(JDKTypes.LIST_TYPE.instantiate(stringInner), instance.getInputTypes().get(0));
      // The parameter types do not show whether S is instantiated, because S occurs only in the
      // bound of M, so check the substitution.
      Randomness.setSeed(seed);
      Substitution substitution =
          instantiator.selectOperationSubstitution(
              operation.applyCaptureConversion(), operation, Substitution.EMPTY);
      assertNotNull("no substitution for " + operation, substitution);
      assertEquals(JavaTypes.STRING_TYPE, substitution.get(s));
    }
    Randomness.setSeed(0);
  }

  /**
   * In {@code <E> void innerParameter(Outer<E>.Inner inner)}, the parameter type is a member class
   * with no type parameters of its own, which is generic only through its enclosing type.
   */
  @Test
  public void testNonParameterizedMemberClassParameter() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("innerParameter", Outer.Inner.class);
    TypedClassOperation operation = TypedOperation.forMethod(m);
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    assertTrue(genericInner.isGeneric());
    assertFalse(genericInner instanceof ParameterizedType);
    // Outer<String>.Inner.
    TypeVariable outerParameter = GenericClassType.forClass(Outer.class).getTypeParameters().get(0);
    ClassOrInterfaceType stringInner =
        genericInner.substitute(new Substitution(outerParameter, JavaTypes.STRING_TYPE));
    Set<Type> inputTypes = new LinkedHashSet<>();
    inputTypes.add(JavaTypes.OBJECT_TYPE);
    inputTypes.add(stringInner);
    TypedClassOperation instantiated = new TypeInstantiator(inputTypes).instantiate(operation);
    assertNotNull("no instantiation found", instantiated);
    assertEquals(stringInner, instantiated.getInputTypes().get(0));

    // The parameter types of `<E> void pair(Outer<E>.Inner inner, List<E> values)` share the
    // method's type parameter `E`, so `Outer<String>.Inner` is paired with `List<String>`, never
    // with `List<Integer>`.
    Method pairMethod =
        InstantiationTest.class.getDeclaredMethod("pair", Outer.Inner.class, List.class);
    TypedClassOperation pairOperation = TypedOperation.forMethod(pairMethod);
    Type innerParameterType = pairOperation.getInputTypes().get(0);
    Type listParameterType = pairOperation.getInputTypes().get(1);
    assertEquals(
        ((ClassOrInterfaceType) innerParameterType).getTypeParameters(),
        ((ClassOrInterfaceType) listParameterType).getTypeParameters());
    InstantiatedType integerList =
        JDKTypes.LIST_TYPE.instantiate(ReferenceType.forClass(Integer.class));
    InstantiatedType stringList = JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);

    // The input type `Outer<String>.Inner` of the first parameter determines `E`.  TypeInstantiator
    // does not require an input type for the resulting non-generic parameter type `List<String>`.
    Set<Type> integerListInputTypes = new LinkedHashSet<>();
    integerListInputTypes.add(JavaTypes.OBJECT_TYPE);
    integerListInputTypes.add(stringInner);
    integerListInputTypes.add(integerList);
    TypedClassOperation integerListInstantiated =
        new TypeInstantiator(integerListInputTypes).instantiate(pairOperation);
    assertNotNull("no instantiation found", integerListInstantiated);
    assertEquals(stringInner, integerListInstantiated.getInputTypes().get(0));
    assertEquals(stringList, integerListInstantiated.getInputTypes().get(1));

    Set<Type> matchingInputTypes = new LinkedHashSet<>();
    matchingInputTypes.add(JavaTypes.OBJECT_TYPE);
    matchingInputTypes.add(stringInner);
    matchingInputTypes.add(stringList);
    TypedClassOperation pairInstantiated =
        new TypeInstantiator(matchingInputTypes).instantiate(pairOperation);
    assertNotNull("no instantiation found", pairInstantiated);
    assertEquals(stringInner, pairInstantiated.getInputTypes().get(0));
    assertEquals(stringList, pairInstantiated.getInputTypes().get(1));
  }

  /**
   * A method whose parameter types share a type parameter, one of them only through an enclosing
   * type.
   *
   * @param <E> the type parameter
   * @param inner an inner object
   * @param values a list
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <E> void pair(Outer<E>.Inner inner, List<E> values) {}

  /**
   * The parameter type of {@code void take(Inner inner)} in {@code Outer<E>} is {@code
   * Outer<E>.Inner}, where {@code E} is the type parameter of {@code Outer}, which is the generic
   * form of {@code Outer.Inner}.
   */
  @Test
  public void testGenericFormMemberClassParameter() throws Exception {
    Method take = Outer.class.getDeclaredMethod("take", Outer.Inner.class);
    java.lang.reflect.Type parameterType = take.getGenericParameterTypes()[0];
    assertTrue(parameterType instanceof java.lang.reflect.ParameterizedType);
    ClassOrInterfaceType takeParameterType = ClassOrInterfaceType.forType(parameterType);
    assertEquals(ClassOrInterfaceType.forClass(Outer.Inner.class), takeParameterType);
    assertTrue(takeParameterType.isGenericForm());
  }

  /**
   * Matching enclosing types does not make {@code Outer<String>.Inner} an instantiation of the
   * unrelated member class {@code Outer<E>.Other}.
   */
  @Test
  public void testUnrelatedMemberClassSubstitution() {
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable outerParameter = GenericClassType.forClass(Outer.class).getTypeParameters().get(0);
    ClassOrInterfaceType stringInner =
        genericInner.substitute(new Substitution(outerParameter, JavaTypes.STRING_TYPE));
    ClassOrInterfaceType genericOther = ClassOrInterfaceType.forClass(Outer.Other.class);
    assertNotNull(stringInner.getInstantiatingSubstitution(genericInner));
    assertNull(stringInner.getInstantiatingSubstitution(genericOther));
    assertFalse(stringInner.isInstantiationOf(genericOther));
    assertFalse(
        stringInner.isInstantiationOf(ClassOrInterfaceType.forClass(Outer.GenericMember.class)));
  }

  /**
   * A method whose parameter type is generic only through the enclosing type of its enclosing type.
   *
   * @param <U> the type parameter
   * @param deep a deep object
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <U> void deepParameter(Outer<U>.Middle.Deep deep) {}

  /**
   * In {@code <U> void deepParameter(Outer<U>.Middle.Deep deep)}, the parameter type mentions the
   * method's type parameter {@code U}, though the owner type {@code Outer<U>.Middle} has no type
   * arguments of its own.
   */
  @Test
  public void testMemberClassOfMemberClassParameter() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("deepParameter", Outer.Middle.Deep.class);
    TypedClassOperation operation = TypedOperation.forMethod(m);
    ClassOrInterfaceType parameterType = (ClassOrInterfaceType) operation.getInputTypes().get(0);
    ClassOrInterfaceType genericDeep = ClassOrInterfaceType.forClass(Outer.Middle.Deep.class);
    assertTrue(parameterType.isGeneric());
    assertFalse(parameterType.isGenericForm());
    assertFalse(genericDeep.equals(parameterType));
    assertEquals(
        Collections.singletonList(TypeVariable.forType(m.getTypeParameters()[0])),
        parameterType.getTypeParameters());
  }

  /**
   * A method whose parameter type has type arguments only on an owner two levels out.
   *
   * @param deep a deep object
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static void deepParameter(Outer<String>.Mid.Deep deep) {}

  /**
   * The conversion of {@code Outer<String>.Mid.Deep}, where neither {@code Mid} nor {@code Deep}
   * declares type parameters, retains the type argument {@code String}.
   */
  @Test
  public void testTwoLevelMemberClassParameter() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("deepParameter", Outer.Mid.Deep.class);
    ClassOrInterfaceType deepType = ClassOrInterfaceType.forType(m.getGenericParameterTypes()[0]);
    TypeVariable outerParameter = GenericClassType.forClass(Outer.class).getTypeParameters().get(0);
    ClassOrInterfaceType expected =
        ClassOrInterfaceType.forClass(Outer.Mid.Deep.class)
            .substitute(new Substitution(outerParameter, JavaTypes.STRING_TYPE));
    assertEquals(expected, deepType);
    assertFalse(deepType.isGeneric());
    assertFalse(deepType.isGenericForm());
  }

  /**
   * {@code Outer<String>.Holder<Integer>} does not instantiate {@code Outer<Long>.Holder<V>},
   * because the enclosing types differ.
   */
  @Test
  public void testMemberClassWithFixedEnclosingTypeSubstitution() {
    TypeVariable outerParameter = GenericClassType.forClass(Outer.class).getTypeParameters().get(0);
    ClassOrInterfaceType genericHolder = ClassOrInterfaceType.forClass(Outer.Holder.class);
    List<TypeVariable> holderParameters = new ArrayList<>(genericHolder.getTypeParameters());
    holderParameters.remove(outerParameter);
    assertEquals(1, holderParameters.size());
    TypeVariable holderParameter = holderParameters.get(0);
    ClassOrInterfaceType stringIntegerHolder =
        genericHolder.substitute(
            new Substitution(outerParameter, JavaTypes.STRING_TYPE)
                .extend(
                    new Substitution(
                        holderParameter, ClassOrInterfaceType.forClass(Integer.class))));
    ClassOrInterfaceType longHolder =
        genericHolder.substitute(
            new Substitution(outerParameter, ClassOrInterfaceType.forClass(Long.class)));
    assertTrue(longHolder.isGeneric());
    assertNull(stringIntegerHolder.getInstantiatingSubstitution(longHolder));
  }

  /**
   * A method whose type parameter is bounded by an instantiation of a generic class.
   *
   * @param <T> the type parameter
   * @param outer an outer object
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <T extends Outer<String>> void boundedByOuter(T outer) {}

  /**
   * {@code Outer<String>.Inner} does not instantiate {@code T extends Outer<String>}, even though
   * its enclosing type does.
   */
  @Test
  public void testMemberClassDoesNotInstantiateTypeVariableOfEnclosingType() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("boundedByOuter", Outer.class);
    TypeVariable t = (TypeVariable) TypedOperation.forMethod(m).getInputTypes().get(0);
    TypeVariable outerParameter = GenericClassType.forClass(Outer.class).getTypeParameters().get(0);
    ClassOrInterfaceType stringInner =
        ClassOrInterfaceType.forClass(Outer.Inner.class)
            .substitute(new Substitution(outerParameter, JavaTypes.STRING_TYPE));
    assertNull(stringInner.getInstantiatingSubstitution(t));
  }

  /**
   * The superclass of {@code Outer<String>.ListInner} is {@code AbstractList<String>}: the type
   * argument of the enclosing type is applied to the superclass in the declaration.
   */
  @Test
  public void testMemberClassSuperclassUsesEnclosingTypeArguments() {
    TypeVariable outerParameter = GenericClassType.forClass(Outer.class).getTypeParameters().get(0);
    ClassOrInterfaceType stringListInner =
        ClassOrInterfaceType.forClass(Outer.ListInner.class)
            .substitute(new Substitution(outerParameter, JavaTypes.STRING_TYPE));
    assertEquals(
        GenericClassType.forClass(java.util.AbstractList.class).instantiate(JavaTypes.STRING_TYPE),
        stringListInner.getSuperclass());
  }

  /**
   * A class whose type parameter's bound mentions the type parameter only in the owner type of a
   * member class.
   *
   * @param <T> the type parameter
   */
  private static class OwnerBound<T extends List<Outer<T>.Inner>> {}

  /** Converting a type variable whose bound mentions it only in an owner type terminates. */
  @Test
  public void testTypeVariableInOwnerTypeOfBound() {
    TypeVariable t = TypeVariable.forType(OwnerBound.class.getTypeParameters()[0]);
    assertNotNull(t.getUpperTypeBound());
  }

  /**
   * Returns {@code MemberTypeOuter<typeArgument>.Inner}.
   *
   * @param typeArgument the type argument of the enclosing type
   * @return the member type {@code MemberTypeOuter<typeArgument>.Inner}
   */
  private static ClassOrInterfaceType memberInnerType(ReferenceType typeArgument) {
    return ClassOrInterfaceType.forClass(MemberTypeOuter.Inner.class)
        .substitute(
            new Substitution(
                GenericClassType.forClass(MemberTypeOuter.class).getTypeParameters(),
                typeArgument));
  }

  /**
   * Tests that the instantiation of {@code <U extends Number> void
   * useBounded(MemberTypeOuter<U>.Inner)} respects the bound of {@code U}: it rejects {@code
   * MemberTypeOuter<String>.Inner} and accepts {@code MemberTypeOuter<Integer>.Inner}.
   */
  @Test
  public void testBoundedMemberTypeInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation useBounded =
        TypedOperation.forMethod(
            MemberTypeCase.class.getMethod("useBounded", MemberTypeOuter.Inner.class));

    ClassOrInterfaceType stringInner = memberInnerType(JavaTypes.STRING_TYPE);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    inputTypes.addAll(stringInner.getSupertypesInclusive());
    TypedClassOperation instance = new TypeInstantiator(inputTypes).instantiate(useBounded);
    assertNull("instantiation should fail for " + useBounded, instance);

    ClassOrInterfaceType integerInner =
        memberInnerType((ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive());
    inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    inputTypes.addAll(integerInner.getSupertypesInclusive());
    instance = new TypeInstantiator(inputTypes).instantiate(useBounded);
    assertNotNull("instantiation failed for " + useBounded, instance);
    assertEquals(integerInner, instance.getInputTypes().get(0));
  }

  /**
   * Tests that the instantiation of {@code <U> U get(MemberTypeOuter<U>.Inner)} instantiates the
   * return type consistently with the parameter type.
   */
  @Test
  public void testMemberTypeReturnInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    ClassOrInterfaceType stringInner = memberInnerType(JavaTypes.STRING_TYPE);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    inputTypes.addAll(stringInner.getSupertypesInclusive());
    TypedClassOperation get =
        TypedOperation.forMethod(
            MemberTypeCase.class.getMethod("get", MemberTypeOuter.Inner.class));

    TypedClassOperation instance = new TypeInstantiator(inputTypes).instantiate(get);
    assertNotNull("instantiation failed for " + get, instance);
    assertEquals(stringInner, instance.getInputTypes().get(0));
    assertEquals(JavaTypes.STRING_TYPE, instance.getOutputType());
  }

  /**
   * Tests that goal-directed instantiation of {@code <U> MemberTypeOuter<U>.Inner
   * echo(MemberTypeOuter<U>.Inner)} for the goal type {@code MemberTypeOuter<String>.Inner} infers
   * {@code U} from the goal type, though neither the output type nor the goal type is a
   * parameterized type.
   */
  @Test
  public void testMemberTypeGoalInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    ClassOrInterfaceType stringInner = memberInnerType(JavaTypes.STRING_TYPE);
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    // The pool does not contain stringInner, so only the goal type can supply U.
    TypedClassOperation echo =
        TypedOperation.forMethod(
            MemberTypeCase.class.getMethod("echo", MemberTypeOuter.Inner.class));

    TypedClassOperation instance = new TypeInstantiator(inputTypes).instantiate(echo, stringInner);
    assertNotNull("instantiation failed for " + echo, instance);
    assertEquals(stringInner, instance.getInputTypes().get(0));
    assertEquals(stringInner, instance.getOutputType());
  }

  /**
   * Tests that the instantiation of {@code <U> U getLeaf(MemberTypeOuter<U>.Middle.Leaf)}, whose
   * parameter type has an owner type {@code MemberTypeOuter<U>.Middle} with no type arguments of
   * its own, instantiates the return type consistently with the parameter type.
   */
  @Test
  public void testTwoLevelMemberTypeReturnInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation getLeaf =
        TypedOperation.forMethod(
            MemberTypeCase.class.getMethod("getLeaf", MemberTypeOuter.Middle.Leaf.class));
    // The parameter type mentions the method's type parameter U, not the declaration's T.
    ClassOrInterfaceType parameterType = (ClassOrInterfaceType) getLeaf.getInputTypes().get(0);
    assertFalse(parameterType.isGenericForm());
    assertEquals(getLeaf.getOutputType(), parameterType.getTypeParameters().get(0));

    ClassOrInterfaceType stringLeaf =
        ClassOrInterfaceType.forClass(MemberTypeOuter.Middle.Leaf.class)
            .substitute(
                new Substitution(
                    GenericClassType.forClass(MemberTypeOuter.class).getTypeParameters(),
                    JavaTypes.STRING_TYPE));
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    inputTypes.addAll(stringLeaf.getSupertypesInclusive());
    for (int seed = 0; seed < 10; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = new TypeInstantiator(inputTypes).instantiate(getLeaf);
      assertNotNull("instantiation failed for " + getLeaf, instance);
      assertEquals(stringLeaf, instance.getInputTypes().get(0));
      assertEquals(JavaTypes.STRING_TYPE, instance.getOutputType());
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests that a member type instantiates a goal member type whose enclosing type is not generic
   * only if the enclosing types are the same: {@code MemberTypeOuter<String>.Inner2<Integer>}
   * instantiates {@code MemberTypeOuter<String>.Inner2<V>}, but {@code
   * MemberTypeOuter<Integer>.Inner2<Long>} does not.
   */
  @Test
  public void testMemberTypeWithNonGenericEnclosingGoalType() {
    // The type parameters of MemberTypeOuter<T>.Inner2<V> are T and V, in that order.
    ClassOrInterfaceType genericInner2 =
        ClassOrInterfaceType.forClass(MemberTypeOuter.Inner2.class);
    List<TypeVariable> parameters = genericInner2.getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable v = parameters.get(1);
    ReferenceType integerType = (ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = (ReferenceType) JavaTypes.LONG_TYPE.toBoxedPrimitive();

    // MemberTypeOuter<String>.Inner2<V>, whose enclosing type is not generic.
    ClassOrInterfaceType goalType =
        genericInner2.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    assertTrue(goalType.isGeneric());

    ClassOrInterfaceType stringInteger =
        genericInner2.substitute(new Substitution(parameters, JavaTypes.STRING_TYPE, integerType));
    Substitution substitution = stringInteger.getInstantiatingSubstitution(goalType);
    assertNotNull(stringInteger + " should instantiate " + goalType, substitution);
    assertEquals(integerType, substitution.get(v));

    ClassOrInterfaceType integerLong =
        genericInner2.substitute(new Substitution(parameters, integerType, longType));
    assertNull(integerLong.getInstantiatingSubstitution(goalType));
  }

  /**
   * An interface whose type argument is a type that implements it.
   *
   * @param <T> the type parameter
   */
  private interface Marker<T> {}

  /** A class that implements {@link Marker} for itself. */
  private static class MarkerBase implements Marker<MarkerBase> {}

  /** A subclass of {@link MarkerBase}, which is a {@code Marker<MarkerBase>}. */
  private static class MarkerChild extends MarkerBase {}

  /**
   * A method whose type parameter has a bound that mentions it.
   *
   * @param <T> the type parameter
   * @param t a value
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <T extends Marker<T>> void marked(T t) {}

  /**
   * {@code MarkerChild} is within the bound {@code T} of {@code <T extends Marker<T>>}, because
   * {@code T} can be its supertype {@code MarkerBase}, though not {@code MarkerChild} itself.
   */
  @Test
  public void testSelfBoundedVariableBound() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("marked", Marker.class);
    TypeVariable t = (TypeVariable) TypedOperation.forMethod(m).getInputTypes().get(0);
    ParameterBound bound = ParameterBound.forType(t);
    assertTrue(
        bound.isUpperBound(ClassOrInterfaceType.forClass(MarkerBase.class), Substitution.EMPTY));
    assertTrue(
        bound.isUpperBound(ClassOrInterfaceType.forClass(MarkerChild.class), Substitution.EMPTY));
    assertFalse(bound.isUpperBound(JavaTypes.STRING_TYPE, Substitution.EMPTY));
  }

  /**
   * Tests that the instantiation of {@code <U> U
   * getInner2Leaf(MemberTypeOuter<U>.Inner2<Integer>.Leaf)}, whose parameter type has an owner type
   * {@code MemberTypeOuter<U>.Inner2<Integer>} with a type argument of its own, instantiates the
   * return type consistently with the parameter type.
   */
  @Test
  public void testParameterizedOwnerReturnInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation getInner2Leaf =
        TypedOperation.forMethod(
            MemberTypeCase.class.getMethod("getInner2Leaf", MemberTypeOuter.Inner2.Leaf.class));
    // The conversion of the parameter type retains the owner MemberTypeOuter<U> of Inner2<Integer>.
    ClassOrInterfaceType parameterType =
        (ClassOrInterfaceType) getInner2Leaf.getInputTypes().get(0);
    assertEquals(
        Collections.singletonList(getInner2Leaf.getOutputType()),
        parameterType.getTypeParameters());

    // The type parameters of MemberTypeOuter<T>.Inner2<V>.Leaf are T and V, in that order.
    ClassOrInterfaceType genericLeaf =
        ClassOrInterfaceType.forClass(MemberTypeOuter.Inner2.Leaf.class);
    ClassOrInterfaceType stringIntegerLeaf =
        genericLeaf.substitute(
            new Substitution(
                genericLeaf.getTypeParameters(),
                JavaTypes.STRING_TYPE,
                (ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive()));
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    inputTypes.addAll(stringIntegerLeaf.getSupertypesInclusive());
    for (int seed = 0; seed < 10; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = new TypeInstantiator(inputTypes).instantiate(getInner2Leaf);
      assertNotNull("instantiation failed for " + getInner2Leaf, instance);
      assertEquals(stringIntegerLeaf, instance.getInputTypes().get(0));
      assertEquals(JavaTypes.STRING_TYPE, instance.getOutputType());
    }
    Randomness.setSeed(0);
  }

  /** A class with a generic member class. */
  private static class OwnerA {
    /**
     * A generic member class.
     *
     * @param <T> a type parameter
     */
    class Base<T> {}
  }

  /** A class with a member class that extends a member class of another class. */
  private static class OwnerB {
    /** A member class that extends a member class of another class. */
    class Sub extends OwnerA.Base<String> {
      /**
       * Creates a Sub.
       *
       * @param a the enclosing instance of the superclass
       */
      Sub(OwnerA a) {
        a.super();
      }
    }
  }

  /**
   * {@code OwnerB.Sub}, which extends {@code OwnerA.Base<String>}, instantiates {@code
   * OwnerA.Base<T>}, though the enclosing classes differ.
   */
  @Test
  public void testMemberSubclassOfMemberClassOfAnotherClass() {
    ClassOrInterfaceType sub = ClassOrInterfaceType.forClass(OwnerB.Sub.class);
    ClassOrInterfaceType base = ClassOrInterfaceType.forClass(OwnerA.Base.class);
    Substitution substitution = sub.getInstantiatingSubstitution(base);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(base.getTypeParameters().get(0)));
  }

  /**
   * Returns {@code Outer<outerArgument>.Holder<holderArgument>}.
   *
   * @param outerArgument a type argument for {@code Outer}
   * @param holderArgument a type argument for {@code Outer.Holder}
   * @return the member type {@code Outer<outerArgument>.Holder<holderArgument>}
   */
  private static ClassOrInterfaceType holderType(
      ReferenceType outerArgument, ReferenceType holderArgument) {
    ClassOrInterfaceType genericHolder = ClassOrInterfaceType.forClass(Outer.Holder.class);
    // The type parameters of Outer<E>.Holder<U> are E and U, in that order.
    return genericHolder.substitute(
        new Substitution(genericHolder.getTypeParameters(), outerArgument, holderArgument));
  }

  /**
   * A method whose parameter type mentions its type parameter in the enclosing type and in the type
   * argument.
   *
   * @param <T> the type parameter
   * @param holder a holder
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T> void sameArguments(Outer<T>.Holder<T> holder) {}

  /**
   * {@code Outer<String>.Holder<Integer>} does not instantiate {@code Outer<T>.Holder<T>}, because
   * it would bind {@code T} to two types; and the instantiation of {@code sameArguments} chooses
   * {@code Outer<String>.Holder<String>} instead.
   */
  @Test
  public void testMemberClassWithRepeatedTypeVariable() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("sameArguments", Outer.Holder.class);
    TypedClassOperation operation = TypedOperation.forMethod(m);
    ReferenceType goalType = (ReferenceType) operation.getInputTypes().get(0);
    TypeVariable t = goalType.getTypeParameters().get(0);
    ReferenceType integerType = (ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive();
    ClassOrInterfaceType stringInteger = holderType(JavaTypes.STRING_TYPE, integerType);
    ClassOrInterfaceType stringString = holderType(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);

    assertNull(stringInteger.getInstantiatingSubstitution(goalType));
    Substitution substitution = stringString.getInstantiatingSubstitution(goalType);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(t));

    // Positive control:  the only member type input is Outer<String>.Holder<String>.
    Set<Type> onlyMatchingInputTypes = new LinkedHashSet<>();
    onlyMatchingInputTypes.add(JavaTypes.OBJECT_TYPE);
    onlyMatchingInputTypes.add(stringString);
    TypedClassOperation onlyMatchingInstance =
        new TypeInstantiator(onlyMatchingInputTypes).instantiate(operation);
    assertNotNull("instantiation failed for " + operation, onlyMatchingInstance);
    assertEquals(stringString, onlyMatchingInstance.getInputTypes().get(0));

    // The candidate input types exclude Outer<String>.Holder<Integer>, so instantiation never
    // chooses it, and it always succeeds.
    Set<Type> inputTypes = new LinkedHashSet<>();
    inputTypes.add(JavaTypes.OBJECT_TYPE);
    inputTypes.add(stringInteger);
    inputTypes.add(stringString);
    for (int seed = 0; seed < 10; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = new TypeInstantiator(inputTypes).instantiate(operation);
      assertNotNull("instantiation failed for " + operation, instance);
      assertEquals(stringString, instance.getInputTypes().get(0));
    }
    Randomness.setSeed(0);
  }

  /**
   * A fixed type argument of a goal type must equal the corresponding type argument: {@code
   * Outer<String>.Holder<Integer>} does not instantiate {@code Outer<E>.Holder<Long>}, but {@code
   * Outer<String>.Holder<Long>} does.
   */
  @Test
  public void testMemberClassWithFixedTypeArgument() {
    ClassOrInterfaceType genericHolder = ClassOrInterfaceType.forClass(Outer.Holder.class);
    TypeVariable outerParameter = genericHolder.getTypeParameters().get(0);
    TypeVariable holderParameter = genericHolder.getTypeParameters().get(1);
    ReferenceType integerType = (ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = (ReferenceType) JavaTypes.LONG_TYPE.toBoxedPrimitive();
    // Outer<E>.Holder<Long>
    ClassOrInterfaceType goalType =
        genericHolder.substitute(new Substitution(holderParameter, longType));
    assertTrue(goalType.isGeneric());

    assertNull(
        holderType(JavaTypes.STRING_TYPE, integerType).getInstantiatingSubstitution(goalType));
    Substitution substitution =
        holderType(JavaTypes.STRING_TYPE, longType).getInstantiatingSubstitution(goalType);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(outerParameter));
  }

  /**
   * {@code Outer<String>.Holder<Integer>} is not a subtype of {@code Outer<Long>.Holder<Integer>},
   * because the enclosing types differ.
   */
  @Test
  public void testMemberTypeSubtypeRequiresSameEnclosingType() {
    ReferenceType integerType = (ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = (ReferenceType) JavaTypes.LONG_TYPE.toBoxedPrimitive();
    ClassOrInterfaceType stringInteger = holderType(JavaTypes.STRING_TYPE, integerType);
    assertTrue(stringInteger.isSubtypeOfOrEqualTo(holderType(JavaTypes.STRING_TYPE, integerType)));
    assertFalse(stringInteger.isSubtypeOfOrEqualTo(holderType(longType, integerType)));
  }

  /**
   * Returns {@code Outer<typeArgument>.Inner}.
   *
   * @param typeArgument the type argument of the enclosing type
   * @return the member type {@code Outer<typeArgument>.Inner}
   */
  private static ClassOrInterfaceType outerInnerType(ReferenceType typeArgument) {
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    return genericInner.substitute(
        new Substitution(genericInner.getTypeParameters(), typeArgument));
  }

  /**
   * The superclass of {@code Outer<String>.Child<Integer>} is {@code Outer<String>.Inner}, not
   * {@code Outer<Long>.Inner}.
   */
  @Test
  public void testMemberSubclassOfMemberClass() {
    ClassOrInterfaceType genericChild = ClassOrInterfaceType.forClass(Outer.Child.class);
    // The type parameters of Outer<E>.Child<U> are E and U, in that order.
    ClassOrInterfaceType stringIntegerChild =
        genericChild.substitute(
            new Substitution(
                genericChild.getTypeParameters(),
                JavaTypes.STRING_TYPE,
                (ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive()));
    ReferenceType longType = (ReferenceType) JavaTypes.LONG_TYPE.toBoxedPrimitive();
    assertTrue(stringIntegerChild.isSubtypeOfOrEqualTo(outerInnerType(JavaTypes.STRING_TYPE)));
    assertFalse(stringIntegerChild.isSubtypeOfOrEqualTo(outerInnerType(longType)));
  }

  /**
   * A bound that is a member type with no type parameters of its own, such as {@code
   * Outer<String>.Inner}, contains that type.
   */
  @Test
  public void testMemberTypeBound() {
    ClassOrInterfaceType stringInner = outerInnerType(JavaTypes.STRING_TYPE);
    ParameterBound bound = ParameterBound.forType(stringInner);
    assertTrue(bound.isLowerBound(stringInner, Substitution.EMPTY));
    assertTrue(bound.isUpperBound(stringInner, Substitution.EMPTY));
  }

  /**
   * A method whose parameter type is a member type whose enclosing type has a wildcard.
   *
   * @param inner an inner object
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static void wildcardOwner(Outer<?>.Inner inner) {}

  /**
   * Capture conversion of {@code Outer<?>.Inner} does not change that type, and its result has a
   * capture variable.
   */
  @Test
  public void testMemberTypeCaptureConversion() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("wildcardOwner", Outer.Inner.class);
    ClassOrInterfaceType wildcardInner =
        ClassOrInterfaceType.forType(m.getGenericParameterTypes()[0]);
    assertTrue(wildcardInner.hasWildcardArgument());
    ClassOrInterfaceType captured = wildcardInner.applyCaptureConversion();
    assertTrue(wildcardInner.hasWildcardArgument());
    assertFalse(captured.hasWildcardArgument());
    assertTrue(captured.hasCaptureVariable());
    assertTrue(new TypeTuple(Collections.<Type>singletonList(captured)).hasCaptureVariable());
    assertFalse(
        new TypeTuple(Collections.<Type>singletonList(outerInnerType(JavaTypes.STRING_TYPE)))
            .hasCaptureVariable());
  }

  /**
   * Tests the instantiation of type variables that occur in the bound of a type variable that is
   * instantiated by matching a parameterized parameter type, when that bound mentions two of them
   * and the only suitable types are type arguments of the matched type, which are not input types.
   */
  @Test
  public void testMatchedVariableBoundArgumentInstantiation()
      throws NoSuchMethodException, RandoopSpecificationError {
    InstantiatedType mapType =
        JDKTypes.HASH_MAP_TYPE.instantiate(
            JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive());
    InstantiatedType listOfMaps = JDKTypes.ARRAY_LIST_TYPE.instantiate(mapType);
    Set<Type> inputTypes = new LinkedHashSet<>();
    // The input types include ArrayList<HashMap<String, Integer>>, but not String or Integer.
    addTypes(listOfMaps, inputTypes);
    assertFalse(inputTypes.contains(JavaTypes.STRING_TYPE));
    assertFalse(inputTypes.contains(JavaTypes.INT_TYPE.toBoxedPrimitive()));
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    // <K, V, M extends Map<K, V>> Map<K, V> someMap(Collection<M>)
    TypedClassOperation someMap =
        TypedOperation.forMethod(RelatedBoundsCase.class.getMethod("someMap", Collection.class));

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(someMap);
      assertNotNull("instantiation failed for " + someMap, instance);
      assertEquals(
          JDKTypes.MAP_TYPE.instantiate(
              JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive()),
          instance.getOutputType());
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests that goal-directed instantiation of {@code <T, S extends T> List<S> narrow(List<T>)} with
   * goal type {@code List<String>} chooses a type for {@code T} that satisfies {@code S extends T},
   * even though {@code S} does not occur in the operation once it is instantiated by the goal type.
   */
  @Test
  public void testGoalInstantiationKeepsBoundOfMatchedVariable()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    addTypes(JavaTypes.STRING_TYPE, inputTypes);
    addTypes(JavaTypes.INT_TYPE.toBoxedPrimitive(), inputTypes);
    addTypes(JDKTypes.LIST_TYPE.instantiate(JavaTypes.INT_TYPE.toBoxedPrimitive()), inputTypes);
    addTypes(JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE), inputTypes);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation narrow =
        TypedOperation.forMethod(RelatedBoundsCase.class.getMethod("narrow", List.class));
    InstantiatedType goalType = JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);

    for (int seed = 0; seed < 20; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(narrow, goalType);
      assertNotNull("instantiation failed for " + narrow, instance);
      assertEquals(goalType, instance.getOutputType());
      ReferenceType t =
          ((ReferenceArgument)
                  ((InstantiatedType) instance.getInputTypes().get(0)).getTypeArguments().get(0))
              .getReferenceType();
      assertTrue(
          "String should be a subtype of " + t, JavaTypes.STRING_TYPE.isSubtypeOfOrEqualTo(t));
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests that goal-directed instantiation of {@code <K, V, M extends Map<K, V>> List<M>
   * makeMaps()} with goal type {@code List<Map<String, Integer>>} succeeds even if neither {@code
   * String} nor {@code Integer} is an input type: the type arguments of the type of {@code M} are
   * candidates for {@code K} and {@code V}.
   */
  @Test
  public void testGoalInstantiationOfVariablesInBoundWithSeveralUnknowns()
      throws NoSuchMethodException, RandoopSpecificationError {
    Set<Type> inputTypes = new LinkedHashSet<>();
    inputTypes.add(JavaTypes.OBJECT_TYPE);
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation makeMaps =
        TypedOperation.forMethod(RelatedBoundsCase.class.getMethod("makeMaps"));
    InstantiatedType goalType =
        JDKTypes.LIST_TYPE.instantiate(
            JDKTypes.MAP_TYPE.instantiate(
                JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive()));

    for (int seed = 0; seed < 10; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instance = instantiator.instantiate(makeMaps, goalType);
      assertNotNull("instantiation failed for " + makeMaps, instance);
      assertEquals(goalType, instance.getOutputType());
    }
    Randomness.setSeed(0);
  }

  /**
   * Tests that {@code MemberTypeOuter<String>.Inner2<Integer>} is not an instantiation of {@code
   * MemberTypeOuter<T>.Inner2<T>}, because the enclosing type and the type argument bind {@code T}
   * to different types, but {@code MemberTypeOuter<Integer>.Inner2<Integer>} is.
   */
  @Test
  public void testMemberTypeInstantiationIsConsistent() {
    GenericClassType genericInner2 =
        (GenericClassType) ClassOrInterfaceType.forClass(MemberTypeOuter.Inner2.class);
    // The type parameters of MemberTypeOuter<T>.Inner2<V> are T and V, in that order.
    List<TypeVariable> parameters = genericInner2.getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable v = parameters.get(1);
    InstantiatedType sameArgument = genericInner2.substitute(new Substitution(v, t));
    assertTrue(sameArgument.isGeneric());
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    InstantiatedType stringInteger = genericInner2.instantiate(JavaTypes.STRING_TYPE, integerType);
    InstantiatedType integerInteger = genericInner2.instantiate(integerType, integerType);
    assertFalse(stringInteger.isInstantiationOf(sameArgument));
    assertTrue(integerInteger.isInstantiationOf(sameArgument));
  }

  /**
   * A method whose parameter type is a generic member class of a class that is not generic.
   *
   * @param <T> the type parameter
   * @param base a base object
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <T> void consumeBase(OwnerA.Base<T> base) {}

  /**
   * When the input types include {@code OwnerB.Sub} and its supertype {@code OwnerA.Base<String>},
   * {@code <T> void consumeBase(OwnerA.Base<T>)} is always instantiated with {@code
   * OwnerA.Base<String>}: the subclass is not selected as a match for the parameter type.
   */
  @Test
  public void testSubclassOfGenericMemberParameter() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("consumeBase", OwnerA.Base.class);
    TypedClassOperation operation = TypedOperation.forMethod(m);
    ClassOrInterfaceType sub = ClassOrInterfaceType.forClass(OwnerB.Sub.class);
    Set<Type> inputTypes = new LinkedHashSet<>(sub.getSupertypesInclusive());
    ClassOrInterfaceType baseOfString = sub.getSuperclass();
    assertTrue(inputTypes.contains(baseOfString));
    for (int seed = 0; seed < 10; seed++) {
      Randomness.setSeed(seed);
      TypedClassOperation instantiated = new TypeInstantiator(inputTypes).instantiate(operation);
      assertNotNull("no instantiation found", instantiated);
      assertEquals(baseOfString, instantiated.getInputTypes().get(0));
    }
    Randomness.setSeed(0);
  }

  /**
   * A method whose parameter type is a member type whose enclosing type has a bounded wildcard.
   *
   * @param inner an inner object
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static void boundedWildcardOwner(Outer<? extends Number>.Inner inner) {}

  /**
   * {@code Outer<Integer>.Inner} is a subtype of {@code Outer<? extends Number>.Inner}, because the
   * type argument of its enclosing type is contained by the wildcard, but {@code
   * Outer<String>.Inner} is not.
   */
  @Test
  public void testMemberTypeOfWildcardOwnerSubtype() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("boundedWildcardOwner", Outer.Inner.class);
    ClassOrInterfaceType wildcardInner =
        ClassOrInterfaceType.forType(m.getGenericParameterTypes()[0]);
    ClassOrInterfaceType integerInner =
        outerInnerType((ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive());
    assertTrue(integerInner.isSubtypeOfOrEqualTo(wildcardInner));
    assertFalse(outerInnerType(JavaTypes.STRING_TYPE).isSubtypeOfOrEqualTo(wildcardInner));
  }

  /**
   * A method whose type parameters are bounded by member types whose enclosing types are fixed.
   *
   * @param <T> a type parameter
   * @param <U> a type parameter with the same bound as {@code T}
   * @param <W> a type parameter whose bound has another enclosing type
   * @param t a value
   * @param u a value
   * @param w a value
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <
          T extends Outer<String>.Inner,
          U extends Outer<String>.Inner,
          W extends Outer<Integer>.Inner>
      void fixedOwnerBounds(T t, U u, W w) {}

  /**
   * Comparing type variables whose bounds are lazy, because they are member types of parameterized
   * types, does not throw: a type variable with the same bound instantiates another, and one with a
   * bound whose enclosing type differs does not.
   */
  @Test
  public void testFixedOwnerBoundInstantiation() throws Exception {
    Method m =
        InstantiationTest.class.getDeclaredMethod(
            "fixedOwnerBounds", Outer.Inner.class, Outer.Inner.class, Outer.Inner.class);
    TypeTuple inputTypes = TypedOperation.forMethod(m).getInputTypes();
    TypeVariable t = (TypeVariable) inputTypes.get(0);
    TypeVariable u = (TypeVariable) inputTypes.get(1);
    TypeVariable w = (TypeVariable) inputTypes.get(2);
    assertTrue(u.isInstantiationOf(t));
    assertFalse(w.isInstantiationOf(t));
  }

  /**
   * A method whose type parameter is bounded by a member type whose enclosing type mentions another
   * type parameter.
   *
   * @param <K> the type argument of the enclosing type
   * @param <T> the type parameter
   * @param t a value
   */
  @SuppressWarnings({
    "UnusedMethod",
    "PMD.UnusedPrivateMethod",
    "PMD.UnusedFormalParameter"
  }) // used via reflection
  private static <K, T extends Outer<K>.Inner> void unknownOwnerBound(T t) {}

  /**
   * {@code Outer<String>.Inner} is within the bound {@code Outer<K>.Inner} of {@code T} if {@code
   * K} is not yet instantiated, because {@code K} can be {@code String}, but not if {@code K} is
   * {@code Integer}.
   */
  @Test
  public void testUnknownOwnerArgumentBound() throws Exception {
    Method m = InstantiationTest.class.getDeclaredMethod("unknownOwnerBound", Outer.Inner.class);
    TypeVariable t = (TypeVariable) TypedOperation.forMethod(m).getInputTypes().get(0);
    List<TypeVariable> boundVariables = t.getUpperTypeBound().getTypeParameters();
    assertEquals(1, boundVariables.size());
    TypeVariable k = boundVariables.get(0);
    ParameterBound bound = ParameterBound.forType(t);
    ClassOrInterfaceType stringInner = outerInnerType(JavaTypes.STRING_TYPE);
    assertTrue(bound.isUpperBound(stringInner, Substitution.EMPTY));
    Substitution kIsInteger =
        new Substitution(k, (ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive());
    assertFalse(bound.isUpperBound(stringInner, kIsInteger));
  }

  /** A class with a member class that extends {@code Outer<String>.Inner}. */
  private static class OwnerC {
    /** A member class that extends a member class, of another class, with no type parameters. */
    class SubOfInner extends Outer<String>.Inner {
      /**
       * Creates a SubOfInner.
       *
       * @param outer the enclosing instance of the superclass
       */
      SubOfInner(Outer<String> outer) {
        outer.super();
      }
    }
  }

  /**
   * {@code OwnerC.SubOfInner}, which extends {@code Outer<String>.Inner}, instantiates {@code
   * Outer<E>.Inner} by binding {@code E} to {@code String}, though {@code Inner} declares no type
   * parameters and the enclosing classes differ.
   */
  @Test
  public void testMemberSubclassOfNonParameterizedMemberClass() {
    ClassOrInterfaceType sub = ClassOrInterfaceType.forClass(OwnerC.SubOfInner.class);
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable outerParameter = genericInner.getTypeParameters().get(0);
    Substitution substitution = sub.getInstantiatingSubstitution(genericInner);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(outerParameter));
  }

  /**
   * A generic class whose member class has a type parameter bounded by the enclosing class's type
   * parameter.
   *
   * @param <T> the type parameter
   */
  private static class BoundedOuter<T extends Number> {
    /**
     * A member class whose type parameter is bounded by that of the enclosing class.
     *
     * @param <U> the type parameter
     */
    class Inner<U extends T> {}
  }

  /**
   * A method whose parameter type is a member type with a wildcard type argument.
   *
   * @param inner an inner object
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static void boundedWildcardInner(BoundedOuter<Integer>.Inner<?> inner) {}

  /**
   * The capture variable of {@code BoundedOuter<Integer>.Inner<?>}, where the type parameter of
   * {@code Inner} is bounded by the type parameter of {@code BoundedOuter}, has upper bound {@code
   * Integer}.
   */
  @Test
  public void testMemberTypeCaptureBoundFromEnclosingType() throws Exception {
    Method m =
        InstantiationTest.class.getDeclaredMethod("boundedWildcardInner", BoundedOuter.Inner.class);
    InstantiatedType wildcardInner =
        (InstantiatedType) ClassOrInterfaceType.forType(m.getGenericParameterTypes()[0]);
    InstantiatedType captured = wildcardInner.applyCaptureConversion();
    TypeVariable capture =
        (TypeVariable) ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    ParameterBound upperBound = capture.getUpperTypeBound();
    assertTrue(upperBound.toString(), upperBound.getTypeParameters().isEmpty());
    assertTrue(
        upperBound.toString(),
        upperBound.isUpperBound(ReferenceType.forClass(Integer.class), Substitution.EMPTY));
    // The declaration-level bound Number would accept Long.
    assertFalse(
        upperBound.toString(),
        upperBound.isUpperBound(ReferenceType.forClass(Long.class), Substitution.EMPTY));
  }

  /**
   * Applying the substitution from {@link InstantiatedType#getTypeSubstitution()} to the generic
   * class type yields the instantiated type, including its enclosing type.
   */
  @Test
  public void testTypeSubstitutionWithEnclosingTypes() {
    ReferenceType integerType = (ReferenceType) JavaTypes.INT_TYPE.toBoxedPrimitive();
    InstantiatedType stringInteger =
        (InstantiatedType) holderType(JavaTypes.STRING_TYPE, integerType);
    Substitution substitution = stringInteger.getTypeSubstitution();
    assertNotNull(substitution);
    ClassOrInterfaceType genericHolder = ClassOrInterfaceType.forClass(Outer.Holder.class);
    assertEquals(stringInteger, genericHolder.substitute(substitution));
  }

  /**
   * A method whose type parameter is bounded by a member type that has no type parameters of its
   * own.
   *
   * @param <T> the type parameter
   * @param inner an inner object
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Outer<String>.Inner> void boundedByInner(T inner) {}

  /**
   * A method whose type parameter is bounded by a member type whose owner type mentions the type
   * parameter.
   *
   * @param <T> the type parameter
   * @param holder a holder
   */
  @SuppressWarnings({"UnusedMethod", "PMD.UnusedPrivateMethod"}) // used via reflection
  private static <T extends Outer<T>.Holder<Integer>> void boundedByRecursiveOwner(T holder) {}

  /**
   * Converting a type variable whose bound is a member type, such as {@code T extends
   * Outer<String>.Inner} or {@code T extends Outer<T>.Holder<Integer>}, succeeds.
   */
  @Test
  public void testMemberTypeBoundsFromReflection() throws Exception {
    Method inner = InstantiationTest.class.getDeclaredMethod("boundedByInner", Outer.Inner.class);
    TypeVariable t = (TypeVariable) TypedOperation.forMethod(inner).getInputTypes().get(0);
    ClassOrInterfaceType stringInner = outerInnerType(JavaTypes.STRING_TYPE);
    assertTrue(t.getUpperTypeBound().isUpperBound(stringInner, Substitution.EMPTY));

    Method recursive =
        InstantiationTest.class.getDeclaredMethod("boundedByRecursiveOwner", Outer.Holder.class);
    TypeVariable u = (TypeVariable) TypedOperation.forMethod(recursive).getInputTypes().get(0);
    assertTrue(u.getUpperTypeBound().getTypeParameters().contains(u));
  }
}
