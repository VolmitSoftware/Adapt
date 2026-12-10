package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A masterworked Discovery still pays for better prices and never mends worn armor. */
class DiscoveryMasterworkCostTest {
  private static final Id MENDING = Id.minecraft("mending");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Explorer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
    profile.getData().addMasterwork(SkillDiscovery.ID);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void masterworkedBetterPricesStillCostLevels() {
    DiscoveryVillagerAtt attraction = learn(DiscoveryVillagerAtt.class, 2);
    attraction.getConfig().effectivenessBase = 1D;
    player.setLevel(50);
    FakeLiving villager = villager();

    adapt.post(new PlayerInteractEntityEvent(player, villager, Hand.MAIN_HAND, null));
    adapt.post(new InventoryOpenEvent(player, InventoryKind.MERCHANT, new FakeInventory(9), null, villager));

    assertThat(player.level()).isLessThan(50);
  }

  @Test
  void aMasterworkedFailedRollSaysSo() {
    DiscoveryVillagerAtt attraction = learn(DiscoveryVillagerAtt.class, 2);
    attraction.getConfig().effectivenessBase = 0D;
    attraction.getConfig().maxEffectiveness = 0D;
    player.setLevel(50);

    adapt.post(new PlayerInteractEntityEvent(player, villager(), Hand.MAIN_HAND, null));

    String noDeal = Text.key("adapt.discovery.villager.no_deal").resolve();
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains(noDeal));
  }

  @Test
  void aMasterworkedPressLeavesWornArmorAlone() {
    learn(DiscoveryBetterMending.class, 6);
    platform.items().durability("diamond_sword", 1561);
    platform.items().durability("diamond_chestplate", 528);
    FakeItem sword = FakeItem.tool("diamond_sword", 1561);
    sword.setDamage(2);
    sword.setEnchantment(MENDING, 1);
    FakeItem chestplate = FakeItem.tool("diamond_chestplate", 528);
    chestplate.setDamage(200);
    chestplate.setEnchantment(MENDING, 1);
    player.holding(sword);
    player.setEquipment(EquipmentSlot.CHEST, chestplate);
    player.setLevel(30);

    press();

    assertThat(player.inventory().armor(EquipmentSlot.CHEST).damage()).isEqualTo(200);
  }

  @Test
  void aMasterworkedPressShowsTheXpStillNeeded() {
    DiscoveryBetterMending mending = learn(DiscoveryBetterMending.class, 1);
    FakeItem pick = FakeItem.tool("iron_pickaxe", 2000);
    pick.setDamage(1900);
    pick.setEnchantment(MENDING, 1);
    player.holding(pick);
    player.setLevel(30);

    press();

    int left = player.inventory().mainHand().damage();
    assertThat(left).isPositive();
    // A masterwork lifts the active level above the learned 1; the press repairs at the active level's rate.
    int activeLevel = mending.getActiveLevel(player);
    assertThat(activeLevel).isGreaterThan(1);
    String remaining = Text.key("adapt.discovery.better_mending.remaining")
        .withMarkup("xp", String.valueOf((int) Math.ceil(left / mending.rates(activeLevel).repairPerXp()))).resolve();
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains(remaining));
  }

  private void press() {
    player.setSneaking(true);
    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private FakeLiving villager() {
    return platform.world().add(new FakeLiving(Id.minecraft("villager"), new Loc(platform.world(), 2D, 61D, 0.5D)));
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("discovery");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("discovery").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
