package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftMagnet;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Rift leading Stealth, second ability: while your Void Magnet is armed, a pulse a little wider than it, with no
 * sound and no particles, pulls nearby drops into your inventory. It raises no event that ends Shadowmeld. From level 2, what you cannot carry goes into
 * your ender chest.
 */
public final class HushedMagnet extends PairAbility<HushedMagnet.Config> {
  public HushedMagnet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sculk_sensor"));
    requires(RiftVoidMagnet.ID);
    setInterval(RiftMagnetPulls.PULSE_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(bonus(level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    RiftMagnetPulls.armed(this, (PlayerRef player, RiftEnderStash.Magnet magnet) -> {
      if (getActiveLevel(player) > 0) {
        fire(player, null, player.location(), false, magnet);
      }
    });
  }

  /** Always MISSED, even when drops moved: a landed run plays the pair's sound cue, and this pulse stays silent. */
  @Override
  public Outcome run(BlockUse use) {
    RiftEnderStash.Magnet magnet = context(RiftEnderStash.Magnet.class);
    if (magnet == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    RiftVoidMagnet.Destination destination = level >= getConfig().enderOverflowLevel
        ? RiftVoidMagnet.Destination.INVENTORY_FIRST : RiftVoidMagnet.Destination.INVENTORY_ONLY;
    RiftMagnetPulls.pullDrops(this, use.player(), magnet.radius() + bonus(level), getConfig().maxDropsPerPulse,
        destination, (ItemEntityRef drop) -> true, RiftMagnet.quietPull(use.player()));
    return Outcome.MISSED;
  }

  private double bonus(int level) {
    return byLevel(getConfig().bonusRadiusByLevel, level);
  }

  @ConfigDescription("A silent, wider Void Magnet pulse that spills into your ender chest from level 2.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to your Void Magnet's radius at levels 1, 2 and 3.", impact = "Higher values reach farther at higher levels; 16 is the most a pulse reaches.")
    double[] bonusRadiusByLevel = {0D, 2D, 4D};
    @ConfigDoc(value = "Level from which drops you cannot carry go into your ender chest.", impact = "Lower values unlock the overflow sooner.")
    int enderOverflowLevel = 2;
    @ConfigDoc(value = "Most drops one pulse pulls.", impact = "Higher values clear piles faster.")
    int maxDropsPerPulse = 16;
  }
}
