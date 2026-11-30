package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Swords, first ability: pet bites carry Hamstring and Executioner's Edge. */
class BladePackTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillSwords.class, "swords", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aBiteOnAFleeingTargetSlowsIt() {
    pets.learn(1);
    pets.original("swords", SwordsHamstring.class, 1);
    PetMob cow = pets.animal("cow", 3.5D, 0.5D);
    cow.setVelocity(new Vec3(0.3D, 0D, 0D));

    pets.bite(pets.wolf(1.5D, 0.5D), cow, 2D);

    assertThat(cow.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void aBiteOnAWoundedTargetHitsHarderAtTheTopLevel() {
    pets.learn(3);
    pets.upgrade("swords", DuelistsVerdict.class, 1);
    PetMob cow = pets.animal("cow", 3.5D, 0.5D);
    cow.setHealth(4D);

    assertThat(pets.bite(pets.wolf(1.5D, 0.5D), cow, 2D).damage()).isCloseTo(2.8D, within(1.0E-9D));
  }

  @Test
  void withoutTheAbilityBitesStayPlain() {
    pets.mutateOnly();
    PetMob cow = pets.animal("cow", 3.5D, 0.5D);
    cow.setHealth(4D);
    cow.setVelocity(new Vec3(0.3D, 0D, 0D));

    assertThat(pets.bite(pets.wolf(1.5D, 0.5D), cow, 2D).damage()).isEqualTo(2D);
    assertThat(cow.hasEffect(Id.minecraft("slowness"))).isFalse();
  }
}
