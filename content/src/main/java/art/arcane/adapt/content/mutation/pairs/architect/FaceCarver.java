package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import java.util.ArrayList;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Architect leading Pickaxe, first ability: with a pickaxe in the off hand, a Builder's Wand swing at a face of the block
 * you hold mines that face one block deep, drops into your inventory, Autosmelt applied, paid in pickaxe durability.
 */
public final class FaceCarver extends PairAbility<FaceCarver.Config> {
  public FaceCarver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chiseled_stone_bricks"));
    requires(ArchitectPlacement.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, byLevel(getConfig().durabilityByLevel, level), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || clicked == null
        || e.clickedFace() == null || getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(player.inventory().offHand())
        || !clicked.type().equals(player.inventory().mainHand().type()) || !WandFace.armed(player)) {
      return;
    }
    if (fire(player, null, clicked.center(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef clicked = e.clickedBlock();
    BlockFace side = e.clickedFace();
    List<BlockRef> face = WandFace.around(clicked, side, WandFace.reach(player),
        byLevel(getConfig().blocksByLevel, use.level()), WandFace.sameType(clicked.type()));
    PickaxeAutosmelt autosmelt = owned(PickaxeAutosmelt.ID, PickaxeAutosmelt.class);
    boolean smelts = autosmelt != null && Parents.level(autosmelt, player) > 0;
    int perBlock = byLevel(getConfig().durabilityByLevel, use.level());
    List<BlockRef> carvable = new ArrayList<>();
    for (BlockRef block : face) {
      if (!canBlockBreak(player, block.location())) {
        break;
      }
      if (!Mutations.farmed(block)) {
        carvable.add(block);
      }
    }
    ItemRef held = player.inventory().offHand();
    if (!ItemKinds.isPickaxe(held)
        || (held.maxDamage() > 0 && !held.isUnbreakable() && held.damage() + perBlock >= held.maxDamage())) {
      carvable.clear();
    }
    Id material = clicked.type();
    int carved = carvable.size();
    Waves.run(player, carvable, (BlockRef block) -> {
      ItemRef pickaxe = player.inventory().offHand();
      if (!player.isOnline() || !material.equals(block.type()) || block.isAir() || !ItemKinds.isPickaxe(pickaxe)
          || Mutations.farmed(block) || Erasing.keeps(block) || TemporaryBlocks.isHeld(block)
          || !canBlockBreak(player, block.location()) || !ProtectionProbes.attemptBlockBreakProbe(player, block)
          || !material.equals(block.type())
          || (pickaxe.maxDamage() > 0 && !pickaxe.isUnbreakable() && pickaxe.damage() + perBlock >= pickaxe.maxDamage())) {
        return;
      }
      Id ore = block.type();
      List<ItemRef> drops = block.drops(pickaxe, player);
      block.setType(Id.minecraft("air"), true);
      if (ore.equals(block.type())) {
        return;
      }
      for (ItemRef drop : drops) {
        Id ingot = smelts ? PickaxeAutosmelt.getIngotFor(ore) : null;
        Erasing.give(player, ingot == null ? drop : AdaptApi.platform().host().items().create(ingot, drop.amount()), block);
      }
      if (pickaxe.maxDamage() > 0 && !pickaxe.isUnbreakable()) {
        pickaxe.setDamage(pickaxe.damage() + perBlock);
        player.inventory().setOffHand(pickaxe);
      }
      cue(block.center(), FxCue.of(ArchitectDeclarations.Cues.FACE_CARVE), FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.blockCrack(block.state()), 3, 0.3D));
    });
    if (carved == 0) {
      return Outcome.MISSED;
    }
    fx(clicked.center(), FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.9F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("With a pickaxe in the off hand, Builder's Wand mines the face you aim at one block deep.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks one carve mines at levels 1, 2 and 3.", impact = "Higher values clear bigger faces at once.")
    int[] blocksByLevel = {9, 16, 25};
    @ConfigDoc(value = "Pickaxe durability spent per block at levels 1, 2 and 3.", impact = "Higher values wear the pickaxe faster.")
    int[] durabilityByLevel = {2, 2, 1};
  }
}
