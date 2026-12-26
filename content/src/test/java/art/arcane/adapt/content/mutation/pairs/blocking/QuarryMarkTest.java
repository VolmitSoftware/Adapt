package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Hunter, third ability: Quarry Mark marks the shooter of a shot the shield stops. */
class QuarryMarkTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockedShotMarksTheShooterForOneBoostedHit() {
    shield.ability(AbilitySlot.THIRD, 1, QuarryMark.class);
    FakeLiving archer = shield.zombie(0.5D, 10.5D);

    blockShotBy(archer);

    assertThat(hit(archer)).isCloseTo(15D, within(0.001D));
    assertThat(hit(archer)).isCloseTo(10D, within(0.001D));
  }

  @Test
  void theTopLevelDoublesTheFirstHit() {
    shield.ability(AbilitySlot.THIRD, 3, QuarryMark.class);
    FakeLiving archer = shield.zombie(0.5D, 10.5D);

    blockShotBy(archer);

    assertThat(hit(archer)).isCloseTo(20D, within(0.001D));
  }

  @Test
  void aBlockedMeleeHitMarksNothing() {
    shield.ability(AbilitySlot.THIRD, 3, QuarryMark.class);
    FakeLiving brute = shield.zombie(0.5D, 2.5D);

    shield.blocked(brute, 4D);

    assertThat(hit(brute)).isCloseTo(10D, within(0.001D));
  }

  @Test
  void aShotFromAnotherCreatureIsNotMarked() {
    shield.ability(AbilitySlot.THIRD, 3, QuarryMark.class);
    FakeLiving archer = shield.zombie(0.5D, 10.5D);
    FakeLiving bystander = shield.zombie(3.5D, 10.5D);

    blockShotBy(archer);

    assertThat(hit(bystander)).isCloseTo(10D, within(0.001D));
  }

  @Test
  void aFarmedShooterIsNotMarked() {
    shield.ability(AbilitySlot.THIRD, 3, QuarryMark.class);
    FakeLiving archer = shield.zombie(0.5D, 10.5D);
    MobOrigin.record(archer, CreatureSpawnEvent.Reason.SPAWNER);

    blockShotBy(archer);

    assertThat(hit(archer)).isCloseTo(10D, within(0.001D));
  }

  @Test
  void aNewMarkReplacesTheOldOne() {
    shield.ability(AbilitySlot.THIRD, 1, QuarryMark.class);
    FakeLiving first = shield.zombie(0.5D, 10.5D);
    FakeLiving second = shield.zombie(3.5D, 10.5D);

    blockShotBy(first);
    blockShotBy(second);

    assertThat(hit(first)).isCloseTo(10D, within(0.001D));
    assertThat(hit(second)).isCloseTo(15D, within(0.001D));
  }

  @Test
  void theShooterGlowsWithoutTheModUntilAnotherIsMarked() {
    shield.ability(AbilitySlot.THIRD, 1, QuarryMark.class);
    FakeLiving first = shield.zombie(0.5D, 10.5D);
    FakeLiving second = shield.zombie(3.5D, 10.5D);

    blockShotBy(first);
    assertThat(shield.bench.glows(first)).isTrue();
    blockShotBy(second);

    assertThat(shield.bench.glows(first)).isFalse();
    assertThat(shield.bench.glows(second)).isTrue();
  }

  @Test
  void theGlowEndsWithTheMark() throws InterruptedException {
    QuarryMark mark = shield.ability(AbilitySlot.THIRD, 1, QuarryMark.class);
    mark.getConfig().markMillis = 200L;
    FakeLiving archer = shield.zombie(0.5D, 10.5D);
    blockShotBy(archer);
    assertThat(shield.bench.glows(archer)).isTrue();

    Thread.sleep(250L);
    check(mark);

    assertThat(shield.bench.glows(archer)).isFalse();
  }

  @Test
  void anExpiredMarkGivesNoBonus() throws InterruptedException {
    QuarryMark mark = shield.ability(AbilitySlot.THIRD, 1, QuarryMark.class);
    mark.getConfig().markMillis = 30L;
    FakeLiving archer = shield.zombie(0.5D, 10.5D);
    blockShotBy(archer);

    Thread.sleep(80L);

    assertThat(hit(archer)).isCloseTo(10D, within(0.001D));
  }

  @Test
  void aMarkedPlayerTakesHalfTheBonus() {
    shield.ability(AbilitySlot.THIRD, 1, QuarryMark.class);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 10.5D);

    blockShotBy(rival);

    assertThat(hit(rival)).isCloseTo(12.5D, within(0.001D));
  }

  @Test
  void speedComesOnlyWhileClosingOnTheQuarry() {
    QuarryMark mark = shield.ability(AbilitySlot.THIRD, 3, QuarryMark.class);
    FakeLiving archer = shield.zombie(0.5D, 10.5D);
    blockShotBy(archer);
    check(mark);
    check(mark);
    assertThat(shield.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);

    shield.bench.player.moveTo(new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 0.5D));
    shield.bench.player.moveTo(new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 2D));
    check(mark);
    shield.bench.player.moveTo(new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 3.5D));
    check(mark);

    assertThat(shield.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(1.4D, within(0.001D));
  }

  @Test
  void runningAwayGivesNoSpeed() {
    QuarryMark mark = shield.ability(AbilitySlot.THIRD, 3, QuarryMark.class);
    FakeLiving archer = shield.zombie(0.5D, 10.5D);
    shield.bench.player.moveTo(new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 3D));
    blockShotBy(archer);
    check(mark);
    shield.bench.player.moveTo(new Loc(shield.bench.world, 0.5D, SignatureBench.Y, 1.5D));
    check(mark);

    assertThat(shield.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(1D);
  }

  private void check(QuarryMark mark) {
    mark.onTick();
    shield.bench.advance(1);
  }

  private double hit(FakeLiving target) {
    return shield.bench.kit.hit(shield.bench.player, target, 10D, false).damage();
  }

  private EntityDamageByEntityEvent blockShotBy(FakeLiving shooter) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    FakeProjectile arrow = shield.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0, 0, -1));
    return BridgedPost.post(shield.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(shield.bench.player, arrow, shooter,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY, base -> base));
  }
}
