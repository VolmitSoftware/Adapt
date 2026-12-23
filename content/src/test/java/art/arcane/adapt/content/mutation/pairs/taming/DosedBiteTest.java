package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Brewing, first ability: feed your pet a potion. */
class DosedBiteTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBrewing.class, "brewing", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aHarmfulDoseDripsUntilItsLastBite() {
    pets.learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      feed(wolf, "poison");

      List<TamingCueSpy.Sent> drips = cues.named("dosed_drip");
      assertThat(drips).hasSize(1);
      TamingCueSpy.Sent bite = cues.named("dosed_bite").getFirst();
      assertThat(bite.args().flag("harmful")).isTrue();
      assertThat(bite.args().entity("from", null)).isEqualTo(pets.player.uuid());
      PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
      for (int bites = 0; bites < 6 && drips.getFirst().attach().active(); bites++) {
        pets.bite(wolf, zombie, 2D);
      }
      assertThat(drips.getFirst().attach().ends()).isEqualTo(1);
    }
  }

  @Test
  void aHelpfulDoseSendsNoDrip() {
    pets.learn(3);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      feed(wolf, "swiftness");

      assertThat(cues.named("dosed_drip")).isEmpty();
      assertThat(cues.named("dosed_bite")).hasSize(1);
    }
  }

  @Test
  void aHarmfulPotionRidesThePetsNextBites() {
    pets.learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    feed(wolf, "poison");
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);

    pets.bite(wolf, zombie, 2D);

    assertThat(zombie.hasEffect(Id.minecraft("poison"))).isTrue();
    assertThat(zombie.effect(Id.minecraft("poison")).particles()).as("others see which mob was dosed").isTrue();
    assertThat(pets.handler(DosedBite.class).dosedBites(wolf)).isEqualTo(1);
    assertThat(pets.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void aHelpfulPotionStaysOnThePet() {
    pets.learn(3);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    feed(wolf, "swiftness");

    assertThat(wolf.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(4800);
  }

  @Test
  void withoutTheAbilityThePotionIsKept() {
    pets.mutateOnly();
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    feed(wolf, "poison");

    assertThat(pets.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("potion"));
  }

  @Test
  void aDosedBiteRecordsYouAsTheOwnerOfItsEffect() {
    pets.learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    feed(wolf, "poison");
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);

    pets.bite(wolf, zombie, 2D);

    assertThat(EffectOwners.owner(zombie, Id.minecraft("poison"))).isEqualTo(pets.player.uuid());
  }

  private void feed(PetMob pet, String potion) {
    pets.bench.platform.host().potion(Id.minecraft("poison"), EffectInstance.of(Id.minecraft("poison"), 900, 0));
    pets.bench.platform.host().potion(Id.minecraft("swiftness"), EffectInstance.of(Id.minecraft("speed"), 3600, 0));
    pets.bench.platform.host().effect(Id.minecraft("poison"), EffectCategory.HARMFUL, false);
    pets.bench.platform.host().effect(Id.minecraft("speed"), EffectCategory.BENEFICIAL, false);
    FakeItem bottle = FakeItem.of("potion");
    bottle.setPotionContents(PotionContents.of(Id.minecraft(potion)));
    pets.player.holding(bottle);
    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, pet, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }
}
