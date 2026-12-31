package randoop.instrument;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.beust.jcommander.internal.Console;
import java.io.IOException;
import java.lang.instrument.IllegalClassFormatException;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import org.apache.bcel.Const;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.generic.ASTORE;
import org.apache.bcel.generic.ClassGen;
import org.apache.bcel.generic.InstructionConst;
import org.apache.bcel.generic.InstructionFactory;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.InvokeInstruction;
import org.apache.bcel.generic.MethodGen;
import org.apache.bcel.generic.ObjectType;
import org.apache.bcel.generic.Type;
import org.junit.Test;
import randoop.instrument.ReplacementFileReader.ReplacementException;

/** Tests for {@link CallReplacementTransformer}. */
public class CallReplacementTransformerTest {

  /** The type {@code java.util.Random}. */
  private static final ObjectType RANDOM_TYPE = new ObjectType("java.util.Random");

  /** Calls {@code readPassword} through the {@code Console} interface, as JCommander does. */
  public static class PasswordReader {
    /**
     * Reads a password from the given console.
     *
     * @param console the console
     * @return the password
     */
    public static char[] read(Console console) {
      return console.readPassword(false);
    }
  }

  /** A console whose {@code readPassword} must not be called, because it should be replaced. */
  public static class UnreadableConsole implements Console {
    @Override
    public void print(String msg) {}

    @Override
    public void println(String msg) {}

    @Override
    public char[] readPassword(boolean echoInput) {
      throw new AssertionError("Console.readPassword was not replaced");
    }
  }

  /**
   * A class whose constructor contains a {@code new} expression for its superclass, within the
   * arguments to another constructor call.
   */
  public static class NestedNew {
    /** A reference to an Object. */
    public final AtomicReference<Object> ref;

    /** Creates a NestedNew. */
    public NestedNew() {
      ref = new AtomicReference<>(new Object());
    }

    /**
     * Reads a password from the given console.
     *
     * @param console the console
     * @return the password
     */
    public static char[] read(Console console) {
      return console.readPassword(false);
    }
  }

  /** A class each of whose constructors creates a Random and also calls another constructor. */
  @SuppressWarnings("serial")
  public static class RandomSubclass extends Random {
    /** A Random that was created by a call that should be replaced. */
    public final Random field;

    /**
     * Creates a RandomSubclass.
     *
     * @param field the value for {@link #field}
     */
    public RandomSubclass(Random field) {
      // Not a `new` expression, so this call must not be replaced.
      super();
      this.field = field;
    }

    /** Creates a RandomSubclass. The {@code this()} call has a {@code new} expression in it. */
    public RandomSubclass() {
      this(new Random());
    }

    /**
     * Creates a RandomSubclass, using {@code new} expressions for its superclass and for itself.
     *
     * @param ignored ignored
     */
    public RandomSubclass(int ignored) {
      super(new Random().nextLong());
      this.field = new RandomSubclass(new Random()).field;
    }
  }

  /**
   * A class that contains {@code new} expressions whose arguments contain branches. A stack map
   * frame within such an argument refers to the {@code NEW} instruction.
   */
  @SuppressWarnings("serial")
  public static class BranchInArgument extends Random {
    /** A Random that was created by a call that should be replaced. */
    public final Random field;

    /**
     * Creates a BranchInArgument, using a {@code new} expression for its superclass.
     *
     * @param b determines the seed for {@link #field}: 1 if true, 2 if false
     */
    public BranchInArgument(boolean b) {
      super(5L);
      this.field = new Random(b ? 1L : 2L);
    }

    /**
     * Returns the result of a {@code new} expression within another one, both of which should be
     * replaced.
     *
     * @param b determines the seed for the inner Random: 1 if true, 2 if false
     * @return a Random whose seed is the first output of the inner Random
     */
    public static Random nested(boolean b) {
      return new Random(b ? new Random(b ? 1L : 2L).nextLong() : new Random(2L).nextLong());
    }

    /**
     * Returns the result of a {@code new} expression that should not be replaced, but whose
     * argument is one that should be.
     *
     * @param b determines the seed for the Random: 1 if true, 2 if false
     * @return a reference to a Random
     */
    public static AtomicReference<Random> withinUnreplaced(boolean b) {
      return new AtomicReference<>(new Random(b ? 1L : 2L));
    }

    /**
     * Returns the result of nested {@code new} expressions that should not be replaced, but that
     * follow one that should be. The distance between the two {@code NEW} instructions equals the
     * length of the code that the transformer deletes for the first {@code new} expression.
     *
     * @param b determines the contents of the inner reference: a Random if true, null if false
     * @return a reference to a reference to a Random or null
     */
    public static AtomicReference<AtomicReference<Random>> nestedUnreplaced(boolean b) {
      Random random = new Random(1L);
      return new AtomicReference<>(new AtomicReference<>(b ? random : null));
    }
  }

  /** A class loader that defines a class from given bytes. */
  private static class BytesClassLoader extends ClassLoader {
    /**
     * Creates a class loader.
     *
     * @param parent the parent class loader
     */
    BytesClassLoader(ClassLoader parent) {
      super(parent);
    }

    /**
     * Defines a class from the given bytes.
     *
     * @param name the binary name of the class
     * @param bytes the class file
     * @return the class
     */
    Class<?> define(String name, byte[] bytes) {
      return defineClass(name, bytes, 0, bytes.length);
    }
  }

  /**
   * Transforms a class, then loads the result.
   *
   * @param original the class to transform
   * @param replacementFile the simple name of a replacement file in the test resources
   * @return the transformed class
   * @throws IOException if there is an error reading the replacement file
   * @throws ReplacementFileException if there is an error in the replacement file
   * @throws ReplacementException if the class file cannot be read
   * @throws IllegalClassFormatException if the class cannot be transformed
   */
  private static Class<?> transformAndLoad(Class<?> original, String replacementFile)
      throws IOException,
          ReplacementFileException,
          ReplacementException,
          IllegalClassFormatException {
    String className = original.getName();
    JavaClass javaClass = ReplacementFileReader.getJavaClassFromClassname(className);
    assertNotNull("Cannot find " + className, javaClass);
    return transformAndLoad(javaClass, replacementFile);
  }

  /**
   * Transforms a class, then loads the result.
   *
   * @param javaClass the class to transform
   * @param replacementFile the simple name of a replacement file in the test resources
   * @return the transformed class
   * @throws IOException if there is an error reading the replacement file
   * @throws ReplacementFileException if there is an error in the replacement file
   * @throws IllegalClassFormatException if the class cannot be transformed
   */
  private static Class<?> transformAndLoad(JavaClass javaClass, String replacementFile)
      throws IOException, ReplacementFileException, IllegalClassFormatException {
    Path file = Paths.get("build/resources/test/randoop/instrument", replacementFile);
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    CallReplacementTransformer transformer =
        new CallReplacementTransformer(map, Collections.emptySet());

    String className = javaClass.getClassName();
    ClassLoader loader = CallReplacementTransformerTest.class.getClassLoader();
    byte[] transformed =
        transformer.transform(
            loader, className.replace('.', '/'), null, null, javaClass.getBytes());
    assertNotNull("No call was replaced", transformed);
    return new BytesClassLoader(loader).define(className, transformed);
  }

  @Test
  public void jcommanderReadPasswordTest() throws Exception {
    Class<?> c = transformAndLoad(PasswordReader.class, "jcommanderreplacement.txt");
    char[] password =
        (char[]) c.getMethod("read", Console.class).invoke(null, new UnreadableConsole());
    assertArrayEquals(new char[0], password);
  }

  /**
   * Tests a constructor that creates an instance of the superclass within the arguments to another
   * constructor call.
   */
  @Test
  public void nestedNewOfSuperclassTest() throws Exception {
    Class<?> c = transformAndLoad(NestedNew.class, "jcommanderreplacement.txt");
    assertNotNull(c.getConstructor().newInstance());
    char[] password =
        (char[]) c.getMethod("read", Console.class).invoke(null, new UnreadableConsole());
    assertArrayEquals(new char[0], password);
  }

  /**
   * Tests that, within a constructor, the transformer replaces a {@code new} expression for the
   * superclass, but not a call to {@code super()} or {@code this()}.
   */
  @Test
  public void replacedNewOfSuperclassTest() throws Exception {
    Class<?> c = transformAndLoad(RandomSubclass.class, "constructorreplacement.txt");
    Field field = c.getField("field");
    // The replacement for `new Random()` uses the seed 0.
    long expected = new Random(0).nextLong();
    Random viaThis = (Random) field.get(c.getConstructor().newInstance());
    assertEquals(expected, viaThis.nextLong());
    Random viaNew = (Random) c.getConstructor(int.class).newInstance(0);
    assertEquals(new Random(expected).nextLong(), viaNew.nextLong());
    assertEquals(expected, ((Random) field.get(viaNew)).nextLong());
  }

  /**
   * Tests a method that contains a {@code new} expression that the transformer cannot replace,
   * followed by {@code return new Random()}. The transformer replaces only the latter.
   *
   * @param simpleName the simple name of the class to generate
   * @param unreplaced appends, to an instruction list, a {@code new} expression for Random that the
   *     transformer cannot replace; the instructions leave the operand stack empty
   * @throws IOException if there is an error reading the replacement file
   * @throws ReplacementFileException if there is an error in the replacement file
   * @throws IllegalClassFormatException if the class cannot be transformed
   * @throws ReflectiveOperationException if the transformed method cannot be run
   */
  private static void checkUnreplacedNew(
      String simpleName, BiConsumer<InstructionFactory, InstructionList> unreplaced)
      throws IOException,
          ReplacementFileException,
          IllegalClassFormatException,
          ReflectiveOperationException {
    ClassGen cg =
        new ClassGen(
            "randoop.instrument." + simpleName,
            "java.lang.Object",
            simpleName + ".java",
            Const.ACC_PUBLIC | Const.ACC_SUPER,
            new String[0]);
    cg.setMajor(Const.MAJOR_1_8);
    cg.setMinor(Const.MINOR_1_8);
    InstructionFactory ifact = new InstructionFactory(cg);
    InstructionList il = new InstructionList();
    unreplaced.accept(ifact, il);
    // `return new Random();`
    il.append(ifact.createNew(RANDOM_TYPE));
    il.append(InstructionConst.DUP);
    il.append(invokeRandomInit(ifact));
    il.append(InstructionConst.ARETURN);
    MethodGen mg =
        new MethodGen(
            Const.ACC_PUBLIC | Const.ACC_STATIC,
            RANDOM_TYPE,
            Type.NO_ARGS,
            new String[0],
            "create",
            cg.getClassName(),
            il,
            cg.getConstantPool());
    mg.setMaxStack();
    mg.setMaxLocals();
    cg.addMethod(mg.getMethod());

    Class<?> c = transformAndLoad(cg.getJavaClass(), "constructorreplacement.txt");
    Random random = (Random) c.getMethod("create").invoke(null);
    // The replacement for `new Random()` uses the seed 0.
    assertEquals(new Random(0).nextLong(), random.nextLong());
  }

  /**
   * Returns a call to the constructor {@code Random()}.
   *
   * @param ifact an instruction factory
   * @return a call to the constructor {@code Random()}
   */
  private static InvokeInstruction invokeRandomInit(InstructionFactory ifact) {
    return ifact.createInvoke(
        "java.util.Random", "<init>", Type.VOID, Type.NO_ARGS, Const.INVOKESPECIAL);
  }

  /**
   * Tests a {@code NEW} instruction that is not followed by {@code DUP}. The transformer does not
   * replace that constructor call, but does replace another call in the same method.
   */
  @Test
  public void newWithoutDupTest() throws Exception {
    checkUnreplacedNew(
        "NewWithoutDup",
        (ifact, il) -> {
          // `new Random();`, as a bytecode optimizer might compile it.  Javac generates DUP and
          // POP.
          il.append(ifact.createNew(RANDOM_TYPE));
          il.append(invokeRandomInit(ifact));
        });
  }

  /** Tests a constructor call whose uninitialized receiver is also stored in a local variable. */
  @Test
  public void newStoredInLocalTest() throws Exception {
    checkUnreplacedNew(
        "NewStoredInLocal",
        (ifact, il) -> {
          il.append(ifact.createNew(RANDOM_TYPE));
          il.append(InstructionConst.DUP);
          il.append(new ASTORE(0));
          il.append(invokeRandomInit(ifact));
        });
  }

  /** Tests a constructor call whose receiver is the result of {@code NEW}, not of {@code DUP}. */
  @Test
  public void dupPoppedTest() throws Exception {
    checkUnreplacedNew(
        "DupPopped",
        (ifact, il) -> {
          il.append(ifact.createNew(RANDOM_TYPE));
          il.append(InstructionConst.DUP);
          il.append(InstructionConst.POP);
          il.append(invokeRandomInit(ifact));
        });
  }

  /**
   * Tests that, within a constructor, the transformer replaces a {@code new} expression for the
   * superclass if an argument contains a branch.
   */
  @Test
  public void branchInArgumentOfSuperclassTest() throws Exception {
    Class<?> c = transformAndLoad(BranchInArgument.class, "randomseedreplacement.txt");
    for (boolean b : new boolean[] {true, false}) {
      Object instance = c.getConstructor(boolean.class).newInstance(b);
      // The replacement for `new Random(seed)` negates the seed.
      assertEquals(
          new Random(b ? -1L : -2L).nextLong(),
          ((Random) c.getField("field").get(instance)).nextLong());
      // The call to `super(5L)` is not replaced.
      assertEquals(new Random(5L).nextLong(), ((Random) instance).nextLong());
    }
  }

  /** Tests {@code new} expressions that are nested and whose arguments contain branches. */
  @Test
  public void branchInArgumentOfNestedNewTest() throws Exception {
    Class<?> c = transformAndLoad(BranchInArgument.class, "randomseedreplacement.txt");
    for (boolean b : new boolean[] {true, false}) {
      // The replacement for `new Random(seed)` negates the seed.
      long inner = new Random(b ? -1L : -2L).nextLong();
      Random nested = (Random) c.getMethod("nested", boolean.class).invoke(null, b);
      assertEquals(new Random(-inner).nextLong(), nested.nextLong());
      AtomicReference<?> ref =
          (AtomicReference<?>) c.getMethod("withinUnreplaced", boolean.class).invoke(null, b);
      assertEquals(inner, ((Random) ref.get()).nextLong());
    }
  }

  /**
   * Tests stack map frames that refer to multiple {@code NEW} instructions, when the transformer
   * moves one of them to the original offset of another.
   */
  @Test
  public void nestedUnreplacedNewTest() throws Exception {
    // Repeat, because an incorrect implementation might fail only for some hash codes.
    for (int i = 0; i < 20; i++) {
      Class<?> c = transformAndLoad(BranchInArgument.class, "randomseedreplacement.txt");
      for (boolean b : new boolean[] {true, false}) {
        AtomicReference<?> outer =
            (AtomicReference<?>) c.getMethod("nestedUnreplaced", boolean.class).invoke(null, b);
        Random random = (Random) ((AtomicReference<?>) outer.get()).get();
        if (b) {
          // The replacement for `new Random(seed)` negates the seed.
          assertEquals(new Random(-1L).nextLong(), random.nextLong());
        } else {
          assertNull(random);
        }
      }
    }
  }
}
