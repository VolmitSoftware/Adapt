package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Unarmed, first ability: Hand Wraps add fist damage and wear down. */
class HandWrapsTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillUnarmed.class, "unarmed");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void wrapsAddOneDamageAndWearAPunch() {
    craft.ability(AbilitySlot.FIRST, 1, HandWraps.class);
    craft.bench.player.inventory().setOffHand(Wraps.create(10));
    double plain = 2D;

    double hit = WrapsBench.punch(craft).damage();

    assertThat(hit).isGreaterThanOrEqualTo(plain + 1D - 1.0E-9D);
    assertThat(Wraps.left(craft.bench.player.inventory().offHand())).isEqualTo(9);
  }

  @Test
  void theCraftedWrapsComeOutWhole() {
    craft.ability(AbilitySlot.FIRST, 1, HandWraps.class);

    assertThat(Wraps.left(craft.prepare(CraftingBench.item("leather"), HandWraps.RECIPE).result())).isEqualTo(96);
  }

  @Test
  void wornOutWrapsAddNothing() {
    HandWraps wraps = craft.ability(AbilitySlot.FIRST, 3, HandWraps.class);
    craft.bench.player.inventory().setOffHand(Wraps.withLeft(Wraps.create(10), 0));
    double withWorn = WrapsBench.punch(craft).damage();
    craft.bench.player.inventory().setOffHand(Wraps.create(10));

    assertThat(WrapsBench.punch(craft).damage() - withWorn).isCloseTo(PairAbility.byLevel(wraps.getConfig().damageByLevel, 3), within(1.0E-9D));
  }
}
