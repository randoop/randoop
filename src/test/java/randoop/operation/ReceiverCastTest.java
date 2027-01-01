package randoop.operation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import compileerr.BridgeMethods;
import compileerr.BridgeSub;
import compileerr.GenericOuter;
import compileerr.HiddenMembers;
import compileerr.InaccessibleSupertype;
import compileerr.NonPublicMembers;
import compileerr.RawSupertypes;
import compileerr.hidden.NonPublicMembersSubclass;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.main.GenInputsAbstract;
import randoop.reflection.OperationExtractor;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.JavaTypes;
import randoop.types.NonParameterizedType;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeVariable;

/**
 * Tests that the code for a method call or a field access casts the receiver if and only if the
 * static type of the receiver variable would make the code wrong.
 */
public class ReceiverCastTest {

  /** Holds source files and class files. */
  @Rule public TemporaryFolder tempFolder = new TemporaryFolder();

  /** The value of {@link GenInputsAbstract#junit_package_name} before each test. */
  private final String originalPackageName = GenInputsAbstract.junit_package_name;

  /** Restores the value of {@link GenInputsAbstract#junit_package_name}. */
  @After
  public void restorePackageName() {
    GenInputsAbstract.junit_package_name = originalPackageName;
  }

  /** An ordinary inherited member needs no cast. */
  @Test
  public void testInheritedMember() throws Exception {
    Type derived = Type.forClass(HiddenMembers.Derived.class);
    TypedOperation inherited = method(HiddenMembers.Base.class, "inherited");
    check("derived0.inherited()", inherited, derived);
    check("derived0.notHidden", getter(HiddenMembers.Base.class, "notHidden"), derived);
    check("derived0.notHidden = 1", setter(HiddenMembers.Base.class, "notHidden"), derived);
    // The overriding method has a more specific return type.
    check("derived0.covariant()", method(HiddenMembers.Base.class, "covariant"), derived);

    // ArrayList overrides the abstract method Collection.size().
    ClassOrInterfaceType arrayListOfString =
        GenericClassType.forClass(ArrayList.class)
            .substitute(substitution(ArrayList.class, JavaTypes.STRING_TYPE));
    TypedOperation size =
        method(Collection.class, "size")
            .substitute(substitution(Collection.class, JavaTypes.STRING_TYPE));
    check("strList0.size()", size, arrayListOfString);
    TypedOperation getClass = method(Object.class, "getClass");
    check("strList0.getClass()", getClass, arrayListOfString);
  }

  /** A field that the class of the receiver hides needs a cast. */
  @Test
  public void testHiddenField() throws Exception {
    Type derived = Type.forClass(HiddenMembers.Derived.class);
    String receiver = "((compileerr.HiddenMembers.Base) derived0)";
    for (String name : new String[] {"differentType", "hiddenByPrivateField", "ambiguous"}) {
      checkCast(receiver + "." + name, getter(HiddenMembers.Base.class, name), derived);
    }
    // Without a cast, the code would compile, but it would access a different field.
    for (String name :
        new String[] {"sameType", "hiddenByIntermediateClass", "hiddenByStaticField"}) {
      check(receiver + "." + name, getter(HiddenMembers.Base.class, name), derived);
    }
    check(receiver + ".sameType = 1", setter(HiddenMembers.Base.class, "sameType"), derived);

    check("derived0.sameType", getter(HiddenMembers.Derived.class, "sameType"), derived);
    check(
        "derived0.hiddenByIntermediateClass",
        getter(HiddenMembers.Intermediate.class, "hiddenByIntermediateClass"),
        derived);
  }

  /**
   * An operation for a field that a class inherits from a raw type has that class, not the raw
   * type, as its receiver type. The receiver needs a cast if the class or one of its superclasses
   * hides the field.
   */
  @Test
  public void testHiddenFieldOfRawType() throws Exception {
    ClassOrInterfaceType hiding = ClassOrInterfaceType.forClass(RawSupertypes.HidingSub.class);
    ClassOrInterfaceType hidingSub =
        ClassOrInterfaceType.forClass(RawSupertypes.HidingSubSub.class);
    TypedClassOperation getter = getter(RawSupertypes.Base.class, "value");
    TypedClassOperation setter = setter(RawSupertypes.Base.class, "value");
    String cast = "((compileerr.RawSupertypes.RawSub) hidingSub";
    checkCast(cast + "0).value", getter.asInheritedFromRawType(hiding), hiding);
    checkCast(cast + "Sub0).value", getter.asInheritedFromRawType(hidingSub), hidingSub);
    check(
        cast + "Sub0).value = charSequence1", setter.asInheritedFromRawType(hidingSub), hidingSub);
    // The type of the variable is a subtype of the receiver type of the operation.
    checkCast(cast + "Sub0).value", getter.asInheritedFromRawType(hiding), hidingSub);

    // The class that declares the field is not accessible. Without a cast, the code would compile,
    // but it would access a different field.
    ClassOrInterfaceType hidingInaccessible =
        ClassOrInterfaceType.forClass(RawSupertypes.HidingInaccessibleRawSub.class);
    Class<?> inaccessibleBase = Class.forName("compileerr.RawSupertypes$InaccessibleBase");
    check(
        "((compileerr.RawSupertypes.InaccessibleRawSub) hidingInaccessibleRawSub0).item",
        getter(inaccessibleBase, "item").asInheritedFromRawType(hidingInaccessible),
        hidingInaccessible);

    ClassOrInterfaceType rawSub = ClassOrInterfaceType.forClass(RawSupertypes.RawSub.class);
    check("rawSub0.value", getter.asInheritedFromRawType(rawSub), rawSub);
  }

  /** A receiver of raw type needs a cast only if erasure changes the type of the member. */
  @Test
  public void testRawReceiver() throws Exception {
    Type rawBox = new NonParameterizedType(HiddenMembers.Box.class);
    Substitution boxOfString = substitution(HiddenMembers.Box.class, JavaTypes.STRING_TYPE);
    String receiver = "((compileerr.HiddenMembers.Box<java.lang.String>) box0)";
    checkCast(
        receiver + ".get()",
        method(HiddenMembers.Box.class, "get").substitute(boxOfString),
        rawBox);
    checkCast(
        receiver + ".value",
        getter(HiddenMembers.Box.class, "value").substitute(boxOfString),
        rawBox);
    checkCast(
        receiver + ".same(strArray1)",
        forString(method(HiddenMembers.Box.class, "same", Object[].class)),
        rawBox);
    checkCast(
        "((java.util.Collection<java.lang.String>) collection0).toArray(strArray1)",
        forString(method(Collection.class, "toArray", Object[].class)),
        new NonParameterizedType(Collection.class));

    check("box0.size()", method(HiddenMembers.Box.class, "size").substitute(boxOfString), rawBox);
  }

  /**
   * A receiver whose class views the class of an overriding method as raw needs a cast if erasure
   * changes the type of the call, even if the declaring class of the overridden method is not
   * generic.
   */
  @Test
  public void testRawViewOfOverrider() throws Exception {
    Type rawNode = new NonParameterizedType(HiddenMembers.GenericNode.class);
    Type rawNodeSubclass = Type.forClass(HiddenMembers.RawNodeSubclass.class);
    TypedOperation accept =
        forString(method(HiddenMembers.Node.class, "accept", HiddenMembers.Converter.class));
    TypedOperation same = forString(method(HiddenMembers.Node.class, "same", Class.class));
    String receiver = "((compileerr.HiddenMembers.Node) ";
    checkCast(receiver + "genericNode0).accept(strConverter1)", accept, rawNode);
    checkCast(receiver + "rawNodeSubclass0).accept(strConverter1)", accept, rawNodeSubclass);
    checkCast(
        receiver + "stringNodeSubclass0).accept(strConverter1)",
        accept,
        new NonParameterizedType(HiddenMembers.StringNodeSubclass.class));
    checkCast(
        receiver + "innerNode0).accept(strConverter1)",
        accept,
        new NonParameterizedType(GenericOuter.InnerNode.class).getRawtype());
    // An unchecked conversion makes the erased type Class assignable to Class<String>.
    check("genericNode0.same(strClass1)", same, rawNode);
    check("rawNodeSubclass0.same(strClass1)", same, rawNodeSubclass);

    // Not raw.
    ClassOrInterfaceType nodeOfString =
        GenericClassType.forClass(HiddenMembers.GenericNode.class)
            .substitute(substitution(HiddenMembers.GenericNode.class, JavaTypes.STRING_TYPE));
    check("strGenericNode0.accept(strConverter1)", accept, nodeOfString);
    Type stringNode = Type.forClass(HiddenMembers.StringNode.class);
    check("stringNode0.accept(strConverter1)", accept, stringNode);
  }

  /** A raw override of a generic method needs a cast. */
  @Test
  public void testRawOverride() throws Exception {
    Type rawFactory = Type.forClass(HiddenMembers.RawConverterFactory.class);
    String receiver = "((compileerr.HiddenMembers.ConverterFactory) rawConverterFactory0)";
    TypedClassOperation getConverter =
        method(HiddenMembers.ConverterFactory.class, "getConverter", Class.class);
    checkCast(receiver + ".getConverter(strClass1)", forString(getConverter), rawFactory);
    TypedClassOperation choose =
        method(HiddenMembers.ConverterFactory.class, "choose", Object.class);
    checkCast(receiver + ".choose(\"\")", forString(choose), rawFactory);
    // The return type of the raw override is the output type of the operation.
    Substitution toObject = new Substitution(choose.getTypeParameters(), JavaTypes.OBJECT_TYPE);
    check("rawConverterFactory0.choose(obj1)", choose.substitute(toObject), rawFactory);
  }

  /**
   * A class that implements a raw type can override a method that mentions a type variable only in
   * its return type. A call needs a cast if the return type of the override is not specific enough.
   */
  @Test
  public void testOverrideOfMethodOfRawSupertype() throws Exception {
    TypedClassOperation convert = method(HiddenMembers.Converter.class, "convert", String.class);
    TypedOperation convertToString =
        convert.substitute(substitution(HiddenMembers.Converter.class, JavaTypes.STRING_TYPE));
    checkCast(
        "((compileerr.HiddenMembers.Converter<java.lang.String>) rawConverter0).convert(\"\")",
        convertToString,
        Type.forClass(HiddenMembers.RawConverter.class));

    checkCast(
        "((compileerr.HiddenMembers.Converter<java.lang.String>) subGenericRawConverter0).convert(\"\")",
        convertToString,
        Type.forClass(HiddenMembers.SubGenericRawConverter.class));

    // The return type of the override is the output type of the operation.
    TypedOperation convertToObject =
        convert.substitute(substitution(HiddenMembers.Converter.class, JavaTypes.OBJECT_TYPE));
    check(
        "rawConverter0.convert(\"\")",
        convertToObject,
        Type.forClass(HiddenMembers.RawConverter.class));
    check(
        "rawStringConverter0.convert(\"\")",
        convertToString,
        Type.forClass(HiddenMembers.RawStringConverter.class));

    // Not raw.
    check(
        "stringConverter0.convert(\"\")",
        convertToString,
        Type.forClass(HiddenMembers.StringConverter.class));
  }

  /** If a test cannot name the declaring class, the cast is to an accessible subtype of it. */
  @Test
  public void testInaccessibleDeclaringClass() throws Exception {
    TypedClassOperation create = null;
    for (TypedOperation op :
        OperationExtractor.operations(InaccessibleSupertype.AbstractFactory.class)) {
      if (op.getName().endsWith(".create")) {
        create = (TypedClassOperation) op;
      }
    }
    checkCast(
        "((compileerr.InaccessibleSupertype.AbstractFactory) rawFactory0).create(\"\")",
        forString(create),
        Type.forClass(InaccessibleSupertype.RawFactory.class));
  }

  /**
   * If a field is hidden and its declaring class is inaccessible, Randoop uses the field only if a
   * test can access it via some accessible superclass.
   */
  @Test
  public void testHiddenFieldOfInaccessibleClass() throws Exception {
    assertEquals(
        new TreeSet<>(
            Arrays.asList(
                "HidingFields.<get>(instanceField)",
                "HidingFields.<set>(instanceField)",
                "HidingFields.<get>(staticField)",
                "HidingFields.<set>(staticField)",
                "HidingFieldsSubclass.<get>(notHidden)",
                "HidingFieldsSubclass.<set>(notHidden)")),
        fieldOperations(InaccessibleSupertype.HidingFieldsSubclass.class).keySet());

    Map<String, TypedOperation> operations =
        fieldOperations(InaccessibleSupertype.HidingInheritedFieldSubclass.class);
    Set<String> names = operations.keySet();
    assertTrue(names.toString(), names.contains("HidingInheritedField.<get>(instanceField)"));
    // A cast to InheritingFields makes the hidden field accessible.
    String getterName = "HidingInheritedFieldSubclass.<get>(instanceField)";
    String setterName = "HidingInheritedFieldSubclass.<set>(instanceField)";
    assertTrue(names.toString(), names.contains(getterName));
    assertTrue(names.toString(), names.contains(setterName));
    Type subclass = Type.forClass(InaccessibleSupertype.HidingInheritedFieldSubclass.class);
    String hiddenField =
        "((compileerr.InaccessibleSupertype.InheritingFields) hidingInheritedFieldSubclass0)"
            + ".instanceField";
    checkCast(hiddenField, operations.get(getterName), subclass);
    // Without a cast, the code would compile, but it would set a different field.
    check(hiddenField + " = \"\"", operations.get(setterName), subclass);
  }

  /** If a test cannot name a type argument of the cast type, the cast uses a wildcard instead. */
  @Test
  public void testInaccessibleTypeArgument() throws Exception {
    Class<?> subclass = InaccessibleSupertype.HidingGenericFieldsSubclass.class;
    Type subclassType = Type.forClass(subclass);
    Map<String, TypedOperation> operations = fieldOperations(subclass);
    String receiver =
        "((compileerr.InaccessibleSupertype.GenericFields<?,java.lang.String>)"
            + " hidingGenericFieldsSubclass0)";
    // Without a cast, the code would compile, but it would access a different field.
    check(
        receiver + ".intField",
        operations.get("HidingGenericFieldsSubclass.<get>(intField)"),
        subclassType);
    check(
        receiver + ".intField = 1",
        operations.get("HidingGenericFieldsSubclass.<set>(intField)"),
        subclassType);
    // A cast to the raw type would give the field the type Object rather than String.
    checkCast(
        receiver + ".genericField",
        operations.get("HidingGenericFieldsSubclass.<get>(genericField)"),
        subclassType);
  }

  /** The type argument that a test cannot name might belong to the enclosing type. */
  @Test
  public void testInaccessibleTypeArgumentOfEnclosingType() throws Exception {
    Class<?> subclass = InaccessibleSupertype.HidingInnerFieldSubclass.class;
    checkCast(
        "((compileerr.InaccessibleSupertype.GenericFields<?,java.lang.String>.Inner)"
            + " hidingInnerFieldSubclass0).innerField",
        fieldOperations(subclass).get("HidingInnerFieldSubclass.<get>(innerField)"),
        Type.forClass(subclass));
  }

  /** A non-public member might be accessible only in the class that declares it. */
  @Test
  public void testNonPublicMember() throws Exception {
    GenInputsAbstract.junit_package_name = "compileerr";
    Class<?> declaring = NonPublicMembers.class;
    Type subclass = Type.forClass(NonPublicMembersSubclass.class);
    String receiver = "((compileerr.NonPublicMembers) nonPublicMembersSubclass0)";
    checkCast(receiver + ".packageField", getter(declaring, "packageField"), subclass);
    checkCast(
        receiver + ".hiddenProtectedField", getter(declaring, "hiddenProtectedField"), subclass);
    checkCast(receiver + ".packageMethod()", method(declaring, "packageMethod"), subclass);
    checkCast(
        receiver + ".inheritedPackageMethod()",
        method(declaring, "inheritedPackageMethod"),
        subclass);
    checkCast(
        receiver + ".overriddenProtectedMethod()",
        method(declaring, "overriddenProtectedMethod"),
        subclass);

    String uncast = "nonPublicMembersSubclass0";
    check(uncast + ".protectedField", getter(declaring, "protectedField"), subclass);
    check(uncast + ".protectedMethod()", method(declaring, "protectedMethod"), subclass);
  }

  /**
   * A concrete class lacks an implementation of an interface method if it was compiled with an
   * older version of the interface. Then a call needs a cast.
   */
  @Test
  public void testUnimplementedMethod() throws Exception {
    String oldInterface = "public interface Evolving { void oldMethod(); }";
    String newInterface = "public interface Evolving { void oldMethod(); void newMethod(); }";
    String implementation =
        "public class Implementation implements Evolving { public void oldMethod() {} }";
    assertEquals("", compile("Evolving", oldInterface));
    assertEquals("", compile("Implementation", implementation));
    assertEquals("", compile("Evolving", newInterface));

    URL[] urls = {tempFolder.getRoot().toURI().toURL()};
    try (URLClassLoader loader = new URLClassLoader(urls)) {
      Class<?> evolving = loader.loadClass("Evolving");
      Type implementationType = Type.forClass(loader.loadClass("Implementation"));
      checkCast(
          "((Evolving) implementation0).newMethod()",
          method(evolving, "newMethod"),
          implementationType);
      check("implementation0.oldMethod()", method(evolving, "oldMethod"), implementationType);
    }
  }

  /**
   * The compiler ignores a visibility bridge, so a call needs a cast if the receiver's type makes
   * the class of the exposed method raw. The cast is to the class of the bridge, because the class
   * of the exposed method is inaccessible.
   */
  @Test
  public void testRawReceiverOfVisibilityBridge() throws Exception {
    Type rawLevels = new NonParameterizedType(BridgeMethods.Levels.class);
    checkCast(
        "((compileerr.BridgeMethods.Levels<java.lang.String>) levels0).only(strList1)",
        method(BridgeMethods.Levels.class, "only", Object.class)
            .substitute(substitution(BridgeMethods.Levels.class, JavaTypes.STRING_TYPE)),
        rawLevels);
  }

  /**
   * A raw subclass of the class of a visibility bridge makes the class of the exposed method raw,
   * even if the class of the bridge is not generic.
   */
  @Test
  public void testRawSubclassOfVisibilityBridge() throws Exception {
    TypedOperation only = method(BridgeSub.class, "only", Object.class);
    checkCast(
        "((compileerr.BridgeSub) genericBridgeSubChild0).only(\"\")",
        only,
        new NonParameterizedType(BridgeMethods.GenericBridgeSubChild.class));

    // Not raw.
    ClassOrInterfaceType childOfString =
        GenericClassType.forClass(BridgeMethods.GenericBridgeSubChild.class)
            .substitute(
                substitution(BridgeMethods.GenericBridgeSubChild.class, JavaTypes.STRING_TYPE));
    check("strGenericBridgeSubChild0.only(\"\")", only, childOfString);
  }

  /** A raw override of a generic method that a visibility bridge exposes needs a cast. */
  @Test
  public void testRawOverrideOfVisibilityBridge() throws Exception {
    TypedClassOperation sole =
        method(BridgeMethods.GenericOverloadingChild.class, "sole", CharSequence.class);
    checkCast(
        "((compileerr.BridgeMethods.GenericOverloadingChild) erasedOverrideChild0).sole(\"\")",
        forString(sole),
        Type.forClass(BridgeMethods.ErasedOverrideChild.class));
  }

  /**
   * Regression guard: if the exposed method of a visibility bridge has no usable generic signature,
   * the operation has the erased types of the bridge, so a call needs no cast.
   */
  @Test
  public void testVisibilityBridgeWithErasedTypes() throws Exception {
    check(
        "rawGrandchild0.only(obj1)",
        method(BridgeMethods.RawChild.class, "only", Object.class),
        new NonParameterizedType(BridgeMethods.RawGrandchild.class));
  }

  // ///////////////////////////////////////////////////////////////////////////
  // Helper methods
  //

  /**
   * Tests that the code for {@code operation} is {@code expected}, that it compiles, and that it
   * would not compile without the cast.
   *
   * @param expected the expected code, which casts the receiver
   * @param operation a method call or field access
   * @param receiverType the type of the receiver variable
   */
  private void checkCast(String expected, TypedOperation operation, Type receiverType)
      throws IOException {
    check(expected, operation, receiverType);
    String withoutCast = expected.replaceFirst("^\\(\\(.*?\\) (\\w+)\\)", "$1");
    assertNotEquals(expected, withoutCast);
    String source = source(withoutCast, operation, sequenceOfInputs(operation, receiverType));
    assertNotEquals("compiles without a cast: " + withoutCast, "", compile("Test", source));
  }

  /**
   * Tests that the code for {@code operation} is {@code expected}, and that it compiles.
   *
   * @param expected the expected code
   * @param operation a method call or field access
   * @param receiverType the type of the receiver variable
   */
  private void check(String expected, TypedOperation operation, Type receiverType)
      throws IOException {
    Sequence sequence = sequenceOfInputs(operation, receiverType);
    StringBuilder code = new StringBuilder();
    operation.appendCode(variables(sequence), code);
    assertEquals(expected, code.toString());
    assertEquals("", compile("Test", source(expected, operation, sequence)));
  }

  /**
   * Returns a sequence that creates each input of {@code operation}.
   *
   * @param operation an operation whose first input is a receiver
   * @param receiverType the type of the variable for the receiver
   * @return a sequence that creates each input of {@code operation}
   */
  private static Sequence sequenceOfInputs(TypedOperation operation, Type receiverType) {
    Sequence result = new Sequence();
    for (int i = 0; i < operation.getInputTypes().size(); i++) {
      Type type = i == 0 ? receiverType : operation.getInputTypes().get(i);
      TypedOperation initialization =
          type.isPrimitive()
              ? TypedOperation.createPrimitiveInitialization(type, 1)
              : TypedOperation.createNullOrZeroInitializationForType(type);
      result = result.extend(initialization, new ArrayList<Variable>());
    }
    return result;
  }

  /**
   * Returns each variable of {@code sequence}.
   *
   * @param sequence a sequence
   * @return each variable of {@code sequence}
   */
  private static List<Variable> variables(Sequence sequence) {
    List<Variable> result = new ArrayList<>();
    for (int i = 0; i < sequence.size(); i++) {
      result.add(sequence.getVariable(i));
    }
    return result;
  }

  /**
   * Returns the source code of a class named "Test" that contains {@code code}.
   *
   * @param code the code for {@code operation}
   * @param operation an operation
   * @param sequence a sequence whose variables are the inputs of {@code operation}
   * @return the source code of a class that contains {@code code}
   */
  private static String source(String code, TypedOperation operation, Sequence sequence) {
    Type outputType = operation.getOutputType();
    String packageName = GenInputsAbstract.junit_package_name;
    return (packageName == null ? "" : "package " + packageName + ";")
        + " class Test { void test() throws Throwable { "
        + sequence.toCodeString()
        + (outputType.isVoid() ? "" : outputType.getFqName() + " result = ")
        + code
        + "; } }";
  }

  /**
   * Compiles a class into the temporary folder.
   *
   * @param className the simple name of the class
   * @param source the source code of the class
   * @return the diagnostics if compilation fails, or the empty string if it succeeds
   */
  private String compile(String className, String source) throws IOException {
    Path sourceFile = tempFolder.getRoot().toPath().resolve(className + ".java");
    Files.write(sourceFile, source.getBytes(StandardCharsets.UTF_8));
    String directory = tempFolder.getRoot().getPath();
    List<String> options = new ArrayList<>();
    Collections.addAll(options, "-proc:none", "-implicit:none", "-d", directory, "-classpath");
    options.add(directory + File.pathSeparator + System.getProperty("java.class.path"));
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(null, null, null)) {
      boolean success =
          compiler
              .getTask(
                  null,
                  fileManager,
                  diagnostics,
                  options,
                  null,
                  fileManager.getJavaFileObjects(sourceFile.toFile()))
              .call();
      return success ? "" : diagnostics.getDiagnostics() + source;
    }
  }

  /**
   * Returns the operations of {@code c} that read or write a field.
   *
   * @param c a member class of {@link InaccessibleSupertype}
   * @return a map from the name of each field operation, without the name of {@link
   *     InaccessibleSupertype}, to the operation
   */
  private static Map<String, TypedOperation> fieldOperations(Class<?> c) throws Exception {
    Map<String, TypedOperation> result = new TreeMap<>();
    for (TypedOperation op : OperationExtractor.operations(c)) {
      if (op.getOperation() instanceof FieldGet || op.getOperation() instanceof FieldSet) {
        result.put(op.getName().replace(InaccessibleSupertype.class.getName() + "$", ""), op);
      }
    }
    return result;
  }

  /**
   * Returns the operation that calls a method.
   *
   * @param declaringClass a class
   * @param name the name of a method that {@code declaringClass} declares
   * @param parameterTypes the parameter types of the method
   * @return the operation that calls the method
   */
  private static TypedClassOperation method(
      Class<?> declaringClass, String name, Class<?>... parameterTypes) throws Exception {
    return TypedOperation.forMethod(declaringClass.getDeclaredMethod(name, parameterTypes));
  }

  /**
   * Returns the operation that reads a field.
   *
   * @param declaringClass a class
   * @param name the name of a field that {@code declaringClass} declares
   * @return the operation that reads the field
   */
  private static TypedClassOperation getter(Class<?> declaringClass, String name)
      throws NoSuchFieldException {
    Field field = declaringClass.getDeclaredField(name);
    return TypedOperation.createGetterForField(
        field, ClassOrInterfaceType.forClass(declaringClass), Type.forType(field.getGenericType()));
  }

  /**
   * Returns the operation that writes a field.
   *
   * @param declaringClass a class
   * @param name the name of a field that {@code declaringClass} declares
   * @return the operation that writes the field
   */
  private static TypedClassOperation setter(Class<?> declaringClass, String name)
      throws NoSuchFieldException {
    Field field = declaringClass.getDeclaredField(name);
    return TypedOperation.createSetterForField(
        field, ClassOrInterfaceType.forClass(declaringClass), Type.forType(field.getGenericType()));
  }

  /**
   * Returns the substitution that instantiates each type parameter of a class with one type.
   *
   * @param genericClass a generic class
   * @param argument a type
   * @return the substitution of {@code argument} for each type parameter of {@code genericClass}
   */
  private static Substitution substitution(Class<?> genericClass, ReferenceType argument) {
    return new Substitution(
        ClassOrInterfaceType.forClass(genericClass).getTypeParameters(), argument);
  }

  /**
   * Returns {@code operation} with each of its type parameters instantiated with {@code String}.
   *
   * @param operation a generic operation
   * @return the instantiation of {@code operation} with {@code String}
   */
  private static TypedClassOperation forString(TypedClassOperation operation) {
    List<TypeVariable> typeParameters = operation.getTypeParameters();
    List<ReferenceType> arguments =
        Collections.nCopies(typeParameters.size(), (ReferenceType) JavaTypes.STRING_TYPE);
    return operation.substitute(new Substitution(typeParameters, arguments));
  }
}
