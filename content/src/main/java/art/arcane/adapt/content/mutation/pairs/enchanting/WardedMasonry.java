package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Enchanting leading Architect, first ability: a Blast Protection or Unbreaking book clicked onto a stack of building
 * blocks wards the blocks you place from it, against explosions or against anyone else mining them quickly.
 */
public final class WardedMasonry extends PairAbility<WardedMasonry.Config> {
  private static final Id BLAST_PROTECTION = Id.minecraft("blast_protection");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id MINING_FATIGUE = Id.minecraft("mining_fatigue");
  private static final String BLAST = "blast";
  private static final String STURDY = "sturdy";
  private static final DataKey<String> WARD = DataKey.adapt("enchanting-ward", DataCodecs.STRING);
  private static final DataKey<String> OWNER = DataKey.adapt("enchanting-ward-owner", DataCodecs.STRING);

  public WardedMasonry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_bricks"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerBookByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !EnchantingPairKit.isBookClick(e)
        || !AdaptApi.platform().host().items().isBlock(e.currentItem().type()) || ward(e.cursor()) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryClickEvent e = context(InventoryClickEvent.class);
    String ward = e == null ? null : ward(e.cursor());
    if (ward == null || e.currentItem().amount() > byLevel(getConfig().blocksPerBookByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef warded = e.currentItem().copy();
    warded.data().set(WARD, ward);
    warded.setGlintOverride(true);
    e.setCancelled(true);
    e.setCurrentItem(warded);
    e.setCursor(AdaptApi.platform().host().items().empty());
    fx(use.player().eyeLocation(), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player())
        .particle(Particles.ENCHANT, 10, 0, 0, 0, 0.5D, 0.05D)
        .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 0.9F);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    ItemRef placed = e.itemInHand();
    String ward = placed == null ? null : placed.data().get(WARD);
    if (ward != null) {
      e.block().data().set(WARD, ward);
      e.block().data().set(OWNER, e.player().uuid().toString());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.block().data().has(WARD)) {
      e.block().data().remove(WARD);
      e.block().data().remove(OWNER);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityExplodeEvent e) {
    e.blocks().removeIf(WardedMasonry::blastWarded);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockExplodeEvent e) {
    e.blocks().removeIf(WardedMasonry::blastWarded);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDamageEvent e) {
    BlockRef block = e.block();
    if (!STURDY.equals(block.data().get(WARD)) || e.player().uuid().toString().equals(block.data().get(OWNER))) {
      return;
    }
    e.setInstaBreak(false);
    e.player().addEffect(EffectInstance.of(MINING_FATIGUE, getConfig().fatigueTicks, getConfig().fatigueAmplifier));
  }

  private static boolean blastWarded(BlockRef block) {
    return block.hasData() && BLAST.equals(block.data().get(WARD));
  }

  private static @Nullable String ward(ItemRef book) {
    if (book.storedEnchantments().containsKey(BLAST_PROTECTION)) {
      return BLAST;
    }
    return book.storedEnchantments().containsKey(UNBREAKING) ? STURDY : null;
  }

  @ConfigDescription("Blast Protection or Unbreaking books clicked onto building blocks ward the blocks you place.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one book wards at levels 1, 2 and 3.", impact = "Higher values ward bigger stacks.")
    int[] blocksPerBookByLevel = {16, 32, 64};
    @ConfigDoc(value = "Ticks of Mining Fatigue an Unbreaking ward gives anyone else who starts mining it.", impact = "Higher values slow them longer.")
    int fatigueTicks = 60;
    @ConfigDoc(value = "Mining Fatigue amplifier an Unbreaking ward gives; 0 is Mining Fatigue I, about three times slower.", impact = "Higher values slow them more.")
    int fatigueAmplifier = 0;
  }
}
