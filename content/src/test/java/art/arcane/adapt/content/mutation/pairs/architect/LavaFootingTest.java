package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Nether, first ability: Lava Footing lays basalt over lava that melts back. */
class LavaFootingTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void sneakingOverLavaLaysBasaltThatMeltsAfterYouLeave() {
    rig.learn(AbilitySlot.FIRST, 1, LavaFooting.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    BlockRef lava = rig.block(0, SignatureBench.Y - 1, 0, "lava");
    rig.bench.player.setSneaking(true);

    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));

    assertThat(lava.type()).isEqualTo(Id.minecraft("smooth_basalt"));
    rig.bench.player.moveTo(new Loc(rig.bench.world, 10.5D, SignatureBench.Y, 10.5D));
    rig.bench.advance(20 * 20 + 1);
    assertThat(lava.type()).isEqualTo(Id.minecraft("lava"));
  }

  @Test
  void theBasaltCannotBeMined() {
    rig.learn(AbilitySlot.FIRST, 1, LavaFooting.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    BlockRef lava = rig.block(0, SignatureBench.Y - 1, 0, "lava");
    rig.bench.player.setSneaking(true);
    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));

    assertThat(rig.bench.breakBlock(lava).isCancelled()).isTrue();
  }
}
