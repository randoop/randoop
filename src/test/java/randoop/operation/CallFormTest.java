package randoop.operation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import randoop.compile.SequenceCompiler;
import randoop.condition.RandoopSpecificationError;
import randoop.reflection.TypeInstantiator;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.InstantiatedType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.types.TypeVariable;

/**
 * Tests the source code for a call to a generic method or constructor that might be overloaded.
 * Each test also compiles the code. In {@link Overloads}, the overloads of a method have
 * incompatible return types, so the code does not compile if the compiler chooses the wrong one.
 */
public class CallFormTest {

  /** A generic class. */
  public static class Box<T> {}

  /** A class that generated code cannot name. */
  static class Hidden {}

  /** An accessible subclass of {@link Hidden}. */
  public static class Shown extends Hidden {}

  /** An accessible class whose supertypes mention a class that generated code cannot name. */
  public static class HiddenList extends ArrayList<Hidden> {
    private static final long serialVersionUID = 1L;
  }

  /** A superclass that generated code cannot name, and that declares an overload. */
  static class Base<E extends Number> {
    /** Makes {@code inherited(T)} ambiguous if E and T are the same type. */
    public String inherited(E x) {
      return "";
    }
  }

  /** Declares overloaded methods and constructors. */
  @SuppressWarnings("unused")
  public static class Overloads<E extends Number> extends Base<E> {

    /** Creates an Overloads. */
    public <T> Overloads(T x) {}

    /** Creates an Overloads. */
    public <T> Overloads(Box<T> x) {}

    /** An inner class. */
    public class Inner {
      /** Creates an Inner. */
      public <T> Inner(T x) {}

      /** Creates an Inner. */
      public <T> Inner(Box<T> x) {}
    }

    // Overloads that need type arguments.

    public static <T> Box<T> not(T x) {
      return null;
    }

    public static <T> Box<T> not(Box<T> x) {
      return null;
    }

    public <T> Box<T> instance(T x) {
      return null;
    }

    public <T> Box<T> instance(Box<T> x) {
      return null;
    }

    // Overloads that need no type arguments.

    public static <T> Box<T> single(T x) {
      return null;
    }

    public static <T> Box<T> arity(T x) {
      return null;
    }

    public static <T> String arity(Box<T> x, int y) {
      return null;
    }

    public static <T> Box<T> inaccessible(T x) {
      return null;
    }

    static <T> String inaccessible(Box<T> x) {
      return null;
    }

    public static <T> Box<T> variableArity(T x) {
      return null;
    }

    public static <T> String variableArity(Box<?>... x) {
      return null;
    }

    public static <T> Box<T> boxing(T x) {
      return null;
    }

    public static String boxing(int x) {
      return null;
    }

    public static <T extends Comparable<T>> String specific(Collection<? extends T> x) {
      return null;
    }

    public static <T extends Comparable<T>> Box<T> specific(List<? extends T> x) {
      return null;
    }

    public static <T> String contravariant(Collection<T> x, Comparator<? super T> y) {
      return null;
    }

    public static <T> Box<T> contravariant(List<T> x, Comparator<? super T> y) {
      return null;
    }

    public static <T extends Comparable<T>> String specificBound(T x) {
      return null;
    }

    public static <T extends Number & Comparable<T>> Box<T> specificBound(T x) {
      return null;
    }

    // Overloads that need casts.

    public static <T> Box<T> nonGeneric(T x) {
      return null;
    }

    public static String nonGeneric(Integer x) {
      return null;
    }

    public static <T> Box<T> parameterized(List<T> x) {
      return null;
    }

    public static String parameterized(Collection<String> x) {
      return null;
    }

    public static <T> Box<T> repeated(T x, Box<T> y) {
      return null;
    }

    public static String repeated(Integer x, Box<Integer> y) {
      return null;
    }

    public static <T extends Number & Comparable<T>> Box<T> intersection(T x) {
      return null;
    }

    public static String intersection(Integer x) {
      return null;
    }

    public static <T extends Object & Comparable<? super T>> T comparable(T[] x) {
      return null;
    }

    public static String comparable(Integer[] x) {
      return null;
    }

    public static <T, C extends Collection<T>> C boundOnly(C x) {
      return null;
    }

    public static <T, C extends List<T>> String boundOnly(C x) {
      return null;
    }

    public static <T, U> Box<T> unused(T x) {
      return null;
    }

    public static <T, U> String unused(Box<T> x) {
      return null;
    }

    public <T> Box<T> inherited(T x) {
      return null;
    }

    public static <T> String plainOrBox(Collection<T> x, T y) {
      return null;
    }

    public static <T> Box<T> plainOrBox(List<T> x, Box<? extends T> y) {
      return null;
    }

    // Overloads whose applicability depends on capture conversion or on bounds.

    public static <T> Box<T> captured(List<? extends T> x) {
      return null;
    }

    public static <T> String captured(Collection<T> x) {
      return null;
    }

    public static <T extends CharSequence> Box<T> disjointBounds(List<T> x) {
      return null;
    }

    public static <T extends Number> String disjointBounds(Collection<T> x) {
      return null;
    }

    public static <K, V> String mapValue(Map<K, V> x, V y) {
      return null;
    }

    public static <K, V> Box<K> mapValue(Map<K, V> x, Box<? extends V> y) {
      return null;
    }

    public static <T> Box<T> rawSupertype(T x) {
      return null;
    }

    public static String rawSupertype(Box<String> x) {
      return null;
    }

    // Overloads that some argument types cannot distinguish.

    public static <T extends Hidden> void hiddenBound(T x) {}

    public static void hiddenBound(Shown x) {}
  }

  /** A class with a raw supertype. */
  @SuppressWarnings("rawtypes")
  public static class RawSubclass extends Box {}

  /** Declares a method whose type parameter has an inaccessible bound. */
  public static class Super {
    public <T extends Hidden> Box<T> inSuperclass(T x) {
      return null;
    }
  }

  /** Overloads the method of its superclass. */
  public static class Sub extends Super {
    public String inSuperclass(Shown x) {
      return null;
    }
  }

  /** Declares overloads that differ only in the use of the type parameter of the class. */
  public static class Bag<E> {
    /** Creates a Bag. */
    public Bag(E x) {}

    /** Creates a Bag. */
    public Bag(Integer x) {}

    public Box<E> add(E x) {
      return null;
    }

    public String add(Integer x) {
      return null;
    }
  }

  // The fields are used only for their types.
  Bag<Integer> integerBag;
  Map<String, Integer> stringIntegerMap;
  Box<String> stringBox;
  Box<Integer> integerBox;
  Box<? extends Number> wildcardBox;
  List<String> stringList;
  List<Integer> integerList;
  List<Object> objectList;
  ArrayList<?> wildcardList;
  Comparator<? super Integer> integerComparator;
  Overloads<Integer> overloads;

  @SuppressWarnings("rawtypes")
  Overloads rawOverloads;

  private static final ReferenceType INTEGER = ReferenceType.forClass(Integer.class);
  private static final ReferenceType STRING = JavaTypes.STRING_TYPE;
  private static final ReferenceType STRING_BOX = type("stringBox");
  private static final ReferenceType WILDCARD_LIST = type("wildcardList");

  /** Tests a call whose type arguments make the compiler choose the right overload. */
  @Test
  public void typeArguments() throws Exception {
    checkCode(
        "Box<Box<String>> v = Overloads.<Box<String>>not(x);",
        method("not", STRING_BOX),
        STRING_BOX);
    checkCode(
        "Box<Box<String>> v = r.<Box<String>>instance(x);",
        method("instance", STRING_BOX),
        type("overloads"),
        STRING_BOX);
    checkCode(
        "Box<Box<? extends Number>> v = Overloads.<Box<? extends Number>>not(x);",
        method("not", type("wildcardBox")),
        type("wildcardBox"));
    checkCode(
        "Overloads<Integer> v = new <Box<String>>Overloads<Integer>(x);",
        constructor(Overloads.class.getConstructor(Object.class), STRING_BOX),
        STRING_BOX);
  }

  /** Tests a call to a generic constructor of an inner class. */
  @Test
  public void innerClassConstructor() throws Exception {
    Constructor<?> constructor =
        Overloads.Inner.class.getConstructor(Overloads.class, Object.class);
    ClassOrInterfaceType declaringType =
        ClassOrInterfaceType.forClass(Overloads.Inner.class).substitute(classSubstitution());
    // TypedOperation.forConstructor does not support a generic constructor of an inner class.
    TypedClassOperation operation =
        new TypedClassOperation(
                new ConstructorCall(constructor),
                declaringType,
                new TypeTuple(
                    Arrays.asList(
                        type("overloads"), Type.forType(constructor.getTypeParameters()[0]))),
                declaringType)
            .substitute(methodSubstitution(constructor, STRING_BOX));
    checkCode(
        "Overloads<Integer>.Inner v = r.new <Box<String>>Inner(x);",
        operation,
        type("overloads"),
        STRING_BOX);
  }

  /** Tests that a call has no type arguments if the compiler chooses the right overload. */
  @Test
  public void noTypeArguments() throws Exception {
    // Not overloaded.
    checkCode(
        "Box<Box<String>> v = Overloads.single(x);", method("single", STRING_BOX), STRING_BOX);
    // The other overload is not applicable.
    checkCode("Box<Integer> v = Overloads.not(x);", method("not", INTEGER), INTEGER);
    checkCode("Box<Box<String>> v = Overloads.arity(x);", method("arity", STRING_BOX), STRING_BOX);
    checkCode(
        "Box<Box<String>> v = Overloads.inaccessible(x);",
        method("inaccessible", STRING_BOX),
        STRING_BOX);
    checkCode(
        "Box<Integer> v = Overloads.parameterized(x);",
        method("parameterized", INTEGER),
        type("integerList"));
    // The other overload is applicable only by variable-arity invocation or unboxing.
    checkCode(
        "Box<Box<String>> v = Overloads.variableArity(x);",
        method("variableArity", STRING_BOX),
        STRING_BOX);
    checkCode("Box<Integer> v = Overloads.boxing(x);", method("boxing", INTEGER), INTEGER);
    // The other overload is less specific.
    checkCode(
        "Box<String> v = Overloads.not(x);",
        method(Overloads.class.getMethod("not", Box.class), STRING),
        STRING_BOX);
    checkCode(
        "Box<Integer> v = Overloads.specific((List<? extends Integer>) x);",
        method("specific", INTEGER),
        type("integerList"));
    checkCode(
        "Box<Integer> v = Overloads.contravariant(x, y);",
        method("contravariant", INTEGER),
        type("integerList"),
        type("integerComparator"));
    checkCode(
        "Box<Integer> v = Overloads.specificBound(x);", method("specificBound", INTEGER), INTEGER);
    checkCode(
        "String v = Overloads.boundOnly(x);",
        method(Overloads.class.getMethod("boundOnly", List.class), INTEGER, type("integerList")),
        type("integerList"));
  }

  /** Tests a call for which type arguments do not make the compiler choose the right overload. */
  @Test
  public void casts() throws Exception {
    checkCode(
        "Box<Integer> v = (Box<Integer>) (Object) Overloads.nonGeneric((Object) x);",
        method("nonGeneric", INTEGER),
        INTEGER);
    checkCode(
        "Box<String> v = (Box<String>) (Object) Overloads.parameterized((List<?>) x);",
        method("parameterized", STRING),
        type("stringList"));
    checkCode(
        "Box<Integer> v = (Box<Integer>) (Object) Overloads.repeated((Object) x, (Box) y);",
        method("repeated", INTEGER),
        INTEGER,
        type("integerBox"));
    checkCode(
        "Box<Integer> v ="
            + " (Box<Integer>) (Object) Overloads.intersection((Number & Comparable) x);",
        method("intersection", INTEGER),
        INTEGER);
    checkCode(
        "Integer v = (Integer) (Object) Overloads.comparable((Comparable[]) x);",
        method("comparable", INTEGER),
        ReferenceType.forClass(Integer[].class));
    checkCode(
        "Box<Integer> v = (Box<Integer>) (Object) r.inherited((Object) x);",
        method("inherited", INTEGER),
        type("overloads"),
        INTEGER);
    // The type argument Object makes both overloads applicable, and neither is more specific.
    checkCode(
        "Box<Object> v = (Box<Object>) (Object) Overloads.plainOrBox((List<?>) x, (Box) (Box<?>) y);",
        method("plainOrBox", JavaTypes.OBJECT_TYPE),
        type("objectList"),
        type("stringBox"));
  }

  /** Tests a call that has a primitive argument, which the compiler does not cast directly. */
  @Test
  public void primitiveArgument() throws Exception {
    checkCode(
        "Box<Integer> v = (Box<Integer>) (Object)"
            + " Overloads.intersection((Number & Comparable) (Integer) 0);",
        method("intersection", INTEGER),
        JavaTypes.INT_TYPE);
  }

  /** Tests a type argument that source code cannot name, and one that is unknown. */
  @Test
  public void unnameableTypeArgument() throws Exception {
    ReferenceType capture =
        ((ReferenceArgument)
                ((InstantiatedType) WILDCARD_LIST)
                    .applyCaptureConversion()
                    .getTypeArguments()
                    .get(0))
            .getReferenceType();
    assertTrue(capture.isCaptureVariable());
    checkCode(
        "ArrayList<?> v = (ArrayList<?>) (Object) Overloads.boundOnly((Collection) x);",
        method("boundOnly", capture, WILDCARD_LIST),
        WILDCARD_LIST);

    ReferenceType hiddenList = ReferenceType.forClass(HiddenList.class);
    checkCode(
        "HiddenList v = (HiddenList) (Object) Overloads.boundOnly((Collection) x);",
        method("boundOnly", ReferenceType.forClass(Hidden.class), hiddenList),
        hiddenList);

    checkCode(
        "Box<Box<String>> v = (Box<Box<String>>) (Object) Overloads.unused((Object) x);",
        method("unused", STRING_BOX),
        STRING_BOX);
  }

  /** Tests overloads that accept an argument only by capture conversion of its type. */
  @Test
  public void captureConversion() throws Exception {
    checkCode(
        "Box<String> v = Overloads.<String>captured((List<? extends String>) x);",
        // TypeInstantiator also instantiates the wildcard.
        method("captured", STRING).withInputTypes(new TypeTuple(Arrays.asList(type("stringList")))),
        type("stringList"));
  }

  /** Tests an overload that is not applicable because of the bound of its type parameter. */
  @Test
  public void inapplicableBecauseOfBound() throws Exception {
    checkCode(
        "Box<String> v = Overloads.disjointBounds(x);",
        method("disjointBounds", STRING),
        type("stringList"));
  }

  /** Tests that a call has no type arguments if inference makes the other overload inapplicable. */
  @Test
  public void inapplicableBecauseOfInference() throws Exception {
    checkCode(
        "Box<String> v = Overloads.mapValue(x, (Box<? extends Integer>) y);",
        method("mapValue", STRING, INTEGER),
        type("stringIntegerMap"),
        type("integerBox"));
  }

  /** Tests a competing overload that accepts an argument by an unchecked conversion. */
  @Test
  public void rawSupertype() throws Exception {
    ReferenceType rawSubclass = ReferenceType.forClass(RawSubclass.class);
    checkCode(
        "Box<RawSubclass> v = (Box<RawSubclass>) (Object) Overloads.rawSupertype((Object) x);",
        method("rawSupertype", rawSubclass),
        rawSubclass);
  }

  /** Tests a competing overload that only the class of the receiver variable declares. */
  @Test
  public void overloadInSubclass() throws Exception {
    ReferenceType shown = ReferenceType.forClass(Shown.class);
    Method method = Super.class.getMethod("inSuperclass", Hidden.class);
    TypedClassOperation operation =
        TypedOperation.forMethod(method).substitute(methodSubstitution(method, shown));
    checkCode(
        "Box<Shown> v = ((Super) r).inSuperclass(x);",
        operation,
        ReferenceType.forClass(Sub.class),
        shown);
  }

  /** Tests overloads whose parameter types become equal when the class is instantiated. */
  @Test
  public void classTypeParameter() throws Exception {
    Substitution substitution =
        new Substitution(TypeVariable.forType(Bag.class.getTypeParameters()[0]), INTEGER);
    checkCode(
        "Box<Integer> v = (Box<Integer>) (Object) ((Bag) r).add((Object) x);",
        TypedOperation.forMethod(Bag.class.getMethod("add", Object.class)).substitute(substitution),
        type("integerBag"),
        INTEGER);
    checkCode(
        "String v = (String) (Object) ((Bag) r).add(x);",
        TypedOperation.forMethod(Bag.class.getMethod("add", Integer.class))
            .substitute(substitution),
        type("integerBag"),
        INTEGER);
    checkCode(
        "Bag<Integer> v = (Bag<Integer>) (Object) new Bag((Object) x);",
        TypedOperation.forConstructor(Bag.class.getConstructor(Object.class))
            .substitute(substitution),
        INTEGER);
  }

  /** Tests a receiver of raw type, for which Java ignores type arguments. */
  @Test
  public void rawReceiver() throws Exception {
    checkCode(
        "Box<Box<String>> v = (Box<Box<String>>) (Object) r.instance((Object) x);",
        method("instance", STRING_BOX),
        type("rawOverloads"),
        STRING_BOX);
  }

  @Test
  public void isExpressible() throws Exception {
    // No type arguments or casts are needed.
    assertTrue(method("specificBound", INTEGER).isExpressible());
    assertTrue(method("not", STRING_BOX).isExpressible());
    assertTrue(method("nonGeneric", INTEGER).isExpressible());
    // No accessible type is a supertype of Shown and a subtype of Hidden.
    assertFalse(method("hiddenBound", ReferenceType.forClass(Shown.class)).isExpressible());
  }

  /** Tests that TypeInstantiator rejects an instantiation that source code cannot express. */
  @Test
  public void instantiateInexpressible() throws Exception {
    TypeInstantiator instantiator =
        new TypeInstantiator(Collections.singleton(ReferenceType.forClass(Shown.class)));
    assertNull(
        instantiator.instantiate(
            TypedOperation.forMethod(Overloads.class.getMethod("hiddenBound", Hidden.class))));
  }

  @Test
  public void getMethodTypeArguments() throws Exception {
    Method not = Overloads.class.getMethod("not", Object.class);
    assertEquals(Collections.emptyList(), TypedOperation.forMethod(not).getMethodTypeArguments());
    TypedClassOperation operation = method("not", STRING_BOX);
    List<ReferenceType> expected = Collections.singletonList(STRING_BOX);
    assertEquals(expected, operation.getMethodTypeArguments());
    assertEquals(
        expected, operation.withInputTypes(operation.getInputTypes()).getMethodTypeArguments());
    assertEquals(expected, operation.applyCaptureConversion().getMethodTypeArguments());
    // TypedClassOperationWithCast represents a method that returns a type variable.
    operation = method("comparable", INTEGER);
    expected = Collections.singletonList(INTEGER);
    assertEquals(expected, operation.getMethodTypeArguments());
    assertEquals(
        expected, operation.withInputTypes(operation.getInputTypes()).getMethodTypeArguments());
    assertEquals(expected, operation.applyCaptureConversion().getMethodTypeArguments());
    // One type parameter is not instantiated.
    assertEquals(Collections.emptyList(), method("unused", STRING_BOX).getMethodTypeArguments());
  }

  /**
   * Checks the source code for a call, and that it compiles.
   *
   * @param expected the source code, without package names, where the variable for the receiver is
   *     {@code r}, the ones for the other arguments are {@code x} and {@code y}, and the one for
   *     the result is {@code v}
   * @param operation the operation that makes the call
   * @param variableTypes the types of the variables that are the inputs to {@code operation}
   */
  private static void checkCode(
      String expected, TypedClassOperation operation, Type... variableTypes) throws IOException {
    assertTrue(operation.isExpressible());
    Sequence sequence = new Sequence();
    for (Type type : variableTypes) {
      TypedOperation initialization =
          type.isPrimitive()
              ? TypedOperation.createNullOrZeroInitializationForType(type)
              : TypedOperation.createNonreceiverInitialization(new NonreceiverTerm(type, null));
      sequence = sequence.extend(initialization);
    }
    List<Variable> inputs = new ArrayList<>();
    for (int i = 0; i < variableTypes.length; i++) {
      inputs.add(sequence.getVariable(i));
    }
    sequence = sequence.extend(operation, inputs);

    StringBuilder code = new StringBuilder();
    for (int i = 0; i < sequence.size(); i++) {
      sequence.appendCode(code, i);
      code.append(System.lineSeparator());
    }
    String source = "public class T { void test() throws Throwable {\n" + code + "} }";
    byte[] classFile;
    try (SequenceCompiler compiler = new SequenceCompiler()) {
      classFile = compiler.compileToByteCode("T", source);
    }
    assertNotNull(source, classFile);
    // Check that the compiler chose the right overload.
    Executable callee = (Executable) operation.getOperation().getReflectionObject();
    String descriptor =
        MethodType.methodType(void.class, callee.getParameterTypes()).toMethodDescriptorString();
    String parameters = descriptor.substring(0, descriptor.indexOf(')') + 1);
    assertTrue(source, new String(classFile, StandardCharsets.ISO_8859_1).contains(parameters));

    StringBuilder call = new StringBuilder();
    sequence.appendCode(call, inputs.size());
    String actual =
        call.toString()
            .replace(CallFormTest.class.getName() + ".", "")
            .replace("java.lang.", "")
            .replace("java.util.", "")
            .replace(" " + sequence.getLastVariable().getName() + " =", " v =");
    boolean hasReceiver = expected.contains(" r.") || expected.contains(" r).");
    for (int i = 0; i < inputs.size(); i++) {
      String name = String.valueOf("rxy".charAt(hasReceiver ? i : i + 1));
      actual = actual.replaceAll("\\b" + inputs.get(i).getName() + "\\b", name);
    }
    assertEquals(expected, actual);
  }

  /**
   * Returns an instantiation of the overload in {@link #PARAMETER_TYPES} of a method of {@link
   * Overloads}. Its receiver type, if any, is {@code Overloads<Integer>}.
   *
   * @param name the name of a method
   * @param typeArguments the type arguments for the first type parameters of the method
   * @return a call to the method
   */
  private static TypedClassOperation method(String name, ReferenceType... typeArguments)
      throws ReflectiveOperationException, RandoopSpecificationError {
    return method(Overloads.class.getMethod(name, PARAMETER_TYPES.get(name)), typeArguments);
  }

  /** The erased parameter types of the overload that {@link #method} returns for each name. */
  private static final Map<String, Class<?>[]> PARAMETER_TYPES = new HashMap<>();

  static {
    for (String name :
        Arrays.asList(
            "not",
            "instance",
            "single",
            "arity",
            "inaccessible",
            "variableArity",
            "boxing",
            "nonGeneric",
            "unused",
            "rawSupertype",
            "inherited")) {
      PARAMETER_TYPES.put(name, new Class<?>[] {Object.class});
    }
    PARAMETER_TYPES.put("parameterized", new Class<?>[] {List.class});
    PARAMETER_TYPES.put("repeated", new Class<?>[] {Object.class, Box.class});
    PARAMETER_TYPES.put("plainOrBox", new Class<?>[] {List.class, Box.class});
    PARAMETER_TYPES.put("captured", new Class<?>[] {List.class});
    PARAMETER_TYPES.put("disjointBounds", new Class<?>[] {List.class});
    PARAMETER_TYPES.put("mapValue", new Class<?>[] {Map.class, Box.class});
    PARAMETER_TYPES.put("specific", new Class<?>[] {List.class});
    PARAMETER_TYPES.put("contravariant", new Class<?>[] {List.class, Comparator.class});
    PARAMETER_TYPES.put("specificBound", new Class<?>[] {Number.class});
    PARAMETER_TYPES.put("intersection", new Class<?>[] {Number.class});
    PARAMETER_TYPES.put("comparable", new Class<?>[] {Object[].class});
    PARAMETER_TYPES.put("boundOnly", new Class<?>[] {Collection.class});
    PARAMETER_TYPES.put("hiddenBound", new Class<?>[] {Hidden.class});
  }

  /**
   * Returns an instantiation of a method of {@link Overloads}.
   *
   * @param method a method
   * @param typeArguments the type arguments for the first type parameters of {@code method}
   * @return a call to {@code method}
   */
  private static TypedClassOperation method(Method method, ReferenceType... typeArguments)
      throws RandoopSpecificationError {
    return TypedOperation.forMethod(method)
        .substitute(classSubstitution())
        .substitute(methodSubstitution(method, typeArguments));
  }

  /**
   * Returns an instantiation of a constructor of {@link Overloads}.
   *
   * @param constructor a constructor
   * @param typeArguments the type arguments for the type parameters of {@code constructor}
   * @return a call to {@code constructor}
   */
  private static TypedClassOperation constructor(
      Constructor<?> constructor, ReferenceType... typeArguments) {
    return TypedOperation.forConstructor(constructor)
        .substitute(classSubstitution())
        .substitute(methodSubstitution(constructor, typeArguments));
  }

  /** Returns the substitution that instantiates {@link Overloads} by {@code Integer}. */
  private static Substitution classSubstitution() {
    return new Substitution(TypeVariable.forType(Overloads.class.getTypeParameters()[0]), INTEGER);
  }

  /**
   * Returns the substitution that maps the first type parameters of {@code executable}.
   *
   * @param executable a generic method or constructor
   * @param typeArguments the types to which to map the type parameters
   * @return the substitution
   */
  private static Substitution methodSubstitution(
      Executable executable, ReferenceType... typeArguments) {
    List<TypeVariable> typeParameters = new ArrayList<>();
    for (int i = 0; i < typeArguments.length; i++) {
      typeParameters.add(TypeVariable.forType(executable.getTypeParameters()[i]));
    }
    return new Substitution(typeParameters, typeArguments);
  }

  /**
   * Returns the type of a field of this class.
   *
   * @param fieldName the name of a field
   * @return the type of the field
   */
  private static ReferenceType type(String fieldName) {
    try {
      return ReferenceType.forType(CallFormTest.class.getDeclaredField(fieldName).getGenericType());
    } catch (NoSuchFieldException e) {
      throw new Error(e);
    }
  }
}
