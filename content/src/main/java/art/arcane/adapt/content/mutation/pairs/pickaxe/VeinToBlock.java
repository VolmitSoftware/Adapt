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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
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
  private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
  private final Map<UUID, String> families = new ConcurrentHashMap<>();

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
    families.put(player.uuid(), family);
    if (pending.add(player.uuid())) {
      AdaptApi.scheduler().runEntity(player, () -> settle(player), 3);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pending.remove(e.player().uuid());
    families.remove(e.player().uuid());
  }

  private void settle(PlayerRef player) {
    pending.remove(player.uuid());
    String family = families.remove(player.uuid());
    if (family != null) {
      fire(player, null, player.location(), false, family);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    String family = context(String.class);
    List<Id[]> products = family == null ? null : PRODUCTS.get(family);
    if (products == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int blocks = 0;
    for (Id[] product : products) {
      blocks += compact(player, product[0], product[1]);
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

  /** Turns every 9 of {@code loose} in the inventory into one {@code block}; returns the blocks made. */
  static int compact(PlayerRef player, Id loose, Id block) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(loose) && !item.hasDisplayName()) {
        count += item.amount();
      }
    }
    int blocks = count / PER_BLOCK;
    if (blocks <= 0) {
      return 0;
    }
    player.inventory().removeItem(loose, blocks * PER_BLOCK);
    ItemRef made = AdaptApi.platform().host().items().create(block, blocks);
    for (ItemRef left : player.inventory().addItem(made)) {
      player.world().dropItem(player.location().position(), left);
    }
    return blocks;
  }

  private static Id[] pair(String loose, String block) {
    return new Id[]{Id.minecraft(loose), Id.minecraft(block)};
  }

  @ConfigDescription("Ore a Veinminer run brings in is compacted into storage blocks, each paying experience.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience paid per storage block made at levels 1, 2 and 3.", impact = "Higher values pay more for compacting.")
    int[] experiencePerBlockByLevel = {2, 3, 4};
  }
}
