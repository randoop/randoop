package randoop.reflection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.commons.io.IOUtils;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.CallableOperation;
import randoop.operation.FieldGet;
import randoop.operation.FieldSet;
import randoop.operation.TypedOperation;
import randoop.types.JavaTypes;
import randoop.types.Type;

/**
 * Tests that Randoop ignores a field whose type has a type argument that is not on the classpath,
 * but uses the other fields of the class.
 */
public class AbsentFieldTypeArgumentTest {

  /** The class that {@link #loadWithoutAbsent} makes unavailable. */
  public static class Absent {}

  /** A class under test. Reflection can read the type of only one of its fields. */
  public static class Fields {
    public int readable = 1;
    public List<Absent> instanceField;
    public static final List<Absent> CONSTANT = null;
    public List<? extends Absent> wildcardField;
  }

  /** The operations include the getter and the setter of the readable field, and no others. */
  @Test
  public void operations() throws ClassNotFoundException, RandoopSpecificationError {
    String name = Fields.class.getName();
    Set<String> expected =
        new HashSet<>(Arrays.asList(name + ".<get>(readable)", name + ".<set>(readable)"));
    Set<String> actual = new HashSet<>();
    for (TypedOperation operation : OperationExtractor.operations(loadWithoutAbsent(name))) {
      CallableOperation op = operation.getOperation();
      if (op instanceof FieldGet || op instanceof FieldSet) {
        actual.add(operation.getName());
      }
    }
    assertEquals(expected, actual);
  }

  /** The type extractor finds the type of the readable field. */
  @Test
  public void types() throws ClassNotFoundException, RandoopSpecificationError {
    Set<Type> types = new LinkedHashSet<>();
    new ReflectionManager(AccessibilityPredicate.IS_PUBLIC)
        .apply(
            new TypeExtractor(types, AccessibilityPredicate.IS_PUBLIC),
            loadWithoutAbsent(Fields.class.getName()));
    assertTrue(types.contains(JavaTypes.INT_TYPE.toBoxedPrimitive()));
  }

  /** The class loader makes {@link Absent} unavailable, so that the other tests are meaningful. */
  @Test
  public void absentIsUnavailable() throws ClassNotFoundException {
    Class<?> fields = loadWithoutAbsent(Fields.class.getName());
    assertThrows(
        TypeNotPresentException.class, () -> fields.getField("instanceField").getGenericType());
  }

  /**
   * Returns a class that is loaded by a class loader that cannot find {@link Absent}.
   *
   * @param className the binary name of a member class of this class
   * @return the class
   * @throws ClassNotFoundException if the class cannot be loaded
   */
  private static Class<?> loadWithoutAbsent(String className) throws ClassNotFoundException {
    // A member class and its enclosing class must have the same class loader.
    String prefix = AbsentFieldTypeArgumentTest.class.getName();
    String absent = Absent.class.getName();
    ClassLoader loader =
        new ClassLoader(AbsentFieldTypeArgumentTest.class.getClassLoader()) {
          @Override
          protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(absent)) {
              throw new ClassNotFoundException(name);
            }
            if (!name.startsWith(prefix)) {
              return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
              return loaded;
            }
            try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
              byte[] bytes = IOUtils.toByteArray(in);
              return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
              throw new ClassNotFoundException(name, e);
            }
          }
        };
    return loader.loadClass(className);
  }
}
