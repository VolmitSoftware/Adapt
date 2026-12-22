package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** Pickaxes leading Golemancy, first ability: Ember Smelter has your nearby golem smelt your ore. */
class EmberSmelterTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeGolems golems;

  private final List<Loc> flights = new ArrayList<>();

  @BeforeEach
  void start() {
    AdaptPorts.install(FlyInPort.class, new FlyInPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public boolean fly(ItemRef item, Loc from, EntityRef to, FlyInSpec spec) {
        flights.add(from);
        return true;
      }
    });
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillGolemancy.class));
    bench.kit.mutate("pickaxe", "golemancy");
    PickaxeKit.pickaxe(bench);
    golems = new PickaxeGolems(bench.world, bench.player);
  }

  @AfterEach
  void stop() {
    golems.close();
    AdaptPorts.uninstall(FlyInPort.class);
    bench.close();
  }

  @Test
  void anEmberGolemNearbySmeltsTheOreIntoYourInventory() {
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.FIRST, 1);
    golems.golem(GolemBody.IRON, 3.5D, 20D, List.of(new GolemRune(GolemRuneType.EMBER, 1)), List.of(), null);

    BlockDropItemEvent event = dig();

    assertThat(bench.player.inventory().contains(Id.minecraft("iron_ingot"), 1)).isTrue();
    assertThat(dropsIngot(event)).isFalse();
    assertThat(flights).anyMatch((Loc from) -> from.x() == 3.5D);
  }

  @Test
  void aGolemWithoutAnEmberRuneSmeltsAtTheBaseChance() {
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.FIRST, 3);
    golems.golem(GolemBody.IRON, 3.5D, 20D, List.of(new GolemRune(GolemRuneType.MIGHT, 1)), List.of(), null);

    BlockDropItemEvent event = dig();

    assertThat(bench.player.inventory().contains(Id.minecraft("iron_ingot"), 1)).isTrue();
    assertThat(dropsIngot(event)).isFalse();
    assertThat(flights).anyMatch((Loc from) -> from.x() == 3.5D);
  }

  @Test
  void aGolemOutOfRangeSmeltsNothing() {
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.FIRST, 3);
    golems.golem(GolemBody.IRON, 13.5D, 20D, List.of(new GolemRune(GolemRuneType.EMBER, 1)), List.of(), null);

    dig();

    assertThat(flights).noneMatch((Loc from) -> from.x() == 13.5D);
  }

  @Test
  void withoutMotherlodeTheGolemSmeltsNothing() {
    bench.kit.learn("pickaxe", "golemancy", AbilitySlot.FIRST, 3);
    golems.golem(GolemBody.IRON, 3.5D, 20D, List.of(new GolemRune(GolemRuneType.EMBER, 1)), List.of(), null);

    dig();

    assertThat(bench.count(Id.minecraft("iron_ingot"))).isZero();
  }

  private BlockDropItemEvent dig() {
    BlockRef ore = bench.world.set(0, 60, 1, "iron_ore").blockAt(0, 60, 1);
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(bench.world.createItemEntity(ore.center().position(), FakeItem.of("raw_iron")));
    BlockDropItemEvent event = new BlockDropItemEvent(bench.player, ore, FakeBlockState.of("iron_ore"), items);
    bench.adapt.post(event);
    return event;
  }

  private static boolean dropsIngot(BlockDropItemEvent event) {
    return event.items().stream().anyMatch((ItemEntityRef item) -> item.item().type().equals(Id.minecraft("iron_ingot")));
  }
}
