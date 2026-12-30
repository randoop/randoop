package randoop.test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import java.util.ArrayList;
import java.util.concurrent.TimeoutException;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.main.ExceptionBehaviorClassifier;
import randoop.main.GenInputsAbstract;
import randoop.main.GenInputsAbstract.BehaviorType;
import randoop.main.OptionsCache;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.util.CallTimeoutException;
import randoop.util.ReflectionExecutor;

/**
 * Tests that a sequence whose last call exceeds the timeout is invalid, but that a sequence whose
 * last call throws a {@link TimeoutException} of its own is valid.
 */
public class TimedOutCallTest {

  /** Saves and restores the command-line options that a test sets. */
  private final OptionsCache optionsCache = new OptionsCache();

  /** Saves the command-line options, then sets the ones that affect these tests. */
  @Before
  public void setOptions() {
    optionsCache.saveState();
    GenInputsAbstract.checked_exception = BehaviorType.EXPECTED;
    ReflectionExecutor.usethreads = true;
    ReflectionExecutor.call_timeout_millis = 500;
  }

  /** Restores the command-line options. */
  @After
  public void restoreOptions() {
    optionsCache.restoreState();
  }

  /** The class under test. */
  public static class Methods {
    /** Does not terminate. */
    public static void loop() {
      while (true) {
        // loop.
      }
    }

    /**
     * Throws a TimeoutException, as {@code Future.get(long, TimeUnit)} does.
     *
     * @throws TimeoutException always
     */
    public static void throwTimeoutException() throws TimeoutException {
      throw new TimeoutException("thrown by the method under test");
    }
  }

  /**
   * Executes a sequence that consists of a call to a method, and checks the sequence for validity.
   *
   * @param methodName the name of a static method of {@link Methods} that has no formal parameters
   * @return the executed sequence
   * @throws Exception if there is trouble
   */
  private static ExecutableSequence execute(String methodName) throws Exception {
    TypedOperation operation = TypedOperation.forMethod(Methods.class.getMethod(methodName));
    ExecutableSequence eseq =
        new ExecutableSequence(new Sequence().extend(operation, new ArrayList<>()));
    eseq.execute(new DummyVisitor(), new ValidityCheckingGenerator(false));
    return eseq;
  }

  /** A call that exceeds the timeout makes the sequence invalid. */
  @Test
  public void timedOutCallIsInvalid() throws Exception {
    // In JDK 20 and later, Randoop cannot stop the call, because Thread.stop() throws an exception.
    assumeTrue(Double.parseDouble(System.getProperty("java.specification.version")) < 20);

    ExecutableSequence eseq = execute("loop");
    assertTrue(eseq.throwsException(TimeoutException.class));
    assertTrue(eseq.hasInvalidBehavior());
  }

  /** The exception that represents a timeout is invalid, regardless of command-line options. */
  @Test
  public void callTimeoutExceptionIsInvalid() {
    ExecutableSequence eseq = new ExecutableSequence(new Sequence());
    for (BehaviorType behavior : BehaviorType.values()) {
      GenInputsAbstract.checked_exception = behavior;
      assertEquals(
          BehaviorType.INVALID,
          ExceptionBehaviorClassifier.classify(new CallTimeoutException(), eseq));
      assertEquals(behavior, ExceptionBehaviorClassifier.classify(new TimeoutException(), eseq));
    }
  }

  /** A call that itself throws a TimeoutException is an ordinary call that throws an exception. */
  @Test
  public void thrownTimeoutExceptionIsValid() throws Exception {
    ExecutableSequence eseq = execute("throwTimeoutException");
    assertTrue(eseq.throwsException(TimeoutException.class));
    assertFalse(eseq.hasInvalidBehavior());
  }
}
