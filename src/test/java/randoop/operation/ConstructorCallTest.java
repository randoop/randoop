package randoop.operation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import compileerr.GenericOuterSubclass;
import compileerr.OuterGeneric;
import compileerr.OuterSubclass;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.types.TypeVariable;

/** Tests for {@link ConstructorCall}. */
public class ConstructorCallTest {

  /**
   * A constructor call is not a message: it has no receiver argument. {@code
   * randoop.generation.ForwardGenerator} uses {@code isMessage()} to decide whether the first input
   * to an operation is a receiver.
   */
  @Test
  public void testIsMessage() throws NoSuchMethodException {
    Constructor<String> constructor = String.class.getConstructor(String.class);
    ConstructorCall constructorCall = new ConstructorCall(constructor);
    assertFalse(constructorCall.isMessage());
    assertFalse(constructorCall.isMethodCall());
    assertTrue(constructorCall.isConstructorCall());
  }

  /**
   * The first input type of an inner class constructor is the enclosing type of the inner class.
   * Reflection represents this constructor's outer instance parameter by the raw outer class.
   */
  @Test
  public void innerClassInputTypes() {
    TypeTuple inputTypes = constructorOf(OuterGeneric.Inner.class).getInputTypes();

    assertEquals(1, inputTypes.size());
    assertEquals(GenericClassType.forClass(OuterGeneric.class), inputTypes.get(0));
  }

  /**
   * The input types of an inner class constructor include the outer instance even if the
   * constructor has a generic signature, from which reflection omits the outer instance.
   */
  @Test
  public void genericInnerClassInputTypes() {
    TypeTuple inputTypes = constructorOf(OuterGeneric.GInner.class).getInputTypes();

    assertEquals(2, inputTypes.size());
    assertEquals(GenericClassType.forClass(OuterGeneric.class), inputTypes.get(0));
    assertEquals(
        TypeVariable.forType(OuterGeneric.GInner.class.getTypeParameters()[0]), inputTypes.get(1));
  }

  /** The input types of a generic constructor of an inner class include the outer instance. */
  @Test
  public void genericConstructorInputTypes() {
    TypeTuple inputTypes = constructorOf(OuterGeneric.GenericConstructor.class).getInputTypes();

    assertEquals(3, inputTypes.size());
    assertEquals(GenericClassType.forClass(OuterGeneric.class), inputTypes.get(0));
    assertTrue(inputTypes.get(1).isVariable());
    assertEquals(inputTypes.get(1), inputTypes.get(2));
  }

  /** The first input type is the immediately enclosing type of a class nested two levels deep. */
  @Test
  public void deepInnerClassInputTypes() {
    TypeTuple deepTypes = constructorOf(OuterGeneric.Inner.Deep.class).getInputTypes();
    assertEquals(2, deepTypes.size());
    assertEquals(ClassOrInterfaceType.forClass(OuterGeneric.Inner.class), deepTypes.get(0));

    TypeTuple gDeepTypes = constructorOf(OuterGeneric.GInner.GDeep.class).getInputTypes();
    assertEquals(2, gDeepTypes.size());
    assertEquals(ClassOrInterfaceType.forClass(OuterGeneric.GInner.class), gDeepTypes.get(0));
  }

  /** Instantiating the constructor gives the outer instance and the new object consistent types. */
  @Test
  public void instantiatedInnerClassTypes() {
    TypedClassOperation operation = instantiated(OuterGeneric.Inner.class);

    assertEquals(outerOfString(), operation.getInputTypes().get(0));
    assertEquals(
        "compileerr.OuterGeneric<java.lang.String>.Inner", operation.getOutputType().getFqName());
  }

  /** A qualified instance creation of a generic inner class needs type arguments. */
  @Test
  public void innerClassCode() {
    assertCode(".new Inner()", instantiated(OuterGeneric.Inner.class), outerOfString());
    assertCode(
        ".new GInner<java.lang.String>(\"\")",
        instantiated(OuterGeneric.GInner.class),
        outerOfString());
  }

  /** The Java language forbids type arguments in a qualified creation from a raw outer instance. */
  @Test
  public void innerClassCodeForRawOuter() {
    Type rawOuter = outerOfString().getRawtype();
    assertCode(".new Inner()", instantiated(OuterGeneric.Inner.class), rawOuter);
    assertCode(".new GInner(\"\")", instantiated(OuterGeneric.GInner.class), rawOuter);
  }

  /**
   * The Java language forbids type arguments in a qualified creation from an instance of a subclass
   * of the raw outer class.
   */
  @Test
  public void innerClassCodeForSubclassOfRawOuter() {
    Type subclass = ClassOrInterfaceType.forClass(RawOuterSubclass.class);
    assertCode(".new Inner()", instantiated(OuterGeneric.Inner.class), subclass);
    assertCode(".new GInner(\"\")", instantiated(OuterGeneric.GInner.class), subclass);
  }

  /**
   * Every supertype of a raw type is erased, even the supertype {@code OuterGeneric<String>} of a
   * non-generic supertype. Therefore, the Java language forbids type arguments if the outer
   * instance has raw type {@code GenericOuterSubclass}. It permits them for an inner class of a
   * non-generic class, because no erasure applies to that class.
   */
  @Test
  public void innerClassCodeForRawSubclassOfNonGenericClass() {
    Type rawSubclass = GenericClassType.forClass(GenericOuterSubclass.class).getRawtype();
    assertCode(".new GInner(\"\")", instantiated(OuterGeneric.GInner.class), rawSubclass);
    assertCode(
        ".new SubclassInner<java.lang.String>(\"\")",
        instantiated(OuterSubclass.SubclassInner.class),
        rawSubclass);
  }

  /** An outer instance can have the raw type of an inner class that declares no type parameters. */
  @Test
  public void innerClassCodeForRawInnerOuter() {
    Type rawInner = ClassOrInterfaceType.forClass(OuterGeneric.Inner.class).getRawtype();
    assertCode(".new Deep(\"\")", instantiated(OuterGeneric.Inner.Deep.class), rawInner);
  }

  /** The outer instance needs a cast only if its static type hides the inner class. */
  @Test
  public void innerClassCodeForSubclassOuter() {
    Type subclass = ClassOrInterfaceType.forClass(OuterSubclass.class);
    assertCode(
        ".new GInner<java.lang.String>(\"\")", instantiated(OuterGeneric.GInner.class), subclass);

    assertCastCode(OuterGeneric.Inner.class, OuterSubclass.class);
  }

  /**
   * The outer instance needs a cast if an interface makes the name of the inner class ambiguous.
   */
  @Test
  public void innerClassCodeForAmbiguousName() {
    assertCastCode(OuterGeneric.Inner.class, AmbiguousOuter.class);
  }

  /** A subclass in another package does not inherit a package-private inner class. */
  @Test
  public void innerClassCodeForPackagePrivateClass() throws ClassNotFoundException {
    Class<?> inner = Class.forName("compileerr.OuterGeneric$PackagePrivateInner");
    assertCastCode(inner, OtherPackageOuter.class);
    assertCode(
        ".new PackagePrivateInner()",
        instantiated(inner),
        ClassOrInterfaceType.forClass(OuterSubclass.class));
  }

  /** An interface with a member class that has the same name as an inner class. */
  public interface HasInner {
    /** A class whose name is the same as that of {@link OuterGeneric.Inner}. */
    class Inner {}
  }

  /** A class that inherits two member classes named {@code Inner}. */
  public static class AmbiguousOuter extends OuterGeneric<String> implements HasInner {}

  /** A subclass of the raw type {@link OuterGeneric}. */
  @SuppressWarnings("rawtypes")
  public static class RawOuterSubclass extends OuterGeneric {}

  /** A subclass of {@link OuterGeneric} in another package. */
  public static class OtherPackageOuter extends OuterGeneric<String> {}

  /**
   * Returns the operation for the only constructor of {@code c}.
   *
   * @param c a class that has one constructor
   * @return the operation for the constructor of {@code c}
   */
  private static TypedClassOperation constructorOf(Class<?> c) {
    Constructor<?>[] constructors = c.getDeclaredConstructors();
    assertEquals(1, constructors.length);
    return TypedOperation.forConstructor(constructors[0]);
  }

  /**
   * Returns the operation for the only constructor of {@code c}, with {@code String} substituted
   * for each type variable.
   *
   * @param c a class that has one constructor
   * @return an instantiated operation for the constructor of {@code c}
   */
  private static TypedClassOperation instantiated(Class<?> c) {
    TypedClassOperation operation = constructorOf(c);
    ReferenceType[] typeArguments = new ReferenceType[operation.getTypeParameters().size()];
    Arrays.fill(typeArguments, JavaTypes.STRING_TYPE);
    return operation.substitute(new Substitution(operation.getTypeParameters(), typeArguments));
  }

  /**
   * Returns the type {@code OuterGeneric<String>}.
   *
   * @return the type {@code OuterGeneric<String>}
   */
  private static ClassOrInterfaceType outerOfString() {
    return GenericClassType.forClass(OuterGeneric.class).instantiate(JavaTypes.STRING_TYPE);
  }

  /**
   * Returns a sequence that calls {@code constructor} with an outer instance variable of type
   * {@code outerType}. Each other argument is the default value of its type, such as the empty
   * string.
   *
   * @param constructor an inner class constructor
   * @param outerType the static type of the outer instance
   * @return a sequence whose last statement calls {@code constructor}
   */
  private static Sequence callWithDefaults(TypedClassOperation constructor, Type outerType) {
    Sequence sequence =
        new Sequence().extend(TypedOperation.createNullOrZeroInitializationForType(outerType));
    TypeTuple inputTypes = constructor.getInputTypes();
    for (int i = 1; i < inputTypes.size(); i++) {
      sequence =
          sequence.extend(TypedOperation.createNullOrZeroInitializationForType(inputTypes.get(i)));
    }
    List<Variable> inputs = new ArrayList<>();
    for (int i = 0; i < inputTypes.size(); i++) {
      inputs.add(sequence.getVariable(i));
    }
    return sequence.extend(constructor, inputs);
  }

  /**
   * Asserts that the code for a call to {@code constructor} is the name of the outer instance
   * variable followed by {@code expected}.
   *
   * @param expected the code that follows the outer instance variable
   * @param constructor an inner class constructor
   * @param outerType the static type of the outer instance
   */
  private static void assertCode(String expected, TypedClassOperation constructor, Type outerType) {
    Sequence sequence = callWithDefaults(constructor, outerType);
    String code = sequence.toCodeString();
    assertTrue(code, code.contains(" = " + sequence.getVariable(0).getName() + expected));
  }

  /**
   * Asserts that the code for a call to the constructor of {@code inner} casts the outer instance
   * to {@code OuterGeneric<String>}.
   *
   * @param inner an inner class of {@link OuterGeneric} whose constructor has no parameters
   * @param outer the static type of the outer instance, which is a subclass of {@code
   *     OuterGeneric<String>}
   */
  private static void assertCastCode(Class<?> inner, Class<?> outer) {
    Sequence sequence = callWithDefaults(instantiated(inner), ClassOrInterfaceType.forClass(outer));
    String code = sequence.toCodeString();
    String expected =
        String.format(
            " = ((compileerr.OuterGeneric<java.lang.String>) %s).new %s()",
            sequence.getVariable(0).getName(), inner.getSimpleName());
    assertTrue(code, code.contains(expected));
  }
}
