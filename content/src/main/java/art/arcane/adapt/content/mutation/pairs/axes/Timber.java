package art.arcane.adapt.content.mutation.pairs.axes;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Kinetics, second ability: a creature killed by an axe swing is flung along the swing during its death
 * animation, and the creatures its body strikes take the killing blow's overkill plus a flat hit and are knocked down.
 * Creatures the body kills are not flung in turn. Loot and experience drop where it died, as normal.
 */
public final class Timber extends PairAbility<Timber.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Map<UUID, Double> overkill = new ConcurrentHashMap<>();
  private final Set<UUID> struckNow = ConcurrentHashMap.newKeySet();

  public Timber(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public void unregister() {
    overkill.clear();
    struckNow.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().struckByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().bonusByLevel, level), 0), 2);
  }

  /** Keeps what the killing blow had beyond the health it took, for the body to carry. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.damager() instanceof PlayerRef && e.entity() instanceof LivingRef living
        && !struckNow.contains(living.uuid()) && e.finalDamage() >= living.health()) {
      overkill.put(living.uuid(), Math.max(0D, e.finalDamage() - living.health()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef body = e.entity();
    Double extra = overkill.remove(body.uuid());
    PlayerRef player = e.killer();
    if (player == null || body instanceof PlayerRef || struckNow.contains(body.uuid()) || AbilityDamage.dealing()
        || !player.equals(e.directDamager()) || !melee(e.cause()) || !AxesKit.countsAsAxe(player, player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, body, body.location(), false, new Kill(body, extra == null ? 0D : extra));
  }

  private static boolean melee(DamageCause cause) {
    return cause == DamageCause.ENTITY_ATTACK || cause == DamageCause.ENTITY_SWEEP_ATTACK;
  }

  @Override
  public Outcome run(BlockUse use) {
    Kill kill = context(Kill.class);
    if (kill == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Vec3 look = player.location().direction();
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    if (flat.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    double speed = byLevel(getConfig().speedByLevel, level) * (player.isSprinting() ? getConfig().sprintScale : 1D);
    Flight flight = new Flight(player, kill.body(), kill.body().location(), flat.normalize().multiply(speed), level,
        kill.overkill() + byLevel(getConfig().bonusByLevel, level));
    kill.body().setVelocity(flight.step.add(0D, getConfig().lift, 0D));
    addStat(player, "axes.timber.flings", 1);
    cue(kill.body(), new FxCue(AxesDeclarations.CUE_TIMBER_FLING, FxArgs.builder()
            .vector("velocity", flight.step).number("ticks", getConfig().flightTicks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .particle(Particles.dust(SkillMaterial.AXES_BARK, 0.8F), 4, 0D, 0.4D, 0D, 0.25D, 0D)
            .sound(Id.minecraft("item.axe.strip"), 0.7F, 0.8F));
    flight.start();
    return Outcome.QUIET;
  }

  /** One flung body: steps along its path each tick and strikes what it meets until the reach, cap or time runs out. */
  private final class Flight {
    private final PlayerRef player;
    private final LivingRef body;
    private final Loc start;
    private final Vec3 step;
    private final int cap;
    private final double damage;
    private final Set<UUID> hit = new HashSet<>();
    private Vec3 at;
    private int ticks;
    private TaskHandle task;

    Flight(PlayerRef player, LivingRef body, Loc start, Vec3 step, int level, double damage) {
      this.player = player;
      this.body = body;
      this.start = start;
      this.step = step;
      this.cap = byLevel(getConfig().struckByLevel, level);
      this.damage = damage;
      this.at = start.position();
    }

    void start() {
      if (!tick()) {
        return;
      }
      task = AdaptApi.scheduler().repeatAt(start, () -> {
        if (!tick() && task != null) {
          task.cancel();
        }
      }, 1L, 1L);
    }

    /** One tick of travel; false once the flight is over. */
    boolean tick() {
      WorldRef world = start.world();
      double reach = getConfig().reachBlocks;
      Vec3 from = at;
      Vec3 to = at.add(step);
      if (to.subtract(start.position()).lengthSquared() > reach * reach) {
        to = start.position().add(step.normalize().multiply(reach));
      }
      if (world.blockAt((int) Math.floor(to.x()), (int) Math.floor(to.y() + 0.5D), (int) Math.floor(to.z())).isSolid()) {
        return false;
      }
      sweep(world, from, to);
      at = to;
      ticks++;
      if (body.isValid()) {
        body.setVelocity(new Vec3(step.x(), body.velocity().y(), step.z()));
      }
      return hit.size() < cap && ticks < getConfig().flightTicks
          && to.subtract(start.position()).lengthSquared() < reach * reach - 1.0E-6D;
    }

    private void sweep(WorldRef world, Vec3 from, Vec3 to) {
      double half = Math.max(0.3D, body.width() * 0.5D);
      Vec3 mid = from.add(to).multiply(0.5D);
      double span = to.subtract(from).length() * 0.5D + half + 1D;
      for (EntityRef entity : world.entitiesIn(Box.around(mid.add(0D, body.height() * 0.5D, 0D), span, body.height() + 1D, span),
          (EntityRef candidate) -> candidate instanceof LivingRef)) {
        if (hit.size() >= cap) {
          return;
        }
        LivingRef target = (LivingRef) entity;
        if (target.equals(body) || target.equals(player) || hit.contains(target.uuid()) || target.isDead()
            || target.has(EntityTrait.ARMOR_STAND) || !canDamageTarget(player, target) || isProtectedFriendly(player, target)
            || !touches(target, from, to, half)) {
          continue;
        }
        hit.add(target.uuid());
        strike(target);
      }
    }

    private boolean touches(LivingRef target, Vec3 from, Vec3 to, double half) {
      Vec3 center = target.location().position();
      if (Math.abs(center.y() - from.y()) > Math.max(body.height(), target.height())) {
        return false;
      }
      Vec3 path = new Vec3(to.x() - from.x(), 0D, to.z() - from.z());
      Vec3 rel = new Vec3(center.x() - from.x(), 0D, center.z() - from.z());
      double length = path.lengthSquared();
      double t = length < 1.0E-9D ? 0D : Math.max(0D, Math.min(1D, rel.dot(path) / length));
      Vec3 nearest = path.multiply(t);
      double reach = half + Math.max(0.3D, target.width() * 0.5D);
      return rel.subtract(nearest).lengthSquared() <= reach * reach;
    }

    private void strike(LivingRef target) {
      struckNow.add(target.uuid());
      try {
        AbilityDamage.deal(target, damage, player);
      } finally {
        struckNow.remove(target.uuid());
      }
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().knockdownTicks, getConfig().knockdownAmplifier));
      target.setVelocity(target.velocity().add(step.normalize().multiply(getConfig().knockback)).add(0D, getConfig().lift, 0D));
      addStat(player, "axes.timber.struck", 1);
      cue(target.location(), new FxCue(AxesDeclarations.CUE_TIMBER_THUD, FxArgs.builder()
              .vector("velocity", step).number("height", target.height()).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
              .particle(Particles.dust(SkillMaterial.KINETICS_IMPACT, 0.7F), 4, 0D, target.height() * 0.5D, 0D, 0.3D, 0D)
              .sound(Id.minecraft("item.mace.smash_ground"), 0.4F, 0.9F));
    }
  }

  private record Kill(LivingRef body, double overkill) {
  }

  @ConfigDescription("Creatures killed with an axe swing are flung along it, striking and knocking down what they hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed the body is flung at, in blocks per tick, at levels 1, 2 and 3.", impact = "Higher values fling bodies faster.")
    double[] speedByLevel = {1.2D, 1.6D, 2.0D};
    @ConfigDoc(value = "Fling speed multiplier while sprinting.", impact = "Higher values reward sprinting kills.")
    double sprintScale = 1.5D;
    @ConfigDoc(value = "Most creatures one body strikes at levels 1, 2 and 3.", impact = "Higher values bowl over larger packs.")
    int[] struckByLevel = {4, 6, 8};
    @ConfigDoc(value = "Damage added to the overkill each struck creature takes, at levels 1, 2 and 3.", impact = "Higher values make the body hit harder.")
    double[] bonusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Blocks from the death spot the body can strike within.", impact = "Higher values let bodies reach farther.")
    double reachBlocks = 6D;
    @ConfigDoc(value = "Ticks the body is tracked for strikes.", impact = "Higher values give slow bodies more time.")
    int flightTicks = 20;
    @ConfigDoc(value = "Ticks of slowness a struck creature is knocked down for.", impact = "Higher values keep it down longer.")
    int knockdownTicks = 20;
    @ConfigDoc(value = "Slowness amplifier of the knockdown; 1 is Slowness II.", impact = "Higher values slow it more.")
    int knockdownAmplifier = 1;
    @ConfigDoc(value = "Push along the path a struck creature takes, in blocks per tick.", impact = "Higher values shove it farther.")
    double knockback = 0.5D;
    @ConfigDoc(value = "Upward lift on the flung body and struck creatures.", impact = "Higher values toss them higher.")
    double lift = 0.2D;
  }
}
