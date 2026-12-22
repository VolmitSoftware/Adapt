package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFindEvent;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Agility, second ability: Uncharted Ground resets the air moves on every new chunk. */
class UnchartedGroundTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstEntryOfAChunkRefillsTheAirMovesAndGivesSpeed() {
    learn(1);
    Skyrunner sky = skyrunner(0);
    List<AdaptEffectEvent> rings = DiscoveryBench.cues(bench, "uncharted_ground");

    enterNewChunk();

    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(sky.getMidAirCharges(1));
    assertThat(bench.player.effect(SPEED)).isNotNull();
    assertThat(rings).hasSize(1);
  }

  @Test
  void aWallRefreshSpentThisJumpComesBack() {
    learn(1);
    Skyrunner sky = skyrunner(0);
    sky.wallRefreshes.put(bench.player.uuid(), 3);

    enterNewChunk();

    assertThat(sky.wallRefreshes).doesNotContainKey(bench.player.uuid());
  }

  @Test
  void aFindThatIsNotANewChunkDoesNothing() {
    learn(1);
    Skyrunner sky = skyrunner(0);

    bench.adapt.post(new DiscoveryFindEvent(bench.player, bench.player.location(), DiscoveryKind.BIOME));

    assertThat(sky.charges.get(bench.player.uuid())).isZero();
    assertThat(bench.player.effect(SPEED)).isNull();
  }

  @Test
  void ridingIntoANewChunkDoesNothing() {
    learn(1);
    Skyrunner sky = skyrunner(0);
    FakeLiving horse = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    horse.addPassenger(bench.player);

    enterNewChunk();

    assertThat(sky.charges.get(bench.player.uuid())).isZero();
    assertThat(bench.player.effect(SPEED)).isNull();
  }

  @Test
  void glidingIntoANewChunkDoesNothing() {
    learn(1);
    Skyrunner sky = skyrunner(0);
    bench.player.setGliding(true);

    enterNewChunk();

    assertThat(sky.charges.get(bench.player.uuid())).isZero();
    assertThat(bench.player.effect(SPEED)).isNull();
  }

  @Test
  void theSpeedGrowsWithTheLevel() {
    bench.kit.mutate("discovery", "agility");
    assertThat(speedAt(1)).satisfies((EffectInstance speed) -> {
      assertThat(speed.durationTicks()).isEqualTo(60);
      assertThat(speed.amplifier()).isZero();
    });
    assertThat(speedAt(2)).satisfies((EffectInstance speed) -> {
      assertThat(speed.durationTicks()).isEqualTo(100);
      assertThat(speed.amplifier()).isZero();
    });
    assertThat(speedAt(3)).satisfies((EffectInstance speed) -> {
      assertThat(speed.durationTicks()).isEqualTo(160);
      assertThat(speed.amplifier()).isEqualTo(1);
    });
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNothing() {
    bench.kit.mutate("discovery", "agility");
    Skyrunner sky = skyrunner(0);

    enterNewChunk();

    assertThat(sky.charges.get(bench.player.uuid())).isZero();
    assertThat(bench.player.effect(SPEED)).isNull();
  }

  private EffectInstance speedAt(int level) {
    bench.kit.learn("discovery", "agility", AbilitySlot.SECOND, level);
    bench.player.removeEffect(SPEED);
    enterNewChunk();
    return bench.player.effect(SPEED);
  }

  private void learn(int level) {
    bench.ability("discovery", "agility", AbilitySlot.SECOND, level);
  }

  /** Skyrunner at level 1, airborne with {@code charges} mid-air charges left. */
  private Skyrunner skyrunner(int charges) {
    Skyrunner sky = bench.upgrade("agility", Skyrunner.class, 1);
    bench.player.setOnGround(false);
    sky.setCharges(bench.player, charges, sky.getMidAirCharges(1));
    return sky;
  }

  private void enterNewChunk() {
    bench.adapt.post(new DiscoveryFindEvent(bench.player, bench.player.location(), null));
  }
}
