package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Taming, second ability: Shared Supper heals your pets when you eat. */
class SharedSupperTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillTaming.class));
    bench.player.setFoodLevel(10);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMealHealsANearbyPetForHalfOfTheFood() {
    learn(1);
    HerbalismG3Mob wolf = HerbalismG3Mob.pet(bench.platform, bench.player, 3.5D, 0.5D);
    wolf.setHealth(10D);

    HerbalismG3Tests.eat(bench, "bread", 4);
    bench.advance(1);

    assertThat(wolf.health()).isEqualTo(12D);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelHealsTheFullMealAndReachesFurther() {
    learn(3);
    HerbalismG3Mob wolf = HerbalismG3Mob.pet(bench.platform, bench.player, 14.5D, 0.5D);
    wolf.setHealth(10D);

    HerbalismG3Tests.eat(bench, "bread", 4);
    bench.advance(1);

    assertThat(wolf.health()).isEqualTo(14D);
  }

  @Test
  void wildAnimalsAreNotHealed() {
    learn(3);
    HerbalismG3Mob cow = HerbalismG3Mob.animal(bench.platform, Id.minecraft("cow"), 3.5D, 0.5D);
    cow.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    cow.setHealth(10D);

    HerbalismG3Tests.eat(bench, "bread", 4);
    bench.advance(1);

    assertThat(cow.health()).isEqualTo(10D);
  }

  @Test
  void theThreeNearestHurtPetsGetOneMorselFlightEach() {
    learn(3);
    List<HerbalismG3Mob> pets = List.of(HerbalismG3Mob.pet(bench.platform, bench.player, 2.5D, 0.5D),
        HerbalismG3Mob.pet(bench.platform, bench.player, 4.5D, 0.5D),
        HerbalismG3Mob.pet(bench.platform, bench.player, 6.5D, 0.5D),
        HerbalismG3Mob.pet(bench.platform, bench.player, 12.5D, 0.5D));
    for (HerbalismG3Mob pet : pets) {
      pet.setHealth(10D);
    }

    try (HerbalismFlightLog flights = new HerbalismFlightLog()) {
      HerbalismG3Tests.eat(bench, "bread", 4);

      assertThat(flights.all()).hasSize(3).allSatisfy((HerbalismFlightLog.Flight flight) -> {
        assertThat(flight.item().type()).isEqualTo(Id.minecraft("bread"));
        assertThat(flight.spec().end()).isEqualTo(FlyInSpec.FlightEnd.MOUTH);
      });
      assertThat(flights.all()).extracting(HerbalismFlightLog.Flight::target)
          .containsExactly(pets.get(0), pets.get(1), pets.get(2));
    }
  }

  @Test
  void flightTravelGrowsWithDistanceBetween8And16() {
    assertThat(SharedSupper.travelTicks(1D)).isEqualTo(8);
    assertThat(SharedSupper.travelTicks(5D)).isEqualTo(9);
    assertThat(SharedSupper.travelTicks(10D)).isEqualTo(12);
    assertThat(SharedSupper.travelTicks(30D)).isEqualTo(16);
  }

  @Test
  void noLineIsSentAndTheHeartWaitsForTheMorsel() {
    learn(1);
    HerbalismG3Mob wolf = HerbalismG3Mob.pet(bench.platform, bench.player, 3.5D, 0.5D);
    wolf.setHealth(10D);

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      bench.adapt.post(new PlayerItemConsumeEvent(bench.player, new FakeItem(Id.minecraft("bread"), 1), Hand.MAIN_HAND,
          null));
      bench.player.setFoodLevel(14);
      bench.advance(2);
      assertThat(wolf.health()).isEqualTo(12D);
      assertThat(spy.sent("supper_heal")).isFalse();

      bench.advance(SharedSupper.travelTicks(3D));
      assertThat(spy.named("supper_heal")).hasSize(1);
      assertThat(spy.all()).extracting(HerbalismCueSpy.Sent::name).noneMatch((String name) -> name.contains("line"));
    }
  }

  @Test
  void aPetThatDiesInFlightGetsNoHeart() {
    learn(1);
    HerbalismG3Mob wolf = HerbalismG3Mob.pet(bench.platform, bench.player, 3.5D, 0.5D);
    wolf.setHealth(10D);

    try (HerbalismCueSpy spy = new HerbalismCueSpy()) {
      bench.adapt.post(new PlayerItemConsumeEvent(bench.player, new FakeItem(Id.minecraft("bread"), 1), Hand.MAIN_HAND,
          null));
      bench.player.setFoodLevel(14);
      bench.advance(2);
      wolf.remove();
      bench.advance(20);

      assertThat(spy.sent("supper_heal")).isFalse();
    }
  }

  private void learn(int level) {
    bench.ability("herbalism", "taming", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "taming", AbilitySlot.SECOND, SharedSupper.class)).isNotNull();
  }
}
