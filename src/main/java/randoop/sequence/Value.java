package randoop.sequence;

import java.lang.reflect.Array;
import java.util.Map;
import java.util.StringJoiner;
import java.util.WeakHashMap;
import java.util.regex.Pattern;
import org.plumelib.util.StringsPlume;
import randoop.ExecutionOutcome;
import randoop.NormalExecution;
import randoop.contract.EnumValue;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.types.JavaTypes;
import randoop.types.NonParameterizedType;
import randoop.types.Type;
import randoop.util.JavaLangNames;
import randoop.util.Log;

/** Utility methods to work with values in test sequences. */
public final class Value {

  /** Matches the (empty) position between a high surrogate and a backslash. */
  private static final Pattern HIGH_SURROGATE_BACKSLASH =
      Pattern.compile("(?<=[\\x{D800}-\\x{DBFF}])(?=\\\\)");

  /** Do not instantiate. */
  private Value() {
    throw new UnsupportedOperationException("Do not instantiate");
  }

  /**
   * Given a primitive, boxed primitive, String, Enum, or Class, or the value {@code null}, returns
   * a String that can be used in Java source to represent it.
   *
   * @param value the value to create a String representation for. The value's type must be a
   *     primitive type, a String, Enum, Class, or null.
   * @return a string representing code for the given value
   */
  public static String toCodeString(Object value) {

    if (value == null) {
      return "null";
    }

    Type valueType = Type.forClass(value.getClass());
    assert (valueType.isNonreceiverType() || valueType.isEnum())
        : "expecting nonreceiver type or enum: " + valueType;

    if (valueType.isString()) {
      String escaped = StringsPlume.escapeJava(value.toString());
      if (!stringLengthOk(escaped)) {
        throw new StringTooLongException(escaped);
      }
      // Javac 17 and later misread an escaped backslash that follows a high surrogate: they treat
      // its second character as the start of a Unicode escape if the letter "u" follows it.  So,
      // make the backslash start a new string literal.
      String[] pieces = HIGH_SURROGATE_BACKSLASH.split(value.toString());
      if (pieces.length == 1) {
        return "\"" + escaped + "\""; // + "/*length=" + escaped.length() + "*/"
      }
      StringJoiner literals = new StringJoiner("\" + \"", "(\"", "\")");
      for (String piece : pieces) {
        literals.add(StringsPlume.escapeJava(piece));
      }
      return literals.toString();
    }

    if (valueType.getRuntimeClass().equals(Class.class)) {
      String canonicalName = ((Class<?>) value).getCanonicalName();
      if (canonicalName == null || canonicalName.equals("null")) {
        return "null";
      } else {
        return canonicalName + ".class";
      }
    }

    if (valueType.isEnum()) {
      return new EnumValue((Enum<?>) value).getValueName();
    }

    // conditions below require primitive types
    if (valueType.isBoxedPrimitive()) {
      valueType = ((NonParameterizedType) valueType).toPrimitive();
    }

    if (valueType.equals(JavaTypes.CHAR_TYPE)) {
      // XXX This won't always work!
      if (value.equals(' ')) {
        return "' '";
      } else if (value.equals('\'')) {
        return "'\\''";
      }
      return "\'" + StringsPlume.escapeJava(value.toString()) + "\'";
    }

    if (valueType.equals(JavaTypes.BOOLEAN_TYPE)) {
      return value.toString();
    }

    // numeric types
    String rep;
    if (valueType.equals(JavaTypes.DOUBLE_TYPE)) {
      Double d = (Double) value;
      if (d.isNaN()) {
        return JavaLangNames.nameInTest(Double.class) + ".NaN";
      } else if (d.equals(Double.POSITIVE_INFINITY)) {
        return JavaLangNames.nameInTest(Double.class) + ".POSITIVE_INFINITY";
      } else if (d.equals(Double.NEGATIVE_INFINITY)) {
        return JavaLangNames.nameInTest(Double.class) + ".NEGATIVE_INFINITY";
      }
      rep = d.toString() + "d";
    } else if (valueType.equals(JavaTypes.FLOAT_TYPE)) {
      Float f = (Float) value;
      if (f.isNaN()) {
        return JavaLangNames.nameInTest(Float.class) + ".NaN";
      } else if (f.equals(Float.POSITIVE_INFINITY)) {
        return JavaLangNames.nameInTest(Float.class) + ".POSITIVE_INFINITY";
      } else if (f == Float.NEGATIVE_INFINITY) {
        return JavaLangNames.nameInTest(Float.class) + ".NEGATIVE_INFINITY";
      }
      rep = f.toString() + "f";
    } else if (valueType.equals(JavaTypes.LONG_TYPE)) {
      rep = value.toString() + "L";
    } else if (valueType.equals(JavaTypes.BYTE_TYPE)) {
      rep = "(byte)" + value.toString();
    } else if (valueType.equals(JavaTypes.SHORT_TYPE)) {
      rep = "(short)" + value.toString();
    } else if (valueType.equals(JavaTypes.INT_TYPE)) {
      rep = value.toString();
    } else {
      throw new RandoopBug("type should be a nonreceiver type: " + valueType);
    }

    // if a negative number parenthesize to avoid problems in casts
    if (rep.charAt(0) == '-') {
      return "(" + rep + ")";
    }

    return rep;
  }

  /**
   * Returns true if the value is a string that may NOT be asserted over, because it is (likely to
   * be) nondeterministic or is too long.
   *
   * @param o the value to test, which may or may not be a string
   * @return true if the value is an unassertable string, false if not a string, false if a string
   *     that may be asserted over
   */
  public static boolean isUnassertableString(Object o) {
    if (!(o instanceof String)) {
      return false;
    }
    String str = (String) o;

    // Don't create assertions over strings that look like raw object references.
    if (looksLikeObjectToString(str)) {
      return true;
    }

    // Don't create assertions over long strings.  Long strings can cause the generated unit tests
    // to be unreadable and/or non-compilable due to Java restrictions on String literals.
    if (!escapedStringLengthOk(str)) {
      Log.logPrintf(
          "Ignoring a string that exceeds the maximum length of %d%n",
          GenInputsAbstract.string_maxlen);
      return true;
    }

    return false;
  }

  /**
   * The pattern for strings that look like the output of a call to {@code Object.toString()}.
   *
   * <p>This regex is more efficient than a more complete one that matches against {@code
   * "<em>classname</em>@<em>hex</em>"}. This regex almost always works and is a faster check.
   */
  private static final Pattern OBJECT_TOSTRING_PATTERN = Pattern.compile("@[0-9a-h]{1,8}");

  /**
   * Returns true if the given string looks like it came from a call of Object.toString(); in other
   * words, it contains {@code "@<em>hex</em>"}. Such strings are rarely useful in generation
   * because they contain non-reproducible hash strings.
   *
   * @param s the string
   * @return true if string appears to be default toString output, false otherwise
   */
  public static boolean looksLikeObjectToString(String s) {
    if (s == null) {
      throw new IllegalArgumentException("s is null");
    }
    return OBJECT_TOSTRING_PATTERN.matcher(s).find();
  }

  /**
   * Returns true if the given string is no longer than the --string-maxlen=N parameter.
   *
   * @param s the string
   * @return true if the string length is reasonable for generated tests, false otherwise
   * @see GenInputsAbstract#string_maxlen
   */
  public static boolean stringLengthOk(String s) {
    return s.length() <= GenInputsAbstract.string_maxlen;
  }

  /**
   * Used to increase performance of {@link #escapedStringLengthOk}. Valid only for the value of
   * {@link GenInputsAbstract#string_maxlen} stored in {@link #escapedStringLengthOkCachedMaxlen}.
   */
  private static Map<String, Boolean> escapedStringLengthOkCached = new WeakHashMap<>();

  /** The value of {@link GenInputsAbstract#string_maxlen} for which the cache is valid. */
  private static int escapedStringLengthOkCachedMaxlen = GenInputsAbstract.string_maxlen;

  /**
   * Returns true if the given string, when quoted for inclusion in a Java program, is no longer
   * than the --string-maxlen=N parameter.
   *
   * <p>If Randoop generates tests using strings that are too long, this can result in
   * non-compilable tests due to the JVM's limit on the length of a string.
   *
   * @param s the string
   * @return true if the string length is reasonable for generated tests, false otherwise
   * @see GenInputsAbstract#string_maxlen
   */
  public static boolean escapedStringLengthOk(String s) {
    if (s == null) {
      throw new IllegalArgumentException();
    }

    int length = s.length();

    // Optimization: if length greater than maxlen, return false right away.
    if (length > GenInputsAbstract.string_maxlen) {
      return false;
    }

    // Cached results are stale if string_maxlen has changed since they were computed.
    if (escapedStringLengthOkCachedMaxlen != GenInputsAbstract.string_maxlen) {
      escapedStringLengthOkCached.clear();
      escapedStringLengthOkCachedMaxlen = GenInputsAbstract.string_maxlen;
    }

    // Optimization: return cached value if available.
    // String caches its hash code, so this is a cheap operation.
    Boolean b = escapedStringLengthOkCached.get(s);
    if (b != null) {
      return b;
    }

    // Optimization: if the string is definitely short enough, return true right away.
    // If a string's length is less than 1/6 * maxlen, it's definitely short enough, since
    // the worst that could happen is that every character in s is unicode and is
    // expanded to "\u0000" format, blowing up the length to s.length() * 6.
    if (length * 6 < GenInputsAbstract.string_maxlen) {
      return true;
    }

    boolean result = stringLengthOk(StringsPlume.escapeJava(s));
    escapedStringLengthOkCached.put(s, result);
    return result;
  }

  // TODO: Add a command-line  parameter specifically for arrays.
  /**
   * Returns true if the given array is shorter than the --string-maxlen=N parameter.
   *
   * @param a the string
   * @return true if the array length is less than the bound
   */
  public static boolean arrayLengthOk(Object a) {
    if (a == null) {
      throw new IllegalArgumentException();
    }
    return Array.getLength(a) <= GenInputsAbstract.string_maxlen;
  }

  /**
   * Returns true if the given value is not longer than the --string-maxlen=N parameter.
   *
   * @param v a value
   * @return true if the value's size is less than the bound
   */
  public static boolean valueSizeOk(Object v) {
    if (v == null) {
      return true;
    }
    if (v instanceof String) {
      return escapedStringLengthOk((String) v);
    }
    if (v.getClass().isArray()) {
      return arrayLengthOk(v);
    }
    return true;
  }

  /**
   * Returns true if the value returned by the last statement is not too large.
   *
   * @param eseq an executable sequence that has been executed
   * @return true if the final result value's size is less than the bound
   */
  public static boolean lastValueSizeOk(ExecutableSequence eseq) {
    Sequence seq = eseq.sequence;
    int lastIndex = seq.size() - 1;
    ExecutionOutcome lastResult = eseq.getResult(lastIndex);
    if (lastResult instanceof NormalExecution) {
      Object lastValue = ((NormalExecution) lastResult).getRuntimeValue();
      return valueSizeOk(lastValue);
    }
    return true;
  }
}
