package compileerr;

import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * Each method that throws an exception throws a checked one. The {@code throws} clause that the
 * compiler uses for a call depends on inheritance or on a type variable.
 *
 * <p>Such a method creates the exception on a separate line, so that JaCoCo reports that a test
 * covers the method.
 */
public class InheritedThrows {

  /** A checked exception. */
  public static class CheckedException extends Exception {}

  /** A subclass of the checked exception. */
  public static class CheckedSubexception extends CheckedException {}

  /** A checked exception that a test cannot name. */
  private static class InaccessibleException extends Exception {}

  /** A test in another package cannot name this class, but it can call the method in a subclass. */
  static class InaccessibleBase {
    public void visibilityBridge() throws CheckedException {
      throw new CheckedException();
    }
  }

  /** The compiler creates a bridge method that overrides {@code visibilityBridge}. */
  public static class AccessibleSubclass extends InaccessibleBase {}

  public interface Acceptor<T> {
    void accept(T arg) throws CheckedException;
  }

  /** The overriding method declares the exception too. */
  public static class DeclaringAcceptor implements Acceptor<String> {
    @Override
    public void accept(String arg) throws CheckedException {
      throw new CheckedException();
    }
  }

  /** An unrelated overload does not declare the exception. */
  public static class OverloadedAcceptor implements Acceptor<String> {
    @Override
    public void accept(String arg) throws CheckedException {
      throw new CheckedException();
    }

    public void accept(Integer arg) {}
  }

  public interface ThrowsFileNotFound {
    void disjoint() throws FileNotFoundException;
  }

  public interface ThrowsEOF {
    void disjoint() throws EOFException;
  }

  /**
   * According to the compiler, {@code disjoint} throws no exception, even though each declaration
   * permits a subclass of {@code IOException}.
   */
  public abstract static class InheritsDisjoint implements ThrowsFileNotFound, ThrowsEOF {}

  /** Throws an exception that the inherited declarations do not permit. */
  private static class InheritsDisjointImpl extends InheritsDisjoint {
    @Override
    public void disjoint() {
      Throwable t = new IOException();
      InheritedThrows.<RuntimeException>sneakyThrow(t);
    }
  }

  public static InheritsDisjoint createInheritsDisjoint() {
    return new InheritsDisjointImpl();
  }

  public static class GenericBase<T> {
    public void implementedByBase(T arg) {
      Throwable t = new CheckedException();
      InheritedThrows.<RuntimeException>sneakyThrow(t);
    }
  }

  public interface ThrowsCheckedForString {
    void implementedByBase(String arg) throws CheckedException;
  }

  /** Inherits an implementation, which does not declare the exception, from a generic class. */
  public static class InheritsImplementation extends GenericBase<String>
      implements ThrowsCheckedForString {}

  public static class ThrowsTypeParameter<E extends Exception> {
    /** Declares the exception if {@code E} is {@code CheckedException}. */
    public void throwsTypeParameter() throws E {
      Throwable t = new CheckedException();
      InheritedThrows.<E>sneakyThrow(t);
    }
  }

  public static ThrowsTypeParameter<CheckedException> createThrowsTypeParameter() {
    return new ThrowsTypeParameter<>();
  }

  public interface ThrowsChecked {
    void inheritedTwice() throws CheckedException;
  }

  public interface ThrowsIO {
    void inheritedTwice() throws IOException;
  }

  /** According to the compiler, {@code inheritedTwice} throws no exception. */
  public abstract static class InheritsTwice implements ThrowsChecked, ThrowsIO {}

  /** Throws an exception that the inherited declarations do not permit. */
  private static class InheritsTwiceImpl extends InheritsTwice {
    @Override
    public void inheritedTwice() {
      Throwable t = new CheckedException();
      InheritedThrows.<RuntimeException>sneakyThrow(t);
    }
  }

  static class PackagePrivateDeclares {
    void packagePrivate() throws CheckedException {
      throw new CheckedException();
    }
  }

  /** Overrides a package-private method that declares an exception by one that does not. */
  static class PackagePrivateOverrides extends PackagePrivateDeclares {
    @Override
    void packagePrivate() {
      Throwable t = new CheckedException();
      InheritedThrows.<RuntimeException>sneakyThrow(t);
    }
  }

  public static InheritsTwice createInheritsTwice() {
    return new InheritsTwiceImpl();
  }

  /** The compiler infers that {@code E} is {@code CheckedException}. */
  public static <E extends CheckedException> void boundedTypeVariable() throws E {
    Throwable t = new CheckedException();
    InheritedThrows.<E>sneakyThrow(t);
  }

  /** Throws a proper subclass of the exception that the compiler infers. */
  public static <E extends CheckedException> void boundedTypeVariableSubclass() throws E {
    Throwable t = new CheckedSubexception();
    InheritedThrows.<E>sneakyThrow(t);
  }

  public static void declaredInaccessible() throws InaccessibleException {
    throw new InaccessibleException();
  }

  /** Throws {@code t}, which the compiler believes to be of type {@code T}. */
  @SuppressWarnings("unchecked")
  private static <T extends Throwable> void sneakyThrow(Throwable t) throws T {
    throw (T) t;
  }
}
