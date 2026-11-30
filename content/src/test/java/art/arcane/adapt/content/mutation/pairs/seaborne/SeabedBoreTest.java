package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Excavation, first ability: Seabed Bore tunnels a Hydro Jet through soft ground. */
class SeabedBoreTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillExcavation.class, "excavation");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aJetLandsTheEffect() {
    sea.ability(AbilitySlot.FIRST, 1, SeabedBore.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    for (int x = 1; x <= 6; x++) {
      sea.bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of("sand"));
    }
    sea.jet();
    sea.bench.advance(3);

    assertThat(sea.bench.count(Id.minecraft("sand"))).isEqualTo(2);
    assertThat(sea.bench.world.blockAt(new BlockPos(1, SignatureBench.Y, 0)).type()).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void withoutMaelstromThereIsNoJet() {
    sea.ability(AbilitySlot.FIRST, 3, SeabedBore.class);
    for (int x = 1; x <= 6; x++) {
      sea.bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of("sand"));
    }
    sea.jet();
    sea.bench.advance(3);

    assertThat(sea.bench.count(Id.minecraft("sand"))).isZero();
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNothing() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    for (int x = 1; x <= 6; x++) {
      sea.bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of("sand"));
    }
    sea.jet();
    sea.bench.advance(3);

    assertThat(sea.bench.count(Id.minecraft("sand"))).isZero();
  }
}
