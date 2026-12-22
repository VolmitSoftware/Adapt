package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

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
  void aHitOnManyPetsSendsAtMostThreeBorrowsWithOneSound() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    for (int pet = 0; pet < 5; pet++) {
      pets.wolf(1.5D + pet * 0.2D, 0.5D);
    }
    try (TamingCueSpy cues = new TamingCueSpy()) {
      hit(10D);

      List<TamingCueSpy.Sent> borrows = cues.named("debt_borrow");
      assertThat(borrows).hasSizeLessThanOrEqualTo(3).isNotEmpty();
      assertThat(borrows.stream().filter((TamingCueSpy.Sent sent) -> sent.args().flag("sound")).count()).isEqualTo(1L);
    }
  }

  @Test
  void theDialIsAttachedOnceUpdatedAsTheDebtShrinksAndEndedWhenPaid() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PackDebt debt = pets.handler(PackDebt.class);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      hit(10D);

      List<TamingCueSpy.Sent> dials = cues.named("debt_dial");
      assertThat(dials).hasSize(1);
      assertThat(dials.getFirst().args().number("share", 0D)).isCloseTo(3.5D / 6D, within(1.0E-6D));
      for (int second = 0; second < 6; second++) {
        debt.onTick();
        pets.bench.advance(2);
      }

      TamingCueSpy.Attach dial = dials.getFirst().attach();
      assertThat(dial.updates()).isNotEmpty();
      assertThat(dial.ends()).isEqualTo(1);
      assertThat(debt.owed(wolf)).isZero();
      assertThat(cues.named("debt_dial")).hasSize(1);
    }
  }

  @Test
  void theDebtLayerIsGone() {
    assertThat(Arrays.stream(TamingDeclarations.class.getFields()).map(Field::getName))
        .doesNotContain("LAYER_DEBT", "LAYER_LINGER", "LAYER_SADDLE", "LAYER_ORBS", "LAYER_FISTS", "LAYER_FANG", "LAYER_MUZZLE",
            "LAYER_EDGE", "LAYER_AFTERIMAGE", "CUE_GUARD_BRACE");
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

    assertThat(pets.handler(PackDebt.class).owed(wolf)).isCloseTo(6D, within(1.0E-6D));
    assertThat(wolf.health()).isCloseTo(19D, within(1.0E-6D));
  }

  private void hit(double damage) {
    pets.bench.adapt.post(new EntityDamageByEntityEvent(pets.player, pets.enemy("zombie", 3.5D, 2.5D), null,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
