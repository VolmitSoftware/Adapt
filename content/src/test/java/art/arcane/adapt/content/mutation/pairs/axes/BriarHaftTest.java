package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Herbalism, third ability: Briar Haft sprouts a ring of thorny bushes where a thrown axe lands. */
class BriarHaftTest {
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final int LANDING = 8;

  @TempDir
  Path data;

  private AxesBench axes;
  private Worldsplitter splitter;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillHerbalism.class));
    floor("grass_block");
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aLandingSproutsRipeBushesWithinTwoBlocksAtLevelOne() {
    learn(1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_BRIAR_HAFT);

    throwAt(LANDING);
    axes.bench.advance(5);

    assertThat(bushes()).isEqualTo(13);
    assertThat(axes.bench.world.blockAt(2, 61, LANDING).type()).isEqualTo(BUSH);
    assertThat(axes.bench.world.blockAt(2, 61, LANDING + 1).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(0, 61, LANDING).state().property("age")).isEqualTo("3");
    assertThat(cues).isNotEmpty();
  }

  @Test
  void theTopLevelCoversThreeBlocks() {
    learn(3);

    throwAt(LANDING);

    assertThat(bushes()).isEqualTo(29);
  }

  @Test
  void bushesDropNothingAndCannotBePicked() {
    learn(1);
    throwAt(LANDING);
    axes.bench.advance(5);
    BlockRef bush = axes.bench.world.blockAt(1, 61, LANDING);

    PlayerInteractEvent pick = axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, FakeItem.empty(), bush, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
    axes.bench.breakBlock(bush);
    axes.bench.advance(2);

    assertThat(pick.isCancelled()).isTrue();
    assertThat(axes.bench.count(Id.minecraft("sweet_berries"))).isZero();
  }

  @Test
  void theBushesAreGoneWhenTheTimeIsUp() {
    learn(1);
    throwAt(LANDING);

    axes.bench.advance(6 * 20 + 2);

    assertThat(bushes()).isZero();
    assertThat(axes.bench.world.blockAt(0, 61, LANDING).isAir()).isTrue();
  }

  @Test
  void theBushesAreGoneWhenTheirChunkUnloads() {
    learn(1);
    throwAt(LANDING);

    axes.bench.adapt.post(new ChunkEvent(axes.bench.world, new ChunkPos(-1, 0), ChunkEvent.Phase.UNLOAD, false));
    axes.bench.adapt.post(new ChunkEvent(axes.bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.UNLOAD, false));

    assertThat(bushes()).isZero();
  }

  @Test
  void aProtectedSpaceGrowsNoBush() {
    learn(1);
    BlockRef claimed = axes.bench.world.blockAt(1, 61, LANDING);
    Protector claim = refusing(claimed);
    AdaptApi.protection().register(claim);
    try {
      throwAt(LANDING);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(claimed.isAir()).isTrue();
    assertThat(bushes()).isEqualTo(12);
  }

  @Test
  void bareStoneGrowsNothing() {
    learn(3);
    floor("stone");

    throwAt(LANDING);

    assertThat(bushes()).isZero();
  }

  @Test
  void aSecondThrowWithinTheCooldownSproutsNothing() {
    BriarHaft haft = learn(1);
    throwAt(LANDING);
    axes.bench.advance(6 * 20 + 2);

    throwAt(LANDING);

    assertThat(bushes()).isZero();
    assertThat(haft.cooldownMillis(1)).isEqualTo(12_000L);
    assertThat(haft.cooldownMillis(3)).isEqualTo(8_000L);
  }

  private BriarHaft learn(int level) {
    axes.bench.ability("axes", "herbalism", AbilitySlot.THIRD, level);
    splitter = axes.bench.upgrade("axes", Worldsplitter.class, 1);
    return axes.bench.handler("axes", "herbalism", AbilitySlot.THIRD, BriarHaft.class);
  }

  private void floor(String type) {
    for (int x = -8; x <= 8; x++) {
      for (int z = -2; z <= 16; z++) {
        axes.bench.world.set(x, 60, z, type);
      }
    }
  }

  /** Throws the held axe and lands it on the floor {@code ahead} blocks in front of the player. */
  private void throwAt(int ahead) {
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    splitter.clearCooldown(axes.bench.player);
    ProjectileRef ball = axes.worldsplitterThrow();
    assertThat(ball).isNotNull();
    ball.teleport(new Loc(axes.bench.world, 0.5D, 61.2D, ahead + 0.5D, 0F, 0F), null);
    axes.land(ball, axes.bench.world.blockAt(0, 60, ahead));
  }

  /** Sweet berry bushes standing on the floor within three blocks of the landing. */
  private int bushes() {
    int count = 0;
    for (int x = -3; x <= 3; x++) {
      for (int z = LANDING - 3; z <= LANDING + 3; z++) {
        count += axes.bench.world.blockAt(x, 61, z).type().equals(BUSH) ? 1 : 0;
      }
    }
    return count;
  }

  private static Protector refusing(BlockRef at) {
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
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }
}
