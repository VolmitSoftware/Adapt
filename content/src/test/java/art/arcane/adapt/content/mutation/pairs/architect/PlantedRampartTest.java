package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Blocking, first ability: Planted Rampart raises a rampart of hotbar blocks on a Living Wall plant. */
class PlantedRampartTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private LivingWall wall;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "blocking", SkillBlocking.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private PlantedRampart learn(int level) {
    PlantedRampart rampart = rig.learn(AbilitySlot.FIRST, level, PlantedRampart.class);
    wall = rig.bench.upgrade("blocking", LivingWall.class, 1);
    rig.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(64);
    rig.bench.player.inventory().setItem(3, stone);
    return rampart;
  }

  private void plant() {
    FakePlayer player = rig.bench.player;
    player.setBlocking(true);
    player.setSneaking(true);
    rig.bench.adapt.post(new PlayerToggleSneakEvent(player, true));
    rig.bench.advance(25);
    player.setSneaking(false);
    rig.bench.adapt.post(new PlayerToggleSneakEvent(player, false));
  }

  private List<BlockRef> standing() {
    List<BlockRef> found = new ArrayList<>();
    for (int x = -8; x <= 8; x++) {
      for (int z = -8; z <= 8; z++) {
        for (int y = Y - 1; y < Y + 6; y++) {
          BlockRef block = rig.bench.world.blockAt(x, y, z);
          if (block.type().equals(STONE)) {
            found.add(block);
          }
        }
      }
    }
    return found;
  }

  @Test
  void aPlantRaisesARampartOfTheHotbarBlockInsteadOfGlass() {
    learn(1);

    plant();

    assertThat(standing()).hasSize(15);
    assertThat(rig.bench.world.blockAt(0, Y, 2).type()).isEqualTo(STONE);
    assertThat(rig.bench.player.inventory().item(3).amount()).isEqualTo(49);
    assertThat(wall.span(rig.bench.player.uuid())).isNull();
  }

  @Test
  void withoutLivingWallTheSneakRaisesNothing() {
    learn(1);
    rig.bench.upgrade("blocking", LivingWall.class, 0);

    plant();

    assertThat(standing()).isEmpty();
  }

  @Test
  void withoutABlockInTheHotbarLivingWallPlantsItsGlass() {
    learn(1);
    rig.bench.player.inventory().setItem(3, FakeItem.of("stick"));

    plant();

    assertThat(standing()).isEmpty();
    assertThat(wall.span(rig.bench.player.uuid())).isNotNull();
  }

  @Test
  void theRampartGrowsWithTheLevel() {
    learn(3);

    plant();

    assertThat(standing()).hasSize(36);
  }

  @Test
  void aChalkGuideWithinReachShapesTheRampart() {
    learn(1);
    guide(-4);

    plant();

    assertThat(standing()).hasSize(15).allSatisfy((BlockRef block) -> assertThat(block.z()).isEqualTo(-4));
  }

  @Test
  void aChalkGuideOutOfReachLeavesTheStraightRampart() {
    learn(1);
    guide(-12);

    plant();

    assertThat(standing()).hasSize(15).allSatisfy((BlockRef block) -> assertThat(block.z()).isEqualTo(2));
  }

  @Test
  void aSecondPlantFoldsTheFirstRampartBack() {
    learn(1);
    plant();
    wall.reduceCooldown(rig.bench.player, Long.MAX_VALUE / 4L, 1D);
    rig.bench.player.teleport(new Loc(rig.bench.world, 0.5D, Y, -5.5D), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);

    plant();

    assertThat(standing()).hasSize(15).allSatisfy((BlockRef block) -> assertThat(block.z()).isEqualTo(-4));
    assertThat(rig.bench.count(STONE)).isEqualTo(64 - 15);
  }

  @Test
  void aMobShotIntoTheRampartFliesBackAtItsShooter() {
    learn(1);
    plant();
    FakeLiving skeleton = rig.zombie(0.5D, Y, 9.5D);
    FakeProjectile arrow = arrow(skeleton);

    ProjectileHitEvent hit = rig.bench.adapt.post(new ProjectileHitEvent(arrow, null, rig.bench.world.blockAt(0, Y, 2), BlockFace.SOUTH));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(flyingBack()).hasSize(1);
  }

  @Test
  void aPlayerShotStopsAtTheRampartWherePvpIsOff() {
    learn(1);
    plant();
    FakePlayer archer = rig.bench.platform.player("Archer", 0.5D, Y, 9.5D);
    Protector noPvp = protector(ProtectionCheck.PVP);
    AdaptApi.protection().register(noPvp);
    try {
      ProjectileHitEvent hit = rig.bench.adapt.post(new ProjectileHitEvent(arrow(archer), null,
          rig.bench.world.blockAt(0, Y, 2), BlockFace.SOUTH));

      assertThat(hit.isCancelled()).isFalse();
      assertThat(flyingBack()).isEmpty();
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }
  }

  @Test
  void aShotSentBackAtAPlayerDealsHalfItsDamageAtMostSix() {
    learn(1);
    plant();
    FakePlayer archer = rig.bench.platform.player("Archer", 0.5D, Y, 9.5D);
    rig.bench.adapt.post(new ProjectileHitEvent(arrow(archer), null, rig.bench.world.blockAt(0, Y, 2), BlockFace.SOUTH));
    FakeProjectile back = flyingBack().get(0);

    EntityDamageByEntityEvent heavy = rig.bench.adapt.post(new EntityDamageByEntityEvent(archer, back, null,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 20D, false, FinalDamage.IDENTITY));

    assertThat(heavy.damage()).isEqualTo(6D);
  }

  @Test
  void aSneakPunchFoldsTheWholeRampartBackIntoTheInventory() {
    learn(1);
    plant();
    FakePlayer player = rig.bench.player;
    player.setSneaking(true);

    rig.bench.adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_BLOCK, null, player.inventory().mainHand(),
        rig.bench.world.blockAt(1, Y + 1, 2), BlockFace.NORTH, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(standing()).isEmpty();
    assertThat(rig.bench.count(STONE)).isEqualTo(64);
  }

  @Test
  void theRampartFoldsBackWhenItsTimeRunsOut() {
    learn(1);
    plant();

    rig.bench.advance(600 + 5);

    assertThat(standing()).isEmpty();
    assertThat(rig.bench.count(STONE)).isEqualTo(64);
  }

  @Test
  void aClaimedCellStaysOpen() {
    learn(1);
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != 0;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      plant();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(standing()).hasSize(12);
    assertThat(rig.bench.world.blockAt(0, Y, 2).isAir()).isTrue();
  }

  private void guide(int z) {
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.LINE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(rig.bench.world.uid(),
        List.of(new ChalkWandItem.Point(-6, Y, z), new ChalkWandItem.Point(6, Y, z)), ChalkWandItem.Plane.XZ));
    rig.bench.player.inventory().setItem(5, wand);
  }

  private Protector protector(ProtectionCheck denied) {
    return new Protector() {
      @Override
      public String name() {
        return "no-" + denied.name().toLowerCase();
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != denied;
      }
    };
  }

  private FakeProjectile arrow(EntityRef shooter) {
    FakeProjectile arrow = rig.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(rig.bench.world, 0.5D, Y + 0.5D, 3.1D)));
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0D, 0D, -1.5D));
    return arrow;
  }

  private List<FakeProjectile> flyingBack() {
    List<FakeProjectile> shots = new ArrayList<>();
    for (EntityRef entity : rig.bench.world.entities()) {
      if (entity instanceof FakeProjectile shot && shot.isValid() && shot.velocity().z() > 0D) {
        shots.add(shot);
      }
    }
    return shots;
  }
}
