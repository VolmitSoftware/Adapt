package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockReceiveGameEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Pickaxes leading Stealth, first ability: sculk sensors and shriekers do not hear most of your sneaking mining, and
 * at the top level none of it, so an ancient city can be mined without waking the Warden.
 */
public final class MuffledPick extends PairAbility<MuffledPick.Config> {
  private static final Set<String> MINING_EVENTS = Set.of("block_destroy", "block_change", "block_place");
  private static final Set<String> LISTENERS = Set.of("sculk_sensor", "calibrated_sculk_sensor", "sculk_shrieker");

  public MuffledPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sculk_shrieker"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().ignoreChanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockReceiveGameEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !player.isSneaking()
        || !MINING_EVENTS.contains(e.gameEvent().path()) || !LISTENERS.contains(e.block().type().path())
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockReceiveGameEvent e = context(BlockReceiveGameEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().ignoreChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    cue(e.block().center(), new FxCue(PickaxesDeclarations.CUE_MUFFLE, FxArgs.EMPTY), FxPriority.AMBIENT,
        FxKind.AESTHETIC,
        use.player(), (FxEmitter fallback) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sculk sensors and shriekers do not hear most of your sneaking mining.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of sneaking mining sculk ignores at levels 1, 2 and 3.", impact = "Higher values keep the Warden asleep more reliably.")
    double[] ignoreChanceByLevel = {0.5D, 0.75D, 1D};
  }
}
