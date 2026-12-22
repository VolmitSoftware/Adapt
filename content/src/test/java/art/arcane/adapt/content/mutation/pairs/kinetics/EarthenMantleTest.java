package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.mutation.engine.MutationEngine;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Excavation, third ability: Earthen Mantle turns carried earth into capped Absorption on a smash. */
class EarthenMantleTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final int MANTLE_TICKS = 200;

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "excavation", SkillExcavation.class);
    k.holdMace();
    zombie = k.zombie(1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSmashGivesTwoHeartsAndSpendsFourEarthAtLevelOne() {
    k.learn(AbilitySlot.THIRD, 1, EarthenMantle.class);
    earth(10);

    k.smash(zombie, 4F);

    assertThat(k.bench.player.absorption()).isCloseTo(4D, within(1.0E-9D));
    assertThat(earthLeft()).isEqualTo(6);
  }

  @Test
  void levelThreeGivesFourHearts() {
    k.learn(AbilitySlot.THIRD, 3, EarthenMantle.class);
    earth(10);

    k.smash(zombie, 4F);

    assertThat(k.bench.player.absorption()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void withoutEarthNothingHappens() {
    EarthenMantle ability = k.learn(AbilitySlot.THIRD, 1, EarthenMantle.class);

    k.smash(zombie, 4F);

    assertThat(k.bench.player.absorption()).isZero();
    assertThat(k.bench.ready(ability)).isTrue();
  }

  @Test
  void absorptionAlreadyAtTheCapIsLeftAloneAndCostsNothing() {
    k.learn(AbilitySlot.THIRD, 1, EarthenMantle.class);
    earth(10);
    k.bench.player.setAbsorption(6D);

    k.smash(zombie, 4F);

    assertThat(k.bench.player.absorption()).isCloseTo(6D, within(1.0E-9D));
    assertThat(earthLeft()).isEqualTo(10);
  }

  @Test
  void aRepeatedSmashTopsUpToTheCapAndNeverStacks() {
    k.learn(AbilitySlot.THIRD, 1, EarthenMantle.class);
    earth(12);
    k.smash(zombie, 4F);
    k.bench.player.setAbsorption(1D);
    readyAgain();

    k.smash(zombie, 4F);

    assertThat(k.bench.player.absorption()).isCloseTo(4D, within(1.0E-9D));
    assertThat(earthLeft()).isEqualTo(4);
  }

  @Test
  void theCooldownHoldsTheNextMantle() {
    EarthenMantle ability = k.learn(AbilitySlot.THIRD, 1, EarthenMantle.class);
    earth(12);
    k.smash(zombie, 4F);
    k.bench.player.setAbsorption(0D);

    k.smash(zombie, 4F);

    assertThat(k.bench.ready(ability)).isFalse();
    assertThat(k.bench.player.absorption()).isZero();
    assertThat(earthLeft()).isEqualTo(8);
  }

  @Test
  void expiryTakesAwayOnlyWhatTheMantleAdded() {
    k.learn(AbilitySlot.THIRD, 2, EarthenMantle.class);
    earth(10);
    k.bench.player.setAbsorption(2D);

    k.smash(zombie, 4F);
    assertThat(k.bench.player.absorption()).isCloseTo(6D, within(1.0E-9D));
    k.bench.player.setAbsorption(5D);
    k.bench.advance(MANTLE_TICKS + 1);

    assertThat(k.bench.player.absorption()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void quittingTakesTheMantleAway() {
    k.learn(AbilitySlot.THIRD, 1, EarthenMantle.class);
    earth(10);
    k.bench.player.setAbsorption(1D);
    k.smash(zombie, 4F);

    k.bench.adapt.post(new PlayerQuitEvent(k.bench.player));

    assertThat(k.bench.player.absorption()).isCloseTo(1D, within(1.0E-9D));
  }

  private void earth(int count) {
    k.bench.player.inventory().setItem(20, new FakeItem(DIRT, count));
  }

  private int earthLeft() {
    return k.bench.player.inventory().item(20) == null || k.bench.player.inventory().item(20).isEmpty()
        ? 0 : k.bench.player.inventory().item(20).amount();
  }

  /** Clears the engine's cooldowns, as if the cooldown had run out. */
  private void readyAgain() {
    try {
      MutationEngine engine = k.bench.registry.getMutationEngine();
      Field field = MutationEngine.class.getDeclaredField("readyAt");
      field.setAccessible(true);
      ((Map<?, ?>) field.get(engine)).clear();
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }
}
