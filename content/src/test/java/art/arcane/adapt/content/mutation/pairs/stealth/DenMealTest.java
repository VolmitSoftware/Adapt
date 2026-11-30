package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Taming, third ability: Den Meal heals your pets on crouched kills. */
class DenMealTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCrouchedKillHealsANearbyPetByTwoAtTheFirstLevel() {
    bench.ability("stealth", "taming", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "taming", AbilitySlot.THIRD, DenMeal.class)).isNotNull();
    FakeLiving pet = pet(4.5D, 10D);
    bench.player.setSneaking(true);

    PairTests.kill(bench);

    assertThat(pet.health()).isEqualTo(12D);
  }

  @Test
  void theTopLevelReachesFartherAndHealsMore() {
    bench.ability("stealth", "taming", AbilitySlot.THIRD, 3);
    FakeLiving pet = pet(14.5D, 10D);
    bench.player.setSneaking(true);

    PairTests.kill(bench);

    assertThat(pet.health()).isEqualTo(14D);
  }

  @Test
  void aStrangersPetOrAStandingKillIsLeftAlone() {
    bench.ability("stealth", "taming", AbilitySlot.THIRD, 3);
    FakeLiving pet = pet(4.5D, 10D);
    PairTests.kill(bench);
    assertThat(pet.health()).as("standing").isEqualTo(10D);

    pet.setTameOwner(java.util.UUID.randomUUID());
    bench.player.setSneaking(true);
    PairTests.kill(bench);
    assertThat(pet.health()).as("not ours").isEqualTo(10D);
  }

  private FakeLiving pet(double x, double health) {
    FakeLiving pet = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    pet.setTameOwner(bench.player.uuid());
    pet.setHealth(health);
    return pet;
  }
}
