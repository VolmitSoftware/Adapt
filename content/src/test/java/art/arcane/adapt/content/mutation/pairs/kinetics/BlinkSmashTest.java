package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Rift, first ability: a Rift Blink at a creature with a mace lands above it and the hit smashes. */
class BlinkSmashTest {
  private static final int Y = SignatureBench.Y;
  private static final double PLAIN = 10.5D;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "rift", SkillRift.class);
    k.holdMace();
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aBlinkAtACreatureLandsThreeBlocksAboveItAndDives() {
    k.learn(AbilitySlot.FIRST, 1, BlinkSmash.class);
    k.zombie(0.5D, 8.5D);

    PlayerTeleportEvent e = blink();
    k.bench.advance(2);

    assertThat(e.to().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(e.to().y()).isCloseTo(Y + 3D, within(1.0E-9D));
    assertThat(e.to().z()).isCloseTo(8.5D, within(1.0E-9D));
    assertThat(k.bench.player.velocity().y()).isNegative();
    assertThat(k.bench.player.fallDistance()).as("no fall is added by the blink").isZero();
  }

  @Test
  void theNextMaceHitCountsAtLeastTheMinimumFall() {
    k.learn(AbilitySlot.FIRST, 1, BlinkSmash.class);
    FakeLiving zombie = k.zombie(0.5D, 8.5D);
    blink();
    k.bench.advance(2);

    EntityDamageByEntityEvent hit = k.bench.adapt.post(k.damage(zombie, "player_attack", 4D));
    EntityDamageByEntityEvent second = k.bench.adapt.post(k.damage(zombie, "player_attack", 4D));

    assertThat(hit.damage()).isCloseTo(4D + MaceSmash.bonus(6D, 0), within(1.0E-9D));
    assertThat(second.damage()).as("only the first hit").isEqualTo(4D);
  }

  @Test
  void aSlowHitAfterTheWindowIsAPlainHit() {
    k.learn(AbilitySlot.FIRST, 1, BlinkSmash.class);
    FakeLiving zombie = k.zombie(0.5D, 8.5D);
    blink();
    k.bench.advance(40);

    assertThat(k.bench.adapt.post(k.damage(zombie, "player_attack", 4D)).damage()).isEqualTo(4D);
  }

  @Test
  void aHigherLevelReachesFartherAndHitsAsALongerFall() {
    k.learn(AbilitySlot.FIRST, 1, BlinkSmash.class);
    FakeLiving zombie = k.zombie(0.5D, 22.5D);
    assertThat(blink().to().y()).as("22 blocks is out of level 1 range").isEqualTo(Y);

    k.bench.kit.learn("kinetics", "rift", AbilitySlot.FIRST, 3);
    k.bench.advance(200);
    PlayerTeleportEvent e = blink();
    k.bench.advance(2);
    EntityDamageByEntityEvent hit = k.bench.adapt.post(k.damage(zombie, "player_attack", 4D));

    assertThat(e.to().y()).isCloseTo(Y + 3D, within(1.0E-9D));
    assertThat(hit.damage()).isCloseTo(4D + MaceSmash.bonus(10D, 0), within(1.0E-9D));
  }

  @Test
  void withoutAMaceTheBlinkIsAnOrdinaryBlink() {
    k.learn(AbilitySlot.FIRST, 1, BlinkSmash.class);
    k.zombie(0.5D, 8.5D);
    k.bench.player.holding(null);

    assertThat(blink().to().y()).isEqualTo(Y);
  }

  @Test
  void aSecondBlinkInsideTheCooldownIsAnOrdinaryBlink() {
    k.learn(AbilitySlot.FIRST, 1, BlinkSmash.class);
    k.zombie(0.5D, 8.5D);

    assertThat(blink().to().y()).isEqualTo(Y + 3D);
    k.bench.player.moveTo(new Loc(k.bench.world, 0.5D, Y, 0.5D));

    assertThat(blink().to().y()).isEqualTo(Y);
  }

  @Test
  void anArrivalInsideAClaimIsRefusedAndTheBlinkStaysOrdinary() {
    k.learn(AbilitySlot.FIRST, 1, BlinkSmash.class);
    k.zombie(0.5D, 8.5D);
    Protector deny = new DenyBeyond(6D);
    AdaptApi.protection().register(deny);
    try {
      PlayerTeleportEvent e = blink();

      assertThat(e.to().y()).isEqualTo(Y);
      assertThat(e.to().z()).isCloseTo(PLAIN, within(1.0E-9D));
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  @Test
  void aRoofLeavesNoRoomToArriveAbove() {
    k.learn(AbilitySlot.FIRST, 1, BlinkSmash.class);
    k.zombie(0.5D, 8.5D);
    k.bench.world.set(0, Y + 3, 8, "stone");

    assertThat(blink().to().y()).isEqualTo(Y);
  }

  @Test
  void theDiveFollowsAMovingCreatureByAtMostTwoBlocks() {
    k.learn(AbilitySlot.FIRST, 1, BlinkSmash.class);
    FakeLiving zombie = k.zombie(0.5D, 8.5D);
    PlayerTeleportEvent e = blink();
    k.bench.player.moveTo(e.to());
    k.bench.player.setOnGround(false);
    zombie.moveTo(new Loc(k.bench.world, 6.5D, Y, 8.5D));

    k.bench.advance(3);

    double left = KineticsKit.flightTicks(k.bench.player.velocity().y(), e.to().y(), Y);
    assertThat(k.bench.player.velocity().x() * left).isCloseTo(2D, within(1.0E-6D));
  }

  private PlayerTeleportEvent blink() {
    Loc from = k.bench.player.location();
    Loc to = new Loc(k.bench.world, 0.5D, Y, PLAIN);
    RiftTeleports.blinking(k.bench.player, to);
    return k.bench.adapt.post(new PlayerTeleportEvent(k.bench.player, from, to, TeleportCause.PLUGIN));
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
