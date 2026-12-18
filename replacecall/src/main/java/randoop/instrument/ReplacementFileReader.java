package randoop.instrument;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.lang.instrument.IllegalClassFormatException;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.bcel.classfile.ClassParser;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.generic.ObjectType;
import org.apache.bcel.generic.Type;
import org.checkerframework.checker.mustcall.qual.Owning;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.regex.qual.Regex;
import org.checkerframework.checker.signature.qual.BinaryName;
import org.checkerframework.checker.signature.qual.DotSeparatedIdentifiers;
import org.plumelib.reflection.Signatures;
import org.plumelib.util.StringsPlume;

/**
 * Provides the methods {@link #readReplacements(Reader, String)}, {@link #readReplacements(Path)},
 * and {@link #readUserReplacements(Path)} that read a replacecall agent replacement file and
 * populate the method replacement map used by the agent. See the <a
 * href="https://randoop.github.io/randoop/manual/index.html#replacecall">replacecall user
 * documentation</a> for the file format.
 */
public final class ReplacementFileReader {

  /** Regex for Java identifiers. */
  public static final String ID_STRING = "\\p{javaJavaIdentifierStart}\\p{javaJavaIdentifierPart}*";

  /**
   * Regex to match a sequence of identifiers separated by periods. Corresponds to package names,
   * fully-qualified classnames, or method names with fully-qualified classname.
   */
  public static final String DOT_DELIMITED_IDS = ID_STRING + "(?:\\." + ID_STRING + ")*";

  /**
   * Naive regex to match a method signature consisting of a fully-qualified method name followed by
   * anything in parentheses. The method name is expected to be fully-qualified and the parentheses
   * are expected to contain argument types, but the pattern permits anything other than whitespace
   * and parentheses before the parentheses (optionally followed by whitespace), and anything other
   * than a closing parenthesis within them. {@link MethodSignature#of(String)} validates the
   * signature.
   *
   * <p>The original method may be a constructor, written as {@code classname.<init>(...)} or as
   * {@code classname(...)}. A replacement is always a static method, but the pattern permits the
   * {@code <init>} notation in the replacement signature too, so that {@link #addMethodReplacement}
   * reports a precise error instead of a format error.
   */
  private static final String SIGNATURE_STRING = "[^\\s()]+\\s*\\([^)]*\\)";

  /**
   * Unanchored pattern to match method replacements consisting of a pair of signatures. Uses the
   * naive signature pattern separated by one or more spaces or tabs. Can be used to decide whether
   * a replacement file line indicates a method replacement. Groups 1 and 2 correspond to each of
   * the signature strings. (Use with {@code matches}.)
   */
  private static final @Regex(2) Pattern SIGNATURE_LINE =
      Pattern.compile("(" + SIGNATURE_STRING + ")[ \\t]+(" + SIGNATURE_STRING + ")");

  /**
   * The text that follows an original method signature, in a user replacement file, to disable the
   * default replacement of the method.
   */
  /*package*/ static final String DO_NOT_REPLACE = "DO-NOT-REPLACE";

  /**
   * Matches a line that disables the default replacement of a method: the naive signature pattern
   * followed by one or more spaces or tabs and {@link #DO_NOT_REPLACE}. Group 1 is the signature.
   * (Use with {@code matches}.)
   */
  private static final @Regex(1) Pattern DO_NOT_REPLACE_LINE =
      Pattern.compile("(" + SIGNATURE_STRING + ")[ \\t]+" + DO_NOT_REPLACE);

  /**
   * Pattern to match class or package replacements consisting of a pair of class or package name
   * signatures. Group 1 is the package name, and group 2 is the class name.
   */
  private static final @Regex(2) Pattern PACKAGE_OR_CLASS_LINE =
      Pattern.compile("(" + DOT_DELIMITED_IDS + ")[ \\t]+" + "(" + DOT_DELIMITED_IDS + ")");

  /** Do not instantiate. */
  private ReplacementFileReader() {
    throw new UnsupportedOperationException("Do not instantiate");
  }

  /**
   * Reads the given replacement file specifying method calls that should be replaced by other
   * method calls. See the <a
   * href="https://randoop.github.io/randoop/manual/index.html#replacecall">replacecall user
   * documentation</a> for the file format.
   *
   * @param replacementFile the file with method substitutions
   * @return the method replacement map constructed from the file
   * @throws IOException if there is an error reading the file
   * @throws ReplacementFileException if there is an error in the replacement file
   * @see #readReplacements(Reader, String)
   */
  /*package*/ static Map<MethodSignature, MethodSignature> readReplacements(Path replacementFile)
      throws IOException, ReplacementFileException {
    try (Reader replacementReader =
        Files.newBufferedReader(replacementFile, StandardCharsets.UTF_8)) {
      return readReplacements(replacementReader, replacementFile.toString());
    }
  }

  /**
   * Reads the replacement file specifying method calls that should be replaced by other method
   * calls. See the <a
   * href="https://randoop.github.io/randoop/manual/index.html#replacecall">replacecall user
   * documentation</a> for the file format.
   *
   * @param in the {@code Reader} for the replacement file
   * @param filename the name of the file read by {@code in}, used for error reporting
   * @return the method replacement map constructed from the file
   * @throws IOException if there is an error while reading the file
   * @throws ReplacementFileException if there is an error in the replacement file
   */
  /*package*/
  static Map<MethodSignature, MethodSignature> readReplacements(@Owning Reader in, String filename)
      throws ReplacementFileException, IOException {
    Map<MethodSignature, MethodSignature> replacementMap = new HashMap<>();
    readReplacements(in, filename, replacementMap, null);
    return replacementMap;
  }

  /**
   * Reads a user replacement file, which can also disable default replacements. See the <a
   * href="https://randoop.github.io/randoop/manual/index.html#replacecall">replacecall user
   * documentation</a> for the file format.
   *
   * @param replacementFile a user replacement file
   * @return the replacements that {@code replacementFile} specifies, and the original methods whose
   *     default replacements it disables
   * @throws IOException if there is an error reading the file
   * @throws ReplacementFileException if there is an error in the replacement file
   */
  /*package*/ static UserReplacements readUserReplacements(Path replacementFile)
      throws IOException, ReplacementFileException {
    Map<MethodSignature, MethodSignature> replacementMap = new HashMap<>();
    Set<MethodSignature> unreplaced = new LinkedHashSet<>();
    try (Reader replacementReader =
        Files.newBufferedReader(replacementFile, StandardCharsets.UTF_8)) {
      readReplacements(replacementReader, replacementFile.toString(), replacementMap, unreplaced);
    }
    return new UserReplacements(replacementMap, unreplaced);
  }

  /**
   * Reads a replacement file. Adds each replacement to {@code replacementMap}, and adds each
   * original method that a {@link #DO_NOT_REPLACE} line names to {@code unreplaced}.
   *
   * @param in the {@code Reader} for the replacement file
   * @param filename the name of the file read by {@code in}; used for diagnostics
   * @param replacementMap the map to which to add the replacements; is side-effected
   * @param unreplaced the set to which to add the original methods whose default replacements the
   *     file disables, or null if the file is not permitted to disable default replacements; is
   *     side-effected
   * @throws IOException if there is an error while reading the file
   * @throws ReplacementFileException if there is an error in the replacement file, including a
   *     {@link #DO_NOT_REPLACE} line when {@code unreplaced} is null, or a method that the file
   *     both replaces and does not replace
   */
  @SuppressWarnings("nullness:argument") // https://tinyurl.com/cfissue/4006
  private static void readReplacements(
      @Owning Reader in,
      String filename,
      Map<MethodSignature, MethodSignature> replacementMap,
      @Nullable Set<MethodSignature> unreplaced)
      throws ReplacementFileException, IOException {
    EntryFileReader.<ReplacementFileException>forEachEntry(
        in,
        filename,
        (String line, int lineNumber) -> {
          Matcher doNotReplaceLineMatcher = DO_NOT_REPLACE_LINE.matcher(line);
          if (doNotReplaceLineMatcher.matches()) {
            if (unreplaced == null) {
              String msg = DO_NOT_REPLACE + " is permitted only in a user replacement file";
              throw new ReplacementFileException(msg, filename, lineNumber, line);
            }
            MethodSignature original;
            try {
              original = resolveOriginal(doNotReplaceLineMatcher.group(1));
            } catch (ReplacementException e) {
              throw new ReplacementFileException(e, filename, lineNumber, line);
            } catch (ClassNotFoundException
                | IllegalClassFormatException
                | NoSuchMethodException e) {
              throw new ReplacementFileException(
                  new ReplacementException("Bad original method", e), filename, lineNumber, line);
            }
            if (!unreplaced.add(original)) {
              String msg = String.format("Duplicate %s for %s", DO_NOT_REPLACE, original);
              throw new ReplacementFileException(msg, filename, lineNumber, line);
            }
          } else {
            readReplacementLine(line, lineNumber, filename, replacementMap);
          }
          if (unreplaced != null) {
            for (MethodSignature original : unreplaced) {
              MethodSignature replacement = replacementMap.get(original);
              if (replacement != null) {
                String msg =
                    String.format(
                        "Method %s has both replacement %s and %s",
                        original, replacement, DO_NOT_REPLACE);
                throw new ReplacementFileException(msg, filename, lineNumber, line);
              }
            }
          }
        });
  }

  /**
   * Adds to {@code replacementMap} the replacements that one line of a replacement file specifies.
   * The line gives two method signatures, two class names, or two package names.
   *
   * @param line a line of a replacement file, without its comment
   * @param lineNumber the line number of {@code line}; used for diagnostics
   * @param filename the name of the replacement file; used for diagnostics
   * @param replacementMap the map to which to add the replacements; is side-effected
   * @throws ReplacementFileException if the line is badly formed or a replacement is not valid
   */
  @SuppressWarnings("nullness:argument") // https://tinyurl.com/cfissue/4006
  private static void readReplacementLine(
      String line,
      int lineNumber,
      String filename,
      Map<MethodSignature, MethodSignature> replacementMap)
      throws ReplacementFileException {
    Matcher signatureLineMatcher = SIGNATURE_LINE.matcher(line);
    if (signatureLineMatcher.matches()) {
      try {
        addMethodReplacement(
            replacementMap, signatureLineMatcher.group(1), signatureLineMatcher.group(2));
      } catch (ReplacementException e) {
        throw new ReplacementFileException(e, filename, lineNumber, line);
      }
    } else {
      Matcher packageOrClassLineMatcher = PACKAGE_OR_CLASS_LINE.matcher(line);
      if (packageOrClassLineMatcher.matches()) {
        try {
          @SuppressWarnings("signature:assignment") // regex match enforces
          @DotSeparatedIdentifiers String original = packageOrClassLineMatcher.group(1);
          @SuppressWarnings("signature:assignment") // regex match enforces
          @DotSeparatedIdentifiers String replacement = packageOrClassLineMatcher.group(2);
          addReplacementsForClassOrPackage(replacementMap, original, replacement);
        } catch (ReplacementException
            | IOException
            | ClassNotFoundException
            | NoClassDefFoundError e) {
          throw new ReplacementFileException(e, filename, lineNumber, line);
        }
      } else {
        String msg = "Error in replacement file: bad format";
        throw new ReplacementFileException(msg, filename, lineNumber, line);
      }
    }
  }

  /**
   * Adds a method replacement described by a pair of method signatures to the replacement map.
   * Verifies that both signatures are well-formed and correspond to a method that exists, and that
   * the replacement method can replace the original method, as described in {@link
   * #addReplacement}.
   *
   * <p>See {@link MethodSignature#of(String)} for the expected format of a method signature. In
   * addition, the original signature may be a constructor written as {@code
   * package-name.classname(argument-list)} (see {@link #resolveOriginal}).
   *
   * @param replacementMap the map from a method to a replacement method
   * @param originalSignature the signature of the method to be replaced
   * @param replacementSignature the signature of the replacement method
   * @throws ReplacementException if either signature is badly-formed or its method cannot be found,
   *     or if the replacement method cannot replace the original method
   */
  private static void addMethodReplacement(
      Map<MethodSignature, MethodSignature> replacementMap,
      String originalSignature,
      String replacementSignature)
      throws ReplacementException {

    MethodSignature original;
    try {
      original = resolveOriginal(originalSignature);
    } catch (ClassNotFoundException | IllegalClassFormatException | NoSuchMethodException e) {
      throw new ReplacementException("Bad original method", e);
    }
    MethodSignature replacement = parseExistingMethod(replacementSignature, "replacement");
    addReplacement(replacementMap, original, replacement);
  }

  /**
   * Returns the signature of the method or constructor that the given original signature denotes.
   *
   * <p>A signature such as {@code pkg.C(int)} has two interpretations: method {@code C} of class
   * {@code pkg}, or a constructor of class {@code pkg.C}. This uses the method interpretation if
   * that method exists, and otherwise uses the constructor interpretation if class {@code pkg.C}
   * exists. If class {@code pkg} is unreadable, this uses the constructor interpretation if that
   * constructor exists, and otherwise reports that class {@code pkg} is unreadable, along with why
   * the constructor interpretation failed. A signature such as {@code C(int)}, with no period
   * before the parenthesis, denotes a constructor of class {@code C} in the unnamed package.
   *
   * <p>A nested class may be written with "." instead of "$"; see {@link #resolveClassname}.
   *
   * @param signatureString the original signature, as written in a replacement file
   * @return the signature of the method or constructor that {@code signatureString} denotes, which
   *     exists
   * @throws ReplacementException if the signature is badly-formed
   * @throws ClassNotFoundException if no interpretation of the signature names an existing class,
   *     or if a superclass that is searched is not on the classpath
   * @throws IllegalClassFormatException if a class cannot be read
   * @throws NoSuchMethodException if the method or constructor does not exist
   */
  @SuppressWarnings("PMD.AvoidInstanceofChecksInCatchClause") // one handler for several exceptions
  private static MethodSignature resolveOriginal(String signatureString)
      throws ReplacementException,
          ClassNotFoundException,
          IllegalClassFormatException,
          NoSuchMethodException {
    String fullSignatureString = signatureString;
    int parenPos = signatureString.indexOf('(');
    if (parenPos > 0 && signatureString.lastIndexOf('.', parenPos) == -1) {
      // A constructor of a class in the unnamed package.
      fullSignatureString =
          signatureString.substring(0, parenPos) + ".<init>" + signatureString.substring(parenPos);
    }
    MethodSignature parsedSignature;
    try {
      parsedSignature = MethodSignature.of(fullSignatureString);
    } catch (IllegalArgumentException e) {
      throw new ReplacementException("Bad original signature", e);
    }
    MethodSignature signature;
    try {
      signature = parsedSignature.resolveNestedClassnames();
    } catch (IllegalClassFormatException e) {
      // A class is unreadable.  The code below reports that, or uses the constructor
      // interpretation if the method interpretation's class is the unreadable one.
      signature = parsedSignature;
    }

    if (signature.isConstructor()) {
      signature.toMethod();
      return signature;
    }

    // The constructor interpretation is resolved only after the method interpretation fails, so
    // that an unreadable class in an unused constructor interpretation cannot prevent a method
    // match.
    MethodSignature unresolvedConstructor = signature.toConstructorSignature();
    // Mention the constructor interpretation only if the name looks like a class name.
    boolean mentionConstructor = Character.isUpperCase(signature.getName().charAt(0));
    boolean methodClassExists;
    try {
      methodClassExists = classExists(signature.getClassname());
    } catch (IllegalClassFormatException e) {
      // The method interpretation's class is unreadable; try the constructor interpretation.
      MethodSignature constructor;
      boolean constructorClassExists;
      try {
        constructor = unresolvedConstructor.resolveNestedClassnames();
        constructorClassExists = classExists(constructor.getClassname());
      } catch (IllegalClassFormatException e2) {
        e.addSuppressed(e2);
        throw e;
      }
      if (!constructorClassExists) {
        if (mentionConstructor) {
          e.addSuppressed(
              new ClassNotFoundException(
                  String.format(
                      "Class %s not found, for a constructor", constructor.getClassname())));
        }
        throw e;
      }
      try {
        constructor.toMethod();
      } catch (NoSuchMethodException | ClassNotFoundException | IllegalClassFormatException e2) {
        e.addSuppressed(e2);
        throw e;
      }
      return constructor;
    }
    if (methodClassExists) {
      try {
        signature.toMethod();
        return signature;
      } catch (NoSuchMethodException | ClassNotFoundException | IllegalClassFormatException e) {
        // The method lookup searches superclasses, which might be missing or unreadable.
        MethodSignature constructor;
        try {
          constructor = unresolvedConstructor.resolveNestedClassnames();
        } catch (IllegalClassFormatException e2) {
          e.addSuppressed(e2);
          throw e;
        }
        if (!classExists(constructor.getClassname())) {
          if (!mentionConstructor || !(e instanceof NoSuchMethodException)) {
            throw e;
          }
          NoSuchMethodException withConstructor =
              new NoSuchMethodException(
                  String.format(
                      "Method %s not found in class %s (nor class %s, for a constructor)",
                      signature.getName(), signature.getClassname(), constructor.getClassname()));
          withConstructor.initCause(e);
          throw withConstructor;
        }
        constructor.toMethod();
        return constructor;
      }
    }

    MethodSignature constructor = unresolvedConstructor.resolveNestedClassnames();
    if (!classExists(constructor.getClassname())) {
      if (mentionConstructor) {
        throw new ClassNotFoundException(
            String.format(
                "Class %s not found (nor class %s, for a constructor)",
                signature.getClassname(), constructor.getClassname()));
      }
      throw new ClassNotFoundException("Class " + signature.getClassname() + " not found");
    }

    constructor.toMethod();
    return constructor;
  }

  /**
   * Returns true if the given class is on the classpath.
   *
   * @param classname a class name
   * @return true if the class is on the classpath
   * @throws IllegalClassFormatException if the class is on the classpath but cannot be read
   */
  private static boolean classExists(String classname) throws IllegalClassFormatException {
    return readJavaClass(classname) != null;
  }

  /**
   * Returns the binary name of the class that the given class name denotes, or null if the class
   * name denotes no class on the classpath. As in a Randoop fully-qualified signature, a nested
   * class may be written with "." instead of "$"; for example, {@code java.util.Map.Entry} denotes
   * {@code java.util.Map$Entry}.
   *
   * @param classname a class name, possibly with "." in place of "$"
   * @return the binary name of the class that {@code classname} denotes, or null if there is none
   * @throws IllegalClassFormatException if a class is on the classpath but cannot be read
   */
  static @Nullable @BinaryName String resolveClassname(String classname)
      throws IllegalClassFormatException {
    String candidate = classname;
    while (!classExists(candidate)) {
      int dotPos = candidate.lastIndexOf('.');
      if (dotPos == -1) {
        return null;
      }
      candidate = candidate.substring(0, dotPos) + "$" + candidate.substring(dotPos + 1);
    }
    @SuppressWarnings("signature:assignment") // names a class on the classpath
    @BinaryName String result = candidate;
    return result;
  }

  /**
   * Checks that a replacement method can be called, via {@code invokestatic}, from a class in any
   * package.
   *
   * @param replacementClass the class named in the replacement's signature
   * @param replacementMethod the replacement method
   * @param replacement the signature of the replacement method
   * @throws ReplacementException if the replacement method is not public and static, or if the
   *     replacement class is not public or is an interface
   */
  private static void checkReplacementIsCallable(
      JavaClass replacementClass, Method replacementMethod, MethodSignature replacement)
      throws ReplacementException {
    if (!replacementMethod.isPublic() || !replacementMethod.isStatic()) {
      throw new ReplacementException(
          "Replacement method must be public and static: " + replacement);
    }
    if (!replacementClass.isPublic()) {
      throw new ReplacementException(
          "Replacement class must be public: " + replacementClass.getClassName());
    }
    // The transformer emits a Methodref, which cannot refer to an interface method.
    if (replacementClass.isInterface()) {
      throw new ReplacementException(
          "Replacement class must not be an interface: " + replacementClass.getClassName());
    }
  }

  /**
   * Parses a method signature and verifies that the method exists.
   *
   * <p>See {@link MethodSignature#of(String)} for the expected format of a method signature. A
   * nested class may be written with "." instead of "$"; see {@link #resolveClassname}.
   *
   * @param signature the method signature
   * @param role the role of the method in a replacement, such as "original" or "replacement"; used
   *     in error messages
   * @return the {@link MethodSignature} for {@code signature}
   * @throws ReplacementException if the signature is badly-formed or its method cannot be found
   */
  private static MethodSignature parseExistingMethod(String signature, String role)
      throws ReplacementException {
    MethodSignature parsed;
    try {
      parsed = MethodSignature.of(signature);
    } catch (IllegalArgumentException e) {
      throw new ReplacementException("Bad " + role + " signature", e);
    }
    MethodSignature result;
    // Call toMethod() instead of exists() to get more precise error messages.
    try {
      result = parsed.resolveNestedClassnames();
      result.toMethod();
    } catch (ClassNotFoundException | IllegalClassFormatException | NoSuchMethodException e) {
      throw new ReplacementException("Bad " + role + " method", e);
    }
    return result;
  }

  /**
   * Adds a method replacement for the method with the original signature with the replacement
   * method.
   *
   * <p>It is an error if a replacement already exists for the original signature, or if the
   * replacement method cannot replace the original method. The replacement method must be a public
   * static method of a public class that is not an interface, and its descriptor must be the one
   * that {@link CallReplacementTransformer#replacementDescriptor} computes for the original method.
   *
   * @param replacementMap the map from an original signature to a replacement signature
   * @param original the original signature, which denotes an existing method
   * @param replacement the replacement method signature, which denotes an existing method
   * @throws ReplacementException if a replacement already exists for {@code original}, or if {@code
   *     replacement} cannot replace {@code original}
   */
  private static void addReplacement(
      Map<MethodSignature, MethodSignature> replacementMap,
      MethodSignature original,
      MethodSignature replacement)
      throws ReplacementException {

    Method originalMethod;
    Method replacementMethod;
    try {
      originalMethod = original.toMethod();
      replacementMethod = replacement.toMethod();
    } catch (ClassNotFoundException | NoSuchMethodException | IllegalClassFormatException e) {
      throw new ReplacementException(e.getMessage(), e);
    }

    // The transformed code calls the replacement from arbitrary classes.
    JavaClass replacementClass = getJavaClassFromClassname(replacement.getClassname());
    if (replacementClass == null) {
      throw new ReplacementException("Replacement class not found: " + replacement.getClassname());
    }
    checkReplacementIsCallable(replacementClass, replacementMethod, replacement);

    @SuppressWarnings("signature:assignment") // toMethod() found the class by this name
    @BinaryName String originalClassname = original.getClassname();
    String expected =
        CallReplacementTransformer.replacementDescriptor(
            originalMethod.isStatic() ? null : new ObjectType(originalClassname),
            original.getName().equals("<init>"),
            originalMethod.getReturnType(),
            original.getParameterTypes());
    if (!replacementMethod.getSignature().equals(expected)) {
      throw new ReplacementException(
          String.format(
              "Replacement method %s %s must have signature %s %s(%s)",
              replacementMethod.getReturnType(),
              replacement,
              Type.getReturnType(expected),
              replacement.getName(),
              StringsPlume.join(", ", Type.getArgumentTypes(expected))));
    }

    // If there is already a replacement, do not overwrite it.
    if (replacementMap.get(original) != null) {
      String msg =
          String.format(
              "Method %s already has replacement %s, trying to add another %s",
              original, replacementMap.get(original), replacement);
      throw new ReplacementException(msg);
    }
    replacementMap.put(original, replacement);
  }

  /**
   * Adds the method replacements for the package or class replacement determined by the {@code
   * original} and {@code replacement} strings.
   *
   * <p>Behaves differently depending on whether the replacement corresponds to a class or a
   * package:
   *
   * <ul>
   *   <li>If the replacement is a class, then checks whether every method in the class has a
   *       corresponding method in the original class, and if so adds it to the {@code
   *       replacementMap}.
   *   <li>If the replacement is a package, then each class in the package is visited as described.
   * </ul>
   *
   * @param replacementMap the method replacement map to which new replacements are added
   * @param original the original package or class name
   * @param replacement the replacement package or class name
   * @throws ReplacementException if the replacement does not correspond to a package or class on
   *     the classpath
   * @throws IOException if there is an error while reading the file
   * @throws ClassNotFoundException if no class corresponding to the replacement is found
   */
  private static void addReplacementsForClassOrPackage(
      Map<MethodSignature, MethodSignature> replacementMap,
      @DotSeparatedIdentifiers String original,
      @DotSeparatedIdentifiers String replacement)
      throws ReplacementException, IOException, ClassNotFoundException {

    String replacementClassPath = replacement.replace('.', '/') + ".class";
    URL resource = ClassLoader.getSystemResource(replacementClassPath);

    // If the resource exists, then the replacement is a class.
    if (resource != null) {
      addReplacementsForClass(replacementMap, original, replacement);
    } else {
      // Otherwise, assume the replacement is a package.
      addReplacementsForPackage(replacementMap, original, replacement);
    }
  }

  /**
   * Adds method replacements determined by original and replacement class.
   *
   * <p>This is a wrapper around {@link #addReplacementsForClass(Map, String, String)}.
   *
   * @param replacementMap the replacement map to which new replacements are added
   * @param originalPackage the name of the package containing the original class
   * @param replacementPackage the name of the package containing the replacement class
   * @param classname the class's simple name
   */
  private static void addReplacementsForClass(
      Map<MethodSignature, MethodSignature> replacementMap,
      @DotSeparatedIdentifiers String originalPackage,
      @DotSeparatedIdentifiers String replacementPackage,
      @BinaryName String classname)
      throws ClassNotFoundException, ReplacementException {
    addReplacementsForClass(
        replacementMap,
        Signatures.addPackage(originalPackage, classname),
        Signatures.addPackage(replacementPackage, classname));
  }

  /**
   * Adds method replacements determined by original and replacement class.
   *
   * <p>For each non-private method in the replacement class, other than constructors and static
   * initializers, the method is checked to be callable as a replacement, and the original class is
   * checked for a corresponding method with the same return type. This original method may either
   * be non-static, where the receiver is translated to the first argument of the replacement, or be
   * static, having the same arguments as the replacement.
   *
   * <p>Note: This method will not overwrite an existing replacement method.
   *
   * @param replacementMap the replacement map to which new replacements are added
   * @param originalClassname the name of the original class
   * @param replacementClassname the name of the replacement class
   * @throws ClassNotFoundException if either the original or replacement class cannot be loaded
   * @throws ReplacementException if any of the following holds:
   *     <ul>
   *       <li>the replacement class cannot be found;
   *       <li>the replacement class has a non-private method (other than a constructor or static
   *           initializer), but the class is not public or is an interface;
   *       <li>such a method is not public and static;
   *       <li>such a method has no corresponding method in the original class; or
   *       <li>such a method's corresponding method has a different return type.
   *     </ul>
   */
  private static void addReplacementsForClass(
      Map<MethodSignature, MethodSignature> replacementMap,
      @BinaryName String originalClassname,
      @BinaryName String replacementClassname)
      throws ClassNotFoundException, ReplacementException {

    // Check that replacement class exists
    JavaClass replacementJC = getJavaClassFromClassname(replacementClassname);
    if (replacementJC == null) {
      throw new ReplacementException("Replacement class not found: " + replacementClassname);
    }

    for (Method m : replacementJC.getMethods()) {
      if (m.getName().equals("<init>") || m.getName().equals("<clinit>")) {
        // Do not replace the original class's initializers with the replacement class's.
        continue;
      }
      if (m.isPrivate()) {
        // A replacement class may have private helper methods; quietly ignore them.
        continue;
      }

      MethodSignature replacement = MethodSignature.of(replacementClassname, m);
      checkReplacementIsCallable(replacementJC, m, replacement);

      MethodSignature original = replacement.substituteClassname(originalClassname);
      if (isReplacedBy(original, true, m, replacement)) {
        addReplacement(replacementMap, original, replacement);
        continue;
      }

      // Check if the replacement might correspond to a non-static original
      if (replacement.getParameterTypes().length > 0
          && replacement.getParameterTypes()[0].equals(new ObjectType(originalClassname))) {
        original = original.removeFirstParameter();
        if (isReplacedBy(original, false, m, replacement)) {
          addReplacement(replacementMap, original, replacement);
          continue;
        }
      }

      String msg =
          String.format(
              "Replacement method %s has no matching original in %s%n",
              replacement, originalClassname);
      throw new ReplacementException(msg);
    }
  }

  /**
   * Returns true if the given original method exists. The caller has already checked that the
   * parameter types of the original correspond to those of the replacement.
   *
   * @param original a candidate original method
   * @param isStatic whether {@code original} must be static
   * @param replacementMethod the replacement method
   * @param replacement the signature of the replacement method
   * @return true if {@code original} exists and is static if and only if {@code isStatic} is true
   * @throws ReplacementException if {@code original}'s return type differs from that of the
   *     replacement
   */
  private static boolean isReplacedBy(
      MethodSignature original,
      boolean isStatic,
      Method replacementMethod,
      MethodSignature replacement)
      throws ReplacementException {
    Method originalMethod;
    try {
      originalMethod = original.toMethod();
    } catch (ClassNotFoundException
        | NoClassDefFoundError
        | NoSuchMethodException
        | IllegalClassFormatException e) {
      return false;
    }
    if (originalMethod.isStatic() != isStatic) {
      return false;
    }
    if (!originalMethod.getReturnType().equals(replacementMethod.getReturnType())) {
      String msg =
          String.format(
              "Replacement method %s must have return type %s",
              replacement, originalMethod.getReturnType());
      throw new ReplacementException(msg);
    }
    return true;
  }

  /**
   * Adds method replacements determined by an original and replacement package. Uses
   * getSystemResources to find the replacement package.
   *
   * <p>Visits each class of the package on the classpath and applies {@link
   * #addReplacementsForClass(Map, String, String)} to add the method replacements.
   *
   * @param replacementMap the method replacement map to which new replacements are added
   * @param originalPackage the original package name
   * @param replacementPackage the replacement package name
   * @throws ReplacementException if no package corresponding to the replacement is found
   * @throws ClassNotFoundException if no class corresponding to the replacement is found
   * @see #addReplacementsForClassOrPackage(HashMap, String, String)
   */
  private static void addReplacementsForPackage(
      Map<MethodSignature, MethodSignature> replacementMap,
      @DotSeparatedIdentifiers String originalPackage,
      @DotSeparatedIdentifiers String replacementPackage)
      throws ReplacementException, ClassNotFoundException {

    if (ReplaceCallAgent.debug) {
      System.err.println("javaVersion: " + System.getProperty("java.version"));
      System.err.println("javaHome: " + System.getProperty("java.home"));
      System.err.println("bootclasspath: " + System.getProperty("sun.boot.class.path"));
      System.err.println("classpath: " + System.getProperty("java.class.path"));
    }

    // We will only process the first occurrence found; the boot classpath
    // is searched prior to the system classpath.
    String replacementPackagePath = replacementPackage.replace('.', '/');
    URL url = ClassLoader.getSystemResource(replacementPackagePath);
    if (url == null) {
      String msg =
          String.format("No package for replacement %s found on classpath", replacementPackage);
      throw new ReplacementException(msg);
    }

    String protocol = url.getProtocol();
    if (protocol.equals("jar")) {
      String jarFilePath = ReplaceCallAgent.getJarPathFromURL(url);
      Path file = Paths.get(jarFilePath);
      try (JarFile jarFile = new JarFile(file.toFile())) {
        addReplacementsFromAllClassesOfPackage(
            replacementMap, originalPackage, replacementPackage, jarFile);
      } catch (IOException e) {
        // This agent has no access to randoop.util.Util.pathAndAbsolute().
        throw new ReplacementException("Error reading jar file " + file, e);
      }
    } else if (protocol.equals("file")) {
      Path path;
      try {
        @SuppressWarnings({
          "JdkObsolete",
          "PMD.UseStandardCharsets",
          "PreferCharsetOverload"
        }) // The replacement requires JDK 11+.
        Path pathTmp = Paths.get(URLDecoder.decode(url.getPath(), "UTF-8"));
        path = pathTmp;
      } catch (Exception e) {
        throw new ReplacementException("Unable to extract Path from URL: " + url, e);
      }
      if (Files.exists(path) && Files.isDirectory(path)) {
        addReplacementsForPackage(replacementMap, originalPackage, replacementPackage, path);
      }
    } else {
      throw new ReplacementException("URL protocol not 'file' or 'jar'");
    }
  }

  /**
   * Adds method replacements for the classes in the replacement package to the replacement map.
   *
   * <p>Assumes that if a replacement package has a class or a subpackage, then the original package
   * does also.
   *
   * @param replacementMap the method replacement map to which replacements are added
   * @param originalPackage the name of the original package
   * @param replacementPackage the name of the replacement package
   * @param replacementDirectory the directory for the replacement package, must be non-null
   * @throws ReplacementException if a replacement method is not valid
   * @throws ClassNotFoundException if a replacement or package class is not found
   * @see #addReplacementsForPackage(Map, String, String)
   */
  private static void addReplacementsForPackage(
      Map<MethodSignature, MethodSignature> replacementMap,
      @DotSeparatedIdentifiers String originalPackage,
      @DotSeparatedIdentifiers String replacementPackage,
      Path replacementDirectory)
      throws ReplacementException, ClassNotFoundException {

    File[] files = replacementDirectory.toFile().listFiles();
    if (files == null) {
      throw new Error("Not a directory: " + replacementDirectory);
    }
    for (File file : files) {
      String filename = file.getName();
      if (file.isFile()) {
        if (filename.endsWith(".class")) {
          addReplacementsForClass(
              replacementMap,
              originalPackage,
              replacementPackage,
              Signatures.classfilenameToBaseName(filename));
        }
      } else if (file.isDirectory()) {
        @SuppressWarnings("signature:assignment") // add identifier to dot-separated
        @DotSeparatedIdentifiers String originalPackageRecurse = originalPackage + "." + filename;
        @SuppressWarnings("signature:assignment") // add identifier to dot-separated
        @DotSeparatedIdentifiers String replacementPackageRecurse = replacementPackage + "." + filename;
        addReplacementsForPackage(
            replacementMap, originalPackageRecurse, replacementPackageRecurse, file.toPath());
      }
    }
  }

  /**
   * For each class of the replacement package in the given jar file, calls {@link
   * #addReplacementsForClass(Map, String, String)} to add method replacements from the original
   * package to the replacement package.
   *
   * @param replacementMap the method replacement map to which new replacements are added
   * @param originalPackage the original package name
   * @param replacementPackage the replacement package name
   * @param jarFile the jar file to search
   * @throws ReplacementException if no replacements are found in the replacement package
   * @throws ClassNotFoundException if no class corresponding to the replacement is found
   * @see #addReplacementsForPackage(Map, String, String)
   */
  private static void addReplacementsFromAllClassesOfPackage(
      Map<MethodSignature, MethodSignature> replacementMap,
      @DotSeparatedIdentifiers String originalPackage,
      @DotSeparatedIdentifiers String replacementPackage,
      JarFile jarFile)
      throws ReplacementException, ClassNotFoundException {

    String replacementPath = replacementPackage.replace('.', '/') + "/";
    Enumeration<JarEntry> entries = jarFile.entries();
    while (entries.hasMoreElements()) {
      JarEntry entry = entries.nextElement();
      String filename = entry.getName();
      if (filename.endsWith(".class") && filename.startsWith(replacementPath)) {
        addReplacementsForClass(
            replacementMap,
            originalPackage,
            replacementPackage,
            Signatures.classfilenameToBaseName(filename));
      }
    }
  }

  /** A cache for {@link #getJavaClassFromClassname}. Maps a class name to its parsed class. */
  private static Map<String, JavaClass> javaClasses = new ConcurrentHashMap<>();

  /**
   * Returns a JavaClass object for the given class name. Works by trying to find a class file and
   * loading it into a JavaClass object.
   *
   * @param classname name of class to find and load
   * @return JavaClass object or null if not found
   * @throws ReplacementException if any error loading and converting class file
   */
  /*package*/ static @Nullable JavaClass getJavaClassFromClassname(String classname)
      throws ReplacementException {

    JavaClass c = javaClasses.get(classname);
    if (c != null) {
      return c;
    }
    String classFilename = classname.replace('.', '/') + ".class";
    try (InputStream is = ClassLoader.getSystemResourceAsStream(classFilename)) {
      if (is == null) {
        return null; // class not found
      }

      // Parse the bytes of the classfile, die on any errors
      ClassParser parser = new ClassParser(is, classname);
      c = parser.parse();
      javaClasses.put(classname, c);
      return c;
    } catch (Exception e) {
      if (ReplaceCallAgent.debug) {
        System.out.println("Problem in getJavaClassFromClassname:");
        e.printStackTrace(System.out);
      }
      throw new ReplacementException("Error reading class file: " + classFilename, e);
    }
  }

  /**
   * Returns a JavaClass object for the given class name, or null if the class is not on the
   * classpath.
   *
   * @param classname name of class to find and load
   * @return JavaClass object or null if not found
   * @throws IllegalClassFormatException if the class is on the classpath but cannot be read
   */
  /*package-protected*/ static @Nullable JavaClass readJavaClass(String classname)
      throws IllegalClassFormatException {
    try {
      return getJavaClassFromClassname(classname);
    } catch (ReplacementException e) {
      IllegalClassFormatException unreadable =
          new IllegalClassFormatException("Unable to read " + classname);
      unreadable.initCause(e);
      throw unreadable;
    }
  }

  /**
   * The contents of a user replacement file: the replacements that it specifies, and the original
   * methods whose default replacements it disables.
   */
  /*package*/ static final class UserReplacements {

    /** The map from an original method to its replacement. */
    /*package*/ final Map<MethodSignature, MethodSignature> replacements;

    /** The original methods whose default replacements the file disables. */
    /*package*/ final Set<MethodSignature> unreplaced;

    /**
     * Creates a UserReplacements.
     *
     * @param replacements the map from an original method to its replacement
     * @param unreplaced the original methods whose default replacements the file disables
     */
    /*package*/ UserReplacements(
        Map<MethodSignature, MethodSignature> replacements, Set<MethodSignature> unreplaced) {
      this.replacements = replacements;
      this.unreplaced = unreplaced;
    }
  }

  /**
   * Exception to represent an error discovered while reading a replacement file. Used to represent
   * errors within the reader methods where file name and line number are not available. Repackaged
   * as a {@link ReplacementFileException} in {@link ReplacementFileReader#readReplacements(Reader,
   * String)}.
   */
  /*package*/ static class ReplacementException extends Exception {

    private static final long serialVersionUID = 20250811;

    /**
     * Create an exception with the message.
     *
     * @param message the error message
     */
    /*package*/ ReplacementException(@Nullable String message) {
      super(message);
    }

    /**
     * Create an exception with the message and causing exception.
     *
     * @param message the message
     * @param cause the error message
     */
    /*package*/ ReplacementException(@Nullable String message, @Nullable Throwable cause) {
      super(message, cause);
    }
  }
}
