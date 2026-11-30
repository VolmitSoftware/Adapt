package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Rift, third ability: Atlas Recall catches Void Skin's fallback to world spawn. */
class AtlasRecallTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSpawnFallbackWithAnEmptyAtlasStaysAtSpawn() {
    bench.ability("discovery", "rift", AbilitySlot.THIRD, 1);
    lethalHit();

    PlayerTeleportEvent blink = toSpawn();

    assertThat(blink.to()).isEqualTo(bench.world.spawnLocation());
  }

  @Test
  void theTopLevelReachesFartherStructures() {
    bench.ability("discovery", "rift", AbilitySlot.THIRD, 3);
    AtlasRecall recall = bench.handler("discovery", "rift", AbilitySlot.THIRD, AtlasRecall.class);

    assertThat(recall.reach(3)).isGreaterThan(recall.reach(1));
  }

  @Test
  void aBlinkWithoutALethalHitIsLeftAlone() {
    bench.ability("discovery", "rift", AbilitySlot.THIRD, 3);

    assertThat(toSpawn().to()).isEqualTo(bench.world.spawnLocation());
    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private void lethalHit() {
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 40D,
        FinalDamage.IDENTITY));
  }

  private PlayerTeleportEvent toSpawn() {
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), bench.world.spawnLocation(),
        TeleportCause.PLUGIN));
  }
}
