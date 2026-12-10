package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeAnimals;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Axes, third ability: Quiet Woodcutter lets you chop unseen without alerting hunters. */
class QuietWoodcutterTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void choppingWhileMeldedDropsTheHunt() {
    bench.ability("stealth", "axes", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "axes", AbilitySlot.THIRD, QuietWoodcutter.class)).isNotNull();
    StealthPairMob hunter = StealthPairMob.at(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    PairTests.meld(bench);
    hunter.setTarget(bench.player);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_axe")));

    chop();
    bench.advance(2);

    assertThat(hunter.target()).isNull();
    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void choppingWhileMeldedKeepsAProvokedHunterOff() {
    bench.ability("stealth", "axes", AbilitySlot.THIRD, 1);
    StealthPairMob hunter = StealthPairMob.at(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    FakeAnimals animals = bench.platform.host().animals();
    animals.provoke(hunter, bench.player);
    PairTests.meld(bench);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_axe")));

    chop();
    bench.advance(2);
    animals.tickTargeting(hunter);

    assertThat(hunter.target()).isNull();
  }

  @Test
  void choppingInTheOpenAlertsAsUsual() {
    bench.ability("stealth", "axes", AbilitySlot.THIRD, 3);
    StealthPairMob hunter = StealthPairMob.at(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    hunter.setTarget(bench.player);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_axe")));

    chop();
    bench.advance(2);

    assertThat(hunter.target()).isSameAs(bench.player);
  }

  private void chop() {
    BlockPos log = new BlockPos(1, SignatureBench.Y, 0);
    bench.world.set(log, FakeBlockState.of("oak_log"));
    bench.breakBlock(bench.world.blockAt(log));
  }
}
