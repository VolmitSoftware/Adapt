package art.arcane.adapt.content.mutation.pairs.enchanting;

import java.util.ArrayList;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Ranged, first ability: Book Shot lends the off hand book's enchantments to arrows. */
class BookShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void theFirstLevelLendsSharpnessAsPowerOne() {
    bench.ability("enchanting", "ranged", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "ranged", AbilitySlot.FIRST, BookShot.class)).isNotNull();
    bench.player.inventory().setOffHand(book());
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 6D, 0D);

    EntityDamageByEntityEvent hit = hit(shoot(), zombie);

    assertThat(hit.damage()).isCloseTo(6D, within(1.0E-9D));
    assertThat(zombie.fireTicks()).isZero();
  }

  @Test
  void theTopLevelLendsEverythingAtFullLevel() {
    bench.ability("enchanting", "ranged", AbilitySlot.FIRST, 3);
    bench.player.inventory().setOffHand(book());
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 6D, 0D);

    EntityDamageByEntityEvent hit = hit(shoot(), zombie);

    assertThat(hit.damage()).isCloseTo(10D, within(1.0E-9D));
    assertThat(zombie.fireTicks()).isGreaterThanOrEqualTo(100);
  }

  @Test
  void anArrowShotWithoutABookIsPlain() {
    bench.ability("enchanting", "ranged", AbilitySlot.FIRST, 3);
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 6D, 0D);

    assertThat(hit(shoot(), zombie).damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void lentLootingRollsTheMobsOwnLootAndCopiesNothingElseItDropped() {
    bench.ability("enchanting", "ranged", AbilitySlot.FIRST, 3);
    BookShot ability = bench.handler("enchanting", "ranged", AbilitySlot.FIRST, BookShot.class);
    ability.getConfig().lootingChance = 1D;
    bench.player.inventory().setOffHand(Moves.book("looting", 3));
    TestMob llama = TestMob.spawn(bench.platform, "llama", 6D, 0D);
    bench.platform.host().animals().setLoot(llama, List.of(FakeItem.of("leather")));
    FakeProjectile arrow = shoot();
    List<ItemRef> drops = new ArrayList<>(List.of(FakeItem.of("shulker_box"), FakeItem.of("leather")));

    drops = bench.adapt.post(new EntityDeathEvent(llama, bench.player, arrow, bench.player, DamageCause.PROJECTILE, drops, 0)).drops();

    int shulkers = 0;
    int leather = 0;
    for (ItemRef drop : drops) {
      shulkers += drop.type().equals(Id.minecraft("shulker_box")) ? drop.amount() : 0;
      leather += drop.type().equals(Id.minecraft("leather")) ? drop.amount() : 0;
    }
    assertThat(shulkers).isEqualTo(1);
    assertThat(leather).isEqualTo(4);
  }

  private FakeProjectile shoot() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 1D, 62D, 0D, 0F, 0F)));
    arrow.setShooter(bench.player);
    bench.adapt.post(new EntityShootBowEvent(bench.player, FakeItem.tool("bow", 384), FakeItem.of("arrow"), arrow,
        Hand.MAIN_HAND, 1F, true));
    return arrow;
  }

  private EntityDamageByEntityEvent hit(FakeProjectile arrow, TestMob target) {
    return bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }

  private static FakeItem book() {
    FakeItem book = Moves.book("sharpness", 5);
    book.setStoredEnchantment(Id.minecraft("fire_aspect"), 2);
    return book;
  }
}
