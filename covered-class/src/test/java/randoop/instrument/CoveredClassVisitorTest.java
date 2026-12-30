package randoop.instrument;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import instrument.testcase.Singleton;
import java.util.Collections;
import org.junit.Test;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;

/** Tests which classes {@link CoveredClassVisitor} registers as covered by a sequence. */
public class CoveredClassVisitorTest {

  /**
   * Tests that a sequence does not cover a class merely because the class's static initializer,
   * which ran before the sequence did, called the class's constructor.
   */
  @Test
  public void staticInitializerDoesNotCoverClass() throws ClassNotFoundException {
    // Like Randoop, initialize the class before creating the visitor.
    Class<?> singletonClass = Class.forName("instrument.testcase.Singleton");
    CoveredClassVisitor visitor = new CoveredClassVisitor(Collections.singleton(singletonClass));

    ExecutableSequence unrelated = new ExecutableSequence(new Sequence());
    visitor.visitAfterSequence(unrelated);
    assertFalse(unrelated.coversClass(singletonClass));

    ExecutableSequence covering = new ExecutableSequence(new Sequence());
    Singleton.getInstance();
    visitor.visitAfterSequence(covering);
    assertTrue(covering.coversClass(singletonClass));
  }
}
