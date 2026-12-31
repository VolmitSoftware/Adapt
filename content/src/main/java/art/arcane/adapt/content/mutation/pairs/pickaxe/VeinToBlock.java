package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Crafting, first ability: the ore a Veinminer run brings in arrives compacted, every 9 ingots, gems
 * or dust turned into a storage block in your inventory, each block paying a little experience.
 */
public final class VeinToBlock extends PairAbility<VeinToBlock.Config> {
  private static final int PER_BLOCK = 9;
  private static final Map<String, List<Id[]>> PRODUCTS = Map.of(
      "coal_ore", List.<Id[]>of(pair("coal", "coal_block")),
      "iron_ore", List.<Id[]>of(pair("raw_iron", "raw_iron_block"), pair("iron_ingot", "iron_block")),
      "copper_ore", List.<Id[]>of(pair("raw_copper", "raw_copper_block"), pair("copper_ingot", "copper_block")),
      "gold_ore", List.<Id[]>of(pair("raw_gold", "raw_gold_block"), pair("gold_ingot", "gold_block")),
      "nether_gold_ore", List.<Id[]>of(pair("gold_nugget", "gold_ingot")),
      "diamond_ore", List.<Id[]>of(pair("diamond", "diamond_block")),
      "emerald_ore", List.<Id[]>of(pair("emerald", "emerald_block")),
      "lapis_ore", List.<Id[]>of(pair("lapis_lazuli", "lapis_block")),
      "redstone_ore", List.<Id[]>of(pair("redstone", "redstone_block")));
  private final Map<UUID, Vein> veins = new ConcurrentHashMap<>();

  public VeinToBlock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, PER_BLOCK, 1);
    statLore(v, byLevel(getConfig().experiencePerBlockByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !PickaxeSignals.veinBreak(e)) {
      return;
    }
    String family = PickaxeVein.veinFamily(e.block().type()).path();
    if (!PRODUCTS.containsKey(family)) {
      return;
    }
    Vein vein = veins.get(player.uuid());
    if (vein == null) {
      vein = new Vein();
      veins.put(player.uuid(), vein);
      AdaptApi.scheduler().runEntity(player, () -> settle(player), 3);
    }
    vein.family = family;
    vein.farmed |= Mutations.farmed(e.block());
    vein.spots.add(e.block().pos());
  }

  /** Counts what the vein's own ores dropped, before anything moves or smelts the drops. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockDropItemEvent e) {
    Vein vein = veins.get(e.player().uuid());
    if (vein == null || !vein.spots.contains(e.block().pos())) {
      return;
    }
    for (ItemEntityRef drop : e.items()) {
      ItemRef item = drop.item();
      for (Id[] product : PRODUCTS.get(vein.family)) {
        if (item.type().equals(product[0])) {
          vein.dropped += item.amount();
        }
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    veins.remove(e.player().uuid());
  }

  private void settle(PlayerRef player) {
    Vein vein = veins.remove(player.uuid());
    if (vein != null) {
      fire(player, null, player.location(), vein.farmed, vein);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Vein vein = context(Vein.class);
    List<Id[]> products = vein == null ? null : PRODUCTS.get(vein.family);
    if (products == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int blocks = 0;
    int credit = vein.dropped;
    for (Id[] product : products) {
      int made = compact(player, product[0], product[1], credit);
      credit -= made * PER_BLOCK;
      blocks += made;
    }
    if (blocks <= 0) {
      return Outcome.MISSED;
    }
    player.world().spawnExperience(player.location().position(),
        blocks * byLevel(getConfig().experiencePerBlockByLevel, use.level()));
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_BLOCK_MERGE, FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0, 1, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.WAX_ON, 6, 0, 0.3D, 0, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_ANVIL_USE, 0.3F, 1.6F));
    return Outcome.INSTANT;
  }

  /**
   * Turns every 9 plain {@code loose} in the inventory into one {@code block}, at most {@code limit} of them: the vein
   * pays for the ore it dropped, not for ore uncrafted back out of blocks. Returns the blocks made.
   */
  static int compact(PlayerRef player, Id loose, Id block, int limit) {
    ItemRef plain = AdaptApi.platform().host().items().create(loose);
    // contents() includes the off hand and equipment. removeSimilar spends storage slots only.
    int requested = limit - limit % PER_BLOCK;
    if (requested <= 0 || !player.inventory().containsAtLeast(plain, PER_BLOCK)) {
      return 0;
    }
    int taken = player.inventory().removeSimilar(plain, requested);
    int blocks = taken / PER_BLOCK;
    int remainder = taken % PER_BLOCK;
    if (remainder > 0) {
      give(player, plain.copyWithAmount(remainder));
    }
    if (blocks > 0) {
      give(player, AdaptApi.platform().host().items().create(block, blocks));
    }
    return blocks;
  }

  private static void give(PlayerRef player, ItemRef stack) {
    for (ItemRef left : player.inventory().addItem(stack)) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  private static Id[] pair(String loose, String block) {
    return new Id[]{Id.minecraft(loose), Id.minecraft(block)};
  }

  /** One Veinminer run: its ore family, the spots it broke, what those ores dropped and whether any was placed. */
  static final class Vein {
    private final Set<BlockPos> spots = ConcurrentHashMap.newKeySet();
    private volatile String family;
    private volatile boolean farmed;
    private volatile int dropped;
  }

  @ConfigDescription("Ore a Veinminer run brings in is compacted into storage blocks, each paying experience.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience paid per storage block made at levels 1, 2 and 3.", impact = "Higher values pay more for compacting.")
    int[] experiencePerBlockByLevel = {3, 5, 8};
  }
}
