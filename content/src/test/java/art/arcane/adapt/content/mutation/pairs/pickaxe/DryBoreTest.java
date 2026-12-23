package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.engine.protection.ProtectionProbePort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Seaborne, first ability: Dry Bore keeps water out of bored faces. */
class DryBoreTest {
  private static final Id WATER = Id.minecraft("water");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillSeaborne.class));
    bench.kit.mutate("pickaxe", "seaborne");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
    bench.player.setSneaking(true);
    bench.world.set(0, 60, 1, "stone").set(0, 61, 1, "stone").set(1, 61, 1, "water");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void waterFlowingIntoABoredFaceIsPushedOutAgain() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.FIRST, 1);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));
    bench.world.set(0, 61, 1, "water");
    bench.advance(25);

    assertThat(bench.world.blockAt(0, 61, 1).isAir()).isTrue();
  }

  @Test
  void losingTheAbilityLetsTheWaterBackIn() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.FIRST, 1);
    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));
    bench.advance(25);

    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.FIRST, 0);
    bench.world.set(0, 61, 1, "water");
    bench.advance(25);

    assertThat(bench.world.blockAt(0, 61, 1).type()).isEqualTo(WATER);
  }

  @Test
  void withoutTheAbilityTheWaterComesIn() {
    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));
    bench.world.set(0, 61, 1, "water");
    bench.advance(25);

    assertThat(bench.world.blockAt(0, 61, 1).type()).isEqualTo(WATER);
  }

  @Test
  void aFaceInLandYouMayNotBreakIsLeftToTheWater() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.FIRST, 1);
    AdaptPorts.install(ProtectionProbePort.class, new ProtectionProbePort() {
      @Override
      public boolean probeBreak(PlayerRef actor, BlockRef target) {
        return !(target.x() == 0 && target.y() == 61 && target.z() == 1);
      }
    });
    try {
      PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));
      bench.world.set(0, 61, 1, "water");
      bench.advance(25);

      assertThat(bench.world.blockAt(0, 61, 1).type()).isEqualTo(WATER);
    } finally {
      AdaptPorts.uninstall(ProtectionProbePort.class);
    }
  }
}
