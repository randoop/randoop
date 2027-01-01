package randoop.reflection.omitinputs.p;

/**
 * Input for testing omitmethod patterns. Implements {@code r(T)} of {@link RInterface} via {@link
 * COuter}, whose type parameter {@code T} stands for {@code String} here.
 */
public class CChild extends COuter<String, Integer>.Plain implements RInterface<String> {
  public CChild(COuter<String, Integer> outer) {
    outer.super();
  }
}
