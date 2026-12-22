package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Architect, first ability: Snap Cover raises a tinted glass wall square to whoever shot you. */
class SnapCoverTest {
  private static final Id TINTED = Id.minecraft("tinted_glass");
  private static final int Y = SignatureBench.Y;
  private static final int WALL_Z = 2;

  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "architect", SkillArchitect.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aShotFromAMobRaisesAThreeWideWallSquareToTheShooterRowByRow() {
    hunter.learn(AbilitySlot.FIRST, 1);
    List<AdaptEffectEvent> cues = hunter.cues(HunterPairCues.SNAP_COVER);

    shoot(skeleton());

    assertThat(glass(0, Y, WALL_Z)).isTrue();
    assertThat(glass(0, Y + 2, WALL_Z)).isFalse();
    hunter.bench.advance(3);
    for (int x = -1; x <= 1; x++) {
      for (int y = Y; y < Y + 3; y++) {
        assertThat(glass(x, y, WALL_Z)).as("cell %d %d", x, y).isTrue();
        assertThat(TemporaryBlocks.isHeld(hunter.bench.world.blockAt(x, y, WALL_Z))).isTrue();
      }
    }
    assertThat(glass(2, Y, WALL_Z)).isFalse();
    assertThat(glass(-2, Y, WALL_Z)).isFalse();
    assertThat(cues).hasSize(1);
  }

  @Test
  void theTopLevelWallIsFiveWideAndStandsLonger() {
    hunter.learn(AbilitySlot.FIRST, 3);

    shoot(skeleton());
    hunter.bench.advance(3);

    assertThat(glass(-2, Y, WALL_Z)).isTrue();
    assertThat(glass(2, Y, WALL_Z)).isTrue();
    hunter.bench.advance(120);
    assertThat(glass(0, Y, WALL_Z)).isTrue();
    hunter.bench.advance(70);
    assertThat(glass(0, Y, WALL_Z)).isFalse();
  }

  @Test
  void aShotFromTheSideRaisesTheWallAcrossThatSide() {
    hunter.learn(AbilitySlot.FIRST, 1);

    shoot(hunter.mob("skeleton", 9.5D, 0.5D, EntityTrait.MONSTER));
    hunter.bench.advance(3);

    assertThat(glass(2, Y, -1)).isTrue();
    assertThat(glass(2, Y, 1)).isTrue();
    assertThat(glass(0, Y, WALL_Z)).isFalse();
  }

  @Test
  void aDispenserArrowRaisesNothing() {
    hunter.learn(AbilitySlot.FIRST, 3);

    shoot(null);
    hunter.bench.advance(3);

    assertThat(glass(0, Y, WALL_Z)).isFalse();
  }

  @Test
  void theWallIsNotPlacedInsideAClaim() {
    hunter.learn(AbilitySlot.FIRST, 1);
    Protector claim = new Claim(0.5D);
    AdaptApi.protection().register(claim);
    try {
      shoot(skeleton());
      hunter.bench.advance(3);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(glass(-1, Y, WALL_Z)).isTrue();
    assertThat(glass(0, Y, WALL_Z)).isTrue();
    assertThat(glass(1, Y, WALL_Z)).isFalse();
  }

  @Test
  void theWallNeverReplacesABlockAndIsGoneWhenItsTimeRunsOut() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.world.set(0, Y, WALL_Z, "stone");

    shoot(skeleton());
    hunter.bench.advance(3);
    assertThat(hunter.bench.world.blockAt(0, Y, WALL_Z).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(glass(-1, Y, WALL_Z)).isTrue();

    hunter.bench.advance(100);

    assertThat(glass(-1, Y, WALL_Z)).isFalse();
    assertThat(glass(1, Y + 2, WALL_Z)).isFalse();
    assertThat(hunter.bench.world.blockAt(0, Y, WALL_Z).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(TemporaryBlocks.isHeld(hunter.bench.world.blockAt(-1, Y, WALL_Z))).isFalse();
  }

  @Test
  void theCooldownHoldsOffASecondWallAndShortensWithLevel() {
    hunter.learn(AbilitySlot.FIRST, 1);
    SnapCover cover = hunter.bench.handler("hunter", "architect", AbilitySlot.FIRST, SnapCover.class);
    HunterMob skeleton = skeleton();

    shoot(skeleton);
    hunter.bench.advance(110);
    assertThat(glass(0, Y, WALL_Z)).isFalse();
    shoot(skeleton);

    assertThat(glass(0, Y, WALL_Z)).isFalse();
    assertThat(hunter.bench.ready(cover)).isFalse();
    assertThat(cover.cooldownMillis(1)).isEqualTo(15_000L);
    assertThat(cover.cooldownMillis(3)).isEqualTo(9_000L);
  }

  @Test
  void theShooterGoesOnTheBloodTrailWithStalkersTrail() {
    hunter.learn(AbilitySlot.FIRST, 1);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    HunterMob skeleton = skeleton();

    shoot(skeleton);

    assertThat(HunterKit.trailed(hunter.bench.player, skeleton)).isTrue();
  }

  @Test
  void noOneCanMineTheWallAndMobBlastsLeaveIt() {
    hunter.learn(AbilitySlot.FIRST, 1);
    shoot(skeleton());
    BlockRef cell = hunter.bench.world.blockAt(0, Y, WALL_Z);

    BlockBreakEvent mined = hunter.bench.breakBlock(cell);
    EntityExplodeEvent blast = hunter.bench.adapt.post(new EntityExplodeEvent(hunter.zombie(4.5D, 4.5D),
        cell.location(), List.of(cell), 1F));

    assertThat(mined.isCancelled()).isTrue();
    assertThat(blast.blocks()).doesNotContain(cell);
    assertThat(glass(0, Y, WALL_Z)).isTrue();
  }

  @Test
  void withoutTheAbilityNoWallRises() {
    hunter.mutateOnly();

    shoot(skeleton());
    hunter.bench.advance(3);

    assertThat(glass(0, Y, WALL_Z)).isFalse();
  }

  private HunterMob skeleton() {
    return hunter.mob("skeleton", 0.5D, 8.5D, EntityTrait.MONSTER, EntityTrait.SKELETON);
  }

  /** An arrow from {@code shooter}, or from no one as a dispenser fires it, hits the bench player. */
  private void shoot(EntityRef shooter) {
    FakeProjectile arrow = hunter.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(hunter.bench.world, 0.5D, Y + 1D, 1.5D)));
    arrow.setShooter(shooter);
    hunter.bench.platform.host().track(arrow);
    hunter.bench.adapt.post(new ProjectileHitEvent(arrow, hunter.bench.player, null, null));
  }

  private boolean glass(int x, int y, int z) {
    return hunter.bench.world.blockAt(x, y, z).type().equals(TINTED);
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
      return check != ProtectionCheck.BLOCK_PLACE || location == null || location.x() < edge + 0.5D;
    }
  }
}
