package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.ranged.RangedArrowRecovery;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Crafting, second ability: a tipped arrow that hits a creature can come back through Arrow Recovery
 * with its tip still on, at its full length. That hit's return is this one, so Recovery does not roll for it too.
 */
public final class KeptTips extends PairAbility<KeptTips.Config> {
  private static final Id TIPPED_ARROW = Id.minecraft("tipped_arrow");
  private final Map<UUID, Integer> hits = playerState();

  public KeptTips(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
    requires(RangedArrowRecovery.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "1 / " + byLevel(getConfig().keepEveryByLevel, level), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(ProjectileHitEvent e) {
    ProjectileRef arrow = e.projectile();
    PlayerRef player = ArrowShots.owner(arrow, getConfig().projectiles);
    if (e.isCancelled() || player == null || !(e.hitEntity() instanceof LivingRef target) || !tipped(arrow.arrowPotion())
        || !RangedProjectiles.available(arrow) || getActiveLevel(player) <= 0 || !recovers(player)) {
      return;
    }
    fire(player, target, target.location(), Mutations.farmed(player, target), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int count = hits.merge(use.player().uuid(), 1, Integer::sum);
    if (count < Math.max(1, byLevel(getConfig().keepEveryByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    if (!RangedArrowRecovery.claim(e.projectile())) {
      return Outcome.MISSED;
    }
    hits.remove(use.player().uuid());
    PotionContents tip = e.projectile().arrowPotion();
    ItemRef carried = e.projectile().item();
    ItemRef kept = carried == null || carried.isEmpty() ? AdaptApi.platform().host().items().create(TIPPED_ARROW, 1)
        : carried.copyWithAmount(1);
    kept.setPotionContents(tip);
    PlayerRef player = use.player();
    ArrowShots.flyHome(kept, e.projectile().location(), player);
    for (ItemRef leftover : player.inventory().addItem(kept)) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
    cue(e.projectile().location(), FxCue.of(RangedPairCues.KEPT_TIPS), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.WITCH, 5, 0.2D));
    return Outcome.INSTANT;
  }

  private static boolean tipped(PotionContents tip) {
    return tip != null && (tip.potion() != null || !tip.customEffects().isEmpty());
  }

  private static boolean recovers(PlayerRef player) {
    RangedArrowRecovery recovery = PairAbility.owned(RangedArrowRecovery.ID, RangedArrowRecovery.class);
    return recovery != null && recovery.isEnabled() && recovery.getActiveLevel(player) > 0;
  }

  @ConfigDescription("Tipped arrows Arrow Recovery returns can keep their tip at its full length.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "One in this many tipped arrow hits comes back with its tip, at levels 1, 2 and 3.", impact = "Lower values keep more tipped arrows; 1 keeps every one.")
    int[] keepEveryByLevel = {4, 3, 2};
  }
}
