package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.PeriodicDamage;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Unarmed, second ability: a creature you grab as Grapple does, with a sneaking bare-hand hit, while you
 * burn catches fire and burns for as long as you hold on. Mutating Unarmed hands Grapple over to Seismic Throw, so the
 * grip is the ability's own. Where creatures can be held, a creature the burning player holds by any other grab, such
 * as the Grapple key, starts burning on the next check too.
 */
public final class BurningGrip extends PairAbility<BurningGrip.Config> {
  private static final int PULSE_TICKS = 20;
  private static final long HOLD_CHECK_MILLIS = 250L;
  private static final Vec3 HAND_OFFSET = new Vec3(0.0D, -0.5D, 1.3D);
  private final Map<UUID, Sear> searing = new ConcurrentHashMap<>();

  public BurningGrip(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("torch"));
    setInterval(HOLD_CHECK_MILLIS);
  }

  @Override
  public boolean hasTickDemand() {
    return HoldPort.current().available() && super.hasTickDemand();
  }

  /** Starts the burn on a creature the burning player holds by a grab that raised no hit. */
  @Override
  public void onTick() {
    if (!HoldPort.current().available()) {
      return;
    }
    searing.values().removeIf(Sear::spent);
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      if (ownerLevel(player.uuid()) > 0) {
        AdaptApi.scheduler().runEntity(player, () -> searHeld(player));
      }
    }
  }

  private void searHeld(PlayerRef player) {
    if (!player.isOnline() || !NetherKit.kindled(player) || bearsTool(player) || getActiveLevel(player) <= 0) {
      return;
    }
    Hold hold = HoldPort.current().of(player).filter(Hold::active).orElse(null);
    LivingRef target = hold == null ? null : hold.target()
        .filter(LivingRef.class::isInstance)
        .map(LivingRef.class::cast)
        .orElse(null);
    if (target == null) {
      return;
    }
    Sear sear = searing.get(target.uuid());
    if (sear == null || !sear.burning && sear.hold != hold) {
      fire(player, target, target.location(), false, hold);
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerSecondByLevel, level), 1), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext hit = resolveAttackContext(e);
    if (hit == null || !(hit.target() instanceof LivingRef target)
        || !(hit.attacker().isSneaking() || heldBy(hit.attacker(), target))
        || !NetherKit.kindled(hit.attacker()) || bearsTool(hit.attacker())) {
      return;
    }
    fire(hit.attacker(), target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double damage = byLevel(getConfig().damagePerSecondByLevel, use.level());
    target.setFireTicks(Math.max(target.fireTicks(), PULSE_TICKS * 2));
    long until = System.currentTimeMillis() + getConfig().holdMillis;
    int holdTicks = (int) (getConfig().holdMillis / 50L);
    Sear current = searing.get(target.uuid());
    if (current != null && current.burning) {
      current.until = Math.max(current.until, until);
      return Outcome.lasting(target, holdTicks);
    }
    Hold hold = context(Hold.class);
    if (hold == null && HoldPort.current().available() && HoldPort.current().holding(target).isEmpty()) {
      hold = HoldPort.current().begin(player, target, HoldSpec.builder(getConfig().maxHeldMass)
          .handOffset(HAND_OFFSET.multiply(player.hasAttribute(Attributes.SCALE) ? player.attributeValue(Attributes.SCALE) : 1D))
          .holderSlow(0.3D)
          .breakFree(HoldSpec.BreakFree.BY_MASS)
          .maxTicks(holdTicks)
          .build()).orElse(null);
    }
    Sear sear = new Sear(hold, until);
    searing.put(target.uuid(), sear);
    schedulePulse(player, target, damage, sear);
    return Outcome.lasting(target, holdTicks);
  }

  private void schedulePulse(PlayerRef player, LivingRef target, double damage, Sear sear) {
    if (!AdaptApi.scheduler().runEntity(target, () -> pulse(player, target, damage, sear), PULSE_TICKS,
        () -> searing.remove(target.uuid(), sear))) {
      searing.remove(target.uuid(), sear);
    }
  }

  /**
   * One second of burn. When the time runs out on a hold that continues, the entry stays, unburning, so the hold check
   * does not start the same hold's burn again; a new hold or hit can.
   */
  private void pulse(PlayerRef player, LivingRef target, double damage, Sear sear) {
    if (!player.isOnline() || !gripping(player, target) || !target.isValid() || target.isDead()
        || !NetherKit.within(player, target, getConfig().holdRange)) {
      searing.remove(target.uuid(), sear);
      return;
    }
    if (System.currentTimeMillis() > sear.until) {
      sear.burning = false;
      if (sear.hold == null) {
        searing.remove(target.uuid(), sear);
      }
      return;
    }
    target.setFireTicks(Math.max(target.fireTicks(), PULSE_TICKS * 2));
    PeriodicDamage.repeat(target, damage, player);
    cue(target.location().add(0D, 0.8D, 0D), new FxCue(NetherDeclarations.Cues.GRIP_SEAR, FxArgs.builder()
            .entity("holder", player.uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.FLAME, 5, 0.3D));
    schedulePulse(player, target, damage, sear);
  }

  private static boolean bearsTool(PlayerRef player) {
    return ItemKinds.isTool(player.inventory().mainHand()) || ItemKinds.isTool(player.inventory().offHand());
  }

  /** A burn on one creature: the hold it rides on, if any, and when it stops. */
  private static final class Sear {
    private final @Nullable Hold hold;
    private volatile long until;
    private volatile boolean burning = true;

    private Sear(@Nullable Hold hold, long until) {
      this.hold = hold;
      this.until = until;
    }

    private boolean spent() {
      return !burning && (hold == null || !hold.active());
    }
  }

  @Override
  public void unregister() {
    searing.clear();
    super.unregister();
  }

  /** Where creatures can be held, whether this player still holds the target; elsewhere, whether they sneak. */
  private static boolean gripping(PlayerRef player, LivingRef target) {
    return HoldPort.current().available() ? heldBy(player, target) : player.isSneaking();
  }

  private static boolean heldBy(PlayerRef player, LivingRef target) {
    return HoldPort.current().available() && HoldPort.current().holding(target)
        .map((Hold hold) -> hold.active() && player.uuid().equals(hold.holder().uuid())).orElse(false);
  }

  @ConfigDescription("Grapple a creature in the Nether, under Fire Resistance or while burning. Your grip sets it alight and sears it every second you hold on.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Heaviest creature a burning grip lifts and holds, where creatures can be held.", impact = "Higher values let you hold bigger creatures while they burn.")
    double maxHeldMass = 40D;
    @ConfigDoc(value = "Fire damage each second a creature stays held, at levels 1, 2 and 3.", impact = "Higher values burn held creatures faster.")
    double[] damagePerSecondByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Longest a hold keeps burning, in milliseconds.", impact = "Higher values let a long hold burn longer.")
    long holdMillis = 6000L;
    @ConfigDoc(value = "How far the held creature may be before the burn stops, in blocks.", impact = "Higher values keep burning a creature that drifts away.")
    double holdRange = 5D;
  }
}
