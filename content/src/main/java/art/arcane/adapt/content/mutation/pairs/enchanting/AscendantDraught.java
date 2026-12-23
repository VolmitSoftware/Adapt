package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.adaptation.brewing.upgraded.MasterDistiller;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingScripts;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Enchanting leading Brewing, first ability: an enchanted book brewed onto Awkward potions makes draughts only the
 * brewer can use. Drinking one raises that enchantment past its vanilla maximum on every item the brewer wears or
 * holds, for minutes, through {@link EnchantingScripts} entries that wake only for the brewer.
 */
public final class AscendantDraught extends PairAbility<AscendantDraught.Config> {
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private static final Id RECIPE = Id.adapt("enchanting-ascendant-draught");
  private static final Id AWKWARD = Id.minecraft("awkward");
  private static final int INGREDIENT_SLOT = 3;
  private static final long MINUTE = 60_000L;
  private static final long RETIRED = 1L;
  private static final DataKey<String> DRAUGHT = DataKey.adapt("enchanting-ascendant-draught", DataCodecs.STRING);
  private static final DataKey<String> BREWER = DataKey.adapt("enchanting-ascendant-brewer", DataCodecs.STRING);
  private static final DataKey<String> STAMP = DataKey.adapt("enchanting-ascendant-stamp", DataCodecs.STRING);
  private static final EquipmentSlot[] WORN = {EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD,
      EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
  private final MutationStore.PlayerSlot<String> active = MutationStore.player(this, "draught", DataCodecs.STRING, 128);
  private final ItemRef brewed = Potions.vanilla(Potions.Type.REGULAR, AWKWARD);

  public AscendantDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    setInterval(getConfig().pulseMillis);
    ItemRef awkward = brewed.copy();
    registerBrewingRecipe(() -> new BrewingRecipe(RECIPE, BOOK, awkward, brewed,
        Math.max(1, getConfig().brewingTicks), Math.max(0, getConfig().fuelCost)));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraLevelsByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().minutesByLevel, level) * MINUTE, 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  /** A book the stand cannot brew is refused at the ingredient slot, by click or by shift-click. */
  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    if (e.viewKind() != InventoryKind.BREWING || getActiveLevel(e.player()) <= 0) {
      return;
    }
    boolean placed = e.clickedKind() == InventoryKind.BREWING && e.rawSlot() == INGREDIENT_SLOT;
    ItemRef book = placed ? e.cursor()
        : e.clickedKind() == InventoryKind.PLAYER && e.action() == InventoryAction.MOVE_TO_OTHER_INVENTORY ? e.currentItem() : null;
    if (book != null && BOOK.equals(book.type()) && brewable(book) == null) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(AdaptBrewCompleteEvent e) {
    if (!RECIPE.equals(Id.tryParseAdapt(e.recipeId()))) {
      return;
    }
    ItemRef book = e.ingredient();
    PlayerRef brewer = e.brewerId() == null ? null : AdaptApi.platform().host().player(e.brewerId());
    boolean owned = brewer != null && BlockOwners.owner(e.block()).map(brewer.uuid()::equals).orElse(true);
    boolean brewed = owned && book != null && brewable(book) != null && getActiveLevel(brewer) > 0
        && fire(brewer, null, e.block().center(), false, e);
    if (!brewed && book != null && BOOK.equals(book.type())) {
      e.block().brewingStand().ifPresent((BrewingStandRef stand) -> giveBack(e.block(), stand, book));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemConsumeEvent e) {
    String enchantment = e.isCancelled() ? null : e.item().data().get(DRAUGHT);
    PlayerRef player = e.player();
    if (enchantment != null && player.uuid().toString().equals(e.item().data().get(BREWER)) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    AdaptBrewCompleteEvent brew = context(AdaptBrewCompleteEvent.class);
    if (brew != null) {
      return brew(use, brew);
    }
    PlayerItemConsumeEvent drink = context(PlayerItemConsumeEvent.class);
    Id enchantment = drink == null ? null : Id.tryParse(drink.item().data().get(DRAUGHT));
    if (enchantment == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    long millis = durationMillis(player, use.level());
    Draught draught = new Draught(enchantment, byLevel(getConfig().extraLevelsByLevel, use.level()), now + millis);
    active.set(player, draught.write());
    HudStatus.duration(player.uuid(), this, now, millis);
    int risen = pulse(player);
    HudStatus.show(player, this, text("risen").with("enchant", EnchantingBooks.name(enchantment))
        .with("level", Format.toRoman(maxLevel(enchantment) + draught.extra())));
    EnchantingCues.play(this, player, EnchantingDeclarations.CUE_ASCENDANT_DRAUGHT,
        FxArgs.builder().integer("slots", risen).build(), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 12, 0D, 1.0D, 0D, 0.4D, 0.4D)
            .dustBurst(SkillMaterial.ENCHANTING_EXPERIENCE, 4, 0.4D, 0.6F)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.6F, 1.3F));
    return Outcome.QUIET;
  }

  private Outcome brew(BlockUse use, AdaptBrewCompleteEvent brew) {
    BlockRef block = brew.block();
    BrewingStandRef stand = block.brewingStand().orElse(null);
    Id enchantment = brew.ingredient() == null ? null : brewable(brew.ingredient());
    if (stand == null || enchantment == null) {
      return Outcome.MISSED;
    }
    int bottles = 0;
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef bottle = stand.bottle(slot);
      if (!bottle.isEmpty() && brewed.isSimilar(bottle)) {
        stand.setBottle(slot, draught(bottle, enchantment, use.player().uuid()));
        bottles++;
      }
    }
    if (bottles <= 0) {
      return Outcome.MISSED;
    }
    EnchantingCues.play(this, use.center(), EnchantingDeclarations.CUE_ASCENDANT_DRAUGHT,
        FxArgs.builder().flag("brewed", true).integer("bottles", bottles).build(), FxPriority.TRANSITION, use.player(),
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 10, 0D, 0.4D, 0D, 0.3D, 0.3D)
            .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.4F, 1.5F));
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    for (PlayerProfile profile : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = profile.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          if (player.isOnline()) {
            pulse(player);
          }
        });
      }
    }
  }

  /**
   * Retires entries of an ended or replaced draught, stamps the running one onto every worn and held item with its
   * enchantment, then settles the inventory so awake entries read their raised level. Returns a bit per gear slot
   * that took the draught this pulse, in {@link #WORN} order.
   */
  private int pulse(PlayerRef player) {
    long now = System.currentTimeMillis();
    Draught draught = Draught.read(active.get(player));
    if (draught != null && (draught.expiresAt() <= now || getActiveLevel(player) <= 0)) {
      active.clear(player);
      draught = null;
    }
    String mark = draught == null ? null : draught.write();
    InventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      String stamp = item == null || item.isEmpty() ? null : item.data().get(STAMP);
      if (stamp != null && !stamp.equals(mark)) {
        ItemRef retired = item.copy();
        retire(retired, player.uuid(), Draught.read(stamp));
        inventory.setItem(slot, retired);
      }
    }
    int risen = 0;
    for (int index = 0; draught != null && index < WORN.length; index++) {
      ItemRef item = player.equipment(WORN[index]);
      if (item == null || item.isEmpty() || item.enchantmentLevel(draught.enchantment()) <= 0) {
        continue;
      }
      if (mark.equals(item.data().get(STAMP))) {
        risen |= 1 << index;
        continue;
      }
      int bonus = maxLevel(draught.enchantment()) + draught.extra() - item.enchantmentLevel(draught.enchantment());
      ItemRef stamped = item.copy();
      if (bonus > 0 && EnchantingScripts.add(stamped, draught.enchantment(), bonus, getId(), 1, player.uuid(),
          draught.expiresAt())) {
        stamped.data().set(STAMP, mark);
        player.setEquipment(WORN[index], stamped);
        risen |= 1 << index;
      }
    }
    EnchantingScripts.settle(player);
    return risen;
  }

  /** Ends this ability's entry on {@code item}: an expired entry the next settle drops, so the item reads its base. */
  private void retire(ItemRef item, UUID owner, @Nullable Draught old) {
    item.data().remove(STAMP);
    if (old != null) {
      EnchantingScripts.add(item, old.enchantment(), 1, getId(), 1, owner, RETIRED);
    }
  }

  private long durationMillis(PlayerRef player, int level) {
    double minutes = byLevel(getConfig().minutesByLevel, level);
    Adaptation<?> distiller = owned(MasterDistiller.ID, Adaptation.class);
    if (distiller != null && Brews.parentLevel(distiller, player) > 0) {
      minutes = Math.min(getConfig().longestMinutes, minutes * getConfig().distillerMultiplier);
    }
    return Math.max(1L, Math.round(minutes * MINUTE));
  }

  /** The one enchantment a book brews into a draught, or null when the book holds none or more than one or a refused one. */
  @Nullable Id brewable(ItemRef book) {
    if (book == null || !BOOK.equals(book.type())) {
      return null;
    }
    Map<Id, Integer> stored = book.storedEnchantments();
    if (stored.size() != 1) {
      return null;
    }
    Id enchantment = stored.keySet().iterator().next();
    return getConfig().brewable.contains(enchantment.toString()) ? enchantment : null;
  }

  private ItemRef draught(ItemRef bottle, Id enchantment, UUID brewer) {
    ItemRef draught = bottle.copy();
    draught.data().set(DRAUGHT, enchantment.toString());
    draught.data().set(BREWER, brewer.toString());
    draught.setGlintOverride(true);
    draught.setDisplayName(text("draught").with("enchant", EnchantingBooks.name(enchantment)).resolve());
    return draught;
  }

  private static int maxLevel(Id enchantment) {
    return AdaptApi.platform().host().registries().enchantmentMaxLevel(enchantment);
  }

  private static void giveBack(BlockRef block, BrewingStandRef stand, ItemRef book) {
    if (stand.ingredient().isEmpty()) {
      stand.setIngredient(book);
    } else {
      block.world().dropItemNaturally(block.center().position(), book);
    }
  }

  /** A running draught: the enchantment, the levels past its maximum and when it ends, in epoch millis. */
  private record Draught(Id enchantment, int extra, long expiresAt) {
    String write() {
      return enchantment + "|" + extra + "|" + expiresAt;
    }

    static @Nullable Draught read(@Nullable String raw) {
      String[] parts = raw == null ? new String[0] : raw.split("\\|", -1);
      if (parts.length != 3) {
        return null;
      }
      try {
        return new Draught(Id.parse(parts[0]), Integer.parseInt(parts[1]), Long.parseLong(parts[2]));
      } catch (IllegalArgumentException ignored) {
        return null;
      }
    }
  }

  @ConfigDescription("Brew an enchanted book into draughts only you can use; drinking one raises that enchantment past its maximum on everything you wear or hold, for minutes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Levels past the vanilla maximum a draught gives at levels 1, 2 and 3.", impact = "Higher values push gear further past vanilla.")
    int[] extraLevelsByLevel = {1, 1, 2};
    @ConfigDoc(value = "Minutes a draught lasts at levels 1, 2 and 3.", impact = "Higher values keep the levels longer.")
    double[] minutesByLevel = {3D, 5D, 8D};
    @ConfigDoc(value = "Duration multiplier when you also hold Master Distiller.", impact = "Higher values make Master Distiller stretch draughts further.")
    double distillerMultiplier = 2D;
    @ConfigDoc(value = "Longest a draught lasts in minutes, after Master Distiller.", impact = "Higher values allow longer draughts.")
    double longestMinutes = 16D;
    @ConfigDoc(value = "Enchantments a book can brew into a draught. Looting, Fortune and Luck of the Sea are left out on purpose.", impact = "Adding enchantments lets more books brew.")
    List<String> brewable = List.of("minecraft:sharpness", "minecraft:smite", "minecraft:bane_of_arthropods", "minecraft:power",
        "minecraft:impaling", "minecraft:efficiency", "minecraft:unbreaking", "minecraft:protection", "minecraft:fire_protection",
        "minecraft:blast_protection", "minecraft:projectile_protection", "minecraft:feather_falling", "minecraft:density",
        "minecraft:breach");
    @ConfigDoc(value = "Ticks a draught brews.", impact = "Higher values brew draughts more slowly.")
    int brewingTicks = 400;
    @ConfigDoc(value = "Blaze fuel a draught brew uses; 20 is one blaze powder.", impact = "Higher values cost more fuel.")
    int fuelCost = 20;
    @ConfigDoc(value = "Milliseconds between checks that put the draught's levels on newly held gear and end it on time.", impact = "Lower values pick up switched gear sooner.")
    long pulseMillis = 1_000L;
  }
}
