package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Stealth leading Pickaxe, second ability: each ore you mine while crouched gives back a little hunger. */
public final class SneakRations extends PairAbility<SneakRations.Config> {
  private final Map<UUID, Double> owed = new ConcurrentHashMap<>();

  public SneakRations(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bread"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().foodPerOreByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !player.isSneaking() || getActiveLevel(player) <= 0 || !PickaxeVein.isOre(e.block().type())) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    owed.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (player.foodLevel() >= 20) {
      return Outcome.MISSED;
    }
    double total = owed.getOrDefault(player.uuid(), 0D) + byLevel(getConfig().foodPerOreByLevel, use.level());
    int whole = (int) Math.floor(total);
    owed.put(player.uuid(), total - whole);
    if (whole > 0) {
      player.setFoodLevel(Math.min(20, player.foodLevel() + whole));
      fx(player.location().add(0, 1, 0), FxPriority.TRAIL, FxKind.AESTHETIC, player).burst(Particles.VILLAGER_HAPPY, 2, 0.3D);
    }
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    owed.clear();
    super.unregister();
  }

  @ConfigDescription("Each ore you mine while crouched gives back a little hunger.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hunger points given back per ore mined crouched at levels 1, 2 and 3; halves add up.", impact = "Higher values feed you more while mining.")
    double[] foodPerOreByLevel = {0.5D, 1D, 1.5D};
  }
}
