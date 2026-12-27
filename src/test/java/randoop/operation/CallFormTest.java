package randoop.operation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import compileerr.BridgeMethods;
import compileerr.ProtectedGeneric;
import compileerr.hidden.StringProtectedGeneric;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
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
import randoop.main.GenInputsAbstract;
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

    public static <T extends List<?>> Box<T> wildcardBound(T x) {
      return null;
    }

    public static String wildcardBound(Collection<String> x) {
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

    public <T> void noResult(T x) {}
  }

  /** Overloads the method of its superclass. */
  public static class Sub extends Super {
    public String inSuperclass(Shown x) {
      return null;
    }

    /** Does not override {@code noResult(T)}, and returns the same type. */
    public void noResult(Box<String> x) {}
  }

  /** Declares overloads that are ambiguous for a raw List, if E is a raw List. */
  public static class ElementOrCollection<E> {
    public void elementOrCollection(E x) {}

    public void elementOrCollection(Collection<String> x) {}
  }

  /** Declares a method that has a type parameter of the class. */
  public static class Element<E> {
    public void element(E x) {}
  }

  /** Overloads the method of its superclass, but does not override it. */
  @SuppressWarnings("rawtypes")
  public static class OverloadsElement extends Element<List> {
    public <T> void element(List<T> x) {}
  }

  /** Overrides the method of its superclass. */
  public static class OverridesElement<F> extends Element<ArrayList<F>> {
    @Override
    public void element(ArrayList<F> x) {}
  }

  /** Declares a method that has a type parameter of the class. */
  public interface GenericInterface<T> {
    void inInterface(T x);
  }

  /** Implements a method of {@link GenericInterface}, but does not implement the interface. */
  public static class SuperclassOfImplementer {
    public void inInterface(String x) {}

    public void inHiddenInterface(String x) {}
  }

  /** Inherits the methods that implement its interfaces. */
  public static class Implementer extends SuperclassOfImplementer
      implements GenericInterface<String>, HiddenGenericInterface<String> {}

  /** Declares generic methods whose parameter types mention a type parameter of the class. */
  public static class GenericMethods<E> {
    public <T> void overriddenByErasure(E x, T y) {}

    public <T extends E> void bounded(T x) {}

    public <T> T resultOverriddenByErasure(E x, T y) {
      return y;
    }
  }

  /** Overrides each method with one that has different erased parameter types. */
  public static class OverridesByErasure extends GenericMethods<String> {
    @Override
    public void overriddenByErasure(String x, Object y) {}

    @Override
    @SuppressWarnings("unchecked")
    public Object resultOverriddenByErasure(String x, Object y) {
      return y;
    }
  }

  /** Overrides a method whose type parameter has a bound that is a type parameter of the class. */
  public static class OverridesBounded extends GenericMethods<Number> {
    @Override
    public <T extends Number> void bounded(T x) {}
  }

  /** Declares a method that is not generic. */
  public interface StringInterface {
    void inInterface(String x);
  }

  /** Inherits both overloads, so the compiler rejects a call that does not cast the receiver. */
  public abstract static class Ambiguous implements GenericInterface<String>, StringInterface {}

  /** Declares a method that has a type parameter of the class, in an inaccessible interface. */
  interface HiddenGenericInterface<T> {
    void inHiddenInterface(T x);
  }

  /** Declares overloads in a class that generated code cannot name. */
  static class HiddenElement<E> {
    public final void hiddenElement(E x) {}

    public final void hiddenElement(List<String> x) {}
  }

  /** Inherits the overloads of {@link HiddenElement}. */
  public static class ShownElement<E> extends HiddenElement<E> {}

  /** Declares a method that is not generic, in an inaccessible interface. */
  interface HiddenStringInterface {
    void inHiddenInterface(String x);
  }

  /** Inherits both overloads. */
  public abstract static class HiddenInterfaces
      implements HiddenGenericInterface<String>, HiddenStringInterface {}

  /** Inherits one of the overloads. */
  public abstract static class OneHiddenInterface implements HiddenStringInterface {}

  /** Declares overloads in an inaccessible interface. */
  interface HiddenOverloads<E> {
    void overloaded(List<E> x);

    <T> void overloaded(T x);
  }

  /** Inherits the overloads of an inaccessible interface. */
  public abstract static class ShownOverloads implements HiddenOverloads<String> {}

  /** A class for which source code cannot call one constructor. */
  public static class AmbiguousConstructor {
    /** Creates an AmbiguousConstructor. */
    @SuppressWarnings("rawtypes")
    public AmbiguousConstructor(List x) {}

    /** Creates an AmbiguousConstructor. */
    public <T> AmbiguousConstructor(Collection<T> x) {}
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

  /** An outer class that is generic. */
  public static class OuterBag<E> {
    /** Declares overloads that differ only in the use of the type parameter of the class. */
    public class InnerBag<F> {
      /** Creates an InnerBag. */
      public InnerBag(F x) {}

      /** Creates an InnerBag. */
      public InnerBag(Integer x) {}
    }
  }

  // The fields are used only for their types.
  OuterBag<String> stringOuterBag;
  Bag<Integer> integerBag;
  Map<String, Integer> stringIntegerMap;
  Box<String> stringBox;
  Box<Integer> integerBox;
  Box<? extends Number> wildcardBox;
  List<String> stringList;
  List<Integer> integerList;
  List<Object> objectList;
  ArrayList<String> stringArrayList;
  OverridesElement<String> overridesElement;
  ArrayList<?> wildcardList;
  Comparator<? super Integer> integerComparator;
  Overloads<Integer> overloads;

  @SuppressWarnings("rawtypes")
  Overloads rawOverloads;

  @SuppressWarnings("rawtypes")
  Bag rawBag;

  @SuppressWarnings("rawtypes")
  List rawList;

  @SuppressWarnings("rawtypes")
  ElementOrCollection<List> rawListOrCollection;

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
    TypedClassOperation operation = constructor(constructor, STRING_BOX);
    checkCode(
        "Overloads<Integer>.Inner v = r.new <Box<String>>Inner(x);",
        operation,
        type("overloads"),
        STRING_BOX);
    // Java ignores the type arguments if the outer instance has a raw type.
    checkCode(
        "Overloads<Integer>.Inner v ="
            + " (Overloads<Integer>.Inner) (Object) r.new Inner((Object) x);",
        operation,
        type("rawOverloads"),
        STRING_BOX);
  }

  /**
   * Tests a call to a constructor of a generic inner class, when only a call that names the raw
   * class works. Then the outer instance must have a raw type too.
   */
  @Test
  public void rawInnerClassConstructor() throws Exception {
    checkCode(
        "OuterBag<String>.InnerBag<Integer> v = (OuterBag<String>.InnerBag<Integer>) (Object)"
            + " ((OuterBag) r).new InnerBag((Object) x);",
        TypedOperation.forConstructor(
                OuterBag.InnerBag.class.getConstructor(OuterBag.class, Object.class))
            .substitute(
                new Substitution(
                    TypeVariable.forType(OuterBag.class.getTypeParameters()[0]), STRING))
            .substitute(
                new Substitution(
                    TypeVariable.forType(OuterBag.InnerBag.class.getTypeParameters()[0]), INTEGER)),
        type("stringOuterBag"),
        INTEGER);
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

  /**
   * Tests calls from a package that declares classes named {@code Object} and {@code Throwable}. In
   * that package, those simple names do not denote the classes in {@code java.lang}.
   */
  @Test
  public void shadowedJavaLang() throws Exception {
    String oldPackageName = GenInputsAbstract.junit_package_name;
    GenInputsAbstract.junit_package_name = "randoop.operation.shadow";
    try {
      // This call needs a type argument.
      assertTrue(method("not", STRING_BOX).isExpressible(createVariables(STRING_BOX)));
      // This call needs casts.
      assertTrue(method("nonGeneric", INTEGER).isExpressible(createVariables(INTEGER)));
    } finally {
      GenInputsAbstract.junit_package_name = oldPackageName;
    }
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
        "ArrayList<?> v = (ArrayList<?>) (Object) Overloads.boundOnly((Collection<?>) x);",
        method("boundOnly", capture, WILDCARD_LIST),
        WILDCARD_LIST);

    ReferenceType hiddenList = ReferenceType.forClass(HiddenList.class);
    checkCode(
        "HiddenList v = (HiddenList) (Object) Overloads.boundOnly((Collection<?>) x);",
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

    // The overloads have the same return type, so the code compiles even if the compiler chooses
    // the wrong one.
    method = Super.class.getMethod("noResult", Object.class);
    checkCode(
        "r.noResult((Object) x);",
        TypedOperation.forMethod(method).substitute(methodSubstitution(method, STRING_BOX)),
        ReferenceType.forClass(Sub.class),
        STRING_BOX);
  }

  /** Tests visibility bridges to generic methods, one of which the bridge's class overloads. */
  @Test
  public void visibilityBridge() throws Exception {
    ReferenceType child = ReferenceType.forClass(BridgeMethods.GenericOverloadingChild.class);
    checkCode(
        "String v = (String) (Object) r.pick((CharSequence) x);",
        bridge("pick", STRING),
        child,
        STRING);
    // The overload does not accept a StringBuilder.
    ReferenceType stringBuilder = ReferenceType.forClass(StringBuilder.class);
    checkCode("StringBuilder v = r.pick(x);", bridge("pick", stringBuilder), child, stringBuilder);
    // Not overloaded.
    checkCode("String v = r.sole(x);", bridge("sole", STRING), child, STRING);
  }

  /**
   * Returns an instantiation of a visibility bridge of {@link
   * BridgeMethods.GenericOverloadingChild}.
   *
   * @param name the name of the bridge
   * @param typeArgument the type argument for the method that the bridge exposes
   * @return a call to the bridge
   */
  private static TypedClassOperation bridge(String name, ReferenceType typeArgument)
      throws ReflectiveOperationException, RandoopSpecificationError {
    Method bridge =
        BridgeMethods.GenericOverloadingChild.class.getDeclaredMethod(name, CharSequence.class);
    assertTrue(bridge.isBridge());
    TypedClassOperation operation = TypedOperation.forMethod(bridge);
    return operation.substitute(new Substitution(operation.getTypeParameters(), typeArgument));
  }

  /** Tests a method that a subclass overloads or overrides with other erased parameter types. */
  @Test
  public void overriddenMethod() throws Exception {
    Method method = Element.class.getMethod("element", Object.class);
    TypeVariable typeParameter = TypeVariable.forType(Element.class.getTypeParameters()[0]);
    checkCode(
        "((Element<List>) r).element((List) x);",
        TypedOperation.forMethod(method)
            .substitute(new Substitution(typeParameter, type("rawList"))),
        ReferenceType.forClass(OverloadsElement.class),
        type("stringList"));
    // The compiler chooses the overrider, which is a call to the same method.
    TypedClassOperation operation =
        TypedOperation.forMethod(method)
            .substitute(new Substitution(typeParameter, type("stringArrayList")));
    List<Variable> inputs = createVariables(type("overridesElement"), type("stringArrayList"));
    StringBuilder code = new StringBuilder();
    operation.appendCode(inputs, code);
    assertEquals(
        inputs.get(0).getName() + ".element(" + inputs.get(1).getName() + ")", code.toString());
  }

  /** Tests a method that implements a method of an interface that its class does not implement. */
  @Test
  public void implementedBySuperclass() throws Exception {
    checkOverridden(
        "r.inInterface(x);",
        GenericInterface.class,
        STRING,
        null,
        ReferenceType.forClass(Implementer.class),
        STRING);
  }

  /** Tests a method that implements a method of an inaccessible interface. */
  @Test
  public void implementsInaccessibleInterface() throws Exception {
    checkOverridden(
        "r.inHiddenInterface(x);",
        HiddenGenericInterface.class,
        STRING,
        null,
        ReferenceType.forClass(Implementer.class),
        STRING);
  }

  /** Tests a method that is not generic, and that overrides a generic method. */
  @Test
  public void overriddenByErasure() throws Exception {
    checkOverridden(
        "r.overriddenByErasure(x, y);",
        GenericMethods.class,
        STRING,
        INTEGER,
        ReferenceType.forClass(OverridesByErasure.class),
        STRING,
        INTEGER);
  }

  /**
   * Tests an overrider whose erased parameter types are different, and whose return type is not
   * assignable to the return type of the overridden method.
   */
  @Test
  public void resultOverriddenByErasure() throws Exception {
    Method method =
        GenericMethods.class.getMethod("resultOverriddenByErasure", Object.class, Object.class);
    TypedClassOperation operation =
        TypedOperation.forMethod(method)
            .substitute(
                new Substitution(
                    TypeVariable.forType(GenericMethods.class.getTypeParameters()[0]), STRING))
            .substitute(methodSubstitution(method, INTEGER));
    checkUncompiledCode(
        "(Integer) (Object) r.resultOverriddenByErasure(x, (Object) y)",
        operation,
        ReferenceType.forClass(OverridesByErasure.class),
        STRING,
        INTEGER);
  }

  /** Tests a protected method whose overrider is not accessible in the package of the test. */
  @Test
  public void inaccessibleOverrider() throws Exception {
    String originalPackageName = GenInputsAbstract.junit_package_name;
    GenInputsAbstract.junit_package_name = "compileerr";
    try {
      checkUncompiledCode(
          "((compileerr.ProtectedGeneric<String>) r).lookup(x)",
          TypedOperation.forMethod(ProtectedGeneric.class.getDeclaredMethod("lookup", Object.class))
              .substitute(
                  new Substitution(
                      TypeVariable.forType(ProtectedGeneric.class.getTypeParameters()[0]), STRING)),
          ReferenceType.forClass(StringProtectedGeneric.class),
          STRING);
    } finally {
      GenInputsAbstract.junit_package_name = originalPackageName;
    }
  }

  /**
   * Defines its own copy of this test class and its member classes, with unparsable class files.
   */
  private static class UnparsableLoader extends ClassLoader {
    /** Creates an UnparsableLoader. */
    UnparsableLoader() {
      super(CallFormTest.class.getClassLoader());
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
      if (!name.startsWith(CallFormTest.class.getName())) {
        return super.loadClass(name, resolve);
      }
      Class<?> loaded = findLoadedClass(name);
      if (loaded != null) {
        return loaded;
      }
      ByteArrayOutputStream classFile = new ByteArrayOutputStream();
      try (InputStream is = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
        byte[] buffer = new byte[10000];
        for (int n = is.read(buffer); n != -1; n = is.read(buffer)) {
          classFile.write(buffer, 0, n);
        }
      } catch (IOException e) {
        throw new ClassNotFoundException(name, e);
      }
      return defineClass(name, classFile.toByteArray(), 0, classFile.size());
    }

    @Override
    public InputStream getResourceAsStream(String name) {
      return new ByteArrayInputStream(new byte[100]);
    }
  }

  /** Tests a receiver whose class file cannot be parsed. */
  @Test
  public void unparsableClassFile() throws Exception {
    Class<?> receiverClass = new UnparsableLoader().loadClass(OverridesByErasure.class.getName());
    Class<?> declaringClass = receiverClass.getSuperclass();
    Method method = declaringClass.getMethod("overriddenByErasure", Object.class, Object.class);
    TypedClassOperation operation =
        TypedOperation.forMethod(method)
            .substitute(
                new Substitution(
                    TypeVariable.forType(declaringClass.getTypeParameters()[0]), STRING))
            .substitute(methodSubstitution(method, INTEGER));
    assertTrue(isExpressible(operation, ReferenceType.forClass(receiverClass), STRING, INTEGER));
  }

  /**
   * Tests a receiver whose type is {@code String} or a boxed type. A value of such a type can be a
   * literal, but the receiver of a call is always a variable.
   */
  @Test
  public void literalReceiverType() throws Exception {
    checkOverridden("r.compareTo(x);", Comparable.class, STRING, null, STRING, STRING);
    checkOverridden("r.compareTo(x);", Comparable.class, INTEGER, null, INTEGER, INTEGER);
  }

  /** Tests a generic method whose overrider has a type parameter with a different bound. */
  @Test
  public void overriddenWithDifferentBound() throws Exception {
    checkOverridden(
        "r.bounded(x);",
        GenericMethods.class,
        ReferenceType.forClass(Number.class),
        INTEGER,
        ReferenceType.forClass(OverridesBounded.class),
        INTEGER);
  }

  /** Tests a parameter whose type is a type parameter of the class, instantiated by a raw type. */
  @Test
  public void rawTypeArgument() throws Exception {
    checkCode(
        "r.elementOrCollection((List<?>) x);",
        TypedOperation.forMethod(
                ElementOrCollection.class.getMethod("elementOrCollection", Object.class))
            .substitute(
                new Substitution(
                    TypeVariable.forType(ElementOrCollection.class.getTypeParameters()[0]),
                    type("rawList"))),
        type("rawListOrCollection"),
        type("rawList"));
  }

  /** Tests overloads that a class inherits from different interfaces. */
  @Test
  public void overloadsInInterfaces() throws Exception {
    ReferenceType ambiguous = ReferenceType.forClass(Ambiguous.class);
    checkCode(
        "((GenericInterface<String>) r).inInterface(x);",
        TypedOperation.forMethod(GenericInterface.class.getMethod("inInterface", Object.class))
            .substitute(
                new Substitution(
                    TypeVariable.forType(GenericInterface.class.getTypeParameters()[0]), STRING)),
        ambiguous,
        STRING);
    checkCode(
        "((StringInterface) r).inInterface(x);",
        TypedOperation.forMethod(StringInterface.class.getMethod("inInterface", String.class)),
        ambiguous,
        STRING);
  }

  /** Tests a type variable whose bound has a wildcard. */
  @Test
  public void wildcardBound() throws Exception {
    checkCode(
        "Box<List<String>> v ="
            + " (Box<List<String>>) (Object) Overloads.wildcardBound((List<?>) x);",
        method("wildcardBound", type("stringList")),
        type("stringList"));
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
    // Erasure makes add(Integer) more specific than add(E). If the code cast the receiver to
    // Bag<Integer>, then the call would be ambiguous.
    checkCode(
        "Box<Integer> v = (Box<Integer>) (Object) ((Bag) r).add((Object) x);",
        TypedOperation.forMethod(Bag.class.getMethod("add", Object.class))
            .substitute(
                new Substitution(TypeVariable.forType(Bag.class.getTypeParameters()[0]), INTEGER)),
        type("rawBag"),
        INTEGER);
  }

  /** Tests calls that source code cannot express. */
  @Test
  public void inexpressible() throws Exception {
    // No accessible type is a supertype of Shown and a subtype of Hidden.
    ReferenceType shown = ReferenceType.forClass(Shown.class);
    assertFalse(isExpressible(method("hiddenBound", shown), shown));
    // Both constructors accept every List, and neither is more specific.
    assertFalse(
        isExpressible(
            TypedOperation.forConstructor(AmbiguousConstructor.class.getConstructor(List.class)),
            type("stringList")));
    // The code cannot cast the receiver, because the interfaces are inaccessible.
    ReferenceType hiddenInterfaces = ReferenceType.forClass(HiddenInterfaces.class);
    TypedClassOperation operation =
        TypedOperation.forMethod(
            HiddenStringInterface.class.getMethod("inHiddenInterface", String.class));
    assertFalse(isExpressible(operation, hiddenInterfaces, STRING));
    // A receiver of another type can express a call to the same method.
    assertTrue(isExpressible(operation, ReferenceType.forClass(OneHiddenInterface.class), STRING));
  }

  /** Tests a method of an inaccessible interface, for a receiver whose type is accessible. */
  @Test
  public void inaccessibleDeclaringType() throws Exception {
    checkCode(
        "r.overloaded(x);",
        TypedOperation.forMethod(HiddenOverloads.class.getMethod("overloaded", List.class))
            .substitute(
                new Substitution(
                    TypeVariable.forType(HiddenOverloads.class.getTypeParameters()[0]), STRING)),
        ReferenceType.forClass(ShownOverloads.class),
        type("stringList"));
  }

  /** Tests a receiver that must be cast to a raw type, if the called method's class is hidden. */
  @Test
  public void rawReceiverOfHiddenClass() throws Exception {
    // As ReflectionManager does, use the accessible subclass as the declaring type.
    ClassOrInterfaceType shown = ClassOrInterfaceType.forClass(ShownElement.class);
    ReferenceType stringList = type("stringList");
    TypedClassOperation operation =
        TypedOperation.forMethod(HiddenElement.class.getMethod("hiddenElement", Object.class))
            .substitute(
                new Substitution(
                    TypeVariable.forType(HiddenElement.class.getTypeParameters()[0]), stringList))
            .getOperationForType(
                shown.substitute(
                    new Substitution(
                        TypeVariable.forType(ShownElement.class.getTypeParameters()[0]),
                        stringList)));
    checkCode(
        "((ShownElement) r).hiddenElement((Object) x);",
        operation,
        operation.getDeclaringType(),
        stringList);
  }

  /** Tests an operation that is not instantiated. */
  @Test
  public void uninstantiated() throws Exception {
    TypedClassOperation operation =
        TypedOperation.forMethod(Element.class.getMethod("element", Object.class));
    assertTrue(
        isExpressible(
            operation, operation.getInputTypes().get(0), operation.getInputTypes().get(1)));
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
    assertEquals(
        expected,
        operation.getOperationForType(operation.getDeclaringType()).getMethodTypeArguments());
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
    List<Variable> inputs = createVariables(variableTypes);
    assertTrue(operation.isExpressible(inputs));
    Sequence sequence = inputs.get(0).sequence.extend(operation, inputs);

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
    // The package of a generated test might declare a class named `Object`.
    assertFalse(call.toString(), call.toString().contains("(Object)"));
    String actual =
        call.toString()
            .replace(CallFormTest.class.getName() + ".", "")
            .replace("java.lang.", "")
            .replace("java.util.", "")
            .replace(" " + sequence.getLastVariable().getName() + " =", " v =");
    boolean hasReceiver =
        expected.contains(" r.") || expected.startsWith("r.") || expected.contains(" r).");
    for (int i = 0; i < inputs.size(); i++) {
      String name = String.valueOf("rxy".charAt(hasReceiver ? i : i + 1));
      actual = actual.replaceAll("\\b" + inputs.get(i).getName() + "\\b", name);
    }
    assertEquals(expected, actual);
  }

  /**
   * Checks the source code for a call for which the compiler chooses an overrider of the called
   * method.
   *
   * @param expected the source code, where the variable for the receiver is {@code r}, and the ones
   *     for the arguments are {@code x} and {@code y}
   * @param declaringClass a generic class that declares one method of the name in {@code expected}
   * @param classArgument the type argument for {@code declaringClass}
   * @param methodArgument the type argument for the method; null if the method is not generic
   * @param variableTypes the types of the variables that are the inputs to the method
   */
  private static void checkOverridden(
      String expected,
      Class<?> declaringClass,
      ReferenceType classArgument,
      ReferenceType methodArgument,
      Type... variableTypes)
      throws RandoopSpecificationError {
    String name = expected.substring(2, expected.indexOf('('));
    for (Method method : declaringClass.getDeclaredMethods()) {
      if (method.getName().equals(name)) {
        TypedClassOperation operation =
            TypedOperation.forMethod(method)
                .substitute(
                    new Substitution(
                        TypeVariable.forType(declaringClass.getTypeParameters()[0]),
                        classArgument));
        if (methodArgument != null) {
          operation = operation.substitute(methodSubstitution(method, methodArgument));
        }
        List<Variable> inputs = createVariables(variableTypes);
        assertTrue(operation.isExpressible(inputs));
        StringBuilder code = new StringBuilder();
        operation.appendCode(inputs, code);
        String actual = code + ";";
        for (int i = 0; i < inputs.size(); i++) {
          actual = actual.replace(inputs.get(i).getName(), String.valueOf("rxy".charAt(i)));
        }
        assertEquals(expected, actual);
        return;
      }
    }
    throw new Error("No method " + name + " in " + declaringClass);
  }

  /**
   * Checks the source code for a call, but does not compile it.
   *
   * @param expected the source code, without the package names of the JDK, where the variable for
   *     the receiver is {@code r}, and the ones for the arguments are {@code x} and {@code y}
   * @param operation the operation that makes the call
   * @param variableTypes the types of the variables that are the inputs to {@code operation}
   */
  private static void checkUncompiledCode(
      String expected, TypedClassOperation operation, Type... variableTypes) {
    List<Variable> inputs = createVariables(variableTypes);
    assertTrue(operation.isExpressible(inputs));
    StringBuilder code = new StringBuilder();
    operation.appendCode(inputs, code);
    String actual = code.toString().replace("java.lang.", "");
    for (int i = 0; i < inputs.size(); i++) {
      actual =
          actual.replaceAll(
              "\\b" + inputs.get(i).getName() + "\\b", String.valueOf("rxy".charAt(i)));
    }
    assertEquals(expected, actual);
  }

  /**
   * Returns true if source code can call {@code operation} on variables of the given types.
   *
   * @param operation an operation
   * @param variableTypes the types of the variables that are the inputs to {@code operation}
   * @return true if source code can express the call
   */
  private static boolean isExpressible(TypedClassOperation operation, Type... variableTypes) {
    return operation.isExpressible(createVariables(variableTypes));
  }

  /**
   * Returns the variables of a new sequence that initializes each of them to null or zero.
   *
   * @param types the types of the variables
   * @return the variables
   */
  private static List<Variable> createVariables(Type... types) {
    Sequence sequence = new Sequence();
    for (Type type : types) {
      TypedOperation initialization =
          type.isPrimitive()
              ? TypedOperation.createNullOrZeroInitializationForType(type)
              : TypedOperation.createNonreceiverInitialization(new NonreceiverTerm(type, null));
      sequence = sequence.extend(initialization);
    }
    List<Variable> result = new ArrayList<>();
    for (int i = 0; i < types.length; i++) {
      result.add(sequence.getVariable(i));
    }
    return result;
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
    PARAMETER_TYPES.put("wildcardBound", new Class<?>[] {List.class});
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
   * Returns an instantiation of a constructor of {@link Overloads} or {@link Overloads.Inner}.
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
