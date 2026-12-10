package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.AnvilLimitPort;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EnchantingSteadyAnvilTest {
  @TempDir
  Path data;

  private final List<AnvilLimitPort.LiftHook> hooks = new ArrayList<>();
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillEnchanting enchanting;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    AdaptPorts.install(AnvilLimitPort.class, new AnvilLimitPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Subscription onLift(LiftHook hook) {
        hooks.add(hook);
        return () -> hooks.remove(hook);
      }
    });
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class));
    profile = adapt.join(player);
    enchanting = (SkillEnchanting) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("enchanting");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedAnvilJobPastTheLimitCostsTheCap() {
    masterwork();

    assertThat(prepare(sword(0), book(0), 52).repairCost()).isEqualTo(30);
  }

  @Test
  void priorWorkOnBothInputsAddsNothing() {
    masterwork();

    assertThat(prepare(sword(7), book(3), 18).repairCost()).isEqualTo(8);
  }

  @Test
  void withoutMasterworkTheCostStays() {
    assertThat(prepare(sword(7), book(3), 52).repairCost()).isEqualTo(52);
  }

  @Test
  void aStackedLeftInputKeepsItsRefusal() {
    masterwork();
    FakeItem stack = new FakeItem(Id.minecraft("arrow"), 2);

    assertThat(prepare(stack, book(0), 40).repairCost()).isEqualTo(40);
  }

  @Test
  void theLiftHookLiftsOnlyMasterworkedPlayers() {
    assertThat(hooks).hasSize(1);
    assertThat(hooks.get(0).lifts(player)).isFalse();

    masterwork();

    assertThat(hooks.get(0).lifts(player)).isTrue();
  }

  @Test
  void anUnmasterworkedPlayerIsNoLongerLiftedOrSteadied() {
    masterwork();

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), Id.adapt("enchanting"))).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(hooks.get(0).lifts(player)).isFalse();
    assertThat(prepare(sword(0), book(0), 52).repairCost()).isEqualTo(52);
  }

  @Test
  void theCostStopsAtTheConfiguredCap() {
    masterwork();
    enchanting.getConfig().masterworkAnvilCostCap = 40;

    assertThat(prepare(sword(0), book(0), 52).repairCost()).isEqualTo(40);
    assertThat(prepare(sword(0), book(0), 25).repairCost()).isEqualTo(25);
  }

  @Test
  void closingTheSkillCancelsItsLiftHook() {
    enchanting.unregister();

    assertThat(hooks).isEmpty();
  }

  @Test
  void theSteadiedCostNeverRises() {
    assertThat(SkillEnchanting.steadyCost(3, 0, 30)).isEqualTo(3);
    assertThat(SkillEnchanting.steadyCost(5, 7, 30)).isEqualTo(1);
    assertThat(SkillEnchanting.steadyCost(45, 3, 30)).isEqualTo(30);
  }

  private static FakeItem sword(int priorWork) {
    return FakeItem.tool("diamond_sword", 1561).withPriorWork(priorWork);
  }

  private static FakeItem book(int priorWork) {
    return new FakeItem(Id.minecraft("enchanted_book"), 1).withPriorWork(priorWork);
  }

  private PrepareAnvilEvent prepare(ItemRef left, ItemRef right, int cost) {
    return adapt.post(new PrepareAnvilEvent(player, InventoryKind.ANVIL, List.of(left, right), left.copy(), "", cost));
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("enchanting");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), enchanting)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
