package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingAscension;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Nether, second ability: Fireproof Bond keeps your most enchanted drops from burning. */
class FireproofBondTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNetherDeathTagsTheTwoMostEnchantedDrops() {
    learn(1);
    assertThat(bench.handler("enchanting", "nether", AbilitySlot.SECOND, FireproofBond.class)).isNotNull();
    nether();
    ItemRef weak = sword(1);
    ItemRef strong = sword(4);

    PlayerDeathEvent death = die(DamageCause.FALL, weak, strong, sword(3));

    assertThat(spawn(death.drops().get(1)).isInvulnerable()).isTrue();
    assertThat(spawn(death.drops().get(0)).isInvulnerable()).isFalse();
  }

  @Test
  void theTaggedCopyReplacesTheListEntry() {
    learn(1);
    nether();
    ItemRef strong = sword(4);

    PlayerDeathEvent death = die(DamageCause.FALL, strong);

    assertThat(death.drops()).hasSize(1);
    assertThat(death.drops().get(0)).isNotSameAs(strong);
    assertThat(spawn(strong.copy()).isInvulnerable()).isFalse();
    assertThat(spawn(death.drops().get(0)).isInvulnerable()).isTrue();
  }

  @Test
  void aSpawnedTaggedItemIsInvulnerableBuoyantAndUntagged() {
    learn(1);
    nether();
    ItemRef strong = sword(4);
    PlayerDeathEvent death = die(DamageCause.FALL, strong);

    ItemEntityRef entity = spawn(death.drops().get(0));

    assertThat(entity.isInvulnerable()).isTrue();
    assertThat(entity.fireTicks()).isZero();
    assertThat(entity.item().isSimilar(strong)).isTrue();
    assertThat(spawn(entity.item()).isInvulnerable()).isFalse();
  }

  @Test
  void aLavaDeathInTheOverworldCounts() {
    learn(1);

    PlayerDeathEvent death = die(DamageCause.LAVA, sword(2));

    assertThat(spawn(death.drops().get(0)).isInvulnerable()).isTrue();
  }

  @Test
  void anOverworldFallDeathProtectsNothing() {
    learn(3);

    PlayerDeathEvent death = die(DamageCause.FALL, sword(2));

    assertThat(spawn(death.drops().get(0)).isInvulnerable()).isFalse();
  }

  @Test
  void theTopRankProtectsTheSixStrongestItems() {
    learn(3);
    nether();

    PlayerDeathEvent death = die(DamageCause.FALL, sword(1), sword(2), sword(3), sword(4), sword(5), sword(4), sword(3));

    assertThat(spawn(death.drops().get(0)).isInvulnerable()).isFalse();
    for (int i = 1; i < 7; i++) {
      assertThat(spawn(death.drops().get(i)).isInvulnerable()).isTrue();
    }
  }

  @Test
  void aSoulLinkedItemIsSkipped() {
    learn(1);
    nether();
    ItemRef linked = sword(5);
    EnchantingSoulVault.link(linked, "token");
    ItemRef plain = sword(1);
    List<ItemRef> drops = new ArrayList<>(List.of(linked, plain));
    PlayerDeathEvent death = new PlayerDeathEvent(bench.player, null, null, null, DamageCause.FALL, drops, 0, false,
        false, 0, 0, 0);

    bench.adapt.post(death);

    ItemRef plainDrop = death.drops().stream().filter((ItemRef item) -> !EnchantingSoulVault.linked(item)).findFirst()
        .orElseThrow();
    assertThat(spawn(plainDrop).isInvulnerable()).isTrue();
  }

  @Test
  void anAscendedItemStaysTaggedAfterSoulforgedSettlesIt() {
    learn(1);
    nether();
    ItemRef ascended = sword(4);
    EnchantingAscension.ascend(ascended, Id.minecraft("sharpness"));

    PlayerDeathEvent death = die(DamageCause.FALL, ascended);

    assertThat(spawn(death.drops().get(0)).isInvulnerable()).isTrue();
  }

  @Test
  void unenchantedDropsBurnAsUsual() {
    learn(3);
    nether();

    PlayerDeathEvent death = die(DamageCause.FALL, FakeItem.tool("diamond_sword", 1561), FakeItem.of("cobblestone"));

    assertThat(spawn(death.drops().get(0)).isInvulnerable()).isFalse();
    assertThat(spawn(death.drops().get(1)).isInvulnerable()).isFalse();
  }

  @Test
  void aKeepInventoryDeathTagsNothing() {
    learn(3);
    nether();
    ItemRef strong = sword(4);

    PlayerDeathEvent death = bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.FALL,
        new ArrayList<>(List.of(strong)), 0, true, false, 0, 0, 0));

    assertThat(spawn(death.drops().get(0)).isInvulnerable()).isFalse();
  }

  @Test
  void aDroppedItemWithoutADeathBurnsAsUsual() {
    learn(3);
    nether();

    assertThat(spawn(sword(4)).isInvulnerable()).isFalse();
  }

  private void learn(int level) {
    bench.ability("enchanting", "nether", AbilitySlot.SECOND, level);
  }

  private void nether() {
    bench.world.environment(Environment.NETHER, 0L);
  }

  private static ItemRef sword(int sharpness) {
    return FakeItem.tool("diamond_sword", 1561).enchant("sharpness", sharpness);
  }

  private PlayerDeathEvent die(DamageCause cause, ItemRef... items) {
    return bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, cause,
        new ArrayList<>(List.of(items)), 0, false, false, 0, 0, 0));
  }

  private ItemEntityRef spawn(ItemRef item) {
    ItemEntityRef entity = bench.world.createItemEntity(new Vec3(2.5D, SignatureBench.Y, 0.5D), item);
    bench.adapt.post(new ItemSpawnEvent(entity, entity.location()));
    return entity;
  }
}
