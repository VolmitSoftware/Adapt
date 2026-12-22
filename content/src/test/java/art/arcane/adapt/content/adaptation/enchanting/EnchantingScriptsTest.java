package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeInventory;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EnchantingScriptsTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id SMITE = Id.minecraft("smite");
  private static final Id SOURCE = EnchantingArcaneSiphon.ID;
  private static final Id OTHER = Id.adapt("test/other_script");
  private static final int SLOT = 3;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Scribe", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    EnchantingScripts.unhook();
    adapt.close();
  }

  @Test
  void anEntryWakesOnlyWhileTheCarrierHoldsTheSourceAtTheNeededLevel() {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 3);
    assertThat(EnchantingScripts.add(sword, SHARPNESS, 1, SOURCE, 2, null, 0L)).isTrue();
    assertThat(EnchantingScripts.scripted(sword)).containsExactly(SHARPNESS);
    assertThat(sword.enchantmentLevel(SHARPNESS)).isEqualTo(3);
    player.inventory().setItem(SLOT, sword);

    learn(1);
    EnchantingScripts.settle(player);
    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(3);

    learn(2);
    EnchantingScripts.settle(player);
    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(4);

    learn(0);
    EnchantingScripts.settle(player);
    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(3);
  }

  @Test
  void scriptsStopTwoLevelsPastVanillaAcrossSources() {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5);
    assertThat(EnchantingScripts.add(sword, SHARPNESS, 3, SOURCE, 1, null, 0L)).isTrue();
    assertThat(EnchantingScripts.add(sword, SHARPNESS, 1, OTHER, 1, null, 0L)).isFalse();
    player.inventory().setItem(SLOT, sword);
    learn(1);

    EnchantingScripts.settle(player);

    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(5 + EnchantingScripts.MAX_OVER_VANILLA);
  }

  @Test
  void addRefusesAMissingOrAscendedEnchantment() {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5);
    assertThat(EnchantingScripts.add(sword, SMITE, 1, SOURCE, 1, null, 0L)).isFalse();

    EnchantingAscension.ascend(sword, SHARPNESS);

    assertThat(EnchantingScripts.add(sword, SHARPNESS, 1, SOURCE, 1, null, 0L)).isFalse();
    assertThat(EnchantingScripts.scripted(sword)).isEmpty();
  }

  @Test
  void anotherOwnerNeverWakesItAndAnExpiredEntryIsDropped() {
    learn(1);
    ItemRef owned = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 2);
    EnchantingScripts.add(owned, SHARPNESS, 1, SOURCE, 1, UUID.randomUUID(), 0L);
    ItemRef expired = FakeItem.tool("iron_sword", 250).enchant("sharpness", 2);
    EnchantingScripts.add(expired, SHARPNESS, 1, SOURCE, 1, player.uuid(), System.currentTimeMillis() - 1L);
    player.inventory().setItem(SLOT, owned);
    player.inventory().setItem(SLOT + 1, expired);

    EnchantingScripts.settle(player);

    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(2);
    assertThat(player.inventory().item(SLOT + 1).enchantmentLevel(SHARPNESS)).isEqualTo(2);
    assertThat(EnchantingScripts.scripted(player.inventory().item(SLOT + 1))).isEmpty();
  }

  @Test
  void sleepLowersTheLevelAndStripClearsTheRecord() {
    learn(1);
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 3);
    EnchantingScripts.add(sword, SHARPNESS, 2, SOURCE, 1, null, 0L);
    player.inventory().setItem(SLOT, sword);
    EnchantingScripts.settle(player);
    ItemRef awake = held().copy();
    assertThat(awake.enchantmentLevel(SHARPNESS)).isEqualTo(5);

    assertThat(EnchantingScripts.sleep(awake)).isTrue();
    assertThat(awake.enchantmentLevel(SHARPNESS)).isEqualTo(3);
    assertThat(EnchantingScripts.scripted(awake)).containsExactly(SHARPNESS);

    FakeInventory chest = new FakeInventory();
    chest.setItem(0, held().copy());
    EnchantingScripts.sleep(chest);
    assertThat(chest.item(0).enchantmentLevel(SHARPNESS)).isEqualTo(3);

    ItemRef ground = held().copy();
    assertThat(EnchantingScripts.strip(ground)).isTrue();
    assertThat(ground.enchantmentLevel(SHARPNESS)).isEqualTo(3);
    assertThat(EnchantingScripts.scripted(ground)).isEmpty();
    assertThat(EnchantingScripts.strip(ground)).isFalse();
  }

  @Test
  void aStackReEnchantedSomeOtherWayDropsItsEntry() {
    learn(1);
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 2);
    EnchantingScripts.add(sword, SHARPNESS, 1, SOURCE, 1, null, 0L);
    sword.setEnchantment(SHARPNESS, 5);
    player.inventory().setItem(SLOT, sword);

    EnchantingScripts.settle(player);

    assertThat(held().enchantmentLevel(SHARPNESS)).isEqualTo(5);
    assertThat(EnchantingScripts.scripted(held())).isEmpty();
  }

  @Test
  void theLevelHookAddsOnlyAwakeBonusOnTheBaseLevel() {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 3);
    EnchantingScripts.add(sword, SHARPNESS, 1, SOURCE, 1, null, 0L);
    assertThat(EnchantingScripts.hookedLevel(sword, SHARPNESS, 3)).isEqualTo(3);

    learn(1);
    player.inventory().setItem(SLOT, sword);
    EnchantingScripts.settle(player);
    ItemRef awake = held();
    int base = 3;

    assertThat(EnchantingScripts.hookedLevel(awake, SHARPNESS, base)).isEqualTo(4);
    assertThat(EnchantingScripts.hookedLevel(awake, SMITE, 1)).isEqualTo(1);
  }

  private ItemRef held() {
    return player.inventory().item(SLOT);
  }

  private void learn(int level) {
    Adaptation<?> siphon = AdaptCore.get().getAdaptServer().getSkillRegistry().getAdaptation(SOURCE);
    profile.getData().getSkillLine("enchanting").setAdaptation(siphon, level);
  }
}
