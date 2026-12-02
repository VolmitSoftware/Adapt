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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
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

/**
 * Ranged leading Excavation, second ability: arrows that stick in dirt, sand, gravel or mud always come back to you,
 * dug out and dropped in your inventory as Shovel Drop to Inventory does.
 */
public final class SoftLandingRecovery extends PairAbility<SoftLandingRecovery.Config> {
  public SoftLandingRecovery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mud"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    ProjectileRef arrow = e.projectile();
    if (player == null || !arrow.isValid() || !ArrowShots.movable(arrow) || arrow.pickupRule() != ArrowPickup.ALLOWED
        || !ExcavationSoftFall.isSoftGround(e.hitBlock().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (e == null || !e.hitBlock().world().uid().equals(player.world().uid())
        || e.hitBlock().center().distanceSquared(player.location()) > range * range) {
      return Outcome.MISSED;
    }
    ProjectileRef arrow = e.projectile();
    arrow.setPickupRule(ArrowPickup.DISALLOWED);
    ArrowShots.flyHome(arrow.item(), arrow.location(), player);
    for (ItemRef leftover : player.inventory().addItem(returned(arrow))) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
    cue(arrow.location(), new FxCue(RangedPairCues.SOFT_LANDING_RECOVERY, FxArgs.builder().id("block", e.hitBlock().type()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.POOF, 3, 0.2D));
    arrow.remove();
    return Outcome.INSTANT;
  }

  /** The arrow as it was loosed, tipped, spectral or modded; a plain arrow when it carries no item. */
  private static ItemRef returned(ProjectileRef arrow) {
    ItemRef carried = arrow.item();
    return carried == null || carried.isEmpty() ? AdaptApi.platform().host().items().create(ArrowShots.ARROW, 1)
        : carried.copyWithAmount(1);
  }

  @ConfigDescription("Arrows that stick in soft ground come back to your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(List.of("minecraft:arrow"));
    @ConfigDoc(value = "Farthest a stuck arrow may be from you, in blocks, at levels 1, 2 and 3.", impact = "Higher values bring back arrows from farther.")
    double[] rangeByLevel = {16D, 32D, 48D};
  }
}
