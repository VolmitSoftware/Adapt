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
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Pickaxe, second ability: arrows that hit stone, deepslate or ore come back to you, as Arrow Recovery
 * returns them, instead of breaking or sticking.
 */
public final class StoneRecovery extends PairAbility<StoneRecovery.Config> {
  private final Map<UUID, Integer> hits = playerState();

  public StoneRecovery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "1 / " + byLevel(getConfig().returnEveryByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    ProjectileRef arrow = e.projectile();
    if (player == null || !arrow.isValid() || !ArrowShots.movable(arrow) || arrow.pickupRule() != ArrowPickup.ALLOWED
        || !ArrowShots.stony(e.hitBlock().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    int count = hits.merge(player.uuid(), 1, Integer::sum);
    if (count < Math.max(1, byLevel(getConfig().returnEveryByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    hits.remove(player.uuid());
    ProjectileRef arrow = e.projectile();
    arrow.setPickupRule(ArrowPickup.DISALLOWED);
    ItemRef returned = returned(arrow);
    ArrowShots.flyHome(arrow.item(), arrow.location(), player);
    for (ItemRef leftover : player.inventory().addItem(returned)) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
    cue(arrow.location(), new FxCue(RangedPairCues.STONE_RECOVERY, FxArgs.builder().entity("archer", player.uuid()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 4, 0.2D));
    arrow.remove();
    return Outcome.INSTANT;
  }

  /** The arrow as it was loosed, tipped, spectral or modded; a plain arrow when it carries no item. */
  private static ItemRef returned(ProjectileRef arrow) {
    ItemRef carried = arrow.item();
    return carried == null || carried.isEmpty() ? AdaptApi.platform().host().items().create(ArrowShots.ARROW, 1)
        : carried.copyWithAmount(1);
  }

  @ConfigDescription("Arrows that hit stone, deepslate or ore come back to you instead of breaking or sticking.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(List.of("minecraft:arrow"));
    @ConfigDoc(value = "One in this many arrows that hit stone come back, at levels 1, 2 and 3.", impact = "Lower values return more arrows; 1 returns every one.")
    int[] returnEveryByLevel = {3, 2, 1};
  }
}
