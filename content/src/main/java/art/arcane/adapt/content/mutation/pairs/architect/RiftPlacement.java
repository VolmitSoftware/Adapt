package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectReach;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Rift, third ability: with an ender pearl in the off hand, placing a block while you look at a face
 * beyond your reach puts it there through a small rift; each pearl lasts a number of blocks.
 */
public final class RiftPlacement extends PairAbility<RiftPlacement.Config> {
  private static final Id PEARL = Id.minecraft("ender_pearl");
  private final Map<UUID, Integer> charge = playerState();

  public RiftPlacement(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().reachByLevel, level), 1);
    statLore(v, byLevel(getConfig().blocksPerPearlByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || (e.hand() != null && e.hand() != Hand.MAIN_HAND)
        || getActiveLevel(player) <= 0 || !PEARL.equals(player.inventory().offHand().type())
        || ArchitectBuilds.placedState(player.inventory().mainHand()) == null) {
      return;
    }
    fire(player, null, player.eyeLocation(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockRef spot = ArchitectReach.aimed(player, byLevel(getConfig().reachByLevel, use.level()));
    if (spot == null || spot.center().distanceSquared(player.eyeLocation()) <= ArchitectReach.VANILLA_REACH * ArchitectReach.VANILLA_REACH
        || !ArchitectReach.placeHeld(this, player, spot)) {
      return Outcome.MISSED;
    }
    int used = charge.getOrDefault(player.uuid(), 0) + 1;
    if (used >= byLevel(getConfig().blocksPerPearlByLevel, use.level())) {
      used = 0;
      if (player.gameMode() != GameMode.CREATIVE) {
        ItemRef pearls = player.inventory().offHand();
        pearls.setAmount(pearls.amount() - 1);
        player.inventory().setOffHand(pearls);
      }
    }
    charge.put(player.uuid(), used);
    cue(spot.center(), FxCue.of(ArchitectDeclarations.Cues.RIFT_SEAM), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .burst(Particles.PORTAL, 12, 0.5D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.4F, 1.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("With a pearl in the off hand, blocks are placed far beyond your reach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a rift placement reaches at levels 1, 2 and 3, in blocks.", impact = "Higher values build farther away.")
    int[] reachByLevel = {12, 16, 20};
    @ConfigDoc(value = "Blocks placed per ender pearl at levels 1, 2 and 3.", impact = "Higher values use fewer pearls.")
    int[] blocksPerPearlByLevel = {16, 32, 64};
  }
}
