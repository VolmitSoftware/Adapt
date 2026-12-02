package art.arcane.adapt.content.golem.item;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.api.content.GuideItem;
import java.util.EnumSet;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.GolemFit;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.item.ExactIngredient;
import art.arcane.adapt.api.item.ExactItemResolver;
import art.arcane.adapt.api.item.ItemArt;
import art.arcane.adapt.api.item.VanillaUse;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.GolemRunes;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.content.data.Json;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.TooltipPart;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.text.TextFormat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


public final class GolemItems {
  public static final String NAMESPACE = "golemancy";
  private static final Set<VanillaUse> GOLEM_USES = Set.of(VanillaUse.TRADE);
  private static final Set<VanillaUse> DORMANT_USES = Set.of(VanillaUse.USE, VanillaUse.PLACE, VanillaUse.TRADE);
  /** Golemancy's items for the item guard: traded freely, and a dormant golem may also be used and placed. */
  public static final CustomItem.Definition<CustomItem.Plain> ITEM = CustomItem.builder(Id.adapt("golemancy"), Id.minecraft("paper"))
      .recognisedBy((ItemRef item) -> kindOf(item).isPresent())
      .allowPerStack((ItemRef item) -> kindOf(item).orElse(null) == GolemItemKind.DORMANT_GOLEM ? DORMANT_USES : GOLEM_USES)
      .consumableBy(GolemItemGuard::isGolemancyRecipe)
      .claimsGestures((ItemRef item) -> kindOf(item).orElse(null) == GolemItemKind.CROOK)
      .build();

  private static final DataKey<String> KIND_KEY = DataKey.of(Id.of("adapt", "golem_item"), DataCodecs.STRING);
  private static final DataKey<String> DATA_KEY = DataKey.of(Id.of("adapt", "golem_item_data"), DataCodecs.STRING);
  private static final DataKey<String> CROOK_CHANNEL_KEY = DataKey.of(Id.of("adapt", "crook_channel"), DataCodecs.STRING);
  private static final String MODEL_ROOT = "golemancy";
  private static final String BLANK_RUNE_MODEL = "blank";
  private static final String FILLED_PIP = "◆";
  private static final String EMPTY_PIP = "◇";
  private static final ExactIngredientBook RECIPE_BOOK = new ExactIngredientBook();
  private static final RecipeCraftCounter CRAFT_COUNTER = new RecipeCraftCounter();
  private static final ExactItemResolver RESOLVER = new Resolver();
  private static final Id SNOW_BLOCK = Id.minecraft("snow_block");
  private static final Id IRON_BLOCK = Id.minecraft("iron_block");
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private static final Id FIREWORK_STAR = Id.minecraft("firework_star");
  private static final Rgb GRAY = Rgb.of(0x808080);
  private static final Rgb BLACK = Rgb.of(0x000000);
  private static final List<Id> COPPER_BLOCKS = List.of(
      Id.minecraft("copper_block"), Id.minecraft("exposed_copper"), Id.minecraft("weathered_copper"), Id.minecraft("oxidized_copper"));
  private static final List<Id> WAXED_COPPER_BLOCKS = List.of(
      Id.minecraft("waxed_copper_block"), Id.minecraft("waxed_exposed_copper"), Id.minecraft("waxed_weathered_copper"),
      Id.minecraft("waxed_oxidized_copper"));
  private static volatile ModelMaterials ownerBoundMaterials;
  private static final Map<Id, Registered> REGISTERED = registeredItems();

  private GolemItems() {
  }

  /**
   * The registered item of each Golemancy item but the dormant golem, which modded platforms make in place of a
   * marked vanilla stack; a dormant golem there is the statue block item of its body.
   */
  public static List<CustomItem.Definition<CustomItem.Plain>> items() {
    List<CustomItem.Definition<CustomItem.Plain>> items = new ArrayList<>(REGISTERED.size());
    for (Registered registered : REGISTERED.values()) {
      items.add(registered.item());
    }
    return List.copyOf(items);
  }

  public static ItemRef crook() {
    return build(new Spec(GolemItemKind.CROOK, baseMaterial(GolemItemKind.CROOK), GolemItemData.EMPTY,
        Text.key("adapt.golemancy.item.crook.name").resolve(), List.of(Text.key("adapt.golemancy.help.crook.manage").resolve(),
            Text.key("adapt.golemancy.help.crook.roster").resolve(), Text.key("adapt.golemancy.help.crook.areas").resolve(),
            Text.key("adapt.golemancy.help.crook.shift").resolve(), Text.key("adapt.golemancy.help.crook.scroll").resolve())));
  }

  public static ItemRef blankCore() {
    return build(new Spec(GolemItemKind.BLANK_CORE, baseMaterial(GolemItemKind.BLANK_CORE), GolemItemData.EMPTY,
        Text.key("adapt.golemancy.item.blank_core.name").resolve(), List.of(Text.key("adapt.golemancy.help.core.companion").resolve(),
            fits(GolemCoreType.BLANK), Text.key("adapt.golemancy.help.core.craft").resolve(), Text.key("adapt.golemancy.help.core.bind").resolve())));
  }

  public static ItemRef core(GolemCoreType role) {
    if (Objects.requireNonNull(role) == GolemCoreType.BLANK) {
      return blankCore();
    }
    String roleName = role.displayName().resolve();
    return build(new Spec(GolemItemKind.CORE, baseMaterial(GolemItemKind.CORE), GolemItemData.role(role),
        Text.key("adapt.golemancy.item.core.name").withMarkup("role", String.valueOf(roleName)).resolve(),
        List.of(Text.key("adapt.golemancy.item.core.lore").withMarkup("role", String.valueOf(roleName)).resolve(), fits(role),
            Text.key("adapt.golemancy.help.core.bind").resolve())));
  }

  public static ItemRef blankNode() {
    return build(new Spec(GolemItemKind.BLANK_NODE, baseMaterial(GolemItemKind.BLANK_NODE), GolemItemData.EMPTY,
        Text.key("adapt.golemancy.item.blank_node.name").resolve(), List.of(Text.key("adapt.golemancy.item.blank_node.lore").resolve())));
  }

  public static ItemRef node(NodeType type) {
    String nodeName = Objects.requireNonNull(type).displayName().resolve();
    return build(new Spec(GolemItemKind.NODE, baseMaterial(GolemItemKind.NODE), GolemItemData.node(type),
        Text.key("adapt.golemancy.item.node.name").withMarkup("node", String.valueOf(nodeName)).resolve(),
        List.of(Text.key("adapt.golemancy.item.node.lore").resolve())));
  }

  public static ItemRef blankRune() {
    return build(new Spec(GolemItemKind.BLANK_RUNE, baseMaterial(GolemItemKind.BLANK_RUNE), GolemItemData.EMPTY,
        Text.key("adapt.golemancy.item.blank_rune.name").resolve(), List.of(Text.key("adapt.golemancy.item.blank_rune.lore").resolve())));
  }

  public static ItemRef rune(GolemRune rune) {
    String aspectName = Objects.requireNonNull(rune).aspect().displayName().resolve();
    List<String> lore = new ArrayList<>();
    lore.add(Text.key("adapt.golemancy.item.rune.tier").withMarkup("tier", String.valueOf(pips(rune.tier()))).resolve());
    lore.addAll(GolemRunes.describe(rune, GolemMastery.Perks.NONE));
    lore.add(GolemFit.line(GolemFit.rune(rune.aspect())).resolve());
    lore.add(Text.key("adapt.golemancy.item.rune.lore").resolve());
    return build(new Spec(GolemItemKind.RUNE, runeBase(rune.aspect()), GolemItemData.rune(rune),
        Text.key("adapt.golemancy.item.rune.name").withMarkup("aspect", String.valueOf(aspectName)).resolve(), lore));
  }

  public static ItemRef dormantGolem(DormantGolem golem) {
    List<String> lore = new ArrayList<>(golem.cores().size() + 3);
    for (GolemCoreType core : golem.cores()) {
      lore.add(Text.key("adapt.golemancy.item.dormant_golem.core").with("core", core.displayName()).resolve());
    }
    if (!golem.runes().isEmpty()) {
      lore.add(Text.key("adapt.golemancy.item.dormant_golem.runes").withMarkup("runes", String.valueOf(runeList(golem.runes()))).resolve());
    }
    lore.add(Text.key("adapt.golemancy.item.dormant_golem.health").withMarkup("health", String.valueOf((int) Math.ceil(Math.max(0D, golem.health())))).withMarkup("maximum", String.valueOf(Math.round(Math.max(0D, golem.maxHealth())))).resolve());
    lore.add(Text.key("adapt.golemancy.item.dormant_golem.lore").resolve());
    return build(new Spec(GolemItemKind.DORMANT_GOLEM, golem.block(), GolemItemData.packed(golem.packed()),
        Text.key("adapt.golemancy.item.dormant_golem.name").resolve(), lore));
  }

  public static ItemRef shatteredCore(PackedGolem golem, GolemBody body) {
    return build(new Spec(GolemItemKind.SHATTERED_CORE, baseMaterial(GolemItemKind.SHATTERED_CORE), GolemItemData.packed(Objects.requireNonNull(golem)),
        Text.key("adapt.golemancy.item.shattered_core.name").resolve(), List.of(Text.key("adapt.golemancy.item.shattered_core.lore").resolve(),
            GolemFit.line(EnumSet.of(body)).resolve())));
  }

  public static ItemRef masterworkHeart() {
    return build(new Spec(GolemItemKind.MASTERWORK_HEART, baseMaterial(GolemItemKind.MASTERWORK_HEART), GolemItemData.EMPTY,
        Text.key("adapt.golemancy.item.masterwork_heart.name").resolve(), List.of(Text.key("adapt.golemancy.item.masterwork_heart.lore").resolve(),
            GolemFit.line(GolemFit.masterworkHeart()).resolve())));
  }

  private static String fits(GolemCoreType core) {
    return GolemFit.line(GolemFit.core(GolemancyRuntime.settings(), core)).resolve();
  }

  /** {@code id}, such as {@code golemancy:core/gatherer}, as guide pages draw it; null when it names no Golemancy item. */
  public static GuideItem guideItem(Id id) {
    return variant(id).map((Variant variant) -> guideItem(variant.kind(), variant.data())).orElse(null);
  }

  /** The item of {@code kind} as guide pages draw it, for kinds that carry no data. */
  public static GuideItem guideItem(GolemItemKind kind) {
    return guideItem(kind, GolemItemData.EMPTY);
  }

  public static GuideItem guideCore(GolemCoreType role) {
    return role == GolemCoreType.BLANK ? guideItem(GolemItemKind.BLANK_CORE) : guideItem(GolemItemKind.CORE, GolemItemData.role(role));
  }

  public static GuideItem guideNode(NodeType type) {
    return guideItem(GolemItemKind.NODE, GolemItemData.node(type));
  }

  public static GuideItem guideRune(GolemRune rune) {
    return guideItem(GolemItemKind.RUNE, GolemItemData.rune(rune));
  }

  private static GuideItem guideItem(GolemItemKind kind, GolemItemData data) {
    Id base = kind == GolemItemKind.RUNE ? runeBase(data.aspect()) : baseMaterial(kind);
    Text name = switch (kind) {
      case CROOK -> Text.key("adapt.golemancy.item.crook.name");
      case BLANK_CORE -> Text.key("adapt.golemancy.item.blank_core.name");
      case CORE -> Text.key("adapt.golemancy.item.core.name").with("role", data.role().displayName());
      case SHATTERED_CORE -> Text.key("adapt.golemancy.item.shattered_core.name");
      case BLANK_NODE -> Text.key("adapt.golemancy.item.blank_node.name");
      case NODE -> Text.key("adapt.golemancy.item.node.name").with("node", data.type().displayName());
      case BLANK_RUNE -> Text.key("adapt.golemancy.item.blank_rune.name");
      case RUNE -> Text.key("adapt.golemancy.guide.rune_tier").with("aspect", data.aspect().displayName()).with("tier", data.tier());
      case MASTERWORK_HEART -> Text.key("adapt.golemancy.item.masterwork_heart.name");
      case DORMANT_GOLEM -> throw new IllegalArgumentException("Dormant golems are drawn by body");
    };
    return GuideItem.of(base, Id.adapt(look(kind, base, data)), name);
  }

  /** A golem of {@code body} as guide pages draw it: its dormant block, named for the body. */
  public static GuideItem guideGolem(GolemBody body) {
    Id block = dormantBlock(body, 0, false);
    return GuideItem.of(block, Id.adapt(look(GolemItemKind.DORMANT_GOLEM, block, GolemItemData.EMPTY)),
        Text.key("adapt.golemancy.guide.golem").with("body", body.displayName()));
  }

  /** The id {@code /adapt give} hands out the golem item {@code path} by, such as {@code golemancy/core/guardian}. */
  public static Id giveId(String path) {
    return Id.adapt(NAMESPACE + "/" + path);
  }

  public static ItemRef resolve(Id id) {
    return variant(id).map(GolemItems::create).orElse(null);
  }

  public static ExactIngredient ingredient(Id id) {
    return variant(id).map(GolemItems::ingredientFor).orElse(null);
  }

  public static ExactItemResolver resolver() {
    return RESOLVER;
  }

  public static ExactIngredientBook recipeBook() {
    return RECIPE_BOOK;
  }

  public static RecipeCraftCounter craftCounter() {
    return CRAFT_COUNTER;
  }

  public static Id copperBlock(int oxidationStage, boolean waxed) {
    if (oxidationStage < 0 || oxidationStage >= COPPER_BLOCKS.size()) {
      throw new IllegalArgumentException("Copper oxidation stage must be 0 to 3, found " + oxidationStage);
    }
    return waxed ? WAXED_COPPER_BLOCKS.get(oxidationStage) : COPPER_BLOCKS.get(oxidationStage);
  }

  public static Id dormantBlock(GolemBody body, int copperStage, boolean waxed) {
    return switch (body) {
      case FROST -> SNOW_BLOCK;
      case COPPER -> copperBlock(Math.max(0, Math.min(COPPER_BLOCKS.size() - 1, copperStage)), waxed);
      case IRON -> IRON_BLOCK;
      case BONE -> BONE_BLOCK;
    };
  }

  public static boolean isDormantBlock(Id material) {
    return SNOW_BLOCK.equals(material)
        || BONE_BLOCK.equals(material)
        || IRON_BLOCK.equals(material)
        || COPPER_BLOCKS.contains(material)
        || WAXED_COPPER_BLOCKS.contains(material);
  }

  public static boolean mayBeOwnerBound(Id material) {
    return FIREWORK_STAR.equals(material) || isDormantBlock(material) || ownerBoundMaterials().contains(material);
  }

  public static Optional<GolemItemKind> kindOf(ItemRef item) {
    DataHolder data = dataOf(item);
    if (data == null) {
      return Optional.empty();
    }
    Optional<GolemItemKind> kind = kindOf(data);
    return kind.isPresent() ? kind : registered(item.type()).map((Registered registered) -> registered.variant().kind());
  }

  public static boolean isGolemItem(ItemRef item) {
    return kindOf(item).isPresent();
  }

  public static Optional<GolemCoreType> coreOf(ItemRef item) {
    return read(item).flatMap(tag -> switch (tag.kind()) {
      case BLANK_CORE -> Optional.of(GolemCoreType.BLANK);
      case CORE -> Optional.ofNullable(tag.data().role()).filter(role -> role != GolemCoreType.BLANK);
      default -> Optional.empty();
    });
  }

  public static Optional<NodeType> nodeTypeOf(ItemRef item) {
    return read(item)
        .filter(tag -> tag.kind() == GolemItemKind.NODE)
        .map(tag -> tag.data().type());
  }

  public static Optional<GolemRune> runeOf(ItemRef item) {
    return read(item)
        .filter(tag -> tag.kind() == GolemItemKind.RUNE && tag.data().aspect() != null && GolemRuneType.isTier(tag.data().tier()))
        .map(tag -> new GolemRune(tag.data().aspect(), tag.data().tier()));
  }

  public static Optional<PackedGolem> packedGolemOf(ItemRef item) {
    return read(item)
        .filter(tag -> tag.kind() == GolemItemKind.DORMANT_GOLEM || tag.kind() == GolemItemKind.SHATTERED_CORE)
        .filter(tag -> tag.data().golem() != null && tag.data().owner() != null && tag.data().state() != null)
        .map(tag -> new PackedGolem(tag.data().golem(), tag.data().owner(), tag.data().state()));
  }

  public static Optional<DyeColor> crookChannel(ItemRef item) {
    DataHolder container = dataOf(item);
    if (container == null) {
      return Optional.empty();
    }
    if (kindOf(item).orElse(null) != GolemItemKind.CROOK) {
      return Optional.empty();
    }
    String stored = container.get(CROOK_CHANNEL_KEY);
    if (stored == null) {
      return Optional.empty();
    }
    try {
      return Optional.of(DyeColor.valueOf(stored));
    } catch (IllegalArgumentException unknown) {
      return Optional.empty();
    }
  }

  public static boolean setCrookChannel(ItemRef item, DyeColor channel) {
    DataHolder container = dataOf(item);
    if (container == null) {
      return false;
    }
    if (kindOf(item).orElse(null) != GolemItemKind.CROOK) {
      return false;
    }
    if (channel == null) {
      container.remove(CROOK_CHANNEL_KEY);
    } else {
      container.set(CROOK_CHANNEL_KEY, channel.name());
    }
    return true;
  }

  private static ItemRef build(Spec spec) {
    ItemRef item = model(spec.kind(), spec.base(), spec.data());
    List<String> lore = new ArrayList<>(spec.lore().size());
    for (String line : spec.lore()) {
      lore.add(TextFormat.GRAY + line);
    }
    item.setDisplayName(TextFormat.AQUA + spec.name());
    item.setLore(lore);
    item.setGlintOverride(true);
    item.setMaxStackSize(spec.kind().maxStackSize());
    item.hideTooltip(TooltipPart.ADDITIONAL);
    decorate(item, spec);
    DataHolder container = item.data();
    container.set(KIND_KEY, spec.kind().id());
    if (!spec.data().isEmpty()) {
      container.set(DATA_KEY, Json.write(spec.data()));
    }
    return item;
  }

  private static void decorate(ItemRef item, Spec spec) {
    switch (spec.kind()) {
      case CROOK -> {
        item.setUnbreakable(true);
        item.hideTooltip(TooltipPart.ATTRIBUTES);
        item.hideTooltip(TooltipPart.UNBREAKABLE);
      }
      case BLANK_CORE, CORE, SHATTERED_CORE -> item.setFireworkStarColor(tint(spec));
      default -> {
      }
    }
  }

  private static Rgb tint(Spec spec) {
    return switch (spec.kind()) {
      case SHATTERED_CORE -> BLACK;
      case CORE -> roleTint(spec.data().role());
      default -> GRAY;
    };
  }

  private static Rgb roleTint(GolemCoreType role) {
    return switch (role) {
      case BLANK -> GRAY;
      case GUARDIAN -> Rgb.of(0x3C6FD1);
      case GATHERER -> Rgb.of(0xE0A526);
      case HARVESTER -> Rgb.of(0x5DB33A);
      case LUMBER -> Rgb.of(0x8A5A2E);
      case BREAKER -> Rgb.of(0xB83A3A);
      case RANCHER -> Rgb.of(0xF0E6C8);
      case SORTER -> Rgb.of(0xC46A3C);
      case ANGLER -> Rgb.of(0x2FA3A0);
    };
  }

  private static ItemRef model(GolemItemKind kind, Id base, GolemItemData data) {
    if (Declarations.registered()) {
      if (kind == GolemItemKind.DORMANT_GOLEM) {
        CustomBlock.Definition<CustomBlock.Plain> statue = GolemancyDeclarations.statueOf(base);
        if (statue != null) {
          ItemRef item = AdaptApi.platform().host().items().create(statue.id(), 1);
          if (statue == GolemancyDeclarations.DORMANT_COPPER) {
            ItemArt.applyLook(item, look(kind, base, data));
          }
          return item;
        }
      } else {
        Registered registered = REGISTERED.get(Id.adapt(NAMESPACE + "/" + variantPath(kind, data)));
        if (registered != null) {
          return registered.item().create(1);
        }
      }
    }
    String look = look(kind, base, data);
    return switch (kind) {
      case DORMANT_GOLEM -> ItemArt.modelledWithLook(look, base, MODEL_ROOT, kind.id(), base.path().toLowerCase(Locale.ROOT));
      case BLANK_RUNE -> ItemArt.modelledWithLook(look, base, MODEL_ROOT, GolemItemKind.RUNE.id(), BLANK_RUNE_MODEL);
      case RUNE -> ItemArt.modelledWithLook(look, base, MODEL_ROOT, kind.id(), data.aspect().id());
      default -> ItemArt.modelledWithLook(look, base, MODEL_ROOT, kind.id());
    };
  }

  /** The path of one variant below {@code golemancy/}, such as {@code rune/ember/2}. */
  private static String variantPath(GolemItemKind kind, GolemItemData data) {
    return switch (kind) {
      case CORE -> kind.id() + "/" + data.role().id();
      case NODE -> kind.id() + "/" + data.type().id();
      case RUNE -> kind.id() + "/" + data.aspect().id() + "/" + data.tier();
      default -> kind.id();
    };
  }

  private static Optional<Registered> registered(Id type) {
    return Id.ADAPT.equals(type.namespace()) ? Optional.ofNullable(REGISTERED.get(type)) : Optional.empty();
  }

  private static Map<Id, Registered> registeredItems() {
    Map<Id, Registered> items = new LinkedHashMap<>();
    List<Variant> variants = new ArrayList<>();
    variants.add(new Variant(GolemItemKind.CROOK, GolemItemData.EMPTY));
    variants.add(new Variant(GolemItemKind.BLANK_CORE, GolemItemData.EMPTY));
    for (GolemCoreType role : GolemCoreType.values()) {
      if (role != GolemCoreType.BLANK) {
        variants.add(new Variant(GolemItemKind.CORE, GolemItemData.role(role)));
      }
    }
    variants.add(new Variant(GolemItemKind.SHATTERED_CORE, GolemItemData.EMPTY));
    variants.add(new Variant(GolemItemKind.BLANK_NODE, GolemItemData.EMPTY));
    for (NodeType type : NodeType.values()) {
      variants.add(new Variant(GolemItemKind.NODE, GolemItemData.node(type)));
    }
    variants.add(new Variant(GolemItemKind.BLANK_RUNE, GolemItemData.EMPTY));
    for (GolemRuneType aspect : GolemRuneType.values()) {
      for (int tier = GolemRuneType.MIN_TIER; tier <= GolemRuneType.MAX_TIER; tier++) {
        variants.add(new Variant(GolemItemKind.RUNE, GolemItemData.rune(new GolemRune(aspect, tier))));
      }
    }
    variants.add(new Variant(GolemItemKind.MASTERWORK_HEART, GolemItemData.EMPTY));
    for (Variant variant : variants) {
      Id id = Id.adapt(NAMESPACE + "/" + variantPath(variant.kind(), variant.data()));
      items.put(id, new Registered(CustomItem.builder(id, registeredBase(variant)).maxStackSize(variant.kind().maxStackSize())
          .build(), variant));
    }
    return Collections.unmodifiableMap(items);
  }

  private static Id registeredBase(Variant variant) {
    return variant.kind() == GolemItemKind.RUNE ? runeBase(variant.data().aspect()) : baseMaterial(variant.kind());
  }

  /** The client mod's look of one golemancy variant, such as {@code golemancy-rune-ember-2}. */
  private static String look(GolemItemKind kind, Id base, GolemItemData data) {
    String variant = switch (kind) {
      case CROOK -> "crook";
      case BLANK_CORE -> "core-blank";
      case CORE -> "core-" + data.role().id();
      case SHATTERED_CORE -> "core-shattered";
      case BLANK_NODE -> "node-blank";
      case NODE -> "node-" + data.type().id();
      case BLANK_RUNE -> "rune-blank";
      case RUNE -> "rune-" + data.aspect().id() + "-" + data.tier();
      case DORMANT_GOLEM -> "dormant-" + dormantLook(base);
      case MASTERWORK_HEART -> "masterwork-heart";
    };
    return NAMESPACE + "-" + variant;
  }

  private static String dormantLook(Id block) {
    if (IRON_BLOCK.equals(block)) {
      return GolemBody.IRON.id();
    }
    if (SNOW_BLOCK.equals(block)) {
      return GolemBody.FROST.id();
    }
    if (BONE_BLOCK.equals(block)) {
      return GolemBody.BONE.id();
    }
    int stage = COPPER_BLOCKS.indexOf(block);
    if (stage >= 0) {
      return GolemBody.COPPER.id() + "-" + stage;
    }
    int waxedStage = WAXED_COPPER_BLOCKS.indexOf(block);
    if (waxedStage >= 0) {
      return GolemBody.COPPER.id() + "-" + waxedStage + "-waxed";
    }
    throw new IllegalArgumentException("Not a dormant golem block: " + block);
  }

  private static Id modelType(GolemItemKind kind, Id base, GolemItemData data) {
    ItemRef modelled = model(kind, base, data);
    return modelled == null || modelled.isEmpty() ? base : modelled.type();
  }

  private static Id baseMaterial(GolemItemKind kind) {
    return switch (kind) {
      case CROOK -> Id.minecraft("iron_hoe");
      case BLANK_CORE, CORE, SHATTERED_CORE -> FIREWORK_STAR;
      case BLANK_NODE -> Id.minecraft("clay_ball");
      case NODE -> Id.minecraft("brick");
      case BLANK_RUNE -> Id.minecraft("plenty_pottery_sherd");
      case MASTERWORK_HEART -> Id.minecraft("heart_of_the_sea");
      case RUNE -> throw new IllegalArgumentException("Runes use the pottery sherd of their aspect");
      case DORMANT_GOLEM -> throw new IllegalArgumentException("Dormant golems use the block of the packed golem");
    };
  }

  private static Id runeBase(GolemRuneType aspect) {
    return switch (Objects.requireNonNull(aspect)) {
      case SWIFTNESS -> Id.minecraft("explorer_pottery_sherd");
      case MIGHT -> Id.minecraft("arms_up_pottery_sherd");
      case EMBER -> Id.minecraft("burn_pottery_sherd");
      case TIDE -> Id.minecraft("angler_pottery_sherd");
      case ORDER -> Id.minecraft("sheaf_pottery_sherd");
      case ENTROPY -> Id.minecraft("danger_pottery_sherd");
      case BULWARK -> Id.minecraft("shelter_pottery_sherd");
    };
  }

  private static Set<Id> ownerBoundMaterials() {
    long generation = ItemArt.revision();
    ModelMaterials cached = ownerBoundMaterials;
    if (cached != null && cached.generation() == generation) {
      return cached.materials();
    }
    Set<Id> materials = new HashSet<>();
    materials.add(modelType(GolemItemKind.SHATTERED_CORE, baseMaterial(GolemItemKind.SHATTERED_CORE), GolemItemData.EMPTY));
    List<Id> blocks = new ArrayList<>(COPPER_BLOCKS.size() + WAXED_COPPER_BLOCKS.size() + 2);
    blocks.add(SNOW_BLOCK);
    blocks.add(IRON_BLOCK);
    blocks.addAll(COPPER_BLOCKS);
    blocks.addAll(WAXED_COPPER_BLOCKS);
    for (Id block : blocks) {
      materials.add(modelType(GolemItemKind.DORMANT_GOLEM, block, GolemItemData.EMPTY));
    }
    ModelMaterials next = new ModelMaterials(generation, Set.copyOf(materials));
    ownerBoundMaterials = next;
    return next.materials();
  }

  private static Optional<Variant> variant(Id id) {
    if (id == null || !NAMESPACE.equals(id.namespace())) {
      return Optional.empty();
    }
    String[] parts = id.path().split("/", -1);
    Optional<GolemItemKind> kind = GolemItemKind.fromId(parts[0]);
    if (kind.isEmpty()) {
      return Optional.empty();
    }
    return switch (kind.get()) {
      case CROOK, BLANK_CORE, BLANK_NODE, BLANK_RUNE -> parts.length == 1 ? Optional.of(new Variant(kind.get(), GolemItemData.EMPTY)) : Optional.empty();
      case CORE -> parts.length == 2
          ? GolemCoreType.fromId(parts[1]).filter(role -> role != GolemCoreType.BLANK).map(role -> new Variant(GolemItemKind.CORE, GolemItemData.role(role)))
          : Optional.empty();
      case NODE -> parts.length == 2
          ? NodeType.fromId(parts[1]).map(type -> new Variant(GolemItemKind.NODE, GolemItemData.node(type)))
          : Optional.empty();
      case RUNE -> parts.length == 3
          ? runeVariant(parts[1], parts[2]).map(rune -> new Variant(GolemItemKind.RUNE, GolemItemData.rune(rune)))
          : Optional.empty();
      case DORMANT_GOLEM, SHATTERED_CORE, MASTERWORK_HEART -> Optional.empty();
    };
  }

  private static Optional<GolemRune> runeVariant(String aspect, String tier) {
    int parsedTier = tier.length() == 1 ? tier.charAt(0) - '0' : -1;
    if (!GolemRuneType.isTier(parsedTier)) {
      return Optional.empty();
    }
    return GolemRuneType.fromId(aspect).map(type -> new GolemRune(type, parsedTier));
  }

  private static ItemRef create(Variant variant) {
    GolemItemData data = variant.data();
    return switch (variant.kind()) {
      case CROOK -> crook();
      case BLANK_CORE -> blankCore();
      case CORE -> core(data.role());
      case BLANK_NODE -> blankNode();
      case NODE -> node(data.type());
      case BLANK_RUNE -> blankRune();
      case RUNE -> rune(new GolemRune(data.aspect(), data.tier()));
      case DORMANT_GOLEM, SHATTERED_CORE, MASTERWORK_HEART -> throw new IllegalArgumentException("No shared recipe item for " + variant.kind().id());
    };
  }

  private static ExactIngredient ingredientFor(Variant variant) {
    Id fallback = variant.kind() == GolemItemKind.RUNE ? runeBase(variant.data().aspect()) : baseMaterial(variant.kind());
    Id base = modelType(variant.kind(), fallback, variant.data());
    return new ExactIngredient(base, (ItemRef item) -> isVariant(item, variant));
  }

  private static boolean isVariant(ItemRef item, Variant variant) {
    return read(item)
        .filter(tag -> tag.kind() == variant.kind() && tag.data().sameVariant(variant.data()))
        .isPresent();
  }

  private static String runeList(List<GolemRune> runes) {
    List<String> labels = new ArrayList<>(runes.size());
    for (GolemRune rune : runes) {
      labels.add(rune.aspect().displayName().resolve() + " " + pips(rune.tier()));
    }
    return String.join(", ", labels);
  }

  private static String pips(int tier) {
    return FILLED_PIP.repeat(tier) + EMPTY_PIP.repeat(GolemRuneType.MAX_TIER - tier);
  }

  private static DataHolder dataOf(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return null;
    }
    return item.data();
  }

  private static Optional<GolemItemKind> kindOf(DataHolder container) {
    String id = container.get(KIND_KEY);
    return id == null ? Optional.empty() : GolemItemKind.fromId(id);
  }

  private static Optional<Tag> read(ItemRef item) {
    DataHolder container = dataOf(item);
    if (container == null) {
      return Optional.empty();
    }
    Optional<GolemItemKind> kind = kindOf(container);
    if (kind.isPresent()) {
      return Optional.of(new Tag(kind.get(), golemData(container)));
    }
    return registered(item.type()).map((Registered registered) -> new Tag(registered.variant().kind(), registered.variant().data()));
  }

  private static GolemItemData golemData(DataHolder container) {
    String json = container.get(DATA_KEY);
    if (json == null) {
      return GolemItemData.EMPTY;
    }
    try {
      GolemItemData data = Json.read(json, GolemItemData.class);
      return data == null ? GolemItemData.EMPTY : data;
    } catch (IllegalArgumentException malformed) {
      return GolemItemData.EMPTY;
    }
  }

  private record Spec(GolemItemKind kind, Id base, GolemItemData data, String name, List<String> lore) {
  }

  private record Tag(GolemItemKind kind, GolemItemData data) {
  }

  private record ModelMaterials(long generation, Set<Id> materials) {
  }

  private record Variant(GolemItemKind kind, GolemItemData data) {
  }

  private record Registered(CustomItem.Definition<CustomItem.Plain> item, Variant variant) {
  }

  private static final class Resolver implements ExactItemResolver {
    @Override
    public ExactIngredient ingredient(Id id) {
      return GolemItems.ingredient(id);
    }

    @Override
    public ItemRef result(Id id) {
      return GolemItems.resolve(id);
    }
  }
}
