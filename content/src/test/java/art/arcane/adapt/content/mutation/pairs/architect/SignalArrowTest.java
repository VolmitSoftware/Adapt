package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectWirelessRedstone;
import art.arcane.adapt.content.item.BoundRedstoneTorch;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Ranged, third ability: Signal Arrow fires your remote from your target block. */
class SignalArrowTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "ranged", SkillRanged.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void anArrowOnYourTargetBlockPulsesTheBoundLever() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    rig.adaptation("architect", ArchitectWirelessRedstone.class, 1);
    BlockRef target = rig.place(0, SignatureBench.Y, 10, "target");
    lever();

    rig.bench.adapt.post(new ProjectileHitEvent(arrow(), null, target, BlockFace.NORTH));
    rig.bench.advance(2);

    assertThat(rig.bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void someoneElsesTargetBlockSendsNothing() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    rig.adaptation("architect", ArchitectWirelessRedstone.class, 1);
    BlockRef target = rig.block(0, SignatureBench.Y, 10, "target");
    lever();

    rig.bench.adapt.post(new ProjectileHitEvent(arrow(), null, target, BlockFace.NORTH));
    rig.bench.advance(2);

    assertThat(rig.bench.player.heardSounds()).isEmpty();
  }

  @Test
  void aRemoteInTheOffHandIsSentOnceSoTheSecondRemoteGetsItsTurn() {
    Loc offHandLever = new Loc(rig.bench.world, 4, SignatureBench.Y, 4);
    Loc packedLever = new Loc(rig.bench.world, -4, SignatureBench.Y, 4);
    rig.bench.player.inventory().setOffHand(BoundRedstoneTorch.withData(offHandLever, BlockFace.UP));
    rig.bench.player.inventory().setItem(3, BoundRedstoneTorch.withData(packedLever, BlockFace.UP));

    List<ItemRef> remotes = Remotes.bound(rig.bench.player, 32D);

    assertThat(remotes).extracting(Remotes::target).containsExactly(offHandLever, packedLever);
  }

  private void lever() {
    rig.bench.world.set(new BlockPos(4, SignatureBench.Y, 4), FakeBlockState.of("lever").with("powered", "false").with("face", "floor"));
    rig.bench.player.inventory().setItem(3, BoundRedstoneTorch.withData(new Loc(rig.bench.world, 4, SignatureBench.Y, 4), BlockFace.UP));
  }

  private FakeProjectile arrow() {
    FakeProjectile arrow = rig.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(rig.bench.world, 0.5D, SignatureBench.Y + 0.5D, 9.9D)));
    arrow.setShooter(rig.bench.player);
    return arrow;
  }
}
