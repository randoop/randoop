package randoop.reflection.omitinputs.p;

import java.util.List;

/** Input for testing omitmethod patterns. The parameter type of {@code l} is parameterized. */
public interface LInterface {
  default String l(List<String> x) {
    return "LInterface";
  }
}
