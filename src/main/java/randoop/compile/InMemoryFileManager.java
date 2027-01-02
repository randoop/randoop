package randoop.compile;

import java.util.HashMap;
import java.util.Map;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import org.checkerframework.checker.mustcall.qual.Owning;
import org.checkerframework.checker.signature.qual.BinaryName;
import randoop.main.RandoopBug;

/**
 * A file manager that stores each class file that the compiler creates in memory, not in the file
 * system.
 */
class InMemoryFileManager extends ForwardingJavaFileManager<JavaFileManager> {

  /** The class files that the compiler has created, indexed by the binary name of the class. */
  private final Map<String, SequenceJavaFileObject> classFiles = new HashMap<>();

  /**
   * Creates an {@link InMemoryFileManager}.
   *
   * @param fileManager the file manager to use for all purposes other than output; closing this
   *     closes it
   */
  @SuppressWarnings("resourceleak:required.method.not.called") // `close()` closes the argument
  /*package*/ InMemoryFileManager(@Owning JavaFileManager fileManager) {
    super(fileManager);
  }

  @Override
  public JavaFileObject getJavaFileForOutput(
      Location location, String className, JavaFileObject.Kind kind, FileObject sibling) {
    SequenceJavaFileObject classFile = new SequenceJavaFileObject(className, kind);
    classFiles.put(className, classFile);
    return classFile;
  }

  /** Discards the class files that the compiler has created. */
  /*package*/ void clear() {
    classFiles.clear();
  }

  /**
   * Returns the contents of the class file that the compiler has created since the last call to
   * {@link #clear}. The compiler must have created exactly one class file.
   *
   * @return the contents of the only class file
   */
  /*package*/ byte[] getByteCode() {
    if (classFiles.size() != 1) {
      throw new RandoopBug("Expected 1 class file, got " + classFiles.keySet());
    }
    return classFiles.values().iterator().next().getByteCode();
  }

  /**
   * Returns a class loader for the class files that the compiler has created since the last call to
   * {@link #clear}.
   *
   * @return a class loader for the class files
   */
  /*package*/ ClassLoader createClassLoader() {
    return new InMemoryClassLoader(getByteCodes());
  }

  /**
   * Returns the contents of the class files that the compiler has created since the last call to
   * {@link #clear}.
   *
   * @return the byte code of each class, indexed by the binary name of the class
   */
  /*package*/ Map<String, byte[]> getByteCodes() {
    Map<String, byte[]> byteCodes = new HashMap<>();
    classFiles.forEach((className, classFile) -> byteCodes.put(className, classFile.getByteCode()));
    return byteCodes;
  }

  /** A class loader for classes whose byte code is in memory. */
  private static class InMemoryClassLoader extends ClassLoader {

    /** The byte code of each class, indexed by the binary name of the class. */
    private final Map<String, byte[]> byteCodes;

    /**
     * Creates an {@link InMemoryClassLoader}.
     *
     * @param byteCodes the byte code of each class, indexed by the binary name of the class
     */
    InMemoryClassLoader(Map<String, byte[]> byteCodes) {
      this.byteCodes = byteCodes;
    }

    @Override
    protected Class<?> findClass(@BinaryName String name) throws ClassNotFoundException {
      byte[] byteCode = byteCodes.get(name);
      if (byteCode == null) {
        throw new ClassNotFoundException(name);
      }
      return defineClass(name, byteCode, 0, byteCode.length);
    }
  }
}
