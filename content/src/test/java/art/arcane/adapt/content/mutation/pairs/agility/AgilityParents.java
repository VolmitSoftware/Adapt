package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;

import java.lang.reflect.Field;

/** The parent moves agility ability tests set up: learning a parent and performing its move. */
final class AgilityParents {
  private AgilityParents() {
  }

  /** Learns the adaptation or upgrade of {@code type} in {@code skill} at {@code level}. */
  static <A extends Adaptation<?>> A learn(SignatureBench bench, String skill, Class<A> type, int level) {
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(bench.registry.getSkill(skill))) {
      if (type.isInstance(adaptation)) {
        bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName() + " in " + skill);
  }

  /** Steps the player off the ground while sprinting, the sprint jump Air Dash needs. */
  static void sprintJump(SignatureBench bench) {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    move(bench);
    bench.player.setOnGround(false);
    move(bench);
  }

  /** Posts a move to where the player stands. */
  static PlayerMoveEvent move(SignatureBench bench) {
    Loc at = bench.player.location();
    return bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  /** The left click in the air that throws an Air Dash. */
  static PlayerInteractEvent leftClickAir(SignatureBench bench) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** Makes Untouchable sidestep every shot at a sprinting player that learned it. */
  static void catReflexesAlwaysDodge(SignatureBench bench) {
    untouchableDodgeChance(bench, 1D);
  }

  /** Sets Untouchable's sidestep chance at every level. */
  static void untouchableDodgeChance(SignatureBench bench, double chance) {
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(bench.registry.getSkill("agility"))) {
      if (adaptation instanceof Untouchable) {
        try {
          Object config = adaptation.getConfig();
          Field base = config.getClass().getDeclaredField("dodgeChanceBase");
          Field perLevel = config.getClass().getDeclaredField("dodgeChancePerLevel");
          base.setAccessible(true);
          perLevel.setAccessible(true);
          base.set(config, chance);
          perLevel.set(config, 0D);
        } catch (ReflectiveOperationException error) {
          throw new AssertionError(error);
        }
        return;
      }
    }
    throw new AssertionError("No Untouchable in agility");
  }

  /** Runs Slipstream's ramp up to its ceiling, as a long sprint would. */
  static void topSpeed(SignatureBench bench) {
    Slipstream stream = AgilityMoves.slipstream();
    bench.player.setSprinting(true);
    long now = 1_000L;
    for (int update = 0; update < 600; update++) {
      stream.runRamp.update(bench.player, stream.ramp(stream.getActiveLevel(bench.player)), now += 1_000L);
    }
  }

  /** Starts a Slipstream slide: a sprint, then a sneak. */
  static PlayerToggleSneakEvent slide(SignatureBench bench) {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    move(bench);
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  /** A melee hit on the player from {@code attacker}. */
  static EntityDamageByEntityEvent struck(SignatureBench bench, EntityRef attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));
  }

  /** Leaves the ground soon after a hit, the jump Untouchable's recovery answers. */
  static PlayerMoveEvent jump(SignatureBench bench) {
    bench.player.setOnGround(true);
    move(bench);
    bench.player.setOnGround(false);
    bench.player.setVelocity(new Vec3(0D, 0.42D, 0.3D));
    Loc from = bench.player.location();
    Loc to = from.add(0D, 0.1D, 0.2D);
    bench.player.moveTo(to);
    return bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  /** A fall from {@code blocks} high, which Untouchable rolls when it is low enough. */
  static EntityDamageEvent fall(SignatureBench bench, float blocks) {
    bench.player.setFallDistance(blocks);
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"),
        Math.max(1D, blocks - 3D), FinalDamage.IDENTITY));
  }

  /** A shot at the player from {@code shooter}. */
  static EntityDamageByEntityEvent shot(SignatureBench bench, FakeLiving shooter) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location()));
    arrow.setShooter(shooter);
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }
}
