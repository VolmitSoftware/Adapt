package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.BurningCreeper;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Chronos, third ability: Stopwatch Flask stops time for the mobs a harmful brew hits. */
class StopwatchFlaskTest {
  private static final double SPEED = 0.25D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private StopwatchFlask flask;
  private final Map<EntityRef, Integer> stopped = new ConcurrentHashMap<>();

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillChronos.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(TimePort.class);
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void flask(int level) {
    bench.ability("brewing", "chronos", AbilitySlot.THIRD, level);
    flask = bench.handler("brewing", "chronos", AbilitySlot.THIRD, StopwatchFlask.class);
  }

  private void realClock() {
    AdaptPorts.install(TimePort.class, new TimePort() {
      @Override
      public boolean entitiesAvailable() {
        return true;
      }

      @Override
      public boolean scale(EntityRef entity, double factor, int ticks) {
        if (factor == 0D) {
          stopped.put(entity, ticks);
        }
        return true;
      }
    });
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, 3.5D);
    zombie.setAttributeBase(Attributes.MOVEMENT_SPEED, SPEED);
    return zombie;
  }

  private void splash(String potion, LivingRef... hit) {
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, potion), bench.player.location().add(0D, 0D, 3D), hit);
  }

  @Test
  void aMobHitIsStoppedForTheLevelLength() {
    flask(1);
    FakeLiving zombie = zombie(0.5D);

    splash("weakness", zombie);
    bench.advance(2);

    assertThat(TemporalFreezeRegistry.isFrozen(zombie)).isTrue();
    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0D, within(1.0E-9D));
    bench.advance(25);
    assertThat(TemporalFreezeRegistry.isFrozen(zombie)).isFalse();
    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(SPEED, within(1.0E-9D));
  }

  @Test
  void aLitCreeperDoesNotExplodeWhileFrozenAndBurnsOnOnceItThaws() {
    flask(3);
    BurningCreeper creeper = BurningCreeper.at(bench.world, 0.5D, SignatureBench.Y, 3.5D, 14);

    splash("weakness", creeper.mob());
    creeper.burn(() -> bench.advance(1), 40);
    assertThat(creeper.exploded()).isFalse();
    assertThat(creeper.mob().swell()).isBetween(13, 16);
    creeper.burn(() -> bench.advance(1), 20);

    assertThat(creeper.exploded()).isTrue();
  }

  @Test
  void aCreeperAboutToExplodeIsStoppedInTime() {
    flask(1);
    BurningCreeper creeper = BurningCreeper.at(bench.world, 0.5D, SignatureBench.Y, 3.5D, 28);

    splash("weakness", creeper.mob());
    creeper.burn(() -> bench.advance(1), 20);

    assertThat(creeper.exploded()).isFalse();
  }

  @Test
  void aCreeperLitWhileFrozenHissesOnce() {
    flask(3);
    BurningCreeper creeper = BurningCreeper.at(bench.world, 0.5D, SignatureBench.Y, 3.5D, 0);

    splash("weakness", creeper.mob());
    creeper.burn(() -> bench.advance(1), 40);

    assertThat(creeper.exploded()).isFalse();
    assertThat(creeper.hisses()).isEqualTo(1);
  }

  @Test
  void whereTicksScaleItStopsTheMobsTicks() {
    flask(1);
    realClock();
    FakeLiving zombie = zombie(0.5D);

    splash("weakness", zombie);
    bench.advance(2);

    assertThat(stopped).containsEntry(zombie, 20);
  }

  @Test
  void aLevelChangeScalesTheFreeze() {
    flask(3);
    realClock();
    FakeLiving zombie = zombie(0.5D);

    splash("weakness", zombie);
    bench.advance(2);

    assertThat(stopped).containsEntry(zombie, 40);
  }

  @Test
  void aBossFreezesForHalf() {
    flask(3);
    realClock();
    FakeLiving boss = zombie(0.5D);
    boss.trait(EntityTrait.BOSS);

    splash("weakness", boss);
    bench.advance(2);

    assertThat(stopped).containsEntry(boss, 20);
  }

  @Test
  void effectsComeBackWithTheirFullRemainingLength() {
    flask(1);
    FakeLiving zombie = zombie(0.5D);
    zombie.addEffect(EffectInstance.of(BrewTestKit.WEAKNESS, 1_800, 0));

    splash("weakness", zombie);
    bench.advance(2);
    zombie.addEffect(EffectInstance.of(BrewTestKit.WEAKNESS, 1_000, 0));
    bench.advance(25);

    assertThat(zombie.effect(BrewTestKit.WEAKNESS).durationTicks()).isEqualTo(1_800);
  }

  @Test
  void aPlayerIsSlowedAndNeverFrozen() {
    flask(1);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 3.5D);
    rival.setAttributeBase(Attributes.JUMP_STRENGTH, 0.42D);

    splash("weakness", rival);
    bench.advance(2);

    assertThat(rival.effect(BrewTestKit.SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(rival.attributeValue(Attributes.JUMP_STRENGTH)).isCloseTo(0D, within(1.0E-9D));
    assertThat(TemporalFreezeRegistry.isFrozen(rival)).isFalse();
    bench.advance(20);
    assertThat(rival.attributeValue(Attributes.JUMP_STRENGTH)).isCloseTo(0.42D, within(1.0E-9D));
  }

  @Test
  void aPlayerCannotBeSlowedAgainDuringTheLockout() {
    flask(1);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 3.5D);

    assertThat(flask.slow(rival, 1)).isTrue();
    rival.removeEffect(BrewTestKit.SLOWNESS);

    assertThat(flask.slow(rival, 1)).isFalse();
    assertThat(rival.hasEffect(BrewTestKit.SLOWNESS)).isFalse();
  }

  @Test
  void aPlayerWhereFightingIsOffIsLeftAlone() {
    flask(1);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 3.5D);

    BrewTestKit.withoutPvp(() -> {
      splash("weakness", rival);
      bench.advance(2);
    });

    assertThat(rival.hasEffect(BrewTestKit.SLOWNESS)).isFalse();
  }

  @Test
  void aPetIsNeverStopped() {
    flask(1);
    FakeLiving wolf = BrewTestKit.pet(bench, 1.5D);

    splash("weakness", wolf);
    bench.advance(2);

    assertThat(TemporalFreezeRegistry.isFrozen(wolf)).isFalse();
  }

  @Test
  void aSplashSomeoneElseBrewedStopsNothing() {
    flask(1);
    FakeLiving zombie = zombie(0.5D);

    BrewTestKit.splash(bench, Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("weakness")),
        bench.player.location().add(0D, 0D, 3D), zombie);
    bench.advance(2);

    assertThat(TemporalFreezeRegistry.isFrozen(zombie)).isFalse();
  }

  @Test
  void theCooldownKeepsASecondSplashFromFreezing() {
    flask(1);
    FakeLiving first = zombie(0.5D);
    FakeLiving second = zombie(2.5D);
    splash("weakness", first);
    bench.advance(30);

    splash("weakness", second);
    bench.advance(2);

    assertThat(TemporalFreezeRegistry.isFrozen(second)).isFalse();
    assertThat(bench.ready(flask)).isFalse();
  }

  @Test
  void theCooldownShortensFromTenSecondsToSix() {
    flask(1);

    assertThat(flask.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(flask.cooldownMillis(2)).isEqualTo(8_000L);
    assertThat(flask.cooldownMillis(3)).isEqualTo(6_000L);
  }

  @Test
  void unregisteringReleasesEveryFreeze() {
    flask(3);
    FakeLiving zombie = zombie(0.5D);
    splash("weakness", zombie);
    bench.advance(2);
    assertThat(TemporalFreezeRegistry.isFrozen(zombie)).isTrue();

    flask.unregister();

    assertThat(TemporalFreezeRegistry.isFrozen(zombie)).isFalse();
  }

  @Test
  void theFreezeAndTheThawEachSendTheCue() {
    flask(1);
    FakeLiving zombie = zombie(0.5D);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.STOPWATCH_FLASK);

    splash("weakness", zombie);
    bench.advance(2);
    assertThat(cues).hasSize(1);
    bench.advance(25);

    assertThat(cues).hasSize(2);
  }
}
