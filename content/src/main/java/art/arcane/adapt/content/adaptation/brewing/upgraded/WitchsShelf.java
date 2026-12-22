package art.arcane.adapt.content.adaptation.brewing.upgraded;

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.MixingRecipe;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.brewing.BrewingBrews;
import art.arcane.adapt.content.adaptation.brewing.BrewingMixer;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Bottled Blindness, Darkness, Decay, Fatigue, Hunger and Nausea fused: one unlock brews all six, a hostile brew you
 * throw reaches farther than a normal splash, and splash potions mix into one splash with every effect.
 */
public class WitchsShelf extends SkillUpgrade<WitchsShelf.Config> implements BrewingMixer.Mixes {
  public static final Id ID = Id.adapt("brewing/upgrade/witchs_shelf");

  private static final double VANILLA_SPLASH_RADIUS = 4D;
  private static final Rgb HEX = Rgb.of(0x4B2D6B);
  private static final Id SPLASH_POTION = Id.minecraft("splash_potion");
  private static final float THROW_LIFT_DEGREES = 20F;
  private static final double THROW_SPEED = 0.5D;
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WITHER = Id.minecraft("wither");
  private static final Id LINGERING_POTION = Id.minecraft("lingering_potion");
  private static final Map<UUID, Double> SCALED = new ConcurrentHashMap<>();
  private static final Map<UUID, Set<UUID>> SCALED_REACH = new ConcurrentHashMap<>();
  private static final Map<Id, BiConsumer<PlayerRef, LivingRef>> APPLY_LISTENERS = new ConcurrentHashMap<>();
  private final BrewingMixer mixer = new BrewingMixer(this, this::mixRules, this::mixed);

  public WitchsShelf() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("fermented_spider_eye"));
    BrewingBrews.recipesOf(getSkill(), BrewingBrews.HOSTILE).forEach(this::registerBrewingRecipe);
    registerItem(BrewingDeclarations.MIXED_SPLASH);
  }


  /** A hostile mob nobody tamed: never a player or a pet. */
  public static boolean hostile(@Nullable LivingRef target) {
    return target != null && target.isValid() && !target.isDead() && !(target instanceof PlayerRef)
        && target.has(EntityTrait.ENEMY) && target.tameOwner() == null;
  }

  /**
   * Widens the splash of the thrown potion {@code projectile} to {@code scale} times the vanilla radius: creatures
   * past vanilla's reach get its effects faded by distance, harmful ones only where the thrower may hurt them.
   */
  public static void splashRadius(UUID projectile, double scale) {
    SCALED.put(projectile, scale);
  }

  /** The radius {@code thrower}'s hostile splash reaches after Witch's Shelf widens a {@code base} radius. */
  public static double splashRadius(PlayerRef thrower, double base) {
    if (!(AdaptApi.content().adaptation(ID).orElse(null) instanceof WitchsShelf shelf)) {
      return base;
    }
    int level = shelf.getActiveLevel(thrower);
    return level <= 0 ? base : base + shelf.getSplashRadius(level) - VANILLA_SPLASH_RADIUS;
  }

  /** Tells {@code listener} about each mob the widened splash gives Poison or Wither, under {@code key}. */
  public static void onApply(Id key, BiConsumer<PlayerRef, LivingRef> listener) {
    APPLY_LISTENERS.put(key, listener);
  }

  /**
   * Breaks {@code potion}, a splash or lingering potion, at {@code at} as thrown by {@code shooter}, so vanilla splash,
   * PvP and protection rules apply, reaching {@code radius} blocks; null when it is no thrown potion or cannot launch.
   */
  public static @Nullable ProjectileRef splashAt(PlayerRef shooter, Loc at, ItemRef potion, double radius) {
    if (potion == null || potion.isEmpty()
        || (!SPLASH_POTION.equals(potion.type()) && !LINGERING_POTION.equals(potion.type()))) {
      return null;
    }
    ItemRef thrown = potion.copyWithAmount(1);
    ProjectileRef launched = shooter.launchProjectile(potion.type(), (ProjectileRef projectile) -> projectile.setItem(thrown));
    if (launched == null) {
      return null;
    }
    launched.teleport(at, TeleportCause.PLUGIN);
    launched.setVelocity(new Vec3(0D, -1D, 0D));
    splashRadius(launched.uuid(), radius / VANILLA_SPLASH_RADIUS);
    return launched;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, BrewingBrews.HOSTILE.size(), 1);
    statLore(v, Format.f(getSplashRadius(level), 1), 2);
    statLore(v, getMixEffects(level), 3);
    statLore(v, Format.pc(getMixDuration(level), 0), 4);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    mixer.watch(e);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(BrewEvent e) {
    mixer.intercept(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    if (e.brewerId() == null || !isBrewingRecipe(Id.parseAdapt(e.recipeId()))) {
      return;
    }
    PlayerRef brewer = AdaptApi.platform().host().player(e.brewerId());
    if (brewer != null && getActiveLevel(brewer) > 0) {
      cue(brewer, MutationCue.WORK);
    }
  }

  /** A registered mixed splash is a plain item to the game, so throwing it launches the splash potion it carries. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if ((e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)
        || !BrewingDeclarations.MIXED_SPLASH.is(e.item())) {
      return;
    }
    e.setCancelled(true);
    PlayerRef thrower = e.player();
    ItemRef held = e.item();
    Optional<PotionContents> contents = held.potionContents();
    if (contents.isEmpty()) {
      return;
    }
    ItemRef splash = AdaptApi.platform().host().items().create(SPLASH_POTION, 1);
    splash.setPotionContents(contents.get());
    Loc eye = thrower.eyeLocation();
    Vec3 velocity = Vec3.fromRotation(eye.yaw(), eye.pitch() - THROW_LIFT_DEGREES).normalize().multiply(THROW_SPEED)
        .add(thrower.velocity().withY(0D));
    ProjectileRef thrown = thrower.launchProjectile(SPLASH_POTION, (ProjectileRef potion) -> {
      potion.setItem(splash);
      potion.setVelocity(velocity);
    });
    if (thrown == null) {
      return;
    }
    if (thrower.gameMode() != GameMode.CREATIVE) {
      if (e.hand() == Hand.OFF_HAND) {
        thrower.inventory().setOffHand(AdaptApi.platform().host().items().empty());
      } else {
        thrower.inventory().setMainHand(AdaptApi.platform().host().items().empty());
      }
    }
    fx(thrower.location(), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, thrower).sound(Sounds.ENTITY_WITCH_THROW, 0.5F, 0.4F);
  }

  @Handle(priority = EventPriority.HIGH)
  public void scale(PotionSplashEvent e) {
    Double scale = SCALED.remove(e.potion().uuid());
    if (scale == null || e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower)) {
      return;
    }
    double radius = VANILLA_SPLASH_RADIUS * scale;
    Loc center = e.potion().location();
    Set<UUID> reached = ConcurrentHashMap.newKeySet();
    for (EntityRef entity : e.potion().nearbyEntities(radius, radius / 2D, radius)) {
      if (!(entity instanceof LivingRef target) || e.affected().containsKey(target)
          || target.uuid().equals(thrower.uuid())) {
        continue;
      }
      double distance = target.location().distance(center);
      if (distance >= radius) {
        continue;
      }
      boolean harmable = canDamageTarget(thrower, target);
      double intensity = 1D - (distance / radius);
      for (EffectInstance effect : e.effects()) {
        if (!harmable && Brews.harmful(effect.type())) {
          continue;
        }
        int duration = (int) ((intensity * effect.durationTicks()) + 0.5D);
        if (duration > 20 && target.addEffect(EffectInstance.of(effect.type(), duration, effect.amplifier())
            .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()))) {
          reached.add(target.uuid());
          applied(thrower, target, effect.type());
        }
      }
    }
    if (!reached.isEmpty()) {
      SCALED_REACH.put(e.potion().uuid(), reached);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    Set<UUID> scaledReach = SCALED_REACH.remove(e.potion().uuid());
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower)) {
      return;
    }
    int level = getActiveLevel(thrower);
    if (level <= 0) {
      return;
    }
    Set<Id> hostile = BrewingBrews.effectTypesOf(getBrewingRecipes());
    List<EffectInstance> effects = new ArrayList<>();
    for (EffectInstance effect : e.effects()) {
      if (hostile.contains(effect.type())) {
        effects.add(effect);
      }
    }
    if (effects.isEmpty()) {
      return;
    }

    double radius = getSplashRadius(level);
    Loc center = e.potion().location();
    int reached = 0;
    for (EntityRef entity : e.potion().nearbyEntities(radius, radius / 2D, radius)) {
      if (!(entity instanceof LivingRef target) || e.affected().containsKey(target)
          || (scaledReach != null && scaledReach.contains(target.uuid()))
          || target.uuid().equals(thrower.uuid()) || !canDamageTarget(thrower, target)) {
        continue;
      }
      double distance = target.location().distance(center);
      if (distance >= radius) {
        continue;
      }
      double intensity = 1D - (distance / radius);
      boolean applied = false;
      for (EffectInstance effect : effects) {
        int duration = (int) ((intensity * effect.durationTicks()) + 0.5D);
        if (duration > 20 && target.addEffect(EffectInstance.of(effect.type(), duration, effect.amplifier()).withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()))) {
          applied = true;
          applied(thrower, target, effect.type());
        }
      }
      if (applied) {
        reached++;
      }
    }
    if (reached <= 0) {
      return;
    }
    addStat(thrower, "brewing.witchs-shelf.targets-reached", reached);
    cue(center, new FxCue(BrewingDeclarations.Cues.SPLASH_RING, FxArgs.builder().number("radius", radius)
            .color("color", HEX).build()), FxPriority.COMBAT, FxKind.AESTHETIC, thrower, (FxEmitter fallback) -> {
      GearRigs.crown(this, center, 0.4D, radius, 0.7D, GearRigs.glass(HEX), 12, FxKind.AESTHETIC, thrower, GearRigs.FALLBACK);
      fallback.particle(Particles.WITCH, 4, 0, 0.3D, 0, radius / 3D, 0.02D);
    });
    cue(thrower, MutationCue.FIGHT);
  }

  private static void applied(PlayerRef thrower, LivingRef target, Id effect) {
    if (POISON.equals(effect) || WITHER.equals(effect)) {
      for (BiConsumer<PlayerRef, LivingRef> listener : APPLY_LISTENERS.values()) {
        listener.accept(thrower, target);
      }
    }
  }

  @Override
  public List<MixingRecipe> getMixingRecipes() {
    return BrewingMixer.recipes(this, getMaxLevel());
  }

  @Override
  public BrewingMixer.Rules mixRules(int level) {
    return new BrewingMixer.Rules(SPLASH_POTION, getMixEffects(level), getMixDuration(level),
        getConfig().mixBrewTicks, Text.key("adapt.upgrade.brewing.witchs_shelf.mix_name").resolve(), HEX, true);
  }

  int getMixEffects(int level) {
    return level >= getMaxLevel() ? getConfig().mixEffectsTopLevel : getConfig().mixEffects;
  }

  double getMixDuration(int level) {
    return getConfig().mixDurationBase + (level * getConfig().mixDurationPerLevel);
  }

  private void mixed(PlayerRef brewer, BlockRef block) {
    if (BrewingDeclarations.registered()) {
      block.brewingStand().ifPresent(this::bottleMix);
    }
    AdaptApi.players().find(brewer.uuid()).ifPresent((PlayerProfile profile) -> profile.addStat("brewing.witchs-shelf.splashes-mixed", 1));
    cue(block.location().add(0.5D, 0.6D, 0.5D), new FxCue(BrewingDeclarations.Cues.MIX_POUR,
            FxArgs.builder().color("color", HEX).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, brewer,
        (FxEmitter fallback) -> {
          GearRigs.stroke(BrushPath.WISP, this, block.location().add(0.5D, 0.6D, 0.5D), Vec3.UP, 0.7D, 0.25D, GearRigs.glass(HEX), 10, FxKind.AESTHETIC, brewer,
              GearRigs.FALLBACK);
          fallback.particle(Particles.WITCH, 3, 0, 0.3D, 0, 0.25D, 0.02D);
        });
    cue(brewer, MutationCue.WORK);
  }

  /** Moves the poured mix into a registered mixed splash bottle, which keeps the mix's effects, colour and name. */
  private void bottleMix(BrewingStandRef stand) {
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef bottle = stand.bottle(slot);
      Optional<PotionContents> contents = bottle.potionContents();
      if (bottle.isEmpty() || !bottle.type().equals(SPLASH_POTION) || contents.isEmpty()) {
        continue;
      }
      ItemRef mixed = BrewingDeclarations.MIXED_SPLASH.create(1);
      mixed.setPotionContents(contents.get());
      stand.setBottle(slot, mixed);
      return;
    }
  }

  double getSplashRadius(int level) {
    return VANILLA_SPLASH_RADIUS + getConfig().extraRadiusBase + (level * getConfig().extraRadiusPerLevel);
  }

  @ConfigDescription("Brew all six hostile potions, your hostile splashes reach farther, and splash potions mix.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Blocks added to the splash radius before level scaling.", impact = "Higher values widen every hostile splash.")
    double extraRadiusBase = 0.5;
    @ConfigDoc(value = "Blocks added to the splash radius per level.", impact = "Higher values reward higher levels more.")
    double extraRadiusPerLevel = 1.0;
    @ConfigDoc(value = "Effects one mixed splash may carry below the top level.", impact = "Higher values let more potions go into one mix.")
    int mixEffects = 2;
    @ConfigDoc(value = "Effects one mixed splash may carry at the top level.", impact = "Higher values let more potions go into one mix at the top level.")
    int mixEffectsTopLevel = 3;
    @ConfigDoc(value = "Share of each effect's duration a mix keeps before level scaling.", impact = "Higher values make mixed effects last longer.")
    double mixDurationBase = 0.5;
    @ConfigDoc(value = "Share of each effect's duration a mix keeps, added per level.", impact = "Higher values reward higher levels more.")
    double mixDurationPerLevel = 0.1;
    @ConfigDoc(value = "Ticks a mix takes to brew.", impact = "Lower values finish every mix sooner.")
    int mixBrewTicks = 400;
  }
}
