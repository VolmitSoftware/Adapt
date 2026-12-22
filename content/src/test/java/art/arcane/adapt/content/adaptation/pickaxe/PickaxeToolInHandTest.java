package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pickaxe abilities wear the held pickaxe where it sits. The inventory stores a copy on every slot write, as Bukkit and
 * vanilla do, so a rewritten hand shows up as a new stack: the client would take it as a new item and replay the equip
 * animation.
 */
class PickaxeToolInHandTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private ItemRef held;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Miner", 0.5D, 61D, 0.5D);
    player.setInventory(new FakeInventory().copyingWrites());
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    held = player.inventory().mainHand();
    adapt = TestAdapt.start(platform, List.of(SkillPickaxes.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("pickaxe");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("pickaxe").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  @Test
  void tunnelBoreWearsTheHeldPickaxeWithoutReplacingIt() {
    learn(PickaxeTunnelBore.class, 1);
    player.setSneaking(true);
    world.set(0, 60, 1, "stone").set(0, 61, 1, "stone");
    BlockRef origin = world.blockAt(0, 60, 1);

    adapt.post(new BlockBreakEvent(player, origin, true, 0));
    origin.setType(Id.minecraft("air"), false);
    platform.scheduler().advance(1);

    assertThat(world.blockAt(0, 61, 1).isAir()).isTrue();
    assertThat(player.inventory().mainHand()).isSameAs(held);
    assertThat(held.damage()).isEqualTo(1);
  }

  @Test
  void quarrySenseChargesTheHeldPickaxeWithoutReplacingIt() {
    learn(PickaxeQuarrySense.class, 1);
    player.setSneaking(true);
    world.set(3, 60, 0, "diamond_ore");

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    adapt.awaitTicks(() -> player.inventory().mainHand().damage() > 0, 5_000L);

    assertThat(player.inventory().mainHand()).isSameAs(held);
    assertThat(held.damage()).isPositive();
  }
}
