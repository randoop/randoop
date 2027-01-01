import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class TestInputInnerClassOfParameterizedType {

  @Test
  public void testInner() throws Throwable {
    test.minimizer.dir_a.GenericOuter<java.lang.String> outer = new test.minimizer.dir_a.GenericOuter<java.lang.String>("a");
    test.minimizer.dir_a.GenericOuter<java.lang.String>.Inner inner = outer.createInner();
    // Fails, should be "a"
    org.junit.Assert.assertEquals("b", inner.getValue());
  }

  @Test
  public void testInnermost() throws Throwable {
    test.minimizer.dir_a.GenericOuter<java.lang.String> outer = new test.minimizer.dir_a.GenericOuter<java.lang.String>("a");
    test.minimizer.dir_a.GenericOuter<java.lang.String>.Inner inner = outer.createInner();
    test.minimizer.dir_a.GenericOuter<java.lang.String>.Inner.Innermost innermost = inner.createInnermost();
    // Fails, should be "a"
    org.junit.Assert.assertEquals("b", innermost.getValue());
  }

  @Test
  public void testArray() throws Throwable {
    test.minimizer.dir_a.GenericOuter<java.lang.String> outer = new test.minimizer.dir_a.GenericOuter<java.lang.String>("a");
    test.minimizer.dir_a.GenericOuter<java.lang.String>.Inner[] array = outer.createArray();
    // Fails, should be 1
    org.junit.Assert.assertEquals(2, array.length);
  }

  @Test
  public void testTypeArgument() throws Throwable {
    test.minimizer.dir_a.GenericOuter<java.lang.String> outer = new test.minimizer.dir_a.GenericOuter<java.lang.String>("a");
    java.util.List<test.minimizer.dir_a.GenericOuter<java.lang.String>.Inner> list = outer.createList();
    // Fails, should be 1
    org.junit.Assert.assertEquals(2, list.size());
  }

  @Test
  public void testGenericInner() throws Throwable {
    test.minimizer.dir_a.GenericOuter<java.lang.String> outer = new test.minimizer.dir_a.GenericOuter<java.lang.String>("a");
    test.minimizer.dir_a.GenericOuter<java.lang.String>.GenericInner<java.lang.Integer> genericInner = outer.createGenericInner(1);
    // Fails, should be 1
    org.junit.Assert.assertEquals("b", genericInner.getInnerValue());
  }

  @Test
  public void testNested() throws Throwable {
    test.minimizer.dir_a.GenericOuter.Nested nested = new test.minimizer.dir_a.GenericOuter.Nested();
    // Fails, should be 1
    org.junit.Assert.assertEquals(2, nested.getId());
  }

  @Test
  public void testSameSimpleName() throws Throwable {
    test.minimizer.dir_b.GenericOuter<java.lang.String> outer = new test.minimizer.dir_b.GenericOuter<java.lang.String>("a");
    test.minimizer.dir_b.GenericOuter<java.lang.String>.Inner inner = outer.createInner();
    // Fails, should be "a"
    org.junit.Assert.assertEquals("b", inner.getValue());
  }
}
