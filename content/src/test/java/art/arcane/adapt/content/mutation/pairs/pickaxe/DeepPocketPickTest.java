package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Pickaxes leading Rift, first ability: Deep Pocket Pick sends what does not fit to the ender chest. */
class DeepPocketPickTest {
  private static final Id RAW_IRON = Id.minecraft("raw_iron");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillRift.class));
    bench.kit.mutate("pickaxe", "rift");
    PickaxeKit.pickaxe(bench);
    for (int slot = 1; slot < bench.player.inventory().size(); slot++) {
      bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft("dirt"), 64));
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDropThatDoesNotFitGoesToTheEnderChest() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.FIRST, 1);

    BlockDropItemEvent drops = dig();

    assertThat(bench.player.enderChest().contains(RAW_IRON, 1)).isTrue();
    assertThat(drops.items()).isEmpty();
  }

  @Test
  void theStowTearOpensAtTheHandSideForTheWholeFlight() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.FIRST, 1);
    List<AdaptEffectEvent> stows = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_ENDER_STOW);

    dig();

    Loc tear = DeepPocketPick.tear(bench.player);
    Loc feet = bench.player.location();
    Vec3 hand = FxAnchors.side(bench.player, Hand.MAIN_HAND);
    Vec3 forward = feet.direction().withY(0D).normalize();
    Vec3 offset = tear.position().subtract(feet.position());
    assertThat(offset.y()).isEqualTo(1D);
    assertThat(offset.dot(hand)).isCloseTo(0.45D, within(1.0E-9D));
    assertThat(offset.dot(forward)).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(stows).singleElement().satisfies((AdaptEffectEvent stow) -> {
      assertThat(stow.location().position()).isEqualTo(tear.position());
      assertThat(stow.args().integer("ticks", 0)).isEqualTo(FlyInSpec.SINGLE.travelTicks() + 2);
    });
  }

  @Test
  void withRoomInTheInventoryTheEnderChestStaysEmpty() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.FIRST, 3);
    bench.player.inventory().clear(5);

    dig();

    assertThat(bench.player.enderChest().contains(RAW_IRON, 1)).isFalse();
  }

  @Test
  void theVeinPullLeavesDropsThePlayerMayNotTake() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.FIRST, 3);
    BlockRef ore = bench.world.set(3, 60, 3, "iron_ore").blockAt(3, 60, 3);
    ItemEntityRef owned = bench.world.dropItem(ore.center().position(), FakeItem.of("diamond"));
    owned.setOwner(UUID.randomUUID());
    ItemEntityRef locked = bench.world.dropItem(ore.center().position(), FakeItem.of("emerald"));
    locked.setPickupDelay(Short.MAX_VALUE);
    ItemEntityRef loose = bench.world.dropItem(ore.center().position(), FakeItem.of("raw_iron"));

    PickaxeKit.veinBreak(bench, ore, 0);
    bench.advance(3);

    assertThat(owned.isValid()).isTrue();
    assertThat(locked.isValid()).isTrue();
    assertThat(bench.player.enderChest().contains(Id.minecraft("diamond"), 1)).isFalse();
    assertThat(bench.player.enderChest().contains(Id.minecraft("emerald"), 1)).isFalse();
    assertThat(loose.isValid()).isFalse();
    assertThat(bench.player.enderChest().contains(RAW_IRON, 1)).isTrue();
  }

  private BlockDropItemEvent dig() {
    BlockRef ore = bench.world.set(3, 60, 3, "iron_ore").blockAt(3, 60, 3);
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(bench.world.createItemEntity(ore.center().position(), FakeItem.of("raw_iron")));
    return bench.adapt.post(new BlockDropItemEvent(bench.player, ore, FakeBlockState.of("iron_ore"), items));
  }
}
