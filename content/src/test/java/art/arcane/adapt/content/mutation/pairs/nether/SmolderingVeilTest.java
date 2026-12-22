package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class SmolderingVeilTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillStealth.class, "stealth");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void sneakingInHeatReleasesSmokeBeforeYouTakeAHit() {
    nether.learn(AbilitySlot.FIRST, 3, SmolderingVeil.class);
    nether.bench.world.environment(Environment.NETHER, 0L);
    FakeLiving zombie = nether.zombie(2D, 0.5D);
    nether.bench.adapt.post(new PlayerToggleSneakEvent(nether.bench.player, true));
    assertThat(target(zombie).isCancelled()).isTrue();
  }

  @Test
  void burningLeavesACloudThatHidesYou() {
    nether.learn(AbilitySlot.FIRST, 1, SmolderingVeil.class);
    FakeLiving zombie = nether.zombie(2D, 0.5D);

    hurt(DamageCause.FIRE_TICK, "on_fire");

    assertThat(target(zombie).isCancelled()).isTrue();
  }

  @Test
  void mobsOutsideTheCloudStillSeeYou() {
    nether.learn(AbilitySlot.FIRST, 3, SmolderingVeil.class);
    FakeLiving zombie = nether.zombie(9D, 0.5D);

    hurt(DamageCause.FIRE_TICK, "on_fire");

    assertThat(target(zombie).isCancelled()).isFalse();
  }

  @Test
  void otherDamageLeavesNoCloud() {
    nether.learn(AbilitySlot.FIRST, 3, SmolderingVeil.class);
    FakeLiving zombie = nether.zombie(2D, 0.5D);

    hurt(DamageCause.FALL, "fall");

    assertThat(target(zombie).isCancelled()).isFalse();
  }

  private EntityTargetEvent target(FakeLiving mob) {
    return nether.bench.adapt.post(new EntityTargetEvent(mob, nether.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }

  private void hurt(DamageCause cause, String type) {
    nether.bench.adapt.post(new EntityDamageEvent(nether.bench.player, cause, Id.minecraft(type), 1D, FinalDamage.IDENTITY));
  }
}
