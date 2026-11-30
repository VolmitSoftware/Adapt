package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.FurnaceSmeltEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Set;

/** Crafting leading Seaborne, second ability: fish you cook or craft into a meal gives Water Breathing when eaten. */
public final class AirRations extends PairAbility<AirRations.Config> {
  static final DataKey<Byte> SEA = DataKey.adapt("sea_ration", DataCodecs.BYTE);
  private static final Id WATER_BREATHING = Id.minecraft("water_breathing");
  private static final Set<String> FISH = Set.of("cod", "salmon", "tropical_fish", "pufferfish", "cooked_cod",
      "cooked_salmon");

  public AirRations(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_cod"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().breathMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(FurnaceSmeltEvent e) {
    if (FISH.contains(e.source().type().path()) && e.result() != null && !e.result().isEmpty()) {
      e.setResult(FoodMarks.marked(e.result(), SEA, (byte) 1));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    if (e.result() != null && !e.result().isEmpty() && (fishIn(e.matrix()) || FoodMarks.carried(e.matrix(), SEA) != null)) {
      e.setResult(FoodMarks.marked(e.result(), SEA, (byte) 1));
    }
  }

  private static boolean fishIn(List<ItemRef> matrix) {
    for (ItemRef cell : matrix) {
      if (cell != null && !cell.isEmpty() && FISH.contains(cell.type().path())) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.item().data().get(SEA) != null && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    int ticks = (int) (byLevel(getConfig().breathMillisByLevel, use.level()) / 50L);
    use.player().addEffect(EffectInstance.of(WATER_BREATHING, ticks, 0));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Fish cooked or crafted into a meal gives Water Breathing when eaten.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long Water Breathing lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you breathing underwater longer.")
    long[] breathMillisByLevel = {5_000L, 8_000L, 12_000L};
  }
}
