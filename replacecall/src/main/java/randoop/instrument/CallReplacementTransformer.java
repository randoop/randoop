package randoop.instrument;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.IllegalClassFormatException;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.bcel.Const;
import org.apache.bcel.classfile.ClassParser;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.classfile.StackMapEntry;
import org.apache.bcel.classfile.StackMapType;
import org.apache.bcel.generic.BranchInstruction;
import org.apache.bcel.generic.CPInstruction;
import org.apache.bcel.generic.ClassGen;
import org.apache.bcel.generic.Instruction;
import org.apache.bcel.generic.InstructionFactory;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.InvokeInstruction;
import org.apache.bcel.generic.JsrInstruction;
import org.apache.bcel.generic.LocalVariableGen;
import org.apache.bcel.generic.MethodGen;
import org.apache.bcel.generic.NEW;
import org.apache.bcel.generic.RET;
import org.apache.bcel.generic.ReturnInstruction;
import org.apache.bcel.generic.Select;
import org.apache.bcel.generic.Type;
import org.apache.bcel.generic.UnconditionalBranch;
import org.apache.bcel.verifier.structurals.UninitializedObjectType;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.plumelib.bcelutil.InstructionListUtils;
import org.plumelib.bcelutil.SimpleLog;
import org.plumelib.util.ArraysPlume;

/**
 * The {@code CallReplacementTransformer} replaces each call to method m1 by a call to method m2. It
 * is used by the ReplaceCallAgent.
 *
 * @see ReplaceCallAgent
 */
public class CallReplacementTransformer extends InstructionListUtils
    implements ClassFileTransformer {

  /** Debug information about which classes are transformed and why. */
  private static SimpleLog debug_transform =
      new SimpleLog(
          ReplaceCallAgent.debugPath + File.separator + "replacecall-transform-log.txt",
          ReplaceCallAgent.debug);

  /** Debug information on method mapping. */
  private static SimpleLog debug_map =
      new SimpleLog(
          ReplaceCallAgent.debugPath + File.separator + "replacecall-method_mapping.txt",
          ReplaceCallAgent.debug);

  // These fields are set in InstructionListUtils:
  //  * debugInstrument
  //  * pool

  /** Map from a method to its replacement. */
  private final Map<MethodSignature, MethodSignature> replacementMap;

  /** The list of package prefixes (package name + ".") to exclude from transformation. */
  private final Set<String> excludedPackagePrefixes;

  /**
   * Create a {@link CallReplacementTransformer} that transforms method calls in classes other than
   * those named in the given exclusion set.
   *
   * @param replacementMap the hash map with method replacements
   * @param excludedPackagePrefixes the period-terminated prefixes for packages from which classes
   *     should not be transformed
   */
  /*package*/ CallReplacementTransformer(
      Map<MethodSignature, MethodSignature> replacementMap, Set<String> excludedPackagePrefixes) {
    super();
    this.replacementMap = replacementMap;
    this.excludedPackagePrefixes = excludedPackagePrefixes;
    // debugInstrument.enabled = ReplaceCallAgent.debug;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Transforms the given class by replacing calls to methods with corresponding calls as
   * determined by {@link #replacementMap}.
   *
   * <p>Excludes bootloaded classes that are not AWT/Swing classes. Other exclusions are determined
   * by the set of {@link #excludedPackagePrefixes}.
   *
   * @see ReplaceCallAgent
   */
  @Override
  public byte @Nullable [] transform(
      @Nullable ClassLoader loader,
      String className,
      @Nullable Class<?> classBeingRedefined,
      ProtectionDomain protectionDomain,
      byte[] classfileBuffer)
      throws IllegalClassFormatException {

    debug_transform.log("loader: %s, className: %s%n", loader, className);

    // Note: An uncaught exception within the transform method is equivalent to null being returned.
    // This method might throw an IllegalClassFormatException, which is a ClassFileTransformer
    // convention.  It may re-throw a ThreadDeath error.  It catches other Throwable exceptions
    // and simply returns null.

    // In Java 8 the className is null for special Lambda classes. They should be ignored.
    // In Java 9 these special classes are not passed to the transform method.
    if (className == null) {
      return null;
    }
    String fullClassName = className.replace("/", ".");

    if (isExcludedClass(loader, fullClassName)) {
      debug_transform.log("transform: ignoring excluded class %s%n", className);
      return null;
    }

    debug_transform.log("%ntransform class: ENTER %s%n", className);

    // Parse the bytes of the classfile
    JavaClass c;
    try {
      ClassParser parser = new ClassParser(new ByteArrayInputStream(classfileBuffer), className);
      c = parser.parse();
    } catch (Exception e) {
      debug_transform.log("transform class: EXIT parse of %s resulted in error %s%n", className, e);
      System.out.format(
          "Unexpected exception %s (%s) in ClassParser.parse(%s)%n", e, e.getCause(), className);
      e.printStackTrace(System.out);
      return null;
    }

    try {
      ClassGen cg = new ClassGen(c);
      if (transformClass(cg)) {
        // If transformClass returns true, it has also transformed the class.
        JavaClass javaClass = cg.getJavaClass();
        if (ReplaceCallAgent.debug) {
          Path filepath = ReplaceCallAgent.debugPath.resolve(className + ".class");
          javaClass.dump(filepath.toFile());
        }
        debug_transform.log("transform class: EXIT %s transformed%n", className);
        return javaClass.getBytes();
      } else {
        debug_transform.log(
            "transform class: EXIT %s not transformed (nothing to replace)%n", className);
        return null;
      }
    } catch (
        @SuppressWarnings("removal")
        ThreadDeath e) {
      // Probably the thread ran out of time while transforming a class
      throw e;
    } catch (IllegalClassFormatException e) {
      debug_transform.log(
          "transform class: EXIT transform of %s resulted in exception %s%n", className, e);
      System.out.format(
          "Unexpected exception %s (cause=%s) in CallReplacementTransformer.transform(%s)%n",
          e, e.getCause(), className);
      throw e;
    } catch (Throwable e) {
      debug_transform.log(
          "transform class: EXIT transform of %s resulted in exception %s%n", className, e);
      System.out.format(
          "Unexpected exception %s (%s) in CallReplacementTransformer.transform(%s)%n",
          e, e.getCause(), className);
      e.printStackTrace(System.out);
      return null;
    }
  }

  /**
   * Returns true if the class loader is the bootstrap loader or the first classloader. The first
   * classloader will either be a user-provided boot loader, or the extension class loader. Since
   * the predicate is for performance, we don't make the extra check to determine if the user has
   * given a boot loader.
   *
   * @param loader the classloader for the class
   * @return true if the named class is boot-loaded, false otherwise
   */
  private boolean isBootloadedClass(@Nullable ClassLoader loader) {
    return loader == null || loader.getParent() == null;
  }

  /**
   * Returns true if the class name begins with {@code java.awt.} or {@code javax.swing.} package
   * prefixes.
   *
   * @param fullClassName the fully-qualified class name
   * @return true if the class is in {@code java.awt.} or {@code javax.swing.}, false otherwise
   */
  private boolean isGUIClass(String fullClassName) {
    return fullClassName.startsWith("java.awt.") || fullClassName.startsWith("javax.swing.");
  }

  /**
   * Returns true if the named class is defined in a package that is excluded.
   *
   * @param loader the classloader for the class
   * @param fullClassName the fully-qualified class name, must be non-null
   * @return true if any excluded package is a prefix of the class name, false otherwise
   */
  private boolean isExcludedClass(@Nullable ClassLoader loader, String fullClassName) {
    // For performance, skip boot loaded classes, but include GUI classes
    if (isBootloadedClass(loader) && !isGUIClass(fullClassName)) {
      return true;
    }

    // We don't want to try and process classes generated by Mockito.
    if (fullClassName.contains("ByMockito")) {
      return true;
    }

    for (String prefix : excludedPackagePrefixes) {
      if (fullClassName.startsWith(prefix)) {
        return true;
      }
    }
    return false;
  }

  /** Information about a NEW instruction: its handle and the class it instantiates. */
  private static class NewInstInfo {
    /** The NEW instruction. */
    /*package*/ InstructionHandle new_inst;

    /** The name of the class that the NEW instruction instantiates. */
    /*package*/ String new_class;

    /**
     * Creates a NewInstInfo.
     *
     * @param new_inst the NEW instruction
     * @param new_class the name of the class that the NEW instruction instantiates
     */
    public NewInstInfo(InstructionHandle new_inst, String new_class) {
      this.new_inst = new_inst;
      this.new_class = new_class;
    }
  }

  /**
   * The NEW instructions, in the method being transformed, whose matching {@code <init>} call has
   * not yet been processed. The most recent is on top.
   */
  private Deque<NewInstInfo> new_inst_stack = new ArrayDeque<>();

  /**
   * Map from each uninitialized object in {@link #stackMapTable} to the NEW instruction that
   * created the object. The class file represents the NEW instruction by its offset, which changes
   * when this class edits the method.
   *
   * <p>This class does not use {@link #updateUninitializedNewOffsets}, which updates one NEW
   * instruction at a time. If the new offset of one NEW instruction is the old offset of another,
   * that method can conflate the two instructions.
   */
  private final IdentityHashMap<StackMapType, InstructionHandle> uninitializedObjects =
      new IdentityHashMap<>();

  /**
   * Processes each method in the given class replacing any specified calls. The replacements are
   * static methods.
   *
   * @param cg the BCEL class representation
   * @return true if the class has been transformed, false otherwise
   * @throws IllegalClassFormatException if an unexpected instruction is found where an invoke is
   *     expected
   * @throws IOException if there is trouble with writing to a file
   */
  @SuppressWarnings("PMD.ExceptionAsFlowControl")
  private boolean transformClass(ClassGen cg) throws IllegalClassFormatException, IOException {
    // Have we modified this class?
    boolean transformed = false;
    InstructionFactory ifact = new InstructionFactory(cg);
    boolean save_debug = debugInstrument.enabled;

    // Loop through each method in the class
    for (Method method : cg.getMethods()) {

      try {
        // The class data in StackMapUtils is not thread safe,
        // allow only one method at a time to be instrumented.
        synchronized (this) {
          new_inst_stack.clear();
          pool = cg.getConstantPool();
          MethodGen mg = new MethodGen(method, cg.getClassName(), pool);

          debug_transform.log("%ntransform method: ENTER %s%n", mg.getName());

          // Skip method if it's synthetic. (default constructors and <clinit> are not synthetic)
          if ((Const.ACC_SYNTHETIC & mg.getAccessFlags()) > 0) {
            continue;
          }

          // Get the instruction list and skip methods with no instructions
          InstructionList il = mg.getInstructionList();
          if (il == null) {
            continue;
          }

          debugInstrument.enabled = false;

          // Prepare method for instrumentation.
          setCurrentStackMapTable(mg, cg.getMajor());
          recordUninitializedObjects(il);
          fixLocalVariableTable(mg);
          // fixLocalVariableTable() creates an entry for each local variable that lacks one.  BCEL
          // cannot write an entry whose type is an uninitialized object.
          for (LocalVariableGen local : mg.getLocalVariables()) {
            if (local.getType() instanceof UninitializedObjectType) {
              local.setType(((UninitializedObjectType) local.getType()).getInitialized());
            }
          }
          debugInstrument.enabled = save_debug;

          if (transformMethod(cg, mg, ifact)) {
            transformed = true;
          } else {
            continue;
          }

          // Clean up method after instrumentation.
          updateUninitializedObjects(il);
          createNewStackMapAttribute(mg);
          remove_local_variable_type_table(mg);

          // Update the instruction list
          mg.setInstructionList(il);
          mg.update();

          // Update the max stack and max locals.
          mg.setMaxLocals();
          mg.setMaxStack();
          mg.update();

          // Update the method in the class
          try {
            cg.replaceMethod(method, mg.getMethod());
          } catch (Exception e) {
            String msg = e.getMessage();
            if (msg != null && msg.startsWith("Branch target offset too large")) {
              System.out.printf(
                  "ReplaceCall warning: ClassFile: %s - method %s is too large to instrument and"
                      + " is being skipped.%n",
                  cg.getClassName(), mg.getName());
              continue;
            } else {
              throw e;
            }
          }

          debugInstrument.log(
              "%n%s.%s modified code: %s%n%n",
              mg.getClassName(), mg.getName(), mg.getMethod().getCode());
          cg.update();
        }
      } catch (Exception e) {
        System.out.printf("Unexpected exception processing method %s%n", method.getName());
        debugInstrument.enabled = save_debug;
        throw e;
      }
    }

    return transformed;
  }

  /**
   * Transforms the specified method to replace mapped calls.
   *
   * @param cg the class generator
   * @param mg the method generator
   * @param ifact the instrument factory for the enclosing class of this method
   * @return true if the method was modified, false otherwise
   * @throws IllegalClassFormatException if an unexpected instruction is found where an invoke is
   *     expected
   */
  private boolean transformMethod(ClassGen cg, MethodGen mg, InstructionFactory ifact)
      throws IllegalClassFormatException {
    InstructionList il = mg.getInstructionList();
    InstructionHandle ih = il.getStart();

    // Have we modified this method?
    boolean transformed = false;

    // Loop through each instruction, making substitutions
    while (ih != null) {

      // The next instruction for next iteration
      InstructionHandle nextHandle = ih.getNext();

      InstructionList new_il = getReplacementInstruction(cg, mg, ifact, ih);

      if (new_il != null) {
        debugInstrument.log("%s.%s:%n", mg.getClassName(), mg.getName());
        transformed = true;
        replaceInstructions(mg, il, ih, new_il);
      }

      ih = nextHandle;
    }
    return transformed;
  }

  /**
   * Returns the instruction to call a replacement method instead of the original method.
   *
   * @param cg the BCEL representation of the class being transformed
   * @param mg the BCEL representation of the method being transformed
   * @param ifact the instrument factory for the enclosing class of this instruction
   * @param ih the handle of the instruction to replace
   * @return replacement instruction list, or null if the instruction has no replacement
   * @throws IllegalClassFormatException if an unexpected instruction is found where an invoke is
   *     expected
   */
  private @Nullable InstructionList getReplacementInstruction(
      ClassGen cg, MethodGen mg, InstructionFactory ifact, InstructionHandle ih)
      throws IllegalClassFormatException {

    Instruction inst = ih.getInstruction();
    if ((inst instanceof NEW)) {
      // save info on stack
      String new_class = ((CPInstruction) ih.getInstruction()).getType(pool).toString();
      new_inst_stack.push(new NewInstInfo(ih, new_class));
      // but no replacement instruction
      return null;
    }

    if (!(inst instanceof InvokeInstruction)) {
      return null;
    }

    InvokeInstruction origInvocation = (InvokeInstruction) inst;
    MethodSignature origSig = MethodSignature.of(origInvocation, pool);
    MethodSignature newSig = replacementMap.get(origSig);

    String class_name = cg.getClassName();
    String method_name = mg.getName();
    String invoke_class = origSig.getClassname();
    String invoke_method = origSig.getName();

    // debug_transform.log("invoke_target: %s, invoke_class: %s, invoke_method: %s%n",
    //    invoke_target, invoke_class, invoke_method);
    // debug_transform.log("super: %s, host: %s.%s, target: %s%n", cg.getSuperclassName(),
    // class_name, method_name, invoke_target);

    // The NEW instruction that matches this call, or null if the call is not part of a `new`
    // expression.
    NewInstInfo newInstInfo =
        invoke_method.equals("<init>") ? popMatchingNew(cg, mg, invoke_class) : null;

    if (newSig == null) {
      debug_transform.log("%s.%s: No replacement for %s%n", class_name, method_name, origSig);
      // no replacement instruction
      return null;
    }

    // The code generated by the Java compiler for invoking a constructor
    // follows this general pattern:
    //
    //      new    <{name of object}>
    //      dup
    //      {code to setup any arguments to the constructor}
    //      invokespecial {name of object}.<init>
    //
    // The object created by the new instruction has not been initialized
    // until the constructor completes.  If we simply replace the constructor
    // call with a call to a replacement method, the JVM will fault on the
    // uninitialized object reference.  So we must delete the new and dup
    // instructions and have the replacement constructor supply a new object
    // reference.
    //
    // A call to this().<init> or super().<init> has no matching new/dup pair, and
    // we do not modify the instruction.

    boolean new_dup_removed = false;
    if (invoke_method.equals("<init>")) {
      if (newInstInfo == null) {
        debug_transform.log(
            "%s.%s: Do not modify call to this().<init> or super().<init>%n",
            class_name, method_name);
        return null;
      }
      // The Java compiler always generates DUP after NEW, but another tool might not.  For example,
      // a bytecode optimizer might omit DUP if the program does not use the new object.
      if (newInstInfo.new_inst.getNext().getInstruction().getOpcode() != Const.DUP) {
        debug_transform.log(
            "%s.%s: Do not modify call to %s, whose NEW is not followed by DUP%n",
            class_name, method_name, origSig);
        return null;
      }
      if (!isConsumedOnlyByCall(newInstInfo.new_inst.getNext(), ih)) {
        debug_transform.log(
            "%s.%s: Do not modify call to %s, which is not the only use of the result of DUP%n",
            class_name, method_name, origSig);
        return null;
      }
      removeFromStackMaps(newInstInfo.new_inst);
      delete_instructions(mg, newInstInfo.new_inst, newInstInfo.new_inst.getNext());
      new_dup_removed = true;
    }

    debug_transform.log(
        "%s.%s: Replacing method %s with %s%n", class_name, method_name, origSig, newSig);

    // The receiver of the original call, or null if the call has none.
    Type receiverType;
    switch (origInvocation.getOpcode()) {
      case Const.INVOKEINTERFACE:
      case Const.INVOKESPECIAL:
      case Const.INVOKEVIRTUAL:
        receiverType = origInvocation.getReferenceType(pool);
        break;

      case Const.INVOKESTATIC:
        receiverType = null;
        break;

      default:
        // This should be impossible.  The only unhandled instruction type is Const.INVOKEDYNAMIC
        // which is a nameless method (lambda) and would not have a replacement.
        debug_transform.log(
            "getReplacementInstruction: EXIT Exception thrown due to wrong instruction type in"
                + " %s.%s%n",
            mg.getClassName(), mg.getName());
        String msg =
            String.format(
                "Unexpected invoke instruction %s in %s.%s",
                origInvocation, mg.getClassName(), mg.getName());
        throw new IllegalClassFormatException(msg);
    }

    // The arguments, including the receiver, are already on the stack, so changing the call is
    // enough.  A constructor's replacement returns the object in place of the deleted NEW.
    String descriptor =
        replacementDescriptor(
            receiverType,
            new_dup_removed,
            origInvocation.getReturnType(pool),
            origInvocation.getArgumentTypes(pool));
    InvokeInstruction newInvocation =
        ifact.createInvoke(
            newSig.getClassname(),
            newSig.getName(),
            Type.getReturnType(descriptor),
            Type.getArgumentTypes(descriptor),
            Const.INVOKESTATIC);
    // debug_transform.log("new invoke: %s%n", newInvocation);
    return build_il(newInvocation);
  }

  /**
   * Returns the NEW instruction that created the object that a call to {@code <init>} initializes,
   * after removing the instruction from {@link #new_inst_stack}. Returns null, without changing
   * {@link #new_inst_stack}, if the call is {@code this()} or {@code super()}, which has no such
   * instruction.
   *
   * @param cg the BCEL representation of the class being transformed
   * @param mg the BCEL representation of a method in the class; the method contains the call
   * @param invokeClass the name of the class whose {@code <init>} method is called
   * @return the matching NEW instruction, or null if the call is {@code this()} or {@code super()}
   * @throws IllegalClassFormatException if the call is not {@code this()} or {@code super()}, and
   *     the most recent unmatched NEW instruction does not instantiate {@code invokeClass}
   */
  private @Nullable NewInstInfo popMatchingNew(ClassGen cg, MethodGen mg, String invokeClass)
      throws IllegalClassFormatException {
    NewInstInfo top = new_inst_stack.peek();
    if (top != null && invokeClass.equals(top.new_class)) {
      return new_inst_stack.pop();
    }
    // The class name alone does not identify a call to `this()` or `super()`, because a constructor
    // can also contain a `new` expression for the class or its superclass.
    if (mg.getName().equals("<init>")
        && (invokeClass.equals(cg.getClassName()) || invokeClass.equals(cg.getSuperclassName()))) {
      return null;
    }
    throw new IllegalClassFormatException("Type of NEW object and <init> method do not match.");
  }

  /**
   * Returns true if, on every path from {@code dup} to {@code call}, no instruction accesses the
   * operand stack items that NEW and DUP pushed, and {@code call} uses the result of DUP as its
   * receiver. If so, the NEW and DUP instructions can be deleted when {@code call} is replaced.
   *
   * <p>The result is usually true for code that the Java compiler generates. The result is false if
   * the code stores the uninitialized object in a local variable, as the Java compiler does when an
   * argument to the constructor is a {@code switch} expression that contains a {@code try}
   * statement.
   *
   * @param dup a DUP instruction that follows a NEW instruction
   * @param call a call to {@code <init>}
   * @return true if {@code call} is the only instruction that accesses the results of NEW and DUP
   *     before the object is initialized
   */
  private boolean isConsumedOnlyByCall(InstructionHandle dup, InstructionHandle call) {
    // Maps an instruction to the number of words, just before the instruction executes, that are on
    // the operand stack above the result of DUP.
    Map<InstructionHandle, Integer> depths = new HashMap<>();
    Deque<InstructionHandle> worklist = new ArrayDeque<>();
    depths.put(dup.getNext(), 0);
    worklist.push(dup.getNext());
    boolean reachesCall = false;
    while (!worklist.isEmpty()) {
      InstructionHandle ih = worklist.pop();
      Instruction inst = ih.getInstruction();
      @SuppressWarnings("nullness:unboxing.of.nullable") // each worklist element is a key in depths
      int depth = depths.get(ih) - inst.consumeStack(pool);
      if (ih.equals(call)) {
        if (depth != -1) {
          // The receiver is not the result of DUP.
          return false;
        }
        reachesCall = true;
        continue;
      }
      if (depth < 0) {
        // The instruction accesses the result of DUP.
        return false;
      }
      if (inst instanceof JsrInstruction || inst instanceof RET) {
        // Be conservative about subroutines, which modern compilers do not generate.
        return false;
      }
      depth += inst.produceStack(pool);
      for (InstructionHandle successor : successors(ih)) {
        Integer oldDepth = depths.putIfAbsent(successor, depth);
        if (oldDepth == null) {
          worklist.push(successor);
        } else if (oldDepth != depth) {
          return false;
        }
      }
    }
    return reachesCall;
  }

  /**
   * Returns the instructions that can execute immediately after {@code ih}, if {@code ih} does not
   * throw an exception.
   *
   * @param ih an instruction other than JSR and RET
   * @return the instructions that can execute immediately after {@code ih}
   */
  private static List<InstructionHandle> successors(InstructionHandle ih) {
    Instruction inst = ih.getInstruction();
    List<InstructionHandle> result = new ArrayList<>();
    if (inst instanceof BranchInstruction) {
      result.add(((BranchInstruction) inst).getTarget());
    }
    if (inst instanceof Select) {
      Collections.addAll(result, ((Select) inst).getTargets());
    } else if (!(inst instanceof UnconditionalBranch || inst instanceof ReturnInstruction)) {
      result.add(ih.getNext());
    }
    return result;
  }

  /**
   * Sets {@link #uninitializedObjects} according to {@link #stackMapTable}. Must be called before
   * any change to the instructions of the method.
   *
   * @param il the instructions of the method being transformed
   */
  @SuppressWarnings({
    "nullness:iterating.over.nullable", // transformClass() set stackMapTable
    "nullness:argument" // the index of an ITEM_NewObject is the offset of a NEW instruction
  })
  private void recordUninitializedObjects(InstructionList il) {
    uninitializedObjects.clear();
    il.setPositions();
    for (StackMapEntry frame : stackMapTable) {
      for (StackMapType[] types :
          Arrays.asList(frame.getTypesOfLocals(), frame.getTypesOfStackItems())) {
        for (StackMapType type : types) {
          if (type.getType() == Const.ITEM_NewObject) {
            uninitializedObjects.put(type, il.findHandle(type.getIndex()));
          }
        }
      }
    }
  }

  /**
   * Makes each uninitialized object in {@link #stackMapTable} refer to the current offset of the
   * NEW instruction that created the object.
   *
   * @param il the instructions of the method being transformed
   */
  private void updateUninitializedObjects(InstructionList il) {
    il.setPositions();
    uninitializedObjects.forEach((type, newInst) -> type.setIndex(newInst.getPosition()));
  }

  /**
   * Removes, from the operand stack of each stack map frame, each uninitialized object that {@code
   * newInst} created. Such a frame exists if an argument to the constructor contains a branch, as
   * in {@code new Random(b ? 1 : 2)}. The JVM rejects a class with a frame that refers to a deleted
   * NEW instruction.
   *
   * @param newInst a NEW instruction that is about to be deleted, along with the DUP instruction
   *     that follows it
   */
  @SuppressWarnings("nullness:iterating.over.nullable") // transformClass() set stackMapTable
  private void removeFromStackMaps(InstructionHandle newInst) {
    for (StackMapEntry frame : stackMapTable) {
      StackMapType[] original = frame.getTypesOfStackItems();
      StackMapType[] retained =
          Arrays.stream(original)
              .filter(t -> !newInst.equals(uninitializedObjects.get(t)))
              .toArray(StackMapType[]::new);
      if (retained.length != original.length) {
        // The frame is a full_frame, which permits a stack of any size, because its stack contains
        // at least 2 items:  the results of NEW and DUP.
        frame.setTypesOfStackItems(retained);
      }
    }
    uninitializedObjects.values().removeIf(handle -> handle.equals(newInst));
  }

  /**
   * Returns the descriptor of the static method that replaces a call. The replacement takes the
   * receiver of the call, if any, as an additional first argument. The replacement for a
   * constructor instead takes the same arguments as the constructor and returns the new object.
   *
   * @param receiverType the type of the receiver of the call, or null if the original method is
   *     static
   * @param isConstructor true if the original method is a constructor
   * @param returnType the return type of the original method
   * @param argTypes the argument types of the original method
   * @return the descriptor of the replacement method
   */
  static String replacementDescriptor(
      @Nullable Type receiverType, boolean isConstructor, Type returnType, Type[] argTypes) {
    if (receiverType == null) {
      return Type.getMethodSignature(returnType, argTypes);
    } else if (isConstructor) {
      return Type.getMethodSignature(receiverType, argTypes);
    } else {
      return Type.getMethodSignature(returnType, ArraysPlume.prepend(receiverType, argTypes));
    }
  }

  /** Dumps out {@link #replacementMap} to the debug_map logger, if that logger is enabled. */
  private void logReplacementMap() {
    if (debug_map.enabled()) {
      if (replacementMap.isEmpty()) {
        debug_map.log("No method replacements");
      } else {
        debug_map.log("%nMethod replacement list:%n");
        for (Map.Entry<MethodSignature, MethodSignature> entry : replacementMap.entrySet()) {
          debug_map.log("%s => %s%n", entry.getKey(), entry.getValue());
        }
      }
    }
  }

  /** Adds a shutdown hook that prints out {@link #replacementMap}, if debug logging is enabled. */
  /*package*/ void addMapFileShutdownHook() {
    Runtime.getRuntime().addShutdownHook(new Thread(this::logReplacementMap));
  }
}
