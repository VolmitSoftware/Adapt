package art.arcane.adapt.content.mutation.pairs.crafting;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.discovery.PairFinds;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.event.block.BlockReceiveGameEvent;
import art.arcane.adapt.platform.event.entity.EndermanAttackPlayerEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Crafting leading Discovery, third ability: at the smithing table Grand Artisan sets a relic found in a structure into
 * gear you crafted, and the piece carries that relic's power while you wear it.
 */
public final class RelicSettings extends PairAbility<RelicSettings.Config> {
  static final Id RECIPE = Id.adapt("crafting-relic-settings");
  static final DataKey<String> RELIC = DataKey.adapt("relic_setting", DataCodecs.STRING);
  static final DataKey<Boolean> FOUND = DataKey.adapt("found_template", DataCodecs.BOOLEAN);
  private static final DataKey<String> LORE = DataKey.adapt("relic_setting_lore", DataCodecs.STRING);
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final Id DARKNESS = Id.minecraft("darkness");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final Id CONDUIT_POWER = Id.minecraft("conduit_power");
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final Id WARDEN = Id.minecraft("warden");
  /** Hotbar and storage; the slots past them repeat the armor and off hand on some platforms. */
  private static final int STORAGE_SLOTS = 36;
  private static final Set<Id> SHULKER = Set.of(Id.minecraft("shulker"), Id.minecraft("shulker_bullet"));

  /** The six relics, the item each is and the armor slot it sets into; null takes any armor piece. */
  enum Relic {
    ECHO_SHARD("echo_shard", EquipmentSlot.HEAD, false, SkillMaterial.DISCOVERY_GLINT),
    HEART_OF_THE_SEA("heart_of_the_sea", EquipmentSlot.CHEST, false, SkillMaterial.SEABORNE.primary()),
    HEAVY_CORE("heavy_core", EquipmentSlot.FEET, false, SkillMaterial.CRAFTING_COLD_IRON),
    DRAGON_HEAD("dragon_head", EquipmentSlot.HEAD, false, SkillMaterial.RIFT.primary()),
    SILENCE("silence_armor_trim_smithing_template", EquipmentSlot.LEGS, true, SkillMaterial.STEALTH.secondary()),
    EYE("eye_armor_trim_smithing_template", null, true, SkillMaterial.DISCOVERY_BRASS);

    final Id item;
    final @Nullable EquipmentSlot slot;
    final boolean template;
    final Rgb color;

    Relic(String item, @Nullable EquipmentSlot slot, boolean template, Rgb color) {
      this.item = Id.minecraft(item);
      this.slot = slot;
      this.template = template;
      this.color = color;
    }

    String key() {
      return name().toLowerCase(java.util.Locale.ROOT);
    }

    static @Nullable Relic of(@Nullable ItemRef item) {
      for (Relic relic : values()) {
        if (item != null && !item.isEmpty() && relic.item.equals(item.type())) {
          return relic;
        }
      }
      return null;
    }

    static @Nullable Relic read(@Nullable String key) {
      for (Relic relic : values()) {
        if (relic.key().equals(key)) {
          return relic;
        }
      }
      return null;
    }
  }

  /** Per player: the relic their last smithing preview set, to tell a setting from a plain reforge when it is taken. */
  private final Map<UUID, Relic> previewed = playerState();
  /** Per player: when each relic's trait last showed its mark, so a held trait does not mark every event. */
  private final Map<UUID, Map<Relic, Long>> marked = playerState();
  /** Players this ability gave Conduit Power, so it can be taken back when they dry off or unequip. */
  private final Set<UUID> conduits = ConcurrentHashMap.newKeySet();
  /** Suspicious blocks brushed out in the last moment, so the template they drop is stamped found. */
  private final Queue<Brush> brushes = new ConcurrentLinkedQueue<>();
  private final List<Subscription> hooks = new ArrayList<>();

  public RelicSettings(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("heart_of_the_sea"));
    requires(GrandArtisan.ID);
    setInterval(1000L);
    GrandArtisan.addTemplate(getId(), this::setting);
    registerRecipe(RecipeSpec.smithing(RECIPE, new Ingredient.AnyOf(tableRelics()), new Ingredient.AnyOf(armor()),
        new Ingredient.AnyOf(EtchedReforge.materials()),
        AdaptApi.platform().host().items().create(Id.minecraft("heart_of_the_sea"), 1)));
  }

  /** The relics that are no smithing template: the table takes them as one only because a recipe names them. */
  private static Set<Id> tableRelics() {
    Set<Id> relics = new LinkedHashSet<>();
    for (Relic relic : Relic.values()) {
      if (!relic.template && EtchedReforge.known(relic.item)) {
        relics.add(relic.item);
      }
    }
    return relics;
  }

  private static Set<Id> armor() {
    Set<Id> armor = EtchedReforge.gear();
    armor.removeIf((Id id) -> !id.path().matches(".*_(helmet|chestplate|leggings|boots)"));
    return armor;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().settingsByLevel, level)), 1);
    statLore(v, Format.pc(1D - getConfig().detectionScale, 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    hooks.add(GrandArtisan.onReforge(this::reforged));
    hooks.add(StealthCore.contributeDetection(getId(),
        (PlayerRef player, MobRef mob) -> acts(player, Relic.SILENCE) ? getConfig().detectionScale : 1D));
  }

  @Override
  public void unregister() {
    hooks.forEach(Subscription::cancel);
    hooks.clear();
    for (UUID id : conduits) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player != null) {
        player.removeEffect(CONDUIT_POWER);
      }
    }
    conduits.clear();
    brushes.clear();
    previewed.clear();
    marked.clear();
    super.unregister();
  }

  /** Grand Artisan's template slot: the piece with the relic set, or null when this setting is not allowed. */
  @Nullable ItemRef setting(PlayerRef player, ItemRef template, ItemRef base, ItemRef addition) {
    int level = getActiveLevel(player);
    Relic relic = Relic.of(template);
    EquipmentSlot slot = Armor.slotOf(base);
    if (level <= 0 || relic == null || slot == null || !getConfig().relics.contains(relic.key())
        || (relic.template && !Boolean.TRUE.equals(template.data().get(FOUND)))
        || (relic.slot != null && relic.slot != slot) || !Forging.craftedBy(base, player)
        || base.data().get(RELIC) != null || !GrandArtisan.reforgeMaterial(base.type(), addition.type())
        || setCount(player) >= byLevel(getConfig().settingsByLevel, level)) {
      return null;
    }
    ItemRef set = base.copyWithAmount(1);
    set.data().set(RELIC, relic.key());
    SwordBladeLore.replace(set, LORE, null, TextFormat.AQUA + Text.key(PairMessages.signatureKey(getSlot()) + ".set")
        .with("relic", Text.key(PairMessages.signatureKey(getSlot()) + "." + relic.key()).resolve()).resolve());
    previewed.put(player.uuid(), relic);
    return set;
  }

  /**
   * A new smithing preview forgets the last one, so a later plain reforge does not play the setting, and drops what the
   * recipe alone would make before Grand Artisan offers the set piece.
   */
  @Handle(priority = EventPriority.LOW)
  public void on(PrepareResultEvent e) {
    if (e.kind() != InventoryKind.SMITHING) {
      return;
    }
    previewed.remove(e.player().uuid());
    Relic relic = e.inputs().isEmpty() ? null : Relic.of(e.inputs().getFirst());
    if (relic != null && !relic.template && e.result() != null) {
      e.setResult(AdaptApi.platform().host().items().empty());
    }
  }

  private void reforged(PlayerRef player, ItemRef taken) {
    Relic relic = previewed.remove(player.uuid());
    if (relic != null && relic.key().equals(taken.data().get(RELIC))) {
      fire(player, null, player.location(), false, relic);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Relic relic = context(Relic.class);
    if (relic == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc at = FxAnchors.hand(player, Hand.MAIN_HAND);
    FxArgs args = FxArgs.builder().text("kind", "set").color("relic", relic.color).build();
    cue(at, new FxCue(CraftingPairCues.RELIC_SETTINGS, args), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.dustBurst(relic.color, getConfig().fallbackSpecks, 0.2D, 0.7F)
            .chord(Id.minecraft("block.smithing_table.use"), 0.7F, 1F, Id.minecraft("block.amethyst_block.chime"), 0.6F, 1.1F));
    return Outcome.INSTANT;
  }

  /** Relics set in pieces the player crafted, worn or carried in the hotbar and storage. */
  int setCount(PlayerRef player) {
    int count = 0;
    for (EquipmentSlot slot : WORN) {
      count += holds(player, player.inventory().armor(slot)) ? 1 : 0;
    }
    for (int index = 0; index < Math.min(STORAGE_SLOTS, player.inventory().size()); index++) {
      count += holds(player, player.inventory().item(index)) ? 1 : 0;
    }
    return count;
  }

  private static boolean holds(PlayerRef player, @Nullable ItemRef item) {
    return Forging.craftedBy(item, player) && Relic.read(item.data().get(RELIC)) != null;
  }

  /** The relics acting for the player: set in pieces they crafted and wear, head to feet, up to their level's count. */
  Set<Relic> active(PlayerRef player) {
    Set<Relic> acting = EnumSet.noneOf(Relic.class);
    int level = getActiveLevel(player);
    if (level <= 0) {
      return acting;
    }
    int allowed = byLevel(getConfig().settingsByLevel, level);
    int counted = 0;
    for (EquipmentSlot slot : WORN) {
      ItemRef piece = player.inventory().armor(slot);
      Relic relic = Forging.craftedBy(piece, player) ? Relic.read(piece.data().get(RELIC)) : null;
      if (relic != null && (relic.slot == null || relic.slot == slot) && counted++ < allowed) {
        acting.add(relic);
      }
    }
    return acting;
  }

  boolean acts(PlayerRef player, Relic relic) {
    return isRuntimeRegistered() && getConfig().relics.contains(relic.key()) && active(player).contains(relic);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerLootGenerateEvent e) {
    ListIterator<ItemRef> loot = e.loot().listIterator();
    while (loot.hasNext()) {
      ItemRef item = loot.next();
      if (template(item)) {
        loot.set(found(item));
      }
    }
  }

  /**
   * A suspicious block brushed out: its find is stamped found. Platforms drop the find either just before or just
   * after this event, so a fresh unthrown drop already there is stamped now and the spot is kept for one that follows.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBrushEvent e) {
    if (e.isCancelled() || !PairFinds.finishesBrush(e)) {
      return;
    }
    Loc at = e.block().center();
    long now = AdaptApi.clock().millis();
    brushes.removeIf((Brush brush) -> brush.until() < now);
    brushes.add(new Brush(at, now + getConfig().brushWindowMillis));
    double reach = getConfig().brushReach;
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), reach, reach, reach),
        (EntityRef candidate) -> candidate instanceof ItemEntityRef)) {
      ItemEntityRef drop = (ItemEntityRef) entity;
      if (drop.ticksLived() <= 1 && drop.thrower() == null && template(drop.item())) {
        drop.setItem(found(drop.item()));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ItemSpawnEvent e) {
    ItemEntityRef drop = e.item();
    if (e.isCancelled() || brushes.isEmpty() || drop.thrower() != null || !template(drop.item())) {
      return;
    }
    long now = AdaptApi.clock().millis();
    double reach = getConfig().brushReach;
    for (Brush brush : brushes) {
      if (brush.until() >= now && brush.at().sameWorld(e.location())
          && brush.at().distanceSquared(e.location()) <= reach * reach) {
        drop.setItem(found(drop.item()));
        return;
      }
    }
  }

  private static boolean template(@Nullable ItemRef item) {
    Relic relic = Relic.of(item);
    return relic != null && relic.template && !Boolean.TRUE.equals(item.data().get(FOUND));
  }

  private static ItemRef found(ItemRef item) {
    ItemRef found = item.copy();
    found.data().set(FOUND, true);
    return found;
  }

  /** A suspicious block brushed out at {@code at}, whose find may still spawn until {@code until}. */
  private record Brush(Loc at, long until) {
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockReceiveGameEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef player && acts(player, Relic.ECHO_SHARD)) {
      e.setCancelled(true);
      mark(player, Relic.ECHO_SHARD);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef player) || !(e.entity() instanceof MobRef mob)) {
      return;
    }
    boolean provoked = e.reason() == EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY;
    if (WARDEN.equals(mob.type()) && !provoked && acts(player, Relic.ECHO_SHARD)) {
      e.setCancelled(true);
      mark(player, Relic.ECHO_SHARD);
    } else if (e.reason() == EntityTargetEvent.Reason.CLOSEST_PLAYER && acts(player, Relic.SILENCE)
        && beyondHalfSight(player, mob)) {
      e.setCancelled(true);
      mark(player, Relic.SILENCE);
    }
  }

  private boolean beyondHalfSight(PlayerRef player, MobRef mob) {
    if (!mob.hasAttribute(Attributes.FOLLOW_RANGE) || !mob.location().sameWorld(player.location())) {
      return false;
    }
    double reach = mob.attributeValue(Attributes.FOLLOW_RANGE) * getConfig().detectionScale;
    return mob.location().distanceSquared(player.location()) > reach * reach;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityPotionEffectEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player)
        || (e.action() != EntityPotionEffectEvent.Action.ADDED && e.action() != EntityPotionEffectEvent.Action.CHANGED)) {
      return;
    }
    if (DARKNESS.equals(e.modifiedType()) && acts(player, Relic.ECHO_SHARD)) {
      e.setCancelled(true);
      mark(player, Relic.ECHO_SHARD);
    } else if (LEVITATION.equals(e.modifiedType()) && e.cause() == EntityPotionEffectEvent.Cause.ATTACK
        && fromShulker(e.source()) && acts(player, Relic.DRAGON_HEAD)) {
      e.setCancelled(true);
      mark(player, Relic.DRAGON_HEAD);
    }
  }

  private static boolean fromShulker(@Nullable EntityRef source) {
    return source == null || SHULKER.contains(source.type());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EndermanAttackPlayerEvent e) {
    if (!e.isCancelled() && acts(e.player(), Relic.DRAGON_HEAD)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef player && acts(player, Relic.HEAVY_CORE)) {
      e.setCancelled(true);
      mark(player, Relic.HEAVY_CORE);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!e.isCancelled() && ENDER_PEARL.equals(e.damageType()) && e.entity() instanceof PlayerRef player
        && acts(player, Relic.EYE)) {
      e.setCancelled(true);
      mark(player, Relic.EYE);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    if (!e.isCancelled() && ENDER_PEARL.equals(e.projectile().type()) && e.projectile().shooter() instanceof PlayerRef player
        && acts(player, Relic.EYE)) {
      AdaptApi.scheduler().runEntity(player, () -> player.setCooldown(ENDER_PEARL, 0), 1L);
    }
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> tide(player));
      }
    }
    for (UUID id : List.copyOf(conduits)) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player == null || !player.isOnline()) {
        conduits.remove(id);
      }
    }
  }

  /** Keeps Conduit Power on a wet player wearing the Heart of the Sea, and takes it back once they are not. */
  void tide(PlayerRef player) {
    if (acts(player, Relic.HEART_OF_THE_SEA) && SeaborneWet.isWet(player)) {
      EffectInstance held = player.effect(CONDUIT_POWER);
      if (held == null || (!held.isInfinite() && held.durationTicks() < getConfig().conduitRenewTicks)) {
        player.addEffect(EffectInstance.of(CONDUIT_POWER, getConfig().conduitTicks, 0).withParticles(false));
        conduits.add(player.uuid());
        mark(player, Relic.HEART_OF_THE_SEA);
      }
    } else if (conduits.remove(player.uuid())) {
      EffectInstance held = player.effect(CONDUIT_POWER);
      if (held != null && !held.isInfinite() && held.durationTicks() <= getConfig().conduitTicks) {
        player.removeEffect(CONDUIT_POWER);
      }
    }
  }

  /** A faint mote of the relic's colour off its piece when its trait acts, at most once per spacing. */
  private void mark(PlayerRef player, Relic relic) {
    long now = AdaptApi.clock().millis();
    Map<Relic, Long> shown = marked.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    Long last = shown.get(relic);
    if (last != null && now - last < getConfig().markSpacingMillis) {
      return;
    }
    shown.put(relic, now);
    EquipmentSlot slot = relic.slot == null ? EquipmentSlot.CHEST : relic.slot;
    Loc at = player.location().add(0D, height(slot), 0D);
    FxArgs args = FxArgs.builder().text("kind", "act").color("relic", relic.color).build();
    cue(at, new FxCue(CraftingPairCues.RELIC_SETTINGS, args), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.dustBurst(relic.color, 2, 0.15D, 0.5F));
  }

  private static double height(EquipmentSlot slot) {
    return switch (slot) {
      case HEAD -> 1.65D;
      case LEGS -> 0.75D;
      case FEET -> 0.2D;
      default -> 1.2D;
    };
  }

  @ConfigDescription("Relics found in structures set into gear you crafted at the smithing table, each giving that piece a power while worn.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Relics that can be set: echo_shard, heart_of_the_sea, heavy_core, dragon_head, silence and eye.", impact = "Relics left out are refused at the table and their set pieces stop acting.")
    List<String> relics = new ArrayList<>(List.of("echo_shard", "heart_of_the_sea", "heavy_core", "dragon_head", "silence", "eye"));
    @ConfigDoc(value = "Set relics that act at levels 1, 2 and 3, counting pieces you crafted, worn or carried, at the table.", impact = "Higher values allow more relics at once.")
    int[] settingsByLevel = {1, 2, 4};
    @ConfigDoc(value = "Share of a hostile mob's sight range at which it notices a player wearing a Silence setting.", impact = "Lower values let the wearer pass closer unseen.")
    double detectionScale = 0.5D;
    @ConfigDoc(value = "Ticks of Conduit Power one renewal gives a wet player wearing a Heart of the Sea setting.", impact = "Higher values keep the effect longer after drying off.")
    int conduitTicks = 60;
    @ConfigDoc(value = "Ticks left on Conduit Power under which it is renewed.", impact = "Higher values renew earlier.")
    int conduitRenewTicks = 30;
    @ConfigDoc(value = "Shortest time between two marks of one relic's trait acting, in milliseconds.", impact = "Higher values draw the mark less often.")
    long markSpacingMillis = 2000L;
    @ConfigDoc(value = "Dust specks in the plain-client setting effect.", impact = "Higher values draw more specks.")
    int fallbackSpecks = 6;
    @ConfigDoc(value = "Milliseconds after a brush finishes in which a trim template dropped beside it counts as found.", impact = "Higher values catch slower drops; keep it short so copies dropped nearby are not stamped.")
    long brushWindowMillis = 500L;
    @ConfigDoc(value = "Blocks from a brushed block's centre within which its dropped find is stamped found.", impact = "Higher values catch finds that bounce further.")
    double brushReach = 1.5D;
  }
}
