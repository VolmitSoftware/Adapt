package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Crafting, third ability: Field Mend patches a caught pickaxe with its material. */
class FieldMendTest {
  private static final Id INGOT = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillCrafting.class));
    bench.kit.mutate("pickaxe", "crafting");
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anIngotPatchesThePickaxe() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.THIRD, 1);
    bench.player.inventory().setItem(5, new FakeItem(INGOT, 3));

    PickaxeKit.pactCatch(bench);

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(224);
    assertThat(bench.count(INGOT)).isEqualTo(2);
  }

  @Test
  void withoutAnIngotThePickaxeStaysWorn() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.THIRD, 3);

    PickaxeKit.pactCatch(bench);

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(249);
  }
}
