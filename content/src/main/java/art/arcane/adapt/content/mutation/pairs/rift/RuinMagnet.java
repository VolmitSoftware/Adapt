package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.GeneratedStructure;

/**
 * Rift leading Discovery, third ability: while your Void Magnet is armed inside a structure whose type your
 * Trailblazer record holds, a pulse reaching past the magnet pulls the drops around you into your ender chest, then your inventory.
 */
public final class RuinMagnet extends PairAbility<RuinMagnet.Config> {
  private static final String FOUND_STRUCTURE = "discovery.trailblazer.structure.";

  public RuinMagnet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
    requires(RiftVoidMagnet.ID);
    setInterval(RiftMagnetPulls.PULSE_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bonusRadiusByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    RiftMagnetPulls.armed(this, (PlayerRef player, RiftEnderStash.Magnet magnet) -> {
      if (getActiveLevel(player) > 0 && insideFoundStructure(player)) {
        fire(player, null, player.location(), false, magnet);
      }
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    RiftEnderStash.Magnet magnet = context(RiftEnderStash.Magnet.class);
    if (magnet == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double radius = magnet.radius() + byLevel(getConfig().bonusRadiusByLevel, use.level());
    int moved = RiftMagnetPulls.pullDrops(this, player, radius, getConfig().maxDropsPerPulse,
        RiftVoidMagnet.Destination.CHEST_FIRST, (ItemEntityRef drop) -> true);
    if (moved <= 0) {
      return Outcome.MISSED;
    }
    RiftVoidMagnet.pullFx(this, player, moved);
    RiftFidelity.tear(this, RiftFidelity.hand(player), player);
    return Outcome.INSTANT;
  }

  private boolean insideFoundStructure(PlayerRef player) {
    PlayerProfile profile = getPlayer(player);
    if (profile == null) {
      return false;
    }
    for (GeneratedStructure structure : FirstVisits.structuresAround(player.location())) {
      if (profile.stat(FOUND_STRUCTURE + structure.type()) > 0) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Inside structures you have found, your Void Magnet reaches farther.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to your Void Magnet's radius at levels 1, 2 and 3.", impact = "Higher values reach farther at higher levels; 16 is the most a pulse reaches.")
    double[] bonusRadiusByLevel = {2D, 4D, 6D};
    @ConfigDoc(value = "Most drops one pulse pulls.", impact = "Higher values clear a room faster.")
    int maxDropsPerPulse = 16;
  }
}
