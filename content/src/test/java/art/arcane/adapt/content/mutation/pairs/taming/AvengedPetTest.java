package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Unarmed, third ability: a pet save charges a Sucker Punch. */
class AvengedPetTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillUnarmed.class, "unarmed", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void afterASaveYourNextPunchHitsHarder() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("unarmed", TitanFists.class, 1);
    double plain = punch();
    savedWolf();

    assertThat(punch()).isCloseTo(plain * 1.5D, within(1.0E-6D));
    assertThat(punch()).isCloseTo(plain, within(1.0E-6D));
  }

  @Test
  void withoutASaveThePunchIsPlain() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("unarmed", TitanFists.class, 1);
    double plain = punch();

    assertThat(punch()).isCloseTo(plain, within(1.0E-6D));
  }

  @Test
  void cancellingAnUnrelatedBlowOnAWoundedPetDoesNotChargeThePunch() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("unarmed", TitanFists.class, 1);
    double plain = punch();
    PetMob wolf = pets.wolf(5.5D, 0.5D);
    wolf.setHealth(1D);
    EntityDamageEvent blocked = new EntityDamageEvent(wolf, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        0D, FinalDamage.IDENTITY);
    blocked.setCancelled(true);
    pets.bench.adapt.post(blocked);
    assertThat(punch()).isCloseTo(plain, within(1.0E-6D));
  }

  private double punch() {
    return pets.bench.adapt.post(new EntityDamageByEntityEvent(pets.enemy("zombie", 2.5D, 0.5D), pets.player, pets.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY)).damage();
  }

  private PetMob savedWolf() {
    PetMob wolf = pets.wolf(5.5D, 0.5D);
    wolf.setHealth(2D);
    pets.bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D,
        FinalDamage.IDENTITY));
    return wolf;
  }
}
