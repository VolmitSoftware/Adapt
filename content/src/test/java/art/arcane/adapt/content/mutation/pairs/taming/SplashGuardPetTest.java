package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Brewing, third ability: a pet takes a harmful splash for you. */
class SplashGuardPetTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBrewing.class, "brewing", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aNearPetTakesTheSplashForYouCutShort() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    PotionSplashEvent e = splash(wolf);

    assertThat(e.isCancelled()).isTrue();
    assertThat(pets.player.hasEffect(Id.minecraft("poison"))).isFalse();
    assertThat(wolf.effect(Id.minecraft("poison")).durationTicks()).isEqualTo(100);
  }

  @Test
  void theTopLevelSparesThePetFully() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    splash(wolf);

    assertThat(wolf.hasEffect(Id.minecraft("poison"))).isFalse();
  }

  @Test
  void aFarPetCannotHelp() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob wolf = pets.wolf(7.5D, 0.5D);

    assertThat(splash(wolf).isCancelled()).isFalse();
  }

  private PotionSplashEvent splash(PetMob wolf) {
    pets.bench.platform.host().effect(Id.minecraft("poison"), EffectCategory.HARMFUL, false);
    FakeProjectile potion = pets.bench.world.add(new FakeProjectile(Id.minecraft("splash_potion"), new Loc(pets.bench.world, 0.5D, 62D, 0.5D)));
    potion.setShooter(pets.enemy("witch", 6.5D, 0.5D));
    return pets.bench.adapt.post(new PotionSplashEvent(potion, FakeItem.of("splash_potion"),
        List.of(EffectInstance.of(Id.minecraft("poison"), 200, 0)), Map.<LivingRef, Double>of(pets.player, 1D)));
  }
}
