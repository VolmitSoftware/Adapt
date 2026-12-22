package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingArcaneSiphon;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Enchanting, first ability: pet kills of enchanted creatures drop siphoned experience. */
class PetSiphonTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillEnchanting.class, "enchanting", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aWellEquippedKillReturnsOneBookWithTheStrongestEnchantment() {
    pets.learn(3);
    pets.original("enchanting", EnchantingArcaneSiphon.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.HEAD, FakeItem.of("iron_helmet").enchant("protection", 4).enchant("unbreaking", 2));

    EntityDeathEvent death = pets.kill(zombie, wolf);

    assertThat(death.drops()).hasSize(1);
    assertThat(death.drops().getFirst().storedEnchantments()).containsOnlyKeys(Id.minecraft("protection"))
        .containsEntry(Id.minecraft("protection"), 4);
    assertThat(death.droppedExp()).isEqualTo(6);
  }

  @Test
  void aPetsKillOfAnEnchantedZombieDropsExperience() {
    pets.learn(1);
    pets.original("enchanting", EnchantingArcaneSiphon.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword").enchant("sharpness", 2).enchant("unbreaking", 1));

    EntityDeathEvent death = pets.kill(zombie, wolf);

    assertThat(death.droppedExp()).isEqualTo(3);
    assertThat(pets.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelPaysTheWholeSiphon() {
    pets.learn(3);
    pets.original("enchanting", EnchantingArcaneSiphon.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.HEAD, FakeItem.of("iron_helmet").enchant("protection", 2).enchant("unbreaking", 1));

    assertThat(pets.kill(zombie, wolf).droppedExp()).isEqualTo(6);
  }

  @Test
  void aPetKillCreditedToYouDoesNotRunArcaneSiphonAgain() {
    pets.learn(1);
    pets.original("enchanting", EnchantingArcaneSiphon.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword").enchant("sharpness", 2).enchant("unbreaking", 1));
    PlayerSkillLine enchanting = pets.bench.profile.getData().getSkillLine("enchanting");
    double before = enchanting.getXp();

    EntityDeathEvent death = pets.ownerCreditedKill(zombie, wolf);
    pets.bench.platform.scheduler().advance(2);
    enchanting.flushXpPool(null);

    assertThat(death.droppedExp()).isEqualTo(3);
    assertThat(enchanting.getXp()).isEqualTo(before);
  }

  @Test
  void aPlainZombieDropsNothingExtra() {
    pets.learn(3);
    pets.original("enchanting", EnchantingArcaneSiphon.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);

    assertThat(pets.kill(zombie, wolf).droppedExp()).isZero();
  }
}
