package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.ranged.RangedFetch;
import art.arcane.adapt.content.adaptation.ranged.RangedFetchShot;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Rift, second ability: when your inventory is full, the items Fetch Shot reaches go into your ender
 * chest instead of staying on the ground.
 */
public final class RiftFetch extends PairAbility<RiftFetch.Config> {
  private static final int STORAGE_SLOTS = 36;
  private static final int CANDIDATE_LIMIT = 32;

  public RiftFetch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
    requires(RangedFetchShot.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = e.isCancelled() ? null : ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0 || !ArrowShots.active(RangedFetchShot.ID, RangedFetchShot.class, player)) {
      return;
    }
    Loc impact = e.projectile().location();
    AdaptApi.scheduler().runAt(impact, () -> {
      if (player.isOnline() && full(player.inventory())) {
        fire(player, null, impact, false, impact);
      }
    }, getConfig().afterFetchTicks);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc impact = context(Loc.class);
    PlayerRef player = use.player();
    if (impact == null || !canAccessChest(player, impact)) {
      return Outcome.MISSED;
    }
    int budget = byLevel(getConfig().itemsByLevel, use.level());
    double radius = getConfig().radius;
    InventoryRef chest = player.enderChest();
    int moved = 0;
    List<EntityRef> near = impact.world().entitiesIn(Box.around(impact.position(), radius, radius, radius),
        (EntityRef entity) -> entity instanceof ItemEntityRef);
    for (EntityRef entity : near.subList(0, Math.min(near.size(), CANDIDATE_LIMIT))) {
      ItemEntityRef drop = (ItemEntityRef) entity;
      if (moved >= budget || !RangedFetch.collectable(drop, player.uuid()) || !canSnatchItem(player, drop)) {
        continue;
      }
      ItemRef stack = drop.item();
      int take = Math.min(stack.amount(), budget - moved);
      List<ItemRef> left = chest.addItem(stack.copyWithAmount(take));
      int stored = take - left.stream().mapToInt(ItemRef::amount).sum();
      if (stored <= 0) {
        continue;
      }
      moved += stored;
      Loc side = player.location().add(-Math.cos(Math.toRadians(player.location().yaw())) * 0.8D, 1.0D,
          -Math.sin(Math.toRadians(player.location().yaw())) * 0.8D);
      ArrowShots.flyTo(stack.copyWithAmount(stored), drop.location(), side);
      if (stored >= stack.amount()) {
        drop.remove();
      } else {
        drop.setItem(stack.copyWithAmount(stack.amount() - stored));
      }
    }
    if (moved <= 0) {
      return Outcome.MISSED;
    }
    Loc rift = player.location().add(-Math.cos(Math.toRadians(player.location().yaw())) * 0.8D, 1.0D,
        -Math.sin(Math.toRadians(player.location().yaw())) * 0.8D);
    cue(rift, new FxCue(RangedPairCues.RIFT_SIDE, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> {
        });
    cue(impact, FxCue.of(RangedPairCues.RIFT_FETCH), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.PORTAL, 12, 0.5D));
    return Outcome.INSTANT;
  }

  private static boolean full(PlayerInventoryRef inventory) {
    for (int slot = 0; slot < Math.min(STORAGE_SLOTS, inventory.size()); slot++) {
      ItemRef item = inventory.item(slot);
      if (item == null || item.isEmpty()) {
        return false;
      }
    }
    return true;
  }

  @ConfigDescription("With a full inventory, the items Fetch Shot reaches go into your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Most items one shot sends to the ender chest at levels 1, 2 and 3.", impact = "Higher values store more per shot.")
    int[] itemsByLevel = {16, 32, 64};
    @ConfigDoc(value = "Blocks around the impact searched for items.", impact = "Higher values reach wider piles.")
    double radius = 4D;
    @ConfigDoc(value = "Ticks after the impact before the leftovers go to the ender chest, so Fetch Shot takes its share first.", impact = "Higher values wait longer.")
    int afterFetchTicks = 3;
  }
}
