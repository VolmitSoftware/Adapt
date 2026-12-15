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
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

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
  private final BrewingMixer mixer = new BrewingMixer(this, this::mixRules, this::mixed);

  public WitchsShelf() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("fermented_spider_eye"));
    BrewingBrews.recipesOf(getSkill(), BrewingBrews.HOSTILE).forEach(this::registerBrewingRecipe);
    registerItem(BrewingDeclarations.MIXED_SPLASH);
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

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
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
        if (duration > 20) {
          applied |= target.addEffect(EffectInstance.of(effect.type(), duration, effect.amplifier()).withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()));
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
