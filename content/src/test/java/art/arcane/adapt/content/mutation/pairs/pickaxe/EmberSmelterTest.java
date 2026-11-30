package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Golemancy, first ability: Ember Smelter has an Ember golem smelt your ore. */
class EmberSmelterTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeGolems golems;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillGolemancy.class));
    bench.kit.mutate("pickaxe", "golemancy");
    PickaxeKit.pickaxe(bench);
    golems = new PickaxeGolems(bench.world, bench.player);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void anEmberGolemNearbySmeltsTheOreIntoYourInventory() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.FIRST, 1);
    golems.golem(GolemBody.IRON, 3.5D, 20D, List.of(new GolemRune(GolemRuneType.EMBER, 1)), List.of(), null);

    dig();

    assertThat(bench.player.inventory().contains(Id.minecraft("iron_ingot"), 1)).isTrue();
  }

  @Test
  void aGolemWithoutAnEmberRuneSmeltsNothing() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.FIRST, 3);
    golems.golem(GolemBody.IRON, 3.5D, 20D, List.of(new GolemRune(GolemRuneType.MIGHT, 1)), List.of(), null);

    dig();

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isZero();
  }

  private void dig() {
    BlockRef ore = bench.world.set(3, 60, 3, "iron_ore").blockAt(3, 60, 3);
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(bench.world.createItemEntity(ore.center().position(), FakeItem.of("raw_iron")));
    bench.adapt.post(new BlockDropItemEvent(bench.player, ore, FakeBlockState.of("iron_ore"), items));
  }
}
