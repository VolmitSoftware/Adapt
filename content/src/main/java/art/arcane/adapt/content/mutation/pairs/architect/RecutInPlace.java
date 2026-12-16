package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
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

import java.util.List;

/**
 * Architect leading Crafting, second ability: sneak-punching a placed stair, slab or wall while holding a block swaps it
 * for the next shape of the same stone, cut where it stands. A bigger shape takes a slab of the family from your
 * inventory and a smaller one gives a slab back.
 */
public final class RecutInPlace extends PairAbility<RecutInPlace.Config> {
  public RecutInPlace(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("smooth_stone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level, 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.clickedBlock();
    ItemRef hand = player.inventory().mainHand();
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || block == null
        || !(!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_RECUT) ? BindingRoute.down(player, ArchitectDeclarations.BIND_RECUT) : player.isSneaking()) || hand == null || hand.isEmpty() || getActiveLevel(player) <= 0) {
      return;
    }
    Shapes.Cut cut = Shapes.of(block.type());
    if (cut != null && allowed(cut, getActiveLevel(player)) && canBlockPlace(player, block.location())
        && fire(player, null, block.center(), false, block)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    Shapes.Cut cut = block == null ? null : Shapes.of(block.type());
    PlayerRef player = use.player();
    if (cut == null) {
      return Outcome.MISSED;
    }
    List<Shapes.Cut> others = Shapes.others(cut);
    if (others.isEmpty()) {
      return Outcome.MISSED;
    }
    Shapes.Cut next = others.getFirst();
    Id slab = Id.minecraft(cut.stem() + Shapes.Shape.SLAB.suffix);
    boolean creative = player.gameMode() == GameMode.CREATIVE;
    if (!canBlockBreak(player, block.location()) || !ProtectionProbes.attemptBlockBreakProbe(player, block)
        || !cut.id().equals(block.type())) {
      return Outcome.MISSED;
    }
    double worth = cut.shape().worth * Erasing.held(block.state());
    boolean paid = !creative && next.shape().worth > worth;
    if (paid && player.inventory().removeItem(slab, 1) != 1) {
      return Outcome.MISSED;
    }
    block.setState(AdaptApi.platform().host().items().blockState(next.id()), true);
    boolean recut = next.id().equals(block.type());
    if (!recut) {
      if (paid) {
        Erasing.giveBack(player, slab, block);
      }
      return Outcome.MISSED;
    }
    if (!creative && next.shape().worth < worth) {
      Erasing.giveBack(player, slab, block);
    }
    cue(block.center(), FxCue.of(ArchitectDeclarations.Cues.SHAPE_TWEEN), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .burst(Particles.blockCrack(block.state()), 6, 0.4D)
        .sound(Sounds.BLOCK_GRINDSTONE_USE, 0.5F, 1.4F));
    return Outcome.INSTANT;
  }

  /** Level 1 recuts stone, level 2 adds wood, level 3 every family the stonecutter takes. */
  static boolean allowed(Shapes.Cut cut, int level) {
    return level >= 3 || Shapes.stone(cut) || (level >= 2 && Shapes.wood(cut));
  }

  @ConfigDescription("Sneak-punch a placed stair, slab or wall with a block in hand to recut it in place.")
  public static class Config extends PairAbility.Config {
  }
}
