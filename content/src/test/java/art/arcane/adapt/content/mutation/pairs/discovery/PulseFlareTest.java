package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Ranged, second ability: Pulse Flare fires a flare toward the pulse's structure. */
class PulseFlareTest {
  private static final Id ARROW = Id.minecraft("arrow");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillRanged.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryCartographerPulse.ID, 1);
    bench.world.nearestStructure(Id.minecraft("jigsaw"), new Loc(bench.world, 500D, 70D, 0D));
    bench.player.inventory().setItem(1, FakeItem.tool("bow", 384));
    bench.player.inventory().setItem(9, new FakeItem(ARROW, 4));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPulseWithABowFiresOneArrow() {
    bench.ability("discovery", "ranged", AbilitySlot.SECOND, 1);

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.inventory().item(9).amount()).isEqualTo(3);
  }

  @Test
  void theTopLevelFlareBurnsLonger() {
    bench.ability("discovery", "ranged", AbilitySlot.SECOND, 3);
    PulseFlare flare = bench.handler("discovery", "ranged", AbilitySlot.SECOND, PulseFlare.class);

    assertThat(flare.flareTicks(3)).isGreaterThan(flare.flareTicks(1));
  }

  @Test
  void aPulseWithABowInTheHotbarNeedsNothingInTheOffHand() {
    bench.ability("discovery", "ranged", AbilitySlot.SECOND, 1);

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
    assertThat(bench.player.inventory().item(9).amount()).isEqualTo(3);
  }

  @Test
  void aPulseWithABowInTheOffHandStillFiresOneArrow() {
    bench.ability("discovery", "ranged", AbilitySlot.SECOND, 1);
    bench.player.inventory().setItem(1, FakeItem.empty());
    bench.player.inventory().setOffHand(FakeItem.tool("bow", 384));

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.inventory().item(9).amount()).isEqualTo(3);
  }

  @Test
  void aPulseWithACrossbowInTheInventoryFiresOneArrow() {
    bench.ability("discovery", "ranged", AbilitySlot.SECOND, 1);
    bench.player.inventory().setItem(1, FakeItem.empty());
    bench.player.inventory().setItem(20, FakeItem.tool("crossbow", 465));

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.inventory().item(9).amount()).isEqualTo(3);
  }

  @Test
  void aPulseWithABowButNoArrowFiresNothing() {
    bench.ability("discovery", "ranged", AbilitySlot.SECOND, 1);
    bench.player.inventory().setItem(9, FakeItem.empty());

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.inventory().item(1).type()).isEqualTo(Id.minecraft("bow"));
    assertThat(DiscoveryBench.carried(bench)).isEqualTo(2);
  }

  @Test
  void aPulseWithArrowsButNoBowFiresNothing() {
    bench.ability("discovery", "ranged", AbilitySlot.SECOND, 3);
    bench.player.inventory().setItem(1, FakeItem.empty());

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.inventory().item(9).amount()).isEqualTo(4);
  }
}
