package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Rift, second ability: Rift Line blinks the player to a far hook point or pulls the hooked mob. */
class RiftLineTest {
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final double WALL_Z = 20D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private RiftLine rift;
  private boolean mutated;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlockHookBlinksToTheHookPointKeepingVelocityAndSpendsOnePearl() {
    learn(1);
    wall();
    bench.player.setVelocity(new Vec3(0D, 0.2D, 0.4D));

    rift.started(bench.player, hookPoint());
    bench.advance(2);

    assertThat(bench.player.location().z()).isBetween(WALL_Z - 1.5D, WALL_Z);
    assertThat(bench.player.velocity().z()).isEqualTo(0.4D);
    assertThat(bench.player.velocity().y()).isEqualTo(0.2D);
    assertThat(pearls()).isEqualTo(2);
  }

  @Test
  void theCooldownScalesWithTheLevelAndBlocksTheNextRift() {
    learn(1);
    assertThat(rift.cooldownMillis(1)).isEqualTo(6_000L);
    learn(3);
    assertThat(rift.cooldownMillis(3)).isEqualTo(4_000L);
    wall();

    rift.started(bench.player, hookPoint());
    bench.advance(2);

    assertThat(rift.engaged(bench.player)).isFalse();
    bench.advance(81);
    assertThat(rift.engaged(bench.player)).isTrue();
  }

  @Test
  void withoutAPearlOrWhileStandingThereIsNoRift() {
    learn(1);
    wall();
    bench.player.setSneaking(false);
    assertThat(rift.engaged(bench.player)).isFalse();
    bench.player.setSneaking(true);
    bench.player.inventory().removeItem(PEARL, 3);

    rift.started(bench.player, hookPoint());
    bench.advance(2);

    assertThat(rift.engaged(bench.player)).isFalse();
    assertThat(bench.player.location().z()).isEqualTo(0.5D);
  }

  @Test
  void theChargesRefillOnceForEachAirtime() {
    learn(1);
    wall();
    Skyrunner sky = AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    bench.player.setOnGround(false);
    sky.setCharges(bench.player, 0, 1);

    rift.started(bench.player, hookPoint());
    bench.advance(2);
    assertThat(sky.charges.get(bench.player.uuid())).isEqualTo(1);

    sky.setCharges(bench.player, 0, 1);
    bench.advance(125);
    bench.player.teleport(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);
    rift.started(bench.player, hookPoint());
    bench.advance(2);

    assertThat(sky.charges.get(bench.player.uuid())).isZero();
  }

  @Test
  void aSmallMobIsPulledToThePlayersFeetAndOnlyThenIsThePearlSpent() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 12.5D);

    rift.started(bench.player, zombie.location().add(0D, 0.9D, 0D));
    bench.advance(2);

    assertThat(zombie.location().z()).isLessThan(2D);
    assertThat(pearls()).isEqualTo(2);
  }

  @Test
  void aLargeMobBlinksThePlayerBesideItInstead() {
    learn(1);
    rift.getConfig().maxPulledHeight = 1D;
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 12.5D);

    rift.started(bench.player, zombie.location().add(0D, 0.9D, 0D));
    bench.advance(2);

    assertThat(zombie.location().z()).isEqualTo(12.5D);
    assertThat(bench.player.location().z()).isBetween(10D, 12D);
    assertThat(pearls()).isEqualTo(2);
  }

  @Test
  void villagersPetsGolemsMountsNamedMobsAndBossesAreNeverPulled() {
    learn(3);
    AgilityMob villager = AgilityMob.at(bench, "villager", 0.5D, 6.5D);
    villager.trait(EntityTrait.VILLAGER);
    AgilityMob pet = AgilityMob.at(bench, "wolf", 2.5D, 6.5D);
    pet.setTameOwner(UUID.randomUUID());
    AgilityMob golem = AgilityMob.at(bench, "iron_golem", 4.5D, 6.5D);
    golem.trait(EntityTrait.GOLEM);
    AgilityMob horse = AgilityMob.at(bench, "horse", 6.5D, 6.5D);
    horse.trait(EntityTrait.HORSE);
    AgilityMob named = AgilityMob.at(bench, "zombie", 8.5D, 6.5D);
    named.setCustomName("Rex", true);
    AgilityMob boss = AgilityMob.at(bench, "wither", 10.5D, 6.5D);
    boss.trait(EntityTrait.BOSS);

    for (AgilityMob target : List.of(villager, pet, golem, horse, named, boss)) {
      assertThat(rift.pullable(bench.player, target)).as(target.type().toString()).isFalse();
    }
    assertThat(rift.pullable(bench.player, AgilityMob.at(bench, "zombie", 12.5D, 6.5D))).isTrue();
  }

  @Test
  void aMobInAClaimThePlayerCannotInteractWithIsNotPulledAndNoPearlIsSpent() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 12.5D);
    Protector claim = new Claim(5D);
    AdaptApi.protection().register(claim);
    try {
      rift.started(bench.player, zombie.location().add(0D, 0.9D, 0D));
      bench.advance(2);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(zombie.location().z()).isEqualTo(12.5D);
    assertThat(pearls()).isEqualTo(3);
  }

  @Test
  void aHookPointInLandThePlayerMayNotEnterRefusesTheBlinkAndKeepsThePearl() {
    learn(1);
    wall();
    Protector claim = new Claim(10D);
    AdaptApi.protection().register(claim);
    try {
      rift.started(bench.player, hookPoint());
      bench.advance(2);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.player.location().z()).isEqualTo(0.5D);
    assertThat(pearls()).isEqualTo(3);
  }

  private void wall() {
    for (int x = -1; x <= 1; x++) {
      for (int y = 0; y <= 3; y++) {
        bench.world.set(x, SignatureBench.Y + y, (int) WALL_Z, "stone");
      }
    }
  }

  private Loc hookPoint() {
    return new Loc(bench.world, 0.5D, SignatureBench.Y + 1.6D, WALL_Z);
  }

  private int pearls() {
    return bench.count(PEARL);
  }

  private void learn(int level) {
    if (!mutated) {
      bench.ability("agility", "rift", AbilitySlot.SECOND, level);
      mutated = true;
      bench.player.inventory().addItem(new FakeItem(PEARL, 3));
      bench.player.setSneaking(true);
    } else {
      bench.kit.learn("agility", "rift", AbilitySlot.SECOND, level);
    }
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    rift = bench.handler("agility", "rift", AbilitySlot.SECOND, RiftLine.class);
  }

  /** Land past {@code edge} along z that the player may not touch. */
  private static final class Claim implements Protector {
    private final double edge;

    private Claim(double edge) {
      this.edge = edge;
    }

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
      return location == null || location.z() < edge;
    }
  }
}
