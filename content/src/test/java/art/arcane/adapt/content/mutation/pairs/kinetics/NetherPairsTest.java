package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.adaptation.nether.upgraded.Brimstone;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Nether: Hot Landing, Burning Lance and Quake Shelter. */
class NetherPairsTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void hotLandingRingsTheImpactWithFireAndBurnsMobs() {
    k.learn(AbilitySlot.FIRST, 1, HotLanding.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.holdMace();
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        k.bench.world.set(x, Y - 1, z, "netherrack");
      }
    }
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(k.bench.world.blockAt(2, Y, 0).type()).isEqualTo(Id.minecraft("fire"));
    assertThat(zombie.fireTicks()).isGreaterThanOrEqualTo(40);
  }

  @Test
  void hotLandingReadsTheFloorUnderASmashStillInTheAir() {
    k.learn(AbilitySlot.FIRST, 1, HotLanding.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.holdMace();
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        k.bench.world.set(x, Y - 1, z, "netherrack");
      }
    }
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    k.bench.player.moveTo(k.bench.player.location().add(0D, 1.6D, 0D));

    k.smash(zombie, 4F);

    assertThat(k.bench.world.blockAt(2, Y, 0).type()).as("the smash lands before the feet reach the floor")
        .isEqualTo(Id.minecraft("fire"));
  }

  @Test
  void burningLancePassesYourFlamesOn() {
    k.learn(AbilitySlot.SECOND, 1, BurningLance.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    k.bench.player.setFireTicks(100);
    FakeLiving zombie = k.zombie(0.5D, 2.5D);
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);

    assertThat(zombie.fireTicks()).isGreaterThanOrEqualTo(60);
  }

  @Test
  void quakeShelterSoftensABlastDuringTheBrace() {
    k.learn(AbilitySlot.THIRD, 1, QuakeShelter.class);
    k.bench.upgrade("nether", Brimstone.class, 1);
    k.quakeBrace();

    EntityDamageEvent blast = k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.BLOCK_EXPLOSION,
        Id.minecraft("explosion"), 10D, FinalDamage.IDENTITY));

    assertThat(blast.damage()).isLessThanOrEqualTo(8.5D + 1.0E-9D);
  }
}
