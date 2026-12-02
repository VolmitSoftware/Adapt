package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Axes, first ability: Sawyer's Fill cuts logs for a short plank fill. */
class SawyersFillTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "axes", SkillAxes.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aShortPlankFillCutsYourLogs() {
    rig.learn(AbilitySlot.FIRST, 1, SawyersFill.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.player.setSneaking(true);
    for (int x = -1; x <= 1; x++) {
      rig.block(x, SignatureBench.Y, 3, "oak_planks");
    }
    FakeItem logs = FakeItem.of("oak_log");
    logs.setAmount(5);
    rig.bench.player.inventory().setItem(6, logs);
    FakeItem hand = FakeItem.of("oak_planks");
    rig.bench.player.holding(hand);

    rig.block(0, SignatureBench.Y, 4, "oak_planks");
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, rig.bench.world.blockAt(0, SignatureBench.Y, 4), FakeBlockState.of("air"),
        rig.bench.world.blockAt(0, SignatureBench.Y, 3), hand, Hand.MAIN_HAND));

    assertThat(hand.amount()).isEqualTo(1);
    hand.setAmount(0);
    rig.bench.advance(1);
    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(4);
    assertThat(rig.bench.count(Id.minecraft("oak_planks"))).isEqualTo(4);
    assertThat(rig.bench.count(Id.minecraft("oak_log"))).isEqualTo(4);
  }

  @Test
  void strippedLogsNeedTheSecondLevel() {
    assertThat(SawyersFill.log(Id.minecraft("stripped_oak_log"), 1)).isNull();
    assertThat(SawyersFill.log(Id.minecraft("stripped_oak_log"), 2)).isEqualTo(Id.minecraft("oak_log"));
    assertThat(SawyersFill.log(Id.minecraft("crimson_planks"), 1)).isEqualTo(Id.minecraft("crimson_stem"));
  }
}
