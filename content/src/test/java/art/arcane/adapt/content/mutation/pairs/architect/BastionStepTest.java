package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Blocking, second ability: Bastion Step raises a step under the player on each Perfect Guard. */
class BastionStepTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");
  private static final long GUARD_COOLDOWN = 1_100L;

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "blocking", SkillBlocking.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private BastionStep learn(int level) {
    BastionStep step = rig.learn(AbilitySlot.SECOND, level, BastionStep.class);
    rig.bench.upgrade("blocking", MirrorGuard.class, 4);
    rig.block(0, Y - 1, 0, "grass_block");
    FakePlayer player = rig.bench.player;
    player.inventory().setOffHand(FakeItem.tool("shield", 336));
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(64);
    player.inventory().setItem(3, stone);
    player.setBlocking(true);
    return step;
  }

  /** A timed raise and a Mirror Guard against {@code attacker}'s melee hit. */
  private EntityDamageByEntityEvent guard(EntityRef attacker) {
    raise();
    EntityDamageByEntityEvent hit = rig.bench.adapt.post(new EntityDamageByEntityEvent(rig.bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));
    settle();
    return hit;
  }

  /** The ticks until the block sets, with the player carried up by the lift onto the column's top, as the jump does. */
  private void settle() {
    int before = height();
    rig.bench.advance(4);
    assertThat(height()).as("the player is still inside the block's space").isEqualTo(before);
    rig.bench.advance(1);
    standOn(height());
    rig.bench.advance(1);
  }

  private void raise() {
    FakePlayer player = rig.bench.player;
    rig.bench.adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, null, player.inventory().offHand(), null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** Puts the player on top of a column {@code height} blocks tall. */
  private void standOn(int height) {
    rig.bench.player.teleport(new Loc(rig.bench.world, 0.5D, Y + height, 0.5D), TeleportCause.PLUGIN);
  }

  private int height() {
    int height = 0;
    while (rig.bench.world.blockAt(0, Y + height, 0).type().equals(STONE)) {
      height++;
    }
    return height;
  }

  private FakeLiving zombie() {
    return rig.zombie(0.5D, Y, 2.5D);
  }

  @Test
  void aMeleePerfectGuardRaisesOneBlockUnderThePlayer() {
    learn(1);

    EntityDamageByEntityEvent hit = guard(zombie());

    assertThat(hit.isCancelled()).isTrue();
    assertThat(height()).isEqualTo(1);
    assertThat(rig.bench.player.velocity().y()).isPositive();
    assertThat(rig.bench.player.inventory().item(3).amount()).isEqualTo(64);
  }

  @Test
  void theHeightIsCappedByLevel() throws InterruptedException {
    learn(1);
    FakeLiving zombie = zombie();

    for (int rise = 0; rise < 3; rise++) {
      standOn(height());
      guard(zombie);
      Thread.sleep(GUARD_COOLDOWN);
    }

    assertThat(height()).isEqualTo(2);
  }

  @Test
  void levelThreeRisesThreeHighAndCountsABlockedShot() throws InterruptedException {
    learn(3);
    FakeLiving zombie = zombie();
    FakeLiving skeleton = zombie();
    guard(zombie);
    // A shot parry waits out a longer gate on this bench than a melee one, so the wait is doubled.
    Thread.sleep(2 * GUARD_COOLDOWN);

    raise();
    FakeProjectile arrow = rig.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(rig.bench.world, 0.5D, Y + 2.5D, 2D)));
    arrow.setShooter(skeleton);
    arrow.setVelocity(new Vec3(0D, 0D, -1.5D));
    rig.bench.adapt.post(new EntityDamageByEntityEvent(rig.bench.player, arrow, skeleton, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
    settle();

    assertThat(height()).isEqualTo(2);
  }

  @Test
  void anOrdinaryBlockDoesNotRaiseTheStep() {
    learn(3);
    FakeLiving zombie = zombie();

    rig.bench.adapt.post(new EntityDamageByEntityEvent(rig.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));
    rig.bench.advance(6);

    assertThat(height()).isZero();
  }

  @Test
  void mobsBesideTheColumnAreShovedBack() {
    learn(1);
    FakeLiving beside = rig.zombie(1.7D, Y, 0.5D);

    guard(zombie());

    assertThat(beside.velocity().x()).isPositive();
  }

  @Test
  void theStepIsRefusedUnderALowCeiling() {
    learn(1);
    rig.block(0, Y + 2, 0, "stone");

    guard(zombie());

    assertThat(rig.bench.world.blockAt(0, Y, 0).isAir()).isTrue();
  }

  @Test
  void theStepIsRefusedOnClaimedLand() {
    learn(1);
    Protector claim = new Protector() {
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
        return check != ProtectionCheck.BLOCK_PLACE;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      guard(zombie());
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(height()).isZero();
    assertThat(rig.bench.player.velocity().y()).isZero();
  }

  @Test
  void theStepSinksAfterItsTimerAndOnlyThenCoolsDown() throws InterruptedException {
    learn(1);
    FakeLiving zombie = zombie();
    guard(zombie);
    standOn(1);

    rig.bench.advance(150);
    assertThat(height()).isEqualTo(1);
    rig.bench.advance(20);
    assertThat(height()).isZero();

    Thread.sleep(GUARD_COOLDOWN);
    standOn(0);
    guard(zombie);
    assertThat(height()).isZero();
  }

  @Test
  void aPerfectGuardAgainstAPlayerRaisesOneBlockThatSinksAfterThreeSeconds() throws InterruptedException {
    learn(3);
    FakePlayer rival = rig.bench.platform.player("Rival", 0.5D, Y, 2.5D);
    guard(rival);
    standOn(1);
    Thread.sleep(GUARD_COOLDOWN);
    guard(rival);
    assertThat(height()).isEqualTo(1);

    rig.bench.advance(60);

    assertThat(height()).isZero();
  }

  @Test
  void stepBlocksDropNothingWhenBroken() {
    learn(1);
    guard(zombie());

    rig.bench.breakBlock(rig.bench.world.blockAt(0, Y, 0));

    assertThat(rig.bench.world.items()).isEmpty();
    assertThat(rig.bench.count(STONE)).isEqualTo(64);
  }
}
