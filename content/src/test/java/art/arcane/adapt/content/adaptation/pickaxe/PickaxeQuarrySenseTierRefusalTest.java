package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.Clicks;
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

/** Quarry Sense tells a player with too weak a pickaxe what it needs instead of doing nothing. */
class PickaxeQuarrySenseTierRefusalTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Miner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillPickaxes.class));
    profile = adapt.join(player);
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("pickaxe");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof PickaxeQuarrySense) {
        profile.getData().getSkillLine("pickaxe").setAdaptation(adaptation, 1);
      }
    }
    player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aStonePickaxeIsRefusedWithTheTierItNeeds() {
    player.holding(FakeItem.tool("stone_pickaxe", 131));

    PlayerInteractEvent event = sense();

    assertThat(event.useItem()).isNotEqualTo(UseResult.DENY);
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs an iron pickaxe or better"));
  }

  @Test
  void aGoldenPickaxeIsRefusedWithTheTierItNeeds() {
    player.holding(FakeItem.tool("golden_pickaxe", 32));

    sense();

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs an iron pickaxe or better"));
  }

  @Test
  void anIronPickaxeScansWithoutARefusal() {
    player.holding(FakeItem.tool("iron_pickaxe", 250));

    assertThat(sense().useItem()).isEqualTo(UseResult.DENY);
    assertThat(player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Needs an iron pickaxe"));
  }

  @Test
  void anIronPickaxeScansFromAClickPaperPostsOnADeniedBlock() {
    player.holding(FakeItem.tool("iron_pickaxe", 250));

    PlayerInteractEvent event = adapt.post(Clicks.onDeniedBlock(player, Hand.MAIN_HAND, UseResult.DEFAULT));

    assertThat(event.useItem()).isEqualTo(UseResult.DENY);
  }

  @Test
  void aDeniedItemUseOnADeniedBlockDoesNotScan() {
    player.holding(FakeItem.tool("stone_pickaxe", 131));

    adapt.post(Clicks.onDeniedBlock(player, Hand.MAIN_HAND, UseResult.DENY));

    assertThat(player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Needs an iron pickaxe"));
  }

  private PlayerInteractEvent sense() {
    return adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
