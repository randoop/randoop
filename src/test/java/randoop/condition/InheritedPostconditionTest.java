package randoop.condition;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.StringJoiner;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.DummyVisitor;
import randoop.compile.SequenceCompiler;
import randoop.condition.inherited.PublicMiddle;
import randoop.main.GenInputsAbstract;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.output.NameGenerator;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.test.DummyCheckGenerator;
import randoop.types.JavaTypes;

/** Tests the assertion for a postcondition that a method inherits from an overridden method. */
public class InheritedPostconditionTest {

  /** Holds the specification file that a test creates. */
  @Rule public TemporaryFolder tempFolder = new TemporaryFolder();

  /** A class whose methods have postconditions. */
  public static class Parent {
    /** A field that {@link Child} hides. */
    public int limit = 1;

    /** Creates a Parent. */
    public Parent() {}

    /**
     * Returns the limit.
     *
     * @return the limit
     */
    public int m() {
      return limit;
    }

    /**
     * Returns a number.
     *
     * @return a number
     */
    public Number number() {
      return 1;
    }

    /**
     * Returns this.
     *
     * @return this
     */
    public Parent self() {
      return this;
    }

    /**
     * Returns a list.
     *
     * @return a list
     */
    public List<?> list() {
      return Collections.singletonList("a");
    }

    /**
     * Returns an array of lists.
     *
     * @return an array of lists
     */
    public List<?>[] lists() {
      return new List<?>[] {list()};
    }

    /**
     * Returns false. Is overloaded.
     *
     * @param o ignored
     * @return false
     */
    public boolean check(Object o) {
      return false;
    }

    /**
     * Returns true. Is overloaded.
     *
     * @param s ignored
     * @return true
     */
    public boolean check(String s) {
      return true;
    }
  }

  /** A class that hides a field and overrides the methods of its superclass. */
  public static class Child extends Parent {
    /** Hides {@link Parent#limit}. */
    @SuppressWarnings("HidingField") // The purpose of this class is to hide a field.
    public int limit = 2;

    /** Creates a Child. */
    public Child() {}

    @Override
    public int m() {
      return limit;
    }

    @Override
    public Integer number() {
      return 2;
    }

    @Override
    public Child self() {
      return this;
    }

    @Override
    public List<String> list() {
      return Collections.singletonList("b");
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"}) // generic array creation
    public List<String>[] lists() {
      return new List[] {list()};
    }
  }

  /** A class, which a generated test cannot name, whose method has a postcondition. */
  static class HiddenParent {
    /** A field that each subclass inherits. */
    public int limit = 1;

    /**
     * Returns a number.
     *
     * @return a number
     */
    public Integer m() {
      return 1;
    }

    /**
     * Returns a number.
     *
     * @return a number
     */
    public Number number() {
      return 1;
    }
  }

  /** An accessible class that inherits a postcondition from an inaccessible one. */
  public static class ChildOfHidden extends HiddenParent {
    /** Creates a ChildOfHidden. */
    public ChildOfHidden() {}

    @Override
    public Integer m() {
      return 2;
    }

    @Override
    public Integer number() {
      return 2;
    }
  }

  /** A class that inherits from an inaccessible class in another package. */
  public static class ChildInOtherPackage extends PublicMiddle {
    /** Creates a ChildInOtherPackage. */
    public ChildInOtherPackage() {}

    @Override
    public Integer m() {
      return 2;
    }
  }

  /**
   * Returns its argument.
   *
   * @param x a number
   * @return {@code x}
   */
  public static Double identity(Double x) {
    return x;
  }

  /**
   * Returns its second argument.
   *
   * @param x ignored
   * @param y an object
   * @param z ignored
   * @return {@code y}
   */
  public static Object second(Double x, Object y, double z) {
    return y;
  }

  /**
   * An accessible class that does not override the method of its inaccessible superclass. The
   * compiler creates a bridge method in this class.
   */
  public static class BridgeToHidden extends HiddenParent {
    /** Creates a BridgeToHidden. */
    public BridgeToHidden() {}
  }

  /**
   * Returns false. Is overloaded.
   *
   * @param o ignored
   * @return false
   */
  public static boolean isChildOfHidden(Object o) {
    return false;
  }

  /**
   * Returns true. Is overloaded.
   *
   * @param c ignored
   * @return true
   */
  public static boolean isChildOfHidden(ChildOfHidden c) {
    return true;
  }

  /** A class whose name is the same as that of a dummy variable. */
  @SuppressWarnings("IdentifierName") // the purpose of this class
  public static class x1 {
    /** Do not instantiate. */
    private x1() {
      throw new Error("Do not instantiate");
    }

    /** A class whose method has a specification. */
    public static class Base {
      /** A field that {@link Derived} hides. */
      public int limit = 1;

      /** Creates a Base. */
      public Base() {}

      /**
       * Returns the limit.
       *
       * @return the limit
       */
      public int m() {
        return limit;
      }
    }

    /** A class that hides a field and overrides the method of its superclass. */
    public static class Derived extends Base {
      /** Hides {@link Base#limit}. */
      @SuppressWarnings("HidingField") // the purpose of this class
      public int limit = 2;

      /** Creates a Derived. */
      public Derived() {}

      @Override
      public int m() {
        return limit;
      }
    }
  }

  /** The assertion casts each variable to the type with which the postcondition was evaluated. */
  @Test
  public void inheritedPostconditionCastsVariables() throws Exception {
    String property = "result.intValue() == target.limit";
    ExecutableSequence es = execute(Parent.class, Child.class, "number", property);
    assertTrue(es.hasFailure());
    String receiver = "((" + Parent.class.getCanonicalName() + ") " + name(es, 0) + ")";
    String result = "((java.lang.Number) " + name(es, 1) + ")";
    assertAssertion(es, result + ".intValue() == " + receiver + ".limit");
  }

  /** The assertion accesses the field of the receiver that the inherited postcondition denotes. */
  @Test
  public void receiverHidesField() throws Exception {
    ExecutableSequence es = execute(Parent.class, Child.class, "m", "result == target.limit");
    assertTrue(es.hasFailure());
    assertAssertion(es, "int1 == ((" + Parent.class.getCanonicalName() + ") child0).limit");
  }

  /** The assertion accesses the field of the result that the inherited postcondition denotes. */
  @Test
  public void resultHidesField() throws Exception {
    ExecutableSequence es = execute(Parent.class, Child.class, "self", "result.limit == 2");
    assertTrue(es.hasFailure());
    assertAssertion(es, "((" + Parent.class.getCanonicalName() + ") child1).limit == 2");
  }

  /**
   * The assertion casts a result that has type arguments, so that it calls the same overload of
   * {@code check} that Randoop called.
   */
  @Test
  public void parameterizedResultIsCast() throws Exception {
    String property = "target.check(result.get(0))";
    ExecutableSequence es = execute(Parent.class, Child.class, "list", property);
    assertTrue(es.hasFailure());
    String receiver = "((" + Parent.class.getCanonicalName() + ") " + name(es, 0) + ")";
    String result = "((java.util.List) " + name(es, 1) + ")";
    assertAssertion(es, receiver + ".check(" + result + ".get(0))");
  }

  /** The assertion casts a result that is an array whose element type has type arguments. */
  @Test
  public void parameterizedArrayResultIsCast() throws Exception {
    String property = "target.check(result[0].get(0))";
    ExecutableSequence es = execute(Parent.class, Child.class, "lists", property);
    assertTrue(es.hasFailure());
    String receiver = "((" + Parent.class.getCanonicalName() + ") " + name(es, 0) + ")";
    String result = "((java.util.List[]) " + name(es, 1) + ")";
    assertAssertion(es, receiver + ".check(" + result + "[0].get(0))");
  }

  /** The type name in a cast is unchanged, even if it contains the name of a dummy variable. */
  @Test
  public void typeNameContainsDummyName() throws Exception {
    ExecutableSequence es = execute(x1.Base.class, x1.Derived.class, "m", "result == target.limit");
    assertTrue(es.hasFailure());
    assertAssertion(es, "int1 == ((" + x1.Base.class.getCanonicalName() + ") derived0).limit");
  }

  /** The assertion contains no cast if the postcondition is not inherited. */
  @Test
  public void noUnnecessaryCast() throws Exception {
    ExecutableSequence es = execute(Parent.class, Parent.class, "m", "result != target.limit");
    assertTrue(es.hasFailure());
    assertAssertion(es, "int1 != parent0.limit");
  }

  /** The assertion contains no cast if the overriding method declares the postcondition. */
  @Test
  public void localPostconditionHasNoCast() throws Exception {
    String property = "result.intValue() == target.limit";
    ExecutableSequence es = execute(Child.class, Child.class, "number", property);
    assertFalse(es.hasFailure());
    assertAssertion(es, name(es, 1) + ".intValue() == " + name(es, 0) + ".limit");
  }

  /** The assertion does not cast a variable to a type that the test cannot name. */
  @Test
  public void inaccessibleTypeHasNoCast() throws Exception {
    String property = "target.equals(target)";
    ExecutableSequence es = execute(HiddenParent.class, ChildOfHidden.class, "m", property);
    assertFalse(es.hasFailure());
    String receiver = name(es, 0);
    assertAssertion(es, receiver + ".equals(" + receiver + ")");
  }

  /** A postcondition can use a member of an inaccessible class that declares the method. */
  @Test
  public void memberOfInaccessibleClass() throws Exception {
    for (Class<?> calledClass : Arrays.asList(ChildOfHidden.class, BridgeToHidden.class)) {
      ExecutableSequence es = execute(HiddenParent.class, calledClass, "m", "target.limit == 1");
      assertFalse(es.hasFailure());
      assertAssertion(es, name(es, 0) + ".limit == 1");
    }
  }

  /**
   * If the declaring class is inaccessible, the evaluation of a postcondition calls the same
   * overload as the assertion does.
   */
  @Test
  public void overloadForInaccessibleClass() throws Exception {
    String method = InheritedPostconditionTest.class.getName() + ".isChildOfHidden";
    ExecutableSequence es =
        execute(HiddenParent.class, ChildOfHidden.class, "m", method + "(target)");
    assertFalse(es.hasFailure());
    assertAssertion(es, method + "(" + name(es, 0) + ")");
  }

  /**
   * A postcondition can use a member of an inaccessible class in another package, or the simple
   * name of a class in that package.
   */
  @Test
  public void inaccessibleClassInOtherPackage() throws Exception {
    Class<?> hiddenBase = PublicMiddle.class.getSuperclass();
    ExecutableSequence es =
        execute(hiddenBase, ChildInOtherPackage.class, "m", "target.limit == 1");
    assertFalse(es.hasFailure());
    assertAssertion(es, name(es, 0) + ".limit == 1");

    es = execute(hiddenBase, ChildInOtherPackage.class, "m", "PublicMiddle.yes()");
    assertFalse(es.hasFailure());
    assertAssertion(es, "PublicMiddle.yes()");
  }

  /** A postcondition of a method of a package-private class can use a member of that class. */
  @Test
  public void packagePrivateReceiver() throws Exception {
    Class<?> hiddenBase = PublicMiddle.class.getSuperclass();
    String packageName = hiddenBase.getPackage().getName();
    Class<?> hiddenChild = Class.forName(packageName + ".HiddenChild");
    // The called class itself declares the specification.
    ExecutableSequence es = execute(hiddenChild, hiddenChild, "m", "target.limit == 2");
    assertFalse(es.hasFailure());
    assertAssertion(es, name(es, 0) + ".limit == 2");
    assertTrue(execute(hiddenChild, hiddenChild, "m", "target.limit == 1").hasFailure());
    // The specification is inherited, and a test in another package cannot name the superclass.
    es = execute(hiddenBase, hiddenChild, "m", "target.limit == 2");
    assertFalse(es.hasFailure());
    assertAssertion(es, name(es, 0) + ".limit == 2");
    assertTrue(execute(hiddenBase, hiddenChild, "m", "target.limit == 1").hasFailure());

    // A test in the same package can name the superclass, whose field the postcondition denotes.
    String oldPackageName = GenInputsAbstract.junit_package_name;
    boolean oldOnlyPublic = GenInputsAbstract.only_test_public_members;
    GenInputsAbstract.junit_package_name = packageName;
    GenInputsAbstract.only_test_public_members = false;
    try {
      es = execute(hiddenBase, hiddenChild, "m", "target.limit == 1");
      assertFalse(es.hasFailure());
      String receiver = "((" + hiddenBase.getCanonicalName() + ") " + name(es, 0) + ")";
      assertAssertion(es, receiver + ".limit == 1");
      assertTrue(execute(hiddenBase, hiddenChild, "m", "target.limit == 2").hasFailure());
    } finally {
      GenInputsAbstract.junit_package_name = oldPackageName;
      GenInputsAbstract.only_test_public_members = oldOnlyPublic;
    }
  }

  /**
   * A postcondition of a method of a package-private class can declare classes that extend one
   * another.
   */
  @Test
  public void packagePrivateReceiverAndAuxiliaryClasses() throws Exception {
    Class<?> hiddenBase = PublicMiddle.class.getSuperclass();
    Class<?> hiddenChild = Class.forName(hiddenBase.getPackage().getName() + ".HiddenChild");
    // A1 extends A2 but B2 extends B1, so that neither alphabetical order nor its reverse defines
    // each superclass first. Verifying A2 and B1 requires loading their subclasses.
    String expression =
        "new Object() {"
            + " class A2 { int n() { return 1; } A2 a() { return new A1(); } }"
            + " class A1 extends A2 { }"
            + " class B1 { int n() { return 1; } B1 b() { return new B2(); } }"
            + " class B2 extends B1 { }"
            + " int n() { return new A2().a().n() + new B1().b().n(); }"
            + " }.n() == 2";
    ExecutableSequence es =
        execute(hiddenBase, hiddenChild, "m", expression + " && target.limit == 2");
    assertFalse(es.hasFailure());
    es = execute(hiddenBase, hiddenChild, "m", expression + " && target.limit == 1");
    assertTrue(es.hasFailure());
  }

  /** The name of an expression class differs from that of each existing class in its package. */
  @Test
  public void expressionClassNameIsUnused() {
    String packageName = InheritedPostconditionTest.class.getPackage().getName();
    String prefix = InheritedPostconditionTest.class.getSimpleName() + "$x";
    for (Class<?> neighbor : Arrays.asList(null, HiddenParent.class)) {
      // The class InheritedPostconditionTest$x1 exists.
      NameGenerator nameGenerator = new NameGenerator(prefix, 1, 0);
      assertEquals(
          prefix + "2",
          ExecutableBooleanExpression.unusedClassName(nameGenerator, packageName, neighbor));
    }
  }

  /**
   * A postcondition can use the simple name of a class in the package of the overridden method,
   * even if the overriding method's class is in the unnamed package.
   */
  @Test
  public void overriderInUnnamedPackage() throws Exception {
    Class<?> hiddenBase = PublicMiddle.class.getSuperclass();
    Class<?> child = Class.forName("ChildInUnnamedPackage");
    ExecutableSequence es = execute(hiddenBase, child, "m", "PublicMiddle.yes()");
    assertFalse(es.hasFailure());
    assertAssertion(es, "PublicMiddle.yes()");
    assertTrue(execute(hiddenBase, child, "m", "!PublicMiddle.yes()").hasFailure());

    es = execute(hiddenBase, child, "m", "target.limit == 1");
    assertFalse(es.hasFailure());
    assertAssertion(es, name(es, 0) + ".limit == 1");
    assertTrue(execute(hiddenBase, child, "m", "target.limit == 2").hasFailure());
  }

  /** The result has the type that the overridden method declares, even in an inaccessible class. */
  @Test
  public void resultTypeForInaccessibleClass() throws Exception {
    // This does not compile if the type of `result` is Integer.
    String property = "!(result instanceof Double)";
    ExecutableSequence es = execute(HiddenParent.class, ChildOfHidden.class, "number", property);
    assertFalse(es.hasFailure());
    assertAssertion(es, "!(((java.lang.Number) " + name(es, 1) + ") instanceof Double)");

    Class<?> hiddenBase = PublicMiddle.class.getSuperclass();
    es = execute(hiddenBase, ChildInOtherPackage.class, "m", property);
    assertFalse(es.hasFailure());
    assertAssertion(es, "!(((java.lang.Number) " + name(es, 1) + ") instanceof Double)");
  }

  /** The call and the assertion use the same boxed value. */
  @Test
  public void primitiveIsBoxedOnce() throws Exception {
    Method identity = InheritedPostconditionTest.class.getMethod("identity", Double.class);
    ExecutableSequence es = executeWithDouble(identity, "result == p0 && p0.equals(result)");
    assertFalse(es.hasFailure());
    String var = name(es, 0);
    String boxed = var + "Boxed";
    String result = name(es, 1);
    assertAssertion(es, result + " == " + boxed + " && " + boxed + ".equals(" + result + ")");
    String code = es.toCodeString();
    assertTrue(code, code.contains("java.lang.Double " + boxed + " = " + var + ";"));
    assertTrue(code, code.contains(".identity(" + boxed + ");"));
    assertCompiles(code);
  }

  /** If a primitive is passed to multiple parameters, all those of reference type share a box. */
  @Test
  public void primitiveIsBoxedOnceForMultipleParameters() throws Exception {
    Method second =
        InheritedPostconditionTest.class.getMethod(
            "second", Double.class, Object.class, double.class);
    ExecutableSequence es = executeWithDouble(second, "result == p0");
    assertFalse(es.hasFailure());
    String var = name(es, 0);
    String boxed = var + "Boxed";
    assertAssertion(es, name(es, 1) + " == " + boxed);
    String code = es.toCodeString();
    String call = ".second(" + boxed + ", (java.lang.Object) " + boxed + ", " + var + ");";
    assertTrue(code, code.contains(call));
    assertCompiles(code);
  }

  /** A primitive is not boxed if the postcondition does not mention it. */
  @Test
  public void unmentionedPrimitiveIsNotBoxed() throws Exception {
    Method identity = InheritedPostconditionTest.class.getMethod("identity", Double.class);
    String code = executeWithDouble(identity, "result != null").toCodeString();
    assertFalse(code, code.contains("Boxed"));
  }

  /**
   * Asserts that the code of a test compiles.
   *
   * @param code the source code of statements
   */
  private static void assertCompiles(String code) throws Exception {
    try (SequenceCompiler compiler = new SequenceCompiler()) {
      String classSource = "class C { void test() throws Throwable { " + code + " } }";
      assertNull(code, compiler.getCompilationError("C", classSource));
    }
  }

  /**
   * Executes a call to a static method, whose every argument is the same variable of type double.
   *
   * @param method a static method
   * @param property the postcondition of {@code method}; its parameters are named p0, p1, ...
   * @return the result of executing a sequence whose last statement calls the method
   */
  private ExecutableSequence executeWithDouble(Method method, String property) throws Exception {
    Class<?>[] parameterTypes = method.getParameterTypes();
    StringJoiner types = new StringJoiner(", ");
    StringJoiner names = new StringJoiner(", ");
    for (int i = 0; i < parameterTypes.length; i++) {
      types.add("\"" + parameterTypes[i].getName() + "\"");
      names.add("\"p" + i + "\"");
    }
    TypedClassOperation operation = TypedOperation.forMethod(method);
    try (SpecificationCollection collection =
        createCollection(
            method.getDeclaringClass(),
            method.getName(),
            types.toString(),
            names.toString(),
            property)) {
      operation.setExecutableSpecification(collection.getExecutableSpecification(method));
      Sequence sequence =
          new Sequence()
              .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.DOUBLE_TYPE, 1.5));
      sequence =
          sequence.extend(
              operation, Collections.nCopies(parameterTypes.length, sequence.getLastVariable()));
      ExecutableSequence es = new ExecutableSequence(sequence);
      es.execute(new DummyVisitor(), new DummyCheckGenerator());
      return es;
    }
  }

  /**
   * Creates a collection that contains one postcondition.
   *
   * @param specifiedClass the class whose method has the postcondition
   * @param methodName the name of the method
   * @param parameterTypes the quoted, comma-separated parameter types of the method
   * @param parameterNames the quoted, comma-separated parameter names of the method
   * @param property the postcondition of the method
   * @return a collection that contains only the given postcondition
   */
  private SpecificationCollection createCollection(
      Class<?> specifiedClass,
      String methodName,
      String parameterTypes,
      String parameterNames,
      String property)
      throws Exception {
    String json =
        String.format(
            "[{\"operation\": {\"classname\": \"%s\", \"name\": \"%s\","
                + " \"parameterTypes\": [%s]},"
                + " \"identifiers\": {\"parameters\": [%s],"
                + " \"receiverName\": \"target\", \"returnName\": \"result\"},"
                + " \"pre\": [], \"throws\": [], \"post\": [{\"description\": \"d\","
                + " \"guard\": {\"condition\": \"true\", \"description\": \"always\"},"
                + " \"property\": {\"condition\": \"%s\", \"description\": \"d\"}}]}]",
            specifiedClass.getName(), methodName, parameterTypes, parameterNames, property);
    Path file = tempFolder.getRoot().toPath().resolve("spec.json");
    Files.write(file, json.getBytes(UTF_8));
    return SpecificationCollection.create(Collections.singletonList(file));
  }

  /**
   * Returns the name of a variable.
   *
   * @param es a sequence
   * @param index the index of the statement that declares the variable
   * @return the name of the variable
   */
  private static String name(ExecutableSequence es, int index) {
    return es.sequence.getVariable(index).getName();
  }

  /**
   * Asserts that the code for {@code es} asserts {@code condition}.
   *
   * @param es an executed sequence
   * @param condition the expected source code of the postcondition
   */
  private static void assertAssertion(ExecutableSequence es, String condition) {
    String code = es.toCodeString();
    assertTrue(code, code.contains("(\"Post-condition: d\", " + condition + ");"));
  }

  /**
   * Executes a call to a method of {@code calledClass}, given a postcondition of the method of
   * {@code specifiedClass}.
   *
   * @param specifiedClass the class whose method has the postcondition
   * @param calledClass the class whose method to call, which it declares; is {@code specifiedClass}
   *     or a subclass
   * @param methodName the name of a method that has no formal parameters
   * @param property the postcondition of the method of {@code specifiedClass}
   * @return the result of executing a sequence whose last statement calls the method
   */
  private ExecutableSequence execute(
      Class<?> specifiedClass, Class<?> calledClass, String methodName, String property)
      throws Exception {
    // If there is a bridge method, getDeclaredMethod returns the method with the more specific
    // return type.
    Method method = calledClass.getDeclaredMethod(methodName);
    TypedClassOperation operation = TypedOperation.forMethod(method);
    try (SpecificationCollection collection =
        createCollection(specifiedClass, methodName, "", "", property)) {
      operation.setExecutableSpecification(collection.getExecutableSpecification(method));
      Sequence sequence =
          new Sequence().extend(TypedOperation.forConstructor(calledClass.getConstructor()));
      assertEquals(1, operation.getInputTypes().size());
      sequence = sequence.extend(operation, sequence.getLastVariable());
      ExecutableSequence es = new ExecutableSequence(sequence);
      es.execute(new DummyVisitor(), new DummyCheckGenerator());
      return es;
    }
  }
}
