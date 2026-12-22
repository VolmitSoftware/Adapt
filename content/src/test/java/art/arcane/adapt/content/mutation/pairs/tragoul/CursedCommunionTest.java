package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Enchanting, first ability: Cursed Communion adds drain and Thorns per enchanted piece worn, twice for a cursed one. */
class CursedCommunionTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillEnchanting.class, "enchanting");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  @Test
  void fourEnchantedUncursedPiecesAddDrainAndThornsAtTheFirstLevel() {
    hits.learn(AbilitySlot.FIRST, 1);
    hits.tide(1);
    fullSet();
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D + (1D * 0.1D * 4D) + (0.25D * 4D), within(1.0E-9D));
  }

  @Test
  void aCursedPieceCountsTwice() {
    hits.learn(AbilitySlot.FIRST, 1);
    hits.tide(1);
    hits.bench.player.inventory().setArmor(EquipmentSlot.HEAD, cursed("iron_helmet", "binding_curse"));
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D + (1D * 0.1D * 2D) + (0.25D * 2D), within(1.0E-9D));
  }

  @Test
  void bothCursesOnOnePieceStillCountItTwiceOnly() {
    hits.learn(AbilitySlot.FIRST, 1);
    hits.tide(1);
    ItemRef helmet = cursed("iron_helmet", "binding_curse");
    helmet.setEnchantment(Id.minecraft("vanishing_curse"), 1);
    hits.bench.player.inventory().setArmor(EquipmentSlot.HEAD, helmet);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D + (1D * 0.1D * 2D) + (0.25D * 2D), within(1.0E-9D));
  }

  @Test
  void theEnchantedDrainAndThornsLandThroughTheHurtCooldown() {
    hits.learn(AbilitySlot.FIRST, 1);
    hits.tide(1);
    fullSet();
    FakeLiving attacker = hits.guardedZombie(2.5D);

    hits.struck(attacker, 6D);

    // Crimson Tide's 3 Thorns and 1 drain both land inside the cooldown its Thorns started.
    assertThat(attacker.damageTaken()).isCloseTo(4D + (1D * 0.1D * 4D) + (0.25D * 4D), within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsMorePerPiece() {
    hits.learn(AbilitySlot.FIRST, 3);
    hits.tide(1);
    hits.bench.player.inventory().setArmor(EquipmentSlot.FEET, enchanted("iron_boots"));
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D + 0.25D + 0.5D, within(1.0E-9D));
  }

  @Test
  void unenchantedArmorAddsNothing() {
    hits.learn(AbilitySlot.FIRST, 3);
    hits.tide(1);
    hits.bench.player.inventory().setArmor(EquipmentSlot.HEAD, FakeItem.of("iron_helmet"));
    hits.bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  private void fullSet() {
    hits.bench.player.inventory().setArmor(EquipmentSlot.HEAD, enchanted("iron_helmet"));
    hits.bench.player.inventory().setArmor(EquipmentSlot.CHEST, enchanted("iron_chestplate"));
    hits.bench.player.inventory().setArmor(EquipmentSlot.LEGS, enchanted("iron_leggings"));
    hits.bench.player.inventory().setArmor(EquipmentSlot.FEET, enchanted("iron_boots"));
  }

  private static ItemRef enchanted(String type) {
    ItemRef piece = FakeItem.of(type);
    piece.setEnchantment(Id.minecraft("protection"), 1);
    return piece;
  }

  private static ItemRef cursed(String type, String curse) {
    ItemRef piece = FakeItem.of(type);
    piece.setEnchantment(Id.minecraft(curse), 1);
    return piece;
  }

  @Test
  void theGlyphsCountTheCursedPiecesApart() {
    hits.learn(AbilitySlot.FIRST, 1);
    hits.tide(1);
    hits.bench.player.inventory().setArmor(EquipmentSlot.HEAD, cursed("iron_helmet", "binding_curse"));
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      hits.struck(hits.zombie(2.5D), 6D);

      assertThat(spy.named("curse_glyphs")).hasSize(1);
      assertThat(spy.named("curse_glyphs").get(0).args().integer("curses", 0)).isEqualTo(2);
      assertThat(spy.named("curse_glyphs").get(0).args().integer("cursed", 0)).isEqualTo(1);
    }
  }
}
