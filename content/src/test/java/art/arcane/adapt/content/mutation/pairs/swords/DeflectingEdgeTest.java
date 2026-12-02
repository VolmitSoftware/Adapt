package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Blocking, first ability: Deflecting Edge cuts an incoming shot back at its shooter. */
class DeflectingEdgeTest {
  @TempDir
  Path data;

  private RiposteBench swords;
  private FakeLiving skeleton;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillBlocking.class, "blocking", AbilitySlot.FIRST);
    skeleton = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 12.5D);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSwingSendsAnArrowBackAtTheShooter() {
    swords.ability(1);
    assertThat(swords.handler(DeflectingEdge.class)).isNotNull();
    FakeProjectile arrow = shot("arrow");

    swing();

    assertThat(arrow.shooter()).isSameAs(swords.bench.player);
    assertThat(arrow.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void tridentsNeedTheSecondLevel() {
    swords.ability(1);
    FakeProjectile trident = shot("trident");
    swing();
    assertThat(trident.velocity().z()).isLessThan(0D);

    swords.ability(2);
    swing();

    assertThat(trident.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void aDeflectedTridentKeepsItsThrower() {
    swords.ability(2);
    FakeProjectile trident = shot("trident");

    swing();

    assertThat(trident.velocity().z()).isGreaterThan(0D);
    assertThat(trident.shooter()).isSameAs(skeleton);
  }

  @Test
  void theCooldownStopsASecondCutRightAway() {
    swords.ability(1);
    shot("arrow");
    swing();
    FakeProjectile second = shot("arrow");

    swing();

    assertThat(second.shooter()).isSameAs(skeleton);
  }

  private FakeProjectile shot(String type) {
    FakeProjectile projectile = new FakeProjectile(Id.minecraft(type), new Loc(swords.bench.world, 0.5D, 62D, 2.5D));
    projectile.setShooter(skeleton);
    projectile.setVelocity(new Vec3(0D, 0D, -1.5D));
    return swords.bench.world.add(projectile);
  }

  private void swing() {
    swords.bench.adapt.post(new PlayerInteractEvent(swords.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        swords.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
