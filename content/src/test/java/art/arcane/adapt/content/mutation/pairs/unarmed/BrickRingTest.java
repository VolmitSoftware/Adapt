package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Architect, first ability: Brick Ring raises a tinted glass ring round you and your target. */
class BrickRingTest {
  private static final Id TINTED = Id.minecraft("tinted_glass");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedCueSpy cues;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillArchitect.class));
    for (int x = -10; x <= 10; x++) {
      for (int z = -10; z <= 12; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("stone"));
      }
    }
    bench.player.holding(FakeItem.empty());
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    cues = new UnarmedCueSpy();
  }

  @AfterEach
  void stop() {
    cues.close();
    bench.close();
  }

  private BrickRing learn(int level) {
    bench.ability("unarmed", "architect", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "architect", AbilitySlot.FIRST, BrickRing.class);
  }

  private FakeLiving zombieAhead() {
    return MutationKit.zombie(bench.world, 0.5D, Y, 4.5D);
  }

  private PlayerInteractEvent use() {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private boolean glass(int x, int y, int z) {
    return bench.world.blockAt(x, y, z).type().equals(TINTED);
  }

  /** The ring's columns round the block at {@code cx}, {@code cz}. */
  private List<ChalkWandItem.Point> ring(int cx, int cz, int radius) {
    ChalkWandItem.Point center = new ChalkWandItem.Point(cx, Y, cz);
    ChalkWandItem.Plan plan = new ChalkWandItem.Plan(bench.world.uid(),
        List.of(center, new ChalkWandItem.Point(cx + radius, Y, cz)), ChalkWandItem.Plane.XZ);
    return ArchitectChalkFill.fill(ChalkWandItem.Mode.CIRCLE, plan, ArchitectChalkFill.Shape.OUTLINE, 1, 1, radius);
  }

  private int glassCount() {
    int count = 0;
    for (int x = -10; x <= 10; x++) {
      for (int z = -10; z <= 12; z++) {
        for (int y = Y; y < Y + 3; y++) {
          count += glass(x, y, z) ? 1 : 0;
        }
      }
    }
    return count;
  }

  @Test
  void aUseAtACreatureClosesAThreeHighRingRoundTheMidpointAtTheFirstLevel() {
    BrickRing ring = learn(1);
    zombieAhead();

    use();
    bench.advance(1);

    for (ChalkWandItem.Point column : ring(0, 2, 4)) {
      for (int up = 0; up < 3; up++) {
        assertThat(glass(column.x(), Y + up, column.z())).as("column %s row %d", column, up).isTrue();
      }
    }
    assertThat(glass(0, Y + 3, 6)).isFalse();
    assertThat(bench.ready(ring)).isFalse();
    assertThat(cues.sent("brick_ring")).isTrue();
  }

  @Test
  void theTopLevelRingIsWiderAndBuildsAtMostSixtyFourBlocksATick() {
    learn(3);
    zombieAhead();

    use();
    int firstTick = glassCount();
    bench.advance(1);

    assertThat(firstTick).isEqualTo(64);
    assertThat(glassCount()).isGreaterThan(64);
    assertThat(glass(6, Y, 2)).isTrue();
    assertThat(glass(4, Y, 2)).isFalse();
  }

  @Test
  void withNothingInSightNothingRisesButSneakingRingsYourself() {
    learn(1);

    use();
    bench.advance(1);
    assertThat(glassCount()).isZero();

    bench.player.setSneaking(true);
    use();
    bench.advance(1);
    assertThat(glass(4, Y, 0)).isTrue();
    assertThat(glass(0, Y, -4)).isTrue();
  }

  @Test
  void anItemInHandStopsTheRing() {
    learn(1);
    zombieAhead();
    bench.player.holding(FakeItem.of("dirt"));

    use();
    bench.advance(1);

    assertThat(glassCount()).isZero();
  }

  @Test
  void theRingOnlyFillsOpenSpotsThePlayerMayBuildOn() {
    learn(1);
    zombieAhead();
    bench.world.set(new BlockPos(-4, Y, 2), FakeBlockState.of("oak_planks"));
    Protector claim = new Claim(2D);
    AdaptApi.protection().register(claim);
    try {
      use();
      bench.advance(1);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.world.blockAt(-4, Y, 2).type()).isEqualTo(Id.minecraft("oak_planks"));
    assertThat(glass(-4, Y + 1, 2)).isTrue();
    assertThat(glass(4, Y, 2)).isFalse();
  }

  @Test
  void theRingFallsOnTimeoutAndHoldsNothingAfter() {
    learn(1);
    zombieAhead();
    use();
    bench.advance(1);
    assertThat(glass(0, Y, 6)).isTrue();

    bench.advance(8 * 20);

    assertThat(glass(0, Y, 6)).isFalse();
    assertThat(TemporaryBlocks.isHeld(bench.world.blockAt(0, Y, 6))).isFalse();
  }

  @Test
  void theRingFallsWhenTheCasterDies() {
    learn(1);
    zombieAhead();
    use();
    bench.advance(1);

    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0,
        false, false, 0, 0, 0));
    bench.advance(2);

    assertThat(glassCount()).isZero();
  }

  @Test
  void theRingFallsWhenTheCasterLogsOut() {
    learn(1);
    zombieAhead();
    use();
    bench.advance(1);

    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(2);

    assertThat(glassCount()).isZero();
  }

  @Test
  void anyPlayerInsideBreaksABlockInOneHitWithoutBuildRightsButNobodyOutside() {
    learn(1);
    zombieAhead();
    use();
    bench.advance(1);
    BlockRef cell = bench.world.blockAt(0, Y, 6);
    FakePlayer inside = bench.platform.player("Inside", 0.5D, Y, 4.5D);
    FakePlayer outside = bench.platform.player("Outside", 0.5D, Y, 9.5D);
    Protector noBuild = new Claim(-100D);
    AdaptApi.protection().register(noBuild);
    try {
      BlockDamageEvent fromOutside = bench.adapt.post(new BlockDamageEvent(outside, cell, FakeItem.of("air"), false));
      BlockBreakEvent outsideBreak = bench.adapt.post(new BlockBreakEvent(outside, cell, true, 0));
      BlockDamageEvent fromInside = bench.adapt.post(new BlockDamageEvent(inside, cell, FakeItem.of("air"), false));

      assertThat(fromOutside.instaBreak()).isFalse();
      assertThat(outsideBreak.isCancelled()).isTrue();
      assertThat(fromInside.instaBreak()).isTrue();
    } finally {
      AdaptApi.protection().unregister(noBuild);
    }
  }

  @Test
  void theCooldownHoldsOffASecondRingAndShortensWithLevel() {
    BrickRing ring = learn(1);
    zombieAhead();
    use();
    bench.advance(8 * 20 + 2);
    assertThat(glassCount()).isZero();

    use();
    bench.advance(1);

    assertThat(glassCount()).isZero();
    assertThat(bench.ready(ring)).isFalse();
    assertThat(ring.cooldownMillis(1)).isEqualTo(45_000L);
    assertThat(ring.cooldownMillis(3)).isEqualTo(35_000L);
  }

  /** Land at or east of {@code edge} no player may build on. */
  private record Claim(double edge) implements Protector {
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
      return check != ProtectionCheck.BLOCK_PLACE || location == null || location.x() < edge;
    }
  }
}
