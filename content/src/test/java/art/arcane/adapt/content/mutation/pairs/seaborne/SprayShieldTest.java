package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Blocking, second ability: Spray Shield soaks the blocker for their Seaborne powers alone. */
class SprayShieldTest {
  private static final Id REGENERATION = Id.minecraft("regeneration");

  @TempDir
  Path data;

  private GuardRig rig;
  private SprayShield spray;
  private Leviathan leviathan;

  @BeforeEach
  void start() {
    rig = new GuardRig(data);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBlockedNaturalHitCountsAsWetForWardRegenFeedAndStormStrike() {
    learn(1, 2);
    FakeLiving zombie = rig.zombie(2D);

    rig.blockedMelee(zombie, 4D);
    for (int i = 0; i < 4; i++) {
      spray.tick(rig.player);
    }

    assertThat(rig.player.absorption()).isPositive();
    assertThat(rig.player.effect(REGENERATION)).isNotNull();
    assertThat(exhaustion()).isZero();
    assertThat(SeaborneKit.storm().strikeAt(rig.player, rig.zombie(1.5D))).isTrue();
  }

  @Test
  void withoutABlockNothingIsWet() {
    learn(1, 2);

    spray.tick(rig.player);

    assertThat(rig.player.absorption()).isZero();
    assertThat(exhaustion()).isPositive();
    assertThat(SeaborneKit.storm().strikeAt(rig.player, rig.zombie(1.5D))).isFalse();
  }

  @Test
  void regenerationRunsOneLevelBelowTheSeas() {
    learn(1, 3);

    rig.blockedMelee(rig.zombie(2D), 4D);
    spray.tick(rig.player);

    EffectInstance regen = rig.player.effect(REGENERATION);
    assertThat(leviathan.wetAmplifier(rig.player)).isPositive();
    assertThat(regen).isNotNull();
    assertThat(regen.amplifier()).isEqualTo(leviathan.wetAmplifier(rig.player) - 1);
  }

  @Test
  void theSoakLastsTheLevelsTimeAndRefreshesOnTheNextBlock() throws Exception {
    learn(1, 2);
    soakMillis(1_000L, 5_000L, 5_000L);
    FakeLiving zombie = rig.zombie(2D);

    rig.blockedMelee(zombie, 4D);
    Thread.sleep(600L);
    rig.blockedMelee(zombie, 4D);
    Thread.sleep(600L);
    boolean refreshed = soaked();
    Thread.sleep(1_100L);

    assertThat(refreshed).isTrue();
    assertThat(soaked()).isFalse();
  }

  @Test
  void aHigherLevelSoaksLonger() throws Exception {
    learn(2, 2);
    soakMillis(100L, 2_000L, 2_000L);

    rig.blockedMelee(rig.zombie(2D), 4D);
    Thread.sleep(400L);

    assertThat(soaked()).isTrue();
  }

  @Test
  void blocksFromSpawnerMobsAndDispensersDoNotSoak() {
    learn(3, 2);

    rig.blockedMelee(rig.farmed(2D), 4D);
    rig.blockedShot(null, 4D);
    spray.tick(rig.player);

    assertThat(soaked()).isFalse();
    assertThat(rig.player.absorption()).isZero();
  }

  @Test
  void otherAbilitiesThatReadWetAreUnaffected() {
    learn(3, 2);

    rig.blockedMelee(rig.zombie(2D), 4D);

    assertThat(soaked()).isTrue();
    assertThat(SeaborneWet.isWet(rig.player)).isFalse();
  }

  @Test
  void whereTheSoakCueIsNotAttachedAClientWithTheModSeesTheDrips() {
    learn(1, 2);
    CueClients clients = CueClients.install(rig.sea.bench.adapt, rig.player);
    clients.plain(2.5D, SignatureBench.Y, 2.5D);

    rig.blockedMelee(rig.zombie(2D), 4D);
    spray.tick(rig.player);

    assertThat(rig.sea.bench.platform.fx().particles()).anyMatch((RecordingFx.Particle particle) ->
        particle.viewer() == rig.player && particle.spec().equals(Particles.dust(SkillMaterial.SEABORNE_WATER, 0.6F)));
  }

  private void learn(int level, int leviathanLevel) {
    spray = rig.sea.ability(AbilitySlot.SECOND, level, SprayShield.class);
    rig.arm();
    leviathan = rig.sea.bench.upgrade("seaborne", Leviathan.class, leviathanLevel);
  }

  /** Whether the soak runs right now, read through Rain-Fed's hunger cover. */
  private boolean soaked() {
    return exhaustion() == 0F;
  }

  private float exhaustion() {
    EntityExhaustionEvent e = rig.sea.bench.adapt.post(new EntityExhaustionEvent(rig.player, EntityExhaustionEvent.Reason.SPRINT, 0.1F));
    return e.exhaustion();
  }

  private void soakMillis(long... millis) throws ReflectiveOperationException {
    Field field = SprayShield.Config.class.getDeclaredField("soakMillisByLevel");
    field.setAccessible(true);
    field.set(spray.getConfig(), millis);
  }
}
