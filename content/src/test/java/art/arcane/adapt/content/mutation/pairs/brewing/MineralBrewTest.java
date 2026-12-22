package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Pickaxe, third ability: Mineral Brew stretches the length your own mined redstone adds. */
class MineralBrewTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillPickaxes.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }
  @Test
  void yourMinedRedstoneAddsMoreLength() {
    bench.ability("brewing", "pickaxe", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "pickaxe", AbilitySlot.THIRD, MineralBrew.class);

    BrewEvent brew = brew(mined());

    assertThat(Brews.effects(brew.results().get(0))).contains(EffectInstance.of(BrewTestKit.SPEED, 11100, 0));
  }

  @Test
  void redstoneIsMarkedBeforeAMonitorCatcherTakesIt() {
    List<String> caught = new ArrayList<>();
    bench.adapt.bus().register(this, BlockDropItemEvent.class, EventPriority.MONITOR, false, (BlockDropItemEvent e) -> {
      for (ItemEntityRef drop : e.items()) {
        caught.add(drop.item().data().get(MineralBrew.MINER));
      }
      e.items().clear();
    });
    bench.ability("brewing", "pickaxe", AbilitySlot.THIRD, 3);

    mined();

    assertThat(caught).containsExactly(bench.player.uuid().toString());
  }

  @Test
  void theTopLevelDoublesTheExtraTime() {
    bench.ability("brewing", "pickaxe", AbilitySlot.THIRD, 3);

    BrewEvent brew = brew(mined());

    assertThat(Brews.effects(brew.results().get(0))).contains(EffectInstance.of(BrewTestKit.SPEED, 15600, 0));
  }

  @Test
  void boughtRedstoneBrewsAsUsual() {
    bench.ability("brewing", "pickaxe", AbilitySlot.THIRD, 3);

    BrewEvent brew = brew(FakeItem.of("redstone"));

    assertThat(brew.results().get(0).potionContents().orElseThrow().customEffects()).isEmpty();
  }

  private ItemRef mined() {
    BlockRef ore = bench.world.set(5, 60, 5, "redstone_ore").blockAt(5, 60, 5);
    FakeItemEntity dust = new FakeItemEntity(ore.center(), FakeItem.of("redstone"));
    bench.adapt.post(new BlockDropItemEvent(bench.player, ore, FakeBlockState.of("redstone_ore"),
        List.<ItemEntityRef>of(dust)));
    return dust.item();
  }

  private BrewEvent brew(ItemRef redstone) {
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);
    BlockOwners.setOwner(stand, bench.player.uuid());
    bench.platform.host().potion(Id.minecraft("long_swiftness"), EffectInstance.of(BrewTestKit.SPEED, 9600, 0));
    ItemRef before = Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness"));
    List<ItemRef> results = new ArrayList<>(List.of(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("long_swiftness"))));
    return bench.adapt.post(new BrewEvent(stand, redstone, List.of(before), results, 10, 0));
  }
}
