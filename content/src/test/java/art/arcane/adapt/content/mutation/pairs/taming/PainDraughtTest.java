package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Brewing, second ability: helped pets take less shared pain. */
class PainDraughtTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBrewing.class, "brewing", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetWithAHelpfulEffectTakesLessSharedPain() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.bench.platform.host().effect(Id.minecraft("regeneration"), EffectCategory.BENEFICIAL, false);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.addEffect(EffectInstance.of(Id.minecraft("regeneration"), 200, 0));

    hit(10D);

    assertThat(wolf.health()).isCloseTo(20D - (3.5D * 0.8D), within(1.0E-6D));
  }

  @Test
  void aPlainPetTakesTheFullShare() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    hit(10D);

    assertThat(wolf.health()).isCloseTo(16.5D, within(1.0E-6D));
  }

  @Test
  void itNamesBloodBondAsWhatItNeeds() {
    pets.learn(1);

    assertThat(pets.handler(PainDraught.class).getRequired()).contains(BloodBond.ID);
  }

  private void hit(double damage) {
    pets.bench.adapt.post(new EntityDamageByEntityEvent(pets.player, pets.enemy("zombie", 3.5D, 2.5D), null,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
