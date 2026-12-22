package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;

/**
 * Seaborne leading Blocking on a {@link SeaBench}: the player faces +x with a shield in the off hand and Maelstrom
 * lending Storm Strike; hits come raised-shield blocked, on a drawn trident, or unguarded.
 */
final class GuardRig {
  final SeaBench sea;
  final FakePlayer player;

  GuardRig(Path data) {
    sea = new SeaBench(data, SkillBlocking.class, "blocking");
    player = sea.bench.player;
  }

  void close() {
    sea.close();
  }

  /** Readies the player: facing +x, shield in the off hand, Storm Strike lent by Maelstrom. */
  void arm() {
    player.teleport(player.location().withRotation(-90F, 0F), TeleportCause.PLUGIN);
    player.inventory().setOffHand(FakeItem.tool("shield", 336));
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
  }

  /** Learns Mirror Guard, whose timed raise is a mutated Blocking line's Perfect Guard. */
  MirrorGuard mirrorGuard() {
    return sea.bench.upgrade("blocking", MirrorGuard.class, 1);
  }

  /** A natural zombie {@code x} blocks along +x; negative is behind the player. */
  FakeLiving zombie(double x) {
    return MutationKit.zombie(sea.bench.world, 0.5D + x, SignatureBench.Y, 0.5D);
  }

  /** A zombie from a spawner. */
  FakeLiving farmed(double x) {
    FakeLiving zombie = zombie(x);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);
    return zombie;
  }

  /** A skeleton {@code x} blocks along +x. */
  FakeLiving skeleton(double x) {
    return sea.bench.world.add(new FakeLiving(Id.minecraft("skeleton"), new Loc(sea.bench.world, 0.5D + x, SignatureBench.Y, 0.5D)));
  }

  /** The player raises the shield, as a right click with it does. */
  void raiseShield() {
    player.setBlocking(true);
    sea.bench.adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, null, player.inventory().offHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** {@code attacker}'s melee hit that a raised shield fully stops. */
  EntityDamageByEntityEvent blockedMelee(FakeLiving attacker, double damage) {
    player.setBlocking(true);
    BlockedDamage blocked = (double base) -> base;
    return sea.bench.adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY, blocked));
  }

  /** An arrow {@code shooter} fired that a raised shield fully stops; a null shooter is a dispenser. */
  EntityDamageByEntityEvent blockedShot(FakeLiving shooter, double damage) {
    player.setBlocking(true);
    FakeProjectile arrow = sea.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(sea.bench.world, 1.5D, SignatureBench.Y + 1D, 0.5D)));
    if (shooter != null) {
      arrow.setShooter(shooter);
    }
    BlockedDamage blocked = (double base) -> base;
    return sea.bench.adapt.post(new EntityDamageByEntityEvent(player, arrow, shooter == null ? arrow : shooter,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), damage, false, FinalDamage.IDENTITY, blocked));
  }

  /** The player starts drawing the trident in the main hand. */
  void draw() {
    FakeItem trident = FakeItem.tool("trident", 250);
    player.setBlocking(false);
    player.inventory().setMainHand(trident);
    sea.bench.adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, null, trident, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
    player.setHandRaised(true);
    player.setActiveItem(trident);
  }

  /** {@code attacker}'s melee hit on the player, with nothing raised by vanilla. */
  EntityDamageByEntityEvent melee(FakeLiving attacker, double damage) {
    return sea.bench.adapt.post(new EntityDamageByEntityEvent(player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }

  /** The off-hand shield's worn points. */
  int shieldWear() {
    return player.inventory().offHand().damage();
  }

  int strikes() {
    return sea.bench.world.lightningStrikes().size();
  }
}
