package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Seaborne, third ability: Quench Strike seals lava a wet miner opens. */
class QuenchStrikeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillSeaborne.class));
    bench.kit.mutate("pickaxe", "seaborne");
    PickaxeKit.pickaxe(bench);
    bench.world.set(0, 60, 3, "stone");
    bench.world.set(new BlockPos(1, 60, 3), FakeBlockState.of("lava").with("level", "0"));
    bench.world.set(new BlockPos(-1, 60, 3), FakeBlockState.of("lava").with("level", "3"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aWetMinerQuenchesTheSourceToObsidianAndTheFlowToCobblestone() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.THIRD, 2);
    bench.player.setInWater(true);

    bench.breakBlock(bench.world.blockAt(0, 60, 3));

    assertThat(bench.world.blockAt(1, 60, 3).type()).isEqualTo(Id.minecraft("obsidian"));
    assertThat(bench.world.blockAt(-1, 60, 3).type()).isEqualTo(Id.minecraft("cobblestone"));
  }

  @Test
  void aDryMinerLeavesTheLava() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.THIRD, 3);

    bench.breakBlock(bench.world.blockAt(0, 60, 3));

    assertThat(bench.world.blockAt(1, 60, 3).type()).isEqualTo(Id.minecraft("lava"));
  }

  @Test
  void aMinerOutOfWaterForTenSecondsStillQuenches() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.THIRD, 2);
    swim();

    bench.breakBlock(bench.world.blockAt(0, 60, 3));

    assertThat(bench.world.blockAt(1, 60, 3).type()).isEqualTo(Id.minecraft("obsidian"));
  }

  @Test
  void afterTheMemoryRunsOutNothingIsQuenched() throws InterruptedException {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.THIRD, 2);
    bench.handler("pickaxe", "seaborne", AbilitySlot.THIRD, QuenchStrike.class).getConfig().wetMemoryMillis = 10L;
    swim();
    Thread.sleep(30L);

    bench.breakBlock(bench.world.blockAt(0, 60, 3));

    assertThat(bench.world.blockAt(1, 60, 3).type()).isEqualTo(Id.minecraft("lava"));
  }

  @Test
  void aProtectedLavaBlockIsLeft() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.THIRD, 3);
    swim();
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                            @Nullable Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != 1;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      bench.breakBlock(bench.world.blockAt(0, 60, 3));
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.world.blockAt(1, 60, 3).type()).isEqualTo(Id.minecraft("lava"));
    assertThat(bench.world.blockAt(-1, 60, 3).type()).isEqualTo(Id.minecraft("cobblestone"));
  }

  /** A swim that ends: the player moves while in water, then climbs out dry. */
  private void swim() {
    bench.player.setInWater(true);
    bench.adapt.post(new PlayerMoveEvent(bench.player, bench.player.location(), bench.player.location()));
    bench.player.setInWater(false);
  }
}
