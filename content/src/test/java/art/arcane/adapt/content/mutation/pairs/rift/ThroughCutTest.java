package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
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

/** Rift leading Swords, first ability: Through Cut cuts and bleeds the creatures a blink passes through. */
class ThroughCutTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillSwords.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlinkThroughAZombieCutsItForHalfTheSwordAndStartsABleedAtTheFirstLevel() {
    bench.ability("rift", "swords", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "swords", AbilitySlot.FIRST, ThroughCut.class)).isNotNull();
    FakeLiving inPath = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 5.5D);
    FakeLiving aside = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 5.5D);

    blink();

    assertThat(inPath.damageTaken()).isCloseTo(3D, within(1.0E-9D));
    assertThat(aside.damageTaken()).isZero();
    bench.advance(5);
    assertThat(inPath.damageTaken()).isCloseTo(3.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelCutsForTheWholeSwordAndThenWaitsOutItsCooldown() {
    bench.ability("rift", "swords", AbilitySlot.FIRST, 3);
    FakeLiving inPath = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 5.5D);

    blink();
    blink();

    assertThat(inPath.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aBlinkWithoutASwordCutsNothing() {
    bench.ability("rift", "swords", AbilitySlot.FIRST, 3);
    FakeLiving inPath = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 5.5D);
    bench.player.holding(FakeItem.empty());

    blink();

    assertThat(inPath.damageTaken()).isZero();
  }

  @Test
  void aPlayerWhoHasNotLearnedItCutsNothing() {
    bench.kit.mutate("rift", "swords");
    FakeLiving inPath = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 5.5D);

    blink();

    assertThat(inPath.damageTaken()).isZero();
  }

  private void blink() {
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    RiftTeleports.phasing(bench.player, to);
    bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
  }
}
