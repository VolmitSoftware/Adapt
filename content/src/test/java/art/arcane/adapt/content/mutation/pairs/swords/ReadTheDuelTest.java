package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosDejaVu;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSwords;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Chronos, third ability: Read the Duel blunts each repeat of the duel foe's attack. */
class ReadTheDuelTest {
  private static final double DEJA_VU = 1D - 0.24D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void eachRepeatOfTheFoesAttackHurtsLessAtTheTopLevel() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 3);
    assertThat(bench.handler("swords", "chronos", AbilitySlot.THIRD, ReadTheDuel.class)).isNotNull();
    duel();
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);

    double first = DuelBenches.struck(bench, foe, 10D).damage();
    double second = DuelBenches.struck(bench, foe, 10D).damage();
    double third = DuelBenches.struck(bench, foe, 10D).damage();

    assertThat(second / first).isCloseTo(0.8D * DEJA_VU, within(1.0E-6D));
    assertThat(third / first).isCloseTo(0.6D * DEJA_VU, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityOnlyDejaVuItselfHelps() {
    bench.kit.mutate("swords", "chronos");
    duel();
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);

    double first = DuelBenches.struck(bench, foe, 10D).damage();

    assertThat(DuelBenches.struck(bench, foe, 10D).damage() / first).isCloseTo(DEJA_VU, within(1.0E-6D));
  }

  @Test
  void outsideADuelOnlyDejaVuItselfHelps() {
    bench.ability("swords", "chronos", AbilitySlot.THIRD, 3);
    duel();
    DuelMob foe = DuelMob.monster(bench.world, 1.5D, 0.5D);
    DuelMob.monster(bench.world, -2.5D, 0.5D);

    double first = DuelBenches.struck(bench, foe, 10D).damage();

    assertThat(DuelBenches.struck(bench, foe, 10D).damage() / first).isCloseTo(DEJA_VU, within(1.0E-6D));
  }

  private void duel() {
    bench.upgrade("swords", DuelistsVerdict.class, 1);
    DuelBenches.original(bench, "chronos", ChronosDejaVu.class, 1);
  }
}
