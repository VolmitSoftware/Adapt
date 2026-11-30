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

/** Pickaxes leading Crafting, first ability: Vein to Block compacts a vein's haul into storage blocks. */
class VeinToBlockTest {
  private static final Id INGOT = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillCrafting.class));
    bench.kit.mutate("pickaxe", "crafting");
    PickaxeKit.pickaxe(bench);
    bench.player.inventory().setItem(5, new FakeItem(INGOT, 20));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aVeinCompactsEveryNineIngotsAndPaysExperience() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.FIRST, 1);

    PickaxeKit.veinBreak(bench, bench.world.set(2, 60, 2, "iron_ore").blockAt(2, 60, 2), 0);
    bench.advance(4);

    assertThat(bench.count(Id.minecraft("iron_block"))).isEqualTo(2);
    assertThat(bench.count(INGOT)).isEqualTo(2);
    assertThat(bench.world.experience()).contains(4);
  }

  @Test
  void aStoneVeinCompactsNothing() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.FIRST, 3);

    PickaxeKit.veinBreak(bench, bench.world.set(2, 60, 2, "obsidian").blockAt(2, 60, 2), 0);
    bench.advance(4);

    assertThat(bench.count(INGOT)).isEqualTo(20);
  }
}
