package randoop.instrument;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.CoreMatchers.isA;
import static org.junit.Assert.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.MalformedInputException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.ExpectedException;

/** Tests for the {@link ReplacementFileReader}. */
public class ReplacementFileTest {
  @Rule public ExpectedException thrown = ExpectedException.none();

  @Test
  public void missingClassMethodTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/missingclassreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    String msg =
        "missingclassreplacement.txt:2: Bad replacement method: Class randoop.mock.Gamma not found"
            + " for line:"
            + " randoop.MethodReplacements.getAgentPath()"
            + " randoop.mock.Gamma.delta(alpha.beta.Gamma)";
    thrown.expectMessage(msg);
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void missingMethodMethodTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/missingmethodreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    String msg =
        "missingmethodreplacement.txt:2: Bad replacement method: Method"
            + " randoop.mock.java.awt.Component.delta() not found for line:"
            + " randoop.MethodReplacements.getAgentPath() randoop.mock.java.awt.Component.delta()";
    thrown.expectMessage(msg);
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void badFormatMethodTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/badformatreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    String msg =
        "badformatreplacement.txt:2: Error in replacement file: bad format for line: 19 ways"
            + " alpha.beta.Gamma.delta() 3 fine randoop.mock.alpha.beta.Gamma.delta() zip";
    thrown.expectMessage(msg);

    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void badSignatureMethodTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/badsignaturereplacement.txt");
    thrown.expect(ReplacementFileException.class);
    String msg =
        "badsignaturereplacement.txt:2: Bad original signature: Bad parameter type \"int x\" for"
            + " line: randoop.MethodReplacements.getAgentPath(int x)"
            + " randoop.mock.java.awt.Component.show()";
    thrown.expectMessage(msg);
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void badMethodNameMethodTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/badmethodnamereplacement.txt");
    thrown.expect(ReplacementFileException.class);
    String msg =
        "badmethodnamereplacement.txt:2: Bad original signature: Method signature expected, bad"
            + " fully-qualified method name \"java.awt.Component.1foo\" for line:"
            + " java.awt.Component.1foo(int) randoop.mock.java.awt.Component.show()";
    thrown.expectMessage(msg);
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void spaceBeforeParenMethodTest() throws IOException, ReplacementFileException {
    Path file =
        Paths.get("build/resources/test/randoop/instrument/spacebeforeparenreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    String msg =
        "spacebeforeparenreplacement.txt:2: Bad original signature: Method signature expected, bad"
            + " fully-qualified method name \"javax.mail.Service.connect \" for line:"
            + " javax.mail.Service.connect ()"
            + " randoop.mock.javax.mail.Service.connect(javax.mail.Service)";
    thrown.expectMessage(msg);
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void badReplacementSignatureMethodTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/badreplacementsignature.txt");
    thrown.expect(ReplacementFileException.class);
    String msg =
        "badreplacementsignature.txt:2: Bad replacement signature: Bad parameter type \"int x\""
            + " for line: randoop.MethodReplacements.getAgentPath()"
            + " randoop.mock.java.awt.Component.show(int x)";
    thrown.expectMessage(msg);
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void badClassFileMethodTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/badclassfilereplacement.txt");
    thrown.expect(ReplacementFileException.class);
    String msg =
        "badclassfilereplacement.txt:2: Bad original method: Unable to read"
            + " randoop.instrument.NotAClass: Error reading class file:"
            + " randoop/instrument/NotAClass.class: ";
    thrown.expectMessage(msg);
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void badClassFileConstructorTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/badclassfileconstructor.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "badclassfileconstructor.txt:2: Bad original method: Unable to read"
            + " randoop.instrument.NotAClass: Error reading class file:"
            + " randoop/instrument/NotAClass.class: ");
    thrown.expectMessage(
        "; also: Class randoop.instrument.NotAClass.Missing not found, for a constructor for line:"
            + " randoop.instrument.NotAClass.Missing(int) randoop.mock.java.awt.Component.show()");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void badArgTypeMethodTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/badargumenttypereplacement.txt");
    thrown.expect(ReplacementFileException.class);
    String msg =
        "badargumenttypereplacement.txt:2: Bad replacement method: Method"
            + " randoop.mock.java.awt.Component.show(alpha.beta.Gamma) not found for line:"
            + " randoop.MethodReplacements.getAgentPath()"
            + " randoop.mock.java.awt.Component.show(alpha.beta.Gamma)";
    thrown.expectMessage(msg);
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void nonStaticReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/nonstaticreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "nonstaticreplacement.txt:2: Replacement method must be public and static:"
            + " randoop.mock.java.util.RandomReplace.<init>()");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void instanceReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/instancereplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "instancereplacement.txt:2: Replacement method must be public and static:"
            + " java.lang.Object.hashCode()");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void instanceMethodReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/instancemethodreplacement.txt");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    assertEquals(1, map.size());
  }

  @Test
  public void receiverReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/receiverreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "receiverreplacement.txt:2: Replacement method int java.lang.Math.abs(int) must have"
            + " signature int abs(java.lang.String)");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void returnTypeReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/returntypereplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "returntypereplacement.txt:2: Replacement method int java.lang.Math.abs(int) must have"
            + " signature void abs(int)");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void privateReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/privatereplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "privatereplacement.txt:2: Replacement method must be public and static:"
            + " randoop.instrument.testmocks.MethodMocks.abs(int)");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void constructorReturnTypeReplacementTest() throws IOException, ReplacementFileException {
    Path file =
        Paths.get("build/resources/test/randoop/instrument/constructorreturntypereplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "constructorreturntypereplacement.txt:2: Replacement method java.lang.String"
            + " randoop.instrument.testmocks.MethodMocks.newObject() must have signature java.lang.Object"
            + " newObject()");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void nonPublicReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/nonpublicreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "nonpublicreplacement.txt:2: Replacement method must be public and static:"
            + " randoop.instrument.ReplacementTestMethods.packagePrivateNextInt(java.util.Random)");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void nonPublicClassReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/nonpublicclassreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "nonpublicclassreplacement.txt:2: Replacement class must be public:"
            + " randoop.instrument.NonPublicReplacementClass");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void interfaceReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/interfacereplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "interfacereplacement.txt:2: Replacement class must not be an interface:"
            + " randoop.instrument.ReplacementTestMethods$ReplacementInterface");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void missingReceiverReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/missingreceiverreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "missingreceiverreplacement.txt:2: Replacement method int"
            + " randoop.instrument.ReplacementTestMethods.nextIntWithoutReceiver() must have"
            + " signature int nextIntWithoutReceiver(java.util.Random)");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void wrongReturnReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/wrongreturnreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "wrongreturnreplacement.txt:2: Replacement method long"
            + " randoop.instrument.ReplacementTestMethods.nextIntReturningLong(java.util.Random)"
            + " must have signature int nextIntReturningLong(java.util.Random)");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void nonPublicMethodClassReplacementTest() throws IOException, ReplacementFileException {
    Path file =
        Paths.get("build/resources/test/randoop/instrument/nonpublicmethodclassreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "nonpublicmethodclassreplacement.txt:2: Replacement method must be public and static:"
            + " randoop.instrument.ReplacementTestMethods$PackagePrivateMethodClass.nextInt(java.util.Random)");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void nonPublicClassClassReplacementTest() throws IOException, ReplacementFileException {
    Path file =
        Paths.get("build/resources/test/randoop/instrument/nonpublicclassclassreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "nonpublicclassclassreplacement.txt:2: Replacement class must be public:"
            + " randoop.instrument.NonPublicReplacementClass");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void wrongReturnClassReplacementTest() throws IOException, ReplacementFileException {
    Path file =
        Paths.get("build/resources/test/randoop/instrument/wrongreturnclassreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "wrongreturnclassreplacement.txt:2: Replacement method"
            + " randoop.instrument.ReplacementTestMethods$WrongReturnClass.nextInt(java.util.Random)"
            + " must have return type int");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void missingReceiverClassReplacementTest() throws IOException, ReplacementFileException {
    Path file =
        Paths.get("build/resources/test/randoop/instrument/missingreceiverclassreplacement.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "missingreceiverclassreplacement.txt:2: Replacement method"
            + " randoop.instrument.ReplacementTestMethods$MissingReceiverClass.compareTo(java.lang.String)"
            + " has no matching original in java.lang.String");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void missingClassClassTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/missingclass.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "missingclass.txt:1: No package for replacement randoop.mock.Gamma found on classpath for"
            + " line: alpha.beta.Gamma randoop.mock.Gamma");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void classReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/classreplacement.txt");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    assertEquals(5, map.size());
  }

  @Test
  public void constructorReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/constructorreplacement.txt");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    assertEquals(1, map.size());
    assertEquals(
        MethodSignature.of("randoop.mock.java.util.RandomReplace.randomWithSeedZero()"),
        map.get(MethodSignature.of("java.util.Random.<init>()")));
  }

  @Test
  public void missingConstructorClassTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/missingconstructorclass.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "missingconstructorclass.txt:2: Bad original method: Class alpha.beta not found"
            + " (nor class alpha.beta.Gamma, for a constructor) for line: alpha.beta.Gamma(int)"
            + " randoop.mock.java.util.RandomReplace.randomWithSeedZero()");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void inheritedConstructorShorthandTest() throws IOException, ReplacementFileException {
    Path file =
        Paths.get("build/resources/test/randoop/instrument/inheritedconstructorshorthand.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "inheritedconstructorshorthand.txt:2: Bad original method:"
            + " Constructor java.lang.Integer.<init>() not found for line: java.lang.Integer()"
            + " randoop.mock.java.util.RandomReplace.randomWithSeedZero()");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void inheritedConstructorTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/inheritedconstructor.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "inheritedconstructor.txt:2: Bad original method: Constructor java.lang.Integer.<init>()"
            + " not found for line:"
            + " java.lang.Integer.<init>()"
            + " randoop.mock.java.util.RandomReplace.randomWithSeedZero()");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void missingMethodClassTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/missingmethodclass.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "missingmethodclass.txt:2: Bad original method: Class alpha.beta not found for line:"
            + " alpha.beta.gamma(int) randoop.mock.java.util.RandomReplace.randomWithSeedZero()");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void constructorReplacementFormsTest() throws IOException, ReplacementFileException {
    Path file =
        Paths.get("build/resources/test/randoop/instrument/constructorreplacementforms.txt");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    assertEquals(3, map.size());
    assertEquals(
        MethodSignature.of(
            "randoop.instrument.SampleReplacements.newStringBuilder(java.lang.String)"),
        map.get(MethodSignature.of("java.lang.StringBuilder.<init>(java.lang.String)")));
    assertEquals(
        MethodSignature.of(
            "randoop.instrument.SampleReplacements.newSimpleEntry(java.lang.Object,java.lang.Object)"),
        map.get(
            MethodSignature.of(
                "java.util.AbstractMap$SimpleEntry.<init>(java.lang.Object,java.lang.Object)")));
    assertEquals(
        MethodSignature.of("UnnamedPackageClass.make(int)"),
        map.get(MethodSignature.of("UnnamedPackageClass.<init>(int)")));
  }

  @Test
  public void nestedClassDotTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/nestedclassdot.txt");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    assertEquals(3, map.size());
    assertEquals(
        MethodSignature.of(
            "randoop.instrument.SampleReplacements.newSimpleEntry(java.lang.Object,java.lang.Object)"),
        map.get(
            MethodSignature.of(
                "java.util.AbstractMap$SimpleEntry.<init>(java.lang.Object,java.lang.Object)")));
    assertEquals(
        MethodSignature.of(
            "randoop.instrument.SampleReplacements.newSimpleEntry(java.util.Map$Entry)"),
        map.get(
            MethodSignature.of("java.util.AbstractMap$SimpleEntry.<init>(java.util.Map$Entry)")));
    assertEquals(
        MethodSignature.of("randoop.instrument.SampleReplacements$Middle$Inner.make()"),
        map.get(MethodSignature.of("randoop.instrument.SampleReplacements$Middle$Inner.<init>()")));
  }

  @Test
  public void methodOrConstructorTypoTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/methodorconstructortypo.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "methodorconstructortypo.txt:2: Bad original method: Method SimpleEntryy not found in"
            + " class java.util.AbstractMap (nor class java.util.AbstractMap.SimpleEntryy, for a constructor)");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void packageReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/packagereplacement.txt");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    assertEquals(75, map.size());

    Path defaultFile = Paths.get("build/resources/main/default-replacements.txt");
    Map<MethodSignature, MethodSignature> defaultMap =
        ReplacementFileReader.readReplacements(defaultFile);
    assertEquals(75, map.size());
  }

  @Test
  public void invalidEncodingTest() throws IOException, ReplacementFileException {
    byte[] latin1Bytes = "java.lang.String java.lang.Caf\u00e9\n".getBytes(ISO_8859_1);
    thrown.expect(IOException.class);
    thrown.expectMessage("invalidencoding.txt: invalid character encoding");
    thrown.expectCause(isA(MalformedInputException.class));
    ReplacementFileReader.readReplacements(
        new InputStreamReader(new ByteArrayInputStream(latin1Bytes), UTF_8.newDecoder()),
        "invalidencoding.txt");
  }

  @Test
  public void javaxMailReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/javaxmailreplacement.txt");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    assertEquals(4, map.size());
    assertEquals(
        MethodSignature.of("randoop.mock.javax.mail.Service.connect(javax.mail.Service)"),
        map.get(MethodSignature.of("javax.mail.Service.connect()")));
  }

  @Test
  public void trailingCommentReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/trailingcommentreplacement.txt");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    assertEquals(1, map.size());
    assertEquals(
        MethodSignature.of("randoop.mock.javax.mail.Service.connect(javax.mail.Service)"),
        map.get(MethodSignature.of("javax.mail.Service.connect()")));
  }

  @Test
  public void jcommanderReplacementTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/jcommanderreplacement.txt");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    assertEquals(1, map.size());
    assertEquals(
        MethodSignature.of(
            "randoop.mock.com.beust.jcommander.internal.Console.readPassword("
                + "com.beust.jcommander.internal.Console, boolean)"),
        map.get(MethodSignature.of("com.beust.jcommander.internal.Console.readPassword(boolean)")));
  }

  @Test
  public void doNotReplaceTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/donotreplace.txt");
    ReplacementFileReader.UserReplacements user = ReplacementFileReader.readUserReplacements(file);
    assertEquals(1, user.replacements.size());
    assertEquals(
        MethodSignature.of("randoop.mock.javax.mail.Service.connect(javax.mail.Service)"),
        user.replacements.get(MethodSignature.of("javax.mail.Service.connect()")));
    assertEquals(
        new LinkedHashSet<>(
            Arrays.asList(
                MethodSignature.of("java.util.Random.<init>()"),
                MethodSignature.of("java.lang.System.exit(int)"))),
        user.unreplaced);
  }

  @Test
  public void doNotReplaceNotUserTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/donotreplace.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "donotreplace.txt:2: DO-NOT-REPLACE is permitted only in a user replacement file");
    ReplacementFileReader.readReplacements(file);
  }

  @Test
  public void doNotReplaceConflictTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/donotreplaceconflict.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage(
        "donotreplaceconflict.txt:4: Method javax.mail.Service.connect() has both replacement"
            + " randoop.mock.javax.mail.Service.connect(javax.mail.Service) and DO-NOT-REPLACE");
    ReplacementFileReader.readUserReplacements(file);
  }

  @Test
  public void doNotReplaceMissingTest() throws IOException, ReplacementFileException {
    Path file = Paths.get("build/resources/test/randoop/instrument/donotreplacemissing.txt");
    thrown.expect(ReplacementFileException.class);
    thrown.expectMessage("donotreplacemissing.txt:2: Bad original method");
    ReplacementFileReader.readUserReplacements(file);
  }
}
