package randoop.condition;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import org.checkerframework.checker.calledmethods.qual.EnsuresCalledMethods;
import org.checkerframework.checker.mustcall.qual.MustCall;
import org.checkerframework.checker.mustcall.qual.Owning;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.plumelib.util.StringsPlume;
import randoop.compile.SequenceCompiler;
import randoop.condition.specification.OperationSignature;
import randoop.condition.specification.OperationSpecification;
import randoop.main.RandoopBug;
import randoop.operation.TypedOperation;
import randoop.types.PrimitiveTypes;
import randoop.util.Log;
import randoop.util.MultiMap;
import randoop.util.Util;

/**
 * A collection of {@link OperationSpecification} objects, indexed by {@link AccessibleObject}
 * reflection objects. Only represents methods that have a specification.
 *
 * <p>This represents a file given on the command line via {@code --specifications}. Its purpose is
 * only to hold specifications temporarily, so the specification can be stored in the operation (via
 * {@link TypedOperation#setExecutableSpecification}). Once all operations have been created (and
 * specifications stored in them), the SpecificationCollection is discarded.
 *
 * <p>The {@link SpecificationCollection} should be constructed from the specification input before
 * the {@link randoop.reflection.OperationModel} is created.
 *
 * <p>This class stores the {@link OperationSpecification} objects, and only constructs the
 * corresponding {@link ExecutableSpecification} on demand. This lazy strategy avoids building
 * condition methods for specifications that are not used.
 */
@MustCall("close") public class SpecificationCollection implements Closeable {

  /** Map from method or constructor to the corresponding {@link OperationSpecification}. */
  private final Map<AccessibleObject, OperationSpecification> specificationMap;

  /**
   * Given a method signature, what methods (that have specifications) have that signature? Does not
   * contain constructors. This map is used to determine overriding relationships in {@code
   * overridden}.
   */
  private final MultiMap<OperationSignature, Method> signatureToMethods;

  /** Map from reflection object to all the methods it overrides (that have a specification). */
  private final Map<AccessibleObject, Set<Method>> overridden;

  /** Compiler for creating conditionMethods. */
  @SuppressWarnings("PMD.ModifierOrder") // `@Owning` isn't a type annotation, but should be.
  private final @Owning SequenceCompiler compiler;

  /**
   * Creates a {@link SpecificationCollection} for the given specification map.
   *
   * <p>This constructor is used internally. It is only accessible (package-protected) to allow
   * testing. Clients should use {@link #create(List)} instead.
   *
   * @param specificationMap the map from method or constructor to {@link OperationSpecification}
   * @param signatureToMethods the multimap from a signature to methods with the signature
   * @param overridden the map from a method to methods that it overrides and that have a
   *     specification
   */
  /*package*/ SpecificationCollection(
      Map<AccessibleObject, OperationSpecification> specificationMap,
      MultiMap<OperationSignature, Method> signatureToMethods,
      Map<AccessibleObject, Set<Method>> overridden) {
    this.specificationMap = specificationMap;
    this.signatureToMethods = signatureToMethods;
    this.overridden = overridden;
    this.getExecutableSpecificationCache = new HashMap<>();
    this.compiler = new SequenceCompiler();
  }

  /**
   * Creates a {@link SpecificationCollection} from a list of user-supplied JSON specification
   * files.
   *
   * @param specificationFiles files containing serialized specifications, or null
   * @return the {@link SpecificationCollection} built from the serialized {@link
   *     OperationSpecification} objects, or null if the argument is null
   * @throws RandoopSpecificationError if a specification file is malformed
   */
  public static @Nullable SpecificationCollection create(@Nullable List<Path> specificationFiles)
      throws RandoopSpecificationError {
    return create(specificationFiles, Collections.emptyList());
  }

  /**
   * Creates a {@link SpecificationCollection} from JSON specification files. If both a
   * user-supplied file and a built-in file specify an operation, the user-supplied specification is
   * used.
   *
   * <p>A user cannot correct a built-in specification, and the running JDK might lack an operation
   * that a built-in specification describes. Therefore, Randoop ignores (and logs) a built-in
   * specification whose operation does not exist, and a built-in expression that does not compile
   * or whose evaluation throws an exception. For a user-supplied specification, each of these is an
   * error.
   *
   * @param specificationFiles user-supplied files containing serialized specifications, or null
   * @param builtInSpecificationFiles files containing the serialized specifications that are built
   *     into Randoop
   * @return the {@link SpecificationCollection} built from the serialized {@link
   *     OperationSpecification} objects, or null if {@code specificationFiles} is null and {@code
   *     builtInSpecificationFiles} is empty
   * @throws RandoopSpecificationError if a specification file is malformed
   */
  public static @Nullable SpecificationCollection create(
      @Nullable List<Path> specificationFiles, List<Path> builtInSpecificationFiles)
      throws RandoopSpecificationError {
    if (specificationFiles == null && builtInSpecificationFiles.isEmpty()) {
      return null;
    }
    MultiMap<OperationSignature, Method> signatureToMethods = new MultiMap<>();
    Map<AccessibleObject, OperationSpecification> specificationMap = new LinkedHashMap<>();
    // Read the built-in files first, because a later specification of an operation replaces an
    // earlier one.
    for (Path specificationFile : builtInSpecificationFiles) {
      readSpecificationFile(specificationFile, true, specificationMap, signatureToMethods);
    }
    if (specificationFiles != null) {
      for (Path specificationFile : specificationFiles) {
        readSpecificationFile(specificationFile, false, specificationMap, signatureToMethods);
      }
    }
    Map<AccessibleObject, Set<Method>> overridden = buildOverridingMap(signatureToMethods);
    return new SpecificationCollection(specificationMap, signatureToMethods, overridden);
  }

  /** Releases any system resources used by this. */
  @EnsuresCalledMethods(value = "compiler", methods = "close")
  @Override
  public void close() {
    try {
      compiler.close();
    } catch (IOException e) {
      throw new RandoopBug(e);
    }
  }

  /**
   * Constructs a map between reflection objects representing override relationships among methods.
   *
   * @param signatureToMethods the map from a {@link OperationSignature} to methods with that
   *     signature
   * @return the map from an {@code AccessibleObject} to methods that it overrides
   */
  private static Map<AccessibleObject, Set<Method>> buildOverridingMap(
      MultiMap<OperationSignature, Method> signatureToMethods) {
    Map<AccessibleObject, Set<Method>> overridden = new HashMap<>();
    for (OperationSignature signature : signatureToMethods.keySet()) {
      // This lookup is required because MultiMap does not have an entrySet() method.
      Set<Method> methods = signatureToMethods.getValues(signature);
      for (Method method : methods) {
        Class<?> declaringClass = method.getDeclaringClass();
        Set<Method> parents = findOverridden(declaringClass, methods);
        overridden.put(method, parents);
      }
    }
    return overridden;
  }

  /**
   * Finds the methods in {@code methods} that are declared in a supertype of {@code classType}.
   *
   * <p>This should be called only by {@link #buildOverridingMap}.
   *
   * @param classType the class whose supertypes are searched
   * @param methods the set of methods
   * @return the elements of {@code methods} that are declared in a strict supertype of {@code
   *     classType}
   */
  private static Set<Method> findOverridden(Class<?> classType, Set<Method> methods) {
    Set<Method> parents = new HashSet<>();
    for (Method method : methods) {
      Class<?> declaringClass = method.getDeclaringClass();
      if (declaringClass != classType && declaringClass.isAssignableFrom(classType)) {
        parents.add(method);
      }
    }
    return parents;
  }

  /**
   * Returns the {@code java.lang.reflect.AccessibleObject} for the {@link OperationSignature}.
   *
   * @param operation the {@link OperationSignature}
   * @return the {@code java.lang.reflect.AccessibleObject} for {@code operation}
   * @throws RandoopSpecificationError if the operation's class or signature cannot be loaded
   */
  private static AccessibleObject getAccessibleObject(OperationSignature operation)
      throws RandoopSpecificationError {
    if (operation.isValid()) {
      List<@ClassGetName String> paramTypeNames = operation.getParameterTypeNames();
      Class<?>[] argTypes = new Class<?>[paramTypeNames.size()];
      for (int i = 0; i < argTypes.length; i++) {
        String typeName = paramTypeNames.get(i);
        try {
          argTypes[i] = getTypeForName(typeName);
        } catch (ClassNotFoundException | LinkageError e) {
          throw new RandoopSpecificationError(
              "Could not load parameter type #"
                  + i
                  + " "
                  + typeName
                  + " in specification operation: "
                  + operation,
              e);
        }
      }
      String classname = operation.getClassname();
      Class<?> declaringClass;
      try {
        declaringClass = getTypeForName(classname);
      } catch (ClassNotFoundException | LinkageError e) {
        throw new RandoopSpecificationError(
            "Could not load declaring class "
                + classname
                + " in specification operation: "
                + operation,
            e);
      }
      if (operation.isConstructor()) {
        try {
          return declaringClass.getDeclaredConstructor(argTypes);
        } catch (NoSuchMethodException | SecurityException | LinkageError e) {
          StringJoiner sj = new StringJoiner(System.lineSeparator());
          sj.add("Could not load constructor in specification operation: " + operation);
          sj.add("The constructors are:");
          for (Constructor<?> c : declaringClass.getDeclaredConstructors()) {
            sj.add("  " + c);
          }
          throw new RandoopSpecificationError(sj.toString(), e);
        }
      } else {
        try {
          return declaringClass.getDeclaredMethod(operation.getName(), argTypes);
        } catch (NoSuchMethodException | SecurityException | LinkageError e) {
          StringJoiner sj = new StringJoiner(System.lineSeparator());
          sj.add(
              "Could not load method "
                  + operation.getName()
                  + " in specification operation: "
                  + operation);
          sj.add("The methods are:");
          for (Method m : declaringClass.getDeclaredMethods()) {
            sj.add("  " + m);
          }
          throw new RandoopSpecificationError(sj.toString(), e);
        }
      }
    }
    return null;
  }

  /**
   * Returns the type with the given name. Does not initialize the type, because most specifications
   * are not used, and initializing hundreds of JDK classes is slow and can have side effects.
   *
   * @param typeName the name of a primitive type, class, or array type
   * @return the type named {@code typeName}
   * @throws ClassNotFoundException if there is no type named {@code typeName}
   */
  private static Class<?> getTypeForName(@ClassGetName String typeName)
      throws ClassNotFoundException {
    Class<?> primitiveType = PrimitiveTypes.classForName(typeName);
    if (primitiveType != null) {
      return primitiveType;
    }
    return Class.forName(typeName, false, SpecificationCollection.class.getClassLoader());
  }

  // Can't store an object of type {@code Type}, because the
  /** The type of {@code List<OperationSpecification>>}. */
  private static TypeToken<List<OperationSpecification>> LIST_OF_OS_TYPE_TOKEN =
      new TypeToken<List<OperationSpecification>>() {};

  /**
   * Reads {@link OperationSpecification} objects from the given file, and adds them to {@code
   * specificationMap} and {@code signatureToMethods}, which are modified by side effect.
   *
   * @param specificationFile the JSON file of {@link OperationSpecification} objects
   * @param isBuiltIn true if the file is built into Randoop; if so, this method ignores each
   *     specification whose operation does not exist
   * @param specificationMap side-effected by this method
   * @param signatureToMethods side-effected by this method
   * @throws RandoopSpecificationError if the file is malformed
   */
  @SuppressWarnings({
    "unchecked",
    "PMD.ExceptionAsFlowControl" // call `e.setFile()`
  })
  private static void readSpecificationFile(
      Path specificationFile,
      boolean isBuiltIn,
      Map<AccessibleObject, OperationSpecification> specificationMap,
      MultiMap<OperationSignature, Method> signatureToMethods)
      throws RandoopSpecificationError {
    if (specificationFile.toString().toLowerCase(Locale.getDefault()).endsWith(".zip")) {
      readSpecificationZipFile(specificationFile, isBuiltIn, specificationMap, signatureToMethods);
      return;
    }

    Gson gson = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    try (BufferedReader reader = Files.newBufferedReader(specificationFile, UTF_8)) {
      List<OperationSpecification> specificationList =
          gson.fromJson(reader, LIST_OF_OS_TYPE_TOKEN.getType());

      for (OperationSpecification specification : specificationList) {
        OperationSignature operation = specification.getOperation();

        // Check for bad input
        if (operation == null) {
          throw new RandoopSpecificationError(
              "operation is null for specification " + specification);
        }
        String duplicateName = specification.getIdentifiers().duplicateName();
        if (duplicateName != null) {
          throw new RandoopSpecificationError(
              "Duplicate name \"" + duplicateName + "\" in specification: " + specification);
        }
        int numNames = specification.getIdentifiers().getParameterNames().size();
        int numTypes = operation.getParameterTypeNames().size();
        if (numNames != numTypes) {
          throw new RandoopSpecificationError(
              String.format(
                  "Mismatch between %s and %s in specification: %s",
                  StringsPlume.nPlural(numNames, "parameter name"),
                  StringsPlume.nPlural(numTypes, "parameter type"),
                  specification));
        }

        AccessibleObject accessibleObject;
        try {
          accessibleObject = getAccessibleObject(operation);
        } catch (RandoopSpecificationError e) {
          if (isBuiltIn) {
            Log.logPrintf("Ignoring built-in specification: %s%n", e.getMessage());
            continue;
          }
          throw e;
        }
        if (isBuiltIn) {
          specification.setBuiltIn();
        }
        specificationMap.put(accessibleObject, specification);
        if (accessibleObject instanceof Method) {
          OperationSignature signature = OperationSignature.of(accessibleObject);
          signatureToMethods.add(signature, (Method) accessibleObject);
        }
      }
    } catch (IOException e) {
      throw new RandoopSpecificationError(
          "Unable to read specification file " + Util.pathAndAbsolute(specificationFile), e);
    } catch (RandoopSpecificationError e) {
      e.setFile(specificationFile);
      throw e;
    } catch (RuntimeException | LinkageError e) {
      System.out.println("Bad specification file:");
      e.printStackTrace(System.out);
      throw new RandoopSpecificationError("Bad specification file " + specificationFile, e);
    }
  }

  /**
   * Reads {@link OperationSpecification} objects from all the subfiles of the given zip file, and
   * adds them to {@code specificationMap} and {@code signatureToMethods}, which are modified by
   * side effect.
   *
   * @param specificationZipFile a zip file containing files that contain {@link
   *     OperationSpecification} objects
   * @param isBuiltIn true if the zip file is built into Randoop
   * @param specificationMap side-effected by this method
   * @param signatureToMethods side-effected by this method
   * @throws RandoopSpecificationError if a subfile of the zip file is malformed
   */
  @SuppressWarnings("PMD.UseDiamondOperator") // Java can't infer SimpleFileVisitor<Path>.
  private static void readSpecificationZipFile(
      Path specificationZipFile,
      final boolean isBuiltIn,
      final Map<AccessibleObject, OperationSpecification> specificationMap,
      final MultiMap<OperationSignature, Method> signatureToMethods)
      throws RandoopSpecificationError {
    Map<String, ?> myEmptyMap = Collections.emptyMap();
    URI uri = URI.create("jar:" + specificationZipFile.toUri().toString());
    // A file visitor cannot throw RandoopSpecificationError, so the visitor stores the first error
    // here and terminates the walk; this method throws the error after the walk.
    RandoopSpecificationError[] specificationError = new RandoopSpecificationError[1];
    try (FileSystem zipFS = FileSystems.newFileSystem(uri, myEmptyMap)) {
      for (Path root : zipFS.getRootDirectories()) {
        Files.walkFileTree(
            root,
            new SimpleFileVisitor<Path>() {
              @Override
              public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
                  throws IOException {
                // You can do anything you want with the path here
                try {
                  readSpecificationFile(file, isBuiltIn, specificationMap, signatureToMethods);
                } catch (RandoopSpecificationError e) {
                  specificationError[0] = e;
                  return FileVisitResult.TERMINATE;
                }
                return FileVisitResult.CONTINUE;
              }

              @Override
              public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs)
                  throws IOException {
                if (dir.endsWith("__MACOSX")) {
                  return FileVisitResult.SKIP_SUBTREE;
                }
                return super.preVisitDirectory(dir, attrs);
              }
            });
        if (specificationError[0] != null) {
          break;
        }
      }
    } catch (IOException e) {
      throw new RandoopSpecificationError(
          "Unable to read specification file " + Util.pathAndAbsolute(specificationZipFile), e);
    }
    if (specificationError[0] != null) {
      throw specificationError[0];
    }
  }

  /** Cache for {@link #getExecutableSpecification}. */
  private final Map<AccessibleObject, ExecutableSpecification> getExecutableSpecificationCache;

  /**
   * Creates an {@link ExecutableSpecification} object for the given constructor or method, from its
   * specifications in this object.
   *
   * <p>The translation makes the following conversions:
   *
   * <ul>
   *   <li>{@link randoop.condition.specification.Precondition} to {@link
   *       randoop.condition.ExecutableBooleanExpression}
   *   <li>{@link randoop.condition.specification.Postcondition} to {@link
   *       randoop.condition.GuardPropertyPair}
   *   <li>{@link randoop.condition.specification.ThrowsCondition} to {@link
   *       randoop.condition.GuardThrowsPair}
   * </ul>
   *
   * @param executable the reflection object for a constructor or method
   * @return the {@link ExecutableSpecification} for the specifications of the given method or
   *     constructor
   * @throws RandoopSpecificationError if an expression in the specification does not compile
   */
  public ExecutableSpecification getExecutableSpecification(Executable executable)
      throws RandoopSpecificationError {

    // Check if executable already has an ExecutableSpecification object
    ExecutableSpecification execSpec = getExecutableSpecificationCache.get(executable);
    if (execSpec != null) {
      return execSpec;
    }

    // Otherwise, build a new one.
    OperationSpecification specification = specificationMap.get(executable);
    if (specification == null) {
      execSpec = new ExecutableSpecification();
    } else {
      execSpec =
          SpecificationTranslator.createExecutableSpecification(
              executable, specification, compiler);
    }

    if (executable instanceof Method) {
      Method method = (Method) executable;
      Set<Method> parents = overridden.get(executable);
      // Parents is null in some tests.  Is it ever null other than that?
      if (parents == null) {
        Set<Method> sigSet = signatureToMethods.getValues(OperationSignature.of(method));
        if (sigSet != null) {
          // Todo: why isn't this added to the `parents` map?
          parents = findOverridden(method.getDeclaringClass(), sigSet);
        }
      }
      if (parents == null) {
        throw new Error("parents = null (test #2) for " + executable);
      }
      if (parents != null) {
        for (Method parent : parents) {
          ExecutableSpecification parentExecSpec = getExecutableSpecification(parent);
          execSpec.addParent(parentExecSpec);
        }
      }
    }

    getExecutableSpecificationCache.put(executable, execSpec);
    return execSpec;
  }
}
