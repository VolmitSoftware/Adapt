package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.KineticsHeavyFrame;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Kinetics, third ability: Ballast Packs steady a sneaking mace wielder. */
class BallastPacksTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillKinetics.class, "kinetics");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void twoFullPacksAddTenPercentAtTheFirstLevel() {
    craft.ability(AbilitySlot.THIRD, 1, BallastPacks.class);
    craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    carry(2, false);
    sneak(true);
    double halfFull = craft.bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    sneak(false);
    carry(2, true);

    sneak(true);

    assertThat(craft.bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE) - halfFull).isCloseTo(0.1D, within(1.0E-9D));
  }

  @Test
  void standingUpTakesTheBallastOff() {
    craft.ability(AbilitySlot.THIRD, 3, BallastPacks.class);
    craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    double before = craft.bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    carry(2, true);
    sneak(true);

    sneak(false);

    assertThat(craft.bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isCloseTo(before, within(1.0E-9D));
  }

  @Test
  void halfFullPacksAddNothing() {
    craft.ability(AbilitySlot.THIRD, 3, BallastPacks.class);
    craft.learn("kinetics", "kinetics/heavy_frame", 1, KineticsHeavyFrame.class);
    sneak(true);
    double empty = craft.bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    sneak(false);
    carry(2, false);

    sneak(true);

    assertThat(craft.bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isCloseTo(empty, within(1.0E-9D));
  }

  private void carry(int packs, boolean full) {
    for (int pack = 0; pack < packs; pack++) {
      craft.bench.player.inventory().setItem(10 + pack, BackpackItem.create(
          BackpackItem.Data.of("pack" + pack, BackpackItem.Mode.SLOTS, 9, full ? 9 : 4)));
    }
  }

  private void sneak(boolean sneaking) {
    craft.bench.player.holding(FakeItem.of("mace"));
    craft.bench.player.setSneaking(sneaking);
    craft.bench.adapt.post(new PlayerToggleSneakEvent(craft.bench.player, sneaking));
  }
}
