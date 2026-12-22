package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Pickaxes leading Swords, third ability: a hostile mob killed with a pickaxe may add a kill to the Heirloom Edge
 * sword on your hotbar; the sword banks it with its next real kill.
 */
public final class TrophyNotch extends PairAbility<TrophyNotch.Config> {
  private static final int HOTBAR = 9;

  public TrophyNotch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("zombie_head"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().notchChanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || victim instanceof PlayerRef || !victim.has(EntityTrait.MONSTER)
        || GolemKillCredit.isGolemKill(victim) || !ItemKinds.isPickaxe(killer.inventory().mainHand())
        || getActiveLevel(killer) <= 0 || Mutations.farmed(killer, victim) || heirloomSlot(killer) < 0) {
      return;
    }
    Loc at = victim.location();
    AdaptApi.scheduler().runEntity(killer, () -> fire(killer, victim, at, false));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int slot = heirloomSlot(player);
    if (slot < 0) {
      return Outcome.MISSED;
    }
    if (ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().notchChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef sword = player.inventory().item(slot);
    DataHolder data = sword.data();
    data.set(SwordsHeirloomEdge.KILLS_KEY, data.getOrDefault(SwordsHeirloomEdge.KILLS_KEY, 0) + 1);
    SwordsHeirloomEdge.refreshLore(sword);
    player.inventory().setItem(slot, sword);
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_SLOT_HOP, FxArgs.EMPTY, FxPriority.TRAIL, FxKind.AESTHETIC,
        player, () -> fx(player.location().add(0, 1, 0), FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .particle(Particles.TOTEM, 4, 0, 0.3D, 0, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  /** The hotbar slot of the first Heirloom Edge sword, or -1. */
  static int heirloomSlot(PlayerRef player) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && ItemKinds.isSword(item) && item.data().has(SwordsHeirloomEdge.FLAG_KEY)) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("Hostile mobs killed with a pickaxe may add a kill to your Heirloom Edge sword.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a pickaxe kill adds one heirloom kill at levels 1, 2 and 3.", impact = "Higher values grow the heirloom faster.")
    double[] notchChanceByLevel = {0.75D, 0.9D, 1D};
  }
}
