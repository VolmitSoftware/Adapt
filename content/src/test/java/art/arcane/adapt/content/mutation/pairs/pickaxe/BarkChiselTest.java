package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Axes, first ability: Bark Chisel chips planks and sticks off a log. */
class BarkChiselTest {
  private static final Id PLANKS = Id.minecraft("oak_planks");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAxes.class));
    bench.kit.mutate("pickaxe", "axes");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLogDoesNotRefillWhenOtherLogsHaveBeenChipped() {
    bench.kit.learn("pickaxe", "axes", AbilitySlot.FIRST, 1);
    BlockRef log = bench.world.set(1, 61, 1, "oak_log").blockAt(1, 61, 1);
    Id tool = bench.player.inventory().mainHand().type();
    for (int n = 0; n < 2; n++) {
      chip(log);
      bench.player.setCooldown(tool, 0);
    }
    for (int x = 2; x <= 514; x++) {
      chip(bench.world.set(x, 61, 1, "spruce_log").blockAt(x, 61, 1));
      bench.player.setCooldown(tool, 0);
    }
    chip(log);
    assertThat(bench.count(Id.minecraft("spruce_planks"))).isEqualTo(513);
    assertThat(bench.count(PLANKS)).isEqualTo(2);
  }

  @Test
  void placingALogCannotStartAFreshSupplyOfChips() {
    bench.kit.learn("pickaxe", "axes", AbilitySlot.FIRST, 3);
    BlockRef log = bench.world.set(1, 61, 1, "oak_log").blockAt(1, 61, 1);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(log);
      assertThat(XpProvenance.wasPlaced(log)).isTrue();
      chip(log);
    } finally {
      placed.uninstall();
    }

    assertThat(bench.count(PLANKS)).isZero();
    assertThat(bench.count(Id.minecraft("stick"))).isZero();
  }

  @Test
  void aLogGivesTwoChipsAndStays() {
    bench.kit.learn("pickaxe", "axes", AbilitySlot.FIRST, 1);
    BlockRef log = bench.world.set(1, 61, 1, "oak_log").blockAt(1, 61, 1);

    for (int click = 0; click < 3; click++) {
      chip(log);
      bench.player.setCooldown(bench.player.inventory().mainHand().type(), 0);
    }

    assertThat(bench.count(PLANKS)).isEqualTo(2);
    assertThat(bench.count(Id.minecraft("stick"))).isEqualTo(2);
    assertThat(log.type()).isEqualTo(Id.minecraft("oak_log"));
  }

  @Test
  void stoneGivesNoChips() {
    bench.kit.learn("pickaxe", "axes", AbilitySlot.FIRST, 3);

    chip(bench.world.set(1, 61, 1, "stone").blockAt(1, 61, 1));

    assertThat(bench.count(PLANKS)).isZero();
  }

  private void chip(BlockRef block) {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, BlockFace.NORTH, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
