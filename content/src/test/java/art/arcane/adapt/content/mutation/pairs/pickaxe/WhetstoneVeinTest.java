package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Swords, first ability: Whetstone Vein hones you from veinmined ore. */
class WhetstoneVeinTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillSwords.class));
    bench.kit.mutate("pickaxe", "swords");
    PickaxeKit.pickaxe(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void enoughVeinOreHonesAStep() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.FIRST, 1);
    bench.handler("pickaxe", "swords", AbilitySlot.FIRST, WhetstoneVein.class).getConfig().oresPerStepByLevel = new int[]{1, 1, 1};
    bench.player.inventory().setItem(1, FakeItem.tool("iron_sword", 250));
    double before = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);

    PickaxeKit.veinBreak(bench, bench.world.set(2, 60, 2, "iron_ore").blockAt(2, 60, 2), 0);
    bench.adapt.awaitTicks(() -> bench.player.attributeValue(Attributes.ATTACK_DAMAGE) > before, 2_000L);

    assertThat(bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(before + 1D);
  }

  @Test
  void withoutASwordOnTheHotbarNothingIsHoned() {
    bench.kit.learn("pickaxe", "swords", AbilitySlot.FIRST, 3);
    bench.handler("pickaxe", "swords", AbilitySlot.FIRST, WhetstoneVein.class).getConfig().oresPerStepByLevel = new int[]{1, 1, 1};
    double before = bench.player.attributeValue(Attributes.ATTACK_DAMAGE);

    PickaxeKit.veinBreak(bench, bench.world.set(2, 60, 2, "iron_ore").blockAt(2, 60, 2), 0);
    bench.advance(2);

    assertThat(bench.player.attributeValue(Attributes.ATTACK_DAMAGE)).isEqualTo(before);
  }
}
