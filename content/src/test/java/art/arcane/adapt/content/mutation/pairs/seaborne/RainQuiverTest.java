package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Ranged, third ability: Rain Quiver recovers more arrows while wet. */
class RainQuiverTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillRanged.class, "ranged");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aSureRollReturnsAnArrow() {
    RainQuiver ability = sea.ability(AbilitySlot.THIRD, 1, RainQuiver.class);
    ability.getConfig().recoveryChance = 10D;
    sea.rain();

    FakeProjectile arrow = arrow();
    hit(arrow);
    hit(arrow);

    assertThat(sea.bench.count(Id.minecraft("arrow"))).isEqualTo(1);
    assertThat(arrow.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
  }

  @Test
  void aDryShotReturnsNothingExtra() {
    RainQuiver ability = sea.ability(AbilitySlot.THIRD, 3, RainQuiver.class);
    ability.getConfig().recoveryChance = 10D;

    hit();

    assertThat(sea.bench.player.inventory().contains(Id.minecraft("arrow"), 1)).isFalse();
  }

  @Test
  void anArrowThatCannotBePickedUpReturnsNothing() {
    RainQuiver ability = sea.ability(AbilitySlot.THIRD, 3, RainQuiver.class);
    ability.getConfig().recoveryChance = 10D;
    sea.rain();
    FakeProjectile arrow = arrow();
    arrow.setPickupRule(ArrowPickup.CREATIVE_ONLY);

    hit(arrow);

    assertThat(sea.bench.player.inventory().contains(Id.minecraft("arrow"), 1)).isFalse();
  }

  @Test
  void aBouncedCopyReturnsNothing() {
    RainQuiver ability = sea.ability(AbilitySlot.THIRD, 3, RainQuiver.class);
    ability.getConfig().recoveryChance = 10D;
    sea.rain();
    FakeProjectile arrow = arrow();
    RangedProjectiles.markCopy(arrow);

    hit(arrow);

    assertThat(sea.bench.player.inventory().contains(Id.minecraft("arrow"), 1)).isFalse();
  }

  private void hit() {
    hit(arrow());
  }

  private FakeProjectile arrow() {
    FakeProjectile arrow = sea.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(sea.bench.world, 2.5D, SignatureBench.Y + 1D, 0.5D)));
    arrow.setShooter(sea.bench.player);
    return arrow;
  }

  private void hit(FakeProjectile arrow) {
    sea.bench.adapt.post(new ProjectileHitEvent(arrow, sea.zombie(2D), null, null));
  }
}
