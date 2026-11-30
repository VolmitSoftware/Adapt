package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Rift, first ability: Rift Hook teleports reeled mobs to your side. */
class RiftHookTest {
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
  void aReeledZombieArrivesBesideYou() {
    sea.ability(AbilitySlot.FIRST, 1, RiftHook.class);
    FakeLiving zombie = sea.zombie(10D);

    reel(zombie);

    assertThat(zombie.location().distance(sea.bench.player.location())).isLessThan(2D);
  }

  @Test
  void aMobTooBigForTheLevelStays() {
    RiftHook ability = sea.ability(AbilitySlot.FIRST, 1, RiftHook.class);
    ability.getConfig().maxHealthByLevel = new double[]{10D, 10D, 10D};
    FakeLiving zombie = sea.zombie(10D);

    reel(zombie);

    assertThat(zombie.location().x()).isEqualTo(10.5D);
  }

  private void reel(FakeLiving zombie) {
    sea.bench.adapt.post(new PlayerFishEvent(sea.bench.player, zombie, sea.bobber(10.5D, SignatureBench.Y, 0.5D, 20),
        PlayerFishEvent.State.CAUGHT_ENTITY, 0));
  }
}
