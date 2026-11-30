package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Ranged, first ability: Decoy Archer shoots your arrows at the mobs your decoy draws. */
class DecoyArcherTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id ARROW = Id.minecraft("arrow");

  @Test
  void theDecoyShootsOneOfYourArrowsAtAMobItDraws() {
    bench.ability("stealth", "ranged", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "ranged", AbilitySlot.FIRST, DecoyArcher.class)).isNotNull();
    bench.player.inventory().addItem(bench.platform.host().items().create(ARROW).copyWithAmount(10));
    StealthPairMob mob = StealthPairMob.at(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    FakeLiving decoy = PairTests.decoy(bench);
    mob.setTarget(decoy);

    bench.advance(20);

    assertThat(bench.player.inventory().contains(ARROW, 10)).isFalse();
    assertThat(bench.player.inventory().contains(ARROW, 9)).isTrue();
  }

  @Test
  void withoutArrowsTheDecoyDoesNotShoot() {
    bench.ability("stealth", "ranged", AbilitySlot.FIRST, 3);
    StealthPairMob mob = StealthPairMob.at(bench.world, 6.5D, SignatureBench.Y, 0.5D);
    FakeLiving decoy = PairTests.decoy(bench);
    mob.setTarget(decoy);

    bench.advance(41);

    assertThat(bench.world.items()).isEmpty();
  }
}
