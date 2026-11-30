package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Ranged, second ability: Pinning Hook slows hooked mobs. */
class PinningHookTest {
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
  void aHookedMobIsSlowedAndStaysSlowAfterRelease() {
    sea.ability(AbilitySlot.SECOND, 1, PinningHook.class);
    FakeLiving zombie = sea.zombie(3D);
    FakeProjectile hook = sea.bobber(3.5D, SignatureBench.Y, 0.5D, 10);

    sea.bench.adapt.post(new ProjectileHitEvent(hook, zombie, null, null));
    hook.remove();
    sea.bench.advance(10);

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(40);
  }

  @Test
  void withoutTheAbilityTheHookDoesNotSlow() {
    sea.mutateOnly();
    FakeLiving zombie = sea.zombie(3D);

    sea.bench.adapt.post(new ProjectileHitEvent(sea.bobber(3.5D, SignatureBench.Y, 0.5D, 10), zombie, null, null));

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }
}
