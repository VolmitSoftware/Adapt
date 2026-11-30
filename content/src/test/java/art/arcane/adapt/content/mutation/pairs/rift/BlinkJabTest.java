package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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

/** Rift leading Unarmed, first ability: Blink Jab lands a blink behind a nearby mob and powers up the next punch. */
class BlinkJabTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlinkTowardANearbyMobLandsBehindItAndTheNextPunchHitsHarder() {
    bench.ability("rift", "unarmed", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "unarmed", AbilitySlot.FIRST, BlinkJab.class)).isNotNull();
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 3.5D);

    PlayerTeleportEvent e = blink();

    assertThat(e.to().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(e.to().z()).isCloseTo(4.6D, within(1.0E-9D));
    assertThat(RiftMoves.isBlink(e)).isTrue();

    bench.player.moveTo(e.to());
    EntityDamageByEntityEvent punch = bench.kit.hit(bench.player, zombie, 4D, false);
    assertThat(punch.damage()).isCloseTo(5.6D, within(1.0E-9D));
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).as("only the first punch").isEqualTo(4D);
  }

  @Test
  void aMobBeyondTheRangeLeavesTheBlinkAlone() {
    bench.ability("rift", "unarmed", AbilitySlot.FIRST, 1);
    MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 6D);

    assertThat(blink().to().z()).isCloseTo(10.5D, within(1.0E-9D));

    bench.kit.learn("rift", "unarmed", AbilitySlot.FIRST, 3);
    assertThat(blink().to().z()).as("level 3 reaches 6 blocks").isCloseTo(7.1D, within(1.0E-9D));
  }

  @Test
  void aPunchWithAWeaponGetsNoBonus() {
    bench.ability("rift", "unarmed", AbilitySlot.FIRST, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 3.5D);
    blink();
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  @Test
  void aPlayerWhoHasNotLearnedItBlinksAsUsual() {
    bench.kit.mutate("rift", "unarmed");
    MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 3.5D);

    assertThat(blink().to().z()).isCloseTo(10.5D, within(1.0E-9D));
  }

  private PlayerTeleportEvent blink() {
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y, 10.5D);
    RiftTeleports.blinking(bench.player, to);
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to, TeleportCause.PLUGIN));
  }
}
