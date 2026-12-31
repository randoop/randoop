package randoop.instrument;

import static org.junit.Assert.assertEquals;

import instrument.testcase.PrivateConstructor;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import org.junit.Test;

/** Tests that the covered-class agent instruments a private constructor. */
public class PrivateConstructorTest {

  @Test
  public void privateConstructorCoversClass() throws Exception {
    Method checkAndReset = PrivateConstructor.class.getMethod("randoop_checkAndReset");
    assertEquals(false, checkAndReset.invoke(null));

    Constructor<PrivateConstructor> constructor = PrivateConstructor.class.getDeclaredConstructor();
    constructor.setAccessible(true);
    constructor.newInstance();
    assertEquals(true, checkAndReset.invoke(null));
  }
}
