package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Excavation, second ability: Buried Alive sinks a saved player into soft ground for a moment. */
class BuriedAliveTest {
  private static final int Y = SignatureBench.Y;
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void leavingEarlySkipsTheHealAndStillRestoresTheDirt() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("dirt");
    RitesTestKit.lethal(bench);
    double before = bench.player.health();
    bench.player.moveTo(bench.player.location().add(8D, 2D, 0D));
    bench.advance(81);
    assertThat(bench.player.health()).isEqualTo(before);
    assertThat(bench.world.blockAt(0, Y - 1, 0).type()).isEqualTo(DIRT);
  }

  @Test
  void risingFromTheRefugeHealsHalfYourMaximumHealthAtTopRank() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("dirt");
    RitesTestKit.lethal(bench);
    double before = bench.player.health();
    bench.advance(81);
    assertThat(bench.player.health()).isEqualTo(Math.min(bench.player.maxHealth(), before + bench.player.maxHealth() * 0.5D));
  }

  @Test
  void aSaveOnDirtBuriesYouAndYouClimbOutAfterTwoSeconds() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "excavation", AbilitySlot.SECOND, BuriedAlive.class)).isNotNull();
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("dirt");

    RitesTestKit.lethal(bench);

    assertThat(bench.player.location().blockY()).isEqualTo(Y - 2);
    assertThat(bench.world.blockAt(0, Y, 0).type()).isEqualTo(DIRT);
    assertThat(bench.world.blockAt(0, Y - 1, 0).isAir()).isTrue();
    bench.advance(41);
    assertThat(bench.player.location().blockY()).isEqualTo(Y);
    assertThat(bench.world.blockAt(0, Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y - 1, 0).type()).isEqualTo(DIRT);
  }

  @Test
  void groundLeftOpenByACrashIsPutBackWhenItsChunkLoads() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 1);
    bench.upgrade("tragoul", Deathless.class, 1);
    bench.world.set(new BlockPos(0, Y - 1, 0), FakeBlockState.of("dirt"));
    bench.world.set(new BlockPos(0, Y - 2, 0), FakeBlockState.of("gravel"));
    RitesTestKit.lethal(bench);
    assertThat(bench.world.blockAt(0, Y, 0).type()).isEqualTo(DIRT);

    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    bench.advance(2);

    assertThat(bench.world.blockAt(0, Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(1, Y - 1, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y - 1, 0).type()).isEqualTo(DIRT);
    assertThat(bench.world.blockAt(0, Y - 2, 0).type()).isEqualTo(Id.minecraft("gravel"));
  }

  @Test
  void theTopLevelKeepsYouDownForFourSeconds() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("sand");

    RitesTestKit.lethal(bench);
    bench.advance(61);

    assertThat(bench.player.location().blockY()).isEqualTo(Y - 2);
    bench.advance(20);
    assertThat(bench.player.location().blockY()).isEqualTo(Y);
  }

  @Test
  void aSaveOnStoneLeavesYouWhereYouStand() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("stone");

    RitesTestKit.lethal(bench);

    assertThat(bench.player.location().blockY()).isEqualTo(Y);
  }

  private void ground(String type) {
    bench.world.set(new BlockPos(0, Y - 1, 0), FakeBlockState.of(type));
    bench.world.set(new BlockPos(0, Y - 2, 0), FakeBlockState.of(type));
  }

  @Test
  void aSaveInsideLandYouMayNotBuildOnLeavesTheGroundAlone() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 1);
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("dirt");
    Protector noBuilding = new NoBuilding();
    AdaptApi.protection().register(noBuilding);
    try {
      RitesTestKit.lethal(bench);
    } finally {
      AdaptApi.protection().unregister(noBuilding);
    }

    assertThat(bench.player.location().blockY()).isEqualTo(Y);
    assertThat(bench.world.blockAt(0, Y - 1, 0).type()).isEqualTo(DIRT);
    assertThat(bench.world.blockAt(0, Y, 0).isAir()).isTrue();
  }

  @Test
  void theGroundComesBackWhenThePlayerCanNoLongerBeReached() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 1);
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("dirt");
    bench.platform.scheduler().setRejectEntityTasks(true);

    RitesTestKit.lethal(bench);
    bench.advance(41);

    assertThat(bench.world.blockAt(0, Y - 1, 0).type()).isEqualTo(DIRT);
    assertThat(bench.world.blockAt(0, Y - 2, 0).type()).isEqualTo(DIRT);
    assertThat(bench.world.blockAt(0, Y, 0).isAir()).isTrue();
  }

  @Test
  void miningTheEarthWhileBuriedDropsNothing() {
    bench.ability("tragoul", "excavation", AbilitySlot.SECOND, 1);
    bench.upgrade("tragoul", Deathless.class, 1);
    ground("dirt");
    RitesTestKit.lethal(bench);

    BlockBreakEvent mined = bench.breakBlock(bench.world.blockAt(0, Y, 0));

    assertThat(mined.dropItems()).isFalse();
  }

  /** Land where the player may neither break nor place blocks. */
  private static final class NoBuilding implements Protector {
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
      return check != ProtectionCheck.BLOCK_BREAK && check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
