package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.FurnaceSmeltEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ListIterator;
import java.util.Set;

/** Crafting leading Hunter, third ability: food cooked or crafted from meat your kills dropped gives a burst of speed. */
public final class HuntersRations extends PairAbility<HuntersRations.Config> {
  static final DataKey<Byte> HUNTED = DataKey.adapt("hunted_meat", DataCodecs.BYTE);
  private static final Id SPEED = Id.minecraft("speed");
  private static final Set<String> MEATS = Set.of("beef", "porkchop", "chicken", "mutton", "rabbit", "cod", "salmon",
      "rotten_flesh");

  public HuntersRations(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_beef"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().speedMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || e.entity() instanceof PlayerRef || getActiveLevel(killer) <= 0) {
      return;
    }
    ListIterator<ItemRef> drops = e.drops().listIterator();
    while (drops.hasNext()) {
      ItemRef drop = drops.next();
      if (drop != null && !drop.isEmpty() && MEATS.contains(drop.type().path())) {
        drops.set(FoodMarks.marked(drop, HUNTED, (byte) 1));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (e.result() != null && !e.result().isEmpty() && FoodMarks.carried(e.matrix(), HUNTED) != null) {
      e.setResult(FoodMarks.marked(e.result(), HUNTED, (byte) 1));
    }
  }

  @Handle(priority = EventPriority.LOW)
  public void on(FurnaceSmeltEvent e) {
    if (e.source().data().get(HUNTED) != null && e.result() != null && !e.result().isEmpty()) {
      e.setResult(FoodMarks.marked(e.result(), HUNTED, (byte) 1));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.item().data().get(HUNTED) != null && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    int ticks = (int) (byLevel(getConfig().speedMillisByLevel, use.level()) / 50L);
    use.player().addEffect(EffectInstance.of(SPEED, ticks, getConfig().speedAmplifier));
    cue(use.player(), FxCue.of(CraftingPairCues.HUNTERS_RATIONS), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Food cooked or crafted from meat your kills dropped gives a burst of Hunter's Speed when eaten.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the speed lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you fast for longer.")
    long[] speedMillisByLevel = {12_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Speed amplifier, 0 for Speed I.", impact = "Higher values run faster.")
    int speedAmplifier = 1;
  }
}
