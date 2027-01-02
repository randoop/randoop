package randoop.output;

import static com.github.javaparser.GeneratedJavaParserConstants.EOF;
import static com.github.javaparser.GeneratedJavaParserConstants.RBRACE;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseException;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.Position;
import com.github.javaparser.Problem;
import com.github.javaparser.Token;
import com.github.javaparser.TokenRange;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.PackageDeclaration;
import com.github.javaparser.ast.body.BodyDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.TypeDeclaration;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.AssignExpr;
import com.github.javaparser.ast.expr.BooleanLiteralExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.IntegerLiteralExpr;
import com.github.javaparser.ast.expr.MarkerAnnotationExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.Name;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.expr.SingleMemberAnnotationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.expr.VariableDeclarationExpr;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.stmt.CatchClause;
import com.github.javaparser.ast.stmt.ExpressionStmt;
import com.github.javaparser.ast.stmt.IfStmt;
import com.github.javaparser.ast.stmt.Statement;
import com.github.javaparser.ast.stmt.TryStmt;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.ReferenceType;
import com.github.javaparser.ast.type.VoidType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.util.StringsPlume;
import randoop.Globals;
import randoop.main.GenTests;
import randoop.main.RandoopBug;
import randoop.sequence.ExecutableSequence;
import randoop.util.JavaLangNames;
import randoop.util.Util;

/** Creates Java source as {@code String} for a suite of JUnit4 tests. */
@SuppressWarnings("deprecation") // TODO: fix. "new ClassOrInterfaceType()" does not handle generics
public final class JUnitCreator {

  /** An instance of a Java parser. */
  private static final JavaParser javaParser = new JavaParser();

  /**
   * A Java parser for fixture text. It accepts every feature of the latest Java version that
   * JavaParser supports, because fixture text is written by the user.
   */
  private static final JavaParser fixtureParser =
      new JavaParser(
          new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.CURRENT));

  /** The "public" modifier. */
  private final NodeList<Modifier> PUBLIC = new NodeList<>(Modifier.publicModifier());

  /** The "public" and "static" modifiers. */
  private final NodeList<Modifier> PUBLIC_STATIC =
      new NodeList<>(Modifier.publicModifier(), Modifier.staticModifier());

  /** The package name. May be null, but may not be the empty string. */
  private final String packageName;

  /**
   * classMethodCounts maps test class names to the number of methods in each class. This is used to
   * generate lists of method names for a class. Each test method is named TEST_METHOD_NAME_PREFIX+i
   * for some integer i.
   */
  private final Map<String, Integer> classMethodCounts;

  /** The Java text for BeforeAll method of generated test class. */
  private @Nullable BlockStmt beforeAllBody = null;

  /** The Java text for AfterAll method of generated test class. */
  private @Nullable BlockStmt afterAllBody = null;

  /** The Java text for BeforeEach method of generated test class. */
  private @Nullable BlockStmt beforeEachBody = null;

  /** The Java text for AfterEach method of generated test class. */
  private @Nullable BlockStmt afterEachBody = null;

  /** The JUnit annotation for the BeforeAll option. */
  private static final String BEFORE_ALL = "BeforeClass";

  /** The JUnit annotation for the AfterAll option. */
  private static final String AFTER_ALL = "AfterClass";

  /** The JUnit annotation for the BeforeEach option. */
  private static final String BEFORE_EACH = "Before";

  /** The JUnit annotation for the AfterEach option. */
  private static final String AFTER_EACH = "After";

  /** The method name for the BeforeAll option. */
  private static final String BEFORE_ALL_METHOD = "setupAll";

  /** The method name for the AfterAll option. */
  private static final String AFTER_ALL_METHOD = "teardownAll";

  /** The method name for the BeforeEach option. */
  private static final String BEFORE_EACH_METHOD = "setup";

  /** The method name for the AfterEach option. */
  private static final String AFTER_EACH_METHOD = "teardown";

  /**
   * The definition of {@code assertArrayEquals(boolean[], boolean[])}. Needed if Randoop's
   * generated tests are run under JUnit 4.11 or earlier. JUnit version 4.11 contains {@code
   * assertArrayEquals} for other types of arrays, but not for boolean arrays.
   */
  private static final String BOOLEAN_ARRAY_EQUALS_METHOD =
      StringsPlume.joinLines(
          "public void assertBooleanArrayEquals(boolean[] expectedArray, boolean[] actualArray) {",
          "  if (expectedArray.length != actualArray.length) {",
          "    throw new AssertionError(\"Array lengths differ: \"",
          "        + expectedArray.length + \" != \" + actualArray.length);",
          "  }",
          "  for (int i = 0; i < expectedArray.length; i++) {",
          "    if (expectedArray[i] != actualArray[i]) {",
          "      throw new AssertionError(\"Arrays differ at index \" + i + \": \"",
          "          + expectedArray[i] + \" != \" + actualArray[i]);",
          "    }",
          "  }",
          "}");

  /**
   * Create a JUnitCreator object.
   *
   * @param junit_package_name the package name for the generated test classes
   * @param beforeAllBody the Java text for BeforeAll method of generated test class, or null
   * @param afterAllBody the Java text for AfterAll method of generated test class, or null
   * @param beforeEachBody the Java text for BeforeEach method of generated test class, or null
   * @param afterEachBody the Java text for AfterEach method of generated test class, or null
   * @return the JUnitCreator object
   */
  public static JUnitCreator getTestCreator(
      String junit_package_name,
      @Nullable BlockStmt beforeAllBody,
      @Nullable BlockStmt afterAllBody,
      @Nullable BlockStmt beforeEachBody,
      @Nullable BlockStmt afterEachBody) {
    assert !Objects.equals(junit_package_name, "");
    JUnitCreator junitCreator = new JUnitCreator(junit_package_name);
    if (beforeAllBody != null) {
      junitCreator.addBeforeAll(beforeAllBody);
    }
    if (afterAllBody != null) {
      junitCreator.addAfterAll(afterAllBody);
    }
    if (beforeEachBody != null) {
      junitCreator.addBeforeEach(beforeEachBody);
    }
    if (afterEachBody != null) {
      junitCreator.addAfterEach(afterEachBody);
    }
    return junitCreator;
  }

  /**
   * Creates a JUnitCreator. Clients should call {@link #getTestCreator}.
   *
   * @param packageName the package name for the generated test classes
   */
  private JUnitCreator(String packageName) {
    assert !Objects.equals(packageName, "");
    this.packageName = packageName;
    this.classMethodCounts = new LinkedHashMap<>();
  }

  /**
   * Add text for BeforeClass-annotated method in each generated test class.
   *
   * @param body the (Java) text for method
   */
  private void addBeforeAll(BlockStmt body) {
    this.beforeAllBody = body;
  }

  /**
   * Add text for AfterClass-annotated method in each generated text class.
   *
   * @param body the (Java) text for method
   */
  private void addAfterAll(BlockStmt body) {
    this.afterAllBody = body;
  }

  /**
   * Add text for Before-annotated method in each generated test class.
   *
   * @param body the (Java) text for method
   */
  private void addBeforeEach(BlockStmt body) {
    this.beforeEachBody = body;
  }

  /**
   * Add text for After-annotated method in each generated test class.
   *
   * @param text the (Java) text for method
   */
  private void addAfterEach(BlockStmt text) {
    this.afterEachBody = text;
  }

  /**
   * Create a test class.
   *
   * @param testClassName the class name
   * @param methodNameGen the generator that creates method names
   * @param sequences the contents of the test methods
   * @return the CompilationUnit for a test class
   */
  public CompilationUnit createTestClass(
      String testClassName, NameGenerator methodNameGen, List<ExecutableSequence> sequences) {
    this.classMethodCounts.put(testClassName, sequences.size());

    CompilationUnit compilationUnit = new CompilationUnit();
    if (packageName != null) {
      compilationUnit.setPackageDeclaration(new PackageDeclaration(new Name(packageName)));
    }

    NodeList<ImportDeclaration> imports = new NodeList<>();
    if (afterEachBody != null) {
      imports.add(new ImportDeclaration(new Name("org.junit.After"), false, false));
    }
    if (afterAllBody != null) {
      imports.add(new ImportDeclaration(new Name("org.junit.AfterClass"), false, false));
    }
    if (beforeEachBody != null) {
      imports.add(new ImportDeclaration(new Name("org.junit.Before"), false, false));
    }
    if (beforeAllBody != null) {
      imports.add(new ImportDeclaration(new Name("org.junit.BeforeClass"), false, false));
    }
    imports.add(new ImportDeclaration(new Name("org.junit.FixMethodOrder"), false, false));
    imports.add(new ImportDeclaration(new Name("org.junit.Test"), false, false));
    imports.add(new ImportDeclaration(new Name("org.junit.runners.MethodSorters"), false, false));
    compilationUnit.setImports(imports);

    // class declaration
    ClassOrInterfaceDeclaration classDeclaration =
        new ClassOrInterfaceDeclaration(PUBLIC, false, testClassName);
    NodeList<AnnotationExpr> annotations =
        new NodeList<>(
            new SingleMemberAnnotationExpr(
                new Name("FixMethodOrder"), new NameExpr("MethodSorters.NAME_ASCENDING")));
    classDeclaration.setAnnotations(annotations);

    NodeList<BodyDeclaration<?>> bodyDeclarations = new NodeList<>();
    // // add debug field
    // VariableDeclarator debugVariable = javaParser.parseVariableDeclarationExpr("boolean
    // debug=false;");
    // debugVariable.setInitializer(new BooleanLiteralExpr(false));
    // FieldDeclaration debugField =
    //     new FieldDeclaration(
    //         PUBLIC_STATIC),
    //         new NodeList<AnnotationExpr>(PrimitiveType.forClass(PrimitiveType.booleanType())),
    //         new NodeList<VariableDeclarator>(debugVariable));
    BodyDeclaration<?> debugField =
        javaParser.parseBodyDeclaration("public static boolean debug=false;").getResult().get();

    bodyDeclarations.add(debugField);

    if (beforeAllBody != null) {
      MethodDeclaration fixture =
          createFixture(BEFORE_ALL, PUBLIC_STATIC, BEFORE_ALL_METHOD, beforeAllBody);
      if (fixture != null) {
        bodyDeclarations.add(fixture);
      }
    }
    if (afterAllBody != null) {
      MethodDeclaration fixture =
          createFixture(AFTER_ALL, PUBLIC_STATIC, AFTER_ALL_METHOD, afterAllBody);
      if (fixture != null) {
        bodyDeclarations.add(fixture);
      }
    }
    if (beforeEachBody != null) {
      MethodDeclaration fixture =
          createFixture(BEFORE_EACH, PUBLIC, BEFORE_EACH_METHOD, beforeEachBody);
      if (fixture != null) {
        bodyDeclarations.add(fixture);
      }
    }
    if (afterEachBody != null) {
      MethodDeclaration fixture =
          createFixture(AFTER_EACH, PUBLIC, AFTER_EACH_METHOD, afterEachBody);
      if (fixture != null) {
        bodyDeclarations.add(fixture);
      }
    }

    // If boolean array assert is enabled, add assertBooleanArrayEquals(boolean[], boolean[]) method
    // to the test class.
    // This is a backward compatibility feature in case the user is using JUnit 4.11 or below
    // when running the generated tests.
    MethodDeclaration assertBooleanArrayEqualsMethod =
        javaParser
            .parseMethodDeclaration(
                BOOLEAN_ARRAY_EQUALS_METHOD.replace(
                    "AssertionError", JavaLangNames.nameInTest(AssertionError.class)))
            .getResult()
            .get();
    bodyDeclarations.add(assertBooleanArrayEqualsMethod);

    for (ExecutableSequence eseq : sequences) {
      MethodDeclaration testMethod = createTestMethod(testClassName, methodNameGen.next(), eseq);
      if (testMethod != null) {
        bodyDeclarations.add(testMethod);
      }
    }
    classDeclaration.setMembers(bodyDeclarations);
    NodeList<TypeDeclaration<?>> types = new NodeList<>(classDeclaration);
    compilationUnit.setTypes(types);

    return compilationUnit;
  }

  /**
   * Creates a test method as a {@code String} for the sequence {@code testSequence}.
   *
   * @param className the name of the test class
   * @param methodName the name of the test method
   * @param testSequence the {@link ExecutableSequence} test sequence
   * @return the {@code String} for the test method
   */
  private MethodDeclaration createTestMethod(
      String className, String methodName, ExecutableSequence testSequence) {
    MethodDeclaration method = new MethodDeclaration(PUBLIC, new VoidType(), methodName);
    NodeList<AnnotationExpr> annotations =
        new NodeList<>(new MarkerAnnotationExpr(new Name("Test")));
    method.setAnnotations(annotations);

    @SuppressWarnings("deprecation") // new ClassOrInterfaceDeclaration dose not handle generics
    NodeList<ReferenceType> throwsList =
        new NodeList<>(new ClassOrInterfaceType(JavaLangNames.nameInTest(Throwable.class)));
    method.setThrownExceptions(throwsList);

    BlockStmt body = new BlockStmt();
    NodeList<Statement> statements = new NodeList<>();
    FieldAccessExpr field =
        new FieldAccessExpr(new NameExpr(JavaLangNames.nameInTest(System.class)), "out");
    MethodCallExpr call = new MethodCallExpr(field, "format");

    NodeList<Expression> arguments = new NodeList<>();
    arguments.add(new StringLiteralExpr("%n%s%n"));
    arguments.add(new StringLiteralExpr(className + "." + methodName));
    call.setArguments(arguments);
    statements.add(new IfStmt(new NameExpr("debug"), new ExpressionStmt(call), null));

    // TODO make sequence generate list of JavaParser statements
    // Escaping lets a user compile the test no matter what the default charset is. It also lets
    // JavaParser parse an identifier that contains a character that JavaParser does not know.
    String sequenceBlockString = "{ " + Util.escapeNonAscii(testSequence.toCodeString()) + " }";
    BlockStmt sequenceBlock;
    // try {
    try {
      sequenceBlock = javaParser.parseBlock(sequenceBlockString).getResult().get();
    } catch (Exception e) {
      throw new RandoopBug("Cannot parse: " + sequenceBlockString, e);
    }
    statements.addAll(sequenceBlock.getStatements());
    // }
    // catch (ParseException e) {
    //   System.out.println(
    //       "Parse error while creating test method " + className + "." + methodName + " for block
    // ");
    //   System.out.println(sequenceBlockString);
    //   throw new RandoopBug("Parse error while creating test method", e);
    // }
    // catch (TokenMgrError e) {
    //   System.out.println(
    //       "Lexical error while creating test method " + className + "." + methodName);
    //   System.out.println("Exception: " + e.getMessage());
    //   System.out.println(sequenceBlockString);
    //   return null;
    // }

    body.setStatements(statements);
    method.setBody(body);
    return method;
  }

  /**
   * Creates the declaration of a single test fixture.
   *
   * @param annotation the fixture annotation
   * @param modifiers the method modifiers for fixture declaration
   * @param methodName the name of the fixture method
   * @param body the {@code BlockStmt} for the fixture
   * @return the fixture method as a {@code String}
   */
  private MethodDeclaration createFixture(
      String annotation, NodeList<Modifier> modifiers, String methodName, BlockStmt body) {
    MethodDeclaration method = new MethodDeclaration(modifiers, new VoidType(), methodName);
    NodeList<AnnotationExpr> annotations =
        new NodeList<>(new MarkerAnnotationExpr(new Name(annotation)));
    method.setAnnotations(annotations);
    method.setBody(body);
    return method;
  }

  /**
   * Creates the JUnit4 suite class for the tests in this object as a {@code String}.
   *
   * @param suiteClassName the name of the suite class created
   * @param testClassNames the names of the test classes in the suite
   * @return the {@code String} with the declaration for the suite class
   */
  public String createTestSuite(String suiteClassName, Iterable<String> testClassNames) {
    CompilationUnit compilationUnit = new CompilationUnit();
    if (packageName != null) {
      compilationUnit.setPackageDeclaration(new PackageDeclaration(new Name(packageName)));
    }
    NodeList<ImportDeclaration> imports = new NodeList<>();
    imports.add(new ImportDeclaration(new Name("org.junit.runner.RunWith"), false, false));
    imports.add(new ImportDeclaration(new Name("org.junit.runners.Suite"), false, false));
    compilationUnit.setImports(imports);

    ClassOrInterfaceDeclaration suiteClass =
        new ClassOrInterfaceDeclaration(PUBLIC, false, suiteClassName);
    NodeList<AnnotationExpr> annotations = new NodeList<>();
    annotations.add(
        new SingleMemberAnnotationExpr(new Name("RunWith"), new NameExpr("Suite.class")));
    StringJoiner classList = new StringJoiner(".class, ", "{ ", ".class }");
    for (String testClassName : testClassNames) {
      classList.add(testClassName);
    }
    annotations.add(
        new SingleMemberAnnotationExpr(
            new Name("Suite.SuiteClasses"), new NameExpr(classList.toString())));
    suiteClass.setAnnotations(annotations);
    NodeList<TypeDeclaration<?>> types = new NodeList<>(suiteClass);
    compilationUnit.setTypes(types);
    return compilationUnit.toString();
  }

  /**
   * Create non-reflective test driver as a main class.
   *
   * @param driverName the name for the driver class
   * @param testClassNames the names of the test classes in the suite
   * @param numMethods the number of methods; used for zero-padding
   * @return the test driver class as a {@code String}
   */
  public String createTestDriver(
      String driverName, Iterable<String> testClassNames, int numMethods) {
    CompilationUnit compilationUnit = new CompilationUnit();
    if (packageName != null) {
      compilationUnit.setPackageDeclaration(new PackageDeclaration(new Name(packageName)));
    }

    MethodDeclaration mainMethod = new MethodDeclaration(PUBLIC_STATIC, new VoidType(), "main");
    NodeList<Parameter> parameters = new NodeList<>();
    @SuppressWarnings("deprecation") // new ClassOrInterfaceType does not handle generics
    Parameter parameter =
        new Parameter(new ClassOrInterfaceType(JavaLangNames.nameInTest(String.class)), "args");
    parameter.setVarArgs(true);
    parameters.add(parameter);
    mainMethod.setParameters(parameters);

    mainMethod.getParameters().get(0).setVarArgs(true);

    NodeList<Statement> bodyStatements = new NodeList<>();

    String failureVariableName = "hadFailure";
    Statement hadFailureDecl =
        javaParser.parseStatement("boolean " + failureVariableName + " = false;").getResult().get();
    bodyStatements.add(hadFailureDecl);

    NameGenerator instanceNameGen = new NameGenerator("t");
    NameGenerator methodNameGen =
        new NameGenerator(GenTests.TEST_METHOD_NAME_PREFIX, 1, numMethods);
    for (String testClass : testClassNames) {
      if (beforeAllBody != null) {
        bodyStatements.add(
            new ExpressionStmt(new MethodCallExpr(new NameExpr(testClass), BEFORE_ALL_METHOD)));
      }

      // ExpressionStmt expressionStmt = new ExpressionStmt();
      // VariableDeclarationExpr variableDeclarationExpr = new VariableDeclarationExpr();
      // VariableDeclarator variableDeclarator = new VariableDeclarator();
      // variableDeclarator.setName("anyVariableName");
      // variableDeclarator.setType(new ClassOrInterfaceType("AnyVariableType"));
      // variableDeclarator.setInitializer("new AnyVariableType()");
      // NodeList<VariableDeclarator> variableDeclarators = new NodeList<>();
      // variableDeclarators.add(variableDeclarator);
      // variableDeclarationExpr.setVariables(variableDeclarators);
      // expressionStmt.setExpression(variableDeclarationExpr);
      // blockStmt.addStatement(expressionStmt);

      String testVariable = instanceNameGen.next();
      ClassOrInterfaceType testClassType = new ClassOrInterfaceType(testClass);
      @SuppressWarnings({
        "deprecation", // "new ClassOrInterfaceType()" does not handle generics
        "PMD.UseDiamondOperator" // cannot infer for an empty list
      })
      VariableDeclarator variableDecl =
          new VariableDeclarator(
              testClassType,
              testVariable,
              new ObjectCreationExpr(null, testClassType, new NodeList<Expression>()));
      NodeList<VariableDeclarator> variableList = new NodeList<>(variableDecl);
      @SuppressWarnings("deprecation") // "new ClassOrInterfaceType()" does not handle generics
      VariableDeclarationExpr variableExpr = new VariableDeclarationExpr(variableList);
      bodyStatements.add(new ExpressionStmt(variableExpr));

      int classMethodCount = classMethodCounts.get(testClass);

      for (int i = 0; i < classMethodCount; i++) {
        if (beforeEachBody != null) {
          bodyStatements.add(
              new ExpressionStmt(
                  new MethodCallExpr(new NameExpr(testVariable), BEFORE_EACH_METHOD)));
        }
        String methodName = methodNameGen.next();

        TryStmt tryStmt = new TryStmt();
        NodeList<Statement> tryStatements =
            new NodeList<>(
                new ExpressionStmt(new MethodCallExpr(new NameExpr(testVariable), methodName)));
        BlockStmt tryBlock = new BlockStmt();

        tryBlock.setStatements(tryStatements);
        tryStmt.setTryBlock(tryBlock);
        CatchClause catchClause = new CatchClause();
        catchClause.setParameter(
            new Parameter(
                new ClassOrInterfaceType(JavaLangNames.nameInTest(Throwable.class)), "e"));
        BlockStmt catchBlock = new BlockStmt();
        NodeList<Statement> catchStatements = new NodeList<>();
        catchStatements.add(
            new ExpressionStmt(
                new AssignExpr(
                    new NameExpr(failureVariableName),
                    new BooleanLiteralExpr(true),
                    AssignExpr.Operator.ASSIGN)));
        catchStatements.add(
            new ExpressionStmt(new MethodCallExpr(new NameExpr("e"), "printStackTrace")));

        catchBlock.setStatements(catchStatements);
        catchClause.setBody(catchBlock);
        NodeList<CatchClause> catches = new NodeList<>(catchClause);
        tryStmt.setCatchClauses(catches);
        bodyStatements.add(tryStmt);

        if (afterEachBody != null) {
          bodyStatements.add(
              new ExpressionStmt(
                  new MethodCallExpr(new NameExpr(testVariable), AFTER_EACH_METHOD)));
        }
      }

      if (afterAllBody != null) {
        bodyStatements.add(
            new ExpressionStmt(new MethodCallExpr(new NameExpr(testClass), AFTER_ALL_METHOD)));
      }
    }

    BlockStmt exitCall = new BlockStmt();
    NodeList<Expression> args = new NodeList<>(new IntegerLiteralExpr("1"));
    NodeList<Statement> exitStatement =
        new NodeList<>(
            new ExpressionStmt(
                new MethodCallExpr(
                    new NameExpr(JavaLangNames.nameInTest(Runtime.class) + ".getRuntime()"),
                    "exit",
                    args)));
    exitCall.setStatements(exitStatement);
    bodyStatements.add(
        new IfStmt().setCondition(new NameExpr(failureVariableName)).setThenStmt(exitCall));

    BlockStmt body = new BlockStmt();
    body.setStatements(bodyStatements);
    mainMethod.setBody(body);
    NodeList<BodyDeclaration<?>> bodyDeclarations = new NodeList<>(mainMethod);

    ClassOrInterfaceDeclaration driverClass =
        new ClassOrInterfaceDeclaration(PUBLIC, false, driverName);
    driverClass.setMembers(bodyDeclarations);

    NodeList<TypeDeclaration<?>> types = new NodeList<>(driverClass);
    compilationUnit.setTypes(types);
    return compilationUnit.toString();
  }

  /**
   * Parses fixture text, which is a sequence of Java statements.
   *
   * @param bodyText the lines of the fixture text, or null
   * @return a block containing the statements, or null if {@code bodyText} is null
   * @throws ParseException if {@code bodyText} is not a sequence of Java statements. The message
   *     describes each error and gives its position as a line and column of {@code bodyText}. The
   *     cause is the parser's exception for the first error.
   */
  public static @Nullable BlockStmt parseFixture(@Nullable List<String> bodyText)
      throws ParseException {
    if (bodyText == null) {
      return null;
    }
    // The text is parsed as a block.  The "{" is on the first line of bodyText, so that line
    // numbers match bodyText.  The "}" is on a line of its own, after the last line of bodyText.
    StringBuilder blockText = new StringBuilder();
    blockText.append('{');
    for (String line : bodyText) {
      blockText.append(line).append(Globals.lineSep);
    }
    blockText.append('}');
    ParseResult<BlockStmt> result = fixtureParser.parseBlock(blockText.toString());
    // JavaParser recovers from some syntax errors, so a result can be present even if there are
    // problems.
    if (result.isSuccessful()) {
      return result.getResult().get();
    }
    StringJoiner message = new StringJoiner(Globals.lineSep);
    for (Problem problem : result.getProblems()) {
      message.add(describeFixtureProblem(problem, bodyText.size()));
    }
    ParseException exception = new ParseException(message.toString());
    for (Problem problem : result.getProblems()) {
      Throwable cause = problem.getCause().orElse(null);
      if (cause == null) {
        continue;
      }
      if (exception.getCause() == null) {
        exception.initCause(cause);
      } else {
        exception.addSuppressed(cause);
      }
    }
    throw exception;
  }

  /** Matches a position in a JavaParser message, such as " at line 3, column 1". */
  private static final Pattern MESSAGE_POSITION =
      Pattern.compile("\\s+at line (\\d+), column (\\d+)");

  /**
   * Returns a description of a problem in fixture text, including its position in the fixture text.
   *
   * @param problem a problem that JavaParser found in the block that {@link #parseFixture} creates
   * @param numLines the number of lines of fixture text
   * @return a description of {@code problem}
   */
  private static String describeFixtureProblem(Problem problem, int numLines) {
    String message = problem.getMessage();
    // The token at which the problem occurs.
    Token token = null;
    Throwable cause = problem.getCause().orElse(null);
    if (cause instanceof ParseException) {
      ParseException e = (ParseException) cause;
      Token current = e.currentToken;
      if (current != null && current.next != null) {
        if (current.kind == RBRACE && expectsOnlyEof(e)) {
          // A "}" in the fixture text closed the block, and more text follows it.
          token = current;
          message = "Unmatched \"}\".";
        } else {
          // The parser accepted `current` and rejected the token after it.
          token = current.next;
        }
      }
    }

    // The position of the problem in the block.
    Position position;
    if (token != null) {
      position = new Position(token.beginLine, token.beginColumn);
    } else {
      position =
          problem.getLocation().flatMap(TokenRange::toRange).map(range -> range.begin).orElse(null);
    }
    // Some messages, such as those for lexical errors, contain a position in the block.  Remove it,
    // because it is not a position in the fixture text.
    Matcher matcher = MESSAGE_POSITION.matcher(message);
    if (matcher.find()) {
      if (position == null) {
        position =
            new Position(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
      }
      message = matcher.replaceFirst("");
    }
    if (position == null) {
      return message;
    }

    int line = position.line;
    int column = position.column;
    if (line > numLines) {
      return "At end of text: " + message + " (Randoop adds \"}\" after the fixture text.)";
    }
    if (line == 1) {
      // Account for the "{" that precedes the first line.
      column--;
    }
    return String.format("Line %d, column %d: %s", line, column, message);
  }

  /**
   * Returns true if the only token that the parser expected was the end of input.
   *
   * @param e a parse exception
   * @return true if {@code e} reports that the parser expected only the end of input
   */
  private static boolean expectsOnlyEof(ParseException e) {
    int[][] expected = e.expectedTokenSequences;
    return expected != null
        && expected.length == 1
        && expected[0].length == 1
        && expected[0][0] == EOF;
  }
}
