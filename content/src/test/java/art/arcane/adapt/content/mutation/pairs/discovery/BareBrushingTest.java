package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Unarmed, third ability: Bare Brushing brushes suspicious blocks with an empty hand. */
class BareBrushingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillUnarmed.class));
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("suspicious_sand"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void enoughStrokesBrushTheBlockClean() {
    learn(1);

    for (int stroke = 0; stroke < 4; stroke++) {
      stroke();
    }

    assertThat(bench.world.blockAt(1, SignatureBench.Y, 0).type()).isEqualTo(Id.minecraft("sand"));
    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theTopLevelBrushesFaster() {
    BareBrushing brushing = learn(3);

    assertThat(brushing.speed(3)).isGreaterThan(brushing.speed(1));
  }

  @Test
  void aHandHoldingSomethingDoesNotBrush() {
    learn(3);
    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));

    for (int stroke = 0; stroke < 4; stroke++) {
      stroke();
    }

    assertThat(bench.world.blockAt(1, SignatureBench.Y, 0).type()).isEqualTo(Id.minecraft("suspicious_sand"));
  }

  private BareBrushing learn(int level) {
    bench.ability("discovery", "unarmed", AbilitySlot.THIRD, level);
    BareBrushing brushing = bench.handler("discovery", "unarmed", AbilitySlot.THIRD, BareBrushing.class);
    brushing.getConfig().strokeMillis = 0L;
    return brushing;
  }

  private void stroke() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), bench.world.blockAt(1, SignatureBench.Y, 0), BlockFace.UP, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
