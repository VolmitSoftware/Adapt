package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Excavation, first ability: Trench Machete digs soft ground with the Machete swing. */
class TrenchMacheteTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillExcavation.class);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSwingDigsUpToItsLimitOfSoftBlocksIntoTheInventory() {
    swords.ability("excavation", AbilitySlot.FIRST, 1);
    swords.bench.handler("swords", "excavation", AbilitySlot.FIRST, TrenchMachete.class);
    swords.machete(3);
    dirtAround();

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("dirt")) + swords.bench.count(Id.minecraft("sand"))).isEqualTo(4);
  }

  @Test
  void theTopLevelDigsMore() {
    swords.ability("excavation", AbilitySlot.FIRST, 3);
    swords.machete(3);
    dirtAround();

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("dirt"))).isEqualTo(7);
  }

  @Test
  void stoneAndPlayersWithoutItStayPut() {
    swords.bench.kit.mutate("swords", "excavation");
    swords.machete(3);
    dirtAround();

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("dirt"))).isZero();
    assertThat(TrenchMachete.isSoft(Id.minecraft("stone"))).isFalse();
  }

  private void dirtAround() {
    BlockPos center = swords.swingCenter();
    swords.set(center, "dirt");
    swords.set(new BlockPos(center.x() + 1, center.y(), center.z()), "dirt");
    swords.set(new BlockPos(center.x() - 1, center.y(), center.z()), "sand");
    swords.set(new BlockPos(center.x(), center.y() - 1, center.z()), "dirt");
    swords.set(new BlockPos(center.x(), center.y() + 1, center.z()), "dirt");
    swords.set(new BlockPos(center.x(), center.y(), center.z() + 1), "dirt");
    swords.set(new BlockPos(center.x(), center.y(), center.z() - 1), "dirt");
    swords.set(new BlockPos(center.x() + 1, center.y() + 1, center.z()), "dirt");
  }
}
