package randoop.instrument;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.CoreMatchers.isA;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.MalformedInputException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.ExpectedException;
import org.plumelib.options.Options;
import org.plumelib.options.Options.ArgException;

/** Tests for the {@link ReplaceCallAgent}. */
public class ReplaceCallAgentTest {
  @Rule public ExpectedException thrown = ExpectedException.none();

  /** The value of {@link ReplaceCallAgent#replacement_file} before the test. */
  private Path origReplacementFile;

  /** The value of {@link ReplaceCallAgent#dont_transform} before the test. */
  private Path origDontTransform;

  /** The value of {@link ReplaceCallAgent#disable_default_replacement} before the test. */
  private List<String> origDisableDefaultReplacement;

  /** The value of {@link ReplaceCallAgent#disable_default_replacements_file} before the test. */
  private Path origDisableDefaultReplacementsFile;

  /** Saves the agent's options, which each test changes. */
  @Before
  public void saveOptions() {
    origReplacementFile = ReplaceCallAgent.replacement_file;
    origDontTransform = ReplaceCallAgent.dont_transform;
    origDisableDefaultReplacement = ReplaceCallAgent.disable_default_replacement;
    origDisableDefaultReplacementsFile = ReplaceCallAgent.disable_default_replacements_file;
  }

  /** Restores the agent's options. */
  @After
  @SuppressWarnings("nullness:monotonic") // restores the options' original values, possibly null
  public void restoreOptions() {
    ReplaceCallAgent.replacement_file = origReplacementFile;
    ReplaceCallAgent.dont_transform = origDontTransform;
    ReplaceCallAgent.disable_default_replacement = origDisableDefaultReplacement;
    ReplaceCallAgent.disable_default_replacements_file = origDisableDefaultReplacementsFile;
  }

  /**
   * Parses an agent argument string as the agent does, and checks that it sets the replacement file
   * and the exclusion file to the given values.
   *
   * @param agentArgs an agent argument string
   * @param replacementFile the expected replacement file
   * @param dontTransform the expected exclusion file
   * @throws ArgException if {@code agentArgs} cannot be parsed
   */
  private static void checkParse(String agentArgs, Path replacementFile, Path dontTransform)
      throws ArgException {
    // Start from options that have different values.
    ReplaceCallAgent.replacement_file = Paths.get("other");
    ReplaceCallAgent.dont_transform = Paths.get("other");
    String[] targetArgs =
        new Options(ReplaceCallAgent.class).parse(true, ReplaceCallAgent.tokenize(agentArgs));

    assertArrayEquals(new String[0], targetArgs);
    assertEquals(replacementFile, ReplaceCallAgent.replacement_file);
    assertEquals(dontTransform, ReplaceCallAgent.dont_transform);
  }

  @Test
  public void removeDisabledReplacementsTest() throws IOException, ReplacementFileException {
    Path defaultFile = Paths.get("build/resources/main/default-replacements.txt");
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(defaultFile);
    int originalSize = map.size();
    MethodSignature exit = MethodSignature.of("java.lang.System.exit(int)");
    MethodSignature size = MethodSignature.of("java.util.ArrayList.size()");
    assertTrue(map.containsKey(exit));
    assertFalse(map.containsKey(size));

    Set<MethodSignature> disabled = new LinkedHashSet<>(Arrays.asList(exit, size));
    Set<MethodSignature> unmatched = ReplaceCallAgent.removeDisabledReplacements(map, disabled);

    assertEquals(Collections.singleton(size), unmatched);
    assertFalse(map.containsKey(exit));
    assertFalse(map.containsKey(size));
    assertEquals(originalSize - 1, map.size());
  }

  /**
   * Skips the current test if the absolute form of the given path cannot be passed to {@link
   * Options#parse}, which rejects a value that contains whitespace and both kinds of quote. The
   * absolute path includes the current directory, which may contain whitespace or quotes.
   *
   * @param path a relative or absolute path
   */
  private static void assumeParseable(Path path) {
    String absolute = path.toAbsolutePath().toString();
    boolean hasWhitespace = absolute.chars().anyMatch(Character::isWhitespace);
    assumeFalse(
        "Options.parse() rejects a value with whitespace and both kinds of quote: " + absolute,
        hasWhitespace && absolute.indexOf('\'') != -1 && absolute.indexOf('"') != -1);
  }

  /**
   * Sets the agent's options to the given files, creates an agent argument string from them, and
   * checks that parsing the string yields the absolute forms of the files. Skips the test if either
   * absolute path cannot be parsed.
   *
   * @param replacementFile the replacement file
   * @param dontTransformFile the exclusion file
   * @throws ArgException if the agent argument string cannot be parsed
   */
  private static void checkCreateAgentArgs(Path replacementFile, Path dontTransformFile)
      throws ArgException {
    assumeParseable(replacementFile);
    assumeParseable(dontTransformFile);
    ReplaceCallAgent.replacement_file = replacementFile;
    ReplaceCallAgent.dont_transform = dontTransformFile;
    String args = ReplaceCallAgent.createAgentArgs();

    checkParse(args, replacementFile.toAbsolutePath(), dontTransformFile.toAbsolutePath());
  }

  @Test
  public void createAgentArgsTest() throws ArgException {
    Path replacementFile = Paths.get("my replacements.txt");
    Path dontTransformFile = Paths.get("dont-transform.txt");
    Path disabledFile = Paths.get("don't replace.txt");
    assumeParseable(replacementFile);
    assumeParseable(dontTransformFile);
    assumeParseable(disabledFile);
    ReplaceCallAgent.replacement_file = replacementFile;
    ReplaceCallAgent.dont_transform = dontTransformFile;
    ReplaceCallAgent.disable_default_replacement =
        new ArrayList<>(
            Arrays.asList("java.lang.System.exit(int)", "a.B.m(int, java.lang.String)"));
    ReplaceCallAgent.disable_default_replacements_file = disabledFile;
    String args = ReplaceCallAgent.createAgentArgs();
    String[] expected = {
      "--replacement-file",
      replacementFile.toAbsolutePath().toString(),
      "--dont-transform",
      dontTransformFile.toAbsolutePath().toString(),
      "--disable-default-replacement=java.lang.System.exit(int)",
      "--disable-default-replacement=a.B.m(int, java.lang.String)",
      "--disable-default-replacements-file",
      disabledFile.toAbsolutePath().toString()
    };
    assertArrayEquals(expected, ReplaceCallAgent.tokenize(args));

    checkParse(args, replacementFile.toAbsolutePath(), dontTransformFile.toAbsolutePath());
  }

  @Test
  public void createAgentArgsDoubleQuoteTest() throws ArgException {
    // Windows does not permit a double quote in a filename.
    assumeFalse(System.getProperty("os.name").startsWith("Windows"));
    // The only special character in each filename is a double quote.
    checkCreateAgentArgs(Paths.get("my\"replacements\".txt"), Paths.get("my\"dont\"transform.txt"));
  }

  @Test
  public void createAgentArgsBothQuotesTest() throws ArgException {
    // Windows does not permit a double quote in a filename.
    assumeFalse(System.getProperty("os.name").startsWith("Windows"));
    // The filenames contain both kinds of quote.  They contain no whitespace, because
    // Options.parse() rejects a value that contains whitespace and both kinds of quote.
    // checkCreateAgentArgs() skips the test if the current directory contains whitespace.
    checkCreateAgentArgs(Paths.get("my'replacements\".txt"), Paths.get("don't\"transform\".txt"));
  }

  @Test
  public void createAgentArgsCommaDashTest() throws ArgException {
    // Options.parse() splits an option token at ",-", so a filename containing ",-" must not be
    // attached to its option by "=".
    checkCreateAgentArgs(Paths.get("my,-replacements.txt"), Paths.get("dont,-transform.txt"));
  }

  @Test
  public void parseWhitespaceSeparated() throws ArgException {
    checkParse(
        "--replacement-file=r.txt  --dont-transform=d.txt", Paths.get("r.txt"), Paths.get("d.txt"));
  }

  @Test
  public void parseCommaSeparated() throws ArgException {
    checkParse(
        "--replacement-file=r.txt,--dont-transform=d.txt", Paths.get("r.txt"), Paths.get("d.txt"));
  }

  @Test
  public void parseQuoted() throws ArgException {
    checkParse(
        "--replacement-file='my r.txt' --dont-transform=\"my d.txt\"",
        Paths.get("my r.txt"),
        Paths.get("my d.txt"));
    // Quotes may surround part of a value, and a quoted value may contain the other quote.
    checkParse(
        "--replacement-file=dir/'my r.txt' \"--dont-transform=it's d.txt\"",
        Paths.get("dir/my r.txt"),
        Paths.get("it's d.txt"));
  }

  @Test
  public void getJarPathFromURLTest() throws MalformedURLException {
    URL url = new URL("jar:file:/home/u/my%20tools/replacecall.jar!/randoop/instrument/A.class");
    assertEquals(
        Paths.get("/home/u/my tools/replacecall.jar").toString(),
        ReplaceCallAgent.getJarPathFromURL(url));
  }

  @Test
  public void loadExclusionsTest() throws IOException {
    String contents = "// comment\njava.lang\n\n  org.example.  \n";
    assertEquals(
        new LinkedHashSet<>(Arrays.asList("java.lang.", "org.example.")),
        ReplaceCallAgent.loadExclusions(new StringReader(contents), "exclusions.txt"));
  }

  @Test
  public void loadExclusionsInvalidEncodingTest() throws IOException {
    byte[] latin1Bytes = "java.lang\norg.café\n".getBytes(ISO_8859_1);
    thrown.expect(IOException.class);
    thrown.expectMessage("invalidencoding.txt: invalid character encoding");
    thrown.expectCause(isA(MalformedInputException.class));
    ReplaceCallAgent.loadExclusions(
        new InputStreamReader(new ByteArrayInputStream(latin1Bytes), UTF_8.newDecoder()),
        "invalidencoding.txt");
  }
}
