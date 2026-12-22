package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Brewing, second ability: a trident thrown with a potion you brewed in the off hand is coated with
 * it, and every hit of the coat splashes the potion around what the trident strikes. The coat, a hit count and the
 * potion's effects, is kept with the player, so it carries across throws and cannot be traded or refilled.
 */
public final class TippedTrident extends PairAbility<TippedTrident.Config> {
  private static final int RECORD_BYTES = 640;
  private static final int INSTANT_HEALTH_PER_LEVEL = 4;
  private static final int INSTANT_DAMAGE_PER_LEVEL = 6;
  private static final int MAX_AMPLIFIER_SHIFT = 4;
  private static final Id MAGIC = Id.minecraft("magic");
  private final MutationStore.PlayerSlot<List<String>> coat;
  private final Map<UUID, Long> lastInstant = new ConcurrentHashMap<>();

  public TippedTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
    coat = MutationStore.player(this, "coat", DataCodecs.STRING_LIST, RECORD_BYTES);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 2);
    statLore(v, Format.duration(getConfig().playerInstantGapMillis, 0), 3);
  }

  @Override
  public void unregister() {
    lastInstant.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef trident = e.projectile();
    PlayerRef player = SeaborneKit.thrower(trident);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef potion = player.inventory().offHand();
    if (!Brews.effects(potion).isEmpty() && Brews.brewedBy(potion, player)) {
      fire(player, null, trident.location(), false, e);
    } else {
      List<EffectInstance> held = coated(player);
      if (!held.isEmpty()) {
        drip(player, trident, held);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0
        || coat.get(player) == null) {
      return;
    }
    fire(player, target, target.location(), Mutations.farmed(player, target), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ProjectileLaunchEvent launch = context(ProjectileLaunchEvent.class);
    if (launch != null) {
      return dip(player, launch.projectile(), use.level());
    }
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit != null && use.target() != null) {
      return splash(player, use.target().location(), use.level());
    }
    return Outcome.MISSED;
  }

  private Outcome dip(PlayerRef player, ProjectileRef trident, int level) {
    ItemRef potion = player.inventory().offHand();
    List<EffectInstance> effects = Brews.effects(potion);
    List<String> record = new ArrayList<>();
    record.add(Integer.toString(byLevel(getConfig().hitsByLevel, level)));
    for (EffectInstance effect : effects) {
      if (!effect.isInfinite() && record.size() <= getConfig().maxEffects) {
        record.add(effect.type() + "|" + effect.amplifier() + "|" + effect.durationTicks());
      }
    }
    if (record.size() < 2 || !coat.set(player, record)) {
      return Outcome.MISSED;
    }
    drip(player, trident, coated(player));
    if (potion.amount() <= 1) {
      player.inventory().setOffHand(AdaptApi.platform().host().items().empty());
    } else {
      potion.setAmount(potion.amount() - 1);
      player.inventory().setOffHand(potion);
    }
    Rgb color = BrewFx.color(effects);
    cue(player.location().add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.POTION_COAT, FxArgs.EMPTY),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(color, 1F), 8, 0D, 0D, 0D, 0.3D, 0D)
            .sound(Sounds.ENTITY_WITCH_THROW, 0.5F, 1.3F));
    return Outcome.QUIET;
  }

  /** One coat hit spent: the potion's lasting effects splash round the struck creature, its instant ones as splashes. */
  private Outcome splash(PlayerRef player, Loc at, int level) {
    List<String> held = coat.get(player);
    List<EffectInstance> effects = coated(player);
    if (held == null || effects.isEmpty()) {
      coat.clear(player);
      return Outcome.MISSED;
    }
    int left = Integer.parseInt(held.getFirst()) - 1;
    if (left <= 0) {
      coat.clear(player);
    } else {
      List<String> next = new ArrayList<>(held);
      next.set(0, Integer.toString(left));
      coat.set(player, next);
    }
    double radius = byLevel(getConfig().radiusByLevel, level);
    List<EffectInstance> lasting = new ArrayList<>();
    List<EffectInstance> instant = new ArrayList<>();
    for (EffectInstance effect : effects) {
      (Brews.instant(effect.type()) ? instant : lasting).add(effect);
    }
    AdaptApi.scheduler().runAt(at, () -> {
      if (!lasting.isEmpty()) {
        Brews.burst(this, player, at, radius, lasting, false);
      }
      if (!instant.isEmpty()) {
        splashInstants(player, at, radius, instant);
      }
    });
    Rgb color = BrewFx.color(effects);
    Fx.cue(this, at.add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.TIPPED_SPLASH, FxArgs.builder()
            .color("color", color).number("radius", radius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.dust(color, 1.2F), 14, radius * 0.4D, 0.4D, radius * 0.4D, 0D, 0D)
            .sound(Sounds.BLOCK_GLASS_BREAK, 0.5F, 1.4F));
    return Outcome.QUIET;
  }

  /**
   * Splashes instant effects as vanilla does, scaled by distance. A player takes them at most once in
   * {@link Config#playerInstantGapMillis} and only at the first level, so one Harming potion is never a dozen hits.
   */
  private void splashInstants(PlayerRef thrower, Loc at, double radius, List<EffectInstance> instant) {
    long now = System.currentTimeMillis();
    long gap = getConfig().playerInstantGapMillis;
    lastInstant.values().removeIf((Long then) -> now - then > gap);
    for (LivingRef living : SeaborneKit.around(thrower, at, radius)) {
      double share = 1D - at.distance(living.location()) / radius;
      if (share <= 0D) {
        continue;
      }
      List<EffectInstance> given = new ArrayList<>(instant.size());
      for (EffectInstance effect : instant) {
        if (!Brews.harmful(effect.type()) || TargetRules.harmable(this, thrower, living)) {
          given.add(effect);
        }
      }
      if (given.isEmpty()) {
        continue;
      }
      boolean player = living instanceof PlayerRef;
      if (player) {
        Long last = lastInstant.get(living.uuid());
        if (last != null && now - last < gap) {
          continue;
        }
        lastInstant.put(living.uuid(), now);
      }
      for (EffectInstance effect : given) {
        int amplifier = Math.min(MAX_AMPLIFIER_SHIFT, player ? 0 : effect.amplifier());
        if (Brews.INSTANT_HEALTH.equals(effect.type())) {
          living.heal(INSTANT_HEALTH_PER_LEVEL * (1 << amplifier) * share);
        } else if (Brews.INSTANT_DAMAGE.equals(effect.type())) {
          living.damage(INSTANT_DAMAGE_PER_LEVEL * (1 << amplifier) * share, MAGIC, thrower);
          BrewHits.record(thrower, living, List.of(effect));
        }
      }
    }
  }

  /** The coat's effects, empty when the player has none. */
  private List<EffectInstance> coated(PlayerRef player) {
    List<String> held = coat.get(player);
    List<EffectInstance> effects = new ArrayList<>();
    if (held == null) {
      return effects;
    }
    for (int index = 1; index < held.size(); index++) {
      String[] parts = held.get(index).split("\\|");
      Id type = parts.length == 3 ? Id.tryParse(parts[0]) : null;
      if (type != null) {
        effects.add(EffectInstance.of(type, Integer.parseInt(parts[2]), Integer.parseInt(parts[1])));
      }
    }
    return effects;
  }

  private void drip(PlayerRef player, ProjectileRef trident, List<EffectInstance> effects) {
    Fx.attach(this, trident, new FxCue(SeaborneDeclarations.Cues.TIPPED_TRIDENT, FxArgs.builder()
        .color("color", BrewFx.color(effects)).build()), FxKind.AESTHETIC, player);
  }

  @ConfigDescription("A trident thrown with a potion you brewed in your off hand is coated with it: its next hits, across many throws, splash the potion round what they strike.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hits one coat lasts at levels 1, 2 and 3.", impact = "Higher values make one potion last more hits.")
    int[] hitsByLevel = {6, 9, 12};
    @ConfigDoc(value = "Blocks round the struck creature the splash reaches at levels 1, 2 and 3.", impact = "Higher values splash more creatures.")
    double[] radiusByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Most effects one coat carries.", impact = "Higher values let multi-effect potions keep all their effects.")
    int maxEffects = 4;
    @ConfigDoc(value = "Milliseconds a player must wait between coat splashes of instant effects such as Harming or Healing; they apply at the first level only.", impact = "Higher values keep instant effects off players more.")
    long playerInstantGapMillis = 4_000L;
  }
}
