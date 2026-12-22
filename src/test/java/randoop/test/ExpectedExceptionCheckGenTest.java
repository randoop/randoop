package randoop.test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import compileerr.InheritedThrows;
import compileerr.UndeclaredException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.OmitMethodsPredicate;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;
import randoop.types.JavaTypes;
import randoop.types.Substitution;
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
   * @param accessibility determines which exception classes a test can name
   * @param catchClass the expected class in the {@code catch} clause
   * @param assertedName the class name that the {@code catch} block should compare to that of the
   *     exception, or {@link #NO_ASSERTION}
   */
  private static void checkCatch(
      Sequence sequence,
      AccessibilityPredicate accessibility,
      String catchClass,
      String assertedName)
      throws RandoopSpecificationError {
    ExecutableSequence eseq = new ExecutableSequence(sequence);
    eseq.execute(
        new DummyVisitor(),
        new RegressionCaptureGenerator(
            new ExpectedExceptionCheckGen(accessibility),
            new MultiMap<>(),
            accessibility,
            OmitMethodsPredicate.NO_OMISSION,
            true));
    String code = eseq.toCodeString();
    assertTrue(code, code.contains("} catch (" + catchClass + " e) {"));
    assertEquals(code, !assertedName.isEmpty(), code.contains("e.getClass().getName()"));
    assertTrue(code, code.contains(assertedName));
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
    Sequence sequence = create(UndeclaredException.class);
    List<Variable> receiver = Collections.singletonList(sequence.getVariable(0));
    TypedClassOperation method =
        TypedOperation.forMethod(UndeclaredException.class.getMethod(methodName));
    checkCatch(
        sequence.extend(method, receiver),
        AccessibilityPredicate.IS_PUBLIC,
        catchClass,
        assertedName);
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

  @Test
  public void testDeclared() throws NoSuchMethodException, RandoopSpecificationError {
    String checkedSourceName = CHECKED.replace('$', '.');
    checkCatch("declared", checkedSourceName, NO_ASSERTION);
    checkCatch("declaredSuperclass", checkedSourceName, NO_ASSERTION);
    checkCatch("declaredInaccessible", IOException.class.getName(), NO_ASSERTION);
    checkCatch("declaredException", "java.lang.Exception", NO_ASSERTION);
    checkCatch("unchecked", "java.lang.IllegalStateException", NO_ASSERTION);
  }

  @Test
  public void testUndeclaredByConstructor()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence = Sequence.createSequenceForPrimitive(1);
    checkCatch(
        sequence.extend(
            TypedOperation.forConstructor(UndeclaredException.class.getConstructor(int.class)),
            Collections.singletonList(sequence.getVariable(0))),
        AccessibilityPredicate.IS_PUBLIC,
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
        AccessibilityPredicate.IS_PUBLIC,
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
        AccessibilityPredicate.IS_PUBLIC,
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
        new AccessibilityPredicate.PackageAccessibilityPredicate("randoop.test"),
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
        new AccessibilityPredicate.PackageAccessibilityPredicate("compileerr"),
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
    TypedClassOperation accept =
        TypedOperation.forMethod(InheritedThrows.Acceptor.class.getMethod("accept", Object.class));
    Substitution substitution =
        new Substitution(accept.getDeclaringType().getTypeParameters(), JavaTypes.STRING_TYPE);
    Sequence acceptor =
        create(InheritedThrows.DeclaringAcceptor.class)
            .extend(TypedOperation.createPrimitiveInitialization(JavaTypes.STRING_TYPE, "s"));
    checkCatch(
        acceptor.extend(
            accept.substitute(substitution), acceptor.getVariable(0), acceptor.getVariable(1)),
        AccessibilityPredicate.IS_PUBLIC,
        INHERITED_CHECKED.replace('$', '.'),
        NO_ASSERTION);
  }

  /**
   * Tests a method that a class inherits from two interfaces, only one of which declares the
   * exception.
   */
  @Test
  public void testInheritedTwice() throws NoSuchMethodException, RandoopSpecificationError {
    Sequence receiver =
        new Sequence()
            .extend(
                TypedOperation.forMethod(InheritedThrows.class.getMethod("createInheritsTwice")),
                new ArrayList<>());
    checkInherited(
        receiver,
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
        new Sequence()
            .extend(
                TypedOperation.forMethod(InheritedThrows.class.getMethod("boundedTypeVariable")),
                new ArrayList<>()),
        AccessibilityPredicate.IS_PUBLIC,
        INHERITED_CHECKED.replace('$', '.'),
        NO_ASSERTION);
  }

  /** Tests a declared, inaccessible exception whose superclass is {@code Exception}. */
  @Test
  public void testDeclaredInaccessible() throws NoSuchMethodException, RandoopSpecificationError {
    checkCatch(
        new Sequence()
            .extend(
                TypedOperation.forMethod(InheritedThrows.class.getMethod("declaredInaccessible")),
                new ArrayList<>()),
        AccessibilityPredicate.IS_PUBLIC,
        "java.lang.Exception",
        NO_ASSERTION);
  }
}
