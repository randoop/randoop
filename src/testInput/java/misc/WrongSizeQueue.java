package misc;

import java.util.AbstractQueue;
import java.util.Collections;
import java.util.Iterator;

/**
 * A queue that initially contains 1 element, but that always says that it is empty. Therefore, the
 * inherited method {@code remove()} violates its specification, which is to throw {@code
 * NoSuchElementException} if the queue is empty.
 */
public class WrongSizeQueue extends AbstractQueue<String> {

  /** The only element of this queue, or null if the element has been removed. */
  private String element = "element";

  /** Creates a WrongSizeQueue. */
  public WrongSizeQueue() {}

  @Override
  public int size() {
    return 0;
  }

  @Override
  public Iterator<String> iterator() {
    return Collections.emptyIterator();
  }

  @Override
  public boolean offer(String s) {
    return false;
  }

  @Override
  public String peek() {
    return element;
  }

  @Override
  public String poll() {
    String result = element;
    element = null;
    return result;
  }
}
