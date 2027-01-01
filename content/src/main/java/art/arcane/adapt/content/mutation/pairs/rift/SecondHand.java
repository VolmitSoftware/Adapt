package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosTemporalEcho;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.WeaponStrike;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Chronos, third ability: a Phase Step blink soon after a melee hit leaves a shade of you at the spot you
 * left. For a few seconds every melee blow you land anywhere is repeated by the shade onto the nearest hostile beside it.
 */
public final class SecondHand extends PairAbility<SecondHand.Config> {
  private static final Id CUE = Id.adapt("rift/second_hand");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id SWING_SOUND = Id.minecraft("entity.player.attack.sweep");
  private static final long MILLIS_PER_TICK = 50L;

  private final Map<UUID, Long> lastMelee = playerState();
  private final Map<UUID, Shade> shades = playerState();

  public SecondHand(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_sword"));
  }

  @Override
  public void unregister() {
    lastMelee.clear();
    shades.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lifeMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** Notes each melee hit the player lands, and has a living shade repeat it. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !e.causingEntity().uuid().equals(player.uuid())
        || !(e.entity() instanceof LivingRef victim) || AbilityDamage.dealing() || !melee(e)
        || getActiveLevel(player) <= 0) {
      return;
    }
    long now = AdaptApi.clock().tick();
    lastMelee.put(player.uuid(), now);
    Shade shade = shades.get(player.uuid());
    if (shade == null || now >= shade.until || e.damage() <= 0D || victim.uuid().equals(player.uuid())) {
      return;
    }
    ItemRef weapon = player.inventory().mainHand();
    double hit = e.damage();
    long delay = getConfig().delayTicks;
    AdaptApi.scheduler().runAt(shade.at, () -> {
      if (!find(player, shade).isEmpty()) {
        swing(shade);
        AdaptApi.scheduler().runAt(shade.at, () -> echo(player, shade, weapon, hit), delay);
      }
    });
  }

  private static boolean melee(EntityDamageByEntityEvent e) {
    return e.cause() == DamageCause.ENTITY_ATTACK || e.cause() == DamageCause.ENTITY_SWEEP_ATTACK;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !RiftMoves.isPhase(e)) {
      return;
    }
    Long hit = lastMelee.get(player.uuid());
    if (hit == null || AdaptApi.clock().tick() - hit > getConfig().windowMillis / MILLIS_PER_TICK) {
      return;
    }
    fire(player, null, RiftMoves.from(e), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerTeleportEvent teleport = context(PlayerTeleportEvent.class);
    long now = AdaptApi.clock().tick();
    Shade standing = shades.get(player.uuid());
    if (teleport == null || (standing != null && now < standing.until)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int life = (int) (byLevel(getConfig().lifeMillisByLevel, level) / MILLIS_PER_TICK);
    Loc at = RiftMoves.from(teleport);
    EntityRef visual = ChronosTemporalEcho.shade(player, at, life);
    Shade shade = new Shade(at, now + life, level, visual);
    shades.put(player.uuid(), shade);
    AdaptApi.scheduler().runEntity(player, () -> end(player, shade), life, () -> shades.remove(player.uuid(), shade));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    Loc chest = at.add(0D, 1D, 0D);
    cue(chest, FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.burst(Particles.REVERSE_PORTAL, 8, 0.4D).sound(Id.minecraft("block.amethyst_block.chime"), 0.6F, 0.7F);
      ChronosCues.marksRig(this, at, FxKind.AESTHETIC, player, 0.4D, 1D);
    });
    return Outcome.QUIET;
  }

  private void end(PlayerRef player, Shade shade) {
    if (!shades.remove(player.uuid(), shade)) {
      return;
    }
    Loc chest = shade.at.add(0D, 1D, 0D);
    cue(chest, new FxCue(CUE, FxArgs.builder().flag("end", true).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.POOF, 8, 0.35D));
  }

  /** The shade's swing on its own decoy, where this server draws decoys. */
  private static void swing(Shade shade) {
    if (shade.visual != null) {
      DecoyPort.current().of(shade.visual).ifPresent((Decoy decoy) -> decoy.swing(Hand.MAIN_HAND));
    }
  }

  private List<LivingRef> find(PlayerRef player, Shade shade) {
    return RiftArrivals.nearest(shade.at, getConfig().reach, 1, LivingRef.class,
        (LivingRef living) -> hostile(player, living));
  }

  private boolean hostile(PlayerRef player, LivingRef living) {
    if (living.uuid().equals(player.uuid())) {
      return false;
    }
    if (living instanceof PlayerRef other) {
      return canPVP(player, other.location()) && TargetRules.harmable(this, player, other);
    }
    return (living.has(EntityTrait.MONSTER) || living.has(EntityTrait.ENEMY)) && canPVE(player, living)
        && TargetRules.harmable(this, player, living) && !isProtectedFriendly(player, living);
  }

  private void echo(PlayerRef player, Shade shade, ItemRef weapon, double hit) {
    if (!player.isOnline() || AdaptApi.clock().tick() >= shade.until || shades.get(player.uuid()) != shade) {
      return;
    }
    List<LivingRef> found = find(player, shade);
    if (found.isEmpty()) {
      return;
    }
    LivingRef target = found.get(0);
    double share = target instanceof PlayerRef ? getConfig().playerShare : byLevel(getConfig().shareByLevel, shade.level);
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead()) {
        return;
      }
      double amount = share * (hit + EnchantBoost.damageBonus(weapon, target));
      if (!(amount > 0D)) {
        return;
      }
      AbilityDamage.deal(target, amount, player);
      int fire = weapon == null || weapon.isEmpty() ? 0 : weapon.enchantmentLevel(FIRE_ASPECT);
      if (fire > 0) {
        target.setFireTicks(Math.max(target.fireTicks(), fire * WeaponStrike.FIRE_TICKS_PER_LEVEL));
      }
      Loc from = shade.at.add(0D, 1D, 0D);
      Loc to = target.location().add(0D, target.height() * 0.5D, 0D);
      FxArgs args = FxArgs.builder().flag("echo", true).number("dx", to.x() - from.x()).number("dy", to.y() - from.y())
          .number("dz", to.z() - from.z()).build();
      cue(from, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) ->
          fx.line(Particles.CRIT, to.x(), to.y(), to.z(), 6).sound(SWING_SOUND, 0.3F, 1.2F));
    });
  }

  private record Shade(Loc at, long until, int level, EntityRef visual) {
  }

  @ConfigDescription("A Phase Step blink soon after a melee hit leaves a shade that repeats your melee blows onto the nearest hostile beside it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after a melee hit a Phase Step blink still leaves the shade, in milliseconds.", impact = "Higher values forgive a later blink.")
    long windowMillis = 4_000L;
    @ConfigDoc(value = "How long the shade stays at levels 1, 2 and 3, in milliseconds.", impact = "Higher values echo more of your blows.")
    long[] lifeMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Share of each melee hit the shade repeats on mobs at levels 1, 2 and 3.", impact = "Higher values make the echo hit harder.")
    double[] shareByLevel = {0.45D, 0.60D, 0.75D};
    @ConfigDoc(value = "Share of each melee hit the shade repeats on players, at every level.", impact = "Higher values make the echo hit players harder where PvP is allowed.")
    double playerShare = 0.45D;
    @ConfigDoc(value = "How far from the shade a hostile creature may stand to take the echo, in blocks.", impact = "Higher values let the shade reach farther.")
    double reach = 3D;
    @ConfigDoc(value = "Ticks between your blow and the shade's echo.", impact = "Higher values delay the echo.")
    long delayTicks = 5L;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 7_000L, 6_000L};
    }
  }
}
