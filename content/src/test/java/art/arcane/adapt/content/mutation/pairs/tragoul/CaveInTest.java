package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Pickaxe, third ability: Cave In seals a saved player in stone underground. */
class CaveInTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theWardLastsBeyondTheStoneAndDoesNotReplaceAStrongerWard() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    bench.world.set(new BlockPos(0, Y + 6, 0), FakeBlockState.of("stone"));
    Id absorption = Id.minecraft("absorption");
    bench.player.addEffect(EffectInstance.of(absorption, 900, 4));
    RitesTestKit.lethal(bench);
    assertThat(bench.player.effect(absorption).amplifier()).isEqualTo(4);
    assertThat(bench.player.effect(absorption).durationTicks()).isEqualTo(900);
  }

  @Test
  void aSaveUndergroundClosesStoneAroundYouAndOpensItAfterTwoSeconds() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("tragoul", "pickaxe", AbilitySlot.THIRD, CaveIn.class)).isNotNull();
    bench.upgrade("tragoul", Deathless.class, 1);
    bench.world.set(new BlockPos(0, Y + 6, 0), FakeBlockState.of("stone"));

    assertThat(RitesTestKit.lethal(bench).isCancelled()).isTrue();

    assertThat(bench.world.blockAt(1, Y, 0).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(0, Y + 2, 0).type()).isEqualTo(STONE);
    assertThat(bench.player.effect(Id.minecraft("absorption")).durationTicks()).isEqualTo(340);
    assertThat(bench.world.blockAt(0, Y, 0).isAir()).isTrue();
    assertThat(TemporaryBlocks.isHeld(bench.world.blockAt(1, Y, 0))).as("no skill may mine the shell").isTrue();
    bench.advance(41);
    assertThat(bench.world.blockAt(1, Y, 0).isAir()).isTrue();
    assertThat(TemporaryBlocks.isHeld(bench.world.blockAt(1, Y, 0))).isFalse();
    assertThat(bench.world.blockAt(0, Y + 2, 0).isAir()).isTrue();
  }

  @Test
  void aShellLeftStandingByACrashIsClearedWhenItsChunkLoads() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 1);
    bench.upgrade("tragoul", Deathless.class, 1);
    bench.world.set(new BlockPos(0, Y + 6, 0), FakeBlockState.of("stone"));
    RitesTestKit.lethal(bench);
    assertThat(bench.world.blockAt(1, Y, 0).type()).isEqualTo(STONE);

    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    bench.advance(2);

    assertThat(bench.world.blockAt(1, Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y + 2, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y + 6, 0).type()).isEqualTo(STONE);
  }

  @Test
  void theTopLevelHoldsTheStoneForFourSeconds() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    bench.world.set(new BlockPos(0, Y + 6, 0), FakeBlockState.of("stone"));

    RitesTestKit.lethal(bench);
    bench.advance(61);

    assertThat(bench.world.blockAt(-1, Y + 1, 0).type()).isEqualTo(STONE);
    bench.advance(20);
    assertThat(bench.world.blockAt(-1, Y + 1, 0).isAir()).isTrue();
  }

  @Test
  void aSaveUnderOpenSkySealsNothing() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 3);
    bench.upgrade("tragoul", Deathless.class, 1);

    RitesTestKit.lethal(bench);

    assertThat(bench.world.blockAt(1, Y, 0).isAir()).isTrue();
  }

  @Test
  void aHitThatIsNotSavedSealsNothing() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 3);
    bench.world.set(new BlockPos(0, Y + 6, 0), FakeBlockState.of("stone"));

    RitesTestKit.lethal(bench);

    assertThat(bench.world.blockAt(1, Y, 0).isAir()).isTrue();
  }

  @Test
  void aSaveInsideLandYouMayNotBuildOnSealsNothing() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    bench.world.set(new BlockPos(0, Y + 6, 0), FakeBlockState.of("stone"));
    Protector noBuilding = new NoBuilding();
    AdaptApi.protection().register(noBuilding);
    try {
      RitesTestKit.lethal(bench);
    } finally {
      AdaptApi.protection().unregister(noBuilding);
    }

    assertThat(bench.world.blockAt(1, Y, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, Y + 2, 0).isAir()).isTrue();
  }

  @Test
  void miningTheShellWhileSealedDropsNothing() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.THIRD, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    bench.world.set(new BlockPos(0, Y + 6, 0), FakeBlockState.of("stone"));
    RitesTestKit.lethal(bench);

    BlockBreakEvent mined = bench.breakBlock(bench.world.blockAt(1, Y, 0));
    BlockBreakEvent other = bench.breakBlock(bench.world.blockAt(0, Y + 6, 0));

    assertThat(mined.dropItems()).isFalse();
    assertThat(other.dropItems()).isTrue();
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
