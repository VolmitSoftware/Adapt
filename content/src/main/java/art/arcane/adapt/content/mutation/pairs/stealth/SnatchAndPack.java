package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Crafting, second ability: Item Snatch packs what it pulls in. While you sneak and snatch, an item
 * whose count just rose to nine or more is pressed into its block, as Compactor would: ingots and gems first, crops
 * from level 2, and everything Compactor knows at level 3.
 */
public final class SnatchAndPack extends PairAbility<SnatchAndPack.Config> {
  private static final Map<Id, Id> METALS = table("iron_ingot", "iron_block", "gold_ingot", "gold_block",
      "copper_ingot", "copper_block", "diamond", "diamond_block", "emerald", "emerald_block", "lapis_lazuli",
      "lapis_block", "netherite_ingot", "netherite_block");
  private static final Map<Id, Id> CROPS = table("wheat", "hay_block", "dried_kelp", "dried_kelp_block",
      "melon_slice", "melon");
  private static final Map<Id, Id> REST = table("redstone", "redstone_block", "coal", "coal_block", "raw_iron",
      "raw_iron_block", "raw_gold", "raw_gold_block", "raw_copper", "raw_copper_block", "iron_nugget", "iron_ingot",
      "gold_nugget", "gold_ingot", "slime_ball", "slime_block", "bone_meal", "bone_block");

  private static final int STORAGE_SLOTS = 36;

  private final Map<UUID, Map<Id, Integer>> counts = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();

  public SnatchAndPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, recipes(level).size(), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking()) {
      counts.remove(player.uuid());
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextPulse.get(player.uuid());
    if ((next != null && now < next) || getActiveLevel(player) <= 0) {
      return;
    }
    nextPulse.put(player.uuid(), now + getConfig().pulseMillis);
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    counts.remove(e.player().uuid());
    nextPulse.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Map<Id, Id> known = recipes(use.level());
    Map<Id, Integer> now = tally(player.inventory(), known);
    Map<Id, Integer> before = counts.put(player.uuid(), now);
    if (before == null) {
      return Outcome.MISSED;
    }
    int packed = 0;
    for (Map.Entry<Id, Integer> count : now.entrySet()) {
      int was = before.getOrDefault(count.getKey(), 0);
      int blocks = count.getValue() / 9;
      if (count.getValue() <= was || blocks <= 0) {
        continue;
      }
      ItemRef unit = AdaptApi.platform().host().items().create(count.getKey());
      int removed = player.inventory().removeSimilar(unit, blocks * 9);
      int made = removed / 9;
      if (removed % 9 > 0) {
        player.inventory().addItem(unit.copyWithAmount(removed % 9));
      }
      if (made > 0) {
        ItemRef block = AdaptApi.platform().host().items().create(known.get(count.getKey())).copyWithAmount(made);
        UnarmedFx.flyIn(block, player.location().add(0, 1, 0).add(player.location().direction().multiply(0.7D)), player);
        for (ItemRef left : player.inventory().addItem(block)) {
          player.world().dropItem(player.location().position(), left);
        }
        packed += made;
      }
    }
    if (packed == 0) {
      return Outcome.MISSED;
    }
    counts.put(player.uuid(), tally(player.inventory(), known));
    cue(player.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("compress")), FxPriority.TRAIL,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.CRIT, 4, 0.3D));
    return Outcome.INSTANT;
  }

  private Map<Id, Id> recipes(int level) {
    Map<Id, Id> known = new LinkedHashMap<>(METALS);
    if (level >= getConfig().cropsFromLevel) {
      known.putAll(CROPS);
    }
    if (level >= getConfig().everythingFromLevel) {
      known.putAll(REST);
    }
    return known;
  }

  /** Counts only plain stacks in the storage slots: named, enchanted or otherwise marked items are never packed. */
  private static Map<Id, Integer> tally(PlayerInventoryRef inventory, Map<Id, Id> known) {
    Map<Id, Integer> tally = new HashMap<>();
    Map<Id, ItemRef> units = new HashMap<>();
    int storage = Math.min(STORAGE_SLOTS, inventory.size());
    for (int index = 0; index < storage; index++) {
      ItemRef slot = inventory.item(index);
      if (slot == null || slot.isEmpty() || !known.containsKey(slot.type())) {
        continue;
      }
      ItemRef unit = units.computeIfAbsent(slot.type(), (Id type) -> AdaptApi.platform().host().items().create(type));
      if (slot.isSimilar(unit)) {
        tally.merge(slot.type(), slot.amount(), Integer::sum);
      }
    }
    return tally;
  }

  private static Map<Id, Id> table(String... pairs) {
    Map<Id, Id> recipes = new LinkedHashMap<>();
    for (int index = 0; index + 1 < pairs.length; index += 2) {
      recipes.put(Id.minecraft(pairs[index]), Id.minecraft(pairs[index + 1]));
    }
    return Map.copyOf(recipes);
  }

  @Override
  public void unregister() {
    counts.clear();
    nextPulse.clear();
    super.unregister();
  }

  @ConfigDescription("Items Item Snatch brings in are packed into blocks once nine are in your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which crops are packed too.", impact = "Lower values pack crops sooner.")
    int cropsFromLevel = 2;
    @ConfigDoc(value = "Level from which everything Compactor knows is packed.", impact = "Lower values pack everything sooner.")
    int everythingFromLevel = 3;
    @ConfigDoc(value = "Time between two packing checks while you sneak, in milliseconds.", impact = "Lower values pack sooner but check more.")
    long pulseMillis = 500L;
  }
}
