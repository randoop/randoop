package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.plumelib.util.CollectionsPlume;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.OperationExtractor;
import randoop.reflection.TypeInstantiator;

/**
 * Tests that Randoop recognizes a type whose declaration mentions a class that is not on the
 * classpath. The tests compile the class {@code Absent} and then delete its class file.
 */
public class AbsentTypesTest {

  /** The directory that contains the classes that {@link #loader} loads. */
  @Rule public final TemporaryFolder temporaryFolder = new TemporaryFolder();

  /** Loads the classes that {@link #setUp} compiles. */
  private URLClassLoader loader;

  /** Compiles the classes, and deletes the class file of {@code Absent}. */
  @Before
  public void setUp() throws Exception {
    Path dir = temporaryFolder.getRoot().toPath();
    Path source = dir.resolve("Fields.java");
    Files.write(
        source,
        Arrays.asList(
            "import java.util.List;",
            "class Absent {}",
            "interface Tag<T> {}",
            "class InterfaceArgument implements Comparable<InterfaceArgument>, Tag<Absent> {",
            "  public int compareTo(InterfaceArgument other) { return 0; }",
            "  class Inner {}",
            "}",
            "abstract class SuperclassArgument extends java.util.AbstractList<Absent> {}",
            "class Child extends InterfaceArgument {}",
            "class Bound<T extends Absent> {}",
            "class Outer<T> { class Inner {} }",
            "class Cell<T> { T get() { return null; } static <U> U id(U u) { return u; } }",
            "class InterfaceArgumentCell extends Cell<InterfaceArgument> {}",
            "class StringCell extends Cell<String> {}",
            "public class Fields {",
            "  public InterfaceArgument interfaceArgument;",
            "  public InterfaceArgument.Inner inner;",
            "  public SuperclassArgument superclassArgument;",
            "  public Child child;",
            "  public Bound<?> bound;",
            "  @SuppressWarnings(\"rawtypes\") public Bound rawBound;",
            "  public InterfaceArgument[][] array;",
            "  public List<InterfaceArgument> typeArgument;",
            "  public List<? extends InterfaceArgument> wildcardBound;",
            "  public Outer<InterfaceArgument>.Inner enclosingArgument;",
            "  public int primitive;",
            "  public int[] primitiveArray;",
            "  public List<? super String> present;",
            "  public Outer<String>.Inner presentInner;",
            "  public static class Nested implements Tag<Absent> {}",
            "  public static Nested mentionsAbsent() { return null; }",
            "  public static String doesNotMentionAbsent() { return null; }",
            "}"));
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    assertEquals(0, compiler.run(null, null, null, "-d", dir.toString(), source.toString()));
    Files.delete(dir.resolve("Absent.class"));
    loader = new URLClassLoader(new URL[] {dir.toUri().toURL()});
  }

  /** Closes {@link #loader}. */
  @After
  public void tearDown() throws Exception {
    loader.close();
  }

  /**
   * Returns the type of a field of the class {@code Fields}.
   *
   * @param name the name of a field
   * @return the type of the field
   */
  private Type fieldType(String name) throws Exception {
    return Type.forType(loader.loadClass("Fields").getField(name).getGenericType());
  }

  /** Tests types whose declarations mention {@code Absent}. */
  @Test
  public void testMentionsAbsentType() throws Exception {
    for (String name :
        Arrays.asList(
            "interfaceArgument",
            "inner",
            "superclassArgument",
            "child",
            "bound",
            "rawBound",
            "array",
            "typeArgument",
            "wildcardBound",
            "enclosingArgument")) {
      assertEquals(name, "Absent", AbsentTypes.findAbsentType(fieldType(name)));
    }
  }

  /** Tests types whose declarations do not mention {@code Absent}. */
  @Test
  public void testDoesNotMentionAbsentType() throws Exception {
    for (String name : Arrays.asList("primitive", "primitiveArray", "present", "presentInner")) {
      assertNull(name, AbsentTypes.findAbsentType(fieldType(name)));
    }
    assertNull(AbsentTypes.findAbsentType(JavaTypes.VOID_TYPE));
    assertNull(AbsentTypes.findAbsentType(JavaTypes.NULL_TYPE));
    // A generic class, whose type arguments are type variables.
    assertNull(AbsentTypes.findAbsentType(JavaTypes.COMPARABLE_TYPE));
    assertNull(AbsentTypes.findAbsentType(ClassOrInterfaceType.forClass(Enum.class)));
  }

  /** Tests that {@link OperationExtractor} omits only an operation that mentions such a type. */
  @Test
  public void testOperationExtractor() throws Exception {
    List<String> names =
        CollectionsPlume.mapList(
            TypedOperation::getName, OperationExtractor.operations(loader.loadClass("Fields")));
    assertTrue(names.toString(), names.contains("Fields.doesNotMentionAbsent"));
    assertFalse(names.toString(), names.contains("Fields.mentionsAbsent"));
  }

  /**
   * Tests that {@link TypeInstantiator} does not instantiate an operation by a type whose
   * declaration mentions {@code Absent}. The type argument can come from a supertype of an input
   * type.
   */
  @Test
  public void testTypeInstantiator() throws Exception {
    Class<?> cell = loader.loadClass("Cell");
    TypedClassOperation get = TypedOperation.forMethod(cell.getDeclaredMethod("get"));
    assertNull(instantiate(get, "InterfaceArgumentCell"));
    assertEquals(JavaTypes.STRING_TYPE, instantiate(get, "StringCell").getOutputType());

    TypedClassOperation id = TypedOperation.forMethod(cell.getDeclaredMethod("id", Object.class));
    Type interfaceArgument = Type.forClass(loader.loadClass("InterfaceArgument"));
    TypeInstantiator instantiator =
        new TypeInstantiator(new LinkedHashSet<>(Arrays.asList(interfaceArgument)));
    assertNull(instantiator.instantiate(id));
    assertNull(instantiator.instantiate(id, interfaceArgument));
  }

  /**
   * Returns an instantiation of {@code operation} by a {@link TypeInstantiator} whose input types
   * are a class and its supertypes.
   *
   * @param operation a generic operation
   * @param className the name of a class
   * @return the instantiation, or null if there is none
   */
  private TypedClassOperation instantiate(TypedClassOperation operation, String className)
      throws Exception {
    ClassOrInterfaceType type = ClassOrInterfaceType.forClass(loader.loadClass(className));
    return new TypeInstantiator(new LinkedHashSet<>(type.getSupertypesInclusive()))
        .instantiate(operation);
  }
}
