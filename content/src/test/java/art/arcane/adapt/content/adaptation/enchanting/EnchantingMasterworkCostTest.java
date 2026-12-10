package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerRespawnEvent;
import art.arcane.adapt.platform.event.player.UseResult;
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

/** A masterworked Enchanting still pays the XP levels its rerolls and soul saves cost. */
class EnchantingMasterworkCostTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Enchanter", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class));
    profile = adapt.join(player);
    profile.getData().addMasterwork(SkillEnchanting.ID);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedRerollStillCostsItsXpLevel() {
    learn(EnchantingOfferReroll.class, 1);
    platform.world().set(3, 61, 3, "enchanting_table");
    player.setLevel(30);
    player.setSneaking(true);
    player.inventory().setItem(9, new FakeItem(Id.minecraft("lapis_lazuli"), 64));

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, FakeItem.empty(),
        platform.world().blockAt(3, 61, 3), null, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(player.level()).isEqualTo(29);
  }

  @Test
  void aMasterworkedRerollReachesATableBeyondArmsLength() {
    learn(EnchantingOfferReroll.class, 1);
    platform.world().set(0, 62, 10, "enchanting_table");
    player.setLevel(30);
    player.setSneaking(true);
    player.inventory().setItem(9, new FakeItem(Id.minecraft("lapis_lazuli"), 64));

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.empty(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(profile.getData().getStat("enchanting.offer-reroll.rerolls")).isEqualTo(1D);
  }

  @Test
  void aMasterworkedSoulSaveStillCostsItsLevels() {
    learn(EnchantingSoulLink.class, 5);
    player.setLevel(30);
    PlayerDeathEvent death = die();

    assertThat(death.droppedExp()).isLessThan(100);
  }

  @Test
  void aMasterworkedSoulSaveReturnsTheItemToAnEmptyHand() {
    learn(EnchantingSoulLink.class, 5);
    player.setLevel(30);
    player.inventory().setHeldSlot(4);
    die();

    adapt.post(new PlayerRespawnEvent(player, player.location(), false, false));
    platform.scheduler().advance(3);

    assertThat(player.inventory().mainHand().type()).isEqualTo(Id.minecraft("diamond_sword"));
  }

  private PlayerDeathEvent die() {
    FakeItem marked = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5);
    EnchantingSoulVault.link(marked, "token-1");
    adaptation(EnchantingSoulLink.class).setStorage(player, "soul-link-token", "token-1");
    List<ItemRef> drops = new ArrayList<>(List.of(marked, FakeItem.of("dirt")));
    return adapt.post(new PlayerDeathEvent(player, null, null, null, DamageCause.VOID, drops, 100, false, false, 0, 0,
        0));
  }

  private Adaptation<?> adaptation(Class<? extends Adaptation<?>> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("enchanting");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return adaptation;
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private void learn(Class<? extends Adaptation<?>> type, int level) {
    profile.getData().getSkillLine("enchanting").setAdaptation(adaptation(type), level);
  }
}
