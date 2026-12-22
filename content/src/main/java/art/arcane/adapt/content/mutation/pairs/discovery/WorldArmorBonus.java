package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.WorldArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToDoubleFunction;

/**
 * An ability that adds armor on top of World Armor's while a condition holds, refreshed every few seconds as World
 * Armor refreshes its own, under the ability's own modifier.
 *
 * @param <C> the ability's config
 */
public abstract class WorldArmorBonus<C extends WorldArmorBonus.Config> extends PairAbility<C> {
  private static final String SLOT = "armor";

  private final Cooldowns updates = cooldowns();
  private final Map<UUID, Double> applied = playerState();
  private final Map<Id, Double> points = new ConcurrentHashMap<>();

  protected WorldArmorBonus(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    setInterval(1000);
  }

  /** The armor this ability adds for the player now at {@code level}; 0 for none. */
  protected abstract double bonus(PlayerRef player, int level);

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return super.hasTickDemand() || !applied.isEmpty();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && updates.isReady(player.uuid(), getConfig().updateMillis)) {
        updates.mark(player.uuid());
        AdaptApi.scheduler().runEntity(player, () -> update(player));
      }
    }
    for (UUID playerId : applied.keySet()) {
      PlayerRef player = AdaptApi.platform().host().player(playerId);
      if (player == null) {
        applied.remove(playerId);
      } else if (getActiveLevel(player) <= 0) {
        AdaptApi.scheduler().runEntity(player, () -> clear(player));
      }
    }
  }

  void update(PlayerRef player) {
    int level = getActiveLevel(player);
    double bonus = level <= 0 || !usable() ? 0D : Math.max(0D, Math.min(getConfig().maxBonus, bonus(player, level)));
    if (bonus <= 0.01D) {
      clear(player);
      return;
    }
    Double before = applied.put(player.uuid(), bonus);
    if (before == null || Math.abs(before - bonus) > 0.01D) {
      AdaptAttributeService.get().apply(player, getId().toString(), SLOT, Attributes.ARMOR, bonus, AttributeOperation.ADD_VALUE);
    }
    if (before == null || Math.round(before) != Math.round(bonus)) {
      risingCue(player, before == null);
    }
  }

  /** The bonus rose to a new whole point; {@code first} when it starts from none. Motes drift in unless overridden. */
  protected void risingCue(PlayerRef player, boolean first) {
    rising(player);
  }

  /** The tint of the motes that drift in as this bonus rises, or null for none. */
  protected @Nullable Rgb moteTint() {
    return null;
  }

  /** A particle that joins the motes, or null for none. */
  protected @Nullable Id moteFlake() {
    return null;
  }

  private void rising(PlayerRef player) {
    Rgb tint = moteTint();
    if (tint == null) {
      return;
    }
    FxArgs.Builder args = FxArgs.builder().color("tint", tint);
    Id flake = moteFlake();
    if (flake != null) {
      args.id("flake", flake);
    }
    cue(player, new FxCue(DiscoveryDeclarations.CUE_ARMOR_MOTES, args.build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.only(player).ring(Particles.dustTransition(tint, Rgb.of(0xEBF4FF), 0.6F),
            0.48D, 7, 1D));
  }

  private void clear(PlayerRef player) {
    if (applied.remove(player.uuid()) != null) {
      AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.ARMOR);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    updates.clear(e.player().uuid());
    clear(e.player());
  }

  /** Passive: the armor is applied by the refresh, not by a fired run. */
  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @Override
  public void unregister() {
    for (UUID playerId : applied.keySet()) {
      PlayerRef player = AdaptApi.platform().host().player(playerId);
      if (player != null) {
        AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.ARMOR);
      }
    }
    applied.clear();
    super.unregister();
  }

  /** World Armor's points for one block type. */
  double points(Id type) {
    return points.computeIfAbsent(type, (Id key) -> WorldArmor.computeArmorPoints(key, AdaptApi.platform().host().items()));
  }

  /**
   * Armor added at World Armor level {@code armorLevel} when each solid block within {@code radius} counts
   * {@code delta} more points, scaled the way World Armor scales its own.
   */
  static double extra(Loc center, int radius, int armorLevel, ToDoubleFunction<Id> delta) {
    WorldRef world = center.world();
    if (world == null || armorLevel <= 0) {
      return 0D;
    }
    int radiusSquared = radius * radius;
    double added = 0D;
    int counted = 0;
    for (int x = -radius; x <= radius; x++) {
      for (int z = -radius; z <= radius; z++) {
        int bx = center.blockX() + x;
        int bz = center.blockZ() + z;
        if (!world.isChunkLoaded(bx >> 4, bz >> 4) || !AdaptApi.scheduler().owns(world, bx >> 4, bz >> 4)) {
          continue;
        }
        for (int y = -radius; y <= radius; y++) {
          int by = center.blockY() + y;
          if ((x * x) + (y * y) + (z * z) > radiusSquared || by < world.minHeight() || by >= world.maxHeight()) {
            continue;
          }
          BlockRef block = world.blockAt(bx, by, bz);
          Id type = block.type();
          if (type.isAir() || block.isLiquid()) {
            continue;
          }
          counted++;
          added += delta.applyAsDouble(type);
        }
      }
    }
    return counted <= 0 ? 0D : (added / counted) * (armorLevel / 2D) * 0.65D;
  }

  /** Every World Armor bonus config extends this. */
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds between armor refreshes for one player.", impact = "Higher values refresh less often and scan fewer blocks.")
    long updateMillis = 3000L;
    @ConfigDoc(value = "Most armor this ability adds.", impact = "Lower values cap the extra armor.")
    double maxBonus = 6D;
    @ConfigDoc(value = "Radius of the block scan around you, in blocks.", impact = "Higher values read more of the rock around you but scan more blocks.")
    int radius = 3;
  }
}
