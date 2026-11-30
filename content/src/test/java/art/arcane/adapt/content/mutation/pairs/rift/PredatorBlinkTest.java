package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Hunter, first ability: Predator Blink opens a fight partway up the Apex Predator ramp. */
class PredatorBlinkTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillHunter.class));
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    bench.platform.host().track(zombie);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstHitAfterABlinkStartsHalfwayUpTheRampAtTheFirstLevel() {
    bench.ability("rift", "hunter", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "hunter", AbilitySlot.FIRST, PredatorBlink.class)).isNotNull();
    bench.upgrade("hunter", ApexPredator.class, 1);
    double plain = bench.kit.hit(bench.player, other(), 4D, false).damage();

    blink();
    double opened = bench.kit.hit(bench.player, zombie, 4D, false).damage();

    assertThat(plain).isCloseTo(4D, within(1.0E-9D));
    assertThat(opened).isCloseTo(4D * (1D + (2D * 0.08D)), within(1.0E-9D));
  }

  @Test
  void theTopLevelStartsAtTheCapAndLaysATrail() {
    bench.ability("rift", "hunter", AbilitySlot.FIRST, 3);
    ApexPredator apex = bench.upgrade("hunter", ApexPredator.class, 1);
    StalkersTrail trail = bench.upgrade("hunter", StalkersTrail.class, 1);
    int cap = apex.getRampCap(1);

    blink();
    double opened = bench.kit.hit(bench.player, zombie, 4D, false).damage();

    assertThat(opened).isCloseTo(4D * (1D + ((cap - 1) * 0.08D)), within(1.0E-9D));
    assertThat(trail.trailedPrey(bench.player)).isSameAs(zombie);
  }

  @Test
  void aHitWithoutABlinkOrWithoutTheAbilityRampsAsUsual() {
    bench.ability("rift", "hunter", AbilitySlot.FIRST, 3);
    bench.upgrade("hunter", ApexPredator.class, 1);
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).as("no blink").isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aPlayerWhoHasNotLearnedItRampsAsUsual() {
    bench.kit.mutate("rift", "hunter");
    bench.upgrade("hunter", ApexPredator.class, 1);

    blink();

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isCloseTo(4D, within(1.0E-9D));
  }

  private FakeLiving other() {
    FakeLiving other = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    bench.platform.host().track(other);
    return other;
  }

  private void blink() {
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 1.5D);
    RiftTeleports.phasing(bench.player, to);
    bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
  }
}
