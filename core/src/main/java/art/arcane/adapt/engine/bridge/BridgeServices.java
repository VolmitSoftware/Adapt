package art.arcane.adapt.engine.bridge;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.api.AdaptSettings;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.Toast;
import art.arcane.adapt.api.internal.HudRuntime;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.api.internal.ItemRuntime;
import art.arcane.adapt.api.internal.MutationRuntime;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.api.internal.TextRuntime;
import art.arcane.adapt.api.item.ArmorRules;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.FuelUse;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.client.protocol.ToastKind;
import art.arcane.adapt.client.server.hud.AbilityGlyphs;
import art.arcane.adapt.client.server.hud.ClientToasts;
import art.arcane.adapt.engine.adaptation.AdaptationHost;
import art.arcane.adapt.api.item.ItemCooldowns;
import art.arcane.adapt.api.item.MaterialValues;
import art.arcane.adapt.engine.adaptation.ItemCooldownGroupPort;
import art.arcane.adapt.engine.adaptation.PlayerStateRegistry;
import art.arcane.adapt.engine.item.ItemDurability;
import art.arcane.adapt.engine.mutation.MutationEffects;
import art.arcane.adapt.engine.potion.AdaptPotionRegistry;
import art.arcane.adapt.engine.value.MaterialCount;
import art.arcane.adapt.engine.value.MaterialRecipe;
import art.arcane.adapt.engine.value.MaterialValuePort;
import art.arcane.adapt.engine.addon.BuildScope;
import art.arcane.adapt.engine.mutation.engine.FarmRules;
import art.arcane.adapt.engine.mutation.kit.Kits;
import art.arcane.adapt.engine.mutation.sound.SoundStage;
import art.arcane.adapt.engine.mutation.tool.MutationTools;
import art.arcane.adapt.engine.mutation.upgrade.FuelLines;
import art.arcane.adapt.engine.mutation.upgrade.Lending;
import art.arcane.adapt.engine.mutation.upgrade.SkillUpgrades;
import art.arcane.adapt.engine.mutation.upgrade.UpgradeXp;
import art.arcane.adapt.engine.xp.XpTuning;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.skill.LegacyContentNames;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.MarkupPort;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.util.common.format.C;
import art.arcane.adapt.util.common.misc.CustomModel;
import art.arcane.adapt.util.common.misc.ItemLooks;
import art.arcane.volmlib.util.localization.MessageArgs;
import art.arcane.volmlib.util.localization.MessageArgument;
import art.arcane.volmlib.util.localization.MessageKey;
import art.arcane.volmlib.util.localization.PluralKey;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/** The per-core runtimes the bridge hands out that do not belong to one component. */
final class BridgeServices {
  private final AdaptCore core;
  private final TextRuntime text = new Texts();
  private final HudRuntime hud = new Hud();
  private final ItemRuntime items = new Items();
  private final MutationRuntime mutations = new Mutations();
  private final AdaptSettings settings = new Settings();

  BridgeServices(AdaptCore core) {
    this.core = Objects.requireNonNull(core, "core");
  }

  TextRuntime text() {
    return text;
  }

  HudRuntime hud() {
    return hud;
  }

  ItemRuntime items() {
    return items;
  }

  MutationRuntime mutations() {
    return mutations;
  }

  AdaptSettings settings() {
    return settings;
  }

  static String resolve(Text text) {
    return resolve(text, null);
  }

  /** {@code text} in {@code locale}, nested texts included; a null locale is the language of the current render. */
  static String resolve(Text text, @Nullable String locale) {
    return resolve(text, locale, null);
  }

  private static String resolve(Text text, @Nullable String locale, @Nullable String noticeStyle) {
    if (text.isLiteral()) {
      return noticeStyle == null ? text.literal() : MarkupPort.current().escapeTags(text.literal());
    }
    MessageKey key = AdaptLanguage.key(text.key());
    String selector = key instanceof PluralKey plural ? plural.selectorArgument() : null;
    MessageArgs.Builder arguments = MessageArgs.builder();
    for (Text.Argument argument : text.arguments()) {
      Object value = argument.value();
      Object shown = value instanceof Text nested ? resolve(nested, locale, noticeStyle == null ? null : "") : value;
      Object passed = argument.name().equals(selector) ? quantity(String.valueOf(shown)) : shown;
      arguments.add(argument.trusted() ? MessageArgument.trusted(argument.name(), passed)
          : MessageArgument.untrusted(argument.name(), passed));
    }
    MessageArgs fitted = TextArguments.fit(key, arguments.build());
    if (noticeStyle != null) {
      return AdaptLanguage.noticeMarkup(noticeStyle, key, fitted);
    }
    return locale == null ? AdaptLanguage.text(key, fitted) : AdaptLanguage.text(locale, key, fitted);
  }

  /** The number a plural message picks its form by; a value that is not a number counts as zero. */
  private static Number quantity(String shown) {
    try {
      return new BigDecimal(shown.strip());
    } catch (NumberFormatException notNumeric) {
      return 0;
    }
  }

  private static final class Texts implements TextRuntime {
    @Override
    public String resolve(Text text) {
      return BridgeServices.resolve(text);
    }

    @Override
    public String resolve(Text text, PlayerRef viewer) {
      return text.isLiteral() ? text.literal()
          : art.arcane.volmlib.util.localization.LanguageAudience.call(viewer.uuid(), () -> BridgeServices.resolve(text));
    }

    @Override
    public String resolve(Text text, String locale) {
      return BridgeServices.resolve(text, locale);
    }

    @Override
    public <T> T renderFor(@Nullable UUID viewer, Supplier<T> action) {
      return art.arcane.volmlib.util.localization.LanguageAudience.call(viewer, action);
    }

    @Override
    public String markupLegacy(String markup) {
      return MarkupPort.current().legacy(markup);
    }

    @Override
    public String markupEscape(String text) {
      return MarkupPort.current().escapeTags(text);
    }

    @Override
    public String markupFromJson(String json) {
      return MarkupPort.current().jsonToMarkup(json);
    }
  }

  /** Every call runs through {@link Presentation}: a HUD line or glyph that fails is logged and its caller carries on. */
  private static final class Hud implements HudRuntime {
    @Override
    public void actionBar(PlayerRef player, @Nullable Adaptation<?> source, String message) {
      Presentation.run(source == null ? "action bar" : source.getId() + " action bar",
          () -> AdaptHud.actionBar(player, message));
    }

    @Override
    public void localizedNotice(PlayerRef player, String style, Text message) {
      Presentation.run("action bar", () -> Text.renderFor(player.uuid(), () -> {
        AdaptHud.localizedNotice(player, style + BridgeServices.resolve(message), BridgeServices.resolve(message, null, style));
      }));
    }

    @Override
    public void ambient(PlayerRef player, String purpose, String message) {
      Presentation.run(purpose, () -> AdaptHud.ambientStatus(player, purpose, message));
    }

    @Override
    public void clearAmbient(PlayerRef player, String purpose) {
      Presentation.run(purpose, () -> AdaptHud.clearAmbientStatus(player, purpose));
    }

    @Override
    public boolean glyph(UUID player, Adaptation<?> source, HudGlyph glyph, int lit, int max, long startedAtMillis,
                         long durationMillis, boolean on) {
      return Presentation.get(glyph(source, glyph), () -> switch (glyph) {
        case COOLDOWN -> AbilityGlyphs.cooldown(player, source, startedAtMillis, durationMillis);
        case CHARGES -> AbilityGlyphs.charges(player, source, lit, max, startedAtMillis, durationMillis);
        case DURATION -> AbilityGlyphs.duration(player, source, startedAtMillis, durationMillis, lit, max);
        case TOGGLE -> AbilityGlyphs.toggle(player, source, on);
      }, false);
    }

    @Override
    public void clearGlyph(UUID player, Adaptation<?> source, HudGlyph glyph) {
      Presentation.run(glyph(source, glyph), () -> AbilityGlyphs.clear(player, source,
          art.arcane.adapt.client.protocol.HudGlyph.valueOf(glyph.name())));
    }

    @Override
    public boolean perkGlyph(UUID player, Skill<?> source, HudGlyph glyph, int lit, int max, long startedAtMillis,
                             long durationMillis) {
      return Presentation.get(glyph(source, glyph), () -> switch (glyph) {
        case COOLDOWN -> AbilityGlyphs.perkCooldown(player, source, startedAtMillis, durationMillis);
        case DURATION -> AbilityGlyphs.perkStored(player, source, lit, max);
        case CHARGES, TOGGLE -> false;
      }, false);
    }

    @Override
    public void clearPerkGlyph(UUID player, Skill<?> source, HudGlyph glyph) {
      Presentation.run(glyph(source, glyph), () -> AbilityGlyphs.clearPerk(player, source,
          art.arcane.adapt.client.protocol.HudGlyph.valueOf(glyph.name())));
    }

    @Override
    public boolean capable(UUID player) {
      return Presentation.get("hud", () -> AbilityGlyphs.capable(player), false);
    }

    @Override
    public void toast(PlayerRef player, Toast toast) {
      Presentation.run(toast.skill().map((Id skill) -> skill + " toast").orElse("toast"), () -> {
        String title = BridgeServices.resolve(toast.title());
        String body = BridgeServices.resolve(toast.body());
        boolean sent = ClientToasts.capable(player.uuid()) && ClientToasts.send(player.uuid(),
            ClientToasts.toast(ToastKind.valueOf(toast.kind().name()), ClientToasts.icon(toast.icon().item(), null),
                title, body, toast.skill().map(Id::toString).orElse(null)));
        if (!sent) {
          AdaptHud.actionBar(player, title);
        }
      });
    }

    private static String glyph(ContentComponent source, HudGlyph glyph) {
      return (source == null ? "" : source.getId() + " ") + glyph.name().toLowerCase(Locale.ROOT) + " glyph";
    }
  }

  private final class Items implements ItemRuntime {
    private final Map<Id, ConvertedRecipes> materialRecipes = new ConcurrentHashMap<>();
    private volatile @Nullable Set<Id> registeredItems;

    @Override
    public Cooldowns cooldowns(@Nullable Adaptation<?> owner) {
      return owner == null ? PlayerStateRegistry.newCooldowns() : PlayerStateRegistry.newCooldowns(owner);
    }

    @Override
    public boolean stampCooldownGroup(ItemRef stack, Id group, float markerSeconds) {
      return AdaptPorts.get(ItemCooldownGroupPort.class, ItemCooldownGroupPort.NONE).stampGroup(stack, group, markerSeconds);
    }

    @Override
    public void recordAppliedEffect(UUID player, Id effect) {
      AdaptPotionRegistry.record(player, effect);
    }

    @Override
    public List<MaterialValues.Recipe> materialRecipes(Id material) {
      List<MaterialRecipe> source = AdaptPorts.get(MaterialValuePort.class, MaterialValuePort.NONE).recipesFor(material);
      ConvertedRecipes cached = materialRecipes.get(material);
      if (cached != null && cached.source() == source) {
        return cached.recipes();
      }
      List<MaterialValues.Recipe> recipes = new ArrayList<>(source.size());
      for (MaterialRecipe recipe : source) {
        MaterialValues.Recipe converted = convert(recipe);
        if (converted != null) {
          recipes.add(converted);
        }
      }
      ConvertedRecipes fresh = new ConvertedRecipes(source, List.copyOf(recipes));
      materialRecipes.put(material, fresh);
      return fresh.recipes();
    }

    private static @Nullable MaterialValues.Recipe convert(MaterialRecipe recipe) {
      MaterialValues.Count output = count(recipe.getOutput());
      List<MaterialCount> inputs = recipe.getInput();
      if (output == null || inputs == null || recipe.getKind() == null) {
        return null;
      }
      List<MaterialValues.Count> counts = new ArrayList<>(inputs.size());
      for (MaterialCount input : inputs) {
        MaterialValues.Count count = count(input);
        if (count == null) {
          return null;
        }
        counts.add(count);
      }
      return new MaterialValues.Recipe(MaterialValues.Kind.valueOf(recipe.getKind().name()), counts, output);
    }

    private static @Nullable MaterialValues.Count count(@Nullable MaterialCount count) {
      return count == null || count.getMaterial() == null ? null : new MaterialValues.Count(count.getMaterial(), count.getAmount());
    }

    @Override
    public ItemRef modelled(Id fallback, List<String> path) {
      return CustomModel.get(fallback, path.toArray(String[]::new)).toItemStack();
    }

    @Override
    public ItemRef modelledWithLook(String look, Id fallback, List<String> path) {
      CustomModel model = CustomModel.get(fallback, path.toArray(String[]::new));
      ItemRef item = model.toItemStack();
      ItemLooks.applyUnlessCustom(item, look, model);
      return item;
    }

    @Override
    public long modelsRevision() {
      return CustomModel.generation();
    }

    @Override
    public void applyLook(ItemRef item, String key) {
      ItemLooks.apply(item, key);
    }

    @Override
    public void applyLook(ItemRef item, Id look) {
      ItemLooks.apply(item, look);
    }

    @Override
    public boolean maxDurabilityPerStack() {
      return ItemDurability.perStack();
    }

    @Override
    public int maxDurability(ItemRef item) {
      return ItemDurability.maxDamage(item);
    }

    @Override
    public void setMaxDurability(ItemRef item, int maxDamage) {
      ItemDurability.setMaxDamage(item, maxDamage);
    }

    @Override
    public <D> ItemRef create(CustomItem.Definition<D> definition, D data, int amount) {
      Id type = registered(definition) ? definition.id() : definition.baseItem();
      ItemRef item = core.getPlatform().host().items().create(type, Math.max(1, amount));
      setUp(definition, item, data);
      return item;
    }

    /** True where the definition is a registered item, which is created by its own id and carries its own model. */
    private boolean registered(CustomItem.Definition<?> definition) {
      if (!DeclaredContent.current().registered()) {
        return false;
      }
      Set<Id> declared = registeredItems;
      if (declared == null) {
        declared = Set.copyOf(DeclarationLog.snapshot().items().keySet());
        registeredItems = declared;
      }
      return declared.contains(definition.id());
    }

    @Override
    public <D> void replace(CustomItem.Definition<D> definition, ItemRef item, D data) {
      item.clearComponents();
      setUp(definition, item, data);
    }

    private <D> void setUp(CustomItem.Definition<D> definition, ItemRef item, D data) {
      boolean registered = registered(definition);
      if (definition.maxStackSize() > 0 && !registered) {
        item.setMaxStackSize(definition.maxStackSize());
      }
      if (!registered) {
        if (Id.ADAPT.equals(definition.id().namespace())) {
          ItemLooks.apply(item, LegacyContentNames.of(definition.id()));
        } else {
          ItemLooks.apply(item, definition.id());
        }
      }
      item.data().set(key(definition), data);
      if (!registered) {
        definition.itemModel().ifPresent(item::setItemModel);
      }
      definition.cooldownGroup().ifPresent((Id group) -> ItemCooldowns.stampGroup(item, group));
      label(definition, item);
    }

    @Override
    public boolean is(CustomItem.Definition<?> definition, ItemRef item) {
      if (item == null || item.isEmpty()) {
        return false;
      }
      return registered(definition) ? definition.id().equals(item.type()) : item.data().hasAny(definition.dataKey());
    }

    @Override
    public <D> @Nullable D read(CustomItem.Definition<D> definition, ItemRef item) {
      if (!is(definition, item)) {
        return null;
      }
      D data = item.data().get(key(definition));
      return data == null && registered(definition) ? definition.defaultData() : data;
    }

    @Override
    public <D> boolean write(CustomItem.Definition<D> definition, ItemRef item, D data) {
      if (!is(definition, item)) {
        return false;
      }
      item.data().set(key(definition), data);
      label(definition, item);
      return true;
    }

    /**
     * Names the stack from the item's messages and sets its lore to the declared lines, so lore a mutation tool adds
     * for its data never piles up when the data is rewritten.
     */
    private static void label(CustomItem.Definition<?> definition, ItemRef item) {
      String name = ItemTexts.name(definition.id());
      if (name != null) {
        item.setDisplayName(C.AQUA + name);
      }
      List<String> lore = new ArrayList<>();
      for (String line : ItemTexts.lore(definition.id())) {
        lore.add(C.GRAY + line);
      }
      item.setLore(lore);
    }

    private <D> DataKey<D> key(CustomItem.Definition<D> definition) {
      return DataKey.of(definition.dataKey(), definition.codec());
    }
  }

  private record ConvertedRecipes(List<MaterialRecipe> source, List<MaterialValues.Recipe> recipes) {
  }

  private final class Mutations implements MutationRuntime {
    @Override
    public boolean fire(Signature<?> signature, PlayerRef player, @Nullable EntityRef target, @Nullable Loc at,
                        boolean farmed) {
      SkillRegistry registry = registry();
      return registry != null && registry.getMutationEngine().signature(signature, player, target, at, farmed);
    }

    @Override
    public boolean quote(Signature<?> signature, PlayerRef player, @Nullable EntityRef target, @Nullable Loc at,
                         boolean farmed) {
      SkillRegistry registry = registry();
      return registry != null && registry.getMutationEngine().quote(signature, player, target, at, farmed);
    }

    @Override
    public boolean spendQuote(Signature<?> signature, PlayerRef player) {
      SkillRegistry registry = registry();
      return registry != null && registry.getMutationEngine().spendQuote(signature, player);
    }

    @Override
    public void dropQuote(Signature<?> signature, PlayerRef player) {
      SkillRegistry registry = registry();
      if (registry != null) {
        registry.getMutationEngine().dropQuote(signature, player);
      }
    }

    @Override
    public boolean ready(Signature<?> signature, PlayerRef player) {
      SkillRegistry registry = registry();
      return registry != null && registry.getMutationEngine().ready(signature, player);
    }

    @Override
    public String signatureOwner(MutationSlot slot) {
      return BuildScope.owner();
    }

    @Override
    public boolean parentsEnabled(SkillPair pair) {
      SkillRegistry registry = registry();
      if (registry == null) {
        return false;
      }
      Skill<?> lead = registry.getSkill(pair.lead());
      Skill<?> partner = registry.getSkill(pair.partner());
      return lead != null && partner != null && lead.isEnabled() && partner.isEnabled();
    }

    @Override
    public double overcharge(SkillUpgrade<?> upgrade, PlayerRef player) {
      SkillRegistry registry = registry();
      AdaptPlayer adaptPlayer = AdaptationHost.of(upgrade).readyPlayer(player);
      Skill<?> skill = upgrade.getSkill();
      SkillPair pair = adaptPlayer == null || skill == null || registry == null ? null
          : adaptPlayer.getData().mutationOf(SkillHost.lineKey(skill));
      if (pair == null) {
        return 1D;
      }
      Skill<?> partner = registry.getSkill(pair.other(skill.getId()));
      FuelBlock<?> fuel = partner == null ? null : SkillHost.of(partner).getFuel();
      if (fuel == null || !fuel.usable()) {
        return 1D;
      }
      FuelUse use = new FuelUse(player, upgrade);
      if (!fuel.canPay(use) || !fuel.pay(use)) {
        FuelLines.unpaid(player, partner);
        return 1D;
      }
      return overchargeStrength();
    }

    @Override
    public List<Id> sources(SkillUpgrade<?> upgrade) {
      return Lending.sources(upgrade);
    }

    @Override
    public Set<Id> fuses(SkillUpgrade<?> upgrade) {
      return Lending.fuses(upgrade);
    }

    @Override
    public boolean farmed(PlayerRef player, EntityRef entity) {
      return FarmRules.farmed(player, entity);
    }

    @Override
    public boolean farmed(BlockRef block) {
      return FarmRules.farmed(block);
    }

    @Override
    public boolean farmedHarvest(BlockRef crop) {
      return FarmRules.farmedHarvest(crop);
    }

    @Override
    public boolean fused(Adaptation<?> original) {
      return Lending.fused(original);
    }

    @Override
    public int lentLevel(Adaptation<?> original, ToIntFunction<Adaptation<?>> upgradeLevel) {
      return Lending.lentLevel(original, upgradeLevel);
    }

    @Override
    public Adaptation.@Nullable BlockActionContext lentContext(
        Adaptation<?> original, Function<Adaptation<?>, Adaptation.BlockActionContext> upgradeContext) {
      return Lending.lentContext(original, upgradeContext);
    }

    @Override
    public void landed(Adaptation<?> original, PlayerRef player) {
      Lending.landed(original, player);
    }

    @Override
    public double strength(Adaptation<?> original, PlayerRef player) {
      return Lending.strength(original, player);
    }

    @Override
    public MutationKit kit(Skill<?> skill) {
      return Kits.of(skill);
    }

    @Override
    public MutationKit kit(Id skill) {
      SkillRegistry registry = registry();
      Skill<?> found = registry == null ? null : registry.getAnySkill(skill);
      if (found == null) {
        throw new IllegalArgumentException("No registered skill has the id " + skill);
      }
      return Kits.of(found);
    }

    @Override
    public double overchargeStrength() {
      return AdaptConfig.get().getMutations().getOverchargeStrength();
    }

    @Override
    public String grantedLine(Adaptation<?> original, int level) {
      return SkillUpgrades.grantedLine(original, level);
    }

    @Override
    public double claimXp(SkillUpgrade<?> upgrade, PlayerRef player, double amount) {
      return UpgradeXp.claim(upgrade, player, amount);
    }

    @Override
    public boolean naturalMob(Skill<?> skill, PlayerRef player, EntityRef mob) {
      return UpgradeXp.naturalMob(XpTuning.of(skill), player, mob);
    }

    @Override
    public boolean realAttacker(Skill<?> skill, PlayerRef player, EntityRef damager) {
      return UpgradeXp.realAttacker(XpTuning.of(skill), player, damager);
    }

    @Override
    public boolean naturalBlock(Skill<?> skill, BlockRef block) {
      return UpgradeXp.naturalBlock(XpTuning.of(skill), block);
    }

    @Override
    public boolean naturalHarvest(Skill<?> skill, BlockRef crop) {
      return UpgradeXp.naturalHarvest(XpTuning.of(skill), crop);
    }

    @Override
    public boolean cue(Adaptation<?> source, SoundPalette palette, PlayerRef player, MutationCue cue) {
      boolean played = SkillUpgrades.SOUNDS.cue(player.uuid(), source.getId().toString(), palette, cue,
          SoundStage.following(source, player));
      if (played) {
        Presentation.run("upgrade glint", () -> MutationEffects.activate(source, player, source.getSkill().getColor(),
            Rgb.of(0xFFE1A0), cue));
      }
      return played;
    }

    @Override
    public LingeringSound linger(Adaptation<?> source, SoundPalette palette, EntityRef entity) {
      return SkillUpgrades.SOUNDS.linger(palette, SoundStage.following(source, entity));
    }

    @Override
    public @Nullable MutationTool<?> tool(ItemRef item) {
      return MutationTools.of(item);
    }

    @Override
    public @Nullable MutationTool<?> tool(Id id) {
      return MutationTools.find(id);
    }

    @Override
    public boolean isToolRecipe(Id recipe) {
      return MutationTools.isToolRecipe(recipe);
    }

    private @Nullable SkillRegistry registry() {
      AdaptServer server = core.getAdaptServer();
      return server == null ? null : server.getSkillRegistry();
    }
  }

  private static final class Settings implements AdaptSettings {
    private volatile @Nullable ParsedArmor armor;

    @Override
    public boolean advancements() {
      return AdaptConfig.get().isAdvancements();
    }

    @Override
    public boolean adaptationsInCreative() {
      return AdaptConfig.get().allowAdaptationsInCreative;
    }

    @Override
    public boolean particles() {
      return AdaptConfig.get().getEffects().isAestheticParticles();
    }

    @Override
    public boolean sounds() {
      return AdaptConfig.get().getEffects().isAestheticSounds();
    }

    @Override
    public boolean isGrowthBlacklisted(Id block) {
      return AdaptConfig.get().isGrowthBlacklisted(block);
    }

    @Override
    public Set<Id> growthBlacklist() {
      Set<Id> blocks = new HashSet<>();
      for (String block : AdaptConfig.get().getBlacklistedGrowableBlocks()) {
        Id id = Id.tryParse(block.toLowerCase(Locale.ROOT));
        if (id != null) {
          blocks.add(id);
        }
      }
      return Collections.unmodifiableSet(blocks);
    }

    @Override
    public double overchargeStrength() {
      return AdaptConfig.get().getMutations().getOverchargeStrength();
    }

    @Override
    public String activatorBlockName() {
      return AdaptConfig.get().adaptActivatorBlockName;
    }

    @Override
    public boolean progressionSounds() {
      return AdaptConfig.get().isProgressionSoundsEnabled();
    }

    @Override
    public boolean progressionParticles() {
      return AdaptConfig.get().isProgressionParticlesEnabled();
    }

    @Override
    public boolean hungerEffectPausesHunterAdaptations() {
      return AdaptConfig.get().isPreventHunterSkillsWhenHungerApplied();
    }

    @Override
    public boolean hardcoreResetOnDeath() {
      return AdaptConfig.get().isHardcoreResetOnPlayerDeath();
    }

    @Override
    public boolean hardcoreNoRefunds() {
      return AdaptConfig.get().isHardcoreNoRefunds();
    }

    @Override
    public boolean customModels() {
      return AdaptConfig.get().isCustomModels();
    }

    @Override
    public boolean menuBackButton() {
      return AdaptConfig.get().isGuiBackButton();
    }

    @Override
    public boolean escapeClosesAllMenus() {
      return AdaptConfig.get().isEscClosesAllGuis();
    }

    @Override
    public boolean isWorldBlacklisted(Id world) {
      return AdaptConfig.get().isWorldBlacklisted(world.toString());
    }

    @Override
    public boolean bonemealTracking() {
      return AdaptConfig.get().getXpIntegrity().isBonemealTrackingEnabled();
    }

    @Override
    public ArmorRules armorRules() {
      AdaptConfig.Armor section = AdaptConfig.get().getArmor();
      ParsedArmor parsed = armor;
      if (parsed != null && parsed.section() == section) {
        return parsed.rules();
      }
      synchronized (this) {
        parsed = armor;
        if (parsed == null || parsed.section() != section) {
          parsed = new ParsedArmor(section, ArmorRules.parse("adapt.toml armor", section.getExtraArmor(),
              section.getExcludedArmor(), AdaptCore.platform().host().registries(), AdaptEnvironment::warn));
          armor = parsed;
        }
        return parsed.rules();
      }
    }

    /** The armor lists parsed from one loaded config, so a reload parses and reports them again. */
    private record ParsedArmor(AdaptConfig.Armor section, ArmorRules rules) {
    }
  }
}
