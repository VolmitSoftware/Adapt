package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthSnatch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Stealth leading Nether, second ability: a drop that starts to burn in lava or fire near you is snatched out by Item
 * Snatch, the way you set it to work, crouched or automatic. Items a player threw are left to burn, so lava disposal
 * keeps working.
 */
public final class LavaSnatch extends PairAbility<LavaSnatch.Config> {
  private static final int FLY_TICKS = 10;
  private static final Set<DamageCause> BURNS = Set.of(DamageCause.LAVA, DamageCause.FIRE, DamageCause.FIRE_TICK);

  public LavaSnatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
    requires(StealthSnatch.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof ItemEntityRef item) || !BURNS.contains(e.cause())
        || item.thrower() != null) {
      return;
    }
    PlayerRef player = snatcher(item);
    if (player != null) {
      fire(player, null, item.location(), false, e);
    }
  }

  /** The nearest player in reach whose Item Snatch is armed and who may take {@code item}; null when none is. */
  private @Nullable PlayerRef snatcher(ItemEntityRef item) {
    StealthSnatch snatch = StealthKit.enabled(StealthSnatch.ID, StealthSnatch.class);
    if (snatch == null) {
      return null;
    }
    double most = 0D;
    for (double reach : getConfig().reachByLevel) {
      most = Math.max(most, reach);
    }
    Loc at = item.location();
    PlayerRef nearest = null;
    double nearestSquared = Double.MAX_VALUE;
    for (EntityRef entity : item.world().entitiesIn(Box.around(at.position(), most, most, most),
        (EntityRef candidate) -> candidate instanceof PlayerRef)) {
      PlayerRef player = (PlayerRef) entity;
      double distanceSquared = player.location().distanceSquared(at);
      int level = getActiveLevel(player);
      double reach = level > 0 ? byLevel(getConfig().reachByLevel, level) : 0D;
      if (distanceSquared >= nearestSquared || distanceSquared > reach * reach || !requirementsMet(player)
          || !snatch.armed(player) || !canSnatchItem(player, item)) {
        continue;
      }
      nearest = player;
      nearestSquared = distanceSquared;
    }
    return nearest;
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent burn = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (burn == null || !(burn.entity() instanceof ItemEntityRef item) || !item.isValid() || item.item().isEmpty()) {
      return Outcome.MISSED;
    }
    burn.setCancelled(true);
    item.setFireTicks(0);
    Loc from = item.location();
    ItemRef shown = item.item().copy();
    if (!safeGiveItem(player, item, item.item().copy()) || item.isValid()) {
      item.teleport(player.location(), TeleportCause.PLUGIN);
    }
    cue(from, FxCue.of(StealthDeclarations.cue("lava_snatch")), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.SMOKE, 2, 0D, 0.2D, 0D, 0.1D, 0.02D)
            .particle(Particles.LAVA, 1, 0D, 0D, 0D, 0.05D, 0D)
            .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.3F, 1.5F));
    StealthFx.pack(this, from, player, PackLook.VEIL_SMALL, null, 0.4D, 6, null);
    FlyInPort.current().fly(shown, from, player, new FlyInSpec(1, FLY_TICKS, 0.6D, Sounds.ENTITY_ITEM_PICKUP)
        .onlyFor(player));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Item Snatch snatches drops that start to burn in lava or fire near you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks over lava and fire at levels 1, 2 and 3.", impact = "Higher values save drops from farther away.")
    double[] reachByLevel = {6D, 9D, 12D};
  }
}
