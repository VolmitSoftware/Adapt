package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Agility, second ability: Slipped Guard sidesteps the first melee blow while you draw. */
class SlippedGuardTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAgility.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    bench.player.setVelocity(Vec3.ZERO);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMeleeHitWhileDrawingIsCancelledAndSlipsYouAwayFromTheAttacker() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 1);
    draw();

    EntityDamageByEntityEvent blow = struck(DamageCause.ENTITY_ATTACK);

    assertThat(blow.isCancelled()).isTrue();
    Vec3 slip = bench.player.velocity().withY(0D);
    assertThat(slip.length()).isGreaterThan(0D);
    assertThat(slip.z()).isLessThan(0D);
  }

  @Test
  void aHigherLevelSlipsFarther() throws ReflectiveOperationException {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 1);
    Field cooldown = PairAbility.Config.class.getDeclaredField("cooldownMillisByLevel");
    cooldown.setAccessible(true);
    cooldown.set(bench.handler("ranged", "agility", AbilitySlot.SECOND, SlippedGuard.class).getConfig(), new long[]{0L});
    draw();
    struck(DamageCause.ENTITY_ATTACK);
    double first = bench.player.velocity().withY(0D).length();

    bench.kit.learn("ranged", "agility", AbilitySlot.SECOND, 3);
    bench.player.setVelocity(Vec3.ZERO);
    struck(DamageCause.ENTITY_ATTACK);
    double third = bench.player.velocity().withY(0D).length();

    assertThat(third).isCloseTo(first * 1.5D, within(1.0E-6D));
  }

  @Test
  void aHitWhileNotDrawingLands() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 3);

    assertThat(struck(DamageCause.ENTITY_ATTACK).isCancelled()).isFalse();
    assertThat(bench.player.velocity().lengthSquared()).isZero();
  }

  @Test
  void projectilesAndExplosionsAreNeverSlipped() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 3);
    draw();
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Archery.ARROW, zombie.location()));
    arrow.setShooter(zombie);

    EntityDamageByEntityEvent shot = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, zombie,
        DamageCause.PROJECTILE, Archery.ARROW, 4D, false, FinalDamage.IDENTITY));
    EntityDamageByEntityEvent blast = struck(DamageCause.ENTITY_EXPLOSION);

    assertThat(shot.isCancelled()).isFalse();
    assertThat(blast.isCancelled()).isFalse();
    assertThat(bench.player.velocity().lengthSquared()).isZero();
  }

  @Test
  void aSecondHitWithinTheCooldownLands() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 1);
    draw();
    assertThat(struck(DamageCause.ENTITY_ATTACK).isCancelled()).isTrue();

    bench.advance(20);
    assertThat(struck(DamageCause.ENTITY_ATTACK).isCancelled()).isFalse();
  }

  @Test
  void loadingACrossbowCountsAsDrawing() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 1);
    bench.player.holding(new FakeItem(Id.minecraft("crossbow"), 1));
    draw();

    assertThat(struck(DamageCause.ENTITY_ATTACK).isCancelled()).isTrue();
  }

  @Test
  void aHalfDrawSoonAfterTheSlipFliesAtFullForceOnce() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 1);
    draw();
    struck(DamageCause.ENTITY_ATTACK);
    bench.advance(10);

    FakeProjectile answer = archery.loose(0.5F, new Vec3(0D, 0D, 1D));
    FakeProjectile next = archery.loose(0.5F, new Vec3(0D, 0D, 1D));

    assertThat(answer.velocity().length()).isCloseTo(Archery.FULL_DRAW_SPEED, within(1.0E-6D));
    assertThat(answer.isCritical()).isTrue();
    assertThat(next.velocity().length()).isCloseTo(Archery.FULL_DRAW_SPEED * 0.5D, within(1.0E-6D));
  }

  @Test
  void aHalfDrawAfterTheWindowFliesAsDrawn() {
    bench.ability("ranged", "agility", AbilitySlot.SECOND, 1);
    draw();
    struck(DamageCause.ENTITY_ATTACK);
    bench.advance(40);

    FakeProjectile late = archery.loose(0.5F, new Vec3(0D, 0D, 1D));

    assertThat(late.velocity().length()).isCloseTo(Archery.FULL_DRAW_SPEED * 0.5D, within(1.0E-6D));
  }

  private void draw() {
    bench.player.setActiveItem(bench.player.inventory().mainHand());
  }

  private EntityDamageByEntityEvent struck(DamageCause cause) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, cause,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
