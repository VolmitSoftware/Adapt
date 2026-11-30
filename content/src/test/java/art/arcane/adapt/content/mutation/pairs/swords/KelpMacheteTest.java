package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Seaborne, second ability: Kelp Machete cuts kelp underwater into the inventory. */
class KelpMacheteTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillSeaborne.class);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void anUnderwaterSwingCutsKelpIntoTheInventory() {
    swords.ability("seaborne", AbilitySlot.SECOND, 1);
    swords.bench.handler("swords", "seaborne", AbilitySlot.SECOND, KelpMachete.class);
    swords.machete(3);
    swords.bench.player.setInWater(true);
    BlockPos center = swords.swingCenter();
    swords.set(center, "kelp_plant");
    swords.set(new BlockPos(center.x(), center.y() + 1, center.z()), "kelp");

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("kelp"))).isEqualTo(2);
    assertThat(swords.block(center).type()).isEqualTo(Id.minecraft("water"));
  }

  @Test
  void theTopLevelReachesFarther() {
    swords.ability("seaborne", AbilitySlot.SECOND, 3);
    swords.machete(1);
    swords.bench.player.setInWater(true);
    BlockPos center = swords.swingCenter();
    swords.set(new BlockPos(center.x(), center.y(), center.z() + 3), "seagrass");

    swords.swing();

    assertThat(swords.block(new BlockPos(center.x(), center.y(), center.z() + 3)).type()).isEqualTo(Id.minecraft("water"));
  }

  @Test
  void aSwingOnDryLandLeavesKelpAlone() {
    swords.ability("seaborne", AbilitySlot.SECOND, 3);
    swords.machete(3);
    swords.set(swords.swingCenter(), "kelp");

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("kelp"))).isZero();
  }
}
