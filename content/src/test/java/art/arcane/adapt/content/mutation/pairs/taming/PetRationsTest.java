package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Herbalism, third ability: hurt pets eat a crop and heal. */
class PetRationsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillHerbalism.class, "herbalism", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aHurtPetEatsACropAndHeals() {
    pets.learn(1);
    pets.upgrade("taming", Alpha.class, 1);
    pets.player.inventory().addItem(FakeItem.of("carrot"));
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);

    pets.bite(pets.enemy("zombie", 3.5D, 0.5D), wolf, 2D);

    assertThat(wolf.health()).isGreaterThan(10D);
    assertThat(pets.player.inventory().contains(Id.minecraft("carrot"), 1)).isFalse();
  }

  @Test
  void withoutACropThePetGoesHungry() {
    pets.learn(3);
    pets.upgrade("taming", Alpha.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);

    pets.bite(pets.enemy("zombie", 3.5D, 0.5D), wolf, 2D);

    assertThat(wolf.health()).isEqualTo(10D);
  }
}
