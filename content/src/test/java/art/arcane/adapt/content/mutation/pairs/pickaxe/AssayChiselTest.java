package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Discovery, third ability: Assay Chisel lights up the vein behind a chip. */
class AssayChiselTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeDisplays displays;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillDiscovery.class));
    bench.kit.mutate("pickaxe", "discovery");
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    displays = PickaxeDisplays.install();
    bench.world.set(1, 61, 1, "diamond_ore").set(2, 61, 1, "diamond_ore").set(3, 61, 1, "diamond_ore");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChipLightsTheRestOfTheVeinAndCountsIt() {
    bench.kit.learn("pickaxe", "discovery", AbilitySlot.THIRD, 1);
    String channel = bench.handler("pickaxe", "discovery", AbilitySlot.THIRD, AssayChisel.class).getId().toString();

    chip();
    bench.advance(2);

    assertThat(displays.keys(channel)).containsExactlyInAnyOrder("ore-2:61:1", "ore-3:61:1");
    assertThat(bench.player.actionBars()).anyMatch((String bar) -> bar.contains("3"));
  }

  @Test
  void withoutTheAbilityTheVeinStaysDark() {
    chip();
    bench.advance(2);

    assertThat(displays.shown).noneMatch((PickaxeDisplays.Shown shown) -> shown.channel().contains("signature"));
  }

  private void chip() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), bench.world.blockAt(1, 61, 1), BlockFace.NORTH, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
  }
}
