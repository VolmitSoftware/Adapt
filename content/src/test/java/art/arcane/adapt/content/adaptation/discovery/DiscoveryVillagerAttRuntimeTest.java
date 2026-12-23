package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeLiving;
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

class DiscoveryVillagerAttRuntimeTest {
  private static final Id HERO = Id.minecraft("hero_of_the_village");

  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Trader", 0.5D, 61D, 0.5D);
    player.setLevel(50);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aFailedRollOnAnotherVillagerDropsTheEffectFromThePreviousClick() {
    DiscoveryVillagerAtt attraction = learn();
    FakeLiving first = villager(2D);
    FakeLiving second = villager(-2D);

    attraction.getConfig().effectivenessBase = 1D;
    adapt.post(new PlayerInteractEntityEvent(player, first, Hand.MAIN_HAND, null));
    assertThat(player.effect(HERO)).isNotNull();

    attraction.getConfig().effectivenessBase = 0D;
    attraction.getConfig().maxEffectiveness = 0D;
    adapt.post(new PlayerInteractEntityEvent(player, second, Hand.MAIN_HAND, null));

    assertThat(player.effect(HERO)).isNull();
  }

  @Test
  void aBabyVillagerNeverGetsTheEffect() {
    DiscoveryVillagerAtt attraction = learn();
    FakeLiving baby = villager(2D);
    adapt.platform().host().animals().setAge(baby, -24_000);

    attraction.getConfig().effectivenessBase = 1D;
    adapt.post(new PlayerInteractEntityEvent(player, baby, Hand.MAIN_HAND, null));

    assertThat(player.effect(HERO)).isNull();
  }

  @Test
  void aPlayerShortOfLevelsIsToldHowManyTheBetterPricesNeed() {
    DiscoveryVillagerAtt attraction = learn();
    DiscoveryVillagerAtt.Config config = attraction.getConfig();
    config.effectivenessBase = 1D;
    int cost = DiscoveryVillagerAtt.xpCost(config.levelCostAdd, config.amplifier, config.levelDrain, 2);
    player.setLevel(cost - 1);

    adapt.post(new PlayerInteractEntityEvent(player, villager(2D), Hand.MAIN_HAND, null));

    assertThat(player.effect(HERO)).isNull();
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar)
        .contains(Text.key("adapt.discovery.villager.needs").withMarkup("levels", String.valueOf(cost)).resolve()));
  }

  @Test
  void aClientWithTheModSeesTheLightGatherAndTheShellOfABetterTrade() {
    DiscoveryVillagerAtt attraction = learn();
    attraction.getConfig().effectivenessBase = 1D;
    FakeLiving villager = villager(2D);
    CueClients clients = CueClients.install(adapt, player);

    adapt.post(new PlayerInteractEntityEvent(player, villager, Hand.MAIN_HAND, null));
    adapt.post(new InventoryOpenEvent(player, InventoryKind.MERCHANT, new FakeContainer(3), null, villager));
    for (int tick = 0; tick <= 10; tick++) {
      adapt.core().getFxDirector().onTick();
    }
    adapt.platform().scheduler().advance(1);

    assertThat(clients.cues(player)).containsOnlyOnce(Looks.GATHER, Looks.SHELL);
    assertThat(clients.shown(player)).isEmpty();
  }

  private FakeLiving villager(double x) {
    return world.add(new FakeLiving(Id.minecraft("villager"), new Loc(world, x, 61D, 0.5D)));
  }

  private DiscoveryVillagerAtt learn() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("discovery");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof DiscoveryVillagerAtt attraction) {
        profile.getData().getSkillLine("discovery").setAdaptation(adaptation, 2);
        return attraction;
      }
    }
    throw new AssertionError("No villager attraction");
  }
}
