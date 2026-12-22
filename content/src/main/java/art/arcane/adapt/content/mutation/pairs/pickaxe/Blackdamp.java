package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.brewing.BrewingLingering;
import art.arcane.adapt.content.adaptation.brewing.BrewingMixer;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.ProspectorsCharge;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * Pickaxes leading Brewing, second ability: a Prospector's Charge that goes off spends a quarter dose of a harmful
 * splash or lingering brew you brewed from your Alchemist's Bandolier and leaves a cloud of it in the hole, on hostile
 * mobs only. From level 2 a dosed mob already carrying another of your brews spreads them by Volatile Mix's rule; level
 * 3 loads two brews into one cloud.
 */
public final class Blackdamp extends PairAbility<Blackdamp.Config> {
  static final String LANG = "mutated.signature.pickaxe.brewing.second.";
  public static final PlayerPreference<Load> LOAD = PlayerPreference.of("load", Load.class, Load.FIRST_FOUND,
      loadChoices()).labelled(Text.key(LANG + "load"));
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private static final Set<Id> THROWN = Set.of(Potions.Type.SPLASH.material(), Potions.Type.LINGERING.material());
  private final Map<Long, Cloud> clouds = new ConcurrentHashMap<>();
  private final AtomicLong nextCloud = new AtomicLong();
  private Subscription detonated = Subscription.NONE;

  public Blackdamp(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
    requires(PickaxeSignals.EARTHSHAKER);
  }

  @Override
  protected void onRuntimeActivated() {
    detonated.cancel();
    detonated = ProspectorsCharge.onDetonated(this::on);
  }

  @Override
  public void unregister() {
    detonated.cancel();
    detonated = Subscription.NONE;
    for (Cloud cloud : List.copyOf(clouds.values())) {
      end(cloud);
    }
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, LOAD);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().cloudTicksByLevel, level) * 50L, 0), 1);
    statLore(v, level >= getConfig().twinLevel ? 2 : 1, 2);
  }

  private void on(ProspectorsCharge.Detonation detonation) {
    PlayerRef player = detonation.player();
    if (getActiveLevel(player) > 0 && (works(WitchsShelf.ID, player) || works(BrewingLingering.ID, player))) {
      fire(player, null, detonation.center().center(), false, detonation);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProspectorsCharge.Detonation detonation = context(ProspectorsCharge.Detonation.class);
    if (detonation == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BrewingDoses.Dose first = dose(player, chosen(player), Set.of());
    if (first == null) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = harmful(first.effects(), Set.of());
    Rgb color = BrewFx.color(first.bottle());
    BrewingDoses.take(player, first);
    Rgb mix = color;
    if (use.level() >= getConfig().twinLevel) {
      Set<Id> loaded = types(effects);
      BrewingDoses.Dose second = dose(player, Load.FIRST_FOUND, loaded);
      if (second != null) {
        effects.addAll(harmful(second.effects(), loaded));
        mix = BrewFx.color(second.bottle());
        BrewingDoses.take(player, second);
      }
    }
    Config c = getConfig();
    Loc center = detonation.center().center();
    double radius = detonation.radius() + c.extraRadius;
    int ticks = byLevel(c.cloudTicksByLevel, use.level());
    CloudPort port = CloudPort.current();
    EntityRef entity = port.spawnCloud(center, PotionContents.EMPTY.withColor(color), radius, ticks, player);
    if (entity != null) {
      port.setRadiusPerTick(entity, 0D);
    }
    Cloud cloud = new Cloud(nextCloud.incrementAndGet(), player, center, radius, ticks, use.level(), effects, entity);
    clouds.put(cloud.id, cloud);
    pulse(cloud);
    cloud.task = AdaptApi.scheduler().repeatAt(center, () -> pulse(cloud), c.pulseTicks, c.pulseTicks);
    cue(center, new FxCue(PickaxesDeclarations.CUE_BLACKDAMP, FxArgs.builder().color("potion", color).color("mix", mix)
            .number("radius", radius).integer("ticks", ticks).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx
            .particle(Particles.dust(color, 1.0F), c.fallbackMotes, 0D, 0D, 0D, radius * 0.5D, 0.01D)
            .sound(SPLASH_BREAK, 0.9F, 0.9F)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.2F, 0.8F));
    return Outcome.QUIET;
  }

  /**
   * Doses every hostile inside the cloud once per reapply delay with a lingering share of each lasting brew and its
   * instant brews on the first dose; from the mix level a mob already carrying another of the player's brews spreads
   * them once. Ends the cloud at its life or when its owner is gone.
   */
  void pulse(Cloud cloud) {
    Config c = getConfig();
    if (cloud.age > cloud.ticks || !cloud.owner.isValid()) {
      end(cloud);
      return;
    }
    double radius = cloud.radius;
    Set<Id> carried = types(cloud.effects);
    for (EntityRef entity : cloud.center.world().nearbyEntities(cloud.center.position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef living) || !living.isValid() || living.isDead()
          || living.location().distance(cloud.center) > radius || !WitchsShelf.hostile(living)
          || !TargetRules.harmable(this, cloud.owner, living)) {
        continue;
      }
      Integer last = cloud.dosed.get(living.uuid());
      if (last != null && cloud.age - last < c.reapplyTicks) {
        continue;
      }
      boolean mixes = cloud.level >= c.mixLevel && carriesOther(living, cloud.owner.uuid(), carried);
      List<EffectInstance> given = new ArrayList<>(cloud.effects.size());
      List<EffectInstance> instant = new ArrayList<>(1);
      for (EffectInstance effect : cloud.effects) {
        if (Brews.instant(effect.type())) {
          if (last == null) {
            instant.add(effect);
          }
          continue;
        }
        int lasting = effect.isInfinite() ? EffectInstance.INFINITE : Math.max(1, effect.durationTicks() / c.lingerDivisor);
        EffectInstance pulsed = EffectInstance.of(effect.type(), lasting, effect.amplifier());
        Brews.give(living, pulsed);
        EffectOwners.record(living, effect.type(), cloud.owner.uuid(), 0);
        given.add(pulsed);
      }
      if (!instant.isEmpty()) {
        Brews.dose(this, cloud.owner, living, instant);
        given.addAll(instant);
      }
      cloud.dosed.put(living.uuid(), cloud.age);
      if (!given.isEmpty()) {
        BrewHits.record(cloud.owner, living, given);
      }
      if (mixes && cloud.spread.add(living.uuid())) {
        BrewingMixer.volatileSpread(cloud.owner, living, c.mixRadius);
      }
    }
    cloud.age += c.pulseTicks;
  }

  /** Whether {@code living} carries an effect {@code owner} gave it that this cloud does not hold. */
  private static boolean carriesOther(LivingRef living, UUID owner, Set<Id> cloudTypes) {
    for (EffectInstance effect : living.effects()) {
      if (!cloudTypes.contains(effect.type()) && owner.equals(EffectOwners.owner(living, effect.type()))) {
        return true;
      }
    }
    return false;
  }

  private void end(Cloud cloud) {
    if (clouds.remove(cloud.id) == null) {
      return;
    }
    if (cloud.task != null) {
      cloud.task.cancel();
    }
    if (cloud.entity != null && cloud.entity.isValid()) {
      cloud.entity.remove();
    }
  }

  /**
   * The first loadable brew in the player's Bandolier that carries the chosen effect, or any loadable one when none
   * does or nothing is chosen, skipping brews that carry an effect in {@code exclude}; null when the Bandolier has none.
   */
  private static @Nullable BrewingDoses.Dose dose(PlayerRef player, Load load, Set<Id> exclude) {
    Predicate<ItemRef> any = (ItemRef item) -> loadable(item, player)
        && BrewingDoses.effects(item).stream().noneMatch((EffectInstance effect) -> exclude.contains(effect.type()));
    if (load.effect != null) {
      Predicate<ItemRef> chosen = any.and((ItemRef item) -> BrewingDoses.effects(item).stream()
          .anyMatch((EffectInstance effect) -> load.effect.equals(effect.type())));
      if (!AlchemistsBandolier.slots(player, chosen, 1).isEmpty()) {
        return BrewingDoses.findMatching(player, chosen);
      }
    }
    return AlchemistsBandolier.slots(player, any, 1).isEmpty() ? null : BrewingDoses.findMatching(player, any);
  }

  /** A splash or lingering potion the player brewed with a dose left and at least one harmful effect. */
  static boolean loadable(@Nullable ItemRef item, PlayerRef player) {
    return item != null && !item.isEmpty() && THROWN.contains(item.type()) && Brews.brewedBy(item, player)
        && Brews.anyHarmful(BrewingDoses.effects(item));
  }

  private static List<EffectInstance> harmful(List<EffectInstance> effects, Set<Id> skip) {
    List<EffectInstance> kept = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      if (Brews.harmful(effect.type()) && !skip.contains(effect.type())) {
        kept.add(effect);
      }
    }
    return kept;
  }

  private static Set<Id> types(List<EffectInstance> effects) {
    Set<Id> types = new HashSet<>();
    for (EffectInstance effect : effects) {
      types.add(effect.type());
    }
    return types;
  }

  /** The preference is saved on the mutation ability that holds this slot, not on the signature. */
  private Load chosen(PlayerRef player) {
    MutationSlot slot = getSlot();
    Adaptation<?> ability = AdaptApi.content().adaptation(slot.pair().child(slot.adaptationKey())).orElse(null);
    return ability == null ? LOAD.defaultValue() : ability.preference(player, LOAD);
  }

  private static List<PlayerPreference.Choice<Load>> loadChoices() {
    List<PlayerPreference.Choice<Load>> choices = new ArrayList<>();
    for (Load load : Load.values()) {
      choices.add(new PlayerPreference.Choice<>(load, Text.key(LANG + load.name().toLowerCase(Locale.ROOT)),
          load.effect == null ? Id.minecraft("splash_potion") : Id.minecraft("lingering_potion"), 1));
    }
    return choices;
  }

  /** Which brew a charge loads: the first harmful one found, or the first that carries one effect. */
  public enum Load {
    FIRST_FOUND(null), POISON("poison"), SLOWNESS("slowness"), WEAKNESS("weakness"), HARMING("instant_damage"),
    WITHER("wither"), MINING_FATIGUE("mining_fatigue"), DARKNESS("darkness"), BLINDNESS("blindness"),
    NAUSEA("nausea"), HUNGER("hunger");

    final @Nullable Id effect;

    Load(@Nullable String effect) {
      this.effect = effect == null ? null : Id.minecraft(effect);
    }
  }

  /** A charge's brew cloud and who it has dosed, at which cloud age. */
  static final class Cloud {
    final long id;
    final PlayerRef owner;
    final Loc center;
    final double radius;
    final int ticks;
    final int level;
    final List<EffectInstance> effects;
    final @Nullable EntityRef entity;
    final Map<UUID, Integer> dosed = new HashMap<>();
    final Set<UUID> spread = new HashSet<>();
    @Nullable TaskHandle task;
    int age;

    Cloud(long id, PlayerRef owner, Loc center, double radius, int ticks, int level, List<EffectInstance> effects,
          @Nullable EntityRef entity) {
      this.id = id;
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.ticks = ticks;
      this.level = level;
      this.effects = List.copyOf(effects);
      this.entity = entity;
    }
  }

  @ConfigDescription("A Prospector's Charge spends a quarter dose of a harmful brew from your Bandolier and leaves a cloud of it in the hole, on hostile mobs only.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the cloud lasts at levels 1, 2 and 3.", impact = "Higher values keep the hole dosed longer.")
    int[] cloudTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Blocks the cloud reaches past the blast radius.", impact = "Higher values catch mobs farther from the hole.")
    double extraRadius = 1D;
    @ConfigDoc(value = "Lowest level at which a mob carrying another of your brews spreads them by Volatile Mix's rule.", impact = "Lower values give the spread sooner.")
    int mixLevel = 2;
    @ConfigDoc(value = "Blocks a Volatile Mix spread reaches from the carrier.", impact = "Higher values spread to more of a pack.")
    double mixRadius = 4D;
    @ConfigDoc(value = "Lowest level at which a charge loads two brews into one cloud.", impact = "Lower values mix two brews sooner.")
    int twinLevel = 3;
    @ConfigDoc(value = "Ticks between cloud pulses.", impact = "Lower values catch mobs walking in sooner.")
    int pulseTicks = 5;
    @ConfigDoc(value = "Ticks before the cloud doses the same mob again, as vanilla's reapply delay.", impact = "Lower values refresh effects more often.")
    int reapplyTicks = 20;
    @ConfigDoc(value = "Each dose gives the brew's length divided by this, as a vanilla lingering cloud does.", impact = "Lower values give longer effects per dose.")
    int lingerDivisor = 4;
    @ConfigDoc(value = "Brew motes the plain fallback scatters through the hole.", impact = "Higher values show the cloud more densely without the client mod.")
    int fallbackMotes = 12;
  }
}
