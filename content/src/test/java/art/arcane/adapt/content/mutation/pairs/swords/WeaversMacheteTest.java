package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Crafting, second ability: Weaver's Machete turns cut plants into sticks and string. */
class WeaversMacheteTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillCrafting.class);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aCobwebAlwaysGivesString() {
    swords.ability("crafting", AbilitySlot.SECOND, 1);
    swords.bench.handler("swords", "crafting", AbilitySlot.SECOND, WeaversMachete.class);
    swords.machete(3);
    swords.set(swords.swingCenter(), "cobweb");

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("string"))).isEqualTo(1);
  }

  @Test
  void bushesAddUpToASticks() {
    swords.ability("crafting", AbilitySlot.SECOND, 3);
    swords.bench.handler("swords", "crafting", AbilitySlot.SECOND, WeaversMachete.class).getConfig().plantsPerItemByLevel =
        new int[]{2, 2, 2};
    swords.machete(3);
    BlockPos center = swords.swingCenter();
    swords.set(center, "dead_bush");
    swords.set(new BlockPos(center.x() + 1, center.y(), center.z()), "oak_sapling");

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("stick"))).isEqualTo(1);
  }

  @Test
  void otherBlocksCountForNothing() {
    assertThat(WeaversMachete.material(Id.minecraft("stone"))).isNull();
    assertThat(WeaversMachete.material(Id.minecraft("vine"))).isEqualTo(Id.minecraft("string"));
  }
}
