package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillChronos;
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

/** Taming leading Chronos, first ability: shared pain becomes debt paid over time. */
class PackDebtTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillChronos.class, "chronos", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void sharedPainBecomesDebtPaidBackEachSecond() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    hit(10D);

    assertThat(wolf.health()).isCloseTo(20D, within(1.0E-6D));
    PackDebt debt = pets.handler(PackDebt.class);
    assertThat(debt.owed(wolf)).isCloseTo(3.5D, within(1.0E-6D));
    debt.onTick();
    pets.bench.advance(2);
    assertThat(wolf.health()).isCloseTo(19D, within(1.0E-6D));
  }

  @Test
  void debtStopsAtTheCap() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    hit(20D);

    assertThat(pets.handler(PackDebt.class).owed(wolf)).isCloseTo(4D, within(1.0E-6D));
    assertThat(wolf.health()).isCloseTo(17D, within(1.0E-6D));
  }

  private void hit(double damage) {
    pets.bench.adapt.post(new EntityDamageByEntityEvent(pets.player, pets.enemy("zombie", 3.5D, 2.5D), null,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
