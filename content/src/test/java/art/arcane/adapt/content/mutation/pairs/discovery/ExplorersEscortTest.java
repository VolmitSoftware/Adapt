package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillGolemancy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Golemancy, second ability: Explorer's Escort rewards following golems on first visits. */
class ExplorersEscortTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTopLevelHealsAndSpeedsMore() {
    ExplorersEscort escort = learn(3);

    assertThat(escort.heal(3)).isGreaterThan(escort.heal(1));
    assertThat(escort.speedTicks(3)).isGreaterThan(escort.speedTicks(1));
  }

  @Test
  void aFirstVisitWithoutGolemsLandsNothing() {
    ExplorersEscort escort = learn(1);
    DiscoveryBench.seeded(bench, "explorers-escort");

    escort.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  @Test
  void aKnownPlaceLandsNothing() {
    ExplorersEscort escort = learn(3);

    escort.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private ExplorersEscort learn(int level) {
    bench.ability("discovery", "golemancy", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "golemancy", AbilitySlot.SECOND, ExplorersEscort.class);
  }
}
