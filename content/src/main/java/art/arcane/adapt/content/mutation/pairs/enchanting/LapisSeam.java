package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Enchanting leading Pickaxe, third ability: lapis you mine yourself is remembered, and each enchant you pay hands
 * some of it back, so mined lapis pays twice.
 */
public final class LapisSeam extends PairAbility<LapisSeam.Config> {
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");
  private static final DataKey<Integer> SEAM = DataKey.adapt("enchanting-lapis-seam", DataCodecs.INT);
  private final Map<UUID, Dropping> dropping = playerState();

  public LapisSeam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().savedByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  /** Lapis the player mined and has not yet had paid back. */
  private static int seam(PlayerRef player) {
    return Math.max(0, player.data().getOrDefault(SEAM, 0));
  }

  /** Counts the lapis before other features take the drops, such as Drop to Inventory sending them to the inventory. */
  @Handle(priority = EventPriority.LOWEST)
  public void count(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    int mined = 0;
    for (ItemEntityRef drop : e.items()) {
      ItemRef item = drop.item();
      if (item != null && LAPIS.equals(item.type())) {
        mined += item.amount();
      }
    }
    if (mined > 0) {
      dropping.put(player.uuid(), new Dropping(e.dispatchId(), mined));
    }
  }

  /** Remembers the counted lapis once the drop went through uncancelled. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    Dropping counted = player == null ? null : dropping.remove(player.uuid());
    if (counted != null && counted.dispatchId() == e.dispatchId()) {
      player.data().set(SEAM, Math.min(getConfig().maximumStored, seam(player) + counted.lapis()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || seam(player) <= 0 || e.enchantsToAdd().isEmpty()) {
      return;
    }
    fire(player, null, e.table().location().add(0.5D, 1D, 0.5D), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EnchantItemEvent e = context(EnchantItemEvent.class);
    PlayerRef player = use.player();
    int paid = e == null ? 0 : Math.max(0, Math.min(3, e.button() + 1));
    int saved = Math.min(Math.min(seam(player), paid), byLevel(getConfig().savedByLevel, use.level()));
    if (saved <= 0) {
      return Outcome.MISSED;
    }
    player.data().set(SEAM, seam(player) - saved);
    ItemRef refund = AdaptApi.platform().host().items().create(LAPIS, saved);
    EnchantingCues.flyIn(refund, use.center(), player);
    List<ItemRef> overflow = player.inventory().addItem(refund);
    overflow.forEach((ItemRef item) -> player.world().dropItemNaturally(player.location().position(), item));
    EnchantingCues.play(this, use.center(), EnchantingDeclarations.CUE_LAPIS_POP, FxArgs.builder().integer("count", saved * 2).build(),
        FxPriority.AMBIENT, player, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 6, 0, 0.3D, 0, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  private record Dropping(long dispatchId, int lapis) {
  }

  @ConfigDescription("Lapis you mine yourself is paid back at the enchanting table, so it pays twice.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most mined lapis one enchant hands back, at levels 1, 2 and 3.", impact = "Higher values save more lapis per enchant.")
    int[] savedByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most mined lapis remembered at once.", impact = "Higher values let a long mining trip pay back over more enchants.")
    int maximumStored = 256;
  }
}
