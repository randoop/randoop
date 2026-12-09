package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Tests {@link Substitution}. */
public class SubstitutionTest {

  /**
   * A class with several type parameters.
   *
   * @param <S> a type parameter
   * @param <T> a type parameter
   * @param <U> a type parameter
   * @param <R> a type parameter
   */
  static class Siblings<S, T, U, R> {}

  /**
   * {@link Substitution#withIdentityFor} does not change which type variables are unknowns, even if
   * it maps to themselves type variables that the substitution swaps.
   */
  @Test
  public void withIdentityForKeepsClassificationTest() {
    List<TypeVariable> parameters = GenericClassType.forClass(Siblings.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable t = parameters.get(1);
    TypeVariable u = parameters.get(2);
    TypeVariable r = parameters.get(3);
    Substitution substitution =
        new Substitution(Arrays.asList(s, t, u, r), JavaTypes.STRING_TYPE, u, t, r);
    // T and U occur in replacements, so they stand for themselves.  R is a sibling of S, which is
    // instantiated, so R is an unknown.
    assertFalse(substitution.isUnknown(t));
    assertFalse(substitution.isUnknown(u));
    assertTrue(substitution.isUnknown(r));

    Substitution once = substitution.withIdentityFor(Arrays.asList(t, u));
    assertTrue(once.mapsToItself(t));
    assertTrue(once.mapsToItself(u));
    assertFalse(once.isUnknown(t));
    assertFalse(once.isUnknown(u));
    assertTrue(once.isUnknown(r));
    // The classification survives copying.
    @SuppressWarnings("deprecation") // Tests the copy constructor.
    Substitution copy = new Substitution(once);
    assertFalse(copy.isUnknown(t));
    assertFalse(copy.isUnknown(u));
    assertTrue(copy.isUnknown(r));
  }

  /**
   * {@link Substitution#withIdentityFor} does not make a sibling of a type parameter that it maps
   * to itself stand for itself.
   */
  @Test
  public void withIdentityForKeepsInstantiatedDeclarationTest() {
    List<TypeVariable> parameters = GenericClassType.forClass(Siblings.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable t = parameters.get(1);
    Substitution substitution = new Substitution(Arrays.asList(s, t), JavaTypes.STRING_TYPE, t);
    assertTrue(substitution.isUnknown(t));
    Substitution once = substitution.withIdentityFor(Arrays.asList(s));
    assertTrue(once.mapsToItself(s));
    // S stands for itself, and T is still an unknown.
    assertFalse(once.isUnknown(s));
    assertTrue(once.isUnknown(t));
  }

  /**
   * {@link Substitution#extend(Substitution)} keeps the evidence of both substitutions about which
   * type variables are unknowns, even if one maps a type variable to itself and the other maps it
   * to a copy of it with other bounds. The result does not depend on the order of the operands.
   */
  @Test
  public void extendKeepsInstantiatedDeclarationTest() {
    List<TypeVariable> parameters = GenericClassType.forClass(Siblings.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable t = parameters.get(1);
    TypeVariable sCopy =
        s.createCopyWithBounds(
            s.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.STRING_TYPE));
    // [S' := S', T := T], where S' is a copy of S with a tighter bound.
    Substitution left = new Substitution(Arrays.asList(sCopy, t), sCopy, t);
    // [S := S'], which instantiates S, so its sibling T is an unknown.
    Substitution right = new Substitution(s, sCopy);
    assertFalse(left.isUnknown(t));
    assertTrue(left.extend(right).isUnknown(t));
    assertTrue(right.extend(left).isUnknown(t));
    assertFalse(left.extend(right).isUnknown(sCopy));
    assertFalse(right.extend(left).isUnknown(sCopy));
  }

  /**
   * Substitutions that differ in which entries map their key to itself are not equal, though their
   * maps are equal: for a distinct copy {@code C} of {@code S} with the same bounds, {@code [S :=
   * S, T := T]} and {@code [S := C, T := T]} differ, because only the second makes a sibling of
   * {@code S} an unknown.
   */
  @Test
  public void equalsDistinguishesSelfMappingsTest() {
    List<TypeVariable> parameters = GenericClassType.forClass(Siblings.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable t = parameters.get(1);
    TypeVariable sCopy = s.createCopyWithBounds(s.getLowerTypeBound(), s.getUpperTypeBound());
    assertNotSame(s, sCopy);
    assertTrue(s.isIdenticalTo(sCopy));
    Substitution identity = new Substitution(Arrays.asList(s, t), s, t);
    Substitution replacement = new Substitution(Arrays.asList(s, t), sCopy, t);
    assertNotEquals(identity, replacement);
    assertNotEquals(replacement, identity);
    assertEquals(identity, new Substitution(Arrays.asList(s, t), s, t));
    assertEquals(replacement, new Substitution(Arrays.asList(s, t), sCopy, t));
  }

  /**
   * Merging a self-mapping {@code [C := C]} with a replacement {@code [S := C]}, where {@code C} is
   * a copy of {@code S} with other bounds, keeps the replacement, in either order.
   */
  @Test
  public void extendKeepsReplacementOverSelfMappingTest() {
    TypeVariable s = GenericClassType.forClass(Siblings.class).getTypeParameters().get(0);
    TypeVariable sCopy =
        s.createCopyWithBounds(
            s.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.STRING_TYPE));
    Substitution self = new Substitution(sCopy, sCopy);
    Substitution replacement = new Substitution(s, sCopy);
    for (Substitution merged : Arrays.asList(self.extend(replacement), replacement.extend(self))) {
      assertFalse(merged.mapsToItself(s));
      assertTrue(TypeVariable.areIdentical(sCopy, s.substitute(merged)));
    }
  }

  /**
   * Merging a self-mapping with a replacement does not make permanent the evidence of the entries
   * that the merge keeps. For {@code [S := S, U := T, T := T]} and {@code [C := S]}, where {@code
   * C} is a copy of {@code S} with other bounds, {@code T} is fixed in the result because it occurs
   * in the replacement for {@code U}. Once {@code U} is replaced by {@code String}, {@code T}
   * occurs in no replacement and is no longer fixed, as for a substitution built from the same
   * mappings.
   */
  @Test
  public void extendDoesNotRetainSurvivingEvidenceTest() {
    List<TypeVariable> parameters = GenericClassType.forClass(Siblings.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable t = parameters.get(1);
    TypeVariable u = parameters.get(2);
    TypeVariable sCopy =
        s.createCopyWithBounds(
            s.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.STRING_TYPE));
    Substitution left = new Substitution(Arrays.asList(s, u, t), s, t, t);
    Substitution right = new Substitution(sCopy, s);
    for (Substitution merged : Arrays.asList(left.extend(right), right.extend(left))) {
      assertTrue(merged.isFixed(t));
      assertFalse(merged.withMapping(u, JavaTypes.STRING_TYPE).isFixed(t));
    }
  }

  /**
   * Substitutions that map a type variable to different representations of the same type, a {@link
   * GenericClassType} and the equivalent {@link InstantiatedType}, are equal and have the same hash
   * code.
   */
  @Test
  public void equalsComparesValuesByIdentityTest() {
    TypeVariable s = GenericClassType.forClass(Siblings.class).getTypeParameters().get(0);
    GenericClassType listType = GenericClassType.forClass(List.class);
    Substitution generic = new Substitution(s, listType);
    Substitution instantiated = new Substitution(s, listType.toInstantiatedType());
    assertTrue(generic.isConsistentWith(instantiated));
    assertEquals(generic, instantiated);
    assertEquals(instantiated, generic);
    assertEquals(generic.hashCode(), instantiated.hashCode());
  }
}
