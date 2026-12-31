package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Pickaxes leading Trag'oul, second ability: a bone block broken with a pickaxe raises a timed Skeletal Servant. */
public final class FossilRaise extends PairAbility<FossilRaise.Config> {
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private final Map<UUID, MobRef> raised = new ConcurrentHashMap<>();

  private final Map<UUID, Integer> progress = playerState();

  public FossilRaise(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lifetimeTicksByLevel, level) * 50L, 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || BonusBreaks.isActive(player) || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || Mutations.farmed(e.block())) {
      return;
    }
    MobRef previous = raised.get(player.uuid());
    if (previous != null && previous.isValid() && !previous.isDead()) {
      return;
    }
    if (!BONE_BLOCK.equals(e.block().type())) {
      if (!PickaxeSignals.dugOre(e) || progress.merge(player.uuid(), 1, Integer::sum) < byLevel(getConfig().oresByLevel, level)) {
        return;
      }
    }
    if (fire(player, null, e.block().center(), false)) {
      progress.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    raised.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    TragoulSkeletalServant servants = PairAbility.owned(TragoulSkeletalServant.ID, TragoulSkeletalServant.class);
    if (servants == null || !servants.isEnabled() || use.at() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int ticks = byLevel(getConfig().lifetimeTicksByLevel, use.level());
    MobRef servant = servants.raise(player, use.at(), Math.max(1, servants.getActiveLevel(player)), ticks);
    if (servant == null) {
      return Outcome.MISSED;
    }
    raised.put(player.uuid(), servant);
    return Outcome.lasting(servant, ticks);
  }

  @ConfigDescription("Mine a vein to raise a skeletal servant to guard the dig. A fossil calls one immediately. Only one can guard you at a time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Natural ore blocks that wake one servant in the absence of a fossil.", impact = "Higher counts require more mining between summons.")
    int[] oresByLevel = {8, 5, 3};
    @ConfigDoc(value = "Ticks the raised servant lasts at levels 1, 2 and 3.", impact = "Higher values keep it fighting longer.")
    int[] lifetimeTicksByLevel = {600, 1200, 1800};
  }
}
