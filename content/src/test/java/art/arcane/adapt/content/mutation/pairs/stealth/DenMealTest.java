package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.Id;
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
  void aCrouchedKillHealsANearbyPetByFourAtTheFirstLevel() {
    bench.ability("stealth", "taming", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "taming", AbilitySlot.THIRD, DenMeal.class)).isNotNull();
    FakeLiving pet = pet(4.5D, 10D);
    bench.player.setSneaking(true);

    PairTests.kill(bench);

    assertThat(pet.health()).isEqualTo(14D);
  }

  @Test
  void theTopLevelReachesFartherAndHealsMore() {
    bench.ability("stealth", "taming", AbilitySlot.THIRD, 3);
    FakeLiving pet = pet(14.5D, 10D);
    bench.player.setSneaking(true);

    PairTests.kill(bench);

    assertThat(pet.health()).isEqualTo(18D);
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

  @Test
  void oneOwnerOnlyMealListsEveryHealedPetAndSkipsTheWhole() {
    bench.ability("stealth", "taming", AbilitySlot.THIRD, 3);
    FakeLiving hurt = pet(4.5D, 10D);
    pet(5.5D, 20D);
    bench.player.setSneaking(true);
    List<AdaptEffectEvent> meals = StealthCueLog.cues(bench, "den_meal");

    PairTests.kill(bench);

    assertThat(meals).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.type()).isEqualTo(AdaptEffectEvent.Type.ATTACH);
      assertThat(event.entity()).isSameAs(bench.player);
      assertThat(event.args().integer("count", 0)).isEqualTo(1);
      assertThat(event.args().entity("p0", null)).isEqualTo(hurt.uuid());
      assertThat(event.args().number("h0", 0D)).isEqualTo(hurt.height());
      assertThat(event.args().number("w0", 0D)).isEqualTo(hurt.width());
    });
  }

  @Test
  void aKillThatHealsNoPetSendsNoMeal() {
    bench.ability("stealth", "taming", AbilitySlot.THIRD, 3);
    pet(4.5D, 20D);
    bench.player.setSneaking(true);
    List<AdaptEffectEvent> meals = StealthCueLog.cues(bench, "den_meal");

    PairTests.kill(bench);

    assertThat(meals).isEmpty();
  }

  @Test
  void withoutCuesAtMostThreePetsAreHeardEating() {
    bench.ability("stealth", "taming", AbilitySlot.THIRD, 3);
    for (int index = 0; index < 5; index++) {
      pet(3.5D + index, 10D);
    }
    bench.player.setSneaking(true);

    PairTests.kill(bench);

    assertThat(bench.player.heardSounds().stream()
        .filter((Id sound) -> sound.equals(Id.minecraft("entity.generic.eat"))).count()).isEqualTo(3L);
  }
}
