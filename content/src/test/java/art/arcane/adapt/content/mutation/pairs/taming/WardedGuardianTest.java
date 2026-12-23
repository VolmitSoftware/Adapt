package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Enchanting, third ability: your Protection shields the intercepting pet. */
class WardedGuardianTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillEnchanting.class, "enchanting", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void protectionReducesIncomingDamageEvenAtFullHealth() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate").enchant("protection", 4));
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    pets.interceptAndLand(pets.enemy("skeleton", 8.5D, 0.5D));

    assertThat(wolf.health()).isCloseTo(18.16D, within(1.0E-9D));
  }

  @Test
  void withoutProtectionNothingIsCut() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);

    pets.interceptAndLand(pets.enemy("skeleton", 8.5D, 0.5D));

    assertThat(wolf.health()).isEqualTo(8D);
  }

  @Test
  void protectionOnAllPiecesCannotExceedTheConfiguredCap() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate").enchant("protection", 16));
    pets.player.inventory().setArmor(EquipmentSlot.HEAD, FakeItem.of("iron_helmet").enchant("protection", 16));
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.interceptAndLand(pets.enemy("skeleton", 8.5D, 0.5D));
    assertThat(wolf.health()).isCloseTo(19.6D, within(1.0E-9D));
  }

  @Test
  void aBoltCarriesTheReducedDamageWithoutHealingAnInjuredPet() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate").enchant("protection", 4));
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(10D);

    assertThat(pets.incomingBolt(pets.enemy("skeleton", 8.5D, 0.5D))).isCloseTo(1.84D, within(1.0E-9D));
    assertThat(wolf.health()).isEqualTo(10D);
  }
}
