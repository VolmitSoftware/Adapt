package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Ranged, first ability: Studied Target makes the next arrow seek a studied creature. */
class StudiedTargetTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillRanged.class));
    zombie = DiscoveryMob.zombie(bench, 0.5D, 8.5D);
    bench.player.holding(FakeItem.tool("bow", 384));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theNextArrowSeeksAStudiedCreature() {
    study(1);

    shoot();

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theTopLevelLocksFromFarther() {
    StudiedTarget target = study(3);

    assertThat(target.reach(3)).isGreaterThan(target.reach(1));
    assertThat(target.lockMillis(3)).isGreaterThan(target.lockMillis(1));
  }

  @Test
  void anArrowWithoutAStudySeeksNothing() {
    bench.ability("discovery", "ranged", AbilitySlot.FIRST, 3);

    shoot();

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private StudiedTarget study(int level) {
    bench.ability("discovery", "ranged", AbilitySlot.FIRST, level);
    StudiedTarget target = bench.handler("discovery", "ranged", AbilitySlot.FIRST, StudiedTarget.class);
    target.getConfig().gazeMillisByLevel = new long[]{0L, 0L, 0L};
    target.onTick();
    bench.advance(2);
    return target;
  }

  private void shoot() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 0.5D, SignatureBench.Y + 1.5D, 1D)));
    arrow.setShooter(bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 2D));
    bench.adapt.post(new EntityShootBowEvent(bench.player, bench.player.inventory().mainHand(), new FakeItem(Id.minecraft("arrow"), 1),
        arrow, Hand.MAIN_HAND, 1F, true));
  }
}
