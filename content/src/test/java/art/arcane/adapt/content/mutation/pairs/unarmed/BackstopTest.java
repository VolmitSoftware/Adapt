package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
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
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Architect, second ability: Backstop raises a glass wall behind the creature in front of the clap. */
class BackstopTest {
  private static final Id TINTED = Id.minecraft("tinted_glass");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private UnarmedCueSpy cues;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillArchitect.class));
    moves = new UnarmedMoves(bench);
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
    moves.close();
    bench.close();
  }

  private Backstop learn(int level) {
    bench.ability("unarmed", "architect", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "architect", AbilitySlot.SECOND, Backstop.class);
  }

  private boolean glass(int x, int y, int z) {
    return bench.world.blockAt(x, y, z).type().equals(TINTED);
  }

  private boolean wall(int z, int half) {
    for (int x = -half; x <= half; x++) {
      for (int y = Y; y < Y + 3; y++) {
        if (!glass(x, y, z)) {
          return false;
        }
      }
    }
    return true;
  }

  private int glassCount() {
    int count = 0;
    for (int x = -10; x <= 10; x++) {
      for (int z = -10; z <= 12; z++) {
        for (int y = Y; y < Y + 4; y++) {
          count += glass(x, y, z) ? 1 : 0;
        }
      }
    }
    return count;
  }

  @Test
  void aClapRaisesAFiveWideWallOneBlockBehindTheNearestCreatureAtTheFirstLevel() {
    Backstop backstop = learn(1);
    MutationKit.zombie(bench.world, 0.5D, Y, 4.5D);

    moves.clap();
    bench.advance(1);

    assertThat(wall(5, 2)).isTrue();
    assertThat(glass(3, Y, 5)).isFalse();
    assertThat(glassCount()).isEqualTo(15);
    assertThat(bench.ready(backstop)).isFalse();
    assertThat(cues.sent("backstop")).isTrue();
  }

  @Test
  void withNothingInFrontTheWallRisesThreeBlocksAheadAsCover() {
    learn(1);

    moves.clap();
    bench.advance(1);

    assertThat(wall(3, 2)).isTrue();
  }

  @Test
  void theTopLevelWallIsSevenWide() {
    learn(3);
    MutationKit.zombie(bench.world, 0.5D, Y, 4.5D);

    moves.clap();
    bench.advance(1);

    assertThat(wall(5, 3)).isTrue();
    assertThat(glassCount()).isEqualTo(21);
  }

  @Test
  void aNewClapReplacesTheOldWall() {
    Backstop backstop = learn(1);
    PairCooldowns.set(backstop, 0L);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, Y, 4.5D);
    moves.clap();
    bench.advance(1);
    assertThat(wall(5, 2)).isTrue();

    zombie.remove();
    moves.clap();
    bench.advance(2);

    assertThat(wall(3, 2)).isTrue();
    assertThat(glass(0, Y, 5)).isFalse();
    assertThat(glassCount()).isEqualTo(15);
  }

  @Test
  void theClapPushReportsTheCreatureAsSentFlyingForHardWalls() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, Y, 4.5D);
    List<LivingRef> shoved = new ArrayList<>();
    BiConsumer<PlayerRef, LivingRef> watcher = (PlayerRef player, LivingRef target) -> shoved.add(target);
    UnarmedHolds.watchShove(watcher);
    try {
      moves.clap();
      bench.advance(2);
    } finally {
      UnarmedHolds.unwatchShove(watcher);
    }

    assertThat(shoved).extracting(LivingRef::uuid).contains(zombie.uuid());
  }

  @Test
  void aSwingAtABlockOrWithoutSneakingRaisesNothing() {
    Backstop backstop = learn(1);
    BlockRef ground = bench.world.blockAt(0, Y - 1, 2);
    bench.player.setSneaking(true);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), ground, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
    moves.swing();
    bench.advance(1);

    assertThat(glassCount()).isZero();
    assertThat(bench.ready(backstop)).isTrue();
  }

  @Test
  void theWallOnlyFillsSpotsThePlayerMayBuildOn() {
    learn(1);
    Protector claim = new Claim(1D);
    AdaptApi.protection().register(claim);
    try {
      moves.clap();
      bench.advance(1);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(glass(0, Y, 3)).isTrue();
    assertThat(glass(-2, Y, 3)).isTrue();
    assertThat(glass(1, Y, 3)).isFalse();
    assertThat(glass(2, Y, 3)).isFalse();
  }

  @Test
  void theWallFallsOnTimeoutDeathAndLogout() {
    Backstop backstop = learn(1);
    PairCooldowns.set(backstop, 0L);
    moves.clap();
    bench.advance(1);
    bench.advance(6 * 20);
    assertThat(glassCount()).isZero();
    assertThat(TemporaryBlocks.isHeld(bench.world.blockAt(0, Y, 3))).isFalse();

    moves.clap();
    bench.advance(1);
    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0,
        false, false, 0, 0, 0));
    bench.advance(2);
    assertThat(glassCount()).isZero();

    moves.clap();
    bench.advance(1);
    assertThat(wall(3, 2)).isTrue();
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(2);
    assertThat(glassCount()).isZero();
  }

  @Test
  void anyPlayerShattersAWallBlockInOneHitForNothing() {
    learn(1);
    moves.clap();
    bench.advance(1);
    BlockRef cell = bench.world.blockAt(0, Y, 3);
    FakePlayer rival = bench.platform.player("Rival", 0.5D, Y, 6.5D);

    BlockDamageEvent hit = bench.adapt.post(new BlockDamageEvent(rival, cell, FakeItem.of("air"), false));
    BlockBreakEvent broken = bench.adapt.post(new BlockBreakEvent(rival, cell, true, 0));
    bench.advance(1);

    assertThat(hit.instaBreak()).isTrue();
    assertThat(broken.isCancelled()).isFalse();
    assertThat(broken.dropItems()).isFalse();
    assertThat(TemporaryBlocks.isHeld(cell)).isFalse();
  }

  @Test
  void theCooldownShortensWithLevel() {
    Backstop backstop = learn(1);

    assertThat(backstop.cooldownMillis(1)).isEqualTo(8_000L);
    assertThat(backstop.cooldownMillis(2)).isEqualTo(7_000L);
    assertThat(backstop.cooldownMillis(3)).isEqualTo(6_000L);
  }

  /** Land at or east of {@code edge} the player may not build on. */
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
