package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillPickaxes;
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

/** Pickaxes leading Herbalism, second ability: Lush Sense outlines the signs of a lush cave. */
class LushSenseTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeDisplays displays;

  @BeforeEach
  void start() {
    open(data);
  }

  private void open(Path dir) {
    bench = new SignatureBench(dir, List.of(SkillPickaxes.class, SkillHerbalism.class));
    bench.kit.mutate("pickaxe", "herbalism");
    PickaxeKit.learn(bench, "pickaxe", PickaxeQuarrySense.class, 1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.player.setSneaking(true);
    displays = PickaxeDisplays.install();
    bench.world.set(3, 60, 0, "rooted_dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
    FakeBindings.uninstall();
  }

  @Test
  void aScanOutlinesRootedDirt() {
    bench.kit.learn("pickaxe", "herbalism", AbilitySlot.SECOND, 1);
    String channel = bench.handler("pickaxe", "herbalism", AbilitySlot.SECOND, LushSense.class).getId().toString();

    scan();
    bench.adapt.awaitTicks(() -> !displays.keys(channel).isEmpty(), 5_000L);

    assertThat(displays.keys(channel)).contains("ore-3:60:0");
  }

  @Test
  void withoutTheAbilityRootedDirtStaysHidden() {
    scan();
    bench.advance(40);

    assertThat(displays.shown).noneMatch((PickaxeDisplays.Shown shown) -> shown.channel().contains("signature"));
  }

  @Test
  void onAKeyOfItsOwnTheQuarrySenseKeyAloneScansAndTheRightClickDoesNot() {
    bench.close();
    FakeBindings keys = FakeBindings.install();
    keys.rebind(PickaxesDeclarations.Bindings.QUARRY_SENSE);
    open(data.resolve("modded"));
    bench.player.setSneaking(false);
    bench.kit.learn("pickaxe", "herbalism", AbilitySlot.SECOND, 1);
    String channel = bench.handler("pickaxe", "herbalism", AbilitySlot.SECOND, LushSense.class).getId().toString();

    scan();
    bench.advance(40);
    assertThat(displays.keys(channel)).isEmpty();

    keys.press(bench.player, PickaxesDeclarations.Bindings.QUARRY_SENSE);
    bench.adapt.awaitTicks(() -> !displays.keys(channel).isEmpty(), 5_000L);

    assertThat(displays.keys(channel)).contains("ore-3:60:0");
  }

  private void scan() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
