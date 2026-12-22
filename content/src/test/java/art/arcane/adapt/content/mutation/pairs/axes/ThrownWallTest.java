package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.mutation.engine.MutationEngine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Architect, second ability: Thrown Wall raises a paid, temporary wall where a sneaking throw lands. */
class ThrownWallTest {
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final int STACK = 64;

  @TempDir
  Path data;

  private AxesBench axes;
  private Worldsplitter splitter;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillArchitect.class));
    axes.bench.platform.items().occluding("cobblestone");
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int x = -8; x <= 8; x++) {
      for (int z = -2; z <= 14; z++) {
        axes.bench.world.set(x, 60, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aSneakThrowRaisesAPaidWallSquareToTheLookAtLevelOne() {
    wall(1);

    raise(8, true);

    assertThat(standing(8, 5, 3)).isEqualTo(15);
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK - 15);
  }

  @Test
  void theTopLevelRaisesAWiderTallerWallOverTwoTicks() {
    wall(3);

    throwAt(8, true);
    assertThat(standing(8, 9, 4)).isLessThan(36);
    axes.bench.advance(1);

    assertThat(standing(8, 9, 4)).isEqualTo(36);
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK - 36);
  }

  @Test
  void noWallWithoutSneakOrAnOffHandBlock() {
    wall(1);

    raise(8, false);
    assertThat(standing(8, 5, 3)).isZero();

    axes.bench.player.inventory().setOffHand(FakeItem.empty());
    raise(8, true);
    assertThat(standing(8, 5, 3)).isZero();
  }

  @Test
  void spacesACreatureStandsInStayOpenAndAreNotPaid() {
    wall(1);
    AxesMob.animal(axes.bench.platform, Id.minecraft("pig"), 1.5D, 8.5D);

    raise(8, true);

    assertThat(axes.bench.world.blockAt(1, 61, 8).isAir()).isTrue();
    assertThat(standing(8, 5, 3)).isBetween(12, 14);
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK - standing(8, 5, 3));
  }

  @Test
  void aProtectedSpaceIsSkipped() {
    wall(1);
    Protector claim = refusing(axes.bench.world.blockAt(-1, 62, 8));
    AdaptApi.protection().register(claim);
    try {
      raise(8, true);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(axes.bench.world.blockAt(-1, 62, 8).isAir()).isTrue();
    assertThat(standing(8, 5, 3)).isEqualTo(14);
  }

  @Test
  void theWallDissolvesAndEveryBlockComesBackOnce() {
    wall(1);
    raise(8, true);

    axes.bench.advance(20 * 20 + 2);

    assertThat(standing(8, 5, 3)).isZero();
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK);
    axes.bench.advance(60);
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK);
  }

  @Test
  void anEarlyBreakReturnsTheBlockToTheThrowerAndDropsNothing() {
    wall(1);
    raise(8, true);
    BlockRef block = axes.bench.world.blockAt(0, 62, 8);

    axes.bench.breakBlock(block);
    axes.bench.world.set(0, 62, 8, "air");
    axes.bench.advance(1);

    assertThat(axes.bench.world.items()).isEmpty();
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK - 15 + 1);
    axes.bench.advance(20 * 20 + 2);
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK);
  }

  @Test
  void aNewWallDissolvesTheOldOne() throws ReflectiveOperationException {
    wall(1);
    raise(8, true);
    clearCooldowns(axes.bench.player);

    raise(4, true);

    assertThat(standing(8, 5, 3)).isZero();
    assertThat(standing(4, 5, 3)).isEqualTo(15);
    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK - 15);
  }

  @Test
  void aWallLeftStandingAtQuitComesBackOnTheNextJoin() {
    wall(1);
    raise(8, true);

    axes.bench.adapt.post(new PlayerQuitEvent(axes.bench.player));
    axes.bench.advance(1);
    assertThat(standing(8, 5, 3)).isZero();
    axes.bench.adapt.post(new PlayerJoinEvent(axes.bench.player));
    axes.bench.advance(1);

    assertThat(axes.bench.count(COBBLE)).isEqualTo(STACK);
  }

  private void wall(int level) {
    axes.bench.ability("axes", "architect", AbilitySlot.SECOND, level);
    splitter = axes.bench.upgrade("axes", Worldsplitter.class, 1);
    axes.bench.player.inventory().setOffHand(new FakeItem(COBBLE, STACK));
  }

  /** {@link #throwAt}, then the tick the wall's upper rows rise on. */
  private void raise(int ahead, boolean sneaking) {
    throwAt(ahead, sneaking);
    axes.bench.advance(1);
  }

  /** Throws the held axe, sneaking or not, and lands it on the floor {@code ahead} blocks in front of the player. */
  private void throwAt(int ahead, boolean sneaking) {
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    splitter.clearCooldown(axes.bench.player);
    axes.bench.player.setSneaking(sneaking);
    ProjectileRef ball = axes.worldsplitterThrow();
    assertThat(ball).isNotNull();
    ball.teleport(new Loc(axes.bench.world, 0.5D, 61.2D, ahead + 0.5D, 0F, 0F), null);
    axes.land(ball, axes.bench.world.blockAt(0, 60, ahead));
  }

  /** Cobblestone blocks of the {@code width} by {@code height} wall centred on x 0 at {@code z}. */
  private int standing(int z, int width, int height) {
    int count = 0;
    for (int x = -(width / 2); x <= width / 2; x++) {
      for (int y = 61; y < 61 + height; y++) {
        count += axes.bench.world.blockAt(x, y, z).type().equals(COBBLE) ? 1 : 0;
      }
    }
    return count;
  }

  static Protector refusing(BlockRef at) {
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

  @SuppressWarnings("unchecked")
  static void clearCooldowns(PlayerRef player) throws ReflectiveOperationException {
    Field field = MutationEngine.class.getDeclaredField("readyAt");
    field.setAccessible(true);
    ((Map<UUID, Map<String, Long>>) field.get(MutationEngine.current())).remove(player.uuid());
  }
}
