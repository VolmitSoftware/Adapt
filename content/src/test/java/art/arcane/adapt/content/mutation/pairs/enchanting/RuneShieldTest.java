package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Blocking, first ability: Rune Shield puts weapon and armor books on a shield and uses them. */
class RuneShieldTest {
  private static final Id PROTECTION = Id.minecraft("protection");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id THORNS = Id.minecraft("thorns");
  private static final double FRONT = 2.5D;
  private static final double BEHIND = -2.5D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private RuneShield learn(int level) {
    bench.ability("enchanting", "blocking", AbilitySlot.FIRST, level);
    return bench.handler("enchanting", "blocking", AbilitySlot.FIRST, RuneShield.class);
  }

  /** A raised shield in the off hand carrying {@code enchants} as id, level pairs. */
  private FakeItem raise(Object... enchants) {
    FakeItem shield = FakeItem.tool("shield", 336);
    for (int i = 0; i < enchants.length; i += 2) {
      shield.setEnchantment((Id) enchants[i], (Integer) enchants[i + 1]);
    }
    bench.player.inventory().setOffHand(shield);
    bench.player.setBlocking(true);
    return shield;
  }

  private InventoryClickEvent apply(String enchant, int level) {
    return Moves.bookClick(bench, FakeItem.tool("shield", 336), Moves.book(enchant, level));
  }

  /** A parry: Mirror Guard's window is open and a zombie in front hits for {@code damage}. */
  private TestMob parry(double damage) {
    bench.upgrade("blocking", MirrorGuard.class, 4);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 0.5D, 0.5D + FRONT);
    MirrorGuard.raisedAt(bench.player, System.currentTimeMillis());
    EntityDamageByEntityEvent hit = Moves.hit(bench, zombie, bench.player, damage);
    assertThat(hit.isCancelled()).isTrue();
    bench.advance(3);
    return zombie;
  }

  @Test
  void booksCapAtTheAbilityLevel() {
    learn(1);
    assertThat(apply("sharpness", 5).currentItem().enchantments()).containsEntry(SHARPNESS, 3);
  }

  @Test
  void theCapRisesToFiveAtTheTopLevel() {
    learn(3);
    assertThat(apply("sharpness", 5).currentItem().enchantments()).containsEntry(SHARPNESS, 5);
  }

  @Test
  void fireAspectKnockbackAndThornsGoOnAtTheFirstLevel() {
    learn(1);
    assertThat(apply("fire_aspect", 2).currentItem().enchantments()).containsEntry(FIRE_ASPECT, 2);
    assertThat(apply("knockback", 2).currentItem().enchantments()).containsEntry(KNOCKBACK, 2);
    assertThat(apply("thorns", 3).currentItem().enchantments()).containsEntry(THORNS, 3);
  }

  @Test
  void aBookOfAnotherKindStaysOnTheCursor() {
    learn(3);

    InventoryClickEvent click = apply("looting", 3);

    assertThat(click.cursor().isEmpty()).isFalse();
    assertThat(click.currentItem().enchantments()).isEmpty();
  }

  @Test
  void protectionCutsAHitFromBehindAndLeavesAFrontHitAlone() {
    learn(1);
    raise(PROTECTION, 5);
    TestMob behind = TestMob.spawn(bench.platform, "zombie", 0.5D, 0.5D + BEHIND);
    TestMob front = TestMob.spawn(bench.platform, "zombie", 0.5D, 0.5D + FRONT);

    assertThat(Moves.hit(bench, behind, bench.player, 10D).damage()).isCloseTo(8D, within(1.0E-9D));
    assertThat(Moves.hit(bench, front, bench.player, 10D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void sharpnessAddsToHitsFromTheOffHand() {
    learn(3);
    bench.player.inventory().setOffHand(apply("sharpness", 4).currentItem());
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);

    assertThat(Moves.hit(bench, bench.player, zombie, 2D).damage()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void aParryReflectsMoreWithSharpness() {
    learn(1);
    raise(SHARPNESS, 5);
    MirrorGuard guard = bench.upgrade("blocking", MirrorGuard.class, 4);

    TestMob zombie = parry(6D);

    assertThat(zombie.damageTaken()).isCloseTo(6D * guard.getReflectShare(guard.getActiveLevel(bench.player)) * 1.5D, within(1.0E-6D));
  }

  @Test
  void theTopLevelReflectsTwiceAsMuchAtSharpnessFive() {
    learn(3);
    raise(SHARPNESS, 5);
    MirrorGuard guard = bench.upgrade("blocking", MirrorGuard.class, 4);

    TestMob zombie = parry(6D);

    assertThat(zombie.damageTaken()).isCloseTo(6D * guard.getReflectShare(guard.getActiveLevel(bench.player)) * 2D, within(1.0E-6D));
  }

  @Test
  void fireAspectIgnitesTheParriedAttacker() {
    learn(1);
    raise(FIRE_ASPECT, 2);

    TestMob zombie = parry(6D);

    assertThat(zombie.fireTicks()).isEqualTo(160);
  }

  @Test
  void knockbackShovesTheParriedAttackerAway() {
    learn(1);
    raise(KNOCKBACK, 2);

    TestMob zombie = parry(6D);

    assertThat(zombie.velocity().z()).isCloseTo(0.8D, within(1.0E-6D));
  }

  @Test
  void aPlainShieldParriesWithoutBurningOrShoving() {
    learn(1);
    raise();

    TestMob zombie = parry(6D);

    assertThat(zombie.fireTicks()).isLessThanOrEqualTo(0);
    assertThat(zombie.velocity().z()).isZero();
  }

  @Test
  void thornsDamageAMobWhoseHitWasBlocked() {
    learn(1);
    raise(THORNS, 3);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 0.5D, 0.5D + FRONT);

    Moves.hit(bench, zombie, bench.player, 4D);

    assertThat(zombie.damageTaken()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void thornsIgnoreAHitFromBehind() {
    learn(1);
    raise(THORNS, 3);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 0.5D, 0.5D + BEHIND);

    Moves.hit(bench, zombie, bench.player, 4D);

    assertThat(zombie.damageTaken()).isZero();
  }
}
