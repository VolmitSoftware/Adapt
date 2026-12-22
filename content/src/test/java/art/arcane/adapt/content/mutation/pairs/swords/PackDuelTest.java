package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTaming;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Taming, second ability: Pack Duel leaves pet-engaged foes out of the duel count. */
class PackDuelTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFoeFightingYourPetLeavesTheDuelStandingAtTheFirstLevel() {
    bench.ability("swords", "taming", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("swords", "taming", AbilitySlot.SECOND, PackDuel.class)).isNotNull();
    DuelBenches.duelist(bench, 1);
    DuelMob mine = DuelMob.monster(bench.world, 2.5D, 0.5D);
    DuelMob busy = DuelMob.monster(bench.world, 4.5D, 0.5D);
    busy.setTarget(DuelMob.ally(bench.world, bench.player.uuid(), false, 3.5D, 2.5D));

    double dealt = bench.kit.hit(bench.player, mine, 10D, false).damage();

    assertThat(dealt).isCloseTo(12.5D, within(1.0E-6D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aFoeFightingNoPetStillBreaksTheDuel() {
    bench.ability("swords", "taming", AbilitySlot.SECOND, 3);
    DuelBenches.duelist(bench, 1);
    DuelMob mine = DuelMob.monster(bench.world, 2.5D, 0.5D);
    DuelMob.monster(bench.world, 4.5D, 0.5D);

    assertThat(bench.kit.hit(bench.player, mine, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void aPetFurtherOffCountsOnlyAtHigherLevels() {
    bench.ability("swords", "taming", AbilitySlot.SECOND, 1);
    DuelBenches.duelist(bench, 1);
    DuelMob mine = DuelMob.monster(bench.world, 2.5D, 0.5D);
    DuelMob busy = DuelMob.monster(bench.world, 4.5D, 0.5D);
    busy.setTarget(DuelMob.ally(bench.world, bench.player.uuid(), false, 10.5D, 0.5D));

    assertThat(bench.kit.hit(bench.player, mine, 10D, false).damage()).isEqualTo(10D);

    bench.kit.learn("swords", "taming", AbilitySlot.SECOND, 2);
    assertThat(bench.kit.hit(bench.player, mine, 10D, false).damage()).isCloseTo(12.5D, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityAPetEngagedFoeStillBreaksTheDuel() {
    bench.kit.mutate("swords", "taming");
    DuelBenches.duelist(bench, 1);
    DuelMob mine = DuelMob.monster(bench.world, 2.5D, 0.5D);
    DuelMob busy = DuelMob.monster(bench.world, 4.5D, 0.5D);
    busy.setTarget(DuelMob.ally(bench.world, bench.player.uuid(), false, 3.5D, 2.5D));

    assertThat(bench.kit.hit(bench.player, mine, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void aNewlyHeldFoeShowsTheOwnerOneCollarAndARepeatShowsNothing() {
    bench.ability("swords", "taming", AbilitySlot.SECOND, 1);
    DuelBenches.duelist(bench, 1);
    DuelMob mine = DuelMob.monster(bench.world, 2.5D, 0.5D);
    DuelMob busy = DuelMob.monster(bench.world, 4.5D, 0.5D);
    DuelMob pet = DuelMob.ally(bench.world, bench.player.uuid(), false, 3.5D, 2.5D);
    busy.setTarget(pet);
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      bench.kit.hit(bench.player, mine, 10D, false);
      bench.kit.hit(bench.player, mine, 10D, false);

      assertThat(spy.named("excluded_foe")).isEmpty();
      List<SwordsCueSpy.Sent> sent = spy.named("pack_duel");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).entity()).isEqualTo(bench.player);
      assertThat(sent.get(0).args().entity("pet", null)).isEqualTo(pet.uuid());
      assertThat(sent.get(0).attach().ended()).isFalse();

      bench.advance(13);
      assertThat(sent.get(0).attach().ended()).isTrue();

      DuelMob second = DuelMob.monster(bench.world, -4.5D, 0.5D);
      second.setTarget(pet);
      bench.kit.hit(bench.player, mine, 10D, false);

      assertThat(spy.named("pack_duel")).hasSize(2);
    }
  }
}
