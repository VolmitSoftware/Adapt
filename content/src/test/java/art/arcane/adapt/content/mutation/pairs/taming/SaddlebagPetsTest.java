package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.upgraded.FieldWorkshop;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Crafting, first ability: pets carry a saddlebag. */
class SaddlebagPetsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillCrafting.class, "crafting", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aBackpackStrapsOnAndTheBagHandsBackWhatItHolds() {
    pets.learn(1);
    pets.upgrade("crafting", FieldWorkshop.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.player.holding(BackpackItem.ITEM.create(1));

    click(wolf);

    assertThat(PetSaddlebags.slots(wolf)).isEqualTo(9);
    PetSaddlebags.add(wolf, FakeItem.of("bone"), 9);
    pets.player.holding(FakeItem.empty());
    pets.player.setSneaking(true);
    click(wolf);
    assertThat(pets.player.inventory().contains(Id.minecraft("bone"), 1)).isTrue();
  }

  @Test
  void aStrayWolfTakesNoBag() {
    pets.learn(3);
    pets.upgrade("crafting", FieldWorkshop.class, 1);
    PetMob stray = pets.animal("wolf", 1.5D, 0.5D);
    pets.player.holding(BackpackItem.ITEM.create(1));

    click(stray);

    assertThat(PetSaddlebags.slots(stray)).isZero();
  }

  private void click(PetMob pet) {
    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, pet, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }
}
