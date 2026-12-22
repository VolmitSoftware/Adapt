package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityRollLanding;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Agility, first ability: crouch into the landing of a mace fall that hit nothing, as Roll Landing
 * reads it, and the smash bursts out of the ground around you instead of into your legs. You roll out unhurt.
 */
public final class BreakfallQuake extends PairAbility<BreakfallQuake.Config> {
  static final Id CUE = Id.adapt("kinetics/breakfall_quake");
  static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SMASH_HEAVY = Id.minecraft("item.mace.smash_ground_heavy");
  /** Share of a body's ground speed it keeps each tick, from block slipperiness and air resistance. */
  private static final double GROUND_KEEP = 0.546D;
  private final Map<UUID, Fall> falls = playerState();
  private final Map<UUID, Long> quaked = playerState();

  public BreakfallQuake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
    requires(AgilityRollLanding.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 1), 3);
  }

  /** The player's own jump starts a fall that counts. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      falls.put(e.player().uuid(), new Fall(false, false, 0F));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    Fall fall = falls.get(p.uuid());
    if (!p.isOnGround()) {
      if (fall == null && FallGuard.launched(p) && getActiveLevel(p) > 0) {
        fall = new Fall(false, false, 0F);
      }
      if (fall != null) {
        falls.put(p.uuid(), new Fall(true, fall.hit(), Math.max(fall.peak(), p.fallDistance())));
      }
      return;
    }
    if (fall == null || !fall.airborne()) {
      return;
    }
    falls.remove(p.uuid());
    // Falls under three blocks deal no fall damage, so no damage event lands them; the landing move does.
    if (qualifies(p, fall)) {
      fire(p, null, p.location(), false, new Landing(fall.peak(), null));
    }
  }

  /** Before Roll Landing (HIGHEST) and after FallGuard (LOW): a launch guard may already have cancelled the fall. */
  @Handle(priority = EventPriority.HIGH)
  @ReceiveCancelledEvents
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef p)) {
      return;
    }
    Long at = quaked.get(p.uuid());
    if (at != null && AdaptApi.clock().tick() - at <= 2L) {
      e.setCancelled(true);
      return;
    }
    Fall fall = falls.get(p.uuid());
    if (fall == null || !fall.airborne()) {
      return;
    }
    Fall landed = new Fall(true, fall.hit(), Math.max(fall.peak(), p.fallDistance()));
    falls.remove(p.uuid());
    if (qualifies(p, landed)) {
      fire(p, null, p.location(), false, new Landing(landed.peak(), e));
    }
  }

  /** Any hit the falling player lands on a creature spends the fall: the smash connected. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef p && e.entity() instanceof LivingRef) {
      falls.computeIfPresent(p.uuid(), (UUID id, Fall fall) -> new Fall(fall.airborne(), true, fall.peak()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    falls.remove(e.player().uuid());
  }

  private boolean qualifies(PlayerRef p, Fall fall) {
    if (fall.hit() || fall.peak() <= MaceSmash.SMASH_FALL || getActiveLevel(p) <= 0
        || !ItemKinds.isMace(p.inventory().mainHand()) || p.isGliding() || p.isInWater() || p.vehicle() != null) {
      return false;
    }
    // A mutated Agility fuses Roll Landing into Untouchable, which keeps no crouch window: the held crouch counts.
    AgilityRollLanding roll = PairAbility.owned(AgilityRollLanding.ID, AgilityRollLanding.class);
    return p.isSneaking() || roll != null && roll.rollQueued(p);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Landing landing = context(Landing.class);
    if (landing == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    if (landing.damage() != null) {
      landing.damage().setCancelled(true);
    }
    quaked.put(p.uuid(), AdaptApi.clock().tick());
    Loc at = p.location();
    ItemRef mace = p.inventory().mainHand();
    double fall = Math.min(landing.fall(), getConfig().maxFall);
    double share = byLevel(getConfig().shareByLevel, level);
    int slowTicks = byLevel(getConfig().slowTicksByLevel, level);
    List<LivingRef> ring = KineticsKit.foes(this, p, at, byLevel(getConfig().radiusByLevel, level),
        KineticsKit.MAX_CREATURES);
    for (LivingRef foe : ring) {
      double damage = ringDamage(MaceSmash.damageFor(mace, fall, foe), share, foe instanceof PlayerRef,
          getConfig().playerCap);
      AdaptApi.scheduler().runEntity(foe, () -> {
        if (!foe.isValid() || foe.isDead()) {
          return;
        }
        AbilityDamage.deal(foe, damage, p);
        if (!(foe instanceof PlayerRef)) {
          foe.addEffect(EffectInstance.of(SLOWNESS, slowTicks, getConfig().slowAmplifier));
        }
      });
      if (KineticsWindburst.push(p, foe, getConfig().pushForce)) {
        AdaptApi.scheduler().runEntity(foe, () -> foe.setVelocity(foe.velocity().add(0D, getConfig().pushLift, 0D)));
      }
    }
    p.setFallDistance(0F);
    roll(p, at);
    quake(p, at, level, ring.size());
    HudStatus.cooldown(p, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** A ring creature's share of the smash; a player takes at most {@code playerCap}. */
  static double ringDamage(double smash, double share, boolean player, double playerCap) {
    double damage = smash * share;
    return player ? Math.min(damage, playerCap) : damage;
  }

  /** Forward along the landing, at least fast enough to slide {@link Config#rollBlocks}, keeping any faster speed. */
  private void roll(PlayerRef p, Loc at) {
    Vec3 flat = p.velocity().withY(0D);
    Vec3 look = at.direction().withY(0D);
    Vec3 heading = flat.lengthSquared() > 1.0E-4D ? flat.normalize()
        : look.lengthSquared() > 1.0E-6D ? look.normalize() : new Vec3(0D, 0D, 1D);
    double speed = Math.max(flat.length(), getConfig().rollBlocks * (1D - GROUND_KEEP));
    p.setVelocity(heading.multiply(speed).withY(Math.max(0D, p.velocity().y())));
    AgilityRollLanding.rollFx(this, p, at, getConfig().rollDust);
  }

  /** Cracked chips of the landed block run out in a ring to the radius under a low knee-height dust ring. */
  private void quake(PlayerRef p, Loc at, int level, int thrown) {
    BlockStateRef floor = KineticsKit.ground(p).state();
    double radius = byLevel(getConfig().radiusByLevel, level);
    cue(at, new FxCue(CUE, KineticsKit.args(this).number("radius", radius).id("block", floor.type())
            .integer("thrown", thrown).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .ring(Particles.blockCrack(floor), radius, 16, 0.1D)
        .dustRing(SkillMaterial.AGILITY_AIR, radius * 0.6D, 12, 0.8F)
        .sound(SMASH_HEAVY, 0.9F, 0.9F));
  }

  /** The fall the player is in: whether it left the ground, whether a hit landed, and the deepest fall distance. */
  private record Fall(boolean airborne, boolean hit, float peak) {
  }

  /** What the landing handler hands to {@link #run}: the fall and, for a damaging landing, its damage event. */
  private record Landing(double fall, @Nullable EntityDamageEvent damage) {
  }

  @ConfigDescription("Crouch as you land a mace fall that hit nothing: the smash bursts from the ground around you and you roll out unhurt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the ground burst at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of a crowd.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Share of the missed smash each creature in the ring takes at levels 1, 2 and 3.", impact = "Higher values make a missed smash hurt the crowd more.")
    double[] shareByLevel = {0.5D, 0.7D, 0.9D};
    @ConfigDoc(value = "Most fall the burst counts, in blocks.", impact = "Higher values let taller dives hit harder.")
    double maxFall = 16D;
    @ConfigDoc(value = "Slowness on creatures in the ring at levels 1, 2 and 3, in ticks.", impact = "Higher values hold the crowd back longer.")
    int[] slowTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Slowness amplifier; 1 is Slowness II.", impact = "Higher values slow the crowd harder.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Most damage a player in the ring takes.", impact = "Higher values make the burst stronger in PvP.")
    double playerCap = 6D;
    @ConfigDoc(value = "Windburst's push on each creature in the ring.", impact = "Higher values throw the crowd farther.")
    double pushForce = 1.0D;
    @ConfigDoc(value = "Upward speed added to the push, in blocks per tick.", impact = "Higher values throw the crowd higher.")
    double pushLift = 0.35D;
    @ConfigDoc(value = "About how far you roll forward out of the landing, in blocks.", impact = "Higher values roll you farther clear.")
    double rollBlocks = 3D;
    @ConfigDoc(value = "Dust thrown by the roll.", impact = "Higher values kick up more dust.")
    int rollDust = 10;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
