package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SkullOpenerTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillSwords.class, "swords");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aSkullHitStopsHealingAndOpensTheNextSwordHit() {
    nether.learn(AbilitySlot.SECOND, 1, SkullOpener.class);
    FakeLiving zombie = nether.zombie(2D, 0.5D);
    nether.hitEntity(nether.skull(zombie.location(), Vec3.ZERO), zombie);

    assertThat(nether.bench.adapt.post(new EntityRegainHealthEvent(zombie, 2D, EntityRegainHealthEvent.Reason.REGEN))
        .isCancelled()).isTrue();
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage()).isEqualTo(6D);
    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  @Test
  void theOpeningCloses() {
    SkullOpener ability = nether.learn(AbilitySlot.SECOND, 1, SkullOpener.class);
    ability.getConfig().windowMillisByLevel = new long[]{-1L, -1L, -1L};
    FakeLiving zombie = nether.zombie(2D, 0.5D);
    nether.hitEntity(nether.skull(zombie.location(), Vec3.ZERO), zombie);

    assertThat(nether.bench.adapt.post(new EntityRegainHealthEvent(zombie, 2D, EntityRegainHealthEvent.Reason.REGEN))
        .isCancelled()).isFalse();
  }

  @Test
  void anUnmarkedMobHealsAsUsual() {
    nether.learn(AbilitySlot.SECOND, 3, SkullOpener.class);
    FakeLiving zombie = nether.zombie(2D, 0.5D);

    assertThat(nether.bench.adapt.post(new EntityRegainHealthEvent(zombie, 2D, EntityRegainHealthEvent.Reason.REGEN))
        .isCancelled()).isFalse();
  }
}
