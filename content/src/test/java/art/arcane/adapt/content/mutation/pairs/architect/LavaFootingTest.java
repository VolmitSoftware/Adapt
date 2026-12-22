package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.content.adaptation.architect.ArchitectBlockMarks;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.testkit.FakeBlockState;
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

import java.lang.reflect.Field;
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
    assertThat(TemporaryBlocks.isHeld(lava)).as("no skill may mine the basalt").isTrue();
    rig.bench.player.moveTo(new Loc(rig.bench.world, 10.5D, SignatureBench.Y, 10.5D));
    rig.bench.advance(20 * 20 + 1);
    assertThat(lava.type()).isEqualTo(Id.minecraft("lava"));
    assertThat(TemporaryBlocks.isHeld(lava)).isFalse();
  }

  @Test
  void theMeltDeadlineReleasesTheHoldAndRecoversUnloadedBasaltOnRevisit() {
    rig.learn(AbilitySlot.FIRST, 1, LavaFooting.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    BlockRef lava = rig.block(0, SignatureBench.Y - 1, 0, "lava");
    DataKey<int[]> journal = DataKey.adapt("architect-lava-footing", DataCodecs.INT_ARRAY);
    DataHolder storedChunkData = rig.bench.world.chunkData(0, 0);
    rig.bench.player.setSneaking(true);
    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));
    assertThat(lava.type()).isEqualTo(Id.minecraft("smooth_basalt"));
    assertThat(storedChunkData.get(journal)).hasSize(1);

    rig.bench.player.moveTo(new Loc(rig.bench.world, 64.5D, SignatureBench.Y, 64.5D));
    rig.bench.world.unloadChunk(0, 0);
    rig.bench.advance(20 * 20 + 1);

    assertThat(rig.bench.world.isChunkLoaded(0, 0)).isFalse();
    assertThat(storedChunkData.get(journal)).hasSize(1);
    assertThat(lava.type()).isEqualTo(Id.minecraft("smooth_basalt"));
    assertThat(TemporaryBlocks.isHeld(lava)).isFalse();

    rig.bench.world.loadChunkAsync(0, 0).join();
    rig.bench.adapt.post(new ChunkEvent(rig.bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    rig.bench.advance(2);

    assertThat(lava.type()).isEqualTo(Id.minecraft("lava"));
    assertThat(storedChunkData.get(journal)).isNull();
  }

  @Test
  void flowingLavaIsLeftFlowing() {
    rig.learn(AbilitySlot.FIRST, 1, LavaFooting.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    BlockRef lava = rig.block(0, SignatureBench.Y - 1, 0, "lava");
    rig.bench.world.set(lava.pos(), FakeBlockState.of("lava").with("level", "3"));
    rig.bench.player.setSneaking(true);

    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));

    assertThat(lava.type()).isEqualTo(Id.minecraft("lava"));
    assertThat(lava.state().property("level")).isEqualTo("3");
  }

  @Test
  void basaltLeftByACrashMeltsWhenItsChunkLoads() throws Exception {
    LavaFooting footing = rig.learn(AbilitySlot.FIRST, 1, LavaFooting.class);
    rig.bench.upgrade("architect", Skyhook.class, 3);
    BlockRef lava = rig.block(0, SignatureBench.Y - 1, 0, "lava");
    rig.bench.world.set(lava.pos(), FakeBlockState.of("lava").with("level", "0"));
    rig.bench.player.setSneaking(true);
    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));
    assertThat(lava.type()).isEqualTo(Id.minecraft("smooth_basalt"));
    Field marks = LavaFooting.class.getDeclaredField("basalt");
    marks.setAccessible(true);
    ((ArchitectBlockMarks) marks.get(footing)).clear();

    rig.bench.adapt.post(new ChunkEvent(rig.bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    rig.bench.advance(2);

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

  @Test
  void theCrustGoesOutOnEnteringACellThenOnlyAsAFiveTickRefresh() {
    BlockRef cell = rig.bench.world.blockAt(0, SignatureBench.Y - 1, 0);
    BlockRef next = rig.bench.world.blockAt(1, SignatureBench.Y - 1, 0);
    LavaFooting.Crust sent = new LavaFooting.Crust(cell, 1_000L);

    assertThat(LavaFooting.sends(null, cell, 1_000L)).isTrue();
    assertThat(LavaFooting.sends(sent, cell, 1_050L)).isFalse();
    assertThat(LavaFooting.sends(sent, cell, 1_200L)).isFalse();
    assertThat(LavaFooting.sends(sent, cell, 1_250L)).isTrue();
    assertThat(LavaFooting.sends(sent, next, 1_050L)).isTrue();
  }
}
