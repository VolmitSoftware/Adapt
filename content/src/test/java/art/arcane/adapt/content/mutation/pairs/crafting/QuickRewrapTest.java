package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedIronFists;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Unarmed, third ability: Quick Rewrap restores worn out wraps from string. */
class QuickRewrapTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillUnarmed.class, "unarmed");
    craft.bench.player.inventory().setOffHand(Wraps.withLeft(Wraps.create(100), 0));
    craft.bench.player.inventory().setItem(10, CraftingBench.item("string", 5));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void threeStringRewrapHalfTheWrapsAtTheFirstLevel() {
    craft.ability(AbilitySlot.THIRD, 1, QuickRewrap.class);
    craft.learn("unarmed", "unarmed/iron_fists", 1, UnarmedIronFists.class);

    WrapsBench.punch(craft);

    assertThat(Wraps.left(craft.bench.player.inventory().offHand())).isEqualTo(50);
    assertThat(craft.bench.count(Id.minecraft("string"))).isEqualTo(2);
  }

  @Test
  void theTopLevelRewrapsFullyForOneString() {
    craft.ability(AbilitySlot.THIRD, 3, QuickRewrap.class);
    craft.learn("unarmed", "unarmed/iron_fists", 1, UnarmedIronFists.class);

    WrapsBench.punch(craft);

    assertThat(Wraps.left(craft.bench.player.inventory().offHand())).isEqualTo(100);
    assertThat(craft.bench.count(Id.minecraft("string"))).isEqualTo(4);
  }

  @Test
  void withoutIronFistsNothingRewraps() {
    craft.ability(AbilitySlot.THIRD, 3, QuickRewrap.class);

    WrapsBench.punch(craft);

    assertThat(Wraps.left(craft.bench.player.inventory().offHand())).isZero();
  }
}
