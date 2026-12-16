package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Enchanting, first ability: Borrowed Edge lends a book's weapon enchantments to a throw. */
class BorrowedEdgeTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillEnchanting.class));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 6.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theFirstLevelCarriesTheFirstWeaponEnchantment() {
    axes.bench.ability("axes", "enchanting", AbilitySlot.FIRST, 1);
    book();

    axes.land(throwAxe(), zombie);

    assertThat(zombie.fireTicks()).isEqualTo(160);
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theTopLevelCarriesSharpnessToo() {
    axes.bench.ability("axes", "enchanting", AbilitySlot.FIRST, 3);
    book();

    axes.land(throwAxe(), zombie);

    assertThat(zombie.fireTicks()).isEqualTo(160);
    assertThat(zombie.damageTaken()).isEqualTo(2D);
  }

  @Test
  void aThrowWithoutABookCarriesNothing() {
    axes.bench.ability("axes", "enchanting", AbilitySlot.FIRST, 3);

    axes.land(throwAxe(), zombie);

    assertThat(zombie.fireTicks()).isZero();
  }

  @Test
  void aThrowThatNeverLandsIsForgotten() throws Exception {
    axes.bench.ability("axes", "enchanting", AbilitySlot.FIRST, 1);
    book();

    throwAxe().remove();
    axes.bench.advance(20);

    assertThat(Tracked.size(edge(), "carried")).isZero();
  }

  @Test
  void aLootingMarkFadesSoALaterDeathGetsNoBonus() throws Exception {
    axes.bench.ability("axes", "enchanting", AbilitySlot.FIRST, 1);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft("looting"), 3);
    axes.bench.player.inventory().setOffHand(book);

    axes.land(throwAxe(), zombie);
    assertThat(Tracked.size(edge(), "looted")).isEqualTo(1);
    axes.bench.advance(200);

    assertThat(Tracked.size(edge(), "looted")).isZero();
  }

  @Test
  void lootingDoesNotMultiplyADroppedStackTheZombiePickedUp() {
    axes.bench.ability("axes", "enchanting", AbilitySlot.FIRST, 1);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft("looting"), 3);
    axes.bench.player.inventory().setOffHand(book);
    FakeItem gems = FakeItem.of("diamond");
    gems.setAmount(8);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, gems);
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 2F);
    axes.land(throwAxe(), zombie);
    axes.bench.kit.hit(axes.bench.player, zombie, 100D, false);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.empty());

    EntityDeathEvent death = axes.bench.adapt.post(new EntityDeathEvent(zombie, axes.bench.player,
        axes.bench.player, axes.bench.player, DamageCause.ENTITY_ATTACK, List.of(gems.copy()), 0));

    assertThat(death.drops().getFirst().amount()).isEqualTo(8);
  }

  private BorrowedEdge edge() {
    return axes.bench.handler("axes", "enchanting", AbilitySlot.FIRST, BorrowedEdge.class);
  }

  private void book() {
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft("fire_aspect"), 2);
    book.setStoredEnchantment(Id.minecraft("sharpness"), 3);
    axes.bench.player.inventory().setOffHand(book);
  }

  private ProjectileRef throwAxe() {
    ProjectileRef ball = axes.thrown("iron_axe");
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    return ball;
  }
}
