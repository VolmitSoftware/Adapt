package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Crafting leading Swords, third ability: a Masterwork sword regains durability on each kill. */
public final class MendedEdge extends PairAbility<MendedEdge.Config> {
  public MendedEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().repairByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || e.entity() instanceof PlayerRef || getActiveLevel(killer) <= 0) {
      return;
    }
    ItemRef sword = killer.inventory().mainHand();
    if (!sword.type().path().endsWith("_sword") || sword.damage() <= 0 || !Forging.isMasterwork(sword)) {
      return;
    }
    fire(killer, null, killer.location(), Mutations.farmed(killer, e.entity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef sword = player.inventory().mainHand();
    if (sword.damage() <= 0 || !Forging.isMasterwork(sword)) {
      return Outcome.MISSED;
    }
    ItemRef mended = sword.copy();
    mended.setDamage(Math.max(0, sword.damage() - byLevel(getConfig().repairByLevel, use.level())));
    player.inventory().setMainHand(mended);
    player.addEffect(EffectInstance.of(Id.minecraft("strength"), byLevel(getConfig().temperTicksByLevel, use.level()), 0));
    FxAttach glint = Fx.attach(this, player, FxCue.of(CraftingPairCues.MENDED_EDGE), FxKind.AESTHETIC, player);
    if (glint.active()) {
      AdaptApi.scheduler().runEntity(player, glint::end, 8L);
    } else {
      Loc hilt = player.location().add(FxAnchors.side(player, Hand.MAIN_HAND).multiply(0.38D)).add(0D, 1.15D, 0D);
      Fx.now(this, hilt, FxPriority.TRANSITION, FxKind.AESTHETIC, player).except(player)
          .particle(Particles.WAX_ON, 2, 0, 0, 0, 0.05D, 0.02D).particle(Particles.CRIT, 1, 0, 0, 0, 0.05D, 0.02D);
      Fx.now(this, hilt, FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_GRINDSTONE_USE, 0.35F, 1.6F);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Kills with a worn Masterwork sword repair the edge and grant Strength for the next fight.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Duration of Strength in ticks after a Masterwork repair.", impact = "Longer windows let the swordsman chain more kills.")
    int[] temperTicksByLevel = {60, 100, 160};
    @ConfigDoc(value = "Durability regained per kill at levels 1, 2 and 3.", impact = "Higher values keep Masterwork swords sharper.")
    int[] repairByLevel = {1, 2, 3};
  }
}
