package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.attribute.LegacyModifierKey;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Agility, third ability: a dash aimed at a creature with an axe in hand arrives as a full-charge swing,
 * and every axe kill in the air hands one mid-air charge back.
 */
public final class Headlong extends PairAbility<Headlong.Config> {
  private static final Id DASHES = Id.adapt("axes/pair/headlong");
  private static final LegacyModifierKey ARRIVAL = LegacyModifierKey.of(Id.of("adapt", "axes-headlong-arrival"));
  private final Map<UUID, Chase> chases = new ConcurrentHashMap<>();
  private final Map<UUID, Long> refundedAt = new ConcurrentHashMap<>();

  public Headlong(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    AxesAgilityInput.join(this);
    AgilityDash.onDash(DASHES, this::dashed);
  }

  @Override
  public void unregister() {
    AxesAgilityInput.leave(this);
    chases.clear();
    refundedAt.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().refundIntervalMillisByLevel, level), 1), 2);
  }

  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    if (getActiveLevel(player) <= 0 || !AxesAgilityInput.holdsAxe(player)) {
      return;
    }
    LivingRef target = aim(player);
    if (target != null) {
      chases.put(player.uuid(), new Chase(target, player.location().position(), start.tick() + getConfig().dashTicks));
    }
  }

  /** The harmable creature within reach closest to the middle of the look cone, or null. */
  private LivingRef aim(PlayerRef player) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    double within = Math.cos(Math.toRadians(getConfig().coneDegrees / 2D));
    return AxesKit.around(player, eye, getConfig().aimReach).stream()
        .filter((LivingRef target) -> cosine(eye, look, target) >= within && TargetRules.harmable(this, player, target))
        .max(Comparator.comparingDouble((LivingRef target) -> cosine(eye, look, target)))
        .orElse(null);
  }

  private static double cosine(Loc eye, Vec3 look, LivingRef target) {
    Vec3 to = target.location().add(0D, target.height() * 0.5D, 0D).position().subtract(eye.position());
    double length = to.length();
    return length < 1.0E-3D ? 1D : to.multiply(1D / length).dot(look);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Chase chase = chases.isEmpty() ? null : chases.get(player.uuid());
    if (chase == null) {
      return;
    }
    LivingRef target = chase.target();
    if (AdaptApi.clock().tick() > chase.until() || !target.isValid() || target.isDead()
        || !target.world().uid().equals(player.world().uid())) {
      chases.remove(player.uuid());
      return;
    }
    double reach = getConfig().arrivalReach;
    if (target.location().distanceSquared(player.location()) <= reach * reach) {
      chases.remove(player.uuid());
      fire(player, target, target.location(), false, chase);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    chases.remove(e.player().uuid());
    refundedAt.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Chase chase = context(Chase.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (chase == null || target == null || !AxesAgilityInput.holdsAxe(player) || !TargetRules.harmable(this, player, target)) {
      return Outcome.MISSED;
    }
    double bonus = byLevel(getConfig().bonusByLevel, use.level());
    if (!swing(player, target, bonus)) {
      return Outcome.MISSED;
    }
    show(player, target, chase.from());
    return Outcome.QUIET;
  }

  /**
   * One full-charge vanilla swing with the bonus on the attack damage, so Sundering Cleave's arc and shred run as on any
   * melee hit. Where the platform has no attack call the axe's melee damage lands through the Axes strike instead.
   */
  private static boolean swing(PlayerRef player, LivingRef target, double bonus) {
    // The click that started this emptied the swing, and Bukkit cannot refill it.
    if (player.setAttackStrength(1F)) {
      boolean raised = ARRIVAL.setTransient(player, Attributes.ATTACK_DAMAGE, bonus, AttributeOperation.ADD_MULTIPLIED_TOTAL);
      try {
        if (player.attack(target)) {
          return true;
        }
      } finally {
        if (raised) {
          ARRIVAL.remove(player, Attributes.ATTACK_DAMAGE);
        }
      }
    }
    ItemRef axe = player.inventory().mainHand().copy();
    if (!AxesKit.strikeWith(player, axe, target, AxeThrow.meleeBaseDamage(axe.type()) * (1D + bonus))) {
      return false;
    }
    player.inventory().setMainHand(axe);
    return true;
  }

  private void show(PlayerRef player, LivingRef target, Vec3 from) {
    FxArgs args = FxArgs.builder().vector("from", from).number("height", target.height()).build();
    Loc at = target.location();
    AxesKit.cue(this, target, AxesDeclarations.CUE_HEADLONG, args, FxPriority.COMBAT, player, () -> {
      GearRigs.streak(this, at.add(from.x() - at.x(), from.y() + 0.2D - at.y(), from.z() - at.z()), at.add(0D, 0.2D, 0D).position(),
          GearRigs.LEAVES, 0.08D, 8, FxKind.AESTHETIC, player, GearRigs.FALLBACK);
      GearRigs.slash(this, at.add(0D, target.height() * 0.6D, 0D), Vec3.UP, from.subtract(at.position()).multiply(-1D), 0.9D, 90D,
          60D, GearRigs.STEEL, 6, FxKind.AESTHETIC, player, GearRigs.FALLBACK);
      AxesKit.plainSound(this, at, player, Id.minecraft("item.axe.strip"), 0.9F, 0.6F);
      AxesKit.plainSound(this, at, player, Id.minecraft("entity.player.attack.strong"), 0.7F, 0.9F);
    });
  }

  /** An axe kill in the air gives back one mid-air charge, no more often than the level's interval. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef thrower = AxesKit.thrower(e.directDamager());
    PlayerRef player = thrower != null ? thrower : e.killer();
    if (player == null || player.isOnGround() || getActiveLevel(player) <= 0
        || (thrower == null && !AxesAgilityInput.holdsAxe(player)) || Mutations.farmed(player, e.entity())) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = refundedAt.get(player.uuid());
    if (last != null && now - last < byLevel(getConfig().refundIntervalMillisByLevel, getActiveLevel(player))) {
      return;
    }
    if (AgilityDash.refundAirCharge(player)) {
      refundedAt.put(player.uuid(), now);
    }
  }

  /** A dash aimed at {@code target}, started at {@code from}, watched until tick {@code until}. */
  private record Chase(LivingRef target, Vec3 from, long until) {
  }

  @ConfigDescription("Dash at a creature with an axe to arrive swinging; an axe kill in the air gives a dash charge back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage on the arrival swing at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] bonusByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Shortest time between charge refunds at levels 1, 2 and 3, in milliseconds.", impact = "Lower values refund more often.")
    long[] refundIntervalMillisByLevel = {2_000L, 1_500L, 1_000L};
    @ConfigDoc(value = "Blocks from the creature at which the dash lands the swing.", impact = "Higher values strike from farther.")
    double arrivalReach = 3D;
    @ConfigDoc(value = "Width of the look cone a target must stand in, in degrees.", impact = "Higher values aim more loosely.")
    double coneDegrees = 15D;
    @ConfigDoc(value = "Blocks from the eyes a target may stand when the dash starts.", impact = "Higher values aim at farther creatures.")
    double aimReach = 10D;
    @ConfigDoc(value = "Ticks after a dash starts in which it can still arrive.", impact = "Higher values allow longer dashes.")
    int dashTicks = 20;
  }
}
