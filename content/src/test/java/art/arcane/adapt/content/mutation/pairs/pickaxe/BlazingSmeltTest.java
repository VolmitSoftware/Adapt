package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Brewing, third ability: Blazing Smelt burns blaze powder for extra ingots. */
class BlazingSmeltTest {
  private static final Id POWDER = Id.minecraft("blaze_powder");
  private static final Id INGOT = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBrewing.class));
    bench.kit.mutate("pickaxe", "brewing");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    bench.player.inventory().setItem(20, new FakeItem(POWDER, 2));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void powderAddsAnIngotAndBurnsOnePowderPerBatch() {
    bench.kit.learn("pickaxe", "brewing", AbilitySlot.THIRD, 1);
    BlazingSmelt smelt = bench.handler("pickaxe", "brewing", AbilitySlot.THIRD, BlazingSmelt.class);
    smelt.getConfig().extraChanceByLevel = new double[]{1D, 1D, 1D};
    smelt.getConfig().oresPerPowder = 1;

    smelt();

    assertThat(bench.count(INGOT)).isGreaterThanOrEqualTo(2);
    assertThat(bench.count(POWDER)).isEqualTo(1);
  }

  @Test
  void withoutPowderNoExtraIngotFalls() {
    bench.kit.learn("pickaxe", "brewing", AbilitySlot.THIRD, 3);
    bench.handler("pickaxe", "brewing", AbilitySlot.THIRD, BlazingSmelt.class).getConfig().extraChanceByLevel =
        new double[]{1D, 1D, 1D};
    bench.player.inventory().clear(20);

    smelt();

    assertThat(bench.count(INGOT)).isBetween(1, 2);
  }

  private void smelt() {
    BlockRef ore = bench.world.set(3, 60, 3, "iron_ore").blockAt(3, 60, 3);
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(bench.world.createItemEntity(ore.center().position(), FakeItem.of("raw_iron")));
    bench.adapt.post(new BlockDropItemEvent(bench.player, ore, FakeBlockState.of("iron_ore"), items));
  }

}
