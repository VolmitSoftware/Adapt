package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Ranged, third ability: Felling Blow slams a levitating mob into the ground. */
class FellingBlowTest {
  private static final Id LEVITATION = Id.minecraft("levitation");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillRanged.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = axes.bench.world.add(new Struck(new Loc(axes.bench.world, 0.5D, 63D, 2.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.addEffect(EffectInstance.of(LEVITATION, 100, 0));
    zombie.setOnGround(false);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHitEndsTheLevitationAndTheLandingHurts() {
    axes.bench.ability("axes", "ranged", AbilitySlot.THIRD, 1);

    strike();
    assertThat(zombie.hasEffect(LEVITATION)).isFalse();
    zombie.setOnGround(true);
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isEqualTo(3D);
  }

  @Test
  void theTopLevelSlamsHarder() {
    axes.bench.ability("axes", "ranged", AbilitySlot.THIRD, 3);

    strike();
    zombie.setOnGround(true);
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isEqualTo(7D);
  }

  @Test
  void aGroundedMobIsNotSlammed() {
    axes.bench.ability("axes", "ranged", AbilitySlot.THIRD, 3);
    zombie.removeEffect(LEVITATION);
    zombie.setOnGround(true);

    strike();
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isZero();
  }

  /** The axe hit, which leaves the mob in its hurt-immunity window as the game does. */
  private void strike() {
    axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    zombie.setNoDamageTicks(zombie.maxNoDamageTicks());
  }

  /** A zombie that shrugs off damage in the first half of its hurt-immunity window, as the game does. */
  private static final class Struck extends FakeLiving {
    Struck(Loc at) {
      super(Id.minecraft("zombie"), at);
    }

    @Override
    public void damage(double amount, EntityRef source) {
      if (noDamageTicks() <= maxNoDamageTicks() / 2) {
        super.damage(amount, source);
      }
    }
  }
}
