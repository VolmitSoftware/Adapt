package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Discovery, first ability: Salvage Rights strips a newly found structure's generated blocks. */
class SalvageRightsTest {
  private static final int Y = SignatureBench.Y;
  private static final Id SANDSTONE = Id.minecraft("cut_sandstone");
  private static final long LEVEL_ONE_WINDOW = 600_000L;

  @TempDir
  Path data;

  private ArchitectRig rig;
  private Clock clock;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "discovery", SkillDiscovery.class);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(rig.bench.adapt.core(), "systemClock", clock);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    rig.bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("desert_pyramid"),
        Id.minecraft("desert_pyramid"), new Box(0, Y - 8, 0, 16, Y + 12, 16))));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    rig.close();
  }

  private SalvageRights learn(int level) {
    return rig.learn(AbilitySlot.FIRST, level, SalvageRights.class);
  }

  /** Walks the player one block inside the structure. */
  private void enter() {
    Loc from = new Loc(rig.bench.world, 1.5D, Y, 1.5D);
    Loc to = new Loc(rig.bench.world, 2.5D, Y, 1.5D);
    rig.bench.player.moveTo(to);
    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, from, to));
  }

  /** A line of {@code length} generated blocks along x from (1, Y + 2, 4). */
  private List<BlockRef> wall(int length, Id type) {
    List<BlockRef> line = new ArrayList<>();
    for (int x = 0; x < length; x++) {
      line.add(rig.block(1 + (x % 14), Y + 2 + (x / 14), 4, type.path()));
    }
    return line;
  }

  private void strike(BlockRef block) {
    rig.bench.adapt.post(new BlockDamageEvent(rig.bench.player, block, FakeItem.empty(), false));
    rig.bench.advance(20);
  }

  private static int gone(List<BlockRef> blocks) {
    int gone = 0;
    for (BlockRef block : blocks) {
      gone += block.isAir() ? 1 : 0;
    }
    return gone;
  }

  @Test
  void aFirstVisitLetsARunOfSixteenComeAwayAsItself() {
    learn(1);
    enter();
    List<BlockRef> line = wall(20, SANDSTONE);

    strike(line.getFirst());

    assertThat(gone(line)).isEqualTo(16);
    assertThat(rig.bench.count(SANDSTONE)).isEqualTo(16);
  }

  @Test
  void theTopLevelTakesRunsOfSixtyFour() {
    learn(3);
    enter();
    List<BlockRef> line = wall(70, SANDSTONE);

    strike(line.getFirst());

    assertThat(gone(line)).isEqualTo(64);
  }

  @Test
  void theWindowOpensOncePerStructure() {
    SalvageRights salvage = learn(1);
    enter();
    clock.advance(LEVEL_ONE_WINDOW + 1L);
    salvage.visit(rig.bench.player, new Loc(rig.bench.world, 3.5D, Y, 3.5D), clock.millis());
    BlockRef block = rig.block(5, Y + 2, 5, "cut_sandstone");

    strike(block);

    assertThat(block.isAir()).isFalse();
  }

  @Test
  void theWindowExpires() {
    learn(1);
    enter();
    BlockRef early = rig.block(5, Y + 2, 5, "cut_sandstone");
    BlockRef late = rig.block(8, Y + 2, 8, "cut_sandstone");

    strike(early);
    clock.advance(LEVEL_ONE_WINDOW);
    strike(late);

    assertThat(early.isAir()).isTrue();
    assertThat(late.isAir()).isFalse();
  }

  @Test
  void unobtainableBlocksAreNeverTaken() {
    learn(3);
    enter();
    List<BlockRef> kept = List.of(rig.block(2, Y + 2, 2, "end_portal_frame"), rig.block(4, Y + 2, 2, "reinforced_deepslate"),
        rig.block(6, Y + 2, 2, "budding_amethyst"), rig.block(8, Y + 2, 2, "bedrock"));
    rig.bench.platform.items().hardness("bedrock", -1F, 3_600_000F);

    for (BlockRef block : kept) {
      strike(block);
    }

    assertThat(gone(kept)).isZero();
  }

  @Test
  void spawnersVaultsAndSuspiciousSandAreLeftAlone() {
    learn(3);
    enter();
    List<BlockRef> kept = List.of(rig.block(2, Y + 2, 2, "trial_spawner"), rig.block(4, Y + 2, 2, "vault"),
        rig.block(6, Y + 2, 2, "suspicious_sand"), rig.block(8, Y + 2, 2, "spawner"));

    for (BlockRef block : kept) {
      strike(block);
    }

    assertThat(gone(kept)).isZero();
  }

  @Test
  void aBlockAPlayerPlacedInsideBreaksNormally() {
    learn(1);
    enter();
    BlockRef placed = rig.place(5, Y + 2, 5, "cut_sandstone");

    strike(placed);

    assertThat(placed.isAir()).isFalse();
  }

  @Test
  void aClaimedStructureYieldsNothing() {
    learn(3);
    enter();
    List<BlockRef> line = wall(10, SANDSTONE);
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_BREAK;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      strike(line.getFirst());
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(gone(line)).isZero();
  }

  @Test
  void outsideAnyStructureNothingChanges() {
    learn(3);
    enter();
    BlockRef outside = rig.block(40, Y + 2, 40, "cut_sandstone");

    strike(outside);

    assertThat(outside.isAir()).isFalse();
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
