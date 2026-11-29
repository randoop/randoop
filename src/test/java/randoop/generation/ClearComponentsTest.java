package randoop.generation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;
import org.plumelib.util.SIList;
import randoop.condition.RandoopSpecificationError;
import randoop.generation.literaltfidf.ScopeToLiteralStatistics;
import randoop.main.GenInputsAbstract;
import randoop.main.OptionsCache;
import randoop.operation.TypedOperation;
import randoop.reflection.DefaultReflectionPredicate;
import randoop.reflection.OmitMethodsPredicate;
import randoop.reflection.OperationExtractor;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.test.Check;
import randoop.test.DummyCheckGenerator;
import randoop.test.ErrorRevealingChecks;
import randoop.test.TestCheckGenerator;
import randoop.test.TestChecks;
import randoop.types.ClassOrInterfaceType;
import randoop.util.Randomness;

/**
 * Tests of {@link ForwardGenerator#clearComponents}, of the state that it resets, and of the {@code
 * --clear} option.
 */
public class ClearComponentsTest {

  /** A class under test whose method creates new primitive values. */
  public static class Adder {
    /**
     * Returns the sum of the arguments.
     *
     * @param x an integer
     * @param y an integer
     * @return the sum of the arguments
     */
    public static int add(int x, int y) {
      return x + y;
    }
  }

  /** A class under test whose constructor creates a non-primitive value. */
  public static class Box {
    /** The boxed value. */
    public final int value;

    /**
     * Creates a Box.
     *
     * @param value the boxed value
     */
    public Box(int value) {
      this.value = value;
    }
  }

  private static OptionsCache optionsCache;

  @BeforeClass
  public static void setup() {
    optionsCache = new OptionsCache();
    optionsCache.saveState();
  }

  @After
  public void restore() {
    optionsCache.restoreState();
  }

  /** Primitive values that were in the component set before a clear can be added after it. */
  @Test
  public void primitivesAreAddedAgainAfterClear() throws Exception {
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Adder.class, componentMgr);

    for (int i = 0; i < 100; i++) {
      gen.step();
    }
    Set<Sequence> primitivesBeforeClear = nonSeedPrimitives(componentMgr, seeds);
    assertFalse(primitivesBeforeClear.isEmpty());

    gen.clearComponents();
    assertTrue(nonSeedPrimitives(componentMgr, seeds).isEmpty());

    for (int i = 0; i < 100; i++) {
      gen.step();
    }
    Set<Sequence> primitivesAfterClear = nonSeedPrimitives(componentMgr, seeds);
    primitivesAfterClear.retainAll(primitivesBeforeClear);
    assertFalse(primitivesAfterClear.isEmpty());
  }

  /** Clearing the component set keeps Orienteering's details of the retained sequences only. */
  @Test
  public void orienteeringRetainsDetailsOfRetainedSequences() {
    Sequence seed = Sequence.createSequenceForPrimitive(1);
    Sequence generated = Sequence.createSequenceForPrimitive(2);
    OrienteeringSelection selector = new OrienteeringSelection(Collections.singleton(seed));
    selector.createdExecutableSequence(new ExecutableSequence(generated));
    // Selecting the seed changes its weight.
    selector.selectInputSequence(SIList.from(Collections.singletonList(seed)));
    Double seedWeight = selector.getWeight(seed);
    assertNotNull(seedWeight);

    assertTrue(selector.hasDetails(seed));
    assertTrue(selector.hasDetails(generated));

    selector.componentsCleared(Collections.singleton(seed));
    assertEquals(seedWeight, selector.getWeight(seed));
    assertNull(selector.getWeight(generated));
    assertTrue(selector.hasDetails(seed));
    assertFalse(selector.hasDetails(generated));
  }

  /** Clearing the component set keeps the small-tests weights of the retained sequences only. */
  @Test
  public void smallTestsRetainsWeightsOfRetainedSequences() {
    Sequence seed = Sequence.createSequenceForPrimitive(1);
    Sequence generated = Sequence.createSequenceForPrimitive(2);
    SmallTestsSequenceSelection selector = new SmallTestsSequenceSelection();
    selector.selectInputSequence(SIList.from(Arrays.asList(seed, generated)));
    assertNotNull(selector.getWeight(seed));
    assertNotNull(selector.getWeight(generated));

    selector.componentsCleared(Collections.singleton(seed));
    assertNotNull(selector.getWeight(seed));
    assertNull(selector.getWeight(generated));
  }

  /** A selector reports whether it has stored data since the last clear. */
  @Test
  public void selectorsReportDataSinceClear() {
    Sequence seed = Sequence.createSequenceForPrimitive(1);
    Sequence candidate = Sequence.createSequenceForPrimitive(2);
    SIList<Sequence> candidates = SIList.from(Arrays.asList(seed, candidate));

    SmallTestsSequenceSelection smallTests = new SmallTestsSequenceSelection();
    assertFalse(smallTests.hasDataSinceClear());
    smallTests.selectInputSequence(candidates);
    assertTrue(smallTests.hasDataSinceClear());
    smallTests.componentsCleared(Collections.singleton(seed));
    assertFalse(smallTests.hasDataSinceClear());

    OrienteeringSelection orienteering = new OrienteeringSelection(Collections.singleton(seed));
    assertFalse(orienteering.hasDataSinceClear());
    orienteering.selectInputSequence(candidates);
    assertTrue(orienteering.hasDataSinceClear());
    orienteering.componentsCleared(Collections.singleton(seed));
    assertFalse(orienteering.hasDataSinceClear());
  }

  /**
   * After a clear, sequences created before the clear can be created again to rebuild the component
   * set, but are not output as tests again.
   */
  @Test
  public void sequencesAreCreatedAgainButNotOutputAfterClear() throws Exception {
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Box.class, componentMgr);
    gen.setTestPredicate(eSeq -> true);
    gen.limits.attempted_limit = 100;

    gen.createAndClassifySequences();
    Set<Sequence> outputBeforeClear = new HashSet<>();
    for (ExecutableSequence eSeq : gen.outRegressionSeqs) {
      outputBeforeClear.add(eSeq.sequence);
    }
    for (ExecutableSequence eSeq : gen.outErrorSeqs) {
      outputBeforeClear.add(eSeq.sequence);
    }
    assertFalse(outputBeforeClear.isEmpty());
    Set<Sequence> poolBeforeClear = new HashSet<>(componentMgr.getAllGeneratedSequences());

    gen.clearComponents();

    for (int i = 0; i < 1000; i++) {
      ExecutableSequence eSeq = gen.step();
      if (eSeq != null) {
        assertFalse(outputBeforeClear.contains(eSeq.sequence));
      }
    }
    Set<Sequence> recreated = new HashSet<>(componentMgr.getAllGeneratedSequences());
    recreated.removeAll(seeds);
    recreated.retainAll(poolBeforeClear);
    recreated.retainAll(outputBeforeClear);
    assertFalse(recreated.isEmpty());
  }

  /** After a clear, a sequence that was created but not output before the clear can be output. */
  @Test
  public void sequencesNotOutputCanBeOutputAfterClear() throws Exception {
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Box.class, componentMgr);

    // step() does not classify the sequences that it returns, so no sequence is output.
    Set<Sequence> createdBeforeClear = new HashSet<>();
    for (int i = 0; i < 100; i++) {
      ExecutableSequence eSeq = gen.step();
      if (eSeq != null) {
        createdBeforeClear.add(eSeq.sequence);
      }
    }

    gen.clearComponents();

    Set<Sequence> createdAgain = new HashSet<>();
    for (int i = 0; i < 1000; i++) {
      ExecutableSequence eSeq = gen.step();
      if (eSeq != null && createdBeforeClear.contains(eSeq.sequence)) {
        createdAgain.add(eSeq.sequence);
      }
    }
    assertFalse(createdAgain.isEmpty());
  }

  /**
   * Clearing the component set discards the generator's record of the sequences created before the
   * clear, but they still count as generated.
   */
  @Test
  public void clearDiscardsCreatedSequences() throws Exception {
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Box.class, componentMgr);

    for (int i = 0; i < 100; i++) {
      gen.step();
    }
    int numCreatedBeforeClear = gen.numGeneratedSequences();
    assertTrue(numCreatedBeforeClear > 0);
    assertEquals(numCreatedBeforeClear, gen.getAllSequences().size());

    gen.clearComponents();
    assertTrue(gen.getAllSequences().isEmpty());
    assertEquals(numCreatedBeforeClear, gen.numGeneratedSequences());

    for (int i = 0; i < 100; i++) {
      gen.step();
    }
    assertFalse(gen.getAllSequences().isEmpty());
    assertEquals(numCreatedBeforeClear + gen.getAllSequences().size(), gen.numGeneratedSequences());
  }

  /** {@link ForwardGenerator#step} clears the component set when it reaches {@code --clear}. */
  @Test
  public void stepClearsAtCountThreshold() throws Exception {
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    GenInputsAbstract.clear_memory = Long.MAX_VALUE;
    ForwardGenerator gen = createGenerator(Box.class, componentMgr);
    int numSeeds = componentMgr.numGeneratedSequences();
    GenInputsAbstract.clear = numSeeds + 3;

    List<TypedOperation> operations = new ArrayList<>(gen.operations);
    int numClears = 0;
    for (int i = 0; i < 1000; i++) {
      // One step can add several sequences, so the count can pass the threshold in one step.
      if (componentMgr.numGeneratedSequences() >= GenInputsAbstract.clear) {
        // With no operations, a step creates no sequence, so the step's only effect is the clear.
        gen.operations.clear();
        assertNull(gen.step());
        assertEquals(numSeeds, componentMgr.numGeneratedSequences());
        assertTrue(gen.getAllSequences().isEmpty());
        gen.operations.addAll(operations);
        numClears++;
      } else {
        gen.step();
      }
    }
    assertTrue(numClears > 0);
  }

  /** {@link ForwardGenerator#step} clears the component set when memory is low. */
  @Test
  public void stepClearsAtMemoryThreshold() throws Exception {
    GenInputsAbstract.clear_memory = 0;
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Box.class, componentMgr);
    // After a clear, a step does not clear until a sequence has been created.
    gen.clearComponents();
    int numSeeds = componentMgr.numGeneratedSequences();

    for (int i = 0; i < 100 && gen.getAllSequences().isEmpty(); i++) {
      gen.step();
    }
    assertFalse(gen.getAllSequences().isEmpty());
    assertTrue(componentMgr.numGeneratedSequences() > numSeeds);

    // With no operations, a step creates no sequence, so the step's only effect is the clear.
    gen.operations.clear();
    assertNull(gen.step());
    assertEquals(numSeeds, componentMgr.numGeneratedSequences());
    assertTrue(gen.getAllSequences().isEmpty());
  }

  /**
   * When memory is low, {@link ForwardGenerator#step} clears if the input selector has stored data
   * since the last clear, or if the history has grown, even though the component set has not.
   */
  @Test
  public void stepClearsAtMemoryThresholdWhenSelectorOrHistoryGrows() throws Exception {
    GenInputsAbstract.input_selection = GenInputsAbstract.InputSelectionMode.ORIENTEERING;
    GenInputsAbstract.clear_memory = 0;
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Box.class, componentMgr);
    OrienteeringSelection selector = (OrienteeringSelection) gen.getInputSequenceSelector();

    gen.clearComponents();
    // With no operations, a step creates no sequence.
    gen.operations.clear();
    int numComponents = componentMgr.numGeneratedSequences();

    // The selector grows, but the component set and history do not.
    // A clear discards the selector's details of a sequence that is not retained.
    Sequence notRetained = Sequence.createSequenceForPrimitive(4242);
    assertFalse(seeds.contains(notRetained));
    selector.selectInputSequence(SIList.from(Collections.singletonList(notRetained)));
    assertTrue(selector.hasDetails(notRetained));
    assertTrue(selector.hasDataSinceClear());

    assertNull(gen.step());
    assertEquals(numComponents, componentMgr.numGeneratedSequences());
    assertTrue(gen.getAllSequences().isEmpty());
    assertFalse(selector.hasDetails(notRetained));
    assertFalse(selector.hasDataSinceClear());

    // The history grows, but the component set and selector do not.
    gen.getAllSequences().add(notRetained);
    assertFalse(selector.hasDataSinceClear());
    assertNull(gen.step());
    assertTrue(gen.getAllSequences().isEmpty());
  }

  /** A parameterless operation is used again after a clear. */
  @Test
  public void parameterlessOperationIsUsedAgainAfterClear() throws Exception {
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Adder.class, componentMgr);
    // The parameterless operation is the constructor of Adder.
    Sequence newAdder = null;
    for (int i = 0; i < 100 && newAdder == null; i++) {
      gen.step();
      for (Sequence s : componentMgr.getAllGeneratedSequences()) {
        if (s.getLastVariable().getType().getRuntimeClass() == Adder.class) {
          newAdder = s;
        }
      }
    }
    assertNotNull(newAdder);

    gen.clearComponents();
    assertFalse(componentMgr.getAllGeneratedSequences().contains(newAdder));

    for (int i = 0; i < 100 && !componentMgr.getAllGeneratedSequences().contains(newAdder); i++) {
      gen.step();
    }
    assertTrue(componentMgr.getAllGeneratedSequences().contains(newAdder));
  }

  /**
   * Clearing the component set via the generator keeps each weighted selector's weights of literals
   * and discards its weights of generated sequences.
   */
  @Test
  public void generatorClearUpdatesSelectorWeights() throws Exception {
    checkGeneratorClearUpdatesSelectorWeights(GenInputsAbstract.InputSelectionMode.ORIENTEERING);
    checkGeneratorClearUpdatesSelectorWeights(GenInputsAbstract.InputSelectionMode.SMALL_TESTS);
  }

  /**
   * Checks that {@link ForwardGenerator#clearComponents} keeps the selector's weight of a literal
   * and discards its weight of a generated sequence.
   *
   * @param inputSelection the value for {@link GenInputsAbstract#input_selection}
   * @throws RandoopSpecificationError if a specification of the class cannot be evaluated
   */
  private static void checkGeneratorClearUpdatesSelectorWeights(
      GenInputsAbstract.InputSelectionMode inputSelection) throws RandoopSpecificationError {
    GenInputsAbstract.input_selection = inputSelection;
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Adder.class, componentMgr);
    InputSequenceSelector selector = gen.getInputSequenceSelector();

    for (int i = 0; i < 100; i++) {
      gen.step();
    }
    Set<Sequence> generatedSequences = nonSeedPrimitives(componentMgr, seeds);
    assertFalse(generatedSequences.isEmpty());
    Sequence generated = generatedSequences.iterator().next();

    GenInputsAbstract.literals_level = GenInputsAbstract.ClassLiteralsMode.CLASS;
    Sequence literal = Sequence.createSequenceForPrimitive(4242);
    assertFalse(generatedSequences.contains(literal));
    ScopeToLiteralStatistics literals = new ScopeToLiteralStatistics();
    literals.incrementNumUses(ClassOrInterfaceType.forClass(Adder.class), literal, 1);
    componentMgr.setScopeToLiteralStatistics(literals);

    // Selecting a sequence caches its weight (and, for Orienteering, changes it).
    selector.selectInputSequence(SIList.from(Collections.singletonList(literal)));
    selector.selectInputSequence(SIList.from(Collections.singletonList(generated)));
    Double literalWeight = getWeight(selector, literal);
    assertNotNull(literalWeight);
    assertNotNull(getWeight(selector, generated));

    gen.clearComponents();
    assertEquals(literalWeight, getWeight(selector, literal));
    assertNull(getWeight(selector, generated));
  }

  /**
   * Returns the weight that the given selector has cached for the given sequence, or null.
   *
   * @param selector an {@link OrienteeringSelection} or a {@link SmallTestsSequenceSelection}
   * @param sequence a sequence
   * @return the weight that the selector has cached for the sequence, or null
   */
  private static @Nullable Double getWeight(InputSequenceSelector selector, Sequence sequence) {
    if (selector instanceof OrienteeringSelection) {
      return ((OrienteeringSelection) selector).getWeight(sequence);
    } else if (selector instanceof SmallTestsSequenceSelection) {
      return ((SmallTestsSequenceSelection) selector).getWeight(sequence);
    } else {
      throw new IllegalArgumentException("Not a weighted selector: " + selector);
    }
  }

  /**
   * {@link ForwardGenerator#step} clears the component set when the number of generated sequences
   * reaches {@code --clear}, and generation continues afterward.
   */
  @Test
  public void stepClearsAtThreshold() throws Exception {
    ComponentManager componentMgr = new ComponentManager(SeedSequences.defaultSeeds(), IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Box.class, componentMgr);
    GenInputsAbstract.clear = 10;

    int numClears = 0;
    int numCreatedAfterClear = 0;
    for (int i = 0; i < 300; i++) {
      boolean willClear = componentMgr.numGeneratedSequences() >= GenInputsAbstract.clear;
      ExecutableSequence eSeq = gen.step();
      if (willClear) {
        numClears++;
        assertTrue(componentMgr.numGeneratedSequences() < GenInputsAbstract.clear);
      }
      if (numClears > 0 && eSeq != null) {
        numCreatedAfterClear++;
      }
    }
    assertTrue(numClears > 1);
    assertTrue(numCreatedAfterClear > 0);
  }

  /**
   * {@link ForwardGenerator#step} clears the component set when the number of generated sequences
   * exceeds {@code --clear}, not only when it equals it, and retains the seeds.
   */
  @Test
  public void stepClearsAboveThreshold() throws Exception {
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Box.class, componentMgr);
    GenInputsAbstract.clear = 10;

    Set<Sequence> added = new HashSet<>();
    for (int i = 0; i <= GenInputsAbstract.clear; i++) {
      Sequence s = Sequence.createSequenceForPrimitive(1_000_000 + i);
      componentMgr.addGeneratedSequence(s);
      added.add(s);
    }
    assertEquals(GenInputsAbstract.clear + 1, componentMgr.numGeneratedSequences());

    gen.step();

    Set<Sequence> afterStep = componentMgr.getAllGeneratedSequences();
    assertTrue(afterStep.containsAll(seeds));
    for (Sequence s : added) {
      assertFalse(afterStep.contains(s));
    }
  }

  /**
   * After a clear, a sequence that was output as a regression test before the clear is output again
   * if it now reveals a failure, but only once.
   */
  @Test
  public void regressionSequenceIsOutputAsErrorOnceAfterClear() throws Exception {
    Set<Sequence> seeds = SeedSequences.defaultSeeds();
    ComponentManager componentMgr = new ComponentManager(seeds, IS_PUBLIC);
    ForwardGenerator gen = createGenerator(Box.class, componentMgr);
    gen.setTestPredicate(eSeq -> true);
    gen.limits.attempted_limit = 100;

    gen.createAndClassifySequences();
    assertTrue(gen.outErrorSeqs.isEmpty());
    Set<Sequence> regressionBeforeClear = new HashSet<>();
    for (ExecutableSequence eSeq : gen.outRegressionSeqs) {
      regressionBeforeClear.add(eSeq.sequence);
    }
    assertFalse(regressionBeforeClear.isEmpty());
    int numRegression = gen.outRegressionSeqs.size();

    // From now on, every sequence reveals a failure.
    gen.setTestCheckGenerator(new FailingCheckGenerator());
    gen.clearComponents();
    gen.limits.attempted_limit = 1100;
    gen.createAndClassifySequences();
    assertEquals(numRegression, gen.outRegressionSeqs.size());
    Set<Sequence> errorAfterClear = new HashSet<>();
    for (ExecutableSequence eSeq : gen.outErrorSeqs) {
      errorAfterClear.add(eSeq.sequence);
    }
    Set<Sequence> regressionThenError = new HashSet<>(errorAfterClear);
    regressionThenError.retainAll(regressionBeforeClear);
    assertFalse(regressionThenError.isEmpty());

    gen.clearComponents();
    for (int i = 0; i < 1000; i++) {
      ExecutableSequence eSeq = gen.step();
      if (eSeq != null) {
        assertFalse(errorAfterClear.contains(eSeq.sequence));
      }
    }
  }

  /** A check generator whose checks indicate that every sequence reveals a failure. */
  private static class FailingCheckGenerator extends TestCheckGenerator {
    @Override
    public TestChecks<?> generateTestChecks(ExecutableSequence eseq) {
      return new ErrorRevealingChecks(
          new Check() {
            @Override
            public String toCodeStringPreStatement() {
              return "";
            }

            @Override
            public String toCodeStringPostStatement() {
              return "org.junit.Assert.fail();";
            }
          });
    }
  }

  /**
   * Returns a generator for the given class.
   *
   * @param c the class under test
   * @param componentMgr the component set
   * @return a generator for the given class
   * @throws RandoopSpecificationError if a specification of the class cannot be evaluated
   */
  private static ForwardGenerator createGenerator(Class<?> c, ComponentManager componentMgr)
      throws RandoopSpecificationError {
    Randomness.setSeed(0);
    GenInputsAbstract.literals_level = GenInputsAbstract.ClassLiteralsMode.NONE;
    GenInputsAbstract.progressdisplay = false;

    ClassOrInterfaceType classType = ClassOrInterfaceType.forClass(c);
    List<TypedOperation> operations =
        new ArrayList<>(
            OperationExtractor.operations(
                classType,
                new DefaultReflectionPredicate(new HashSet<>()),
                OmitMethodsPredicate.NO_OMISSION,
                IS_PUBLIC));
    ForwardGenerator gen =
        new ForwardGenerator(
            operations,
            new LinkedHashSet<>(),
            new GenInputsAbstract.Limits(),
            componentMgr,
            Collections.singleton(classType));
    gen.setTestCheckGenerator(new DummyCheckGenerator());
    return gen;
  }

  /**
   * Returns the sequences in the component set that create a primitive value and are not seeds.
   *
   * @param componentMgr the component set
   * @param seeds the seed sequences
   * @return the non-seed primitive sequences in the component set
   */
  private static Set<Sequence> nonSeedPrimitives(
      ComponentManager componentMgr, Set<Sequence> seeds) {
    Set<Sequence> result = new HashSet<>();
    for (Sequence s : componentMgr.getAllGeneratedSequences()) {
      if (s.size() == 1 && s.getLastVariable().getType().isPrimitive() && !seeds.contains(s)) {
        result.add(s);
      }
    }
    return result;
  }
}
