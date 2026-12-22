package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Tragoul, third ability: Plague Clap spreads Poison and Wither. */
class PlagueClapTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillTragOul.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private PlagueClap learn(int level) {
    bench.ability("unarmed", "tragoul", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "tragoul", AbilitySlot.THIRD, PlagueClap.class);
  }

  @Test
  void aClapSpreadsThreeQuartersThePoisonAtTheFirstLevel() {
    learn(1);
    zombie.addEffect(EffectInstance.of(Id.minecraft("poison"), 100, 0));
    FakeLiving other = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 3.5D);

    moves.clap();

    assertThat(other.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(75);
  }

  @Test
  void theTopLevelSpreadsAllOfTheWither() {
    learn(3);
    zombie.addEffect(EffectInstance.of(Id.minecraft("wither"), 100, 1));
    FakeLiving other = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 3.5D);

    moves.clap();

    assertThat(other.effect(Id.minecraft("wither")).durationTicks()).isEqualTo(100);
  }

  @Test
  void aCleanConeIsPoisonedForThreeSecondsAtTheFirstLevel() {
    learn(1);
    zombie.remove();
    FakeLiving pig = bench.world.add(new FakeLiving(Id.minecraft("pig"), new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D)));

    moves.clap();

    assertThat(pig.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(60);
    assertThat(pig.effect(Id.minecraft("poison")).amplifier()).isZero();
  }

  @Test
  void anUndeadTargetIsWitheredInsteadForFiveSecondsAtTheTopLevel() {
    learn(3);

    moves.clap();

    assertThat(zombie.hasEffect(Id.minecraft("poison"))).isFalse();
    assertThat(zombie.effect(Id.minecraft("wither")).durationTicks()).isEqualTo(100);
    assertThat(zombie.effect(Id.minecraft("wither")).amplifier()).isZero();
  }

  @Test
  void aCarrierInTheConeSpreadsRatherThanSeeds() {
    learn(1);
    zombie.addEffect(EffectInstance.of(Id.minecraft("wither"), 200, 0));
    FakeLiving pig = bench.world.add(new FakeLiving(Id.minecraft("pig"), new Loc(bench.world, 1.5D, SignatureBench.Y, 3.5D)));

    moves.clap();

    assertThat(pig.effect(Id.minecraft("wither")).durationTicks()).isEqualTo(150);
    assertThat(pig.hasEffect(Id.minecraft("poison"))).isFalse();
  }

  @Test
  void anEmptyConeMissesWithoutPushing() {
    learn(3);
    zombie.remove();

    moves.clap();

    assertThat(bench.player.heardSounds()).isEmpty();
  }

  @Test
  void theClapRestsAtLeastEightSeconds() {
    PlagueClap clap = learn(3);

    assertThat(clap.cooldownMillis(1)).isGreaterThanOrEqualTo(12_000L);
    assertThat(clap.cooldownMillis(3)).isEqualTo(8_000L);
  }

  @Test
  void aCleanConeSeedsEveryCreatureWithItsOwnIndexAndSendsNoSpread() {
    learn(1);
    FakeLiving other = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 3.5D);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      moves.clap();

      assertThat(spy.named("plague_seed")).extracting((UnarmedCueSpy.Sent seed) -> seed.args().integer("index", -1))
          .containsExactlyInAnyOrder(0, 1);
      assertThat(spy.sent("plague_spread")).isFalse();
      assertThat(spy.named("plague_carrier")).hasSize(2).allMatch(UnarmedCueSpy.Sent::attached);
    }
    assertThat(other.hasEffect(Id.minecraft("wither"))).isTrue();
  }

  @Test
  void theSpreadRunsFromTheCarrierAndOnlyItsFirstVictimIsHeard() {
    learn(1);
    zombie.addEffect(EffectInstance.of(Id.minecraft("poison"), 100, 0));
    MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 3.5D);
    MutationKit.zombie(bench.world, -0.5D, SignatureBench.Y, 3.5D);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      moves.clap();

      assertThat(spy.named("plague_spread")).hasSize(2)
          .allSatisfy((UnarmedCueSpy.Sent spread) -> assertThat(spread.at().position()).isEqualTo(zombie.location().position()))
          .filteredOn((UnarmedCueSpy.Sent spread) -> spread.args().flag("first")).hasSize(1);
    }
  }

  @Test
  void oneClapIsHeardOnceHoweverManyCreaturesItReaches() {
    learn(1);
    MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 3.5D);
    MutationKit.zombie(bench.world, -0.5D, SignatureBench.Y, 3.5D);

    moves.clap();

    assertThat(bench.player.heardSounds()).filteredOn(Sounds.BLOCK_HONEY_BLOCK_SLIDE::equals).hasSize(1);
  }

  @Test
  void plainViewersSeeBloodDustAndNoSneezeOrExplosion() {
    learn(1);

    moves.clap();

    List<RecordingFx.Particle> particles = bench.platform.fx().particles();
    assertThat(particles).noneMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("sneeze")))
        .noneMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("explosion")))
        .anyMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("dust")));
  }

  @Test
  void theCarrierLetsGoWhenThePlagueEnds() {
    learn(1);
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      moves.clap();
      UnarmedCueSpy.Sent carrier = spy.named("plague_carrier").get(0);
      assertThat(carrier.args().integer("ticks", 0)).isEqualTo(60);
      assertThat(carrier.live()).isTrue();

      bench.advance(61);

      assertThat(carrier.live()).isFalse();
    }
  }
}
