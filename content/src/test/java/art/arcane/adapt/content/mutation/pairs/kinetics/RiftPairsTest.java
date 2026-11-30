package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Featherweight;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Rift: Carried Fall, Soft Pearl and Phase Lunge. */
class RiftPairsTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "rift", SkillRift.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void carriedFallKeepsTheFallThroughAPearlUpToTheCap() {
    k.learn(AbilitySlot.FIRST, 1, CarriedFall.class);
    k.bench.player.setOnGround(false);
    k.bench.player.setFallDistance(14F);

    teleport(TeleportCause.ENDER_PEARL);

    assertThat(k.bench.player.fallDistance()).isCloseTo(24F, within(1.0E-4F));
  }

  @Test
  void carriedFallIgnoresOtherTeleports() {
    k.learn(AbilitySlot.FIRST, 1, CarriedFall.class);
    k.bench.player.setOnGround(false);
    k.bench.player.setFallDistance(6F);

    teleport(TeleportCause.COMMAND);

    assertThat(k.bench.player.fallDistance()).isCloseTo(6F, within(1.0E-4F));
  }

  @Test
  void softPearlCutsPearlDamage() {
    k.learn(AbilitySlot.SECOND, 1, SoftPearl.class);
    k.bench.upgrade("kinetics", Featherweight.class, 1);

    EntityDamageEvent e = pearl("ender_pearl");

    assertThat(e.damage()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void softPearlLeavesOtherDamage() {
    k.learn(AbilitySlot.SECOND, 3, SoftPearl.class);
    k.bench.upgrade("kinetics", Featherweight.class, 1);

    assertThat(pearl("magic").damage()).isEqualTo(5D);
  }

  @Test
  void phaseLungeBlinksToAMobOutOfReach() {
    k.learn(AbilitySlot.THIRD, 1, PhaseLunge.class);
    k.holdSpear();
    k.zombie(0.5D, 6.5D);
    for (int z = 0; z <= 7; z++) {
      k.bench.world.set(0, Y - 1, z, "stone");
    }

    k.lunge();

    assertThat(k.bench.player.location().z()).isGreaterThan(4.5D);
  }

  @Test
  void phaseLungeLeavesAMobInReach() {
    k.learn(AbilitySlot.THIRD, 1, PhaseLunge.class);
    k.holdSpear();
    k.zombie(0.5D, 2.5D);
    for (int z = 0; z <= 7; z++) {
      k.bench.world.set(0, Y - 1, z, "stone");
    }

    k.lunge();

    assertThat(k.bench.player.location().z()).isCloseTo(0.5D, within(1.0E-9D));
  }

  private void teleport(TeleportCause cause) {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerTeleportEvent(k.bench.player, from, from.add(0D, 20D, 0D), cause));
    k.bench.advance(2);
  }

  private EntityDamageEvent pearl(String type) {
    return k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.MAGIC, Id.minecraft(type), 5D,
        FinalDamage.IDENTITY));
  }
}
