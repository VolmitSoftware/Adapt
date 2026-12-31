package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Axes, second ability: a full-charge axe kill blinks you beside the nearest hostile you can see, with the
 * swing recharged and the dead creature's Sunder stacks carried onto the new target, link after link.
 */
public final class NextInLine extends PairAbility<NextInLine.Config> {
  static final Id CUE = Id.adapt("rift/next_in_line");
  private static final String SURGE_SLOT = "next-in-line";
  /** Vanilla scales a swing's damage by 0.2 + 0.8 x strength squared. */
  private static final double WEAK_SHARE = 0.2D;
  private static final int CANDIDATES = 8;

  private final Map<UUID, Swing> swings = playerState();
  private final Map<UUID, Chain> chains = playerState();
  private final Map<UUID, Boolean> surging = playerState();

  public NextInLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().linksByLevel, level), 2);
  }

  /** The charge is read here, before vanilla resets it for the hit. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PrePlayerAttackEntityEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || !e.willAttack() || !(e.attacked() instanceof LivingRef target)
        || !AxesKit.countsAsAxe(p, p.inventory().mainHand()) || getActiveLevel(p) <= 0) {
      return;
    }
    swings.put(p.uuid(), new Swing(target.uuid(), AdaptApi.clock().tick(), p.attackStrength()));
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef p)
        || !(e.entity() instanceof LivingRef target) || getActiveLevel(p) <= 0) {
      return;
    }
    if (surging.remove(p.uuid()) != null) {
      AdaptAttributeService.get().remove(p, getId().toString(), SURGE_SLOT, Attributes.ATTACK_SPEED);
    }
    if (fresh(p, target) == null && AxesKit.countsAsAxe(p, p.inventory().mainHand())) {
      swings.put(p.uuid(), new Swing(target.uuid(), AdaptApi.clock().tick(), unseenStrength(p, e.damage())));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef p = e.killer();
    LivingRef dead = e.entity();
    if (p == null || e.platformCancelled() || dead.uuid().equals(p.uuid()) || getActiveLevel(p) <= 0
        || !AxesKit.countsAsAxe(p, p.inventory().mainHand())) {
      return;
    }
    Swing swing = fresh(p, dead);
    if (swing == null || swing.strength() < getConfig().strengthGate) {
      return;
    }
    fire(p, null, dead.location(), false, new Kill(dead, AxesKit.sunderStacks(p, dead)));
  }

  @Override
  public Outcome run(BlockUse use) {
    Kill kill = context(Kill.class);
    if (kill == null) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    int level = use.level();
    long now = AdaptApi.clock().millis();
    Chain chain = chains.get(p.uuid());
    if (chain == null || now - chain.lastKill > getConfig().chainWindowMillis) {
      chain = new Chain();
      chains.put(p.uuid(), chain);
    }
    chain.lastKill = now;
    int cap = byLevel(getConfig().linksByLevel, level);
    if (chain.links >= cap || now - chain.lastLink < getConfig().minGapMillis) {
      return Outcome.MISSED;
    }
    LivingRef next = next(p, kill.dead(), byLevel(getConfig().reachByLevel, level));
    Loc spot = next == null ? null : RiftAxeSteps.beside(p, next);
    if (spot == null) {
      return Outcome.MISSED;
    }
    if (!SafeTeleport.admits(this, p, p, spot)) {
      chain.links = cap;
      return Outcome.MISSED;
    }
    Loc origin = p.location();
    RiftTeleports.blinking(p, spot);
    if (!SafeTeleport.moveEntity(this, p, p, spot)) {
      chain.links = cap;
      return Outcome.MISSED;
    }
    chain.links++;
    chain.lastLink = now;
    AdaptApi.scheduler().runEntity(p, () -> recharge(p), 1L);
    if (kill.stacks() > 0) {
      AdaptApi.scheduler().runEntity(next, () -> AxesKit.addSunder(p, next, kill.stacks()));
    }
    HudStatus.charges(p.uuid(), this, cap - chain.links, cap);
    show(p, kill.dead().location(), origin, spot, kill.stacks());
    return Outcome.QUIET;
  }

  /** The nearest hostile creature within {@code reach} of the player that they can see and may hit. */
  private @Nullable LivingRef next(PlayerRef p, LivingRef dead, double reach) {
    Loc eye = p.eyeLocation();
    List<LivingRef> found = RiftArrivals.nearest(p.location(), reach, CANDIDATES, LivingRef.class,
        (LivingRef mob) -> !(mob instanceof PlayerRef) && !mob.uuid().equals(dead.uuid()) && mob.has(EntityTrait.ENEMY)
            && TargetRules.harmable(this, p, mob)
            && RiftBlinkPath.hasClearSight(eye, mob.location().add(0D, mob.height() * 0.5D, 0D)));
    return found.isEmpty() ? null : found.getFirst();
  }

  /**
   * Refills the swing one tick after the blink. Where the server cannot set the charge and the client is vanilla, a
   * short attack-speed surge fills it within a couple of ticks and ends on the next hit.
   */
  private void recharge(PlayerRef p) {
    if (!p.isOnline() || p.isDead()) {
      return;
    }
    boolean server = p.setAttackStrength(1F);
    ClientStatePort client = ClientStatePort.current();
    if (client.renders(p)) {
      client.attackCharge(p, 1F);
    } else if (!server) {
      surging.put(p.uuid(), Boolean.TRUE);
      AdaptAttributeService.get().applyTimed(p, getId().toString(), SURGE_SLOT, Attributes.ATTACK_SPEED,
          getConfig().attackSpeedSurge, AttributeOperation.ADD_MULTIPLIED_BASE, getConfig().surgeTicks);
    }
  }

  /** Splinters and violet sparks at the body, a streak to the arrival and wood chips where you land. */
  private void show(PlayerRef p, Loc body, Loc origin, Loc spot, int stacks) {
    Loc chest = body.add(0D, 0.9D, 0D);
    FxArgs args = FxArgs.builder()
        .number("dx", chest.x() - spot.x()).number("dy", chest.y() - spot.y()).number("dz", chest.z() - spot.z())
        .integer("stacks", stacks).build();
    cue(spot, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
      fallback.dustBurst(SkillMaterial.AXES_BARK, 6, 0.3D, 0.8F)
          .dustBurst(SkillMaterial.RIFT_VIOLET, 4, 0.25D, 0.7F)
          .chord(Sounds.ITEM_AXE_STRIP, 0.6F, 1.0F, Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.2F);
      RiftCues.threadRig(this, chest, spot.add(0D, 0.9D, 0D), p);
    });
  }

  /** The swing posted for this target this tick or the one before, else null. */
  private @Nullable Swing fresh(PlayerRef p, LivingRef target) {
    Swing swing = swings.get(p.uuid());
    return swing != null && swing.target().equals(target.uuid()) && AdaptApi.clock().tick() - swing.tick() <= 1L
        ? swing : null;
  }

  /** A hit with no pre-attack event (Spigot): the charge read back from the damage against the attack damage. */
  private static float unseenStrength(PlayerRef p, double damage) {
    if (!p.hasAttribute(Attributes.ATTACK_DAMAGE)) {
      return 1F;
    }
    double full = p.attributeValue(Attributes.ATTACK_DAMAGE);
    double share = full > 0D ? Math.max(0D, (damage / full - WEAK_SHARE) / (1D - WEAK_SHARE)) : 1D;
    return (float) Math.min(1D, Math.sqrt(share));
  }

  private record Swing(UUID target, long tick, float strength) {
  }

  private record Kill(LivingRef dead, int stacks) {
  }

  private static final class Chain {
    private int links;
    private long lastKill;
    private long lastLink = Long.MIN_VALUE / 2L;
  }

  @ConfigDescription("A full-charge axe kill blinks you beside the next enemy in sight, swing recharged and armor shred carried over.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the next enemy may be at levels 1, 2 and 3, in blocks.", impact = "Higher values reach enemies spread wider apart.")
    double[] reachByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Most blinks in one chain at levels 1, 2 and 3.", impact = "Higher values clear bigger packs in one run.")
    int[] linksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Time without a kill that ends a chain, in milliseconds.", impact = "Higher values leave more time to finish each enemy.")
    long chainWindowMillis = 2_000L;
    @ConfigDoc(value = "Least time between two blinks of a chain, in milliseconds.", impact = "Lower values let quick kills link faster.")
    long minGapMillis = 1_000L;
    @ConfigDoc(value = "Attack charge the killing swing needs, from 0 to 1.", impact = "Higher values ask for a fuller swing.")
    double strengthGate = 0.9D;
    @ConfigDoc(value = "Attack speed added, as a share of base, to refill the swing where the server cannot set the charge.", impact = "Higher values refill the swing faster on those servers.")
    double attackSpeedSurge = 9D;
    @ConfigDoc(value = "Longest the attack-speed refill lasts, in ticks, when no hit ends it sooner.", impact = "Higher values keep the refill waiting longer.")
    int surgeTicks = 20;
  }
}
