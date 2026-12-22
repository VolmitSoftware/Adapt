package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Swords, first ability: Studied Strike turns a studied creature's next hit into a finishing blow. */
class StudiedStrikeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillSwords.class));
    zombie = DiscoveryMob.zombie(bench, 0.5D, 3.5D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStudiedCreatureTakesAFinishingBlow() {
    study(1);

    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isCloseTo(13.5D, within(1.0E-6D));
    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void theTopLevelStudiesFaster() {
    bench.ability("discovery", "swords", AbilitySlot.FIRST, 3);
    StudiedStrike strike = bench.handler("discovery", "swords", AbilitySlot.FIRST, StudiedStrike.class);

    assertThat(strike.studyMillis(3)).isLessThan(strike.studyMillis(1));
  }

  @Test
  void anUnstudiedCreatureTakesAPlainHit() {
    bench.ability("discovery", "swords", AbilitySlot.FIRST, 3);

    assertThat(bench.kit.hit(bench.player, zombie, 10D, false).damage()).isCloseTo(10D, within(1.0E-6D));
  }

  private void study(int level) {
    bench.ability("discovery", "swords", AbilitySlot.FIRST, level);
    StudiedStrike strike = bench.handler("discovery", "swords", AbilitySlot.FIRST, StudiedStrike.class);
    strike.getConfig().studyMillisByLevel = new long[]{0L, 0L, 0L};
    strike.onTick();
    bench.advance(2);
  }

  @Test
  void thePlainBlowShowsSixCritsAndNoSweep() {
    bench.platform.fx().clear();

    study(1);
    bench.platform.fx().clear();
    bench.kit.hit(bench.player, zombie, 10D, false);

    assertThat(bench.platform.fx().particles()).anyMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("crit")) && p.count() == 6);
    assertThat(bench.platform.fx().particles()).noneMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("crit")) && p.count() == 12);
    assertThat(bench.platform.fx().particles()).noneMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("sweep_attack")));
  }
}
