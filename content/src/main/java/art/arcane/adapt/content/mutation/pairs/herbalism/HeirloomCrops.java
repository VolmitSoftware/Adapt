package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Herbalism leading Discovery, first ability: every 64 of a crop you sweep with Harvest Moon banks a little more yield
 * for that crop, the way Field Notes banks damage per species.
 */
public final class HeirloomCrops extends PairAbility<HeirloomCrops.Config> implements HarvestMoon.SweepHook {
  private static final String KEY = "heirloom-";
  private final Map<UUID, Map<Id, Integer>> counts = new ConcurrentHashMap<>();

  public HeirloomCrops(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hay_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().yieldPerBank, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().capByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean takesProduce(PlayerRef p) {
    return getActiveLevel(p) > 0 && usable();
  }

  @Override
  public List<ItemRef> swept(PlayerRef p, BlockRef target, boolean farmed, List<ItemRef> produce) {
    if (!produce.isEmpty() && getActiveLevel(p) > 0) {
      fire(p, null, target.center(), farmed, new Sweep(produce));
    }
    return produce;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    counts.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Sweep sweep = context(Sweep.class);
    PlayerRef player = use.player();
    if (sweep == null) {
      return Outcome.MISSED;
    }
    Map<Id, Integer> mine = counts.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    double cap = byLevel(getConfig().capByLevel, use.level());
    int extra = 0;
    for (ItemRef stack : sweep.produce()) {
      Id type = stack.type();
      if (!HerbalismGrowables.isProduce(type)) {
        continue;
      }
      int before = mine.computeIfAbsent(type, (Id key) -> stored(use, player, key));
      double bonus = Math.min(cap, (before / Math.max(1, getConfig().perBank)) * getConfig().yieldPerBank);
      double gain = stack.amount() * bonus;
      int whole = (int) Math.floor(gain);
      if (ThreadLocalRandom.current().nextDouble() < gain - whole) {
        whole++;
      }
      int after = before + stack.amount();
      mine.put(type, after);
      if (Declarations.registered()) {
        double banked = Math.min(cap, (after / Math.max(1, getConfig().perBank)) * getConfig().yieldPerBank);
        HerbalismDeclarations.HEIRLOOM_BANK.write(stack, (int) Math.round(banked * 100D));
      }
      use.adaptation().setStorage(player, KEY + type.path(), after);
      if (whole > 0) {
        stack.setAmount(stack.amount() + whole);
        extra += whole;
      }
    }
    return extra > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static int stored(BlockUse use, PlayerRef player, Id type) {
    Integer stored = use.adaptation().getStorageInt(player, KEY + type.path(), 0);
    return stored == null ? 0 : stored;
  }

  private record Sweep(List<ItemRef> produce) {
  }

  @ConfigDescription("Every 64 of a crop you sweep banks more yield for that crop, up to a cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Crops of one kind swept for each bank of yield.", impact = "Lower values bank yield sooner.")
    int perBank = 64;
    @ConfigDoc(value = "Extra yield each bank adds, from 0 to 1.", impact = "Higher values make each bank worth more.")
    double yieldPerBank = 0.05D;
    @ConfigDoc(value = "Most extra yield one crop can bank at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values raise the yield ceiling.")
    double[] capByLevel = {0.15D, 0.25D, 0.35D};
  }
}
