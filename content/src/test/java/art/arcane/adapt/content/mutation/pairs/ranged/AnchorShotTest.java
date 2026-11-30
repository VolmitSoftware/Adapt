package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Rift, third ability: Anchor Shot lands arrows on endermen and holds them in place. */
class AnchorShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving enderman;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillRift.class));
    archery = new Archery(bench);
    enderman = bench.world.add(new FakeLiving(Id.minecraft("enderman"), new Loc(bench.world, 0.5D, SignatureBench.Y, 8.5D)));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowStrikesTheEndermanInsteadOfBeingDodged() {
    bench.ability("ranged", "rift", AbilitySlot.THIRD, 1);
    FakeProjectile arrow = archery.loose();

    ProjectileHitEvent hit = strike(arrow);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(arrow.isValid()).isFalse();
    assertThat(enderman.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void anAnchoredEndermanIsPulledBackWhenItTeleports() {
    bench.ability("ranged", "rift", AbilitySlot.THIRD, 1);
    AnchorShot anchor = bench.handler("ranged", "rift", AbilitySlot.THIRD, AnchorShot.class);
    strike(archery.loose());

    enderman.moveTo(enderman.location().add(20D, 0D, 0D));
    anchor.onTick();
    bench.advance(1);

    assertThat(enderman.location().blockX()).isZero();
  }

  @Test
  void otherMobsAreLeftToTheArrow() {
    bench.ability("ranged", "rift", AbilitySlot.THIRD, 3);
    FakeLiving zombie = bench.world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, 0.5D, SignatureBench.Y, 4.5D)));
    FakeProjectile arrow = archery.loose();

    ProjectileHitEvent hit = bench.adapt.post(new ProjectileHitEvent(arrow, zombie, null, null));

    assertThat(hit.isCancelled()).isFalse();
    assertThat(arrow.isValid()).isTrue();
  }

  private ProjectileHitEvent strike(FakeProjectile arrow) {
    return bench.adapt.post(new ProjectileHitEvent(arrow, enderman, null, null));
  }
}
