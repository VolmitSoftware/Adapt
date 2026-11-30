package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Seaborne, second ability: Salvage Scan outlines sunken containers. */
class SalvageScanTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeDisplays displays;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillSeaborne.class));
    bench.kit.mutate("pickaxe", "seaborne");
    PickaxeKit.learn(bench, "pickaxe", PickaxeQuarrySense.class, 1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.player.setSneaking(true);
    displays = PickaxeDisplays.install();
    bench.world.set(3, 60, 0, "chest");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aScanUnderWaterOutlinesTheChest() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.SECOND, 1);
    String channel = bench.handler("pickaxe", "seaborne", AbilitySlot.SECOND, SalvageScan.class).getId().toString();
    bench.player.setInWater(true);

    scan();
    bench.adapt.awaitTicks(() -> !displays.keys(channel).isEmpty(), 5_000L);

    assertThat(displays.keys(channel)).contains("ore-3:60:0");
  }

  @Test
  void aScanOnDryLandOutlinesNoContainer() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.SECOND, 3);
    String channel = bench.handler("pickaxe", "seaborne", AbilitySlot.SECOND, SalvageScan.class).getId().toString();

    scan();
    bench.advance(40);

    assertThat(displays.keys(channel)).isEmpty();
  }

  private void scan() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
