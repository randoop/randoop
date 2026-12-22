package compileerr;

/**
 * Uses strings that contain a surrogate that is not part of a surrogate pair. In some strings, a
 * backslash follows a high surrogate; those are written as concatenations because {@code javac}
 * version 17 misreads them otherwise.
 */
public class LoneSurrogate {

  /** The value contains "u000a" preceded by a backslash. It does not contain a newline. */
  public String highBackslashEscape() {
    return "\ud800" + "\\u000a";
  }

  /** The value contains "u006e" preceded by a backslash. It does not contain a newline. */
  public String highBackslashValidEscape() {
    return "\ud800" + "\\u006e";
  }

  public String highBackslashesU() {
    return "x\ud800" + "\\\\u";
  }

  public String highBackslashHigh() {
    return "\ud800" + "\\\ud800" + "\\\udc00";
  }

  public String highAtEnd() {
    return "x\ud800";
  }

  public String lowBackslash() {
    return "\udc00\\u000a";
  }

  public String pairBackslash() {
    return "\ud83d\ude00\\u000a";
  }

  public char high() {
    return '\ud800';
  }

  public char low() {
    return '\udc00';
  }

  /** Randoop passes the literals of this class to this method. */
  public int length(String s) {
    return s.length();
  }
}
