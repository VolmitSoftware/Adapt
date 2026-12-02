package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Pickaxes leading Trag'oul, first ability: above half health, a worn pickaxe drinks 1 health for durability. */
public final class BloodedPick extends PairAbility<BloodedPick.Config> {
  private final Map<UUID, Integer> mined = new ConcurrentHashMap<>();

  public BloodedPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, byLevel(getConfig().repairByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    ItemRef hand = player.inventory().mainHand();
    int level = getActiveLevel(player);
    if (level <= 0 || BonusBreaks.isActive(player) || !ItemKinds.isPickaxe(hand) || hand.damage() <= 0 || Mutations.farmed(e.block())
        || player.health() <= player.maxHealth() / 2D) {
      return;
    }
    int count = mined.merge(player.uuid(), 1, Integer::sum);
    if (count >= byLevel(getConfig().blocksByLevel, level)) {
      mined.remove(player.uuid());
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    mined.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef hand = player.inventory().mainHand();
    if (!ItemKinds.isPickaxe(hand) || hand.damage() <= 0 || player.health() <= player.maxHealth() / 2D) {
      return Outcome.MISSED;
    }
    player.setHealth(Math.max(1D, player.health() - getConfig().healthCost));
    hand.setDamage(Math.max(0, hand.damage() - byLevel(getConfig().repairByLevel, use.level())));
    player.inventory().setMainHand(hand);
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_BLOOD_THREAD, FxArgs.EMPTY, FxPriority.TRAIL,
        FxKind.AESTHETIC, player, () -> fx(player.location().add(0, 1, 0), FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .particle(Particles.DAMAGE_INDICATOR, 3, 0, 0.3D, 0, 0.2D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Above half health, a worn pickaxe drinks 1 health every few blocks to restore durability.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks mined between drinks at levels 1, 2 and 3.", impact = "Lower values repair more often.")
    int[] blocksByLevel = {16, 12, 8};
    @ConfigDoc(value = "Durability restored per drink at levels 1, 2 and 3.", impact = "Higher values repair more per drink.")
    int[] repairByLevel = {4, 6, 8};
    @ConfigDoc(value = "Health taken per drink.", impact = "Higher values make the trade cost more.")
    double healthCost = 1D;
  }
}
