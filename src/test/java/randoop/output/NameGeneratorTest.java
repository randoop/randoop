package randoop.output;

import static org.junit.Assert.assertEquals;

import java.util.Locale;
import org.junit.Test;

/** Tests {@link NameGenerator}. */
public class NameGeneratorTest {

  /** Tests that a name contains only ASCII digits, even if the default locale uses other digits. */
  @Test
  public void asciiDigitsInEveryLocale() {
    Locale defaultLocale = Locale.getDefault();
    try {
      // This locale specifies Arabic-Indic digits.
      Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"));
      assertEquals("Test0", new NameGenerator("Test").next());
      assertEquals("test001", new NameGenerator("test", 1, 100).next());
    } finally {
      Locale.setDefault(defaultLocale);
    }
  }
}
