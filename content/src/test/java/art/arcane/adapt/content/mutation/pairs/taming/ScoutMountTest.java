package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Discovery, third ability: your mount shares Trailblazer speed. */
class ScoutMountTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillDiscovery.class, "discovery", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void yourMountSharesYourTrailblazerSpeed() {
    pets.learn(1);
    pets.upgrade("discovery", ExplorersLuck.class, 1);
    PetMob horse = ride("horse");
    pets.player.addEffect(EffectInstance.of(Id.minecraft("speed"), 100, 1));

    assertThat(pets.handler(ScoutMount.class).share(pets.player, horse, 1)).isTrue();
    assertThat(horse.effect(Id.minecraft("speed")).amplifier()).isZero();
  }

  @Test
  void withoutASpeedRewardTheMountIsPlain() {
    pets.learn(3);
    PetMob horse = ride("horse");

    assertThat(pets.handler(ScoutMount.class).share(pets.player, horse, 3)).isFalse();
    assertThat(horse.hasEffect(Id.minecraft("speed"))).isFalse();
  }

  private PetMob ride(String type) {
    PetMob mount = pets.pet(type, 0.5D, 0.5D);
    mount.addPassenger(pets.player);
    return mount;
  }
}
