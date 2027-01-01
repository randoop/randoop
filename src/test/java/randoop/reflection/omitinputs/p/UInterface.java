package randoop.reflection.omitinputs.p;

/** Input for testing omitmethod patterns. Declares a non-generic method. */
public interface UInterface {
  default String u(String x) {
    return "UInterface";
  }
}
