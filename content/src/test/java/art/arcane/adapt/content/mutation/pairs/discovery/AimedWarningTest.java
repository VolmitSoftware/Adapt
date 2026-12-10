package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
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

/** Discovery leading Blocking, second ability: Aimed Warning turns back a warned shooter's arrow. */
class AimedWarningTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob skeleton;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBlocking.class));
    skeleton = bench.world.add(new DiscoveryMob(Id.minecraft("skeleton"), new Loc(bench.world, 0.5D, SignatureBench.Y, 10.5D)));
    skeleton.setTarget(bench.player);
    bench.player.holding(FakeItem.tool("shield", 336));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShieldRaisedAfterTheGlowTurnsTheArrowBack() {
    warn(1);
    raise();

    assertThat(arrow().isCancelled()).isTrue();
  }

  @Test
  void theTopLevelReachesFarther() {
    bench.ability("discovery", "blocking", AbilitySlot.SECOND, 3);
    AimedWarning warning = bench.handler("discovery", "blocking", AbilitySlot.SECOND, AimedWarning.class);

    assertThat(warning.reach(3)).isGreaterThan(warning.reach(1));
  }

  @Test
  void aShieldNotRaisedLetsTheArrowThrough() {
    warn(3);

    assertThat(arrow().isCancelled()).isFalse();
  }

  @Test
  void aShieldRaisedOnABlockWhoseUseIsDeniedStillTurnsTheArrowBack() {
    warn(1);
    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));
    bench.player.setBlocking(true);

    assertThat(arrow().isCancelled()).isTrue();
  }

  @Test
  void aRaiseWhoseItemUseIsDeniedLetsTheArrowThrough() {
    warn(1);
    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DENY));
    bench.player.setBlocking(true);

    assertThat(arrow().isCancelled()).isFalse();
  }

  private void warn(int level) {
    bench.ability("discovery", "blocking", AbilitySlot.SECOND, level);
    bench.handler("discovery", "blocking", AbilitySlot.SECOND, AimedWarning.class).onTick();
    bench.advance(2);
  }

  private void raise() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setBlocking(true);
  }

  private EntityDamageByEntityEvent arrow() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 0.5D, SignatureBench.Y + 1, 2D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -1.5D));
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, skeleton, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }
}
