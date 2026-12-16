package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.ranged.RangedArrowRecovery;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Ranged, third ability: while wet, Arrow Recovery gets your arrows back more often. */
public final class RainQuiver extends PairAbility<RainQuiver.Config> {
  private static final Id ARROW = Id.minecraft("arrow");

  public RainQuiver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
    requires(RangedArrowRecovery.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().multiplierByLevel, level), 2), 1);
  }

  /**
   * Pays only for arrows Arrow Recovery could return: pickup allowed, so no Infinity or multishot side arrows, and not
   * a bounced copy. Runs before Recovery, which closes pickup on the arrows it takes back.
   */
  @Handle(priority = EventPriority.LOW, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    ProjectileRef arrow = e.projectile();
    if (!ARROW.equals(arrow.type()) || RangedProjectiles.isCopy(arrow) || !RangedProjectiles.available(arrow)
        || !(arrow.shooter() instanceof PlayerRef player) || !(e.hitEntity() instanceof LivingRef target)
        || getActiveLevel(player) <= 0 || !SeaborneKit.wet(player) || SeaborneKit.level(player, RangedArrowRecovery.ID) <= 0) {
      return;
    }
    fire(player, null, target.location(), Mutations.farmed(player, target), arrow);
  }

  @Override
  public Outcome run(BlockUse use) {
    double extra = getConfig().recoveryChance * (byLevel(getConfig().multiplierByLevel, use.level()) - 1D);
    ProjectileRef arrow = context(ProjectileRef.class);
    if (arrow == null || ThreadLocalRandom.current().nextDouble() >= extra || !RangedArrowRecovery.claim(arrow)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    for (ItemRef left : player.inventory().addItem(SeaborneKit.item(ARROW, 1))) {
      player.world().dropItemNaturally(player.location().position(), left);
    }
    cue(player.location().add(0D, 1D, 0D),
        new FxCue(SeaborneDeclarations.Cues.ARROW_RETURN, FxArgs.builder().entity("target", player.uuid()).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.SPLASH, 6, 0D, 0.3D, 0D, 0.3D, 0.05D)
        .sound(Sounds.ENTITY_ITEM_PICKUP, 0.4F, 1.5F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("While you are wet, Arrow Recovery gets your arrows back more often, washed out of the target and back into your quiver.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arrow Recovery's chance this multiplies, per hit.", impact = "Higher values recover more arrows.")
    double recoveryChance = 0.3D;
    @ConfigDoc(value = "Times Arrow Recovery's chance while wet at levels 1, 2 and 3.", impact = "Higher values recover more arrows.")
    double[] multiplierByLevel = {1.25D, 1.5D, 2D};
  }
}
