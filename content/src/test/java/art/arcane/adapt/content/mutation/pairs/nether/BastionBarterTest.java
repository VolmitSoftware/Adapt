package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BastionBarterTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillDiscovery.class, "discovery");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aCreditedBarterCanPayBastionTreasureInstead() {
    BastionBarter ability = nether.learn(AbilitySlot.FIRST, 1, BastionBarter.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    assertThat(NetherBench.types(nether.barter("gravel").outcome())).hasSize(1).doesNotContain(Id.minecraft("gravel"));
  }

  @Test
  void explorersLuckRaisesTheChance() {
    BastionBarter ability = nether.learn(AbilitySlot.FIRST, 1, BastionBarter.class);
    ability.getConfig().chanceByLevel = new double[]{0.5D, 0.5D, 0.5D};
    ability.getConfig().explorersLuckBoost = 2D;
    nether.bench.upgrade("discovery", ExplorersLuck.class, 1);

    assertThat(NetherBench.types(nether.barter("gravel").outcome())).doesNotContain(Id.minecraft("gravel"));
  }

  @Test
  void aPlayerWithoutItGetsThePlainBarter() {
    nether.mutateOnly();

    assertThat(NetherBench.types(nether.barter("gravel").outcome())).containsExactly(Id.minecraft("gravel"));
  }
}
