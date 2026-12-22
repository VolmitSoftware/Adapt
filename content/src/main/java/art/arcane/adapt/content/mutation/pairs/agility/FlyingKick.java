package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/** The first clean punch after a dash, wall jump or slide carries the momentum of the move. */
public final class FlyingKick extends PairAbility<FlyingKick.Config> {
  private static final Id CUE = Id.adapt("agility/flying_kick");
  private Subscription moves = Subscription.NONE;
  private final Map<UUID, Launch> launches = playerState();

  private record Launch(long tick, Vec3 momentum) {
  }

  private record Punch(EntityDamageByEntityEvent hit, Vec3 momentum) {
  }

  public FlyingKick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerSpeed, level), 1), 2);
    statLore(v, Format.f(getConfig().wallDamage, 1), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    moves = AgilityMoves.onMove((PlayerRef player, AgilityMoves.MoveKind kind) -> {
      if ((kind == AgilityMoves.MoveKind.WALL_JUMP || kind == AgilityMoves.MoveKind.DASH
          || kind == AgilityMoves.MoveKind.SLIDE) && getActiveLevel(player) > 0) {
        launches.put(player.uuid(), new Launch(AgilityMoves.now(), player.velocity().withY(0D)));
      }
    });
  }

  @Override
  public void unregister() {
    moves.cancel();
    launches.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (launches.isEmpty() || e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()
        || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || !player.inventory().mainHand().isEmpty()) {
      return;
    }
    Launch launch = launches.remove(player.uuid());
    if (launch == null || !canStrike(player, target)
        || AgilityMoves.now() - launch.tick() > byLevel(getConfig().windowTicksByLevel, getActiveLevel(player))) {
      return;
    }
    Vec3 now = player.velocity().withY(0D);
    Vec3 momentum = now.lengthSquared() > launch.momentum().lengthSquared() ? now : launch.momentum();
    fire(player, target, target.location(), false, new Punch(e, momentum));
  }

  private boolean canStrike(PlayerRef player, LivingRef target) {
    return target.isValid() && !target.isDead() && player.isOnline() && !player.isDead()
        && player.location().sameWorld(target.location()) && getActiveLevel(player) > 0
        && getActiveDamageLevel(player, target) > 0 && TargetRules.harmable(this, player, target)
        && (target instanceof PlayerRef || !TargetRules.claimed(target)) && !Mutations.farmed(player, target);
  }

  @Override
  public Outcome run(BlockUse use) {
    Punch punch = context(Punch.class);
    PlayerRef player = use.player();
    if (punch == null || !(punch.hit().entity() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    Vec3 motion = punch.momentum();
    double bonus = Math.min(getConfig().damageCap, motion.length() * byLevel(getConfig().damagePerSpeed, use.level()));
    punch.hit().setDamage(punch.hit().damage() + bonus);
    Vec3 push = motion.lengthSquared() <= 1.0E-4D ? player.location().direction().withY(0D) : motion;
    if (push.lengthSquared() > 1.0E-4D && !TargetRules.isBoss(target)) {
      double scale = Math.min(byLevel(getConfig().knockbackCapByLevel, use.level()), 1D + motion.length());
      Vec3 knock = push.normalize().multiply(getConfig().knockback * scale);
      target.setVelocity(new Vec3(knock.x(), getConfig().knockLift, knock.z()));
      watchWall(player, target, punch.hit(), push.normalize(), getConfig().impactTicks);
    }
    Vec3 kick = push.lengthSquared() <= 1.0E-4D ? Vec3.ZERO : push.normalize();
    cue(target.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).number("dx", kick.x())
        .number("dz", kick.z()).number("height", target.height() / 2D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.CLOUD, 6, 0.3D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.9F, 0.8F));
    return Outcome.INSTANT;
  }

  /** Require a stop against the block face. A near miss past a wall or landing on the floor is harmless. */
  private void watchWall(PlayerRef player, LivingRef target, EntityDamageByEntityEvent hit, Vec3 direction, int left) {
    if (left <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (hit.isCancelled() || !target.isValid() || target.isDead() || !player.isOnline() || player.isDead()
          || !AdaptApi.scheduler().owns(player) || !player.location().sameWorld(target.location())) {
        return;
      }
      if (target.velocity().withY(0D).dot(direction) < 0.08D) {
        Loc face = target.location().add(direction.multiply(target.width() / 2D + 0.12D));
        if ((target.world().blockAt(face.add(0D, 0.15D, 0D)).isSolid()
            || target.world().blockAt(face.add(0D, target.height() * 0.8D, 0D)).isSolid()) && canStrike(player, target)) {
          AbilityDamage.deal(target, getConfig().wallDamage, player);
        }
        return;
      }
      watchWall(player, target, hit, direction, left - 1);
    }, 1L);
  }

  @ConfigDescription("Punch after a dash, slide or wall jump to send a target flying. A wall impact deals extra damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks after the launch a punch still counts at levels 1, 2 and 3.", impact = "Higher values give more time to land it.")
    long[] windowTicksByLevel = {12L, 16L, 20L};
    @ConfigDoc(value = "Most the knockback grows with speed at levels 1, 2 and 3, as a multiple.", impact = "Higher values throw targets farther.")
    double[] knockbackCapByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Punch damage per block per tick at each level.", impact = "Higher values reward faster approaches.")
    double[] damagePerSpeed = {6D, 8D, 10D};
    @ConfigDoc(value = "Maximum bonus damage from motion.", impact = "Higher values allow stronger high-speed punches.")
    double damageCap = 15D;
    @ConfigDoc(value = "Extra damage on a wall impact.", impact = "Higher values reward pinning a target against a wall.")
    double wallDamage = 4D;
    @ConfigDoc(value = "Ticks to watch for a wall impact.", impact = "Higher values count more distant impacts.")
    int impactTicks = 20;
    @ConfigDoc(value = "Knockback before speed scales it, in blocks per tick.", impact = "Higher values throw targets farther.")
    double knockback = 0.6D;
    @ConfigDoc(value = "Upward knockback, in blocks per tick.", impact = "Higher values pop targets up.")
    double knockLift = 0.35D;
  }
}
