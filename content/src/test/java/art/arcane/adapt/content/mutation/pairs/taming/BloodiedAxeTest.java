package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Axes, second ability: axe hits on what the pack is biting heal the pack. */
class BloodiedAxeTest {
  private static final double SWING = 8D;
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private PetBench pets;
  private Clock clock;
  private SunderingCleave cleave;
  private PetMob prey;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAxes.class, "axes", AbilitySlot.SECOND);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(pets.bench.adapt.core(), "systemClock", clock);
    pets.player.holding(FakeItem.tool("iron_axe", 250));
    prey = pets.enemy("zombie", 0.5D, 2.5D);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private void learn(int level) {
    pets.learn(level);
    cleave = pets.upgrade("axes", SunderingCleave.class, 1);
    pets.upgrade("taming", Alpha.class, 1);
  }

  private PetMob hurtWolf(double x, double health) {
    PetMob wolf = pets.wolf(x, 1.5D);
    wolf.setHealth(health);
    return wolf;
  }

  private double swing() {
    double dealt = pets.bench.kit.hit(pets.player, prey, SWING, false).damage();
    pets.bench.advance(2);
    return dealt;
  }

  @Test
  void aSwingOnWhatAPetBitHealsThatPetAtLevelOne() {
    learn(1);
    PetMob wolf = hurtWolf(1.5D, 10D);
    pets.bite(wolf, prey, 2D);

    double dealt = swing();

    assertThat(wolf.health()).isCloseTo(10D + (dealt * 0.25D), within(1.0E-9D));
  }

  @Test
  void theHealIsSplitAndCappedAtMissingHealth() {
    learn(3);
    PetMob nearlyWhole = hurtWolf(1.5D, 19.5D);
    PetMob hurt = hurtWolf(-0.5D, 6D);
    pets.bite(nearlyWhole, prey, 2D);
    pets.bite(hurt, prey, 2D);

    double dealt = swing();

    assertThat(nearlyWhole.health()).isCloseTo(20D, within(1.0E-9D));
    assertThat(hurt.health()).isCloseTo(6D + (dealt * 0.45D / 2D), within(1.0E-9D));
  }

  @Test
  void onlyPetsThatBitInsideTheWindowHeal() {
    learn(1);
    PetMob early = hurtWolf(1.5D, 10D);
    PetMob idle = hurtWolf(-0.5D, 10D);
    pets.bite(early, prey, 2D);
    clock.advance(4_100L);

    swing();

    assertThat(early.health()).as("bit more than 4 s ago").isEqualTo(10D);
    assertThat(idle.health()).as("never bit").isEqualTo(10D);
  }

  @Test
  void aFarmedTargetHealsNothing() {
    learn(3);
    MobOrigin.record(prey, CreatureSpawnEvent.Reason.SPAWNER);
    PetMob wolf = hurtWolf(1.5D, 10D);
    pets.bite(wolf, prey, 2D);

    swing();

    assertThat(wolf.health()).isEqualTo(10D);
  }

  @Test
  void withoutTheAbilityNothingHeals() {
    pets.mutateOnly();
    cleave = pets.upgrade("axes", SunderingCleave.class, 1);
    pets.upgrade("taming", Alpha.class, 1);
    PetMob wolf = hurtWolf(1.5D, 10D);
    pets.bite(wolf, prey, 2D);

    swing();

    assertThat(wolf.health()).isEqualTo(10D);
  }

  @Test
  void theTargetKeepsItsShredWhileThePackFights() {
    learn(1);
    PetMob wolf = hurtWolf(1.5D, 10D);
    pets.bite(wolf, prey, 2D);

    swing();

    assertThat(cleave.stacks(pets.player, prey)).isPositive();
  }

  @Test
  void aCleaveArcThatLandsRefreshesBattleBondOnNearbyPets() {
    learn(1);
    pets.enemy("zombie", 1.5D, 3.0D);
    PetMob near = pets.wolf(-3.5D, 0.5D);
    PetMob far = pets.wolf(-12.5D, 0.5D);

    swing();

    assertThat(near.hasEffect(SPEED)).isTrue();
    assertThat(far.hasEffect(SPEED)).isFalse();
  }

  @Test
  void aSwingWithNoArcTargetBondsNoOne() {
    learn(1);
    PetMob near = pets.wolf(-3.5D, 0.5D);

    swing();

    assertThat(near.hasEffect(SPEED)).isFalse();
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
