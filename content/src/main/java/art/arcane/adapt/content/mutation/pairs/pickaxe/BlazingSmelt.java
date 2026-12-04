package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Pickaxes leading Brewing, third ability: carrying blaze powder gives Autosmelt a better chance at an extra ingot,
 * burning one powder for every few ores smelted this way.
 */
public final class BlazingSmelt extends PairAbility<BlazingSmelt.Config> {
  private static final Id BLAZE_POWDER = Id.minecraft("blaze_powder");
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  private final Map<UUID, Integer> smelted = new ConcurrentHashMap<>();

  public BlazingSmelt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_powder"));
    requires(PickaxeSignals.AUTOSMELT);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().extraChanceByLevel, level), 0), 1);
    statLore(v, getConfig().oresPerPowder, 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    Id ore = e.brokenState().type();
    ItemRef tool = player.inventory().mainHand();
    if (getActiveLevel(player) <= 0 || PickaxeAutosmelt.getIngotFor(ore) == null || e.items().isEmpty()
        || !ItemKinds.isPickaxe(tool) || tool.enchantments().containsKey(SILK_TOUCH)
        || !player.inventory().contains(BLAZE_POWDER, 1)
        || !PickaxeSignals.anyActive(player, PickaxeSignals.AUTOSMELT, PickaxeSignals.MOTHERLODE)) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    smelted.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int count = smelted.merge(player.uuid(), 1, Integer::sum);
    if (count >= Math.max(1, getConfig().oresPerPowder)) {
      smelted.remove(player.uuid());
      player.inventory().removeItem(BLAZE_POWDER, 1);
    }
    if (ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().extraChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Id ingot = PickaxeAutosmelt.getIngotFor(e.brokenState().type());
    e.items().add(e.block().world().createItemEntity(e.block().center().position(),
        AdaptApi.platform().host().items().create(ingot, 1)));
    cue(e.block().center(), new FxCue(PickaxesDeclarations.CUE_BLAZE_DRIP, FxArgs.EMPTY), FxPriority.TRAIL,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.FLAME, 6, 0, 0, 0, 0.25D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Blaze powder in your inventory raises Autosmelt's extra ingot chance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of one extra ingot per smelted ore at levels 1, 2 and 3.", impact = "Higher values smelt more ingots from each ore.")
    double[] extraChanceByLevel = {0.05D, 0.10D, 0.15D};
    @ConfigDoc(value = "Ores smelted with the bonus for each blaze powder burned.", impact = "Higher values make powder last longer.")
    int oresPerPowder = 16;
  }
}
