package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import java.util.ArrayList;
import java.util.List;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Kinetics, third ability: Braced Block guards blocks placed after a smash. */
class BracedBlockTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "kinetics", SkillKinetics.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aBlockPlacedRightAfterASmashSurvivesABlast() {
    rig.learn(AbilitySlot.THIRD, 1, BracedBlock.class);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 2.5D);
    rig.bench.player.holding(FakeItem.of("mace"));
    rig.bench.adapt.post(new EntityAttemptSmashAttackEvent(rig.bench.player, zombie, FakeItem.of("mace"), true, UseResult.DEFAULT));
    BlockRef wall = rig.place(3, SignatureBench.Y, 3, "stone");
    List<BlockRef> blasted = new ArrayList<>(List.of(wall));

    EntityExplodeEvent blast = rig.bench.adapt.post(new EntityExplodeEvent(zombie, wall.location(), blasted, 1F));

    assertThat(blast.blocks()).isEmpty();
  }

  @Test
  void aPlainMaceHitOpensNoBrace() {
    rig.learn(AbilitySlot.THIRD, 3, BracedBlock.class);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 2.5D);
    rig.bench.player.holding(FakeItem.of("mace"));
    rig.bench.adapt.post(new EntityAttemptSmashAttackEvent(rig.bench.player, zombie, FakeItem.of("mace"), false, UseResult.DEFAULT));
    BlockRef wall = rig.place(3, SignatureBench.Y, 3, "stone");
    List<BlockRef> blasted = new ArrayList<>(List.of(wall));

    EntityExplodeEvent blast = rig.bench.adapt.post(new EntityExplodeEvent(zombie, wall.location(), blasted, 1F));

    assertThat(blast.blocks()).containsExactly(wall);
  }

  @Test
  void withoutASmashBlocksAreNotBraced() {
    rig.learn(AbilitySlot.THIRD, 3, BracedBlock.class);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 2.5D);
    BlockRef wall = rig.place(3, SignatureBench.Y, 3, "stone");
    List<BlockRef> blasted = new ArrayList<>(List.of(wall));

    EntityExplodeEvent blast = rig.bench.adapt.post(new EntityExplodeEvent(zombie, wall.location(), blasted, 1F));

    assertThat(blast.blocks()).containsExactly(wall);
  }
}
