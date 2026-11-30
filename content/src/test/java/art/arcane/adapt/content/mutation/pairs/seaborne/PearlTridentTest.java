package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Rift, second ability: Pearl Trident carries the thrower to the trident's landing. */
class PearlTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillRift.class, "rift");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aThrowFromWaterWithAPearlCarriesYouToTheLanding() {
    sea.ability(AbilitySlot.SECOND, 1, PearlTrident.class);
    sea.inWater(false);
    sea.bench.player.inventory().setOffHand(FakeItem.of("ender_pearl"));
    FakeProjectile trident = sea.throwTrident();
    FakeLiving zombie = sea.zombie(8D);

    sea.bench.adapt.post(new ProjectileHitEvent(trident, zombie, null, null));

    assertThat(sea.bench.player.location().x()).isEqualTo(zombie.location().x());
    assertThat(sea.bench.player.inventory().offHand().isEmpty()).isTrue();
  }

  @Test
  void theFirstLevelDoesNotWorkOnDryLand() {
    sea.ability(AbilitySlot.SECOND, 1, PearlTrident.class);
    sea.bench.player.inventory().setOffHand(FakeItem.of("ender_pearl"));
    FakeProjectile trident = sea.throwTrident();

    sea.bench.adapt.post(new ProjectileHitEvent(trident, sea.zombie(8D), null, null));

    assertThat(sea.bench.player.location().x()).isEqualTo(0.5D);
  }

  @Test
  void theSecondLevelWorksOnDryLand() {
    sea.ability(AbilitySlot.SECOND, 2, PearlTrident.class);
    sea.bench.player.inventory().setOffHand(FakeItem.of("ender_pearl"));
    FakeProjectile trident = sea.throwTrident();
    FakeLiving zombie = sea.zombie(8D);

    sea.bench.adapt.post(new ProjectileHitEvent(trident, zombie, null, null));

    assertThat(sea.bench.player.location().x()).isEqualTo(zombie.location().x());
  }
}
