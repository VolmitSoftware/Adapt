package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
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

/** Herbalism leading Chronos, first ability: Sap Clock slows monsters inside the running Wildgrowth aura. */
class SapClockTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double ARROW_SPEED = 3D;

  @TempDir
  Path data;

  private HerbalismChronosBench pair;

  @BeforeEach
  void start() {
    pair = new HerbalismChronosBench(data);
    pair.bench.upgrade("herbalism", Wildgrowth.class, 1);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  @Test
  void aMonsterInsideTheAuraIsSlowedAndAMonsterOutsideIsNot() {
    SapClock sap = pair.learn(AbilitySlot.FIRST, 1, SapClock.class);
    FakeLiving near = pair.zombie(2.5D, 0.5D);
    FakeLiving far = pair.zombie(200.5D, 0.5D);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      sap.onTick();

      EffectInstance slow = near.effect(SLOWNESS);
      assertThat(slow).isNotNull();
      assertThat(slow.amplifier()).isEqualTo(sap.getConfig().slowAmpByLevel[0]);
      assertThat(far.effect(SLOWNESS)).isNull();
      assertThat(cues.sent(SapClock.CUE)).isTrue();
    }
  }

  @Test
  void aHigherLevelSlowsHarder() {
    SapClock sap = pair.learn(AbilitySlot.FIRST, 3, SapClock.class);
    FakeLiving near = pair.zombie(2.5D, 0.5D);

    sap.onTick();

    assertThat(near.effect(SLOWNESS).amplifier()).isEqualTo(sap.getConfig().slowAmpByLevel[2]);
    assertThat(sap.slowed(near.uuid()).attackSlow).isEqualTo(sap.getConfig().attackSlowByLevel[2]);
  }

  @Test
  void itPausesWhenTheAuraPausesAtItsFoodFloor() {
    SapClock sap = pair.learn(AbilitySlot.FIRST, 1, SapClock.class);
    FakeLiving near = pair.zombie(2.5D, 0.5D);
    pair.feed(0, 0F);

    sap.onTick();

    assertThat(HerbalismGrowthPulses.aura(pair.bench.player)).isNull();
    assertThat(near.effect(SLOWNESS)).isNull();
  }

  @Test
  void withoutAnAuraNothingIsSlowed() {
    pair.bench.upgrade("herbalism", Wildgrowth.class, 0);
    SapClock sap = pair.learn(AbilitySlot.FIRST, 3, SapClock.class);
    FakeLiving near = pair.zombie(2.5D, 0.5D);

    sap.onTick();

    assertThat(near.effect(SLOWNESS)).isNull();
  }

  @Test
  void aSlowedMonsterLandsOnlyItsShareOfSwings() {
    SapClock sap = pair.learn(AbilitySlot.FIRST, 1, SapClock.class);
    FakeLiving near = pair.zombie(2.5D, 0.5D);
    sap.onTick();

    int landed = 0;
    for (int swing = 0; swing < 10; swing++) {
      EntityDamageByEntityEvent hit = pair.struckBy(near, 1D);
      landed += hit.isCancelled() ? 0 : 1;
    }

    assertThat(landed).isEqualTo(8);
  }

  @Test
  void anUnslowedMonsterLandsEverySwing() {
    pair.learn(AbilitySlot.FIRST, 1, SapClock.class);
    FakeLiving far = pair.zombie(200.5D, 0.5D);

    for (int swing = 0; swing < 5; swing++) {
      assertThat(pair.struckBy(far, 1D).isCancelled()).isFalse();
    }
  }

  @Test
  void aShotInsideTheAuraIsScaledOnce() {
    SapClock sap = pair.learn(AbilitySlot.FIRST, 1, SapClock.class);
    FakeLiving archer = pair.skeleton(30.5D, 0.5D);
    FakeProjectile arrow = pair.arrow(archer, 2.5D, 0.5D, ARROW_SPEED);

    sap.onTick();
    sap.onTick();

    assertThat(arrow.velocity().x()).isCloseTo(ARROW_SPEED * sap.getConfig().projectileScaleByLevel[0], within(1.0E-6D));
  }

  @Test
  void aShotASlowedMonsterLoosesIsScaledAfterLaunch() {
    SapClock sap = pair.learn(AbilitySlot.FIRST, 3, SapClock.class);
    FakeLiving archer = pair.skeleton(2.5D, 0.5D);
    sap.onTick();
    FakeProjectile arrow = pair.arrow(archer, 300.5D, 0.5D, ARROW_SPEED);

    pair.bench.adapt.post(new ProjectileLaunchEvent(arrow));
    pair.bench.advance(1);

    assertThat(arrow.velocity().x()).isCloseTo(ARROW_SPEED * sap.getConfig().projectileScaleByLevel[2], within(1.0E-6D));
  }

  @Test
  void playersGetTheLightVersion() {
    SapClock sap = pair.learn(AbilitySlot.FIRST, 3, SapClock.class);
    FakePlayer rival = pair.other("Rival", 2.5D, 0.5D);

    sap.onTick();

    assertThat(rival.effect(SLOWNESS)).isNotNull();
    assertThat(rival.effect(SLOWNESS).amplifier()).isZero();
    assertThat(sap.slowed(rival.uuid())).isNull();
  }

  @Test
  void bossesTakeHalf() {
    SapClock sap = pair.learn(AbilitySlot.FIRST, 3, SapClock.class);
    FakeLiving warden = pair.boss(2.5D, 0.5D);

    sap.onTick();

    SapClock.Slowed slow = sap.slowed(warden.uuid());
    assertThat(slow.attackSlow).isCloseTo(sap.getConfig().attackSlowByLevel[2] * sap.getConfig().bossScale, within(1.0E-9D));
    assertThat(slow.shotScale).isCloseTo(1D - (1D - sap.getConfig().projectileScaleByLevel[2]) * sap.getConfig().bossScale,
        within(1.0E-9D));
    assertThat(warden.effect(SLOWNESS).amplifier()).isZero();
  }

  @Test
  void passiveCreaturesAreLeftAlone() {
    SapClock sap = pair.learn(AbilitySlot.FIRST, 3, SapClock.class);
    FakeLiving cow = pair.cow(2.5D, 0.5D);

    sap.onTick();

    assertThat(cow.effect(SLOWNESS)).isNull();
  }
}
