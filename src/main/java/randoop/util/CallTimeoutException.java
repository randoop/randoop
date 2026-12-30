package randoop.util;

import java.util.concurrent.TimeoutException;

/**
 * Indicates that Randoop stopped a call because the call ran for longer than {@link
 * ReflectionExecutor#call_timeout_millis}. The class differs from {@link TimeoutException} so that
 * Randoop can distinguish such a call from a call that itself throws a {@code TimeoutException}, as
 * {@code Future.get(long, TimeUnit)} does.
 */
public class CallTimeoutException extends TimeoutException {

  /** Unique identifier for serialization. If you add or remove fields, change this number. */
  private static final long serialVersionUID = 20261223;

  /** Creates a CallTimeoutException. */
  public CallTimeoutException() {
    super();
  }
}
