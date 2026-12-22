package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Rift, second ability: Spare Pick Pull trades the worn pick for the best spare. */
class SparePickPullTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillRift.class));
    bench.kit.mutate("pickaxe", "rift");
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.player.enderChest().setItem(0, FakeItem.tool("stone_pickaxe", 131));
    bench.player.enderChest().setItem(1, FakeItem.tool("netherite_pickaxe", 2031));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void changingTheSelectedHotbarSlotAbortsThePendingExchange() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.SECOND, 1);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.inventory().setItem(1, FakeItem.tool("golden_pickaxe", 32));
    bench.player.inventory().setHeldSlot(1);
    bench.advance(2);
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("golden_pickaxe"));
    assertThat(bench.player.inventory().item(0).type()).isEqualTo(Id.minecraft("iron_pickaxe"));
    assertThat(bench.player.enderChest().item(1).type()).isEqualTo(Id.minecraft("netherite_pickaxe"));
  }

  @Test
  void aChangedChestSlotAbortsThePendingExchange() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.SECOND, 1);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.enderChest().setItem(1, FakeItem.tool("golden_pickaxe", 32));
    bench.advance(2);
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_pickaxe"));
    assertThat(bench.player.enderChest().item(1).type()).isEqualTo(Id.minecraft("golden_pickaxe"));
  }

  @Test
  void aManualSwapDoesNotNeedToWearThePickDown() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.SECOND, 1);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.advance(2);
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("netherite_pickaxe"));
    assertThat(bench.player.enderChest().item(1).type()).isEqualTo(Id.minecraft("iron_pickaxe"));
  }

  @Test
  void theBestSpareComesToHandAndTheWornPickGoesIn() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.SECOND, 1);

    PickaxeKit.pactCatch(bench);
    bench.advance(2);

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("netherite_pickaxe"));
    assertThat(bench.player.enderChest().item(1).type()).isEqualTo(Id.minecraft("iron_pickaxe"));
  }

  @Test
  void theTearFollowsThePlayerAndNamesTheWornPick() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.SECOND, 1);
    List<AdaptEffectEvent> swaps = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_TEAR_SWAP);

    PickaxeKit.pactCatch(bench);

    assertThat(swaps).singleElement().satisfies((AdaptEffectEvent swap) -> {
      assertThat(swap.entity()).isSameAs(bench.player);
      assertThat(swap.args().id("worn", null)).isEqualTo(Id.minecraft("iron_pickaxe"));
    });
  }

  @Test
  void withoutTheAbilityTheWornPickStays() {

    PickaxeKit.pactCatch(bench);
    bench.advance(2);

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_pickaxe"));
  }
}
