package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Architect, first ability: Clearing Cut takes back your recent placements with the Machete swing. */
class ClearingCutTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillArchitect.class);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSwingGivesBackYourOwnRecentPlacement() {
    swords.ability("architect", AbilitySlot.FIRST, 1);
    swords.bench.handler("swords", "architect", AbilitySlot.FIRST, ClearingCut.class);
    swords.machete(3);
    BlockPos center = swords.swingCenter();
    place(center, "glass");

    swords.swing();

    assertThat(swords.block(center).isAir()).isTrue();
    assertThat(swords.bench.count(Id.minecraft("glass"))).isEqualTo(1);
  }

  @Test
  void aBlockYouDidNotPlaceStays() {
    swords.ability("architect", AbilitySlot.FIRST, 3);
    swords.machete(3);
    BlockPos center = swords.swingCenter();
    place(new BlockPos(center.x() + 1, center.y(), center.z()), "glass");
    swords.set(center, "glass");

    swords.swing();

    assertThat(swords.block(center).type()).isEqualTo(Id.minecraft("glass"));
  }

  private void place(BlockPos at, String type) {
    swords.set(at, type);
    swords.bench.adapt.post(new BlockPlaceEvent(swords.bench.player, swords.block(at), FakeBlockState.of("air"),
        swords.block(new BlockPos(at.x(), at.y() - 1, at.z())), new FakeItem(Id.minecraft(type), 1), Hand.MAIN_HAND));
  }
}
