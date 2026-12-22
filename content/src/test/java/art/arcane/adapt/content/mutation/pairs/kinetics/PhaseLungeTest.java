package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Rift, third ability: a spear lunge at a mob out of reach blinks you to it. */
class PhaseLungeTest {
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
  void phaseLungeBlinksToAMobOutOfReach() {
    k.learn(AbilitySlot.THIRD, 1, PhaseLunge.class);
    k.holdSpear();
    k.zombie(0.5D, 6.5D);
    floor();

    k.lunge();

    assertThat(k.bench.player.location().z()).isGreaterThan(4.5D);
  }

  @Test
  void phaseLungeLeavesAMobInReach() {
    k.learn(AbilitySlot.THIRD, 1, PhaseLunge.class);
    k.holdSpear();
    k.zombie(0.5D, 2.5D);
    floor();

    k.lunge();

    assertThat(k.bench.player.location().z()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aLevelChangeReachesFartherMobs() {
    k.learn(AbilitySlot.THIRD, 1, PhaseLunge.class);
    k.holdSpear();
    k.zombie(0.5D, 9.5D);
    floor();

    k.lunge();
    assertThat(k.bench.player.location().z()).isCloseTo(0.5D, within(1.0E-9D));

    k.bench.kit.learn("kinetics", "rift", AbilitySlot.THIRD, 3);
    k.lunge();
    assertThat(k.bench.player.location().z()).isGreaterThan(7D);
  }

  @Test
  void anArrivalInsideAClaimThePlayerCannotEnterIsRefused() {
    k.learn(AbilitySlot.THIRD, 1, PhaseLunge.class);
    k.holdSpear();
    k.zombie(0.5D, 6.5D);
    floor();
    Protector deny = new DenyBeyond(4D);
    AdaptApi.protection().register(deny);
    try {
      k.lunge();

      assertThat(k.bench.player.location().z()).isCloseTo(0.5D, within(1.0E-9D));
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  private void floor() {
    for (int z = 0; z <= 11; z++) {
      k.bench.world.set(0, Y - 1, z, "stone");
    }
  }

  /** Refuses the region and interaction checks beyond a line to the south. */
  private record DenyBeyond(double z) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return location == null || location.z() <= z;
    }
  }
}
