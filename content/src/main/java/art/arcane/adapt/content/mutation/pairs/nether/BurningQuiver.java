package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeFeed;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaRetort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Ranged, first ability: while you burn, your arrows leave burning and set what they hit alight. From
 * level 2, a burning arrow that lands feeds you as Blaze Leech does.
 */
public final class BurningQuiver extends PairAbility<BurningQuiver.Config> {
  private final Set<UUID> burning = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> lastFeed = new ConcurrentHashMap<>();

  public BurningQuiver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().burnTicksByLevel, level) * 50L, 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef arrow = e.projectile();
    if (e.isCancelled() || !arrow.has(EntityTrait.ARROW) || !(arrow.shooter() instanceof PlayerRef shooter)
        || !NetherKit.kindled(shooter) || getActiveLevel(shooter) <= 0) {
      return;
    }
    burning.add(arrow.uuid());
    arrow.setFireTicks(getConfig().arrowFireTicks);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (burning.isEmpty() || !burning.remove(e.damager().uuid()) || !(e.damager() instanceof ProjectileRef arrow)
        || !(arrow.shooter() instanceof PlayerRef shooter) || !(e.entity() instanceof LivingRef target)
        || e.isCancelled() || e.finalDamage() <= 0D || !canDamageTarget(shooter, target)) {
      return;
    }
    fire(shooter, target, target.location(), Mutations.farmed(shooter, target));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (!burning.isEmpty()) {
      burning.remove(e.entity().uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    NetherMagmaRetort.burn(target, byLevel(getConfig().burnTicksByLevel, use.level()));
    long now = System.currentTimeMillis();
    Long last = lastFeed.get(player.uuid());
    if (use.level() >= getConfig().leechFromLevel && (last == null || now - last >= getConfig().feedGapMillis)) {
      lastFeed.put(player.uuid(), now);
      NetherBlazeFeed.feed(this, player, getConfig().foodRestore, getConfig().saturationRestore, getConfig().regenTicks, 0, false, target);
    }
    cue(target.location().add(0D, 0.8D, 0D),
        new FxCue(NetherDeclarations.Cues.EMBER_RETURN, FxArgs.builder().entity("target", player.uuid()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.FLAME, 5, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("In the Nether, while burning or with Fire Resistance, loose flaming arrows. From rank II, hitting wild prey also feeds you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a hit target burns, in ticks, at levels 1, 2 and 3.", impact = "Higher values burn targets longer.")
    int[] burnTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "How long an arrow you loose burns, in ticks.", impact = "Higher values keep long shots aflame.")
    int arrowFireTicks = 200;
    @ConfigDoc(value = "First level at which a burning arrow's hit feeds you.", impact = "Lower values feed you sooner; 4 or more turns it off.")
    int leechFromLevel = 2;
    @ConfigDoc(value = "Shortest time between two feeds, in milliseconds.", impact = "Lower values feed rapid fire more.")
    long feedGapMillis = 2000L;
    @ConfigDoc(value = "Hunger a feed restores.", impact = "Higher values fill you more.")
    double foodRestore = 1D;
    @ConfigDoc(value = "Saturation a feed restores.", impact = "Higher values keep you full longer.")
    double saturationRestore = 0.6D;
    @ConfigDoc(value = "Regeneration a feed gives, in ticks.", impact = "Higher values heal more.")
    int regenTicks = 40;
  }
}
