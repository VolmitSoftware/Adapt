package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.item.MaxDurability;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.EquipmentSlotGroup;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Chronos leading Crafting, first ability: gear you crafted or upgraded ages with real use, one stage per configured
 * stretch of counted use up to the level's cap, each stage adding to the item's own stats. A heirloom about to break
 * is rewound to a tenth of its durability for stored bottle time, once per item per gap.
 */
public final class Heirloom extends PairAbility<Heirloom.Config> {
  public static final Id CUE = Id.adapt("chronos/heirloom");
  static final DataKey<Integer> USE = DataKey.adapt("heirloom_use", DataCodecs.INT);
  static final DataKey<Integer> STAGE = DataKey.adapt("heirloom_stage", DataCodecs.INT);
  private static final DataKey<Long> COUNTED = DataKey.adapt("heirloom_counted", DataCodecs.LONG);
  private static final DataKey<Long> SAVED = DataKey.adapt("heirloom_saved", DataCodecs.LONG);
  private static final DataKey<Double> ARROW_BONUS = DataKey.adapt("heirloom_arrow", DataCodecs.DOUBLE);
  private static final Id MODIFIER = Id.adapt("heirloom");
  private static final Id HASTE = Id.minecraft("haste");
  private static final String MARK = "◷";
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  /** What a stage adds to an item. */
  enum Kind {
    WEAPON, TOOL, ARMOR, RANGED, DURABLE, NONE
  }

  public Heirloom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, String.valueOf(byLevel(getConfig().stagesByLevel, level)), 1);
    statLore(v, Format.f(getConfig().saveCostSeconds, 0), 2);
  }

  static Kind kind(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || item.maxDamage() <= 0) {
      return Kind.NONE;
    }
    String path = item.type().path().toLowerCase(Locale.ROOT);
    if (path.equals("elytra") || path.equals("shield")) {
      return Kind.DURABLE;
    }
    if (path.endsWith("_sword") || path.equals("mace") || path.equals("trident")) {
      return Kind.WEAPON;
    }
    if (path.endsWith("_pickaxe") || path.endsWith("_axe") || path.endsWith("_shovel") || path.endsWith("_hoe")) {
      return Kind.TOOL;
    }
    if (path.equals("bow") || path.equals("crossbow")) {
      return Kind.RANGED;
    }
    return Armor.is(item) ? Kind.ARMOR : Kind.NONE;
  }

  /** The stage {@code item} has reached; 0 for an item that never aged. */
  public static int stage(@Nullable ItemRef item) {
    Integer stage = item == null || item.isEmpty() ? null : item.data().get(STAGE);
    return stage == null ? 0 : Math.max(0, stage);
  }

  private boolean ages(PlayerRef player, ItemRef item) {
    return kind(item) != Kind.NONE && Forging.craftedBy(item, player) && !BorrowedMakings.bound(item);
  }

  /** Crafted gear takes the maker mark before it is taken, so the result in the slot already carries it. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (!e.repair() && kind(result) != Kind.NONE && Forging.crafter(result) == null && getActiveLevel(e.player()) > 0) {
      ItemRef marked = result.copy();
      Forging.stamp(marked, e.player());
      e.setResult(marked);
    }
  }

  /** A smithing upgrade makes the piece the smith's own. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareResultEvent e) {
    ItemRef result = e.result();
    if (e.kind() == InventoryKind.SMITHING && kind(result) != Kind.NONE && !Forging.craftedBy(result, e.player())
        && getActiveLevel(e.player()) > 0) {
      ItemRef marked = result.copy();
      Forging.stamp(marked, e.player());
      e.setResult(marked);
    }
  }

  /** HIGH, before the break forgets who placed the block. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || XpProvenance.wasPlaced(e.block()) || Mutations.farmed(e.block())) {
      return;
    }
    ItemRef held = player.inventory().mainHand();
    Kind kind = kind(held);
    if (kind == Kind.TOOL || kind == Kind.WEAPON) {
      count(player, held, player.inventory()::setMainHand);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void use(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    if (e.damager() instanceof PlayerRef attacker && victim != attacker && !Mutations.farmed(attacker, victim)) {
      ItemRef held = attacker.inventory().mainHand();
      Kind kind = kind(held);
      if (kind == Kind.WEAPON || kind == Kind.TOOL) {
        count(attacker, held, attacker.inventory()::setMainHand);
      }
    } else if (e.damager() instanceof ProjectileRef shot && shot.shooter() instanceof PlayerRef shooter
        && victim != shooter && !Mutations.farmed(shooter, victim)) {
      for (Hand hand : Hand.values()) {
        ItemRef held = shooter.inventory().hand(hand);
        if (kind(held) == Kind.RANGED) {
          count(shooter, held, (ItemRef aged) -> shooter.inventory().setHand(hand, aged));
          break;
        }
      }
    }
    if (victim instanceof PlayerRef wearer && attacker(e) instanceof LivingRef source && source != wearer
        && !Mutations.farmed(wearer, source)) {
      absorbed(wearer, e.blockedDamage() > 0D);
    }
  }

  private static @Nullable EntityRef attacker(EntityDamageByEntityEvent e) {
    return e.damager() instanceof ProjectileRef shot ? shot.shooter() : e.damager();
  }

  private void absorbed(PlayerRef wearer, boolean blocked) {
    for (EquipmentSlot slot : WORN) {
      ItemRef piece = wearer.inventory().armor(slot);
      if (kind(piece) != Kind.NONE) {
        count(wearer, piece, (ItemRef aged) -> wearer.inventory().setArmor(slot, aged));
      }
    }
    if (!blocked) {
      return;
    }
    for (Hand hand : Hand.values()) {
      ItemRef held = wearer.inventory().hand(hand);
      if (kind(held) == Kind.DURABLE && !"elytra".equals(held.type().path())) {
        count(wearer, held, (ItemRef aged) -> wearer.inventory().setHand(hand, aged));
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !player.isGliding()) {
      return;
    }
    ItemRef chest = player.inventory().armor(EquipmentSlot.CHEST);
    if (kind(chest) == Kind.DURABLE) {
      count(player, chest, (ItemRef aged) -> player.inventory().setArmor(EquipmentSlot.CHEST, aged));
    }
  }

  /** One counted second of use, at most one per item per gap; a new stage rewrites the item's bonus. */
  void count(PlayerRef player, ItemRef item, Consumer<ItemRef> put) {
    int level = getActiveLevel(player);
    if (level <= 0 || !ages(player, item)) {
      return;
    }
    Config config = getConfig();
    long tick = AdaptApi.clock().tick();
    Long last = item.data().get(COUNTED);
    if (last != null && last <= tick && tick - last < config.countGapTicks) {
      return;
    }
    Integer used = item.data().get(USE);
    int use = (used == null ? 0 : used) + 1;
    item.data().set(COUNTED, tick);
    item.data().set(USE, use);
    int had = stage(item);
    int stage = Math.min(byLevel(config.stagesByLevel, level), use / Math.max(1, config.secondsPerStage));
    if (stage > had) {
      applyStage(player, item, had, stage);
    }
    put.accept(item);
    if (stage > had) {
      addStat(player, "chronos.heirloom.stages", stage - had);
      stageFx(player, stage);
    }
  }

  private void applyStage(PlayerRef player, ItemRef item, int had, int stage) {
    Config config = getConfig();
    item.data().set(STAGE, stage);
    switch (kind(item)) {
      case WEAPON -> item.setAttributeModifier(Attributes.ATTACK_DAMAGE,
          new AttributeMod(MODIFIER, config.attackPerStage * stage, AttributeOperation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
      case TOOL -> {
        if (player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
          item.setAttributeModifier(Attributes.BLOCK_BREAK_SPEED, new AttributeMod(MODIFIER, config.miningPerStage * stage,
              AttributeOperation.ADD_MULTIPLIED_BASE), EquipmentSlotGroup.MAINHAND);
        }
      }
      case ARMOR -> item.setAttributeModifier(Attributes.ARMOR_TOUGHNESS,
          new AttributeMod(MODIFIER, config.toughnessPerStage * stage, AttributeOperation.ADD_VALUE), EquipmentSlotGroup.ARMOR);
      case DURABLE -> MaxDurability.set(item, MaxDurability.of(item)
          + (int) Math.round(Forging.baseDurability(item) * config.durabilityPerStage * (stage - had)));
      default -> {
      }
    }
    List<String> lore = new ArrayList<>(item.lore());
    lore.removeIf((String line) -> line.contains(MARK));
    lore.add(TextFormat.GOLD + MARK.repeat(stage));
    item.setLore(lore);
  }

  /** Where the tool lacks the mining speed attribute, digging with a staged tool gives Haste instead. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().mainHand();
    int stage = stage(held);
    if (e.isCancelled() || stage <= 0 || kind(held) != Kind.TOOL || player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      return;
    }
    int amplifier = (int) Math.round(stage * getConfig().miningPerStage / getConfig().hastePerLevel) - 1;
    if (amplifier >= 0) {
      player.addEffect(EffectInstance.of(HASTE, getConfig().hasteTicks, amplifier).withParticles(false));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    int stage = stage(e.bow());
    if (!e.isCancelled() && stage > 0 && kind(e.bow()) == Kind.RANGED && e.projectile() != null) {
      e.projectile().data().set(ARROW_BONUS, stage * getConfig().arrowPerStage);
    }
  }

  /** Arrows from an aged bow hit harder; against players every stage bonus counts at the configured share. */
  @Handle(priority = EventPriority.HIGH)
  public void bonus(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    boolean player = e.entity() instanceof PlayerRef;
    double share = player ? getConfig().playerAttackShare : 1D;
    Double arrow = e.damager() == null ? null : e.damager().data().get(ARROW_BONUS);
    if (arrow != null && arrow > 0D) {
      e.setDamage(e.damage() * (1D + arrow * share));
      return;
    }
    if (player && e.damager() instanceof PlayerRef attacker) {
      ItemRef held = attacker.inventory().mainHand();
      int stage = stage(held);
      if (stage > 0 && kind(held) == Kind.WEAPON) {
        e.setDamage(Math.max(0D, e.damage() - getConfig().attackPerStage * stage * (1D - share)));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    int max = item.maxDamage();
    if (e.isCancelled() || max <= 0 || item.isUnbreakable() || item.damage() + e.damage() < max
        || getActiveLevel(player) <= 0 || !ages(player, item)) {
      return;
    }
    Long saved = item.data().get(SAVED);
    long now = AdaptApi.clock().millis();
    if (saved != null && saved <= now && now - saved < getConfig().saveGapMillis) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    Consumer<ItemRef> put = slot(player, e.item());
    if (put == null || !ChronoTimeBottle.spendCarried(player, getConfig().saveCostSeconds)) {
      return Outcome.MISSED;
    }
    ItemRef item = e.item();
    int max = item.maxDamage();
    int left = Math.max(1, (int) Math.ceil(max * getConfig().saveDurability));
    item.setDamage(Math.min(item.damage(), max - left));
    item.data().set(SAVED, AdaptApi.clock().millis());
    e.setDamage(0);
    put.accept(item);
    HudStatus.cooldown(player, this, getConfig().saveGapMillis);
    addStat(player, "chronos.heirloom.saves", 1);
    saveFx(player);
    return Outcome.QUIET;
  }

  /** The writer for the hand or armor slot holding {@code item}; null when the player no longer holds it. */
  private static @Nullable Consumer<ItemRef> slot(PlayerRef player, ItemRef item) {
    for (Hand hand : Hand.values()) {
      if (item.isSimilar(player.inventory().hand(hand))) {
        return (ItemRef saved) -> player.inventory().setHand(hand, saved);
      }
    }
    for (EquipmentSlot slot : WORN) {
      if (item.isSimilar(player.inventory().armor(slot))) {
        return (ItemRef saved) -> player.inventory().setArmor(slot, saved);
      }
    }
    return null;
  }

  /** The new stage glints amber across the held item with a low resonance. */
  private void stageFx(PlayerRef player, int stage) {
    Loc at = FxAnchors.hand(player, Hand.MAIN_HAND);
    cue(at, new FxCue(CUE, FxArgs.builder().number("stage", stage).build()), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter cueFx) -> cueFx
            .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), 4 + stage, 0D, 0.05D, 0D, 0.12D, 0D)
            .particle(Particles.dust(SkillMaterial.CRAFTING_SPARK, 0.4F), 2, 0D, 0.1D, 0D, 0.06D, 0D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.35F, 1.2F));
    ChronosCues.packCard(this, at, player, PackLook.HOUR_DIAL, SkillMaterial.CHRONOS_BRASS, 0.25D, Quat.IDENTITY, 10);
  }

  /** The rewind that saves a breaking piece: sand runs back into it with the same resonance, lower. */
  private void saveFx(PlayerRef player) {
    Loc at = FxAnchors.hand(player, Hand.MAIN_HAND);
    cue(at, new FxCue(CUE, FxArgs.builder().number("stage", 0D).flag("save", true).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
            .particle(ChronosCues.fallingSand(), 5, 0D, 0.2D, 0D, 0.1D, 0D)
            .particle(Particles.dust(SkillMaterial.CRAFTING_WARM_IRON, 0.5F), 3, 0D, 0.05D, 0D, 0.08D, 0D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.5F, 0.8F));
  }

  @ConfigDescription("Gear you crafted or upgraded ages with real use, gaining stats each stage, and rewinds instead of breaking for stored time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Counted seconds of use one stage takes.", impact = "Lower values age gear faster.")
    int secondsPerStage = 3600;
    @ConfigDoc(value = "Least ticks between two counted uses of one item.", impact = "Lower values let busy use age gear faster.")
    long countGapTicks = 20L;
    @ConfigDoc(value = "Most stages an item reaches at levels 1, 2 and 3.", impact = "Higher values let gear grow further.")
    int[] stagesByLevel = {3, 4, 5};
    @ConfigDoc(value = "Attack damage a weapon gains per stage.", impact = "Higher values make aged weapons hit harder.")
    double attackPerStage = 0.5D;
    @ConfigDoc(value = "Mining speed a tool gains per stage, as a share of the base.", impact = "Higher values make aged tools dig faster.")
    double miningPerStage = 0.1D;
    @ConfigDoc(value = "Mining speed one Haste level stands for where the mining speed attribute is missing.", impact = "Lower values give more Haste per stage on old versions.")
    double hastePerLevel = 0.2D;
    @ConfigDoc(value = "Ticks the Haste fallback lasts after each dig.", impact = "Higher values keep the fallback up between blocks.")
    int hasteTicks = 40;
    @ConfigDoc(value = "Armor toughness an armor piece gains per stage.", impact = "Higher values make aged armor tougher.")
    double toughnessPerStage = 0.5D;
    @ConfigDoc(value = "Arrow damage a bow or crossbow adds per stage, as a share.", impact = "Higher values make aged bows hit harder.")
    double arrowPerStage = 0.05D;
    @ConfigDoc(value = "Durability an elytra or shield gains per stage, as a share of its base.", impact = "Higher values make aged elytras and shields last longer.")
    double durabilityPerStage = 0.1D;
    @ConfigDoc(value = "Share of the damage bonus that counts against players.", impact = "Higher values make aged gear stronger in PvP.")
    double playerAttackShare = 0.5D;
    @ConfigDoc(value = "Share of durability a saved item is rewound to.", impact = "Higher values leave saved gear in better shape.")
    double saveDurability = 0.1D;
    @ConfigDoc(value = "Stored bottle seconds one save costs.", impact = "Lower values make saves cheaper.")
    double saveCostSeconds = 30D;
    @ConfigDoc(value = "Least milliseconds between two saves of one item.", impact = "Lower values let an item be saved more often.")
    long saveGapMillis = 60_000L;
  }
}
