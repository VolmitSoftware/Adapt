package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.CueClients;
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

/** A masterworked Cartographer Pulse pays its full hunger and searches farther instead. */
class DiscoveryCartographerPulseMasterworkTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private Skill<?> discovery;
  private DiscoveryCartographerPulse pulse;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Mapper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
    player.holding(FakeItem.of("compass"));
    player.setSneaking(true);
    player.setFoodLevel(20);
    discovery = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("discovery");
    for (Adaptation<?> adaptation : discovery.getAdaptations()) {
      if (adaptation instanceof DiscoveryCartographerPulse found) {
        pulse = found;
        profile.getData().getSkillLine("discovery").setAdaptation(adaptation, 1);
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedPulsePaysTheConfiguredHunger() {
    masterwork();
    platform.world().nearestStructure(DiscoveryStructures.JIGSAW, new Loc(platform.world(), 200D, 64D, 200D));

    pulse();

    assertThat(player.compassTarget()).isNotNull();
    assertThat(player.foodLevel()).isEqualTo(20 - pulse.getConfig().hungerCost);
  }

  @Test
  void aMasterworkedPulseSearchesHalfAgainAsFar() {
    masterwork();

    pulse();

    long range = Math.round(pulse.getSearchRange(pulse.getActiveLevel(player)) * pulse.getConfig().masterworkSearchRangeMultiplier);
    assertThat(pulse.getConfig().masterworkSearchRangeMultiplier).isEqualTo(1.5D);
    assertThat(String.join("\n", player.messages()) + String.join("\n", player.actionBars())).contains(Format.f(range));
  }

  @Test
  void aStructurePastTheRangeIsNotFoundWithoutTheMasterwork() {
    platform.world().nearestStructure(DiscoveryStructures.JIGSAW, beyondPlainRange());

    pulse();

    assertThat(player.compassTarget()).isNull();
  }

  @Test
  void aMasterworkedPulseFindsAStructurePastThePlainRange() {
    masterwork();
    platform.world().nearestStructure(DiscoveryStructures.JIGSAW, beyondPlainRange());

    pulse();

    assertThat(player.compassTarget()).isNotNull();
  }

  @Test
  void aClientWithTheModSeesTheCompassRoseUnderTheWaypoint() {
    platform.world().nearestStructure(DiscoveryStructures.JIGSAW, new Loc(platform.world(), 200D, 64D, 200D));
    CueClients clients = CueClients.install(adapt, player);

    pulse();

    assertThat(clients.cues(player)).containsOnlyOnce(DiscoveryDeclarations.CUE_WAYPOINT, TradeLooks.ROSE);
  }

  /** A spot a quarter past the plain range of the player's pulse level, still inside the masterworked range. */
  private Loc beyondPlainRange() {
    double far = pulse.getSearchRange(pulse.getActiveLevel(player)) * 1.25D;
    return new Loc(platform.world(), 0.5D + far, 64D, 0.5D);
  }

  private void pulse() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("discovery");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), discovery)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
