package randoop.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.image.BandedSampleModel;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentSampleModel;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferByte;
import java.awt.image.Raster;
import java.awt.image.SampleModel;
import java.awt.image.WritableRaster;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.CharArrayReader;
import java.io.DataInputStream;
import java.io.FilterInputStream;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.io.Reader;
import java.io.SequenceInputStream;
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
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Dictionary;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.LinkedList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.Vector;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import javax.naming.CompositeName;
import javax.naming.CompoundName;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JTabbedPane;
import javax.swing.UIDefaults;
import javax.swing.plaf.ListUI;
import javax.swing.plaf.multi.MultiListUI;
import javax.swing.text.AttributeSet;
import javax.swing.text.SimpleAttributeSet;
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

  /** The array is null or the range is out of bounds. */
  @Test
  public void appendRange() throws Exception {
    char[] array = new char[3];
    for (Class<?> c : Arrays.asList(StringBuilder.class, StringBuffer.class)) {
      Method append = c.getMethod("append", char[].class, int.class, int.class);
      Object receiver = c.getConstructor().newInstance();
      assertConsistent(append, receiver, null, -1, -1);
      assertConsistent(append, receiver, null, 0, 0);
      assertConsistent(append, receiver, array, -1, 1);
      assertConsistent(append, receiver, array, 1, -1);
      assertConsistent(append, receiver, array, 4, 0);
      assertConsistent(append, receiver, array, Integer.MAX_VALUE, 1);
      assertConsistent(append, receiver, array, 1, 2);

      // The offset and the length are in bounds, but their sum is not.
      ExpectedOutcomeTable outcomes =
          specifications
              .getExecutableSpecification(append)
              .checkPrestate(new Object[] {receiver, array, 2, 2});
      assertTrue(outcomes.addPostCheckGenerator(null) instanceof ExpectedExceptionGenerator);
      assertConsistent(append, receiver, array, 2, 2);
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
   * An unmodifiable collection can ignore the argument of an operation that it does not support.
   */
  @Test
  public void unsupportedRemoveIf() throws Exception {
    Method removeIf = Collection.class.getMethod("removeIf", Predicate.class);
    List<String> list = Collections.unmodifiableList(new ArrayList<>(Arrays.asList("a")));
    assertConsistent(removeIf, list, (Object) null);
  }

  /** {@code UIDefaults.put} permits a null value, but not a null key. */
  @Test
  public void putNull() throws Exception {
    for (Class<?> c : Arrays.asList(Dictionary.class, Hashtable.class, UIDefaults.class)) {
      Method put = c.getMethod("put", Object.class, Object.class);
      UIDefaults defaults = new UIDefaults();
      assertConsistent(put, defaults, "key", null);
      assertConsistent(put, defaults, null, "value");
      assertConsistent(put, defaults, null, null);
    }
  }

  /** {@code JTabbedPane} and {@code JMenu} permit a null component. */
  @Test
  public void nullComponent() throws Exception {
    for (Class<?> c : Arrays.asList(Container.class, JTabbedPane.class)) {
      JTabbedPane pane = new JTabbedPane();
      assertConsistent(c.getMethod("add", String.class, Component.class), pane, "title", null);
      assertConsistent(c.getMethod("add", Component.class, Object.class), pane, null, "title");
      assertConsistent(
          c.getMethod("add", Component.class, Object.class, int.class), pane, null, "title", 0);
      assertConsistent(c.getMethod("remove", Component.class), new JTabbedPane(), (Object) null);
    }
    for (Class<?> c : Arrays.asList(Container.class, JMenu.class)) {
      assertConsistent(c.getMethod("remove", Component.class), new JMenu(), (Object) null);
    }
  }

  /** Some implementations of {@code compareTo} throw {@code ClassCastException} for null. */
  @Test
  public void compareToNull() throws Exception {
    for (Object name :
        Arrays.asList(
            "a",
            new CompositeName("a"),
            new CompoundName("a", new Properties()),
            new LdapName("cn=a"),
            new Rdn("cn=a"))) {
      for (Class<?> c : Arrays.asList(Comparable.class, name.getClass())) {
        assertConsistent(c.getMethod("compareTo", Object.class), name, (Object) null);
      }
    }

    // The specification still requires an exception.
    ExpectedOutcomeTable outcomes =
        specifications
            .getExecutableSpecification(Comparable.class.getMethod("compareTo", Object.class))
            .checkPrestate(new Object[] {"a", null});
    assertTrue(outcomes.addPostCheckGenerator(null) instanceof ExpectedExceptionGenerator);
  }

  /** {@code SimpleAttributeSet.containsAttribute} permits a null name, but not a null value. */
  @Test
  public void containsNullAttribute() throws Exception {
    for (Class<?> c : Arrays.asList(AttributeSet.class, SimpleAttributeSet.class)) {
      Method containsAttribute = c.getMethod("containsAttribute", Object.class, Object.class);
      SimpleAttributeSet attributes = new SimpleAttributeSet();
      assertConsistent(containsAttribute, attributes, null, "value");
      assertConsistent(containsAttribute, attributes, "name", null);
      assertConsistent(containsAttribute, attributes, null, null);
    }
  }

  /** A {@code MultiListUI} that contains no UI does not use the location. */
  @Test
  public void locationToIndexNull() throws Exception {
    for (Class<?> c : Arrays.asList(ListUI.class, MultiListUI.class)) {
      Method locationToIndex = c.getMethod("locationToIndex", JList.class, Point.class);
      assertConsistent(locationToIndex, new MultiListUI(), null, null);
    }
  }

  /** A reader that has no more characters can ignore a null buffer. */
  @Test
  public void readNullCharBuffer() throws Exception {
    for (Class<?> c : Arrays.asList(Readable.class, Reader.class, CharArrayReader.class)) {
      Method read = c.getMethod("read", CharBuffer.class);
      assertConsistent(read, new CharArrayReader(new char[0]), (Object) null);
    }
  }

  /** An input stream that is exhausted or closed can ignore a null array. */
  @Test
  public void readNullByteArray() throws Exception {
    PushbackInputStream closed = new PushbackInputStream(new ByteArrayInputStream(new byte[1]));
    closed.close();
    for (InputStream stream :
        Arrays.asList(exhaustedStream(), new DataInputStream(exhaustedStream()), closed)) {
      for (Class<?> c :
          Arrays.asList(
              InputStream.class,
              FilterInputStream.class,
              SequenceInputStream.class,
              DataInputStream.class,
              PushbackInputStream.class)) {
        if (c.isInstance(stream)) {
          assertConsistent(
              c.getMethod("read", byte[].class, int.class, int.class), stream, null, 0, 1);
          assertConsistent(c.getMethod("read", byte[].class), stream, (Object) null);
        }
      }
    }
  }

  /**
   * Returns a {@code SequenceInputStream} that has no more bytes.
   *
   * @return a {@code SequenceInputStream} that has no more bytes
   */
  private static InputStream exhaustedStream() throws Exception {
    InputStream result =
        new SequenceInputStream(
            new ByteArrayInputStream(new byte[0]), new ByteArrayInputStream(new byte[0]));
    assertEquals(-1, result.read());
    return result;
  }

  /**
   * A method of {@code SampleModel} need not throw {@code NullPointerException} for a null
   * argument, if the coordinates are out of bounds or the region is empty.
   */
  @Test
  public void sampleModelNullArguments() throws Exception {
    ComponentSampleModel model =
        new ComponentSampleModel(DataBuffer.TYPE_BYTE, 1, 1, 1, 1, new int[] {0});
    for (Class<?> c : Arrays.asList(SampleModel.class, ComponentSampleModel.class)) {
      for (Method method : c.getDeclaredMethods()) {
        if (!Modifier.isPublic(method.getModifiers())
            || !Arrays.asList(method.getParameterTypes()).contains(DataBuffer.class)) {
          continue;
        }
        for (int number : new int[] {-1, 0}) {
          assertConsistent(method, model, numberOrNullArguments(method, number));
        }
      }
    }
  }

  /**
   * A method of {@code WritableRaster} need not throw {@code NullPointerException} for a null
   * argument, if the coordinates are out of bounds or the region is empty.
   */
  @Test
  public void writableRasterNullArguments() throws Exception {
    WritableRaster raster =
        Raster.createWritableRaster(new BandedSampleModel(DataBuffer.TYPE_FLOAT, 1, 1, 1), null);
    for (Method method : WritableRaster.class.getDeclaredMethods()) {
      if (!Modifier.isPublic(method.getModifiers()) || !method.getName().startsWith("set")) {
        continue;
      }
      for (int number : new int[] {-1, 0}) {
        assertConsistent(method, raster, numberOrNullArguments(method, number));
      }
    }
  }

  /**
   * Returns arguments for {@code method}: {@code number} for each parameter of primitive type, and
   * null for each other parameter.
   *
   * @param method a method, each of whose primitive parameter types is int, long, float, or double
   * @param number the argument for each parameter of primitive type
   * @return arguments for {@code method}
   */
  private static Object[] numberOrNullArguments(Method method, int number) {
    Class<?>[] parameterTypes = method.getParameterTypes();
    Object[] result = new Object[parameterTypes.length];
    for (int i = 0; i < result.length; i++) {
      // Reflection converts an Integer to long, float, or double.
      result[i] = parameterTypes[i].isPrimitive() ? number : null;
    }
    return result;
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
