package randoop.reflection.omitinputs.p;

/** Input for testing omitmethod patterns. Declares a generic method. */
public interface UGenericInterface {
  <V extends String> String u(V x);
}
