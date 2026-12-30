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
    Locale formatLocale = Locale.getDefault(Locale.Category.FORMAT);
    Locale displayLocale = Locale.getDefault(Locale.Category.DISPLAY);
    try {
      // This locale specifies Arabic-Indic digits.
      Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"));
      assertEquals("Test0", new NameGenerator("Test").next());
      assertEquals("test001", new NameGenerator("test", 1, 100).next());
    } finally {
      // This call also sets the category-specific locales, so it must come first.
      Locale.setDefault(defaultLocale);
      Locale.setDefault(Locale.Category.FORMAT, formatLocale);
      Locale.setDefault(Locale.Category.DISPLAY, displayLocale);
    }
  }
}
