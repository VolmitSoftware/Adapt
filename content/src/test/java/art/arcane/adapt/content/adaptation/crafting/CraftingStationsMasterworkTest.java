package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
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

/** A masterworked portable station costs the same hunger as an unmasterworked one; only its reuse wait is shorter. */
class CraftingStationsMasterworkTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> crafting;
  private CraftingStations stations;
  private ItemRef table;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    adapt.awaitTicks(registry::isRecipeRegistrationReady, 10_000L);
    crafting = registry.getSkill("crafting");
    stations = (CraftingStations) crafting.getAdaptations().stream().filter(CraftingStations.class::isInstance)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("crafting").setAdaptation(stations, 1);
    table = FakeItem.of("crafting_table");
    player.holding(table);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedOpenCostsTheConfiguredHunger() {
    masterwork();
    player.setFoodLevel(20);

    open();

    assertThat(player.foodLevel()).isEqualTo(20 - stations.getConfig().hungerCost);
  }

  @Test
  void aMasterworkedOpenIsRefusedWhenTooHungry() {
    masterwork();
    player.setFoodLevel(stations.getConfig().hungerCost - 1);

    open();

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Too hungry"));
    assertThat(player.hasCooldown(table.type())).isFalse();
  }

  @Test
  void aMasterworkedOpenKeepsTheShorterReuseWait() {
    masterwork();
    player.setFoodLevel(20);

    open();

    assertThat(player.cooldownTicks(table.type())).isEqualTo(stations.getConfig().masterworkCooldown);
  }

  private void open() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, table, null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("crafting");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), crafting)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
