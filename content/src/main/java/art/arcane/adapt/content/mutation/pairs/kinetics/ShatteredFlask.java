package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Kinetics leading Brewing, second ability: a landed mace smash breaks the first splash or lingering potion in the
 * hotbar at the impact. A splash gives its full effect to everything in a radius that grows with the fall; a lingering
 * potion leaves its cloud at that radius.
 */
public final class ShatteredFlask extends PairAbility<ShatteredFlask.Config> {
  static final Id CUE = Id.adapt("kinetics/shattered_flask");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id SPLASH = Id.minecraft("splash_potion");
  private static final Id LINGERING = Id.minecraft("lingering_potion");
  private static final Id GLASS = Id.minecraft("block.glass.break");
  private static final Id BREAK = Id.minecraft("entity.splash_potion.break");
  private static final int HOTBAR = 9;

  public ShatteredFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusCapByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().blocksPerRadius, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), e.target().location(), false, (Double) (double) p.fallDistance());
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
    fire(p, target, target.location(), false, (Double) Math.max((double) p.fallDistance(), MaceSmash.SMASH_FALL + 1.0E-3D));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Double fall = context(Double.class);
    LivingRef target = use.target();
    if (fall == null || fall <= MaceSmash.SMASH_FALL || target == null) {
      return Outcome.MISSED;
    }
    int slot = flask(p);
    if (slot < 0) {
      return Outcome.MISSED;
    }
    ItemRef flask = p.inventory().item(slot);
    List<EffectInstance> effects = Brews.effects(flask);
    boolean lingering = LINGERING.equals(flask.type());
    double radius = radius(fall, use.level());
    Loc at = target.location();
    Rgb tint = BrewFx.color(flask);
    spend(p, slot);
    if (lingering) {
      Brews.burst(this, p, at, radius, effects, true);
    } else {
      for (LivingRef creature : within(p, at, radius)) {
        Brews.dose(this, p, creature, effects);
      }
    }
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    cue(at, new FxCue(CUE, KineticsKit.args(this).color("tint", tint).number("radius", radius)
            .flag("lingering", lingering).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.dustRing(tint, radius * 0.5D, 16, 1.1F).dustRing(tint, radius, 28, 1.1F)
            .dustBurst(tint, 14, 0.6D, 1.3F).sound(BREAK, 0.7F, 1.0F).sound(GLASS, 0.4F, 1.4F));
    addStat(p, "kinetics.shattered-flask.flasks", 1);
    return Outcome.QUIET;
  }

  /** The radius a smash that fell {@code fall} blocks breaks the flask at, capped for {@code level}. */
  double radius(double fall, int level) {
    Config c = getConfig();
    return Math.min(byLevel(c.radiusCapByLevel, level), c.baseRadius + Math.max(0D, fall) / c.blocksPerRadius);
  }

  /** The first hotbar slot holding a splash or lingering potion with an effect, else -1. */
  private static int flask(PlayerRef p) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = p.inventory().item(slot);
      if (item != null && !item.isEmpty() && (SPLASH.equals(item.type()) || LINGERING.equals(item.type()))
          && !Brews.effects(item).isEmpty()) {
        return slot;
      }
    }
    return -1;
  }

  private static void spend(PlayerRef p, int slot) {
    ItemRef item = p.inventory().item(slot);
    if (item.amount() > 1) {
      item.setAmount(item.amount() - 1);
      p.inventory().setItem(slot, item);
    } else {
      p.inventory().clear(slot);
    }
  }

  /** The creatures within {@code radius} of {@code at} other than the player, nearest first, at most the config cap. */
  private List<LivingRef> within(PlayerRef p, Loc at, double radius) {
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius / 2D, radius)) {
      if (entity instanceof LivingRef creature && creature.isValid() && !creature.uuid().equals(p.uuid())
          && at.distance(creature.location()) < radius) {
        found.add(creature);
      }
    }
    found.sort(Comparator.comparingDouble((LivingRef creature) -> at.distance(creature.location())));
    return found.size() > getConfig().maxCreatures ? found.subList(0, getConfig().maxCreatures) : found;
  }

  @ConfigDescription("A landed mace smash breaks the first splash or lingering potion in your hotbar at the impact, over a wider area the farther you fell.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the burst before any fall counts, in blocks. Matches a vanilla splash at 4.", impact = "Higher values widen every burst.")
    double baseRadius = 4D;
    @ConfigDoc(value = "Blocks fallen for each extra block of radius.", impact = "Higher values need a longer fall to widen the burst.")
    double blocksPerRadius = 2D;
    @ConfigDoc(value = "Largest radius at levels 1, 2 and 3, in blocks.", impact = "Higher values let a long fall reach further.")
    double[] radiusCapByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Most creatures one burst gives its effect to, nearest first.", impact = "Higher values reach more of a crowd but cost more per smash.")
    int maxCreatures = 48;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
