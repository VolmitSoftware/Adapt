package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Kinetics, second ability: while you run at Lancer's charge speed with a spear or mace, Iron
 * Stomach pays every mob hit in full with no knockback, and whatever you run into is thrown aside.
 */
public final class Bulrush extends PairAbility<Bulrush.Config> {
  static final String CUE = "bulrush";
  private static final double FULL_SHARE = 1D;
  private final Map<UUID, Stride> strides = playerState();
  private final Map<UUID, Map<UUID, Long>> shoved = playerState();
  private final Map<UUID, Long> paidTick = playerState();
  private Subscription share = Subscription.NONE;
  private Subscription absorb = Subscription.NONE;

  public Bulrush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar_cane"));
    requires(IronStomach.ID, Lancer.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().shoveByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().shoveDamageByLevel, level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    share = HerbalismHungerShield.onShare((PlayerRef player, EntityDamageEvent hit, double base) ->
        HerbalismMomentum.mobSource(hit) != null && charging(player) ? FULL_SHARE : base);
    absorb = HerbalismHungerShield.onAbsorb((PlayerRef player, EntityDamageEvent hit, double absorbed, double incoming) -> {
      if (absorbed > 0D && HerbalismMomentum.mobSource(hit) != null && charging(player)) {
        paidTick.put(player.uuid(), AdaptApi.clock().tick());
      }
    });
  }

  @Override
  public void unregister() {
    share.cancel();
    absorb.cancel();
    super.unregister();
  }

  /** A mob hit the charge paid for leaves the runner where they are. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.attacker() instanceof PlayerRef) {
      return;
    }
    Long tick = paidTick.remove(player.uuid());
    if (tick != null && tick == AdaptApi.clock().tick()) {
      e.setKnockback(Vec3.ZERO);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Loc to = e.to();
    if (to == null || getActiveLevel(player) <= 0) {
      return;
    }
    Vec3 step = to.position().subtract(e.from().position());
    double speed = Math.hypot(step.x(), step.z());
    Vec3 heading = HerbalismMomentum.flat(step);
    strides.put(player.uuid(), new Stride(speed, heading, AdaptApi.clock().millis()));
    if (!charging(player)) {
      return;
    }
    double reach = getConfig().reach;
    Vec3 center = to.position().add(heading.multiply(reach * 0.5D));
    int accents = 0;
    for (EntityRef entity : player.world().nearbyEntities(center.add(0D, 0.9D, 0D), reach, 1.2D, reach)) {
      if (!(entity instanceof LivingRef target) || target.uuid().equals(player.uuid()) || !target.isValid() || target.isDead()
          || target.location().position().subtract(to.position()).dot(heading) < 0D || recentlyShoved(player, target)) {
        continue;
      }
      if (shoveable(player, target) && fire(player, target, target.location(), false, new Shove(target, heading, accents < ACCENT_CAP))) {
        accents++;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Shove shove = context(Shove.class);
    if (shove == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = shove.target();
    Vec3 rel = HerbalismMomentum.flat(target.location().position().subtract(player.location().position()));
    Vec3 side = new Vec3(-shove.heading().z(), 0D, shove.heading().x());
    Vec3 aside = rel.dot(side) < 0D ? side.multiply(-1D) : side;
    boolean person = target instanceof PlayerRef;
    double blocks = person ? getConfig().playerShove : byLevel(getConfig().shoveByLevel, use.level());
    double resist = person ? 0D : Math.max(0D, Math.min(1D, target.attributeValue(Attributes.KNOCKBACK_RESISTANCE)));
    double force = blocks * getConfig().forcePerBlock * (1D - resist);
    // Damage first: its knockback would otherwise replace the sideways throw.
    if (!person) {
      AbilityDamage.deal(target, byLevel(getConfig().shoveDamageByLevel, use.level()), player);
    }
    target.setVelocity(target.velocity().add(aside.multiply(force)).add(0D, getConfig().shoveLift, 0D));
    shoved.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>())
        .put(target.uuid(), AdaptApi.clock().millis());
    addStat(player, "herbalism.bulrush.shoves", 1);
    if (shove.shown()) {
      Loc contact = FxAnchors.contact(target, player.location());
      HerbalismFidelity.cue(this, contact, CUE, FxArgs.builder().vector("direction", aside).build(), FxPriority.COMBAT,
          FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
              .particle(Particles.COMPOSTER, 4, 0D, -0.4D, 0D, 0.3D, 0.02D)
              .particle(Particles.CLOUD, 2, aside.x() * 0.3D, 0D, aside.z() * 0.3D, 0.1D, 0.02D)
              .sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.6F, 0.7F));
    }
    return Outcome.QUIET;
  }

  /** At charge speed with a spear or mace in the main hand, on foot and not gliding. */
  boolean charging(PlayerRef player) {
    Stride stride = strides.get(player.uuid());
    return stride != null && AdaptApi.clock().millis() - stride.at() <= getConfig().strideMillis
        && stride.speed() >= getConfig().minSpeed && player.vehicle() == null && !player.isGliding()
        && getActiveLevel(player) > 0 && usable() && requirementsMet(player) && HerbalismMomentum.holds(player);
  }

  private boolean recentlyShoved(PlayerRef player, LivingRef target) {
    Map<UUID, Long> mine = shoved.get(player.uuid());
    if (mine == null) {
      return false;
    }
    long now = AdaptApi.clock().millis();
    mine.values().removeIf((Long at) -> now - at >= getConfig().shoveSpacingMillis);
    return mine.containsKey(target.uuid());
  }

  /** Players where you may fight them; creatures that are not bosses, claimed by others or protected. */
  private boolean shoveable(PlayerRef player, LivingRef target) {
    if (target instanceof PlayerRef) {
      return TargetRules.harmable(this, player, target);
    }
    return !TargetRules.isBoss(target) && TargetRules.movable(player, target) && TargetRules.harmable(this, player, target);
  }

  private record Stride(double speed, Vec3 heading, long at) {
  }

  private record Shove(LivingRef target, Vec3 heading, boolean shown) {
  }

  @ConfigDescription("A spear or mace charge has every mob hit paid from food with no knockback and throws aside what you run into.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far a creature you run into is thrown aside at levels 1, 2 and 3, in blocks.", impact = "Higher values clear a wider lane.")
    double[] shoveByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Damage a creature you run into takes at levels 1, 2 and 3.", impact = "Higher values hurt the crowd you plough through.")
    double[] shoveDamageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Least time before the same creature can be shoved again, in milliseconds.", impact = "Lower values shove the same creature more often.")
    long shoveSpacingMillis = 2_000L;
    @ConfigDoc(value = "How far a player you run into is pushed, in blocks; players take no damage.", impact = "Higher values push players farther.")
    double playerShove = 1.5D;
    @ConfigDoc(value = "Horizontal speed the charge needs, in blocks per tick; Lancer's charge speed.", impact = "Lower values let slower runs plough through.")
    double minSpeed = 0.12D;
    @ConfigDoc(value = "Blocks ahead of you a creature is run into.", impact = "Higher values shove creatures from farther off.")
    double reach = 1.2D;
    @ConfigDoc(value = "Push speed per block of shove, in blocks per tick.", impact = "Higher values throw creatures harder.")
    double forcePerBlock = 0.18D;
    @ConfigDoc(value = "Upward speed added to a shove, in blocks per tick.", impact = "Higher values lift shoved creatures off their feet.")
    double shoveLift = 0.25D;
    @ConfigDoc(value = "How long a measured stride counts as your current speed, in milliseconds.", impact = "Higher values keep the charge through short stumbles.")
    long strideMillis = 250L;
  }
}
