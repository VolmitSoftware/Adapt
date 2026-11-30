package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftDescent;
import art.arcane.adapt.content.adaptation.rift.upgraded.Voidborn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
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

/** Rift leading Kinetics, third ability: Anchor Rift turns a Voidborn levitation release with a mace into a landing smash. */
class AnchorRiftTest {
  private static final double HIGH = SignatureBench.Y + 19D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void droppingOutOfLevitationWithAMaceSmashesTheLandingUpToTheFirstLevelCap() {
    bench.ability("rift", "kinetics", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "kinetics", AbilitySlot.THIRD, AnchorRift.class)).isNotNull();
    bench.player.holding(new FakeItem(Id.minecraft("mace"), 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    release();
    assertThat(bench.player.effect(RiftDescent.LEVITATION)).isNull();
    land();

    assertThat(zombie.damageTaken()).isCloseTo(8D * 0.75D, within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelCountsSixteenBlocks() {
    bench.ability("rift", "kinetics", AbilitySlot.THIRD, 3);
    bench.player.holding(new FakeItem(Id.minecraft("mace"), 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    release();
    land();

    assertThat(zombie.damageTaken()).isCloseTo(16D * 0.75D, within(1.0E-9D));
  }

  @Test
  void withoutAMaceTheReleaseIsAPlainFall() {
    bench.ability("rift", "kinetics", AbilitySlot.THIRD, 3);
    bench.player.holding(new FakeItem(Id.minecraft("iron_sword"), 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    release();
    land();

    assertThat(zombie.damageTaken()).isZero();
  }

  private void release() {
    bench.upgrade("rift", Voidborn.class, 1);
    bench.player.moveTo(new Loc(bench.world, 0.5D, HIGH, 0.5D));
    bench.player.setOnGround(false);
    bench.player.addEffect(EffectInstance.of(RiftDescent.LEVITATION, 200, 0));
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private void land() {
    Loc from = bench.player.location();
    Loc mid = from.withY(HIGH - 4D);
    bench.player.moveTo(mid);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, mid));
    Loc ground = from.withY(SignatureBench.Y);
    bench.player.moveTo(ground);
    bench.player.setOnGround(true);
    bench.adapt.post(new PlayerMoveEvent(bench.player, mid, ground));
  }
}
