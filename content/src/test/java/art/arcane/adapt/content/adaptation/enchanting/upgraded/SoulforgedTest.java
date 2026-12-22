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
import art.arcane.adapt.content.adaptation.enchanting.EnchantingArcaneSiphon;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingAscension;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingScripts;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SoulforgedTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id SMITE = Id.minecraft("smite");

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
    EnchantingScripts.unhook();
    EnchantingAscension.unhook();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void chargeGrowsLinkedGearAsCollectedExperienceDoes() {
    mutate();
    Soulforged soulforged = learn(Soulforged.class, 1);
    player.setSneaking(true);
    player.inventory().setMainHand(FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 1));
    platform.world().set(3, 61, 3, "anvil");
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, player.inventory().mainHand(),
        platform.world().blockAt(3, 61, 3), null, null, UseResult.DEFAULT, UseResult.DEFAULT));

    soulforged.charge(player, 0);
    assertThat(player.inventory().mainHand().enchantmentLevel(SHARPNESS)).isEqualTo(1);

    soulforged.charge(player, (int) Math.ceil(120D / soulforged.getChargeRate(1)));

    assertThat(player.inventory().mainHand().enchantmentLevel(SHARPNESS)).isEqualTo(2);
  }

  @Test
  void ascendCappedRaisesOneMaximumUnderTheCap() {
    mutate();
    Soulforged soulforged = learn(Soulforged.class, 1);
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5).enchant("smite", 5);

    assertThat(soulforged.ascendCapped(player, sword, SHARPNESS)).isTrue();
    assertThat(sword.enchantmentLevel(SHARPNESS)).isEqualTo(6);
    assertThat(soulforged.ascendCapped(player, sword, SMITE)).isFalse();
    assertThat(sword.enchantmentLevel(SMITE)).isEqualTo(5);
  }

  @Test
  void ascendCappedRefusesBelowMaximumUnlistedScriptedOrWithoutTheUpgrade() {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5);
    mutate();
    Soulforged soulforged = learn(Soulforged.class, 0);
    assertThat(soulforged.ascendCapped(player, sword, SHARPNESS)).isFalse();

    learn(Soulforged.class, 3);
    assertThat(soulforged.ascendCapped(player, FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 4), SHARPNESS)).isFalse();
    assertThat(soulforged.ascendCapped(player, FakeItem.tool("diamond_sword", 1561).enchant("knockback", 5),
        Id.minecraft("knockback"))).isFalse();
    EnchantingScripts.add(sword, SHARPNESS, 1, EnchantingArcaneSiphon.ID, 1, null, 0L);
    assertThat(soulforged.ascendCapped(player, sword, SHARPNESS)).isFalse();
    assertThat(sword.enchantmentLevel(SHARPNESS)).isEqualTo(5);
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
