package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Featherweight;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.support.PlatformSupport;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.TestPlatform;
import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Kinetics, first ability: pets bounce and pounce. */
class BouncingPackTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillKinetics.class, "kinetics", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void itIsLeftOutWhereBouncinessIsMissing() {
    pets.learn(1);
    TestPlatform legacy = TestPlatform.builder(data.resolve("legacy")).build();
    legacy.host().runGame(FakeGameContent.v1_21_1());

    assertThat(PlatformSupport.check(pets.handler(BouncingPack.class).getPlatformNeeds(), legacy.host()).usable()).isFalse();
  }

  @Test
  void aPetsFallHurtsHalfAtTheFirstLevel() {
    pets.learn(1);
    pets.upgrade("kinetics", Featherweight.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    EntityDamageEvent fall = pets.bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.FALL, Id.minecraft("fall"), 6D, FinalDamage.IDENTITY));

    assertThat(fall.damage()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aPounceFromHighUpSmashes() {
    pets.learn(1);
    pets.upgrade("kinetics", Featherweight.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setFallDistance(4F);

    assertThat(pets.bite(wolf, pets.enemy("zombie", 2.5D, 0.5D), 4D).damage()).isCloseTo(8.8D, within(1.0E-9D));
  }

  @Test
  void aBiteFromTheGroundIsPlain() {
    pets.learn(3);
    pets.upgrade("kinetics", Featherweight.class, 1);

    assertThat(pets.bite(pets.wolf(1.5D, 0.5D), pets.enemy("zombie", 2.5D, 0.5D), 4D).damage()).isEqualTo(4D);
  }
}
