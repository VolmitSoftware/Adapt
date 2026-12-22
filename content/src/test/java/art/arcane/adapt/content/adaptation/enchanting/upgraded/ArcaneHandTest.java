package art.arcane.adapt.content.adaptation.enchanting.upgraded;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ArcaneHandTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final DataKey<String> MARK = DataKey.adapt("arcane-hand-test", DataCodecs.STRING);

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Runesmith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void thePowerLimitIsZeroWithoutTheUpgradeAndTheLevelLimitWithIt() {
    mutate();
    ArcaneHand hand = learn(ArcaneHand.class, 1);
    profile.getData().getSkillLine("enchanting").setAdaptation(hand, 0);
    assertThat(hand.powerLimit(player)).isZero();

    learn(ArcaneHand.class, 2);

    assertThat(hand.powerLimit(player)).isEqualTo(hand.getPowerLimit(2)).isGreaterThan(hand.getPowerLimit(1));
  }

  @Test
  void applyListenersHearTheAddedEnchantmentsAndCanMarkTheItem() {
    mutate();
    learn(ArcaneHand.class, 1);
    List<Map<Id, Integer>> heard = new ArrayList<>();
    Subscription listening = ArcaneHand.onApply((PlayerRef who, ItemRef item, Map<Id, Integer> added) -> {
      heard.add(added);
      item.data().set(MARK, who.name());
    });
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(SHARPNESS, 3);

    InventoryClickEvent click = adapt.post(new InventoryClickEvent(player, InventoryKind.CRAFTING, InventoryKind.PLAYER, 0, 36,
        SlotKind.QUICKBAR, ClickKind.LEFT, InventoryAction.SWAP_WITH_CURSOR, -1, FakeItem.of("diamond_sword"), book));
    listening.cancel();

    assertThat(heard).containsExactly(Map.of(SHARPNESS, 3));
    assertThat(click.currentItem().data().get(MARK)).isEqualTo("Runesmith");
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("enchanting", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("enchanting"), registry.getSkill("stealth"), "Runesmith"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = SkillHost.of(registry.getSkill("enchanting")).getUpgrades().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("enchanting").setAdaptation(upgrade, level);
    return upgrade;
  }
}
