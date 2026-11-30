package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectWirelessRedstone;
import art.arcane.adapt.content.item.BoundRedstoneTorch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Chronos, second ability: Delay Fuse sends a remote pulse later. */
class DelayFuseTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "chronos", SkillChronos.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void theRemoteWithAClockPulsesOnlyAfterTheDelay() {
    rig.learn(AbilitySlot.SECOND, 1, DelayFuse.class);
    rig.adaptation("architect", ArchitectWirelessRedstone.class, 1);
    rig.bench.world.set(new BlockPos(4, SignatureBench.Y, 4), FakeBlockState.of("lever").with("powered", "false").with("face", "floor"));
    rig.bench.player.holding(BoundRedstoneTorch.withData(new Loc(rig.bench.world, 4, SignatureBench.Y, 4), BlockFace.UP));
    rig.bench.player.inventory().setOffHand(FakeItem.of("clock"));

    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    rig.bench.advance(2);
    String early = rig.bench.world.blockAt(4, SignatureBench.Y, 4).state().property("powered");
    rig.bench.advance(5 * 20);

    assertThat(early).isEqualTo("false");
    assertThat(rig.bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void topLevelRepeatsThePulse() {
    DelayFuse fuse = rig.learn(AbilitySlot.SECOND, 3, DelayFuse.class);

    assertThat(PairAbility.byLevel(fuse.getConfig().repeatsByLevel, 3)).isEqualTo(5);
  }
}
