package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Herbalism, second ability: Scarecrow Decoy stands longer on farmland. */
class ScarecrowDecoyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDecoyLeftOnFarmlandIsStretchedWhereItStandsAndTendsTheCrops() {
    bench.ability("stealth", "herbalism", AbilitySlot.SECOND, 1);
    bench.handler("stealth", "herbalism", AbilitySlot.SECOND, ScarecrowDecoy.class).getConfig().growChance = 1D;
    bench.world.set(0, SignatureBench.Y - 1, 0, "farmland");
    bench.world.set(1, SignatureBench.Y - 1, 0, "farmland");
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("wheat").with("age", "0"));

    EntityRef first = PairTests.decoy(bench);

    assertThat(standing().uuid()).isEqualTo(first.uuid());
    assertThat(bench.world.blockAt(1, SignatureBench.Y, 0).state().age()).isEqualTo(1);
  }

  @Test
  void aDecoyLeftOnStoneStaysAsItIs() {
    bench.ability("stealth", "herbalism", AbilitySlot.SECOND, 3);
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");

    EntityRef first = PairTests.decoy(bench);

    assertThat(standing().uuid()).isEqualTo(first.uuid());
  }

  private EntityRef standing() {
    return StealthShadowDecoy.of(bench.registry.getSkill("stealth")).activeDecoyAnchor(bench.player.uuid());
  }
}
