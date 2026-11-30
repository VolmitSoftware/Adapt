package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Hunter, third ability: a pet save sets off Adrenaline. */
class WoundedPackTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillHunter.class, "hunter", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void afterASaveYourHitsCarryAdrenaline() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("hunter", BloodFrenzy.class, 1);
    double plain = swing();

    savedWolf();

    assertThat(swing()).isGreaterThan(plain);
  }

  @Test
  void withoutASaveHitsStayPlain() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("hunter", BloodFrenzy.class, 1);

    assertThat(swing()).isEqualTo(4D);
  }

  private double swing() {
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
