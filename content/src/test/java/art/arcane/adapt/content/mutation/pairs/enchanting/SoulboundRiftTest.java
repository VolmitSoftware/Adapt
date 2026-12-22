package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Rift, second ability: Soulbound Rift sends the best enchanted items to the ender chest on death. */
class SoulboundRiftTest {
  private static final int LEVELS = 20;
  private static final int DROPPED = 100;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillRift.class));
    bench.player.setLevel(LEVELS);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private SoulboundRift learn(int level) {
    bench.ability("enchanting", "rift", AbilitySlot.SECOND, level);
    return bench.handler("enchanting", "rift", AbilitySlot.SECOND, SoulboundRift.class);
  }

  /** An item whose enchantment levels add up to {@code power}. */
  private static ItemRef gear(String type, int power) {
    return FakeItem.tool(type, 1561).enchant("unbreaking", power);
  }

  private PlayerDeathEvent die(PlayerRef killer, ItemRef... items) {
    return bench.adapt.post(new PlayerDeathEvent(bench.player, killer, killer, killer, DamageCause.FALL,
        new ArrayList<>(List.of(items)), DROPPED, false, false, 0, 0, 0));
  }

  private int saved() {
    int count = 0;
    for (int slot = 0; slot < bench.player.enderChest().size(); slot++) {
      ItemRef item = bench.player.enderChest().item(slot);
      if (item != null && !item.isEmpty()) {
        count++;
      }
    }
    return count;
  }

  private boolean chestHas(String type) {
    return bench.player.enderChest().contains(Id.minecraft(type), 1);
  }

  @Test
  void theFirstLevelSavesFourOfTheBestEnchantedItemsAndTheRestDrop() {
    assertThat(learn(1)).isNotNull();

    PlayerDeathEvent death = die(null, gear("diamond_sword", 3), gear("diamond_pickaxe", 5), gear("diamond_axe", 4),
        gear("diamond_shovel", 1), gear("diamond_helmet", 6), gear("diamond_boots", 2), FakeItem.of("dirt"));

    assertThat(saved()).isEqualTo(4);
    assertThat(chestHas("diamond_helmet") && chestHas("diamond_pickaxe") && chestHas("diamond_axe")
        && chestHas("diamond_sword")).isTrue();
    assertThat(death.drops()).extracting((ItemRef item) -> item.type().path())
        .containsExactlyInAnyOrder("diamond_shovel", "diamond_boots", "dirt");
  }

  @Test
  void theCapGrowsWithTheLevel() {
    learn(2);

    die(null, gear("a1", 1), gear("a2", 1), gear("a3", 1), gear("a4", 1), gear("a5", 1), gear("a6", 1), gear("a7", 1),
        gear("a8", 1), gear("a9", 1), gear("a10", 1));

    assertThat(saved()).isEqualTo(8);
  }

  @Test
  void theTopLevelSavesEveryEnchantedItem() {
    learn(3);
    bench.player.setLevel(40);
    List<ItemRef> kit = new ArrayList<>();
    for (int item = 0; item < 12; item++) {
      kit.add(gear("kit" + item, 1 + item));
    }

    PlayerDeathEvent death = die(null, kit.toArray(new ItemRef[0]));

    assertThat(saved()).isEqualTo(12);
    assertThat(death.drops()).isEmpty();
  }

  @Test
  void eachSavedItemCostsALevelFromTheDroppedExperience() {
    learn(1);

    PlayerDeathEvent death = die(null, gear("diamond_sword", 3), gear("diamond_axe", 2));

    assertThat(saved()).isEqualTo(2);
    assertThat(death.droppedExp()).isEqualTo(DROPPED - 2 * 7);
  }

  @Test
  void aPlayerWithNoLevelsSavesNothing() {
    learn(1);
    bench.player.setLevel(0);

    PlayerDeathEvent death = die(null, gear("diamond_sword", 3));

    assertThat(saved()).isZero();
    assertThat(death.drops()).hasSize(1);
  }

  @Test
  void aKillByAPlayerSavesOnlyHalfOfTheEligibleItems() {
    learn(3);
    PlayerRef killer = bench.platform.player("Killer", 5D, SignatureBench.Y, 0D);

    PlayerDeathEvent death = die(killer, gear("diamond_sword", 4), gear("diamond_axe", 3), gear("diamond_helmet", 2),
        gear("diamond_boots", 1));

    assertThat(saved()).isEqualTo(2);
    assertThat(chestHas("diamond_sword") && chestHas("diamond_axe")).isTrue();
    assertThat(death.drops()).hasSize(2);
  }

  @Test
  void aPlayerHitInTheLastTenSecondsMakesTheDeathPlayerCaused() {
    learn(3);
    PlayerRef attacker = bench.platform.player("Attacker", 5D, SignatureBench.Y, 0D);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));

    die(null, gear("diamond_sword", 4), gear("diamond_axe", 3), gear("diamond_helmet", 2), gear("diamond_boots", 1));

    assertThat(saved()).isEqualTo(2);
  }

  @Test
  void theCooldownFollowsTheLevelAndBlocksTheNextDeath() {
    SoulboundRift first = learn(1);
    assertThat(first.cooldownMillis(1)).isEqualTo(900_000L);
    assertThat(first.cooldownMillis(2)).isEqualTo(600_000L);
    assertThat(first.cooldownMillis(3)).isEqualTo(300_000L);

    die(null, gear("diamond_sword", 3));
    PlayerDeathEvent second = die(null, gear("diamond_axe", 3));

    assertThat(saved()).isEqualTo(1);
    assertThat(second.drops()).hasSize(1);
  }

  @Test
  void theCooldownEndsAndSavingWorksAgain() {
    SoulboundRift ability = learn(1);
    PairCooldowns.set(ability, 30L);

    die(null, gear("diamond_sword", 3));
    long until = AdaptApi.clock().millis() + 50L;
    while (AdaptApi.clock().millis() <= until) {
      Thread.onSpinWait();
    }
    die(null, gear("diamond_axe", 3));

    assertThat(saved()).isEqualTo(2);
  }

  @Test
  void theCooldownSurvivesARestart() {
    learn(1);
    die(null, gear("diamond_sword", 3));
    bench.restart();
    bench.player.setLevel(LEVELS);

    PlayerDeathEvent again = die(null, gear("diamond_axe", 3));

    assertThat(again.drops()).hasSize(1);
  }

  @Test
  void aVanishingCurseKeepsAnItemOnTheGround() {
    learn(3);
    ItemRef cursed = FakeItem.tool("diamond_sword", 1561).enchant("vanishing_curse", 1).enchant("sharpness", 5);

    PlayerDeathEvent death = die(null, cursed, gear("diamond_axe", 2));

    assertThat(saved()).isEqualTo(1);
    assertThat(chestHas("diamond_axe")).isTrue();
    assertThat(death.drops()).containsExactly(cursed);
  }

  @Test
  void aFullEnderChestOverflowsTheRestOntoTheGround() {
    learn(3);
    for (int slot = 0; slot < bench.player.enderChest().size(); slot++) {
      if (slot != 34 && slot != 35) {
        bench.player.enderChest().setItem(slot, FakeItem.of("dirt"));
      }
    }

    PlayerDeathEvent death = die(null, gear("diamond_sword", 4), gear("diamond_axe", 3), gear("diamond_helmet", 2));

    assertThat(chestHas("diamond_sword") && chestHas("diamond_axe")).isTrue();
    assertThat(chestHas("diamond_helmet")).isFalse();
    assertThat(death.drops()).hasSize(1);
    assertThat(death.droppedExp()).isEqualTo(DROPPED - 2 * 7);
  }

  @Test
  void unenchantedItemsAreLeftAlone() {
    learn(3);
    PlayerDeathEvent plain = die(null, FakeItem.tool("diamond_sword", 1561), FakeItem.of("dirt"));

    assertThat(saved()).isZero();
    assertThat(plain.drops()).hasSize(2);
  }
}
