package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingBooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Enchanting, second ability: an anvil binds a boots book to a stack of building blocks, and every
 * block placed from that stack carries the enchantment for whoever walks or rides on it.
 */
public final class EnchantedPaving extends PairAbility<EnchantedPaving.Config> {
  /** The boots enchantments a stack can carry, in tag order: the tag's high byte is the index plus one. */
  static final List<Id> BOOTS = List.of(Id.minecraft("soul_speed"), Id.minecraft("feather_falling"),
      Id.minecraft("depth_strider"), Id.minecraft("frost_walker"), Id.minecraft("swift_sneak"));
  static final Id SOUL_SPEED = BOOTS.get(0);
  static final Id FEATHER_FALLING = BOOTS.get(1);
  static final Id DEPTH_STRIDER = BOOTS.get(2);
  static final Id FROST_WALKER = BOOTS.get(3);
  static final Id SWIFT_SNEAK = BOOTS.get(4);
  static final DataKey<String> ENCHANT = DataKey.adapt("paving_enchant", DataCodecs.STRING);
  static final DataKey<Integer> LEVEL = DataKey.adapt("paving_level", DataCodecs.INT);
  static final DataKey<Integer> LEFT = DataKey.adapt("paving_left", DataCodecs.INT);
  static final Id SPEED = Id.adapt("architect_enchanted_paving_speed");
  private static final Id WATER = Id.minecraft("water");
  private static final Id FROSTED_ICE = Id.minecraft("frosted_ice");
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");
  private static final int ANVIL_RESULT_SLOT = 2;
  private static final double SNEAK_BASE = 0.3D;
  private final Map<UUID, Binding> standing = playerState();
  private final Map<UUID, LivingRef> mounts = playerState();

  public EnchantedPaving(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("polished_blackstone_bricks"));
  }

  /** A block's binding: which boots enchantment and at what book level. */
  record Binding(Id enchant, int level) {
    short tag() {
      return (short) (((BOOTS.indexOf(enchant) + 1) << 8) | (level & 0xFF));
    }

    static @Nullable Binding of(short tag) {
      int index = ((tag >> 8) & 0xFF) - 1;
      int level = tag & 0xFF;
      return index < 0 || index >= BOOTS.size() || level <= 0 ? null : new Binding(BOOTS.get(index), level);
    }
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerBookByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().soulSpeedBonusByBookLevel, 3), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareAnvilEvent e) {
    PlayerRef player = e.player();
    dropQuote(player);
    if (e.inputs().size() < 2 || getActiveLevel(player) <= 0 || stackOf(e.inputs().get(0)) == null
        || bootsEnchant(e.inputs().get(1)) == null) {
      return;
    }
    quote(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PrepareAnvilEvent e = context(PrepareAnvilEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ItemRef blocks = stackOf(e.inputs().get(0));
    Binding binding = bootsEnchant(e.inputs().get(1));
    if (blocks == null || binding == null) {
      return Outcome.MISSED;
    }
    ItemRef bound = blocks.copy();
    bind(bound, binding, byLevel(getConfig().blocksPerBookByLevel, use.level()));
    e.setResult(bound);
    e.setRepairCost(Math.max(1, getConfig().anvilLevelCost));
    return Outcome.QUIET;
  }

  /** Taking the bound stack out of the anvil spends the quote and plays the binding. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.viewKind() != InventoryKind.ANVIL || e.rawSlot() != ANVIL_RESULT_SLOT
        || e.action() == InventoryAction.NOTHING || e.currentItem() == null || !e.currentItem().data().has(ENCHANT)
        || !spendQuote(player)) {
      return;
    }
    addStat(player, "architect.enchanted-paving.books-bound", 1);
    cue(player.location(), new FxCue(ArchitectDeclarations.Cues.ENCHANTED_PAVING, FxArgs.builder().text("mode", "bind").build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .burst(Particles.ENCHANT, 8, 0.4D)
            .sound(Id.minecraft("block.enchantment_table.use"), 0.7F, 1.0F));
  }

  /** The block stack in an anvil's first slot, or null when it is not one. */
  private static @Nullable ItemRef stackOf(@Nullable ItemRef item) {
    return item == null || item.isEmpty() || !AdaptApi.platform().host().items().isBlock(item.type()) ? null : item;
  }

  /** The first boots enchantment stored in an enchanted book, or null. */
  static @Nullable Binding bootsEnchant(@Nullable ItemRef book) {
    if (book == null || book.isEmpty() || !EnchantingBooks.ENCHANTED_BOOK.equals(book.type())) {
      return null;
    }
    Map<Id, Integer> stored = book.storedEnchantments();
    for (Id enchant : BOOTS) {
      Integer level = stored.get(enchant);
      if (level != null && level > 0) {
        return new Binding(enchant, level);
      }
    }
    return null;
  }

  void bind(ItemRef stack, Binding binding, int left) {
    stack.data().set(ENCHANT, binding.enchant().toString());
    stack.data().set(LEVEL, binding.level());
    stack.data().set(LEFT, left);
    stack.setLore(List.of(TextFormat.LIGHT_PURPLE + Text.key(PairMessages.signatureKey(getSlot()) + ".item")
        .with("enchant", EnchantingBooks.name(binding.enchant()) + " " + Format.toRoman(binding.level()))
        .with("left", String.valueOf(left)).resolve()));
  }

  private static void unbind(ItemRef stack) {
    stack.data().remove(ENCHANT);
    stack.data().remove(LEVEL);
    stack.data().remove(LEFT);
    stack.setLore(null);
  }

  static @Nullable Binding binding(@Nullable ItemRef stack) {
    if (stack == null || stack.isEmpty() || !stack.data().has(ENCHANT) || stack.data().getOrDefault(LEFT, 0) <= 0) {
      return null;
    }
    Id enchant = Id.parse(stack.data().get(ENCHANT));
    int level = stack.data().getOrDefault(LEVEL, 0);
    return BOOTS.contains(enchant) && level > 0 ? new Binding(enchant, level) : null;
  }

  /** A block placed from a bound stack takes the binding next tick, once its placement mark is written. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    Binding binding = e.isCancelled() ? null : binding(e.itemInHand());
    if (binding == null || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef block = e.block();
    Id type = block.type();
    Hand hand = e.hand();
    int left = e.itemInHand().data().getOrDefault(LEFT, 0);
    AdaptApi.scheduler().runEntity(player, () -> lay(player, block, type, hand, binding, left), 1L);
  }

  private void lay(PlayerRef player, BlockRef block, Id type, Hand hand, Binding binding, int left) {
    OwnedPlacements.Mark mark = OwnedPlacements.at(block);
    if (mark == null || !mark.owner().equals(player.uuid()) || !type.equals(block.type()) || !spend(player, hand, type, binding, left)) {
      return;
    }
    OwnedPlacements.setTag(block, binding.tag());
    addStat(player, "architect.enchanted-paving.blocks-laid", 1);
    cue(block.center().add(0D, 0.5D, 0D), new FxCue(ArchitectDeclarations.Cues.ENCHANTED_PAVING,
            FxArgs.builder().text("mode", "lay").build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.ENCHANT, 3, 0.3D));
  }

  /**
   * Takes one block off the binding count. When the placed block was the stack's last, the rest of the count moves to
   * the next plain stack of that block in the inventory.
   */
  private boolean spend(PlayerRef player, Hand hand, Id type, Binding binding, int leftAtPlace) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef held = inventory.hand(hand);
    if (held != null && type.equals(held.type()) && binding.equals(binding(held))) {
      int left = held.data().getOrDefault(LEFT, 0) - 1;
      if (left <= 0) {
        unbind(held);
      } else {
        bind(held, binding, left);
      }
      inventory.setHand(hand, held);
      return true;
    }
    if (leftAtPlace <= 0) {
      return false;
    }
    int rest = leftAtPlace - 1;
    for (int slot = 0; rest > 0 && slot < inventory.size(); slot++) {
      ItemRef next = inventory.item(slot);
      if (next != null && !next.isEmpty() && type.equals(next.type()) && !next.data().has(ENCHANT)) {
        bind(next, binding, rest);
        inventory.setItem(slot, next);
        break;
      }
    }
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (e.isCancelled() || !e.changedBlock()) {
      return;
    }
    PlayerRef player = e.player();
    LivingRef mount = player.vehicle() instanceof LivingRef ridden ? ridden : null;
    LivingRef rider = mount == null ? player : mount;
    LivingRef previousMount = mounts.get(player.uuid());
    if (previousMount != null && previousMount != mount) {
      clear(previousMount);
      mounts.remove(player.uuid());
    }
    BlockRef under = rider.world().blockAt(e.to()).relative(BlockFace.DOWN);
    Binding binding = pavingAt(under);
    if (binding == null && player.isInWater()) {
      binding = depthStriderBelow(rider.world().blockAt(e.to()));
    }
    Binding before = standing.get(player.uuid());
    if (binding == null) {
      if (before != null) {
        standing.remove(player.uuid());
        clear(rider);
      }
      return;
    }
    standing.put(player.uuid(), binding);
    if (mount != null) {
      mounts.put(player.uuid(), mount);
    }
    apply(player, rider, under, binding);
    if (SOUL_SPEED.equals(binding.enchant()) && !binding.equals(before)) {
      cue(player.location(), new FxCue(ArchitectDeclarations.Cues.ENCHANTED_PAVING, FxArgs.builder().text("mode", "step").build()),
          FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.SOUL, 2, 0.2D));
    }
  }

  private void apply(PlayerRef player, LivingRef rider, BlockRef under, Binding binding) {
    Config config = getConfig();
    clear(rider);
    switch (binding.enchant().path()) {
      case "soul_speed" -> rider.setTransientModifier(Attributes.MOVEMENT_SPEED,
          new AttributeMod(SPEED, byLevel(config.soulSpeedBonusByBookLevel, binding.level()), AttributeOperation.ADD_MULTIPLIED_BASE));
      case "swift_sneak" -> {
        if (rider.hasAttribute(Attributes.SNEAKING_SPEED)) {
          rider.setTransientModifier(Attributes.SNEAKING_SPEED, new AttributeMod(SPEED, 1D - SNEAK_BASE, AttributeOperation.ADD_VALUE));
        } else if (player.isSneaking()) {
          rider.setTransientModifier(Attributes.MOVEMENT_SPEED,
              new AttributeMod(SPEED, (1D / SNEAK_BASE) - 1D, AttributeOperation.ADD_MULTIPLIED_BASE));
        }
      }
      case "depth_strider" -> {
        if (rider.hasAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY)) {
          rider.setTransientModifier(Attributes.WATER_MOVEMENT_EFFICIENCY, new AttributeMod(SPEED, 1D, AttributeOperation.ADD_VALUE));
        } else {
          rider.addEffect(EffectInstance.of(DOLPHINS_GRACE, config.dolphinsGraceTicks, 0));
        }
      }
      case "frost_walker" -> freeze(player, under, binding.level());
      default -> {
      }
    }
  }

  /** Still water beside a Frost Walker block turns to frosted ice, which melts as vanilla's does. */
  private void freeze(PlayerRef player, BlockRef under, int bookLevel) {
    int radius = Math.max(1, byLevel(getConfig().frostRadiusByBookLevel, bookLevel));
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        BlockRef water = under.relative(dx, 0, dz);
        if (WATER.equals(water.type()) && "0".equals(water.state().property("level")) && water.relative(BlockFace.UP).isAir()
            && canBlockPlace(player, water.location())) {
          water.setType(FROSTED_ICE, true);
        }
      }
    }
  }

  private static @Nullable Binding pavingAt(BlockRef block) {
    OwnedPlacements.Mark mark = OwnedPlacements.at(block);
    return mark == null ? null : Binding.of(mark.tag());
  }

  /** Depth Strider paving reaches up through the water above it, two blocks at most. */
  private static @Nullable Binding depthStriderBelow(BlockRef feet) {
    for (int down = 1; down <= 3; down++) {
      Binding binding = pavingAt(feet.relative(0, -down, 0));
      if (binding != null && DEPTH_STRIDER.equals(binding.enchant())) {
        return binding;
      }
    }
    return null;
  }

  private static void clear(LivingRef living) {
    if (living.modifier(Attributes.MOVEMENT_SPEED, SPEED) != null) {
      living.removeModifier(Attributes.MOVEMENT_SPEED, SPEED);
    }
    if (living.hasAttribute(Attributes.SNEAKING_SPEED) && living.modifier(Attributes.SNEAKING_SPEED, SPEED) != null) {
      living.removeModifier(Attributes.SNEAKING_SPEED, SPEED);
    }
    if (living.hasAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY) && living.modifier(Attributes.WATER_MOVEMENT_EFFICIENCY, SPEED) != null) {
      living.removeModifier(Attributes.WATER_MOVEMENT_EFFICIENCY, SPEED);
    }
  }

  /** A fall onto Feather Falling paving hurts no player, mount or pet. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    EntityRef entity = e.entity();
    if (e.isCancelled() || e.cause() != DamageCause.FALL || !(entity instanceof LivingRef living) || !carried(living)) {
      return;
    }
    Binding binding = pavingAt(living.world().blockAt(living.location()).relative(BlockFace.DOWN));
    if (binding == null) {
      binding = pavingAt(living.world().blockAt(living.location()));
    }
    if (binding != null && FEATHER_FALLING.equals(binding.enchant())) {
      e.setCancelled(true);
    }
  }

  /** Players, the mounts they ride and tamed pets; never wild or hostile mobs. */
  private static boolean carried(LivingRef living) {
    if (living instanceof PlayerRef || living.tameOwner() != null) {
      return true;
    }
    for (EntityRef passenger : living.passengers()) {
      if (passenger instanceof PlayerRef) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    standing.remove(e.player().uuid());
    clear(e.player());
    LivingRef mount = mounts.remove(e.player().uuid());
    if (mount != null) {
      clear(mount);
    }
  }

  @ConfigDescription("Bind a boots book to a stack of blocks at an anvil; paths laid from it give its effect to anyone on them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one book binds at levels 1, 2 and 3.", impact = "Higher values pave longer roads per book.")
    int[] blocksPerBookByLevel = {64, 128, 256};
    @ConfigDoc(value = "Movement speed Soul Speed paving adds at book levels I, II and III, as a share of base speed.", impact = "Higher values make roads faster.")
    double[] soulSpeedBonusByBookLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Blocks around Frost Walker paving that freeze, at book levels I and II.", impact = "Higher values freeze wider.")
    int[] frostRadiusByBookLevel = {1, 2};
    @ConfigDoc(value = "Ticks of Dolphin's Grace Depth Strider paving gives where the water speed attribute does not exist.", impact = "Higher values keep the swim speed longer between steps.")
    int dolphinsGraceTicks = 60;
    @ConfigDoc(value = "Experience levels the anvil charges to bind a book.", impact = "Higher values make binding cost more.")
    int anvilLevelCost = 1;
  }
}
