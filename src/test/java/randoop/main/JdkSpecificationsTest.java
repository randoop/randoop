package randoop.main;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import randoop.condition.ExecutableSpecification;
import randoop.condition.SpecificationCollection;

/** Tests the specifications of JDK classes that are built into Randoop. */
public class JdkSpecificationsTest {

  /** Randoop finds the JDK specification files. */
  @Test
  public void findsSpecificationFiles() {
    boolean found = false;
    for (Path file : new GenTests().getJDKSpecificationFiles()) {
      assertTrue(file.toString(), file.toString().endsWith(".json"));
      found |= file.endsWith("java-util-EnumMap.json");
    }
    assertTrue("java-util-EnumMap.json not found", found);
  }

  /** The JDK specification files load on the running JDK, and Randoop uses their contents. */
  @Test
  public void specificationsLoad() throws Exception {
    List<Path> files = new ArrayList<>(new GenTests().getJDKSpecificationFiles());
    try (SpecificationCollection collection = SpecificationCollection.create(null, files)) {
      Method compareTo = Comparable.class.getDeclaredMethod("compareTo", Object.class);
      ExecutableSpecification specification = collection.getExecutableSpecification(compareTo);
      assertFalse(specification.isEmpty());
    }
  }
}
