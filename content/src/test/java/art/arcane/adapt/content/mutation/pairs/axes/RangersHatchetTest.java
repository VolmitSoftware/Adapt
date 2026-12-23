package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Ranged, first ability: Ranger's Hatchet throws faster, comes back, pierces and bounces. */
class RangersHatchetTest {
  private static final Id AXE = Id.minecraft("iron_axe");
  private static final Id TRIDENT_RETURN = Id.minecraft("item.trident.return");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aThrowFliesFasterAndComesBackOnAHit() {
    axes.bench.ability("axes", "ranged", AbilitySlot.FIRST, 1);
    ProjectileRef ball = axes.thrown("iron_axe");
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(ball.velocity().z()).isGreaterThan(1D);
    ProjectileRef stamped = axes.stamped(5D);
    axes.land(stamped, MutationKit.zombie(axes.bench.world, 0.5D, 61D, 5.5D));
    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
  }

  @Test
  void aThrowThatNeverLandsIsForgotten() throws Exception {
    axes.bench.ability("axes", "ranged", AbilitySlot.FIRST, 1);
    ProjectileRef ball = axes.thrown("iron_axe");
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));

    ball.remove();
    axes.bench.advance(20);

    assertThat(Tracked.size(axes.bench.handler("axes", "ranged", AbilitySlot.FIRST, RangersHatchet.class), "flights"))
        .isZero();
  }

  @Test
  void theSecondLevelPiercesTheNextCreature() {
    axes.bench.ability("axes", "ranged", AbilitySlot.FIRST, 2);
    FakeLiving first = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 5.5D);
    FakeLiving second = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 9.5D);
    ProjectileRef ball = axes.stamped(5D);
    ball.setVelocity(new Vec3(0D, 0D, 1D));

    axes.land(ball, first);

    assertThat(second.damageTaken()).isEqualTo(4.5D);
  }

  @Test
  void aBlockHitBouncesOnlyAtTheTopLevel() {
    axes.bench.ability("axes", "ranged", AbilitySlot.FIRST, 2);
    FakeLiving near = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 10.5D);
    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));
    assertThat(near.damageTaken()).isZero();

    axes.bench.kit.learn("axes", "ranged", AbilitySlot.FIRST, 3);
    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));
    assertThat(near.damageTaken()).isEqualTo(4.5D);
  }

  @Test
  void aClientWithTheModSeesTheAxeComeHomeWhereNoClientFliesItIn() {
    axes.bench.ability("axes", "ranged", AbilitySlot.FIRST, 1);
    CueClients clients = CueClients.install(axes.bench.adapt, axes.bench.player);
    FakePlayer plain = clients.plain(2.5D, 61D, 2.5D);

    axes.land(axes.stamped(5D), MutationKit.zombie(axes.bench.world, 0.5D, 61D, 5.5D));
    axes.bench.advance(20);

    assertThat(clients.shown(axes.bench.player)).containsOnlyOnce(AXE);
    assertThat(clients.shown(plain)).containsOnlyOnce(AXE);
    assertThat(axes.bench.player.heardSounds()).contains(TRIDENT_RETURN);
  }

  @Test
  void aClientThatFliesTheAxeInIsNotShownASecondOne() {
    axes.bench.ability("axes", "ranged", AbilitySlot.FIRST, 1);
    CueClients clients = CueClients.install(axes.bench.adapt, axes.bench.player);
    FakePlayer plain = clients.plain(2.5D, 61D, 2.5D);
    AdaptPorts.install(FlyInPort.class, new FlyInPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public boolean fly(ItemRef item, Loc from, EntityRef to, FlyInSpec spec) {
        return true;
      }
    });

    axes.land(axes.stamped(5D), MutationKit.zombie(axes.bench.world, 0.5D, 61D, 5.5D));
    axes.bench.advance(20);

    assertThat(clients.shown(axes.bench.player)).doesNotContain(AXE);
    assertThat(clients.shown(plain)).containsOnlyOnce(AXE);
  }
}
