package randoop.main;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentSampleModel;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferByte;
import java.io.BufferedWriter;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.Writer;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.Vector;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.MutableTreeNode;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;
import randoop.condition.ExecutableSpecification;
import randoop.condition.ExpectedOutcomeTable;
import randoop.condition.SpecificationCollection;
import randoop.condition.ThrowsClause;
import randoop.test.ExpectedExceptionGenerator;
import randoop.test.TestCheckGenerator;

/** Tests the specifications of JDK classes that are built into Randoop. */
public class JdkSpecificationsTest {

  /** The specifications of JDK classes that are built into Randoop. */
  private static SpecificationCollection specifications;

  /** Reads the specifications. */
  @BeforeClass
  public static void readSpecifications() throws Exception {
    specifications =
        SpecificationCollection.create(null, new GenTests().getJDKSpecificationFiles());
  }

  /** Releases the resources of the specifications. */
  @AfterClass
  public static void closeSpecifications() {
    specifications.close();
  }

  /** Randoop finds the JDK specification files. */
  @Test
  public void findsSpecificationFiles() {
    boolean found = false;
    for (Path file : new GenTests().getJDKSpecificationFiles()) {
      assertTrue(file.toString(), file.toString().endsWith(".json"));
      found |= file.endsWith("java-util-EnumMap.json");
    }
    assertTrue("java-util-EnumMap.json not found", found);
  }

  /** Randoop uses the contents of the JDK specification files. */
  @Test
  public void specificationsLoad() throws Exception {
    Method compareTo = Comparable.class.getDeclaredMethod("compareTo", Object.class);
    assertFalse(specifications.getExecutableSpecification(compareTo).isEmpty());
  }

  /** No two specifications are for the same operation. Randoop would ignore all but one of them. */
  @Test
  public void noDuplicates() throws Exception {
    Set<JsonElement> operations = new HashSet<>();
    List<JsonElement> duplicates = new ArrayList<>();
    for (Path file : new GenTests().getJDKSpecificationFiles()) {
      try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
        for (JsonElement specification : JsonParser.parseReader(reader).getAsJsonArray()) {
          JsonElement operation = specification.getAsJsonObject().get("operation");
          if (!operations.add(operation)) {
            duplicates.add(operation);
          }
        }
      }
    }
    assertTrue(duplicates.toString(), duplicates.isEmpty());
  }

  /** Each overload that sorts a range of an array has a specification. */
  @Test
  public void sortRange() throws Exception {
    for (Class<?> arrayType :
        Arrays.asList(
            byte[].class,
            char[].class,
            double[].class,
            float[].class,
            int[].class,
            long[].class,
            short[].class,
            Object[].class)) {
      Method sort = Arrays.class.getMethod("sort", arrayType, int.class, int.class);
      assertFalse(sort.toString(), specifications.getExecutableSpecification(sort).isEmpty());
      Object array = Array.newInstance(arrayType.getComponentType(), 3);
      assertConsistent(sort, null, array, -1, -2);
      assertConsistent(sort, null, array, -1, 2);
      assertConsistent(sort, null, array, 2, 1);
      assertConsistent(sort, null, null, 2, 1);
    }
  }

  /**
   * Any combination of the arguments to a method that operates on a range of an array can be
   * illegal.
   */
  @Test
  public void arrayRange() throws Exception {
    for (Method method : Arrays.class.getMethods()) {
      if (!Modifier.isStatic(method.getModifiers())
          || !Arrays.asList(method.getParameterTypes()).contains(int.class)) {
        continue;
      }
      List<List<Object>> argumentLists = new ArrayList<>();
      argumentLists.add(Collections.emptyList());
      for (Class<?> parameterType : method.getParameterTypes()) {
        List<List<Object>> longerLists = new ArrayList<>();
        for (List<Object> arguments : argumentLists) {
          for (Object value : sampleValues(parameterType)) {
            List<Object> longerList = new ArrayList<>(arguments);
            longerList.add(value);
            longerLists.add(longerList);
          }
        }
        argumentLists = longerLists;
      }
      for (List<Object> arguments : argumentLists) {
        assertConsistent(method, null, arguments.toArray());
      }
    }
  }

  /**
   * Returns arguments for a parameter of a method of {@code Arrays}.
   *
   * @param type the type of a parameter
   * @return values of type {@code type}, including null if {@code type} is a reference type
   */
  private static List<Object> sampleValues(Class<?> type) {
    if (type == int.class) {
      return Arrays.asList(-2, -1, 0, 2, 9);
    } else if (type.isPrimitive()) {
      // The default value of the type.
      return Arrays.asList(Array.get(Array.newInstance(type, 1), 0));
    } else if (type.isArray()) {
      return Arrays.asList(null, Array.newInstance(type.getComponentType(), 3));
    } else if (type == Class.class) {
      return Arrays.asList(null, Object[].class);
    } else if (type.isInterface()) {
      // A Comparator or a binary operator.
      Object function =
          Proxy.newProxyInstance(
              JdkSpecificationsTest.class.getClassLoader(),
              new Class<?>[] {type},
              (proxy, method, args) -> {
                if (method.getName().equals("toString")) {
                  return type.getSimpleName();
                }
                return method.getReturnType() == int.class ? 0 : args[0];
              });
      return Arrays.asList(null, function);
    } else {
      return Arrays.asList(null, "a");
    }
  }

  @Test
  public void scheduleWithFixedDelay() throws Exception {
    ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1);
    try {
      Runnable command = () -> {};
      for (Class<?> c :
          Arrays.asList(
              ScheduledThreadPoolExecutor.class,
              java.util.concurrent.ScheduledExecutorService.class)) {
        Method method =
            c.getMethod(
                "scheduleWithFixedDelay", Runnable.class, long.class, long.class, TimeUnit.class);
        assertConsistent(method, executor, command, 0L, 1L, TimeUnit.DAYS);
        assertConsistent(method, executor, command, 1L, 0L, TimeUnit.DAYS);
      }
    } finally {
      executor.shutdownNow();
    }
  }

  /** A null environment is legal. */
  @Test
  public void exec() throws Exception {
    Runtime runtime = Runtime.getRuntime();
    // Because the command does not exist, `exec` throws IOException.
    String command = "nonexistent-command-for-Randoop-test";
    assertConsistent(
        Runtime.class.getMethod("exec", String.class, String[].class), runtime, command, null);
    assertConsistent(
        Runtime.class.getMethod("exec", String[].class, String[].class),
        runtime,
        new String[] {command},
        null);
  }

  @Test
  public void addTreeNode() throws Exception {
    Method add = DefaultMutableTreeNode.class.getMethod("add", MutableTreeNode.class);
    DefaultMutableTreeNode leaf = new DefaultMutableTreeNode("leaf", false);
    assertConsistent(add, new DefaultMutableTreeNode("parent"), leaf);
    assertConsistent(add, leaf, new DefaultMutableTreeNode("child"));
  }

  /** The index is out of bounds and the collection is null. */
  @Test
  public void addAll() throws Exception {
    for (List<?> list : Arrays.asList(new ArrayList<>(), new LinkedList<>(), new Vector<>())) {
      Method addAll = list.getClass().getMethod("addAll", int.class, Collection.class);
      assertConsistent(addAll, list, 10, null);
    }
  }

  /** The size is negative and the reader or writer is null. */
  @Test
  public void bufferSize() throws Exception {
    assertConsistent(BufferedWriter.class.getConstructor(Writer.class, int.class), null, null, -1);
    assertConsistent(
        java.io.BufferedReader.class.getConstructor(Reader.class, int.class), null, null, -1);
    assertConsistent(
        java.io.PushbackReader.class.getConstructor(Reader.class, int.class), null, null, -1);
  }

  /** Some subclasses of {@code Reader} and {@code Writer} permit a negative argument. */
  @Test
  public void negativeCount() throws Exception {
    assertConsistent(Reader.class.getMethod("skip", long.class), new StringReader("hello"), -1L);
    assertConsistent(
        Writer.class.getMethod("write", String.class, int.class, int.class),
        new BufferedWriter(new StringWriter()),
        "hello",
        0,
        -1);
  }

  /** A null array requests a newly-allocated array. */
  @Test
  public void nullArray() throws Exception {
    Method getRGB =
        BufferedImage.class.getMethod(
            "getRGB",
            int.class,
            int.class,
            int.class,
            int.class,
            int[].class,
            int.class,
            int.class);
    BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
    assertConsistent(getRGB, image, 0, 0, 1, 1, null, 0, 1);

    Method getDataElements =
        ComponentSampleModel.class.getMethod(
            "getDataElements", int.class, int.class, Object.class, DataBuffer.class);
    ComponentSampleModel model =
        new ComponentSampleModel(DataBuffer.TYPE_BYTE, 1, 1, 1, 1, new int[] {0});
    assertConsistent(getDataElements, model, 0, 0, null, new DataBufferByte(1));
  }

  /**
   * Calls {@code executable}, and throws an exception if its behavior is inconsistent with its
   * specification.
   *
   * @param executable a method or constructor of the JDK
   * @param receiver the receiver, or null if {@code executable} is a static method or a constructor
   * @param args the arguments, not including the receiver
   */
  private static void assertConsistent(Executable executable, Object receiver, Object... args)
      throws Exception {
    boolean isMethod = executable instanceof Method;
    List<Object> allArgs = new ArrayList<>();
    if (isMethod) {
      allArgs.add(receiver);
    }
    allArgs.addAll(Arrays.asList(args));
    ExecutableSpecification specification = specifications.getExecutableSpecification(executable);
    ExpectedOutcomeTable outcomes = specification.checkPrestate(allArgs.toArray());

    Throwable thrown = null;
    try {
      if (isMethod) {
        ((Method) executable).invoke(receiver, args);
      } else {
        ((Constructor<?>) executable).newInstance(args);
      }
    } catch (InvocationTargetException e) {
      thrown = e.getCause();
    }

    String message = executable + " " + Arrays.toString(args) + " threw " + thrown;
    if (thrown == null) {
      assertFalse(message + ", but violates its precondition", outcomes.isInvalidCall());
    }
    TestCheckGenerator generator = outcomes.addPostCheckGenerator(null);
    if (generator instanceof ExpectedExceptionGenerator) {
      for (List<ThrowsClause> clauses : ((ExpectedExceptionGenerator) generator).getExpected()) {
        assertNotNull(message + ", but its specification requires " + clauses, thrown);
        boolean matches = false;
        for (ThrowsClause clause : clauses) {
          matches |= clause.getExceptionType().getRuntimeClass().isInstance(thrown);
        }
        assertTrue(message + ", but its specification requires " + clauses, matches);
      }
    }
  }
}
