package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Stealth, third ability: Thorned Shadow punishes a mob that hits you while you sneak. */
class ThornedShadowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillStealth.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSneakingPlayerHitByAMobDoublesThornsAndBlindsItAtTheFirstLevel() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "stealth", AbilitySlot.THIRD, ThornedShadow.class)).isNotNull();
    TestMob zombie = crouched(true);

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(zombie.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  @Test
  void noShadowmeldIsNeeded() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 1);
    TestMob zombie = crouched(true);

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theMobLosesItsTargetOnTheBurst() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 1);
    TestMob zombie = crouched(true);
    zombie.setTarget(bench.player);

    Moves.hit(bench, zombie, bench.player, 2D);
    bench.advance(1);

    assertThat(zombie.target()).isNull();
  }

  @Test
  void aSkeletonArrowBurstsTheShooter() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 1);
    TestMob skeleton = crouched(true);
    FakeProjectile arrow = arrow(skeleton);

    shot(arrow);

    assertThat(skeleton.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(skeleton.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  @Test
  void theTopLevelQuadruplesThorns() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 3);
    TestMob zombie = crouched(true);

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aSecondHitInsideTheCooldownDoesNothing() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 1);
    TestMob zombie = crouched(true);
    Moves.hit(bench, zombie, bench.player, 2D);

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void standingHitsDoNothing() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 3);
    TestMob zombie = crouched(false);

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void noThornsArmorNoBurst() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 3);
    bench.player.setSneaking(true);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);

    Moves.hit(bench, zombie, bench.player, 2D);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aPlayerAttackerIsIgnored() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 3);
    crouched(true);
    FakePlayer other = bench.platform.player("Other", 1.5D, SignatureBench.Y, 0.5D);

    Moves.hit(bench, other, bench.player, 2D);

    assertThat(other.hasEffect(Id.minecraft("blindness"))).isFalse();
  }

  @Test
  void aPlayerShotArrowIsIgnored() {
    bench.ability("enchanting", "stealth", AbilitySlot.THIRD, 3);
    crouched(true);
    FakePlayer other = bench.platform.player("Other", 4.5D, SignatureBench.Y, 0.5D);

    shot(arrow(other));

    assertThat(other.hasEffect(Id.minecraft("blindness"))).isFalse();
  }

  private TestMob crouched(boolean sneaking) {
    bench.player.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240).enchant("thorns", 2));
    bench.player.setSneaking(sneaking);
    return TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
  }

  private FakeProjectile arrow(LivingRef shooter) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 1D, 62D, 0D, 0F, 0F)));
    arrow.setShooter(shooter);
    return arrow;
  }

  private void shot(FakeProjectile arrow) {
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, arrow.shooter(), DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 2D, false, FinalDamage.IDENTITY));
  }
}
