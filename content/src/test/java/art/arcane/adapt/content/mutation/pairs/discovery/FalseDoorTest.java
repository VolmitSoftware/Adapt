package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Architect, third ability: False Door opens a doorway through a found structure's wall. */
class FalseDoorTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STRONGHOLD = Id.minecraft("stronghold");
  private static final Id BRICKS = Id.minecraft("stone_bricks");
  private static final int OPEN_LEVEL_ONE = 160;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillArchitect.class));
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(STRONGHOLD, STRONGHOLD,
        new Box(-16D, Y - 10D, -16D, 16D, Y + 10D, 16D))));
    PlayerApi.profile(bench.profile).addStat("discovery.trailblazer.structure." + STRONGHOLD, 1);
    bench.player.teleport(new Loc(bench.world, 1.5D, Y, 0.5D, -90F, 0F), TeleportCause.PLUGIN);
    bench.player.setSneaking(true);
    wall(2, 7);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLevelOneDoorOpensThreeBlocksIntoTheWallAndDropsNothing() {
    learn(1);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "false_door");

    erase();

    for (int x = 2; x <= 4; x++) {
      assertThat(at(x, Y, 0).isAir()).isTrue();
      assertThat(at(x, Y + 1, 0).isAir()).isTrue();
    }
    assertThat(at(5, Y, 0).type()).isEqualTo(BRICKS);
    assertThat(at(2, Y + 2, 0).type()).isEqualTo(BRICKS);
    assertThat(at(2, Y, 1).type()).isEqualTo(BRICKS);
    assertThat(bench.world.items()).isEmpty();
    assertThat(cues).hasSize(1);
  }

  @Test
  void theTopLevelDoorIsWiderTallerAndRunsThroughToTheRoomBeyond() {
    learn(3);

    erase();

    for (int x = 2; x <= 7; x++) {
      assertThat(at(x, Y + 2, 0).isAir()).isTrue();
      assertThat(at(x, Y, 1).isAir()).isTrue();
    }
    assertThat(at(2, Y, -1).type()).isEqualTo(BRICKS);
  }

  @Test
  void aPlacedBrickWallDoesNotOpen() {
    learn(3);
    FakePlacements placements = new FakePlacements();
    AdaptPorts.install(WorldDataPort.class, placements);
    placements.setPlacement(at(2, Y + 1, 0), new WorldDataPort.Placement((int) (System.currentTimeMillis() / 1000L), 0, 0));

    erase();

    assertThat(at(2, Y + 1, 0).type()).isEqualTo(BRICKS);
    assertThat(at(2, Y, 0).type()).isEqualTo(BRICKS);
  }

  @Test
  void theDoorStopsInFrontOfASpawner() {
    learn(3);
    bench.world.set(3, Y, 0, "spawner");

    erase();

    assertThat(at(2, Y, 0).isAir()).isTrue();
    assertThat(at(3, Y, 0).type()).isEqualTo(Id.minecraft("spawner"));
    assertThat(at(3, Y + 1, 0).type()).isEqualTo(BRICKS);
  }

  @Test
  void theWallComesBackWhenTheTimeRunsOut() {
    learn(1);

    erase();
    bench.advance(OPEN_LEVEL_ONE + 10);

    assertThat(at(2, Y, 0).type()).isEqualTo(BRICKS);
    assertThat(at(4, Y + 1, 0).type()).isEqualTo(BRICKS);
  }

  @Test
  void theWallComesBackOnLogout() {
    learn(1);

    erase();
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(1);

    assertThat(at(2, Y, 0).type()).isEqualTo(BRICKS);
  }

  @Test
  void theWallComesBackWhenTheServerStops() {
    learn(1);

    erase();
    assertThat(at(2, Y, 0).isAir()).isTrue();
    bench.restart();

    assertThat(at(2, Y, 0).type()).isEqualTo(BRICKS);
    assertThat(at(4, Y + 1, 0).type()).isEqualTo(BRICKS);
  }

  @Test
  void aClaimOnAnyDoorBlockKeepsTheWholeWallShut() {
    learn(1);
    BlockRef claimed = at(3, Y + 1, 0);
    Protector claim = refusing(ProtectionCheck.BLOCK_BREAK, claimed);
    AdaptApi.protection().register(claim);
    try {
      erase();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(at(2, Y, 0).type()).isEqualTo(BRICKS);
    assertThat(claimed.type()).isEqualTo(BRICKS);
  }

  @Test
  void aPlayerStandingInTheDoorwayHoldsItOpen() {
    learn(1);
    PlayerRef friend = bench.platform.player("Friend", 3.5D, Y, 0.5D);

    erase();
    bench.advance(OPEN_LEVEL_ONE + 20);
    assertThat(at(3, Y, 0).isAir()).isTrue();

    friend.teleport(new Loc(bench.world, 0.5D, Y, 3.5D), TeleportCause.PLUGIN);
    bench.advance(10);
    assertThat(at(3, Y, 0).type()).isEqualTo(BRICKS);
  }

  @Test
  void steppingOutOfTheFarEndClosesItBehindYouAndPutsAMobBackOnTheNearSide() {
    learn(1);
    erase();
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 3.5D, 0.5D);

    bench.player.teleport(new Loc(bench.world, 5.5D, Y, 0.5D, -90F, 0F), TeleportCause.PLUGIN);
    bench.advance(30);

    assertThat(at(3, Y, 0).type()).isEqualTo(BRICKS);
    assertThat(zombie.location().x()).isLessThan(2D);
  }

  @Test
  void theCooldownRefusesASecondDoorRightAfter() {
    FalseDoor door = learn(1);
    erase();
    bench.advance(OPEN_LEVEL_ONE + 10);

    erase();

    assertThat(bench.ready(door)).isFalse();
    assertThat(at(2, Y, 0).type()).isEqualTo(BRICKS);
  }

  @Test
  void aStructureYouHaveNotFoundStaysShut() {
    learn(3);
    PlayerApi.profile(bench.profile).addStat("discovery.trailblazer.structure." + STRONGHOLD, -1);

    erase();

    assertThat(at(2, Y, 0).type()).isEqualTo(BRICKS);
  }

  private FalseDoor learn(int level) {
    bench.ability("discovery", "architect", AbilitySlot.THIRD, level);
    bench.upgrade("architect", WreckingHand.class, 1);
    return bench.handler("discovery", "architect", AbilitySlot.THIRD, FalseDoor.class);
  }

  private void erase() {
    bench.adapt.post(new BlockDamageEvent(bench.player, at(2, Y + 1, 0), new FakeItem(Id.minecraft("stone_pickaxe"), 1), false));
    bench.advance(1);
  }

  /** A brick wall from {@code fromX} to {@code toX}, five wide and four tall, with open air before and after it. */
  private void wall(int fromX, int toX) {
    for (int x = fromX; x <= toX; x++) {
      for (int y = Y; y <= Y + 3; y++) {
        for (int z = -2; z <= 2; z++) {
          bench.world.set(x, y, z, "stone_bricks");
        }
      }
    }
  }

  private BlockRef at(int x, int y, int z) {
    return bench.world.blockAt(x, y, z);
  }

  private static Protector refusing(ProtectionCheck refused, BlockRef at) {
    return new Protector() {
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
        return check != refused || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }
}
