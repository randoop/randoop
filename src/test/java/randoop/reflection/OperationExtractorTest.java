package randoop.reflection;

import static org.hamcrest.CoreMatchers.anyOf;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import compileerr.AmbiguousFields;
import compileerr.MissingFieldTypes;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import org.apache.commons.io.IOUtils;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.main.GenInputsAbstract;
import randoop.operation.CallableOperation;
import randoop.operation.FieldGet;
import randoop.operation.FieldSet;
import randoop.operation.OperationParseException;
import randoop.operation.TypedOperation;
import randoop.reflection.accessibilitytest.InaccessibleTypesInput;
import randoop.sequence.Sequence;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;

/**
 * Tests for {@link OperationExtractor} to ensure it is collecting the right types and operations.
 * Tests separately for a concrete class and a generic class.
 */
public class OperationExtractorTest {

  @Test
  public void concreteClassTest() throws RandoopSpecificationError {
    Class<?> c;
    try {
      c = TypeNames.getTypeForName("randoop.reflection.ConcreteClass");
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("didn't find class: " + e);
      throw new Error("Unreachable");
    }
    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    Collection<TypedOperation> operations = OperationExtractor.operations(classType);
    assertEquals(c.getName(), classType.getBinaryName());

    assertEquals(14, operations.size());

    int genericOpCount = 0;
    int wildcardOpCount = 0;
    for (TypedOperation operation : operations) {
      if (operation.isGeneric()) {
        genericOpCount++;
      }
      if (operation.hasWildcardTypes()) {
        wildcardOpCount++;
      }
    }
    assertEquals(1, genericOpCount);
    assertEquals(1, wildcardOpCount);
  }

  @Test
  public void genericClassTest() throws RandoopSpecificationError {
    Class<?> c;
    try {
      c = TypeNames.getTypeForName("randoop.reflection.GenericClass");
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("didn't find class: " + e);
      throw new Error("Unreachable");
    }
    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    assertTrue(classType.isGeneric());

    assertFalse(classType.getTypeParameters().isEmpty());
    Substitution substitution =
        new Substitution(classType.getTypeParameters(), (ReferenceType) JavaTypes.STRING_TYPE);
    classType = classType.substitute(substitution);
    final Collection<TypedOperation> operations = OperationExtractor.operations(classType);
    assertEquals(21, operations.size());
  }

  @Test
  public void memberOfGenericTest() throws RandoopSpecificationError {
    String classname = "randoop.reflection.GenericTreeWithInnerNode";
    Class<?> c;
    try {
      c = TypeNames.getTypeForName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("did not find class: " + e);
      throw new Error("Unreachable");
    }
    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    assertTrue(classType.isGeneric());
    assertFalse(classType.getTypeParameters().isEmpty());

    Substitution substitution =
        new Substitution(classType.getTypeParameters(), (ReferenceType) JavaTypes.STRING_TYPE);
    classType = classType.substitute(substitution);

    final Collection<TypedOperation> operations = OperationExtractor.operations(classType);
    assertEquals(4, operations.size());

    ClassOrInterfaceType memberType = null;
    for (TypedOperation operation : operations) {
      if (!operation.getOutputType().equals(classType)
          && !operation.getOutputType().equals(JavaTypes.VOID_TYPE)) {
        memberType = (ClassOrInterfaceType) operation.getOutputType();
      }
    }
    assertNotNull(memberType);
    assertEquals(
        "randoop.reflection.GenericTreeWithInnerNode<java.lang.String>$Node",
        memberType.getBinaryName());
    assertFalse(memberType.isGeneric());
    assertTrue(memberType.isParameterized());
  }

  @Test
  public void memberExtendingEnclosingTest() throws RandoopSpecificationError {
    String classname = "randoop.reflection.GenericWithInnerSub$Inner";
    Class<?> c;
    try {
      c = TypeNames.getTypeForName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("did not find class: " + e);
      throw new Error("Unreachable");
    }
    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    assertFalse(classType.isGeneric());
    assertTrue(classType.getTypeParameters().isEmpty());
    assertFalse(classType.isParameterized());
    final Collection<TypedOperation> operations = OperationExtractor.operations(classType);
    assertEquals(3, operations.size());
  }

  @Test
  public void partialInstantiationTest() throws RandoopSpecificationError {
    final Set<TypedOperation> operations = new LinkedHashSet<>();
    // The superclass of PartialBindingInput has a package-private type argument.
    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate(
            this.getClass().getPackage().getName());
    ReflectionManager mgr = new ReflectionManager(accessibility);

    String classname = "randoop.reflection.PartialBindingInput";
    Class<?> c;
    try {
      c = TypeNames.getTypeForName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("did not find class: " + e);
      throw new Error("Unreachable");
    }
    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    assertFalse(classType.isGeneric());
    assertFalse(classType.isParameterized());
    assertTrue(classType.getTypeParameters().isEmpty());
    final OperationExtractor extractor =
        new OperationExtractor(classType, new DefaultReflectionPredicate(), accessibility);
    mgr.apply(extractor, classType.getRuntimeClass());
    operations.addAll(extractor.getOperations());
    assertEquals(4, operations.size());
  }

  @Test
  public void inaccessibleArgumentTest() throws RandoopSpecificationError {
    String classname = "randoop.reflection.accessibilitytest.InaccessibleArgumentInput";
    Class<?> c;
    try {
      c = TypeNames.getTypeForName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      fail("did not find class: " + e);
      throw new Error("Unreachable");
    }

    final Collection<TypedOperation> operations = OperationExtractor.operations(c);
    assertEquals(3, operations.size());
    for (TypedOperation operation : operations) {
      assertThat(
          "should be wildcard or variable",
          operation.getName(),
          anyOf(
              is(
                  equalTo(
                      "randoop.reflection.accessibilitytest.InaccessibleArgumentInput.mTypeVariable")),
              is(
                  equalTo(
                      "randoop.reflection.accessibilitytest.InaccessibleArgumentInput.mWildcard")),
              is(equalTo("java.lang.Object.getClass"))));
    }
  }

  /**
   * {@link OperationExtractor} creates an operation for a field only if source code can name the
   * field.
   */
  @Test
  public void ambiguousFieldTest() throws RandoopSpecificationError {
    // `f`, `s`, and `t` of `Hidden` are ambiguous.
    assertEquals(
        fieldOperations(
            "Ambiguous.<get>(UNIQUE)",
            "Ambiguous.<get>(g)",
            "Ambiguous.<get>(u)",
            "Ambiguous.<set>(g)",
            "Ambiguous.<set>(u)",
            "Constants.<get>(f)",
            "Constants.<get>(s)",
            "Constants.<get>(t)"),
        fieldOperations(AmbiguousFields.Ambiguous.class, AccessibilityPredicate.IS_PUBLIC));
    assertEquals(
        fieldOperations("PublicInterface.<get>(K)"),
        fieldOperations(AmbiguousFields.TwoInterfaces.class, AccessibilityPredicate.IS_PUBLIC));
    // Fields of `Intermediate` hide `f` and `s` of `Hidden`.
    assertEquals(
        fieldOperations(
            "HiddenByIntermediate.<get>(UNIQUE)",
            "HiddenByIntermediate.<get>(g)",
            "HiddenByIntermediate.<get>(t)",
            "HiddenByIntermediate.<get>(u)",
            "HiddenByIntermediate.<set>(g)",
            "HiddenByIntermediate.<set>(u)"),
        fieldOperations(
            AmbiguousFields.HiddenByIntermediate.class, AccessibilityPredicate.IS_PUBLIC));
    // A test can name a static field through `Middle`, and it can name the instance field `f` by
    // casting the receiver to `Middle`.
    assertEquals(
        fieldOperations(
            "BelowMiddle.<get>(UNIQUE)",
            "BelowMiddle.<get>(f)",
            "BelowMiddle.<get>(g)",
            "BelowMiddle.<get>(u)",
            "BelowMiddle.<set>(f)",
            "BelowMiddle.<set>(g)",
            "BelowMiddle.<set>(u)",
            "Constants.<get>(f)",
            "Constants.<get>(s)",
            "Constants.<get>(t)",
            "Middle.<get>(s)",
            "Middle.<get>(t)",
            "Middle.<set>(s)"),
        fieldOperations(AmbiguousFields.BelowMiddle.class, AccessibilityPredicate.IS_PUBLIC));
    assertEquals(
        fieldOperations("PrivateAndInterface.<get>(K)"),
        fieldOperations(
            AmbiguousFields.PrivateAndInterface.class, AccessibilityPredicate.IS_PUBLIC));
    // A test can name a static field through `GenericMiddle`, whether or not it is raw.
    assertEquals(
        fieldOperations(
            "Constants.<get>(f)",
            "Constants.<get>(s)",
            "Constants.<get>(t)",
            "GenericMiddle<T>.<get>(s)",
            "GenericMiddle<T>.<set>(s)"),
        fieldOperations(AmbiguousFields.GenericSub.class, AccessibilityPredicate.IS_PUBLIC));
    assertEquals(
        fieldOperations(
            "Constants.<get>(f)",
            "Constants.<get>(s)",
            "Constants.<get>(t)",
            "GenericMiddle.<get>(s)",
            "GenericMiddle.<set>(s)"),
        fieldOperations(AmbiguousFields.RawSub.class, AccessibilityPredicate.IS_PUBLIC));
    // The synthetic field `this$0` of `InnerMiddle` does not hide `this$0` of `DollarField`.
    assertTrue(
        Arrays.stream(AmbiguousFields.BelowInner.class.getSuperclass().getDeclaredFields())
            .anyMatch(f -> f.isSynthetic() && f.getName().equals("this$0")));
    assertEquals(
        fieldOperations("BelowInner.<get>(this$0)", "BelowInner.<set>(this$0)"),
        fieldOperations(AmbiguousFields.BelowInner.class, AccessibilityPredicate.IS_PUBLIC));
    // A test in the package of `Hidden` can name `Hidden`.
    assertTrue(
        fieldOperations(
                AmbiguousFields.Ambiguous.class,
                new AccessibilityPredicate.PackageAccessibilityPredicate(
                    AmbiguousFields.class.getPackage().getName()))
            .contains("Hidden.<get>(s)"));
  }

  /**
   * Parsing the parsable string of a getter or setter yields an equal operation, even if the
   * operation's declaring type inherits the field from a class that a test cannot name.
   */
  @Test
  public void parseInheritedFieldTest() throws OperationParseException, RandoopSpecificationError {
    Set<String> descriptors = new HashSet<>();
    for (Class<?> c :
        Arrays.asList(
            AmbiguousFields.Ambiguous.class,
            AmbiguousFields.HiddenByIntermediate.class,
            AmbiguousFields.BelowMiddle.class,
            AmbiguousFields.PrivateAndInterface.class,
            InaccessibleTypesInput.StringSub.class,
            InaccessibleTypesInput.RawSub.class)) {
      for (TypedOperation operation : OperationExtractor.operations(c)) {
        CallableOperation op = operation.getOperation();
        String descriptor = operation.toParsableString();
        if (op instanceof FieldGet) {
          assertEquals(descriptor, operation, FieldGet.parse(descriptor));
        } else if (op instanceof FieldSet) {
          assertEquals(descriptor, operation, FieldSet.parse(descriptor));
        } else {
          continue;
        }
        descriptors.add(descriptor);
      }
    }
    String prefix = AmbiguousFields.class.getName() + "$";
    String unique = prefix + "Ambiguous.<get>(" + prefix + "Hidden.UNIQUE)";
    assertTrue(descriptors.toString(), descriptors.contains(unique));
    // The simple name `f` is ambiguous in `BelowMiddle`.
    String f = prefix + "BelowMiddle.<set>(" + prefix + "Hidden.f)";
    assertTrue(descriptors.toString(), descriptors.contains(f));
  }

  /** A field name cannot be qualified by a class that is not a supertype. */
  @Test
  public void parseFieldOfUnrelatedClassTest() {
    String prefix = AmbiguousFields.class.getName() + "$";
    String descriptor = prefix + "TwoInterfaces.<get>(" + prefix + "Hidden.UNIQUE)";
    try {
      FieldGet.parse(descriptor);
    } catch (OperationParseException e) {
      assertTrue(e.getMessage(), e.getMessage().contains("is not a supertype of"));
      return;
    }
    fail("Expected OperationParseException to be thrown");
  }

  /**
   * A non-public field makes a name ambiguous if the test is in the package of the field, even if
   * Randoop tests only public members.
   */
  @Test
  public void ambiguousNonPublicFieldTest() throws RandoopSpecificationError {
    String originalPackageName = GenInputsAbstract.junit_package_name;
    try {
      GenInputsAbstract.junit_package_name = null;
      assertEquals(
          fieldOperations("ProtectedAndInterface.<get>(K)"),
          fieldOperations(
              AmbiguousFields.ProtectedAndInterface.class, AccessibilityPredicate.IS_PUBLIC));
      GenInputsAbstract.junit_package_name = AmbiguousFields.class.getPackage().getName();
      assertEquals(
          fieldOperations(),
          fieldOperations(
              AmbiguousFields.ProtectedAndInterface.class, AccessibilityPredicate.IS_PUBLIC));
      // A class in another package prevents inheritance of the package-private field `K`.
      assertEquals(
          fieldOperations("CrossAndInterface.<get>(K)"),
          fieldOperations(
              AmbiguousFields.CrossAndInterface.class, AccessibilityPredicate.IS_PUBLIC));
    } finally {
      GenInputsAbstract.junit_package_name = originalPackageName;
    }
  }

  /**
   * {@link OperationExtractor} does not abort if a class inherits a constant that reflection cannot
   * make accessible. {@code ZipEntry} inherits constants from the package-private interface {@code
   * java.util.zip.ZipConstants}, and under Java 17 and later, its module does not open its package.
   */
  @Test
  public void constantOfUnopenedPackageTest() throws RandoopSpecificationError {
    Set<String> names = new TreeSet<>();
    for (TypedOperation operation : OperationExtractor.operations(ZipEntry.class)) {
      names.add(operation.getName());
    }
    assertTrue(names.toString(), names.contains("java.util.zip.ZipEntry.getName"));
  }

  /**
   * {@link OperationExtractor} creates operations for the fields of a class even if reflection
   * cannot list the fields of its superclass, because the type of a private field is absent.
   */
  @Test
  public void missingFieldTypeTest() throws ClassNotFoundException, RandoopSpecificationError {
    assertEquals(
        fieldOperations(
            "Visible.<get>(f)", "Visible.<get>(s)", "Visible.<set>(f)", "Visible.<set>(s)"),
        fieldOperations(
            loadWithoutMissing(MissingFieldTypes.Visible.class.getName()),
            AccessibilityPredicate.IS_PUBLIC));
    assertEquals(
        fieldOperations("Ambiguous.<get>(s)", "Ambiguous.<set>(s)", "Constants.<get>(f)"),
        fieldOperations(
            loadWithoutMissing(MissingFieldTypes.Ambiguous.class.getName()),
            AccessibilityPredicate.IS_PUBLIC));
  }

  /**
   * An access to an ambiguous or hidden field casts the receiver, even if reflection cannot list
   * the fields of the class that declares the field, or of a superclass of the receiver's class
   * that hides the field, because the type of a private field is absent.
   */
  @Test
  public void missingFieldTypeCastTest() throws ClassNotFoundException, RandoopSpecificationError {
    checkCastToVisible(MissingFieldTypes.SubVisible.class, "subVisible0");
    checkCastToVisible(MissingFieldTypes.PublicHiding.class, "publicHiding0");
    checkCastToVisible(MissingFieldTypes.BelowUnlistable.class, "belowUnlistable0");
  }

  /**
   * Checks that the getter and the setter for {@code f} of {@link MissingFieldTypes.Visible} cast a
   * receiver of a given type to {@code Visible}.
   *
   * @param receiverClass a subclass of {@link MissingFieldTypes.Visible}
   * @param receiverName the name of the variable that contains the receiver
   */
  private static void checkCastToVisible(Class<?> receiverClass, String receiverName)
      throws ClassNotFoundException, RandoopSpecificationError {
    Class<?> loaded = loadWithoutMissing(receiverClass.getName());
    Class<?> visible = loaded;
    while (!visible.getName().equals(MissingFieldTypes.Visible.class.getName())) {
      visible = visible.getSuperclass();
    }
    Sequence sequence =
        new Sequence()
            .extend(findOperation(loaded, "<init>"), Collections.emptyList())
            .extend(
                TypedOperation.createPrimitiveInitialization(JavaTypes.INT_TYPE, 3),
                Collections.emptyList());
    sequence =
        sequence.extend(
            findOperation(visible, ".<get>(f)"),
            Collections.singletonList(sequence.getVariable(0)));
    sequence =
        sequence.extend(
            findOperation(visible, ".<set>(f)"),
            Arrays.asList(sequence.getVariable(0), sequence.getVariable(1)));
    String code = sequence.toCodeString();
    String access = "((compileerr.MissingFieldTypes.Visible) " + receiverName + ").f";
    assertTrue(code, code.contains(" = " + access + ";"));
    assertTrue(code, code.contains(access + " = "));
  }

  /**
   * Returns the operation of a class whose name ends with the given string.
   *
   * @param c a class
   * @param nameSuffix the end of the name of an operation
   * @return the operation
   */
  private static TypedOperation findOperation(Class<?> c, String nameSuffix)
      throws RandoopSpecificationError {
    for (TypedOperation operation : OperationExtractor.operations(c)) {
      if (operation.getName().endsWith(nameSuffix)) {
        return operation;
      }
    }
    throw new AssertionError("No operation " + nameSuffix + " in " + c);
  }

  /**
   * If a cast of the receiver to a superclass makes a field accessible, then {@link
   * OperationExtractor} creates operations for the field, even if reflection cannot list the fields
   * of a class between that superclass and the class under test.
   */
  @Test
  public void missingFieldTypeBelowVisibleTest()
      throws ClassNotFoundException, RandoopSpecificationError {
    assertEquals(
        fieldOperations(
            "BelowUnlistable.<get>(f)",
            "BelowUnlistable.<set>(f)",
            "Visible.<get>(s)",
            "Visible.<set>(s)"),
        fieldOperations(
            loadWithoutMissing(MissingFieldTypes.BelowUnlistable.class.getName()),
            AccessibilityPredicate.IS_PUBLIC));
  }

  /**
   * {@link OperationExtractor} omits only the field whose type has an absent type argument, not
   * every member of the class that inherits the field.
   */
  @Test
  public void missingFieldTypeArgumentTest()
      throws ClassNotFoundException, RandoopSpecificationError {
    assertEquals(
        fieldOperations("ListChild.<get>(present)", "ListChild.<set>(present)"),
        fieldOperations(
            loadWithoutMissing(MissingFieldTypes.ListChild.class.getName()),
            AccessibilityPredicate.IS_PUBLIC));
  }

  /**
   * {@link OperationExtractor} accesses a static field through the superclass of a class, even if
   * reflection cannot read the interfaces of the class because a type argument is absent.
   */
  @Test
  public void missingInterfaceArgumentTest()
      throws ClassNotFoundException, RandoopSpecificationError {
    assertEquals(
        fieldOperations("StaticConstants.<get>(s)", "Visible.<get>(s)", "Visible.<set>(s)"),
        fieldOperations(
            loadWithoutMissing(MissingFieldTypes.UnreadableInterface.class.getName()),
            AccessibilityPredicate.IS_PUBLIC));
  }

  /**
   * {@link OperationExtractor} accesses a static field through a direct supertype of a class, even
   * if reflection cannot read the declaration of that supertype, or of another one, because a type
   * argument is absent.
   */
  @Test
  public void missingSupertypeArgumentTest()
      throws ClassNotFoundException, RandoopSpecificationError {
    assertEquals(
        fieldOperations("GenericConstants.<get>(L)", "PublicConstants.<get>(K)"),
        fieldOperations(
            loadWithoutMissing(MissingFieldTypes.UnreadableTag.class.getName()),
            AccessibilityPredicate.IS_PUBLIC));
    // `GenericConstants` is not raw, because reflection can read the interfaces.
    assertEquals(
        fieldOperations(
            "GenericConstants<java.lang.String>.<get>(L)",
            "GenericKL.<get>(K)",
            "GenericKL.<get>(L)",
            "PublicConstants.<get>(K)"),
        fieldOperations(
            loadWithoutMissing(MissingFieldTypes.UnreadableSuperclass.class.getName()),
            AccessibilityPredicate.IS_PUBLIC));
  }

  /**
   * {@link OperationExtractor} creates no operation for an inherited field if a class between the
   * field's class and the class under test might hide the field. Reflection cannot list the fields
   * of the class in between, because the type of a private field is absent.
   */
  @Test
  public void missingFieldTypeHidingTest()
      throws ClassNotFoundException, RandoopSpecificationError {
    assertEquals(
        fieldOperations(),
        fieldOperations(
            loadWithoutMissing(MissingFieldTypes.UnlistableChild.class.getName()),
            AccessibilityPredicate.IS_PUBLIC));
  }

  /**
   * {@link OperationExtractor} does not abort if reflection cannot determine the supertypes of a
   * class, because a type argument is absent.
   */
  @Test
  public void missingTypeArgumentTest() throws ClassNotFoundException, RandoopSpecificationError {
    assertEquals(
        fieldOperations("GenericChild.<get>(C)"),
        fieldOperations(
            loadWithoutMissing(MissingFieldTypes.GenericChild.class.getName()),
            AccessibilityPredicate.IS_PUBLIC));
  }

  /**
   * Loads a member class of {@link MissingFieldTypes} such that {@link MissingFieldTypes.Missing}
   * is absent.
   *
   * @param className the binary name of a member class of {@link MissingFieldTypes}
   * @return the class, loaded by a class loader that cannot load {@link MissingFieldTypes.Missing}
   */
  private static Class<?> loadWithoutMissing(String className) throws ClassNotFoundException {
    String prefix = MissingFieldTypes.class.getName();
    String missing = MissingFieldTypes.Missing.class.getName();
    ClassLoader loader =
        new ClassLoader(OperationExtractorTest.class.getClassLoader()) {
          @Override
          protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(missing)) {
              throw new ClassNotFoundException(name);
            }
            if (!name.startsWith(prefix)) {
              return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
              return loaded;
            }
            try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
              byte[] bytes = IOUtils.toByteArray(in);
              return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
              throw new ClassNotFoundException(name, e);
            }
          }
        };
    return loader.loadClass(className);
  }

  /**
   * Returns a set of the elements of {@code operations}.
   *
   * @param operations descriptions of field operations
   * @return the set of {@code operations}
   */
  private static Set<String> fieldOperations(String... operations) {
    return new TreeSet<>(Arrays.asList(operations));
  }

  /**
   * Returns a description, such as "Constants.<get>(f)", of each getter and setter that {@link
   * OperationExtractor} returns for {@code c}.
   *
   * @param c a member class of {@link AmbiguousFieldsInput}
   * @param accessibility the predicate for test accessibility
   * @return a description of each field operation of {@code c}
   */
  private static Set<String> fieldOperations(Class<?> c, AccessibilityPredicate accessibility)
      throws RandoopSpecificationError {
    Set<String> result = new TreeSet<>();
    for (TypedOperation operation :
        OperationExtractor.operations(c, new DefaultReflectionPredicate(), accessibility)) {
      String name = operation.getName();
      if (name.contains(".<get>") || name.contains(".<set>")) {
        // Remove the name of the top-level class, which a '.' or '$' follows.
        String topLevel = c.getEnclosingClass().getSimpleName();
        result.add(name.substring(name.indexOf(topLevel) + topLevel.length() + 1));
      }
    }
    return result;
  }

  /**
   * Returns the output type of each method that {@link OperationExtractor} returns for the given
   * class.
   *
   * @param c a class
   * @return a map from the simple name of each method of {@code c} to its output type
   */
  private static Map<String, Type> methodOutputTypes(Class<?> c) throws RandoopSpecificationError {
    Map<String, Type> result = new HashMap<>();
    for (TypedOperation operation : OperationExtractor.operations(c)) {
      if (operation.isMethodCall()) {
        String name = operation.getName();
        result.put(name.substring(name.lastIndexOf('.') + 1), operation.getOutputType());
      }
    }
    return result;
  }

  /**
   * A class, generic or not, that extends a member class of an instantiation of a generic class
   * matches the member class through that superclass, whose enclosing type supplies the type
   * arguments. A class that is not generic inherits operations that are instantiated by those type
   * arguments.
   */
  @Test
  public void memberSubclassTest() throws RandoopSpecificationError {
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();

    // InnerSubclass extends MemberSubclassOuter<Integer>.Inner.
    ClassOrInterfaceType genericInner =
        ClassOrInterfaceType.forClass(MemberSubclassOuter.Inner.class);
    Substitution substitution =
        ClassOrInterfaceType.forClass(MemberSubclassOuter.InnerSubclass.class)
            .getInstantiatingSubstitution(genericInner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(genericInner.getTypeParameters().get(0)));
    assertEquals(
        integerType, methodOutputTypes(MemberSubclassOuter.InnerSubclass.class).get("getT"));

    // GenericInnerSubclass<X> extends MemberSubclassOuter<Integer>.Inner; both its generic form and
    // an instantiation of it match the goal type through its superclass.
    GenericClassType genericInnerSubclass =
        (GenericClassType)
            ClassOrInterfaceType.forClass(MemberSubclassOuter.GenericInnerSubclass.class);
    substitution = genericInnerSubclass.getInstantiatingSubstitution(genericInner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(genericInner.getTypeParameters().get(0)));
    substitution =
        genericInnerSubclass
            .instantiate(JavaTypes.STRING_TYPE)
            .getInstantiatingSubstitution(genericInner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(genericInner.getTypeParameters().get(0)));

    // StringInnerSubclass extends MemberSubclassOuter<Integer>.StringInner, which extends
    // GenericInner<String>.
    ClassOrInterfaceType genericGenericInner =
        ClassOrInterfaceType.forClass(MemberSubclassOuter.GenericInner.class);
    substitution =
        ClassOrInterfaceType.forClass(MemberSubclassOuter.StringInnerSubclass.class)
            .getInstantiatingSubstitution(genericGenericInner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(genericGenericInner.getTypeParameters().get(0)));
    assertEquals(
        JavaTypes.STRING_TYPE, substitution.get(genericGenericInner.getTypeParameters().get(1)));
    Map<String, Type> outputTypes =
        methodOutputTypes(MemberSubclassOuter.StringInnerSubclass.class);
    assertEquals(integerType, outputTypes.get("getT"));
    assertEquals(JavaTypes.STRING_TYPE, outputTypes.get("getI"));
  }

  /** A non-public class with public static members, which subclasses inherit. */
  static class NonPublicBase {
    /** A static field. */
    public static int staticField = 0;

    /**
     * Returns the argument.
     *
     * @param x an integer
     * @return {@code x}
     */
    public static int id(int x) {
      return x;
    }
  }

  /** A public class that inherits static members from a non-public class. */
  public static class PublicSubclass extends NonPublicBase {}

  /**
   * A static method is extracted only if source code can name the class through which the method is
   * called. Source code cannot name a local or anonymous class.
   */
  @Test
  public void staticMethodOfUnnameableClassTest() throws RandoopSpecificationError {
    class Local extends NonPublicBase {}
    Object anonymous = new NonPublicBase() {};

    assertTrue(methodOutputTypes(PublicSubclass.class).containsKey("id"));
    assertFalse(methodOutputTypes(Local.class).containsKey("id"));
    assertFalse(methodOutputTypes(anonymous.getClass()).containsKey("id"));
  }

  /**
   * A static field is extracted only if source code can name the class through which the field is
   * accessed. Source code cannot name a local or anonymous class.
   */
  @Test
  public void staticFieldOfUnnameableClassTest() throws RandoopSpecificationError {
    class Local extends NonPublicBase {}
    Object anonymous = new NonPublicBase() {};

    // Each non-final field has a getter and a setter.
    assertEquals(2, numFieldOperations(PublicSubclass.class, "staticField"));
    assertEquals(0, numFieldOperations(Local.class, "staticField"));
    assertEquals(0, numFieldOperations(anonymous.getClass(), "staticField"));
  }

  /**
   * A static field is not extracted if its declaring class has a name but is inaccessible, and the
   * class that inherits it is accessible but is local or anonymous.
   */
  @Test
  public void staticFieldInheritedByUnnameableClassTest() throws RandoopSpecificationError {
    // InaccessibleTypesInput.Sub inherits staticField from a package-private class in its package.
    class Local extends InaccessibleTypesInput.Sub {}
    Object anonymous = new InaccessibleTypesInput.Sub() {};

    // Local and anonymous classes are not public, but this package can access them.
    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate(
            this.getClass().getPackage().getName());
    assertTrue(accessibility.isAccessible(Local.class));
    assertTrue(accessibility.isAccessible(anonymous.getClass()));

    // Each non-final field has a getter and a setter.
    assertEquals(
        2, numFieldOperations(InaccessibleTypesInput.Sub.class, "staticField", accessibility));
    assertEquals(0, numFieldOperations(Local.class, "staticField", accessibility));
    assertEquals(0, numFieldOperations(anonymous.getClass(), "staticField", accessibility));
  }

  /**
   * A static field is not extracted if its declaring class is a generic local class, even if the
   * inheriting class extends the raw type of the declaring class.
   */
  @Test
  public void staticFieldInheritedFromRawLocalClassTest() throws RandoopSpecificationError {
    class GenericLocal<T> {
      public static final int CONSTANT = 1;
    }
    @SuppressWarnings("rawtypes")
    class RawSub extends GenericLocal {}

    // Local classes are not public, but this package can access them.
    AccessibilityPredicate accessibility =
        new AccessibilityPredicate.PackageAccessibilityPredicate(
            this.getClass().getPackage().getName());
    assertTrue(accessibility.isAccessible(GenericLocal.class));
    assertTrue(accessibility.isAccessible(RawSub.class));

    assertEquals(0, numFieldOperations(RawSub.class, "CONSTANT", accessibility));
  }

  /**
   * A generic class with public fields.
   *
   * @param <T> the type of the instance field
   */
  public static class GenericWithFields<T> {
    /** A constant. */
    public static final int CONSTANT = 1;

    /** A field whose type is a type variable. */
    public T element;
  }

  /** A class that inherits fields from a raw type. */
  @SuppressWarnings("rawtypes")
  public static class RawSubclass extends GenericWithFields {}

  /**
   * A class provides each field that it inherits from an accessible raw type. The declaring type is
   * the raw type, and the receiver type is the inheriting class. The type of an instance field is
   * erased (JLS section 4.8).
   */
  @Test
  public void fieldInheritedFromAccessibleRawTypeTest() throws RandoopSpecificationError {
    String base = GenericWithFields.class.getName();
    String sub = RawSubclass.class.getName();
    Set<String> expected = new HashSet<>();
    expected.add(base + ".<get>(CONSTANT) : () -> int");
    expected.add(base + ".<get>(element) : (" + sub + ") -> java.lang.Object");
    expected.add(base + ".<set>(element) : (" + sub + ", java.lang.Object) -> void");

    Set<String> actual = new HashSet<>();
    for (TypedOperation operation : OperationExtractor.operations(RawSubclass.class)) {
      CallableOperation op = operation.getOperation();
      if (op instanceof FieldGet || op instanceof FieldSet) {
        actual.add(operation.toString());
      }
    }
    assertEquals(expected, actual);
  }

  /**
   * Returns the number of operations extracted from the given class that get or set the given
   * field, when only public classes and members are accessible.
   *
   * @param c a class
   * @param fieldName the simple name of a field
   * @return the number of getters and setters for the field
   * @throws RandoopSpecificationError if a specification is malformed
   */
  private static int numFieldOperations(Class<?> c, String fieldName)
      throws RandoopSpecificationError {
    return numFieldOperations(c, fieldName, AccessibilityPredicate.IS_PUBLIC);
  }

  /**
   * Returns the number of operations extracted from the given class that get or set the given
   * field.
   *
   * @param c a class
   * @param fieldName the simple name of a field
   * @param accessibility the predicate for test accessibility
   * @return the number of getters and setters for the field
   * @throws RandoopSpecificationError if a specification is malformed
   */
  private static int numFieldOperations(
      Class<?> c, String fieldName, AccessibilityPredicate accessibility)
      throws RandoopSpecificationError {
    int result = 0;
    for (TypedOperation operation :
        OperationExtractor.operations(c, new DefaultReflectionPredicate(), accessibility)) {
      CallableOperation op = operation.getOperation();
      if ((op instanceof FieldGet || op instanceof FieldSet) && op.getName().contains(fieldName)) {
        result++;
      }
    }
    return result;
  }

  /** The reflection predicate accepts a method of a local class, which has no canonical name. */
  @Test
  public void localClassMethodPredicateTest() throws NoSuchMethodException {
    class Local {
      @SuppressWarnings("unused") // used via reflection
      public void m() {}
    }

    assertTrue(new DefaultReflectionPredicate().test(Local.class.getDeclaredMethod("m")));
  }
}
