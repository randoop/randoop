package randoop.sequence;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.checkerframework.checker.initialization.qual.UnknownInitialization;
import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.plumelib.util.SIList;
import org.plumelib.util.StringsPlume;
import randoop.Globals;
import randoop.SubTypeSet;
import randoop.generation.DemandDrivenInputCreator;
import randoop.main.GenInputsAbstract;
import randoop.main.RandoopBug;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.RandoopInstantiationError;
import randoop.reflection.TypeInstantiator;
import randoop.types.ClassOrInterfaceType;
import randoop.types.JavaTypes;
import randoop.types.Type;
import randoop.types.UnreadableTypes;
import randoop.util.Log;

/**
 * A collection of sequences that makes it efficient to ask for all the sequences that create a
 * value of a given type. This implements Randoop's pool. A SequenceCollection is the main field of
 * {@link randoop.generation.ComponentManager}.
 *
 * <p>To find all the sequences that create values of a given type, Randoop first uses the {@code
 * SubTypeSet} to find the set {@code T} of feasible subtypes, and returns the range of {@code T}
 * (that is, all the sequences mapped to by any t&isin;T) in the sequence map.
 */
public final class SequenceCollection {

  /** The demand-driven input creator that finds sequences for types not in this collection. */
  private @MonotonicNonNull DemandDrivenInputCreator demandDrivenInputCreator = null;

  // When Randoop kept all previously-generated sequences together, in a single
  // collection, profiling showed that finding these sequences was a bottleneck in generation.
  /** For each type, all the sequences that produce one or more values of exactly the given type. */
  private Map<Type, LinkedHashSet<Sequence>> sequenceMap = new LinkedHashMap<>();

  /**
   * A set of all the types that can be created with the sequences in this. This is the same as
   * {@code sequenceMap.keySet()}, but provides additional operations.
   */
  private SubTypeSet typeSet = new SubTypeSet(false);

  /**
   * A set of all the types that can be created with the sequences in this, and all their
   * supertypes, except each type that {@link #accessibility} considers inaccessible and each type
   * whose declaration reflection cannot read. {@link #typeInstantiator} chooses type arguments from
   * this set. A generated test must be able to name each type argument, and {@link
   * TypeInstantiator} rejects an instantiation that uses an unreadable type.
   */
  private final Set<Type> typesAndSupertypes = new TreeSet<>();

  /**
   * The number of times that {@link #typesAndSupertypes} has changed. It increases whenever a type
   * is added to {@link #typesAndSupertypes} or this collection is cleared.
   *
   * <p>A client can compare two values of this count to cheaply tell whether the types used by
   * {@link #typeInstantiator} have changed; for example, {@link
   * randoop.generation.DemandDrivenInputCreator} retries a type whose generic producers could not
   * be instantiated only after this count changes. This is a counter rather than the size of {@link
   * #typesAndSupertypes} because a clear followed by additions can restore the size with different
   * types.
   */
  private int typesModificationCount = 0;

  /** Determines which types {@link #typesAndSupertypes} contains. */
  private final AccessibilityPredicate accessibility;

  /** Instantiates generic operations using the types in {@link #typesAndSupertypes}. */
  private final TypeInstantiator typeInstantiator = new TypeInstantiator(typesAndSupertypes);

  /**
   * The values created by the sequences in this collection that consist of a single initialization
   * of a primitive or String value.
   *
   * <p>Each value in the collection is a primitive wrapper or a String.
   */
  private final Set<Object> primitiveValues = new HashSet<>();

  /**
   * Number of (type, sequence) entries in the collection: sum of sizes of all values in
   * sequenceMap.
   */
  private int sequenceCount = 0;

  /**
   * The number of calls to {@link #add} that changed this collection since it was created or last
   * cleared.
   */
  private int numSequencesAdded = 0;

  /**
   * SUT-parameter types that are not SUT-returned types. {@link
   * randoop.generation.DemandDrivenInputCreator} will create sequences for these types, and for
   * each instantiation of a raw type in this set, when no existing instances are available.
   */
  private final Set<Type> sutParameterOnlyTypes = new HashSet<>();

  /** Checks the representation invariant. */
  private void checkRep(@UnknownInitialization(SequenceCollection.class) SequenceCollection this) {
    if (!GenInputsAbstract.debug_checks) {
      return;
    }
    if (sequenceMap.size() != typeSet.size()) {
      String b =
          "sequenceMap.keySet()="
              + Globals.lineSep
              + sequenceMap.keySet()
              + ", typeSet.types="
              + Globals.lineSep
              + typeSet.types;
      throw new IllegalStateException(b);
    }
  }

  /**
   * Returns the number of distinct (type, sequence) entries in this collection. {@link #add} adds
   * one entry for each active value of the sequence's last statement whose type does not already
   * have an entry for the sequence, so this number can exceed the number of distinct sequences in
   * this collection.
   *
   * @return the number of (type, sequence) entries in this collection
   */
  public int size() {
    return sequenceCount;
  }

  /**
   * Returns the number of calls to {@link #add} that changed this collection since it was created
   * or last cleared, including calls by {@code addAll}. A call changes this collection if some
   * variable of the last statement of its sequence is declared at an active index and the (type,
   * sequence) entry for that variable is not already in this collection.
   *
   * @return the number of calls to {@link #add} that changed this collection since it was created
   *     or last cleared
   */
  public int numSequencesAdded() {
    return numSequencesAdded;
  }

  /**
   * Removes all sequences from this collection. Retains the SUT-parameter-only types, the
   * demand-driven input creator, and the type instantiator.
   */
  public void clear() {
    Log.logPrintf("Clearing sequence collection.%n");
    this.sequenceMap = new LinkedHashMap<>();
    this.typeSet = new SubTypeSet(false);
    this.typesAndSupertypes.clear();
    this.primitiveValues.clear();
    this.typesModificationCount++;
    this.sequenceCount = 0;
    this.numSequencesAdded = 0;
    checkRep();
  }

  /** Create a new, empty collection that considers every type to be accessible. */
  public SequenceCollection() {
    this(new ArrayList<>(0));
  }

  /**
   * Create a new collection that considers every type to be accessible, and add the given initial
   * sequences.
   *
   * @param initialSequences the initial collection of sequences
   */
  public SequenceCollection(Collection<Sequence> initialSequences) {
    this(initialSequences, AccessibilityPredicate.IS_ANY);
  }

  /**
   * Create a new collection and add the given initial sequences.
   *
   * @param initialSequences the initial collection of sequences
   * @param accessibility determines which types {@link #getTypeInstantiator} can use as type
   *     arguments
   */
  @SuppressWarnings("this-escape") // checkRep does not leak this
  public SequenceCollection(
      Collection<Sequence> initialSequences, AccessibilityPredicate accessibility) {
    if (initialSequences == null) {
      throw new IllegalArgumentException("initialSequences is null.");
    }
    this.accessibility = accessibility;
    this.sequenceMap = new LinkedHashMap<>();
    this.typeSet = new SubTypeSet(false);
    this.sequenceCount = 0;
    addAll(initialSequences);
    checkRep();
  }

  /**
   * Add all the given sequences to this collection.
   *
   * @param col the sequences to add
   */
  public void addAll(Collection<? extends Sequence> col) {
    for (Sequence s : col) {
      add(s);
    }
  }

  /**
   * Add all the given sequences to this collection.
   *
   * @param col the sequences to add
   */
  public void addAll(SIList<Sequence> col) {
    for (Sequence s : col) {
      add(s);
    }
  }

  /**
   * Add all the given sequences to this collection.
   *
   * @param components the sequences to add
   */
  public void addAll(SequenceCollection components) {
    for (Collection<Sequence> s : components.sequenceMap.values()) {
      addAll(s);
    }
  }

  /**
   * Add a sequence to this collection. This method considers only the variables of the last
   * statement of the sequence: its result and its inputs. If such a variable has type T and is
   * declared at index i, and sequence[i].isActive==true, then the sequence is seen as creating a
   * useful value of type T (and if the user later queries for all sequences that create a T, the
   * sequence will be in the collection returned by the query). How a value is deemed useful or not
   * is left up to the client.
   *
   * <p>A variable that an earlier statement declares and that the last statement does not use is
   * not an output of the sequence, even if its statement is active. Therefore, this method does not
   * treat a variable as an output when a method side-effects that variable without receiving it
   * explicitly, but that case probably isn't important/common.
   *
   * @param sequence the sequence to add to this collection
   * @return true if this collection changed; that is, if some variable of the last statement of
   *     {@code sequence} is declared at an active index and the (type, sequence) entry for that
   *     variable was not already in this collection
   */
  @RequiresNonNull("this.sequenceMap")
  public boolean add(Sequence sequence) {
    boolean changed = false;
    // Record the value only if the sequence is selectable for it, i.e., its output is active.
    if (sequence.size() == 1 && sequence.isActive(0)) {
      Type outType = sequence.getLastVariable().getType();
      Statement statement = sequence.getStatement(0);
      if ((outType.isPrimitive() || outType.equals(JavaTypes.STRING_TYPE))
          && statement.isNonreceivingInitialization()) {
        // NonreceiverTerm converts a primitive value to the wrapper class of its declared type, so
        // this is the value that the statement produces when executed.
        primitiveValues.add(statement.getValue());
      }
    }
    List<Type> formalTypes = sequence.getTypesForLastStatement();
    List<Variable> arguments = sequence.getVariablesOfLastStatement();
    assert formalTypes.size() == arguments.size();
    for (int i = 0; i < formalTypes.size(); i++) {
      Variable argument = arguments.get(i);
      Type formalType = formalTypes.get(i);
      assert formalType.isAssignableFrom(argument.getType())
          : formalType.getBinaryName()
              + " should be assignable from "
              + argument.getType().getBinaryName();
      if (sequence.isActive(argument.getDeclIndex())) {
        boolean typesChanged = false;
        if (formalType.isClassOrInterfaceType()) {
          // This adds all the accessible supertypes, not just immediate ones.
          for (Type supertype : ((ClassOrInterfaceType) formalType).getSupertypesInclusive()) {
            if (addTypeArgumentCandidate(supertype)) {
              typesChanged = true;
            }
          }
        } else {
          typesChanged = addTypeArgumentCandidate(formalType);
        }
        if (typesChanged) {
          typesModificationCount++;
        }
        typeSet.add(formalType);
        if (updateCompatibleMap(sequence, formalType)) {
          changed = true;
        }
      }
    }
    if (changed) {
      numSequencesAdded++;
    }
    checkRep();
    return changed;
  }

  /**
   * Adds {@code type} to {@link #typesAndSupertypes} if {@code type} is accessible and reflection
   * can read its declaration.
   *
   * @param type a type
   * @return true if {@link #typesAndSupertypes} changed
   */
  private boolean addTypeArgumentCandidate(Type type) {
    // For efficiency, first test whether the set already contains the type, which is the common
    // case.
    return !typesAndSupertypes.contains(type)
        && accessibility.isAccessible(type)
        && UnreadableTypes.findReadError(type) == null
        && typesAndSupertypes.add(type);
  }

  /**
   * Adds the given types to the set of SUT-parameter types that are not SUT-returned types.
   *
   * @param types types that are not returned from SUT operations
   */
  public void addSutParameterOnlyTypes(Set<Type> types) {
    if (types == null) {
      throw new IllegalArgumentException("given SUT-parameter-only types are null.");
    }
    sutParameterOnlyTypes.addAll(types);
  }

  /**
   * Sets the demand-driven input creator to generate sequences for SUT-parameter types that are not
   * SUT-returned types.
   *
   * @param demandDrivenInputCreator the demand-driven input creator to use
   */
  public void setDemandDrivenInputCreator(DemandDrivenInputCreator demandDrivenInputCreator) {
    this.demandDrivenInputCreator = demandDrivenInputCreator;
  }

  /**
   * Add the entry (type, sequence) to {@link #sequenceMap}, if it is not already present.
   *
   * @param sequence the sequence
   * @param type the {@link Type}
   * @return true if the entry was added; false if it was already present
   */
  @RequiresNonNull("this.sequenceMap")
  private boolean updateCompatibleMap(Sequence sequence, Type type) {
    Set<Sequence> sequences = this.sequenceMap.computeIfAbsent(type, __ -> new LinkedHashSet<>());
    boolean added = sequences.add(sequence);
    if (added) {
      sequenceCount++;
      Log.logPrintf(
          "Added sequence #%d of type %s of length %d%n", sequences.size(), type, sequence.size());
    } else {
      Log.logPrintf(
          "Didn't add duplicate sequence of type %s of length %d (collection has %d sequences)%n",
          type, sequence.size(), sequences.size());
    }
    return added;
  }

  /**
   * Returns all sequences whose types match with the given type.
   *
   * <p>If exactMatch==true returns only sequences that declare values of the exact class specified;
   * if exactMatch==false returns sequences declaring values of cls or any other class that can be
   * used as a cls (i.e. a subclass of cls).
   *
   * @param type the type desired for the sequences being sought
   * @param exactMatch the flag to indicate whether an exact type match is required
   * @param onlyReceivers if true, only return sequences that can be used as a method call receiver.
   *     Otherwise, return all sequences.
   * @param useDemandDriven if true, use the demand-driven input creator to find sequences for
   *     missing types. Otherwise, only return sequences that are already available in the
   *     collection.
   * @return list of sequence objects that are of type 'type' and abide by the constraints defined
   *     by the parameters
   */
  public SIList<Sequence> getSequencesForType(
      Type type, boolean exactMatch, boolean onlyReceivers, boolean useDemandDriven) {

    if (type == null) {
      throw new IllegalArgumentException("type cannot be null.");
    }

    Log.logPrintf(
        "getSequencesForType(%s, %s, %s, useDemandDriven=%s)%n",
        type, exactMatch, onlyReceivers, useDemandDriven);

    List<SIList<Sequence>> resultList = new ArrayList<>();

    if (exactMatch) {
      Collection<Sequence> l = this.sequenceMap.get(type);
      if (l != null) {
        resultList.add(SIList.from(l));
      }
    } else {
      for (Type compatibleType : typeSet.getMatches(type)) {
        Log.logPrintf(
            "candidate compatibleType (isNonreceiverType=%s): %s%n",
            compatibleType.isNonreceiverType(), compatibleType);
        if (!(onlyReceivers && compatibleType.isNonreceiverType())) {
          @SuppressWarnings("nullness:assignment") // map key
          @NonNull Set<Sequence> newMethods = this.sequenceMap.get(compatibleType);
          Log.logPrintf("  Adding %d methods.%n", newMethods.size());
          resultList.add(SIList.from(newMethods));
        }
      }
    }

    if (useDemandDriven && GenInputsAbstract.call_non_sut_methods && resultList.isEmpty()) {

      assert demandDrivenInputCreator != null
          : "@AssumeAssertion(nullness)"; // useDemandDriven==true
      if (demandDrivenInputCreator.isUninstantiableType(type)) {
        Log.logPrintf("Skipping demand-driven input creation for uninstantiable type %s%n", type);
        return SIList.empty();
      }

      if (type.isNonreceiverType()) {
        Log.logPrintf("Skipping demand-driven creation for nonreceiver type %s%n", type);
        return SIList.empty();
      }

      // We know that demand-driven input creation is enabled.
      // If the type is a SUT-parameter-only type, attempt to find a sequence for it.
      // A raw SUT-parameter-only type, such as that of the outer instance of an inner class of a
      // generic class, stands for each of its instantiations.
      if (sutParameterOnlyTypes.contains(type)
          || sutParameterOnlyTypes.contains(type.getRawtype())) {
        Log.logPrintf("DemandDrivenInputCreator will try to find a sequence for type %s.%n", type);
        SIList<Sequence> sequencesForType;
        try {
          @SuppressWarnings(
              "nullness:contracts.precondition") // demandDrivenInputCreator.secondarySequenceCollection.sequenceMap is non-null because GenInputsAbstract.call_non_sut_methods is true
          SIList<Sequence> sequencesForTypeTmp =
              demandDrivenInputCreator.createSequencesForType(type, exactMatch, onlyReceivers);
          sequencesForType = sequencesForTypeTmp;
        } catch (RandoopInstantiationError e) {
          // Thrown only if --fail-on-generation-error is set; GenTests reports it.
          throw e;
        } catch (Exception e) {
          String msg =
              String.format(
                  "Demand-driven input creation threw an exception in"
                      + " getSequencesForType(%s, %s, %s)",
                  type, exactMatch, onlyReceivers);
          Log.logPrintln(msg);
          throw new RandoopBug(msg, e);
        }
        Log.logPrintf(
            "Demand-driven input creation found %s for type %s%n",
            StringsPlume.nPlural(sequencesForType.size(), "sequence"), type);
        if (!sequencesForType.isEmpty()) {
          resultList.add(sequencesForType);
        }
      }
    }

    if (resultList.isEmpty()) {
      Log.logPrintf("getSequencesForType: found no sequences matching type %s%n", type);
    }
    SIList<Sequence> selector = SIList.concat(resultList);
    Log.logPrintf("getSequencesForType(%s) => %s sequences.%n", type, selector.size());
    return selector;
  }

  /**
   * Returns all sequences whose types match the parameter type, per {@code exactMatch}.
   *
   * <p>Like {@code #getSequencesForType(Type,boolean,boolean,boolean)}, with {@code
   * useDemandDriven} set to true.
   *
   * @param type the type desired for the sequences being sought
   * @param exactMatch the flag to indicate whether an exact type match is required
   * @param onlyReceivers if true, only return sequences that can be used as a method call receiver
   * @return list of sequence objects that are of type {@code type} and abide by the constraints
   *     defined by nullOk
   */
  public SIList<Sequence> getSequencesForType(
      Type type, boolean exactMatch, boolean onlyReceivers) {
    return getSequencesForType(type, exactMatch, onlyReceivers, true);
  }

  /**
   * Returns the set of all sequences in this collection.
   *
   * @return the set of all sequences in this collection
   */
  public Set<Sequence> getAllSequences() {
    Set<Sequence> result = new LinkedHashSet<>();
    for (Collection<Sequence> a : sequenceMap.values()) {
      result.addAll(a);
    }
    return result;
  }

  /**
   * Returns true if this collection contains a sequence that consists of a single initialization to
   * the given value.
   *
   * @param value a primitive wrapper or a String
   * @return true if this collection contains a sequence that consists of a single initialization to
   *     the given value
   */
  public boolean containsPrimitiveValue(Object value) {
    return primitiveValues.contains(value);
  }

  /**
   * Returns the number of times that the types used by {@link #getTypeInstantiator} have changed.
   * If two calls return the same number, then the type instantiator used the same types between
   * them.
   *
   * @return the number of times that the types used by the type instantiator have changed
   */
  public int getTypesModificationCount() {
    return typesModificationCount;
  }

  /**
   * Returns the type instantiator for this collection, which instantiates type parameters using the
   * types of the sequences in this collection and their supertypes.
   *
   * @return the type instantiator for this collection
   */
  public TypeInstantiator getTypeInstantiator() {
    return typeInstantiator;
  }

  /**
   * Returns the {@link SequenceCollection#demandDrivenInputCreator} that creates sequences for
   * types that are SUT-parameters but not SUT-returned.
   *
   * @return the {@link DemandDrivenInputCreator} that creates sequences for types that are
   *     SUT-parameters but not SUT-returned
   */
  @SuppressWarnings(
      "nullness:return") // only called when GenInputsAbstract.call_non_sut_methods==true
  public DemandDrivenInputCreator getDemandDrivenInputCreator() {
    return demandDrivenInputCreator;
  }

  /** Logs the contents of this collection to the log file. */
  public void log() {
    if (!Log.isLoggingOn()) {
      return;
    }
    for (Type t : sequenceMap.keySet()) {
      Collection<Sequence> a = sequenceMap.get(t);
      int asize = a.size();
      Log.logPrintf("Type %s: %d sequences%n", t, asize);
      int index = 0;
      for (Sequence s : a) {
        Log.logPrintf("  #%d: %s%n", index, s.toString().trim().replace("\n", "\n       "));
        index++;
      }
    }
  }
}
