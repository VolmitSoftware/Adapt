package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.fx.SpeciesSounds.Voice;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pets and mounts sound like their own species, and nothing falls back to a horse. */
class SpeciesSoundsTest {
  private static final List<Id> SPECIES = List.of("horse", "donkey", "mule", "skeleton_horse", "zombie_horse", "camel",
      "llama", "trader_llama", "pig", "strider", "wolf", "cat", "parrot").stream().map(Id::minecraft).toList();

  @Test
  void theHorseFamilySaddlesAndJumpsLikeAHorse() {
    for (String horse : List.of("horse", "donkey", "mule", "skeleton_horse", "zombie_horse")) {
      assertThat(SpeciesSounds.of(Id.minecraft(horse), Voice.SADDLE)).contains(Id.minecraft("entity.horse.saddle"));
      assertThat(SpeciesSounds.of(Id.minecraft(horse), Voice.JUMP)).contains(Id.minecraft("entity.horse.jump"));
    }
  }

  @Test
  void otherMountsUseTheirOwnSaddleAndStep() {
    assertThat(SpeciesSounds.of(Id.minecraft("camel"), Voice.SADDLE)).contains(Id.minecraft("entity.camel.saddle"));
    assertThat(SpeciesSounds.of(Id.minecraft("pig"), Voice.SADDLE)).contains(Id.minecraft("entity.pig.saddle"));
    assertThat(SpeciesSounds.of(Id.minecraft("strider"), Voice.STEP)).contains(Id.minecraft("entity.strider.step"));
    assertThat(SpeciesSounds.of(Id.minecraft("trader_llama"), Voice.STEP)).contains(Id.minecraft("entity.llama.step"));
    assertThat(SpeciesSounds.of(Id.minecraft("llama"), Voice.SADDLE)).isEmpty();
  }

  @Test
  void petsGrowlOrHissWhenAngry() {
    assertThat(SpeciesSounds.of(Id.minecraft("wolf"), Voice.ANGRY)).contains(Id.minecraft("entity.wolf.growl"));
    assertThat(SpeciesSounds.of(Id.minecraft("cat"), Voice.ANGRY)).contains(Id.minecraft("entity.cat.hiss"));
    assertThat(SpeciesSounds.of(Id.minecraft("parrot"), Voice.ANGRY)).isEmpty();
  }

  @Test
  void everyKnownSpeciesHasAnAmbientAndAHurt() {
    for (Id species : SPECIES) {
      assertThat(SpeciesSounds.of(species, Voice.AMBIENT)).as(species + " ambient").isPresent();
      assertThat(SpeciesSounds.of(species, Voice.HURT)).as(species + " hurt").isPresent();
    }
  }

  @Test
  void anUnknownOrMissingSpeciesHasNoSound() {
    assertThat(SpeciesSounds.of(Id.minecraft("zombie"), Voice.AMBIENT)).isEmpty();
    assertThat(SpeciesSounds.of(null, Voice.HURT)).isEmpty();
  }

  @Test
  void noVoiceOfANonHorseIsAHorseSound() {
    for (Id species : SPECIES) {
      if (species.path().contains("horse") || species.path().equals("donkey") || species.path().equals("mule")) {
        continue;
      }
      for (Voice voice : Voice.values()) {
        SpeciesSounds.of(species, voice).ifPresent((Id sound) ->
            assertThat(sound.path()).as(species + " " + voice).doesNotStartWith("entity.horse."));
      }
    }
  }
}
