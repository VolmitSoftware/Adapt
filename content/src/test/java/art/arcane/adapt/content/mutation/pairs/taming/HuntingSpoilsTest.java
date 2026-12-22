package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingLeather;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Crafting, second ability: animals your pets kill drop cooked meat. */
class HuntingSpoilsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillCrafting.class, "crafting", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aMealFeedsThePackOnceEvenWhenTwoStacksCook() {
    pets.learn(3);
    pets.original("crafting", CraftingLeather.class, 1);
    PetMob hunter = pets.wolf(1.5D, 0.5D);
    PetMob companion = pets.wolf(3.5D, 0.5D);
    hunter.setHealth(4D);
    companion.setHealth(5D);
    pets.kill(pets.animal("cow", 2.5D, 0.5D), hunter, FakeItem.of("beef"), FakeItem.of("beef"));

    assertThat(hunter.health()).isEqualTo(12D);
    assertThat(companion.health()).isEqualTo(13D);
  }

  @Test
  void leatherAloneIsNotAMeal() {
    pets.learn(3);
    pets.original("crafting", CraftingLeather.class, 1);
    PetMob hunter = pets.wolf(1.5D, 0.5D);
    hunter.setHealth(4D);
    pets.kill(pets.animal("cow", 2.5D, 0.5D), hunter, FakeItem.of("leather"));

    assertThat(hunter.health()).isEqualTo(4D);
  }

  @Test
  void aPetsCowKillAlwaysCooksBeefAtFullLevel() {
    pets.learn(3);
    pets.original("crafting", CraftingLeather.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    int cooked = 0;
    for (int i = 0; i < 40; i++) {
      EntityDeathEvent death = pets.kill(pets.animal("cow", 3.5D, 0.5D), wolf, FakeItem.of("beef"));
      cooked += (int) death.drops().stream().map(ItemRef::type).filter(Id.minecraft("cooked_beef")::equals).count();
    }

    assertThat(cooked).isEqualTo(40);
  }

  @Test
  void aStrayWolfsKillLeavesTheMeatRaw() {
    pets.learn(3);
    pets.original("crafting", CraftingLeather.class, 1);
    EntityDeathEvent death = pets.kill(pets.animal("cow", 3.5D, 0.5D), pets.animal("wolf", 1.5D, 0.5D), FakeItem.of("beef"));

    assertThat(death.drops()).extracting(ItemRef::type).containsExactly(Id.minecraft("beef"));
  }

  @Test
  void theTopLevelCooksEveryDrop() {
    assertThat(PairAbility.byLevel(new HuntingSpoils.Config().cookedShareByLevel, 3)).isEqualTo(1D);
  }
}
