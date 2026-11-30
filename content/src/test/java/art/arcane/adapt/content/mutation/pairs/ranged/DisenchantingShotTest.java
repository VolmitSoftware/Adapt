package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingArcaneSiphon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Enchanting, first ability: Disenchanting Shot knocks enchantments loose as books on bow kills. */
class DisenchantingShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillEnchanting.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    AdaptationConfig siphon = PairAbility.owned(EnchantingArcaneSiphon.ID, EnchantingArcaneSiphon.class).getConfig();
    siphon.enabled = false;
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSureBowKillOnEnchantedGearDropsABookOfItsEnchantment() {
    bench.ability("ranged", "enchanting", AbilitySlot.FIRST, 1);
    bench.handler("ranged", "enchanting", AbilitySlot.FIRST, DisenchantingShot.class).getConfig().bookChanceByLevel[0] = 1D;
    zombie.setEquipment(EquipmentSlot.CHEST, new FakeItem(Id.minecraft("iron_chestplate"), 1).enchant("protection", 3));

    EntityDeathEvent death = kill(archery.loose());

    assertThat(death.drops()).hasSize(1);
    ItemRef book = death.drops().get(0);
    assertThat(book.type()).isEqualTo(Id.minecraft("enchanted_book"));
    assertThat(book.storedEnchantments()).containsKey(Id.minecraft("protection"));
  }

  @Test
  void bareMobsDropNoBook() {
    bench.ability("ranged", "enchanting", AbilitySlot.FIRST, 3);
    bench.handler("ranged", "enchanting", AbilitySlot.FIRST, DisenchantingShot.class).getConfig().bookChanceByLevel[2] = 1D;

    assertThat(kill(archery.loose()).drops()).isEmpty();
  }

  @Test
  void aMeleeKillDropsNoBook() {
    bench.ability("ranged", "enchanting", AbilitySlot.FIRST, 3);
    bench.handler("ranged", "enchanting", AbilitySlot.FIRST, DisenchantingShot.class).getConfig().bookChanceByLevel[2] = 1D;
    zombie.setEquipment(EquipmentSlot.CHEST, new FakeItem(Id.minecraft("iron_chestplate"), 1).enchant("protection", 3));

    EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));

    assertThat(death.drops()).isEmpty();
  }

  private EntityDeathEvent kill(FakeProjectile arrow) {
    return bench.adapt.post(new EntityDeathEvent(zombie, bench.player, arrow, bench.player, DamageCause.PROJECTILE, List.of(), 0));
  }
}
