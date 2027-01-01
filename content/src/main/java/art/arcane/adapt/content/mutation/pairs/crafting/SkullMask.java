package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityEquipmentChangedEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Stealth, third ability: a mob head crafted into a helmet at any crafting grid. Wearing that helmet,
 * mobs of the head's family ignore you until you strike one or come close, and from the top level every other hostile
 * notices you from half as far.
 */
public final class SkullMask extends PairAbility<SkullMask.Config> {
  static final Id RECIPE = Id.adapt("crafting-skull-mask");
  static final DataKey<String> HEAD = DataKey.adapt("skull_mask_head", DataCodecs.STRING);
  static final DataKey<UUID> MASKED_BY = DataKey.adapt("skull_masked_by", DataCodecs.UUID_STRING);
  private static final DataKey<String> LORE = DataKey.adapt("skull_mask_lore", DataCodecs.STRING);
  private static final Set<Id> HEADS = Set.of(Id.minecraft("zombie_head"), Id.minecraft("skeleton_skull"),
      Id.minecraft("creeper_head"), Id.minecraft("wither_skeleton_skull"), Id.minecraft("piglin_head"),
      Id.minecraft("dragon_head"));
  private static final Map<String, String> VOICES = Map.of("zombie_head", "entity.zombie.ambient",
      "skeleton_skull", "entity.skeleton.ambient", "creeper_head", "entity.creeper.hurt",
      "wither_skeleton_skull", "entity.wither_skeleton.ambient", "piglin_head", "entity.piglin.ambient",
      "dragon_head", "entity.enderman.ambient");
  private static final double DEFAULT_FOLLOW = 16D;

  private final Map<UUID, Map<UUID, Long>> struck = new ConcurrentHashMap<>();
  private final List<Subscription> hooks = new ArrayList<>();

  public SkullMask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("zombie_head"));
    requires(StealthCore.ID);
    ItemRef shown = AdaptApi.platform().host().items().create(Id.minecraft("iron_helmet"), 1);
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(new Ingredient.AnyOf(ItemVariants.present(ItemVariants.HELMETS)),
        new Ingredient.AnyOf(HEADS)), shown));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
    statLore(v, onOff(level >= getConfig().halfRangeFromLevel), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    hooks.add(StealthCore.contributeDetection(getId(), (PlayerRef player, MobRef mob) ->
        halvesFor(player, mob) ? getConfig().halfRangeScale : 1D));
  }

  @Override
  public void unregister() {
    hooks.forEach(Subscription::cancel);
    hooks.clear();
    struck.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemCraftEvent e) {
    if (!RECIPE.equals(e.recipeKey())) {
      return;
    }
    ItemRef mask = getActiveLevel(e.player()) > 0 ? mask(e.player(), e.matrix()) : null;
    e.setResult(mask == null ? AdaptApi.platform().host().items().empty() : mask);
  }

  @Handle(priority = EventPriority.HIGHEST)
  @ReceiveCancelledEvents
  public void on(CraftItemEvent e) {
    if (!RECIPE.equals(e.recipeKey())) {
      return;
    }
    PlayerRef player = e.player();
    ItemRef mask = getActiveLevel(player) > 0 ? mask(player, e.matrix()) : null;
    if (mask == null) {
      e.setCancelled(true);
      return;
    }
    e.setCancelled(false);
    if (!fire(player, null, player.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    CraftItemEvent craft = context(CraftItemEvent.class);
    EntityEquipmentChangedEvent worn = context(EntityEquipmentChangedEvent.class);
    PlayerRef player = use.player();
    if (craft != null) {
      ItemRef mask = mask(player, craft.matrix());
      if (mask == null) {
        return Outcome.MISSED;
      }
      craft.setCurrentItem(mask);
      play(player, "craft", mask.data().get(HEAD));
      return Outcome.QUIET;
    }
    String head = worn == null ? null : headOf(player, worn.changes().get(EquipmentSlot.HEAD).newItem());
    if (head == null) {
      return Outcome.MISSED;
    }
    play(player, "equip", head);
    return Outcome.QUIET;
  }

  /** The grid's one helmet with the grid's one head crafted into it, or null when the grid holds anything else. */
  private @Nullable ItemRef mask(PlayerRef crafter, List<ItemRef> matrix) {
    ItemRef helmet = null;
    ItemRef head = null;
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      if (HEADS.contains(cell.type()) && head == null) {
        head = cell;
      } else if (ItemVariants.HELMETS.contains(cell.type()) && helmet == null) {
        helmet = cell;
      } else {
        return null;
      }
    }
    if (helmet == null || head == null || helmet.amount() != 1 || head.amount() != 1
        || helmet.data().get(MASKED_BY) != null || !getConfig().families.containsKey(head.type().path())) {
      return null;
    }
    ItemRef mask = helmet.copyWithAmount(1);
    mask.data().set(HEAD, head.type().path());
    mask.data().set(MASKED_BY, crafter.uuid());
    ItemVariants.apply(mask, ItemVariants.SKULL_MASK);
    SwordBladeLore.replace(mask, LORE, null, TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot()) + ".mark")
        .with("head", head.type().path().replace('_', ' ')).resolve());
    return mask;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityEquipmentChangedEvent e) {
    if (e.entity() instanceof PlayerRef player && e.changes().containsKey(EquipmentSlot.HEAD)
        && getActiveLevel(player) > 0 && headOf(player, e.changes().get(EquipmentSlot.HEAD).newItem()) != null) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.isCancelled() || !(e.target() instanceof PlayerRef player) || !(e.entity() instanceof MobRef mob)
        || e.reason() == EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY || LoseTarget.seesThrough(mob)) {
      return;
    }
    int level = getActiveLevel(player);
    String head = level <= 0 ? null : headOf(player, player.inventory().armor(EquipmentSlot.HEAD));
    if (head == null || !ignores(player, mob, head, level, e.reason())) {
      return;
    }
    e.setCancelled(true);
    if (mob.target() != null && mob.target().uuid().equals(player.uuid())) {
      LoseTarget.dropOwned(mob);
    }
  }

  private boolean ignores(PlayerRef player, MobRef mob, String head, int level, EntityTargetEvent.Reason reason) {
    if (family(head).contains(mob.type().path())) {
      double notice = byLevel(getConfig().distanceByLevel, level);
      return !hit(player, mob) && (notice <= 0D || !mob.location().sameWorld(player.location())
          || mob.location().distanceSquared(player.location()) > notice * notice);
    }
    return reason == EntityTargetEvent.Reason.CLOSEST_PLAYER && halvesFor(player, mob) && beyondHalfSight(player, mob);
  }

  /** Every hostile outside the mask's family, from the level that halves their notice range. */
  private boolean halvesFor(PlayerRef player, MobRef mob) {
    int level = getActiveLevel(player);
    if (level < getConfig().halfRangeFromLevel || !hostile(mob)) {
      return false;
    }
    String head = headOf(player, player.inventory().armor(EquipmentSlot.HEAD));
    return head != null && !family(head).contains(mob.type().path());
  }

  private boolean beyondHalfSight(PlayerRef player, MobRef mob) {
    if (!mob.location().sameWorld(player.location())) {
      return false;
    }
    double follow = mob.hasAttribute(Attributes.FOLLOW_RANGE) ? mob.attributeValue(Attributes.FOLLOW_RANGE) : DEFAULT_FOLLOW;
    double reach = follow * getConfig().halfRangeScale;
    return mob.location().distanceSquared(player.location()) > reach * reach;
  }

  private static boolean hostile(MobRef mob) {
    return mob.tameOwner() == null && (mob.has(EntityTrait.MONSTER) || mob.has(EntityTrait.ENEMY));
  }

  /** Striking a creature of the mask's family ends the mask's hold on that creature for a while. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && e.entity() instanceof MobRef mob && getActiveLevel(player) > 0
        && !StealthCore.isQuietHit(player.uuid(), mob.uuid())) {
      long until = AdaptApi.clock().millis() + getConfig().struckMillis;
      Map<UUID, Long> mine = struck.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
      if (mine.size() >= getConfig().struckCap) {
        long now = AdaptApi.clock().millis();
        mine.values().removeIf((Long ends) -> ends <= now);
      }
      if (mine.size() < getConfig().struckCap) {
        mine.put(mob.uuid(), until);
      }
    }
  }

  private boolean hit(PlayerRef player, MobRef mob) {
    Map<UUID, Long> mine = struck.get(player.uuid());
    Long until = mine == null ? null : mine.get(mob.uuid());
    return until != null && until > AdaptApi.clock().millis();
  }

  /** The head family a worn mask of {@code player} hides them with, or null when {@code helmet} is no mask of theirs. */
  private @Nullable String headOf(PlayerRef player, @Nullable ItemRef helmet) {
    if (helmet == null || helmet.isEmpty() || !Armor.is(helmet) || !player.uuid().equals(helmet.data().get(MASKED_BY))) {
      return null;
    }
    String head = helmet.data().get(HEAD);
    return head != null && getConfig().families.containsKey(head) ? head : null;
  }

  private Set<String> family(String head) {
    return Set.copyOf(getConfig().families.getOrDefault(head, List.of()));
  }

  private void play(PlayerRef player, String kind, @Nullable String head) {
    String voice = VOICES.getOrDefault(head == null ? "" : head, "entity.zombie.ambient");
    Loc at = player.eyeLocation();
    cue(at, new FxCue(CraftingPairCues.SKULL_MASK, FxArgs.builder().text("kind", kind)
            .id("head", Id.minecraft(head == null ? "zombie_head" : head)).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.SMOKE, 3, 0D, 0.1D, 0D, 0.2D, 0.005D)
            .sound(Id.minecraft(voice), 0.35F, 0.6F));
  }

  @ConfigDescription("A mob head crafted into a helmet makes mobs of its family ignore you until you strike one or come close.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks within which a mob of the mask's family still notices you at levels 1, 2 and 3.", impact = "Lower values let you walk closer unnoticed.")
    double[] distanceByLevel = {6D, 3D, 0D};
    @ConfigDoc(value = "The first level at which every other hostile notices you from a shorter distance.", impact = "Lower values give the shorter notice range earlier.")
    int halfRangeFromLevel = 3;
    @ConfigDoc(value = "Share of a hostile's usual notice range that remains for it from that level on.", impact = "Lower values let you pass other hostiles at a greater distance.")
    double halfRangeScale = 0.5D;
    @ConfigDoc(value = "Milliseconds a mob you struck keeps seeing you through the mask.", impact = "Higher values keep struck mobs hostile longer.")
    long struckMillis = 60_000L;
    @ConfigDoc(value = "Most struck mobs remembered per player.", impact = "Higher values remember more mobs at a cost of memory.")
    int struckCap = 64;
    @ConfigDoc(value = "Mob kinds each head fools, by head item name.", impact = "Adding a kind lets that head hide you from it; a head missing here cannot be crafted into a mask.")
    Map<String, List<String>> families = defaults();

    private static Map<String, List<String>> defaults() {
      Map<String, List<String>> families = new LinkedHashMap<>();
      families.put("zombie_head", new ArrayList<>(List.of("zombie", "husk", "drowned", "zombie_villager")));
      families.put("skeleton_skull", new ArrayList<>(List.of("skeleton", "stray", "bogged")));
      families.put("creeper_head", new ArrayList<>(List.of("creeper")));
      families.put("wither_skeleton_skull", new ArrayList<>(List.of("wither_skeleton")));
      families.put("piglin_head", new ArrayList<>(List.of("piglin", "piglin_brute")));
      families.put("dragon_head", new ArrayList<>(List.of("enderman")));
      return families;
    }
  }
}
