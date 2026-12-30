package randoop.reflection;

import java.io.IOException;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.MalformedParameterizedTypeException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.EntryReader;
import org.plumelib.util.EntryReader.CommentFormat;
import org.plumelib.util.EntryReader.EntryFormat;
import org.plumelib.util.UtilPlume;
import randoop.condition.RandoopSpecificationError;
import randoop.condition.SpecificationCollection;
import randoop.main.RandoopUsageError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.types.ClassOrInterfaceType;
import randoop.util.Log;
import randoop.util.Util;

/**
 * {@code TypedClassOperationProvider} encapsulates the logic of transformation of {@code
 * ClassOrInterfaceType}s and {@code Path}s with method signatures in binary form into {@code
 * TypedClassOperation} objects
 */
public class TypedClassOperationProvider {

  private final OmitMethodsPredicate omitMethodsPredicate;

  /** The operations that {@link #omitMethodsPredicate} excluded from the returned operations. */
  private final Set<TypedOperation> omittedOperations = new TreeSet<>();

  public TypedClassOperationProvider(OmitMethodsPredicate omitMethodsPredicate) {
    this.omitMethodsPredicate = omitMethodsPredicate;
  }

  /**
   * Returns the operations that {@link #omitMethodsPredicate} excluded from the results of the
   * methods of this provider.
   *
   * @return the omitted operations
   */
  public Set<TypedOperation> getOmittedOperations() {
    return omittedOperations;
  }

  /**
   * Returns operations from all of the classes of {@code classTypes}.
   *
   * @param classTypes class types
   * @param accessibility the accessibility predicate
   * @param reflectionPredicate the reflection predicate
   * @param operationSpecifications the collection of {@link
   *     randoop.condition.specification.OperationSpecification}
   * @return operations from classTypes
   * @throws RandoopSpecificationError if a specification for one of the classes is malformed
   */
  public List<TypedOperation> getOperationsFromClasses(
      Set<ClassOrInterfaceType> classTypes,
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate,
      SpecificationCollection operationSpecifications)
      throws RandoopSpecificationError {
    List<TypedOperation> operations = new ArrayList<>();
    ReflectionManager mgr = new ReflectionManager(accessibility);
    Iterator<ClassOrInterfaceType> itor = classTypes.iterator();
    while (itor.hasNext()) {
      ClassOrInterfaceType classType = itor.next();
      Log.logPrintf("addOperationsFromClasses: classType=%s%n", classType);
      try {
        OperationExtractor extractor =
            OperationExtractor.extract(
                mgr,
                classType,
                reflectionPredicate,
                omitMethodsPredicate,
                accessibility,
                operationSpecifications);
        Collection<TypedOperation> oneClassOperations = extractor.getOperations();
        Log.logPrintf("addOperationsFromClasses: classType=%s%n", classType);
        for (TypedOperation op : oneClassOperations) {
          Log.logPrintf("    %s%n", op);
        }
        operations.addAll(oneClassOperations);
        omittedOperations.addAll(extractor.getOmittedOperations());
      } catch (RandoopSpecificationError e) {
        // A malformed specification is a user error; do not silently drop the class.
        throw e;
      } catch (Throwable e) {
        // TODO: What is an example of this?  Should an error be raised, rather than this
        // easy-to-overlook output?
        System.out.printf(
            "Removing %s from the classes under test due to problem extracting operations:%n%s%n",
            classType, UtilPlume.stackTraceToString(e));
        itor.remove();
      }
    }
    return operations;
  }

  /**
   * Constructs an operation from every method signature in the given file.
   *
   * @param methodSignaturesFile the file containing the signatures; if null, return the empty list
   * @param accessibility the accessibility predicate
   * @param reflectionPredicate the reflection predicate
   * @param operationSpecifications the collection of operation specifications, or null
   * @return operations read from the file
   * @throws SignatureParseException if any signature is syntactically invalid
   * @throws RandoopSpecificationError if a method's specification is malformed or does not compile
   */
  public List<TypedClassOperation> getOperationsFromFile(
      @Nullable Path methodSignaturesFile,
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate,
      @Nullable SpecificationCollection operationSpecifications)
      throws SignatureParseException, RandoopSpecificationError {
    List<TypedClassOperation> result = new ArrayList<>();
    if (methodSignaturesFile == null) {
      return result;
    }
    try (EntryReader reader =
        new EntryReader(
            methodSignaturesFile, EntryFormat.DEFAULT, new CommentFormat("(//|#).*$"), null)) {
      for (String line : reader) {
        String sig = line.trim();
        if (!sig.isEmpty()) {
          try {
            Executable executable = signatureToExecutable(sig, accessibility, reflectionPredicate);
            // Test this first, because an omitted method matters even if Randoop cannot read a type
            // that it uses:  OperationModel.omitOverriddenMethods also omits the methods that it
            // overrides.
            TypedClassOperation erasedOperation = TypedOperation.forErasure(executable);
            if (omitMethodsPredicate.shouldOmit(erasedOperation)) {
              omittedOperations.add(erasedOperation);
              continue;
            }
            TypedClassOperation operation = executableToOperation(executable, sig, accessibility);
            String readError = OperationExtractor.findReadError(operation);
            if (readError != null) {
              System.out.printf(
                  "Ignoring %s because Randoop cannot read a type that it uses:%n%s%n",
                  sig, readError);
              continue;
            }
            if (operationSpecifications != null) {
              operation.addExecutableSpecification(
                  operationSpecifications.getExecutableSpecification(executable));
            }
            result.add(operation);
          } catch (FailedPredicateException e) {
            System.out.printf("Ignoring %s that failed predicate: %s%n", sig, e.getMessage());
          } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
            // To test whether the types in the signature are accessible, executableToOperation
            // reads the type parameters of a generic class, which reflection might be unable to
            // read.
            System.out.printf(
                "Ignoring %s because Randoop cannot read a type that it uses:%n%s%n", sig, e);
          }
        }
      }
    } catch (IOException e) {
      throw new RandoopUsageError(
          "Problem reading file " + Util.pathAndAbsolute(methodSignaturesFile), e);
    }
    return result;
  }

  /**
   * Given a signature, returns the method or constructor it represents.
   *
   * @param signature the operation's signature, in Randoop's format
   * @param accessibility the accessibility predicate
   * @param reflectionPredicate the reflection predicate
   * @return the method or constructor that the signature represents
   * @throws FailedPredicateException if the accessibility or reflection predicate returns false on
   *     the class or the method or constructor, or if the accessibility predicate returns false on
   *     a type in its signature
   * @throws SignatureParseException if the signature cannot be parsed
   * @throws RandoopSpecificationError if a specification derived from the method's annotations does
   *     not compile
   */
  public static TypedClassOperation signatureToOperation(
      String signature,
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate)
      throws SignatureParseException, FailedPredicateException, RandoopSpecificationError {
    return executableToOperation(
        signatureToExecutable(signature, accessibility, reflectionPredicate),
        signature,
        accessibility);
  }

  /**
   * Returns the method or constructor that {@code signature} represents.
   *
   * @param signature the signature of a method or constructor, in Randoop's format
   * @param accessibility the accessibility predicate
   * @param reflectionPredicate the reflection predicate
   * @return the method or constructor that {@code signature} represents
   * @throws FailedPredicateException if the accessibility or reflection predicate returns false on
   *     the class or the method or constructor
   * @throws SignatureParseException if the signature cannot be parsed
   */
  private static Executable signatureToExecutable(
      String signature,
      AccessibilityPredicate accessibility,
      ReflectionPredicate reflectionPredicate)
      throws SignatureParseException, FailedPredicateException {
    AccessibleObject accessibleObject =
        SignatureParser.parse(signature, accessibility, reflectionPredicate);
    if (accessibleObject == null) {
      throw new FailedPredicateException(
          String.format(
              "accessibleObject is null for %s, typically due to predicates: %s, %s",
              signature, accessibility, reflectionPredicate));
    }
    return (Executable) accessibleObject;
  }

  /**
   * Returns the operation that calls {@code executable}.
   *
   * @param executable a method or constructor
   * @param signature the signature of {@code executable}, in Randoop's format; used for diagnostics
   * @param accessibility the accessibility predicate
   * @return the operation that calls {@code executable}
   * @throws FailedPredicateException if the accessibility predicate returns false on a type in the
   *     signature of {@code executable}
   * @throws RandoopSpecificationError if a specification derived from the method's annotations does
   *     not compile
   */
  private static TypedClassOperation executableToOperation(
      Executable executable, String signature, AccessibilityPredicate accessibility)
      throws FailedPredicateException, RandoopSpecificationError {
    TypedClassOperation operation =
        executable instanceof Constructor
            ? TypedOperation.forConstructor((Constructor<?>) executable)
            : TypedOperation.forMethod((Method) executable);
    if (!OperationExtractor.typesAreAccessible(operation, accessibility)) {
      throw new FailedPredicateException(
          "Ignoring signature " + signature + " that mentions a non-accessible type");
    }
    return operation;
  }
}
