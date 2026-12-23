package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.RedstonePort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Ranged, third ability: Signal Arrow sends a Wireless Redstone pulse from a placed lever or button it hits. */
class SignalArrowTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ArchitectRig rig;
  private final List<BlockRef> signals = new CopyOnWriteArrayList<>();

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "ranged", SkillRanged.class);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(RedstonePort.class, new RedstonePort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public boolean pulse(BlockRef target, int power, int ticks) {
        signals.add(target);
        return true;
      }
    });
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(RedstonePort.class);
    rig.close();
  }

  private BlockRef component(int z, String type, boolean placed) {
    rig.bench.world.set(new BlockPos(0, Y, z), FakeBlockState.of(type).with("powered", "false").with("face", "floor"));
    BlockRef block = rig.bench.world.blockAt(0, Y, z);
    if (placed) {
      XpProvenance.recordPlacement(block, null);
    }
    return block;
  }

  private FakeProjectile shot(String type, EntityRef shooter) {
    FakeProjectile shot = rig.bench.world.add(new FakeProjectile(Id.minecraft(type), new Loc(rig.bench.world, 0.5D, Y + 0.5D, 2.5D)));
    shot.setShooter(shooter);
    return shot;
  }

  /** The arrow flies through the component and sticks in the floor below it. */
  private void hit(BlockRef block, FakeProjectile shot) {
    rig.bench.adapt.post(new ProjectileHitEvent(shot, null, block.relative(BlockFace.DOWN), BlockFace.UP));
    rig.bench.advance(2);
  }

  private void arrow(BlockRef block) {
    hit(block, shot("arrow", rig.bench.player));
  }

  @Test
  void anArrowOnAPlacedLeverSendsAPulseWithNoRemoteAndLeavesTheLeverAsItWas() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    BlockRef lever = component(10, "lever", true);

    arrow(lever);

    assertThat(signals).extracting(BlockRef::pos).containsExactly(lever.pos());
    assertThat(lever.state().property("powered")).isEqualTo("false");
  }

  @Test
  void anArrowOnAPlacedStoneButtonSendsAPulse() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    BlockRef button = component(10, "stone_button", true);

    arrow(button);

    assertThat(signals).extracting(BlockRef::pos).containsExactly(button.pos());
  }

  @Test
  void anArrowOnAnotherFaceOfTheSupportSendsNothing() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    rig.bench.world.set(new BlockPos(0, Y, 10), FakeBlockState.of("lever").with("powered", "false").with("face", "wall")
        .with("facing", "north"));
    BlockRef lever = rig.bench.world.blockAt(0, Y, 10);
    XpProvenance.recordPlacement(lever, null);

    rig.bench.adapt.post(new ProjectileHitEvent(shot("arrow", rig.bench.player), null, lever.relative(BlockFace.SOUTH), BlockFace.UP));
    rig.bench.advance(2);
    assertThat(signals).isEmpty();

    rig.bench.adapt.post(new ProjectileHitEvent(shot("arrow", rig.bench.player), null, lever.relative(BlockFace.SOUTH), BlockFace.NORTH));
    rig.bench.advance(2);
    assertThat(signals).extracting(BlockRef::pos).containsExactly(lever.pos());
  }

  @Test
  void aLeverWithoutAPlacementStampSendsNothing() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    BlockRef lever = component(10, "lever", false);

    arrow(lever);

    assertThat(signals).isEmpty();
  }

  @Test
  void aLeverBeyondTheLevelReachSendsNothing() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    BlockRef lever = component(44, "lever", true);

    arrow(lever);

    assertThat(signals).isEmpty();
  }

  @Test
  void aWoodenButtonIsLeftToVanilla() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    BlockRef button = component(10, "oak_button", true);

    arrow(button);

    assertThat(signals).isEmpty();
  }

  @Test
  void aLeverTheProtectionDeniesSendsNothing() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    BlockRef lever = component(10, "lever", true);
    rig.bench.platform.protection().deny(true);

    arrow(lever);

    assertThat(signals).isEmpty();
  }

  @Test
  void aSnowballOrAMobsArrowDoesNothing() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    BlockRef lever = component(10, "lever", true);

    hit(lever, shot("snowball", rig.bench.player));
    hit(lever, shot("arrow", rig.zombie(3.5D, Y, 3.5D)));

    assertThat(signals).isEmpty();
  }

  @Test
  void aSecondHitInsideTheCooldownDoesNothing() {
    rig.learn(AbilitySlot.THIRD, 1, SignalArrow.class);
    BlockRef lever = component(10, "lever", true);

    arrow(lever);
    arrow(lever);

    assertThat(signals).hasSize(1);
  }
}
