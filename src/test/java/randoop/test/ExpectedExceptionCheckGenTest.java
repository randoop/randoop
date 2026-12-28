package randoop.test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import compileerr.InheritedThrows;
import compileerr.UndeclaredException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.condition.RandoopSpecificationError;
import randoop.main.GenInputsAbstract;
import randoop.operation.NonreceiverTerm;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.OmitMethodsPredicate;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;
import randoop.types.JavaTypes;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.util.MultiMap;

/** Tests the {@code catch} clauses that {@link ExpectedExceptionCheckGen} chooses. */
public class ExpectedExceptionCheckGenTest {

  /** The binary name of the checked exception that most of the methods throw. */
  private static final String CHECKED = "compileerr.UndeclaredException$CheckedException";

  /** Indicates that the generated code does not check the class of the exception. */
  private static final String NO_ASSERTION = "";

  /**
   * Returns a sequence that creates an instance of a class.
   *
   * @param c a class with a no-argument constructor
   * @return a sequence that creates an instance of {@code c}
   */
  private static Sequence create(Class<?> c) throws NoSuchMethodException {
    return new Sequence()
        .extend(TypedOperation.forConstructor(c.getConstructor()), new ArrayList<>());
  }

  /**
   * Checks the {@code catch} clause for the exception that the last statement of a sequence throws.
   *
   * @param sequence a sequence whose last statement throws an exception
   * @param packageName the package of the generated test, or null for the unnamed package
   * @param catchClass the expected class in the {@code catch} clause
   * @param assertedName the class name that the {@code catch} block should compare to that of the
   *     exception, or {@link #NO_ASSERTION}
   */
  private static void checkCatch(
      Sequence sequence, @Nullable String packageName, String catchClass, String assertedName)
      throws RandoopSpecificationError {
    ExecutableSequence eseq = new ExecutableSequence(sequence);
    @Nullable String originalPackageName = GenInputsAbstract.junit_package_name;
    try {
      GenInputsAbstract.junit_package_name = packageName;
      AccessibilityPredicate accessibility = AccessibilityPredicate.forGeneratedTests();
      eseq.execute(
          new DummyVisitor(),
          new RegressionCaptureGenerator(
              new ExpectedExceptionCheckGen(accessibility),
              new MultiMap<>(),
              accessibility,
              OmitMethodsPredicate.NO_OMISSION,
              true));
    } finally {
      GenInputsAbstract.junit_package_name = originalPackageName;
    }
    String code = eseq.toCodeString();
    assertTrue(code, code.contains("} catch (" + catchClass + " e) {"));
    assertEquals(code, !assertedName.isEmpty(), code.contains("e.getClass().getName()"));
    if (!assertedName.isEmpty()) {
      // The `catch` block rethrows every exception of a different class.
      String test = "if (!e.getClass().getName().equals(\"" + assertedName + "\"))";
      assertTrue(code, code.replaceAll("\\s+", " ").contains(test + " { throw e; }"));
    }
  }

  /**
   * Checks the {@code catch} clause for a call to a method of {@link UndeclaredException} that has
   * no formal parameters.
   *
   * @param methodName the name of a method that throws an exception
   * @param catchClass the expected class in the {@code catch} clause
   * @param assertedName the class name that the {@code catch} block should compare to that of the
   *     exception, or {@link #NO_ASSERTION}
   */
  private static void checkCatch(String methodName, String catchClass, String assertedName)
      throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(callUndeclaredException(methodName), null, catchClass, assertedName);
  }

  /**
   * Returns a sequence that calls a method of {@link UndeclaredException}.
   *
   * @param methodName the name of a method that has no formal parameters
   * @return a sequence that calls the method
   */
  private static Sequence callUndeclaredException(String methodName)
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence = create(UndeclaredException.class);
    List<Variable> receiver = Collections.singletonList(sequence.getVariable(0));
    TypedClassOperation method =
        TypedOperation.forMethod(UndeclaredException.class.getMethod(methodName));
    return sequence.extend(method, receiver);
  }

  @Test
  public void testUndeclared() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch("undeclared", "java.lang.Exception", CHECKED);
    checkCatch("unrelated", "java.lang.Exception", CHECKED);
    checkCatch("typeVariable", "java.lang.Exception", CHECKED);
    checkCatch(
        "undeclaredThrowable",
        "java.lang.Throwable",
        "compileerr.UndeclaredException$CheckedThrowable");
    checkCatch(
        "undeclaredInaccessible",
        "java.lang.Exception",
        "compileerr.UndeclaredException$InaccessibleException");
  }

  /** Tests an undeclared exception for which the nearest accessible superclass is general. */
  @Test
  public void testUndeclaredGeneral() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(
        "undeclaredPrivate",
        "java.lang.Exception",
        "compileerr.UndeclaredException$PrivateException");
    checkCatch(
        "undeclaredPrivateThrowable",
        "java.lang.Throwable",
        "compileerr.UndeclaredException$PrivateThrowable");
    checkCatch("undeclaredGeneral", "java.lang.Throwable", "java.lang.Throwable");
  }

  @Test
  public void testDeclared() throws NoSuchMethodException, RandoopSpecificationError {
    String checkedSourceName = CHECKED.replace('$', '.');
    checkCatch("declared", checkedSourceName, NO_ASSERTION);
    checkCatch("declaredSuperclass", checkedSourceName, NO_ASSERTION);
    checkCatch("declaredInaccessible", IOException.class.getName(), NO_ASSERTION);
    checkCatch("declaredException", "java.lang.Exception", NO_ASSERTION);
    checkCatch("declaredByThrowable", "java.lang.Exception", NO_ASSERTION);
    checkCatch("unchecked", "java.lang.IllegalStateException", NO_ASSERTION);
  }

  /** An error that a generated test cannot name. */
  private static class PrivateError extends Error {
    static final long serialVersionUID = 20261223;
  }

  /** Throws an error that a generated test cannot name. */
  public static void throwsPrivateError() {
    throw new PrivateError();
  }

  /**
   * Tests a {@code catch} clause that also catches the {@code AssertionError} that indicates that
   * the statement did not throw an exception. The {@code catch} block must rethrow that {@code
   * AssertionError}.
   */
  @Test
  public void testCatchesAssertionError() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(
        "declaredPrivateThrowable",
        "java.lang.Throwable",
        "compileerr.UndeclaredException$PrivateThrowable");
    checkCatch(
        new Sequence()
            .extend(
                TypedOperation.forMethod(getClass().getMethod("throwsPrivateError")),
                new ArrayList<>()),
        null,
        "java.lang.Error",
        PrivateError.class.getName());
  }

  /** Tests a generated test whose package contains a class named {@code Throwable}. */
  @Test
  public void testShadowedThrowable() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(
        callUndeclaredException("declaredInaccessible"),
        "compileerr.shadow",
        IOException.class.getName(),
        NO_ASSERTION);
  }

  /** Has methods that throw a checked exception and have formal parameters. */
  public static class ThrowsIO {
    /** Has a formal parameter of a primitive type and one of a reference type. */
    public static void primitiveAndString(int i, String s) throws IOException {
      throw new IOException();
    }

    /** Has a formal parameter whose type is a supertype of a boxed type. */
    public static void comparable(Comparable<Integer> c) throws IOException {
      throw new IOException();
    }

    /** Has a formal parameter whose type is {@code Class}. */
    public static void wildcardClass(Class<?> c) throws IOException {
      throw new IOException();
    }
  }

  /**
   * Tests that the code that Randoop compiles does not depend on the values of the inputs or on the
   * position of the statement, so that Randoop compiles it only once.
   */
  @Test
  public void testCatchClauseSource() throws NoSuchMethodException, RandoopSpecificationError {
    TypedOperation method =
        TypedOperation.forMethod(
            ThrowsIO.class.getMethod("primitiveAndString", int.class, String.class));
    Sequence sequence1 =
        Sequence.createSequenceForPrimitive(1)
            .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.STRING_TYPE, "a"));
    sequence1 = sequence1.extend(method, sequence1.getVariable(0), sequence1.getVariable(1));
    Sequence sequence2 =
        create(UndeclaredException.class)
            .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.STRING_TYPE, "b"))
            .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.INT_TYPE, 2));
    sequence2 = sequence2.extend(method, sequence2.getVariable(2), sequence2.getVariable(1));
    assertEquals(
        ExpectedExceptionCheckGen.catchClauseSource(IOException.class, sequence1, 2),
        ExpectedExceptionCheckGen.catchClauseSource(IOException.class, sequence2, 3));
    checkCatch(sequence1, null, "java.io.IOException", NO_ASSERTION);
  }

  /** Tests a statement that has an input of a boxed type. */
  @Test
  public void testBoxedInput() throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence =
        new Sequence()
            .extend(TypedOperation.createPrimitiveInitialization(Type.forClass(Integer.class), 1));
    checkCatch(
        sequence.extend(
            TypedOperation.forMethod(ThrowsIO.class.getMethod("comparable", Comparable.class)),
            sequence.getVariable(0)),
        null,
        "java.io.IOException",
        NO_ASSERTION);
  }

  /** Tests a statement that has a class literal as an input. */
  @Test
  public void testClassLiteralInput() throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence =
        new Sequence()
            .extend(
                TypedOperation.createNonreceiverInitialization(
                    new NonreceiverTerm(JavaTypes.CLASS_TYPE, String.class)));
    checkCatch(
        sequence.extend(
            TypedOperation.forMethod(ThrowsIO.class.getMethod("wildcardClass", Class.class)),
            sequence.getVariable(0)),
        null,
        "java.io.IOException",
        NO_ASSERTION);
  }

  /** Tests that choosing a {@code catch} clause does not delete an existing class file. */
  @Test
  public void testPreservesClassFile()
      throws IOException, NoSuchMethodException, RandoopSpecificationError {
    String packageName = "preservesclassfile";
    Path dir = Paths.get(packageName);
    Path classFile = dir.resolve("RandoopCatchClause.class");
    Files.createDirectories(dir);
    Files.write(classFile, new byte[0]);
    try {
      checkCatch(
          callUndeclaredException("declared"),
          packageName,
          CHECKED.replace('$', '.'),
          NO_ASSERTION);
      checkCatch(
          callUndeclaredException("undeclared"), packageName, "java.lang.Exception", CHECKED);
      assertTrue(Files.exists(classFile));
    } finally {
      Files.deleteIfExists(classFile);
      Files.deleteIfExists(dir);
    }
  }

  /**
   * Tests a method that declares {@code Exception} and throws an inaccessible direct subclass of
   * it.
   */
  @Test
  public void testDeclaredByGeneralSuperclass()
      throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch("declaredByGeneralSuperclass", "java.lang.Exception", NO_ASSERTION);
  }

  @Test
  public void testUndeclaredByConstructor()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence = Sequence.createSequenceForPrimitive(1);
    checkCatch(
        sequence.extend(
            TypedOperation.forConstructor(UndeclaredException.class.getConstructor(int.class)),
            Collections.singletonList(sequence.getVariable(0))),
        null,
        "java.lang.Exception",
        CHECKED);
  }

  /**
   * Tests a call to a method that declares the exception, where the class of the receiver variable
   * overrides the method without declaring the exception.
   */
  @Test
  public void testUndeclaredByOverride() throws NoSuchMethodException, RandoopSpecificationError {
    Sequence action = create(UndeclaredException.UndeclaringAction.class);
    checkCatch(
        action.extend(
            TypedOperation.forMethod(UndeclaredException.Action.class.getMethod("run")),
            Collections.singletonList(action.getVariable(0))),
        null,
        "java.lang.Exception",
        CHECKED);

    // The overriding method has a different erasure, so the compiler creates a bridge method.
    TypedClassOperation accept =
        TypedOperation.forMethod(
            UndeclaredException.Acceptor.class.getMethod("accept", Object.class));
    Substitution substitution =
        new Substitution(accept.getDeclaringType().getTypeParameters(), JavaTypes.STRING_TYPE);
    Sequence acceptor = create(UndeclaredException.UndeclaringAcceptor.class);
    acceptor =
        acceptor.extend(TypedOperation.createPrimitiveInitialization(JavaTypes.STRING_TYPE, "s"));
    checkCatch(
        acceptor.extend(
            accept.substitute(substitution), acceptor.getVariable(0), acceptor.getVariable(1)),
        null,
        "java.lang.Exception",
        CHECKED);
  }

  /** A method whose exception's class has no canonical name. */
  public static void throwsLocal() throws IOException {
    class LocalException extends IOException {
      static final long serialVersionUID = 20261222;
    }
    throw new LocalException();
  }

  /** Tests an exception class that no test can name, even one in the same package. */
  @Test
  public void testLocalClass() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(
        new Sequence()
            .extend(
                TypedOperation.forMethod(getClass().getMethod("throwsLocal")), new ArrayList<>()),
        "randoop.test",
        "java.io.IOException",
        NO_ASSERTION);
  }

  /** The binary name of the exception that most methods of {@link InheritedThrows} throw. */
  private static final String INHERITED_CHECKED = "compileerr.InheritedThrows$CheckedException";

  /**
   * Checks the {@code catch} clause for a call to a method that throws the exception {@link
   * #INHERITED_CHECKED}.
   *
   * @param receiver a sequence whose last statement creates the receiver
   * @param method the operation to call on the receiver
   * @param isDeclared true if the {@code catch} clause should name the exception; false if it
   *     should name {@code java.lang.Exception} and test the exception's class
   */
  private static void checkInherited(
      Sequence receiver, TypedClassOperation method, boolean isDeclared)
      throws RandoopSpecificationError {
    checkCatch(
        receiver.extend(method, Collections.singletonList(receiver.getLastVariable())),
        "compileerr",
        isDeclared ? INHERITED_CHECKED.replace('$', '.') : "java.lang.Exception",
        isDeclared ? NO_ASSERTION : INHERITED_CHECKED);
  }

  /** Tests a method that a public class inherits from an inaccessible class. */
  @Test
  public void testVisibilityBridge() throws NoSuchMethodException, RandoopSpecificationError {
    Class<?> c = InheritedThrows.AccessibleSubclass.class;
    checkInherited(create(c), TypedOperation.forMethod(c.getMethod("visibilityBridge")), true);
  }

  /** Tests an overriding method that has a different erasure and declares the exception. */
  @Test
  public void testDeclaredByOverride() throws NoSuchMethodException, RandoopSpecificationError {
    checkAccept(InheritedThrows.DeclaringAcceptor.class);
  }

  /** Tests a class that has an unrelated overload that does not declare the exception. */
  @Test
  public void testUnrelatedOverload() throws NoSuchMethodException, RandoopSpecificationError {
    checkAccept(InheritedThrows.OverloadedAcceptor.class);
  }

  /**
   * Checks that the {@code catch} clause for a call to {@code Acceptor<String>.accept} names the
   * exception.
   *
   * @param acceptorClass a class that implements {@code Acceptor<String>}
   */
  private static void checkAccept(Class<?> acceptorClass)
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation accept =
        TypedOperation.forMethod(InheritedThrows.Acceptor.class.getMethod("accept", Object.class));
    Substitution substitution =
        new Substitution(accept.getDeclaringType().getTypeParameters(), JavaTypes.STRING_TYPE);
    Sequence acceptor =
        create(acceptorClass)
            .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.STRING_TYPE, "s"));
    checkCatch(
        acceptor.extend(
            accept.substitute(substitution), acceptor.getVariable(0), acceptor.getVariable(1)),
        null,
        INHERITED_CHECKED.replace('$', '.'),
        NO_ASSERTION);
  }

  /** Tests a method whose {@code throws} clause names a type parameter of its class. */
  @Test
  public void testTypeParameter() throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation method =
        TypedOperation.forMethod(
            InheritedThrows.ThrowsTypeParameter.class.getMethod("throwsTypeParameter"));
    Substitution substitution =
        new Substitution(
            method.getDeclaringType().getTypeParameters(),
            ReferenceType.forClass(InheritedThrows.CheckedException.class));
    checkInherited(callFactory("createThrowsTypeParameter"), method.substitute(substitution), true);
  }

  /**
   * Tests a method that a class inherits from two interfaces, which declare different subclasses of
   * the exception.
   */
  @Test
  public void testDisjointSubclasses() throws NoSuchMethodException, RandoopSpecificationError {
    Sequence receiver = callFactory("createInheritsDisjoint");
    checkCatch(
        receiver.extend(
            TypedOperation.forMethod(InheritedThrows.ThrowsEOF.class.getMethod("disjoint")),
            Collections.singletonList(receiver.getLastVariable())),
        null,
        "java.lang.Exception",
        "java.io.IOException");
  }

  /**
   * Tests a method of an interface, where the receiver's class inherits an implementation that does
   * not declare the exception from a class that is not a subtype of the interface.
   */
  @Test
  public void testInheritedImplementation()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence =
        create(InheritedThrows.InheritsImplementation.class)
            .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.STRING_TYPE, "s"));
    checkCatch(
        sequence.extend(
            TypedOperation.forMethod(
                InheritedThrows.ThrowsCheckedForString.class.getMethod(
                    "implementedByBase", String.class)),
            sequence.getVariable(0),
            sequence.getVariable(1)),
        null,
        "java.lang.Exception",
        INHERITED_CHECKED);
  }

  /**
   * Returns a sequence that calls a static method of {@link InheritedThrows}.
   *
   * @param methodName the name of a method that has no formal parameters
   * @return a sequence that calls the method
   */
  private static Sequence callFactory(String methodName)
      throws NoSuchMethodException, RandoopSpecificationError {
    return new Sequence()
        .extend(
            TypedOperation.forMethod(InheritedThrows.class.getMethod(methodName)),
            new ArrayList<>());
  }

  /**
   * Tests a method that a class inherits from two interfaces, only one of which declares the
   * exception.
   */
  @Test
  public void testInheritedTwice() throws NoSuchMethodException, RandoopSpecificationError {
    checkInherited(
        callFactory("createInheritsTwice"),
        TypedOperation.forMethod(InheritedThrows.ThrowsChecked.class.getMethod("inheritedTwice")),
        false);
  }

  /** Tests a package-private method that a subclass overrides without declaring the exception. */
  @Test
  public void testPackagePrivateOverride()
      throws ReflectiveOperationException, RandoopSpecificationError {
    Class<?> declares = Class.forName("compileerr.InheritedThrows$PackagePrivateDeclares");
    Class<?> overrides = Class.forName("compileerr.InheritedThrows$PackagePrivateOverrides");
    TypedClassOperation method =
        TypedOperation.forMethod(declares.getDeclaredMethod("packagePrivate"));
    checkInherited(createPackagePrivate(declares), method, true);
    checkInherited(createPackagePrivate(overrides), method, false);
  }

  /**
   * Returns a sequence that creates an instance of a package-private class.
   *
   * @param c a class with a package-private no-argument constructor
   * @return a sequence that creates an instance of {@code c}
   */
  private static Sequence createPackagePrivate(Class<?> c) throws NoSuchMethodException {
    return new Sequence()
        .extend(TypedOperation.forConstructor(c.getDeclaredConstructor()), new ArrayList<>());
  }

  /** Tests a type variable whose bound is the exception. */
  @Test
  public void testBoundedTypeVariable() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(
        callFactory("boundedTypeVariable"),
        null,
        INHERITED_CHECKED.replace('$', '.'),
        NO_ASSERTION);
    checkCatch(
        callFactory("boundedTypeVariableSubclass"),
        null,
        "compileerr.InheritedThrows.CheckedSubexception",
        NO_ASSERTION);
  }

  /** Tests a declared, inaccessible exception whose superclass is {@code Exception}. */
  @Test
  public void testDeclaredInaccessible() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(callFactory("declaredInaccessible"), null, "java.lang.Exception", NO_ASSERTION);
  }
}
