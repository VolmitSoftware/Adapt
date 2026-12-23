package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Axes, second ability: Hew and Hammer. */
class HewAndHammerTest {
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "axes", SkillAxes.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void anAxeHitThenAMaceHitSmashesFromTheGroundAndTheFallIsReset() {
    k.learn(AbilitySlot.SECOND, 1, HewAndHammer.class);
    FakeLiving zombie = k.zombie(0.5D, 2D);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      axe(zombie);
      k.holdMace();

      assertThat(preAttack(zombie)).isCloseTo(4F, within(1.0E-6F));
      k.bench.kit.hit(k.bench.player, zombie, 6D, false);
      k.bench.advance(1);

      assertThat(k.bench.player.fallDistance()).isZero();
      List<KineticsCueSpy.Sent> cues = spy.named("hew_and_hammer");
      assertThat(cues).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == 1);
    }
  }

  @Test
  void theTopLevelCountsAnEightBlockSmash() {
    k.learn(AbilitySlot.SECOND, 3, HewAndHammer.class);
    FakeLiving zombie = k.zombie(0.5D, 2D);
    axe(zombie);
    k.holdMace();

    assertThat(preAttack(zombie)).isCloseTo(8F, within(1.0E-6F));
  }

  @Test
  void sunderStacksAddHeight() {
    k.learn(AbilitySlot.SECOND, 1, HewAndHammer.class);
    FakeLiving zombie = k.zombie(0.5D, 2D);
    axe(zombie);
    AxeSunder.stack(k.bench.player, zombie);
    int stacks = AxeSunder.stacks(zombie);
    k.holdMace();

    assertThat(stacks).isPositive();
    assertThat(preAttack(zombie)).isCloseTo(4F + Math.min(stacks, 4), within(1.0E-6F));
  }

  @Test
  void onlyTheCreatureTheAxeHitCounts() {
    k.learn(AbilitySlot.SECOND, 3, HewAndHammer.class);
    FakeLiving hewn = k.zombie(0.5D, 2D);
    FakeLiving other = k.zombie(1.5D, 2D);
    axe(hewn);
    k.holdMace();

    assertThat(preAttack(other)).isZero();
  }

  @Test
  void theMaceHitMustLandWithinThirtyTicks() {
    k.learn(AbilitySlot.SECOND, 3, HewAndHammer.class);
    FakeLiving zombie = k.zombie(0.5D, 2D);
    axe(zombie);
    k.holdMace();
    k.bench.advance(31);

    assertThat(preAttack(zombie)).isZero();
  }

  @Test
  void theSameCreatureWaitsOutItsCooldownButAnotherDoesNot() {
    k.learn(AbilitySlot.SECOND, 1, HewAndHammer.class);
    FakeLiving zombie = k.zombie(0.5D, 2D);
    FakeLiving next = k.zombie(1.5D, 2D);
    axe(zombie);
    k.holdMace();
    preAttack(zombie);
    k.bench.kit.hit(k.bench.player, zombie, 6D, false);

    axe(zombie);
    k.holdMace();
    assertThat(preAttack(zombie)).isZero();

    axe(next);
    k.holdMace();
    assertThat(preAttack(next)).isCloseTo(4F, within(1.0E-6F));
  }

  @Test
  void withoutAPreAttackTheHitGetsTheMissingSmash() {
    k.learn(AbilitySlot.SECOND, 1, HewAndHammer.class);
    FakeLiving zombie = k.zombie(0.5D, 2D);
    axe(zombie);
    k.holdMace();

    EntityDamageByEntityEvent hit = k.bench.kit.hit(k.bench.player, zombie, 6D, false);

    assertThat(hit.damage()).isCloseTo(6D + MaceSmash.bonus(4D, 0), within(1.0E-6D));
  }

  @Test
  void aShieldTheAxeKnockedDownStunsAMobButOnlyDelaysAPlayersShield() {
    k.learn(AbilitySlot.SECOND, 1, HewAndHammer.class);
    FakeMob guard = FakeMob.at(k.bench.world, Id.minecraft("vindicator"), 0.5D, SignatureBench.Y, 2D);
    guard.trait(EntityTrait.MONSTER);
    guard.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    guard.setHandRaised(true);
    axe(guard);
    k.holdMace();
    preAttack(guard);
    k.bench.kit.hit(k.bench.player, guard, 6D, false);
    assertThat(Roots.dazed(guard)).isTrue();

    FakePlayer rival = k.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 3D);
    rival.setBlocking(true);
    axe(rival);
    rival.setBlocking(false);
    rival.setCooldown(SHIELD, 100);
    k.holdMace();
    preAttack(rival);
    k.bench.kit.hit(k.bench.player, rival, 6D, false);

    assertThat(rival.cooldownTicks(SHIELD)).isEqualTo(140);
    assertThat(Roots.dazed(rival)).isFalse();
  }

  private void axe(FakeLiving target) {
    k.bench.player.holding(FakeItem.tool("iron_axe", 250));
    k.bench.kit.hit(k.bench.player, target, 4D, false);
  }

  /** Posts the pre-attack and returns the fall distance it left on the player. */
  private float preAttack(FakeLiving target) {
    k.bench.player.setFallDistance(0F);
    k.bench.adapt.post(new PrePlayerAttackEntityEvent(k.bench.player, target, true));
    return k.bench.player.fallDistance();
  }
}
