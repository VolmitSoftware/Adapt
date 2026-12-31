package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * TragOul leading Kinetics, third ability: when your melee hit lands after a drop of two or more blocks, your nearest
 * servant is thrown down beside the target, and where it lands the mobs around it take a share of the strike.
 */
public final class FallingServant extends PairAbility<FallingServant.Config> {
  private static final double LANDING_RADIUS = 2D;
  private static final double GRAVITY = 0.08D;
  private static final double ARC_LIFT = 0.6D;
  private static final double ARC_LIFT_SPEED = 0.3D;
  private static final double MIN_ARC_TICKS = 6D;
  private static final int MAX_FALL_TICKS = 100;
  private static final double BESIDE = 1.5D;

  public FallingServant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0 || player.fallDistance() < getConfig().minimumFall
        || !(e.entity() instanceof LivingRef victim) || !victim.has(EntityTrait.ENEMY) || victim.isDead()) {
      return;
    }
    MobRef servant = nearestServant(player, victim);
    if (servant != null) {
      fire(player, victim, victim.location(), Mutations.farmed(player, victim),
          new Dive(servant, e.damage() * byLevel(getConfig().shareByLevel, getActiveLevel(player))));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Dive dive = context(Dive.class);
    PlayerRef player = use.player();
    LivingRef victim = use.target();
    if (dive == null || victim == null || !dive.servant().isValid() || dive.servant().isDead()) {
      return Outcome.MISSED;
    }
    MobRef servant = dive.servant();
    Loc ground = groundBeside(victim, servant);
    if (ground == null) {
      return Outcome.MISSED;
    }
    if (ShockPort.current().available()) {
      servant.setVelocity(arc(servant.location(), ground));
      land(servant, player, 0, dive.damage());
      return Outcome.INSTANT;
    }
    servant.teleport(ground, TeleportCause.PLUGIN);
    servant.setFallDistance(0F);
    burst(player, servant, dive.damage());
    return Outcome.INSTANT;
  }

  /** The player's servant nearest the victim that is free to leave its spot, within reach of the victim. */
  private @Nullable MobRef nearestServant(PlayerRef player, LivingRef victim) {
    TragoulSkeletalServant pack = ServantRaises.pack();
    if (pack == null) {
      return null;
    }
    Loc at = victim.location();
    double reach = getConfig().servantReach * getConfig().servantReach;
    MobRef nearest = null;
    double best = Double.MAX_VALUE;
    for (MobRef servant : pack.servants(player.uuid())) {
      if (!servant.isValid() || servant.isDead() || !servant.world().equals(victim.world())
          || pack.order(servant).mode() == ServantOrder.Mode.HOLD) {
        continue;
      }
      double distance = servant.location().distanceSquared(at);
      if (distance <= reach && distance < best) {
        best = distance;
        nearest = servant;
      }
    }
    return nearest;
  }

  /** Hits the mobs around the landed servant with {@code damage} each. */
  private void burst(PlayerRef player, MobRef servant, double damage) {
    double radius = getConfig().radius;
    int hit = 0;
    for (EntityRef entity : servant.nearbyEntities(radius, radius, radius)) {
      if (hit >= getConfig().maxTargets) {
        break;
      }
      if (entity instanceof LivingRef living && living.has(EntityTrait.ENEMY) && !living.isDead()
          && canDamageTarget(player, living)) {
        hit++;
        AdaptApi.scheduler().runEntity(living, () -> {
          if (living.isValid() && !living.isDead()) {
            AbilityDamage.deal(living, damage, player);
          }
        });
      }
    }
    Loc landed = servant.location();
    if (TragoulCues.shock(landed, radius, 0.8D, player)) {
      fx(landed, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 1F, 0.5F);
      return;
    }
    Looks.wave(this, landed, 0.3D, radius * 0.7D, 10, new Rgb(230, 230, 234), FxKind.AESTHETIC, player);
    fx(landed, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 1F, 0.5F);
  }

  /** A throw from {@code from} that falls onto {@code to} under mob gravity and drag. */
  static Vec3 arc(Loc from, Loc to) {
    double drop = Math.max(0D, from.y() - to.y());
    double ticks = Math.max(MIN_ARC_TICKS, Math.sqrt((2D * (drop + ARC_LIFT)) / GRAVITY));
    return new Vec3((to.x() - from.x()) / ticks, ARC_LIFT_SPEED, (to.z() - from.z()) / ticks);
  }

  /** Waits for the thrown servant to touch down, then rings the landing and hits the mobs around it. */
  private void land(MobRef servant, PlayerRef player, int waited, double damage) {
    AdaptApi.scheduler().runEntity(servant, () -> {
      if (!servant.isValid() || servant.isDead()) {
        return;
      }
      if (servant.isOnGround() || waited >= MAX_FALL_TICKS) {
        servant.setFallDistance(0F);
        TragoulCues.shock(servant.location(), LANDING_RADIUS, 0.4D, player);
        burst(player, servant, damage);
        return;
      }
      land(servant, player, waited + 1, damage);
    }, 1L);
  }

  /** The ground beside the victim on the servant's side, searched down from there. */
  private @Nullable Loc groundBeside(LivingRef victim, MobRef servant) {
    Loc at = victim.location();
    Loc from = servant.location();
    double dx = from.x() - at.x();
    double dz = from.z() - at.z();
    double length = Math.sqrt((dx * dx) + (dz * dz));
    Loc beside = length < 1.0E-6D ? at : at.add((dx / length) * BESIDE, 0D, (dz / length) * BESIDE);
    BlockRef column = victim.world().blockAt(beside);
    for (int down = 0; down <= getConfig().searchDepth; down++) {
      BlockRef feet = column.relative(0, -down, 0);
      if (feet.isPassable() && feet.relative(0, 1, 0).isPassable() && feet.relative(0, -1, 0).isSolid()) {
        return feet.location().add(0.5D, 0D, 0.5D);
      }
    }
    return null;
  }

  private record Dive(MobRef servant, double damage) {
  }

  @ConfigDescription("A melee hit after a drop throws your nearest servant beside the target, and its landing hits the mobs around it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your falling strike dealt around the servant at levels 1, 2 and 3.", impact = "Higher values make the landing hit harder.")
    double[] shareByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Blocks fallen before a melee hit counts as a falling strike.", impact = "Higher values need a longer fall.")
    float minimumFall = 2F;
    @ConfigDoc(value = "Blocks from the target a servant can be to dive in.", impact = "Higher values pull servants from further away.")
    double servantReach = 16D;
    @ConfigDoc(value = "Blocks below the target searched for ground.", impact = "Higher values find ground under targets in the air.")
    int searchDepth = 32;
    @ConfigDoc(value = "Blocks around the servant the landing reaches.", impact = "Higher values catch more mobs.")
    double radius = 3D;
    @ConfigDoc(value = "Most mobs the landing hits.", impact = "Lower values cap work in crowds.")
    int maxTargets = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{18_000L, 12_000L, 8000L};
    }
  }
}
