package compileerr;

import java.io.IOException;

/**
 * Each method that throws an exception throws a checked one. For most of the methods, a {@code
 * catch} clause that names the class of that exception does not compile, because the method does not
 * declare the exception.
 *
 * <p>Such a method creates the exception on a separate line, so that JaCoCo reports that a test
 * covers the method.
 */
public class UndeclaredException {

  /** A checked exception. */
  public static class CheckedException extends Exception {}

  /** A checked exception that is not a subclass of {@code Exception}. */
  public static class CheckedThrowable extends Throwable {}

  /** A checked exception that a test in another package cannot name. */
  static class InaccessibleException extends IOException {}

  /** An inaccessible exception whose only accessible superclasses are general ones. */
  private static class PrivateException extends Exception {}

  /** An inaccessible exception that is not a subclass of {@code Exception}. */
  private static class PrivateThrowable extends Throwable {}

  /** Declares a checked exception. */
  public interface Action {
    void run() throws CheckedException;
  }

  /** Declares a checked exception. */
  public interface Acceptor<T> {
    void accept(T arg) throws CheckedException;
  }

  /** Overrides a method that declares a checked exception by one that does not. */
  public static class UndeclaringAction implements Action {
    @Override
    public void run() {
      Throwable t = new CheckedException();
      UndeclaredException.<RuntimeException>sneakyThrow(t);
    }
  }

  /** Overrides a method that declares a checked exception by one that does not. */
  public static class UndeclaringAcceptor implements Acceptor<String> {
    @Override
    public void accept(String arg) {
      Throwable t = new CheckedException();
      UndeclaredException.<RuntimeException>sneakyThrow(t);
    }
  }

  public UndeclaredException() {}

  public UndeclaredException(int i) {
    Throwable t = new CheckedException();
    UndeclaredException.<RuntimeException>sneakyThrow(t);
  }

  /** Throws {@code t}, which the compiler believes to be of type {@code T}. */
  @SuppressWarnings("unchecked")
  private static <T extends Throwable> void sneakyThrow(Throwable t) throws T {
    throw (T) t;
  }

  public void undeclared() {
    Throwable t = new CheckedException();
    UndeclaredException.<RuntimeException>sneakyThrow(t);
  }

  public void undeclaredThrowable() {
    Throwable t = new CheckedThrowable();
    UndeclaredException.<RuntimeException>sneakyThrow(t);
  }

  public void undeclaredInaccessible() {
    Throwable t = new InaccessibleException();
    UndeclaredException.<RuntimeException>sneakyThrow(t);
  }

  public void undeclaredPrivate() {
    Throwable t = new PrivateException();
    UndeclaredException.<RuntimeException>sneakyThrow(t);
  }

  public void undeclaredPrivateThrowable() {
    Throwable t = new PrivateThrowable();
    UndeclaredException.<RuntimeException>sneakyThrow(t);
  }

  public void declaredByGeneralSuperclass() throws Exception {
    throw new PrivateException();
  }

  public void declaredPrivateThrowable() throws PrivateThrowable {
    throw new PrivateThrowable();
  }

  public void undeclaredGeneral() {
    Throwable t = new Throwable();
    UndeclaredException.<RuntimeException>sneakyThrow(t);
  }

  public void unrelated() throws IOException {
    Throwable t = new CheckedException();
    UndeclaredException.<RuntimeException>sneakyThrow(t);
  }

  /** The compiler infers that {@code E} is {@code RuntimeException}. */
  public <E extends Exception> void typeVariable() throws E {
    Throwable t = new CheckedException();
    UndeclaredException.<E>sneakyThrow(t);
  }

  public void declared() throws CheckedException {
    throw new CheckedException();
  }

  public void declaredSuperclass() throws Exception {
    throw new CheckedException();
  }

  public void declaredInaccessible() throws InaccessibleException {
    throw new InaccessibleException();
  }

  public void declaredException() throws Exception {
    throw new Exception();
  }

  public void declaredByThrowable() throws Throwable {
    throw new Exception();
  }

  public void unchecked() {
    throw new IllegalStateException();
  }
}
