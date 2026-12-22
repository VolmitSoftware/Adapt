package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Stealth, third ability: the intercepting pet bursts into smoke. */
class CoveringSmokeTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillStealth.class, "stealth", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void theCoverShakesFurOffThePet() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("stealth", PhantomDecoy.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      pets.intercept(skeleton);

      TamingCueSpy.Sent cover = cues.named("smoke_cover").getFirst();
      assertThat(cover.entity()).isEqualTo(wolf);
      assertThat(cover.args().id("species", null)).isEqualTo(Id.minecraft("wolf"));
      assertThat(cover.args().number("height", 0D)).isEqualTo(wolf.height());
    }
  }

  @Test
  void anInterceptHidesYou() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.upgrade("stealth", PhantomDecoy.class, 1);
    pets.wolf(1.5D, 0.5D);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);
    skeleton.setTarget(pets.player);

    pets.intercept(skeleton);

    assertThat(pets.player.effect(Id.minecraft("invisibility")).durationTicks()).isEqualTo(40);
    assertThat(skeleton.target()).isNull();
  }

  @Test
  void withoutBloodBondNothingHides() {
    pets.learn(3);
    pets.wolf(1.5D, 0.5D);

    pets.intercept(pets.enemy("skeleton", 8.5D, 0.5D));

    assertThat(pets.player.hasEffect(Id.minecraft("invisibility"))).isFalse();
  }
}
