package compileerr;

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

  public static void declaredInaccessible() throws InaccessibleException {
    throw new InaccessibleException();
  }

  /** Throws {@code t}, which the compiler believes to be of type {@code T}. */
  @SuppressWarnings("unchecked")
  private static <T extends Throwable> void sneakyThrow(Throwable t) throws T {
    throw (T) t;
  }
}
