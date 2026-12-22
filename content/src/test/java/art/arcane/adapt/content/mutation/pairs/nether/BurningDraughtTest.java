package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BurningDraughtTest {
  private static final Id STRENGTH = Id.minecraft("strength");

  @TempDir
  Path data;

  private NetherBench nether;
  private FakeLiving opponent;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillBrewing.class, "brewing");
    opponent = nether.zombie(40D, 0.5D);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void drinkingInAFightBurstsHostileCreaturesAroundYou() {
    nether.learn(AbilitySlot.THIRD, 1, BurningDraught.class);
    FakeLiving zombie = nether.zombie(2D, 0.5D);
    fight();

    drink(potion());

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(zombie.velocity().x()).isGreaterThan(0D);
    assertThat(NetherBurn.state(zombie)).isNotNull();
    nether.bench.advance(60);
    assertThat(zombie.damageTaken()).isGreaterThan(4D);
  }

  @Test
  void drinkingWithNoFightDoesNothing() {
    nether.learn(AbilitySlot.THIRD, 1, BurningDraught.class);
    FakeLiving zombie = nether.zombie(2D, 0.5D);

    drink(potion());

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aDrinkAfterTheWindowDoesNothing() {
    nether.learn(AbilitySlot.THIRD, 1, BurningDraught.class);
    FakeLiving zombie = nether.zombie(2D, 0.5D);
    fight();
    nether.bench.advance(1);
    nether.learn(AbilitySlot.THIRD, 1, BurningDraught.class).getConfig().combatWindowMillis = 0L;

    drink(potion());

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aSecondDrinkInsideTheCooldownDoesNothing() {
    nether.learn(AbilitySlot.THIRD, 1, BurningDraught.class);
    FakeLiving zombie = nether.zombie(2D, 0.5D);
    fight();

    drink(potion());
    double first = zombie.damageTaken();
    drink(potion());

    assertThat(first).isCloseTo(4D, within(1.0E-9D));
    assertThat(zombie.damageTaken()).isCloseTo(first, within(1.0E-9D));
  }

  @Test
  void theTopLevelReachesFartherAndHitsHarder() {
    nether.learn(AbilitySlot.THIRD, 3, BurningDraught.class);
    FakeLiving near = nether.zombie(5.5D, 0.5D);
    fight();

    drink(potion());

    assertThat(near.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aCreatureBeyondTheRadiusIsLeftAlone() {
    nether.learn(AbilitySlot.THIRD, 1, BurningDraught.class);
    FakeLiving far = nether.zombie(5.5D, 0.5D);
    fight();

    drink(potion());

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void aPlayerInTheRingIsThrownBackWithoutDamageOrSear() {
    nether.learn(AbilitySlot.THIRD, 1, BurningDraught.class);
    FakePlayer rival = nether.bench.platform.player("Rival", 2.5D, 61D, 0.5D);
    fight();

    drink(potion());
    nether.bench.advance(60);

    assertThat(rival.velocity().x()).isGreaterThan(0D);
    assertThat(rival.damageTaken()).isZero();
    assertThat(NetherBurn.state(rival)).isNull();
  }

  @Test
  void aPlainWaterBottleDoesNotBurst() {
    nether.learn(AbilitySlot.THIRD, 1, BurningDraught.class);
    FakeLiving zombie = nether.zombie(2D, 0.5D);
    fight();

    drink(FakeItem.of("potion"));

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aPlayerWithoutTheMutationDrinksPlainly() {
    nether.mutateOnly();
    FakeLiving zombie = nether.zombie(2D, 0.5D);
    fight();

    drink(potion());

    assertThat(zombie.damageTaken()).isZero();
  }

  private void fight() {
    nether.bench.kit.hit(nether.bench.player, opponent, 1D, false);
  }

  private void drink(FakeItem item) {
    nether.bench.player.holding(item);
    nether.bench.adapt.post(new PlayerItemConsumeEvent(nether.bench.player, item, Hand.MAIN_HAND, null));
  }

  private static FakeItem potion() {
    FakeItem flask = FakeItem.of("potion");
    flask.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(STRENGTH, 600, 0))));
    return flask;
  }
}
