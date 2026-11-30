package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.GeneratedStructure;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Discovery, second ability: Ruin Whetstone sharpens longer at a grindstone inside a structure. */
class RuinWhetstoneTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillDiscovery.class);
    swords.bench.player.setLevel(10);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aRitualInsideAStructureLastsTheRuinTime() {
    swords.ability("discovery", AbilitySlot.SECOND, 1);
    swords.bench.handler("swords", "discovery", AbilitySlot.SECOND, RuinWhetstone.class);
    SwordsWhetstoneRitual ritual = swords.ritual(1);
    ruin();

    swords.grind();

    assertThat(left(ritual)).isGreaterThan(55_000L);
  }

  @Test
  void aRitualAtHomeKeepsTheRitualsOwnTime() {
    swords.ability("discovery", AbilitySlot.SECOND, 3);
    SwordsWhetstoneRitual ritual = swords.ritual(1);

    swords.grind();

    assertThat(left(ritual)).isBetween(1L, 30_000L);
  }

  @Test
  void aPlayerWithoutItGetsTheRitualsOwnTimeInARuin() {
    swords.bench.kit.mutate("swords", "discovery");
    SwordsWhetstoneRitual ritual = swords.ritual(1);
    ruin();

    swords.grind();

    assertThat(left(ritual)).isBetween(1L, 30_000L);
  }

  private void ruin() {
    swords.bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("village_plains"),
        Id.minecraft("jigsaw"), Box.around(new Vec3(0D, 61D, 0D), 16D, 16D, 16D))));
  }

  private long left(SwordsWhetstoneRitual ritual) {
    return ritual.sharpUntil.getOrDefault(swords.bench.player.uuid(), 0L) - System.currentTimeMillis();
  }
}
