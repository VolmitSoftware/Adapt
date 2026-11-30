package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSwords;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Discovery, third ability: Duel Notes pierces the duel foe's armor after a few hits. */
class DuelNotesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void hitsPastTheCountPierceTheFoesArmorAtTheTopLevel() {
    bench.ability("swords", "discovery", AbilitySlot.THIRD, 3);
    assertThat(bench.handler("swords", "discovery", AbilitySlot.THIRD, DuelNotes.class)).isNotNull();
    DuelBenches.duelist(bench, 1);
    DuelMob foe = armored(2.5D);

    double first = bench.kit.hit(bench.player, foe, 4D, false).damage();
    double second = bench.kit.hit(bench.player, foe, 4D, false).damage();
    double third = bench.kit.hit(bench.player, foe, 4D, false).damage();

    assertThat(first).isEqualTo(second);
    assertThat(third).isGreaterThan(second);
  }

  @Test
  void theFirstLevelNeedsMoreHits() {
    bench.ability("swords", "discovery", AbilitySlot.THIRD, 1);
    DuelBenches.duelist(bench, 1);
    DuelMob foe = armored(2.5D);

    double plain = 0D;
    for (int i = 0; i < 4; i++) {
      plain = bench.kit.hit(bench.player, foe, 4D, false).damage();
    }

    assertThat(bench.kit.hit(bench.player, foe, 4D, false).damage()).isGreaterThan(plain);
  }

  @Test
  void outsideADuelNothingIsPierced() {
    bench.ability("swords", "discovery", AbilitySlot.THIRD, 3);
    DuelBenches.duelist(bench, 1);
    DuelMob foe = armored(2.5D);
    armored(-2.5D);

    double first = bench.kit.hit(bench.player, foe, 4D, false).damage();
    bench.kit.hit(bench.player, foe, 4D, false);

    assertThat(bench.kit.hit(bench.player, foe, 4D, false).damage()).isEqualTo(first);
  }

  private DuelMob armored(double x) {
    DuelMob foe = DuelMob.monster(bench.world, x, 0.5D);
    foe.setAttributeBase(Attributes.ARMOR, 10D);
    return foe;
  }
}
