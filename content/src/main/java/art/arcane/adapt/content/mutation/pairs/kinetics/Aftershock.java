package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Kinetics leading Chronos, second ability: half a second after a landed mace smash an echo of it strikes the same
 * ground again. The echo is scored as a smash from at most ten blocks, damages and throws everything in reach, and is
 * dealt as plain magic damage so it is never a smash itself: it cannot echo and no smash hook reads it.
 */
public final class Aftershock extends PairAbility<Aftershock.Config> {
  static final Id CUE = Id.adapt("kinetics/aftershock");
  static final Id ECHO_DAMAGE = Id.minecraft("magic");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");

  /** A smash waiting for its echo: the fall it counted for and the mace that struck. */
  private record Smash(double fall, ItemRef mace) {
  }

  public Aftershock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 2);
    statLore(v, Format.duration(getConfig().delayTicks * 50D, 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), e.target().location(), false, new Smash(p.fallDistance(), e.weapon()));
    }
  }

  /** Spigot posts no smash attempt, so a smash there is read from its mace_smash hit. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AdaptApi.platform().host().family() != PlatformFamily.BUKKIT || !MACE_SMASH.equals(e.damageType())
        || e.damage() <= 0D || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)
        || !ItemKinds.isMace(p.inventory().mainHand()) || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, target, target.location(), false, new Smash(Math.max(p.fallDistance(), MaceSmash.SMASH_FALL + 1.0E-3D),
        p.inventory().mainHand()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Smash smash = context(Smash.class);
    LivingRef struck = use.target();
    if (smash == null || struck == null || smash.fall() <= MaceSmash.SMASH_FALL) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    Config c = getConfig();
    int level = use.level();
    double share = byLevel(c.shareByLevel, level);
    double damage = MaceSmash.damage(Math.min(smash.fall(), c.fallCap), smash.mace()) * share;
    double radius = Math.max(byLevel(c.radiusByLevel, level), KineticsWindburst.smashRadius(p));
    Loc impact = struck.location();
    if (!AdaptApi.scheduler().runAt(impact, () -> echo(p, impact, damage, radius), c.delayTicks)) {
      return Outcome.MISSED;
    }
    cue(impact, new FxCue(CUE, KineticsKit.args(this).number("radius", radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.dustRing(radius, 24, 1.0F)
            .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.7F, 1.4F));
    return Outcome.QUIET;
  }

  /** The echo itself: damage and a throw for every foe in reach of the impact. */
  private void echo(PlayerRef p, Loc impact, double damage, double radius) {
    if (!p.isOnline() || p.isDead() || !isRuntimeRegistered()) {
      return;
    }
    Config c = getConfig();
    int hit = 0;
    for (LivingRef foe : KineticsKit.foes(this, p, impact, radius, KineticsKit.MAX_CREATURES)) {
      if (!TargetRules.harmable(this, p, foe)) {
        continue;
      }
      foe.damage(foe instanceof PlayerRef ? Math.min(damage * c.playerShare, c.playerCap) : damage, ECHO_DAMAGE, p);
      if (foe instanceof PlayerRef || TargetRules.movable(p, foe)) {
        fling(foe, impact);
      }
      hit++;
    }
    addStat(p, "kinetics.aftershock.echoes", 1);
    addStat(p, "kinetics.aftershock.foes", hit);
  }

  private void fling(LivingRef foe, Loc impact) {
    Vec3 away = foe.location().position().subtract(impact.position()).withY(0D);
    Vec3 push = away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(getConfig().throwForce);
    AdaptApi.scheduler().runEntity(foe, () -> {
      if (foe.isValid() && !foe.isDead()) {
        foe.setVelocity(foe.velocity().add(push.x(), getConfig().throwLift, push.z()));
      }
    });
  }

  @ConfigDescription("Half a second after a landed mace smash, an echo of it strikes the same ground again and throws everything in reach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks between the smash and its echo.", impact = "Higher values give foes more time to leave the circle.")
    int delayTicks = 10;
    @ConfigDoc(value = "Share of the smash damage the echo deals at levels 1, 2 and 3.", impact = "Higher values make the echo hit harder.")
    double[] shareByLevel = {0.4D, 0.55D, 0.7D};
    @ConfigDoc(value = "Radius of the echo at levels 1, 2 and 3, in blocks; a wider smash radius from Comet or Windburst replaces it.", impact = "Higher values catch more of the crowd.")
    double[] radiusByLevel = {3D, 3.5D, 4D};
    @ConfigDoc(value = "Most blocks of fall the echo counts the smash from.", impact = "Higher values let a long fall echo harder.")
    double fallCap = 10D;
    @ConfigDoc(value = "Share of the echo players take.", impact = "Higher values make the echo hit players harder.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Most damage the echo deals to a player.", impact = "Higher values let the echo hurt players more.")
    double playerCap = 8D;
    @ConfigDoc(value = "Horizontal speed the echo throws creatures away from the impact, in blocks per tick.", impact = "Higher values throw farther.")
    double throwForce = 0.7D;
    @ConfigDoc(value = "Upward speed the echo adds to a thrown creature, in blocks per tick.", impact = "Higher values throw higher.")
    double throwLift = 0.45D;
  }
}
