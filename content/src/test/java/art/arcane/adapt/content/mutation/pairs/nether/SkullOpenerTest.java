package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.adaptation.nether.upgraded.WitherKing;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
  void aSkullThrownThroughTheThrownPortStopsHealing() {
    nether.learn(AbilitySlot.SECOND, 1, SkullOpener.class);
    nether.bench.upgrade("nether", WitherKing.class, 1);
    FakeLiving zombie = nether.zombie(2D, 0.5D);
    AtomicReference<ThrownSpec> thrown = new AtomicReference<>();
    FakeProjectile flying = nether.skull(nether.bench.player.location(), Vec3.ZERO);
    Thrown skull = mock(Thrown.class);
    when(skull.entity()).thenReturn(flying);
    AdaptPorts.install(ThrownPort.class, new ThrownPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Thrown> throwItem(EntityRef thrower, ItemRef item, Loc from, Vec3 velocity, ThrownSpec spec) {
        thrown.set(spec);
        return Optional.of(skull);
      }
    });
    try {
      FakeItem skulls = FakeItem.of("wither_skeleton_skull");
      nether.bench.player.holding(skulls);
      nether.bench.adapt.post(new PlayerInteractEvent(nether.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
          skulls, null, null, null, UseResult.DENY, UseResult.DEFAULT));
      thrown.get().onHit().accept(new ThrownHit(skull, zombie, null, zombie.location(), Vec3.ZERO));

      assertThat(nether.bench.adapt.post(new EntityRegainHealthEvent(zombie, 2D, EntityRegainHealthEvent.Reason.REGEN))
          .isCancelled()).isTrue();
    } finally {
      AdaptPorts.uninstall(ThrownPort.class);
    }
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
