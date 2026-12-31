package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCurseOfFrailty;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Chronos, third ability: Curse of Frailty drags on an attacker's swings. A player swings slower; a mob
 * has that share of its swings fall short while the curse lasts. Each swing a mob loses at you takes time off Second
 * Chance's recharge, never below a share of it, and drains the lost swing's damage from the mob into you.
 */
public final class DraggingCurse extends PairAbility<DraggingCurse.Config> {
  private static final String SLOT = "drag";
  private static final int MAX_DRAGGED = 512;
  private static final Id MAGIC = Id.minecraft("magic");
  private final Map<UUID, Drag> dragged = new ConcurrentHashMap<>();
  private final Map<UUID, Charge> charges = new ConcurrentHashMap<>();
  private Subscription rewindHook = Subscription.NONE;

  public DraggingCurse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
    requires(TragoulCurseOfFrailty.ID, SecondChance.ID);
    needs(PlatformNeed.attribute(Attributes.ATTACK_SPEED));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().mobWhiffByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().refundMillisByLevel, level), 1), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    SecondChance chance = PairAbility.owned(SecondChance.ID, SecondChance.class);
    if (chance != null) {
      rewindHook = chance.observe((PlayerRef player, SecondChance.Return path, boolean landed) -> {
        if (!landed) {
          long now = System.currentTimeMillis();
          long left = ChronosHourglassGuard.DEATH_SAVE.remaining(player, now);
          if (left > 0L && left != Long.MAX_VALUE) {
            charges.put(player.uuid(), new Charge(now + left, left));
          }
        }
      });
    }
  }

  @Override
  public void unregister() {
    rewindHook.cancel();
    dragged.clear();
    charges.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.LOW)
  public void swing(EntityDamageByEntityEvent e) {
    if (dragged.isEmpty() || !(e.damager() instanceof LivingRef attacker)) {
      return;
    }
    Drag drag = dragged.get(attacker.uuid());
    if (drag == null) {
      return;
    }
    if (drag.until < System.currentTimeMillis()) {
      dragged.remove(attacker.uuid(), drag);
      return;
    }
    if (drag.slowsBySpeed || attacker instanceof PlayerRef) {
      return;
    }
    boolean lost;
    synchronized (drag) {
      drag.debt += drag.share;
      lost = drag.debt >= 1D - 1.0E-9D;
      if (lost) {
        drag.debt -= 1D;
      }
    }
    if (!lost) {
      return;
    }
    double damage = e.damage();
    e.setCancelled(true);
    TragoulCues.play(this, attacker, TragOulDeclarations.CUE_WHIFF, FxArgs.EMPTY, FxPriority.COMBAT, null,
        (FxEmitter ignored) -> {
        });
    if (e.entity() instanceof PlayerRef owner && owner.uuid().equals(drag.owner) && getActiveLevel(owner) > 0) {
      lostSwing(owner, attacker, damage);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker == null) {
      return;
    }
    Drag drag = dragged.get(attacker.uuid());
    if ((drag != null && drag.until >= System.currentTimeMillis())
        || ThornsHits.level(player, TragoulCurseOfFrailty.ID) <= 0) {
      return;
    }
    fire(player, attacker, null, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef player = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !canDamageTarget(player, attacker)
        || dragged.size() >= MAX_DRAGGED) {
      return Outcome.MISSED;
    }
    int ticks = getConfig().dragTicks;
    boolean bySpeed = attacker instanceof PlayerRef && attacker.hasAttribute(Attributes.ATTACK_SPEED);
    double share = attacker instanceof PlayerRef ? byLevel(getConfig().slowByLevel, use.level())
        : byLevel(getConfig().mobWhiffByLevel, use.level());
    if (bySpeed) {
      AdaptAttributeService.get().applyTimed(attacker, getId().toString(), SLOT, Attributes.ATTACK_SPEED, -share,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    }
    dragged.put(attacker.uuid(), new Drag(player.uuid(), System.currentTimeMillis() + (ticks * 50L), share, bySpeed));
    double pace = Math.max(0.1D, 1D - share);
    if (attacker instanceof PlayerRef cursed) {
      ClientStatePort clients = ClientStatePort.current();
      if (clients.renders(cursed)) {
        clients.swingSpeed(cursed, pace, ticks);
      }
    }
    AccentPort.current().swingSpeed(attacker, pace, ticks);
    TragoulCues.play(this, attacker.location().add(0, attacker.height() * 0.6D, 0), TragOulDeclarations.CUE_DRAG_CURSE,
        FxArgs.builder().number("height", attacker.height()).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.burst(Particles.SMOKE, 6, 0.3D));
    return Outcome.lasting(attacker, ticks);
  }

  /** A swing the dragged mob lost at its owner: time back on Second Chance and the swing's damage drained from the mob. */
  private void lostSwing(PlayerRef owner, LivingRef attacker, double damage) {
    if (attacker instanceof PlayerRef || Mutations.farmed(owner, attacker)) {
      return;
    }
    int level = getActiveLevel(owner);
    SecondChance chance = PairAbility.owned(SecondChance.ID, SecondChance.class);
    if (chance != null && chance.isEnabled()) {
      long now = System.currentTimeMillis();
      Charge charge = charge(owner, now);
      if (charge != null) {
        long taken = chance.reduceCooldown(owner, byLevel(getConfig().refundMillisByLevel, level),
            (long) (charge.full * getConfig().floorFraction));
        if (taken > 0L) {
          charges.put(owner.uuid(), new Charge(charge.deadline - taken, charge.full));
        }
      }
    }
    double drained = Math.min(getConfig().maxDrainPerSwing, damage);
    if (drained > 0D) {
      AdaptApi.scheduler().runEntity(attacker, () -> {
        if (!attacker.isValid() || attacker.isDead() || !AdaptationDamageTargets.allows(attacker, false)
            || !canDamageTarget(owner, attacker)) {
          return;
        }
        double before = attacker.health();
        AbilityDamage.dealAs(attacker, drained, MAGIC, owner);
        double lost = Math.max(0D, before - (attacker.isDead() ? 0D : attacker.health()));
        AdaptApi.scheduler().runEntity(owner, () -> feed(owner, lost));
      });
    }
  }

  private void feed(PlayerRef owner, double lost) {
    CrimsonTide tide = ThornsHits.tide();
    if (tide != null && lost > 0D && owner.isOnline() && !owner.isDead()) {
      tide.siphon(owner, lost, false);
    }
  }

  /**
   * The running charge of the player's rewind and death save with the full length it started at, which sets the floor
   * refunds cannot cut below. A charge first seen part way through counts from what is left of it then.
   */
  private Charge charge(PlayerRef owner, long now) {
    long left = ChronosHourglassGuard.DEATH_SAVE.remaining(owner, now);
    if (left <= 0L || left == Long.MAX_VALUE) {
      return null;
    }
    long deadline = now + left;
    Charge known = charges.get(owner.uuid());
    if (known == null || deadline > known.deadline + getConfig().chargeSlackMillis) {
      known = new Charge(deadline, left);
      charges.put(owner.uuid(), known);
    }
    return known;
  }

  private static final class Drag {
    private final UUID owner;
    private final long until;
    private final double share;
    private final boolean slowsBySpeed;
    private double debt;

    private Drag(UUID owner, long until, double share, boolean slowsBySpeed) {
      this.owner = owner;
      this.until = until;
      this.share = share;
      this.slowsBySpeed = slowsBySpeed;
    }
  }

  private record Charge(long deadline, long full) {
  }

  @ConfigDescription("Curse of Frailty drags on an attacker's swings: mobs lose swings that take time off Second Chance's recharge and drain into you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much slower a cursed player swings, at levels 1, 2 and 3.", impact = "Higher values cut more of a player's attack speed.")
    double[] slowByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Share of a cursed mob's swings that fall short, at levels 1, 2 and 3.", impact = "Higher values lose more swings, and refund and drain more.")
    double[] mobWhiffByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "How long the drag lasts, in ticks.", impact = "Higher values keep attackers slow for longer.")
    int dragTicks = 60;
    @ConfigDoc(value = "Time each lost swing takes off Second Chance's recharge, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values bring the rewind back sooner in a brawl.")
    long[] refundMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Share of the full recharge that refunds can never cut below.", impact = "Higher values keep rewinds further apart.")
    double floorFraction = 0.5D;
    @ConfigDoc(value = "Most damage one lost swing drains from its mob into you.", impact = "Higher values drain heavy hitters harder.")
    double maxDrainPerSwing = 20D;
    @ConfigDoc(value = "Milliseconds a recharge deadline may move later before it counts as a fresh charge.", impact = "Higher values tolerate more clock drift between reads.")
    long chargeSlackMillis = 1_000L;
  }
}
