package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import art.arcane.adapt.platform.value.BlockPos;

import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Nether, third ability: Ghast Bulwark blast proofs blocks placed while a ghast hunts you. */
class GhastBulwarkTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ArchitectRig rig;
  private RigMob ghast;
  private int nextX;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "nether", SkillNether.class);
    ghast = rig.bench.world.add(new RigMob(Id.minecraft("ghast"), new Loc(rig.bench.world, 0.5D, Y + 8, 20.5D)));
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private GhastBulwark learn(boolean ward) {
    GhastBulwark bulwark = rig.learn(AbilitySlot.THIRD, 1, GhastBulwark.class);
    if (ward) {
      rig.bench.upgrade("nether", Brimstone.class, 3);
    }
    return bulwark;
  }

  private void target(LivingRef target) {
    rig.bench.adapt.post(new EntityTargetEvent(ghast, target, null));
  }

  private void fireAt(LivingRef target) {
    ghast.setTarget(target);
    FakeProjectile fireball = rig.bench.world.add(new FakeProjectile(Id.minecraft("fireball"), new Loc(rig.bench.world, 0.5D, Y + 6, 15.5D)));
    fireball.trait(EntityTrait.FIREBALL);
    fireball.setShooter(ghast);
    rig.bench.adapt.post(new ProjectileLaunchEvent(fireball));
  }

  private BlockRef wall() {
    return rig.place(nextX++, Y, 2, "cobblestone");
  }

  private boolean proof(BlockRef block) {
    List<BlockRef> blasted = new ArrayList<>(List.of(block));
    return rig.bench.adapt.post(new EntityExplodeEvent(ghast, block.location(), blasted, 1F)).blocks().isEmpty();
  }

  @Test
  void aGhastLockingOnMakesPlacementsBlastProof() {
    learn(true);
    target(rig.bench.player);

    assertThat(proof(wall())).isTrue();
  }

  @Test
  void aGhastFireballLaunchedAtThePlayerMakesPlacementsBlastProof() {
    learn(true);
    fireAt(rig.bench.player);

    assertThat(proof(wall())).isTrue();
  }

  @Test
  void noFireballHitIsNeeded() {
    learn(true);
    target(rig.bench.player);
    BlockRef first = wall();
    BlockRef second = wall();

    assertThat(proof(first)).isTrue();
    assertThat(proof(second)).isTrue();
  }

  @Test
  void aGhastHuntingSomeoneElseProtectsNothing() {
    learn(true);
    LivingRef other = rig.zombie(5.5D, Y, 5.5D);
    target(other);
    fireAt(other);

    assertThat(proof(wall())).isFalse();
  }

  @Test
  void anOldHuntProtectsNothing() {
    GhastBulwark bulwark = learn(true);
    bulwark.getConfig().huntMillis = -1L;
    target(rig.bench.player);

    assertThat(proof(wall())).isFalse();
  }

  @Test
  void withoutGhastWardNothingIsProtected() {
    learn(false);
    target(rig.bench.player);

    assertThat(proof(wall())).isFalse();
  }

  @Test
  void aSpentWindowProtectsNothingMoreUntilItEnds() {
    learn(true);
    target(rig.bench.player);
    for (int i = 0; i < 8; i++) {
      assertThat(proof(wall())).isTrue();
    }

    target(rig.bench.player);

    assertThat(proof(wall())).isFalse();
  }

  @Test
  void anEndedWindowReopensWhileStillHunted() {
    GhastBulwark bulwark = learn(true);
    bulwark.getConfig().windowMillis = -1L;
    target(rig.bench.player);
    for (int i = 0; i < 6; i++) {
      assertThat(proof(wall())).isTrue();
    }
  }

  @Test
  void protectionEndsAfterProofMillis() {
    GhastBulwark bulwark = learn(true);
    bulwark.getConfig().proofMillisByLevel = new long[]{-1L, -1L, -1L};
    target(rig.bench.player);

    assertThat(proof(wall())).isFalse();
  }

  @Test
  void withoutAGhastBlocksStayOrdinary() {
    learn(true);

    assertThat(proof(wall())).isFalse();
  }

  @Test
  void theSeamCoversOnlyFacesOpenToAir() {
    try (RecordingAnchors anchors = new RecordingAnchors()) {
      learn(true);
      target(rig.bench.player);
      rig.bench.world.set(new BlockPos(0, Y, 3), FakeBlockState.of("stone"));
      rig.bench.world.set(new BlockPos(0, Y - 1, 2), FakeBlockState.of("stone"));

      wall();

      assertThat(anchors.live()).hasSize(1);
      int faces = anchors.live().get(0).args.integer("faces", 0);
      assertThat(faces & 1).as("up").isEqualTo(1);
      assertThat(faces & 2).as("down").isZero();
      assertThat(faces & 8).as("south").isZero();
      assertThat(faces & 4).as("north").isEqualTo(4);
    }
  }

  @Test
  void miningAProofedBlockTakesItsSeamAndItsProof() {
    try (RecordingAnchors anchors = new RecordingAnchors()) {
      learn(true);
      target(rig.bench.player);
      BlockRef block = wall();
      assertThat(anchors.live()).hasSize(1);

      rig.bench.breakBlock(block);

      assertThat(anchors.live()).isEmpty();
      assertThat(proof(block)).isFalse();
    }
  }
}
