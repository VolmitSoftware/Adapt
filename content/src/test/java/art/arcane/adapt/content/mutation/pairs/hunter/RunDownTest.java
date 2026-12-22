package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Agility, second ability: Run Down keeps the run through sprint hits and ramps Apex faster. */
class RunDownTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;
  private Slipstream stream;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "agility", SkillAgility.class);
    hunter.mutateOnly();
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
    stream = hunter.bench.upgrade("agility", Slipstream.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aSprintHitPutsBackThePreHitRunSpeedNextTick() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    step(0.25D);

    hunter.bench.player.setSprinting(true);
    hunter.hit(zombie, 1D);
    hunter.bench.player.setVelocity(new Vec3(0D, 0.1D, 0.15D));
    hunter.bench.advance(1);

    assertThat(hunter.bench.player.velocity().z()).isCloseTo(0.25D, within(1.0E-6D));
    assertThat(hunter.bench.player.velocity().y()).isCloseTo(0.1D, within(1.0E-6D));
    assertThat(hunter.bench.player.isSprinting()).isTrue();
  }

  @Test
  void theSprintClearAfterAHitKeepsSlipstreamsBuild() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    topSpeed();
    double built = stream.bonus(hunter.bench.player);

    hunter.hit(zombie, 1D);
    hunter.bench.player.setSprinting(false);
    hunter.bench.adapt.post(new PlayerToggleSprintEvent(hunter.bench.player, false));

    assertThat(built).isPositive();
    assertThat(stream.bonus(hunter.bench.player)).isEqualTo(built);
  }

  @Test
  void withoutTheAbilityTheSprintClearResetsSlipstream() {
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    topSpeed();

    hunter.hit(zombie, 1D);
    hunter.bench.player.setSprinting(false);
    hunter.bench.adapt.post(new PlayerToggleSprintEvent(hunter.bench.player, false));

    assertThat(stream.bonus(hunter.bench.player)).isZero();
  }

  @Test
  void sprintHitsAddAnExtraStackOnMobs() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    hunter.bench.player.setSprinting(true);

    hunter.hit(zombie, 1D);
    hunter.hit(zombie, 1D);

    assertThat(stacks(zombie)).isEqualTo(3);
  }

  @Test
  void sprintHitsAddTwoExtraStacksOnBigGame() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob ravager = hunter.mob("ravager", 0.5D, 2.5D, EntityTrait.MONSTER, EntityTrait.ENEMY);
    hunter.bench.player.setSprinting(true);

    hunter.hit(ravager, 1D);
    hunter.hit(ravager, 1D);

    assertThat(stacks(ravager)).isEqualTo(5);
  }

  @Test
  void aHitWithoutASprintDoesNothing() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    topSpeed();
    hunter.bench.player.setSprinting(false);

    double damage = hunter.hit(zombie, 10D).damage();
    hunter.hit(zombie, 1D);

    assertThat(damage).isCloseTo(10D, within(1.0E-9D));
    assertThat(stacks(zombie)).isEqualTo(2);
  }

  @Test
  void theFullSpeedBonusOnlyLandsAtSlipstreamsTopSpeed() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    hunter.bench.player.setSprinting(true);
    double slow = hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage();
    topSpeed();
    double fast = hunter.hit(hunter.zombie(0.5D, 3.5D), 10D).damage();

    assertThat(slow).isCloseTo(10D, within(1.0E-9D));
    assertThat(fast).isCloseTo(10.8D, within(1.0E-9D));
  }

  @Test
  void theFullSpeedBonusScalesWithLevel() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    topSpeed();

    assertThat(hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage()).isCloseTo(11.6D, within(1.0E-9D));
  }

  @Test
  void aFullSpeedKillCarriesHalfTheRampToTheNextCreature() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob first = hunter.zombie(0.5D, 2.5D);
    HunterMob second = hunter.zombie(0.5D, 4.5D);
    topSpeed();
    for (int hit = 0; hit < 4; hit++) {
      hunter.hit(first, 1D);
    }
    int built = stacks(first);
    hunter.kill(first);
    hunter.bench.player.setSprinting(false);

    hunter.hit(second, 1D);

    assertThat(built).isEqualTo(7);
    assertThat(stacks(second)).isEqualTo(3);
  }

  @Test
  void aSlowKillCarriesNothing() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    HunterMob first = hunter.zombie(0.5D, 2.5D);
    HunterMob second = hunter.zombie(0.5D, 4.5D);
    hunter.bench.player.setSprinting(true);
    for (int hit = 0; hit < 4; hit++) {
      hunter.hit(first, 1D);
    }
    hunter.kill(first);
    hunter.bench.player.setSprinting(false);

    hunter.hit(second, 1D);

    assertThat(stacks(second)).isEqualTo(1);
  }

  @Test
  void aPlayerTargetGetsNoExtraStackAndNoBonus() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D,
        SignatureBench.Y, 2.5D)));
    rival.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    rival.setHealth(20D);
    hunter.bench.platform.host().track(rival);
    topSpeed();

    double damage = hunter.bench.kit.hit(hunter.bench.player, rival, 10D, false).damage();
    hunter.bench.kit.hit(hunter.bench.player, rival, 1D, false);

    assertThat(damage).isCloseTo(10D, within(1.0E-9D));
    assertThat(stacks(rival)).isEqualTo(2);
  }

  /** The player's last move covered {@code blocks} south. */
  private void step(double blocks) {
    Loc from = hunter.bench.player.location();
    Loc to = from.add(0D, 0D, blocks);
    hunter.bench.player.moveTo(to);
    hunter.bench.adapt.post(new PlayerMoveEvent(hunter.bench.player, from, to));
  }

  /** Runs Slipstream's ramp up to its ceiling, as a long sprint would. */
  private void topSpeed() {
    hunter.bench.player.setSprinting(true);
    long now = 1_000L;
    for (int update = 0; update < 600; update++) {
      stream.runRamp.update(hunter.bench.player, stream.ramp(stream.getActiveLevel(hunter.bench.player)), now += 1_000L);
    }
  }

  private int stacks(EntityRef target) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), target.uuid(), apex.getDecayMillis(),
        System.currentTimeMillis());
  }
}
