package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Architect, third ability: Overlook Platform refills Magic Foundation on a first visit. */
class OverlookPlatformTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private ArchitectFoundation foundation;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNewBiomeClearsTheFoundationCooldown() {
    OverlookPlatform platform = learn(1);
    foundation.cooldowns.put(bench.player.uuid(), System.currentTimeMillis() + 60_000L);

    visitNewBiome(platform);

    assertThat(foundation.cooldowns).doesNotContainKey(bench.player.uuid());
  }

  @Test
  void theTopLevelRefillsTheWholeBudget() {
    OverlookPlatform platform = learn(3);
    foundation.blockPower.put(bench.player.uuid(), 0);

    visitNewBiome(platform);

    assertThat(foundation.blockPower.get(bench.player.uuid())).isPositive();
  }

  @Test
  void aKnownBiomeChangesNothing() {
    OverlookPlatform platform = learn(3);
    platform.onTick();
    bench.advance(2);
    foundation.cooldowns.put(bench.player.uuid(), System.currentTimeMillis() + 60_000L);

    platform.onTick();
    bench.advance(2);

    assertThat(foundation.cooldowns).containsKey(bench.player.uuid());
  }

  private OverlookPlatform learn(int level) {
    bench.ability("discovery", "architect", AbilitySlot.THIRD, level);
    foundation = (ArchitectFoundation) bench.registry.getAdaptation(ArchitectFoundation.ID);
    bench.upgrade("architect", Skyhook.class, 1);
    return bench.handler("discovery", "architect", AbilitySlot.THIRD, OverlookPlatform.class);
  }

  private void visitNewBiome(OverlookPlatform platform) {
    PlayerApi.profile(bench.profile).addStat("discovery.pairs.overlook-platform.seeded", 1);
    platform.onTick();
    bench.advance(2);
  }
}
