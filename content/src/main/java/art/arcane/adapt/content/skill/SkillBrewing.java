/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.XpSource;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.content.fx.FieldVolumeRig;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.adaptation.brewing.BrewingAbsorption;
import art.arcane.adapt.content.adaptation.brewing.BrewingBlindness;
import art.arcane.adapt.content.adaptation.brewing.BrewingDarkness;
import art.arcane.adapt.content.adaptation.brewing.BrewingDecay;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.brewing.BrewingFatigue;
import art.arcane.adapt.content.adaptation.brewing.BrewingHaste;
import art.arcane.adapt.content.adaptation.brewing.BrewingHealthBoost;
import art.arcane.adapt.content.adaptation.brewing.BrewingHunger;
import art.arcane.adapt.content.adaptation.brewing.BrewingLingering;
import art.arcane.adapt.content.adaptation.brewing.BrewingNausea;
import art.arcane.adapt.content.adaptation.brewing.BrewingResistance;
import art.arcane.adapt.content.adaptation.brewing.BrewingSaturation;
import art.arcane.adapt.content.adaptation.brewing.BrewingSuperHeated;
import art.arcane.adapt.content.adaptation.brewing.PoisonersRack;
import art.arcane.adapt.content.adaptation.brewing.TonicRack;
import art.arcane.adapt.content.adaptation.brewing.blocks.BrewingFuel;
import art.arcane.adapt.content.adaptation.brewing.upgraded.Apothecary;
import art.arcane.adapt.content.adaptation.brewing.upgraded.MasterDistiller;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class SkillBrewing extends SimpleSkill<SkillBrewing.Config> {
  private static final int MIX_PRUNE_SIZE = 256;
  /** The brew each creature is under, by the masterworked brewer who threw it. */
  private final Map<UUID, Mix> mixes = new ConcurrentHashMap<>();
  public static final Id ID = Id.adapt("brewing");
  private final XpSource drink = xpSource("drink", Text.key("adapt.xp_guide.brewing.drink"));
  private final XpSource splash = xpSource("splash", Text.key("adapt.xp_guide.brewing.splash"));
  private static final Id BREWING_STAND = Id.minecraft("brewing_stand");
  private static final Set<Id> THROWN_BOTTLES = Set.of(Potions.Type.SPLASH.material(), Potions.Type.LINGERING.material());
  private static final Set<Id> EXCLUDED_BASE_POTIONS = Set.of(Id.minecraft("water"), Id.minecraft("mundane"),
      Id.minecraft("thick"), Id.minecraft("awkward"));
  private final Cooldowns cooldowns = cooldowns();

  public SkillBrewing() {
    super(ID);
    registerConfiguration(Config.class);
    setColor(SkillMaterial.BREWING.primary());
    setInterval(5851);
    setIcon(Id.minecraft("lingering_potion"));
    registerAdaptation(BrewingLingering.ID, BrewingLingering::new); // Features
    registerAdaptation(BrewingSuperHeated.ID, BrewingSuperHeated::new);
    registerAdaptation(BrewingAbsorption.ID, BrewingAbsorption::new); // Brews
    registerAdaptation(BrewingBlindness.ID, BrewingBlindness::new);
    registerAdaptation(BrewingDarkness.ID, BrewingDarkness::new);
    registerAdaptation(BrewingDecay.ID, BrewingDecay::new);
    registerAdaptation(BrewingFatigue.ID, BrewingFatigue::new);
    registerAdaptation(BrewingHaste.ID, BrewingHaste::new);
    registerAdaptation(BrewingHealthBoost.ID, BrewingHealthBoost::new);
    registerAdaptation(BrewingHunger.ID, BrewingHunger::new);
    registerAdaptation(BrewingNausea.ID, BrewingNausea::new);
    registerAdaptation(BrewingResistance.ID, BrewingResistance::new);
    registerAdaptation(BrewingSaturation.ID, BrewingSaturation::new);
    registerMutationKit(MutationKit.builder()
        .words(Text.key("adapt.mutated.noun.brewing"), Text.key("adapt.mutated.adjective.brewing"))
        .fuel(BrewingFuel::new)
        .toolUpgrade(MasterDistiller.ID, MasterDistiller::new, List.of(BrewingLingering.ID, BrewingSuperHeated.ID), Set.of())
        .upgrade(WitchsShelf.ID, WitchsShelf::new,
            List.of(BrewingBlindness.ID, BrewingDarkness.ID, BrewingDecay.ID, BrewingFatigue.ID, BrewingHunger.ID, BrewingNausea.ID), Set.of())
        .upgrade(Apothecary.ID, Apothecary::new,
            List.of(BrewingAbsorption.ID, BrewingHealthBoost.ID, BrewingResistance.ID, BrewingSaturation.ID), Set.of())
        .sounds(SoundPalette.of(Id.minecraft("entity.splash_potion.break"), Id.minecraft("item.bottle.fill"),
            Id.minecraft("entity.generic.drink"), Id.minecraft("block.bubble_column.bubble_pop")))
        .tint(Rgb.of(0xd8a8e8))
        // The Alchemist's Bandolier picks its potion.
        .build());

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("potion")).key("challenge_brew_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED).child(AdaptAdvancement.builder()
            .icon(Id.minecraft("potion"))
            .key("challenge_brew_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_brew_1k", "brewing.consumed", 1000, () -> getConfig().challengeBrew1k);
    registerMilestone("challenge_brew_5k", "brewing.consumed", 5000, () -> getConfig().challengeBrew1k * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("splash_potion")).key("challenge_brewsplash_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED).child(AdaptAdvancement.builder()
            .icon(Id.minecraft("splash_potion"))
            .key("challenge_brewsplash_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_brewsplash_1k", "brewing.splashes", 1000, () -> getConfig().challengeBrewSplash1k);
    registerMilestone("challenge_brewsplash_5k", "brewing.splashes", 5000, () -> getConfig().challengeBrewSplash1k * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("brewing_stand")).key("challenge_brew_stands_10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("blaze_rod"))
            .key("challenge_brew_stands_50")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_brew_stands_10", "brewing.stands.placed", 10, () -> getConfig().challengeBrew1k);
    registerMilestone("challenge_brew_stands_50", "brewing.stands.placed", 50, () -> getConfig().challengeBrew1k * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("glowstone_dust")).key("challenge_brew_strong_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("dragon_breath"))
            .key("challenge_brew_strong_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_brew_strong_25", "brewing.strong", 25, () -> getConfig().challengeBrew1k);
    registerMilestone("challenge_brew_strong_250", "brewing.strong", 250, () -> getConfig().challengeBrew1k * 2);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("splash_potion")).key("challenge_brew_splash_hits_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("lingering_potion"))
            .key("challenge_brew_splash_hits_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_brew_splash_hits_50", "brewing.splash.hits", 50, () -> getConfig().challengeBrewSplash1k);
    registerMilestone("challenge_brew_splash_hits_500", "brewing.splash.hits", 500, () -> getConfig().challengeBrewSplash1k * 2);
    registerMastery(PoisonersRack.ID, Text.key("adapt.skill.brewing.mastery.poisoners_rack"), PoisonersRack.MEMBERS,
        new Mastery.Voice(Id.minecraft("entity.splash_potion.break"), 0.7F));
    registerMastery(TonicRack.ID, Text.key("adapt.skill.brewing.mastery.tonic_rack"), TonicRack.MEMBERS,
        new Mastery.Voice(Id.minecraft("entity.generic.drink"), 1.1F));
  }

  private void handleCooldown(PlayerRef p, Runnable runnable) {
    if (!cooldowns.isReady(p.uuid(), getConfig().cooldownDelay)) {
      return;
    }
    cooldowns.mark(p.uuid());
    runnable.run();
  }

  @Handle(priority = EventPriority.HIGH)
  public void keepDoses(PlayerItemConsumeEvent e) {
    if (BrewingDoses.opened(e.item())) {
      e.setCancelled(true);
      HudStatus.show(e.player(), TextFormat.GRAY + Text.key("adapt.brewing.doses.opened").resolve());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void keepThrownDoses(PlayerInteractEvent e) {
    ItemRef item = e.item();
    if (e.action().isRightClick() && item != null && THROWN_BOTTLES.contains(item.type()) && BrewingDoses.opened(item)) {
      e.setUseItem(UseResult.DENY);
      HudStatus.show(e.player(), TextFormat.GRAY + Text.key("adapt.brewing.doses.opened").resolve());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> {
      Optional<PotionContents> found = e.item().potionContents();
      if (found.isEmpty()) {
        return;
      }
      PotionContents potion = found.get();

      if (!isBrewed(potion)) {
        return;
      }
      Id baseType = potion.potion();

      boolean upgraded = isUpgraded(baseType);
      addStat(p, "brewing.consumed", 1);
      if (upgraded) {
        addStat(p, "brewing.strong", 1);
      }

      double xp = drinkXp(getConfig().splashXP, getConfig().splashMultiplier,
          sumPotionEffects(potion.customEffects()), getConfig().drinkEffectPowerCap, upgraded);
      handleCooldown(p, () -> {
        drink.award(p, p.location(), xp);
        Rgb tint = potion.color();
        fx(p.location().add(0.0D, 1.0D, 0.0D), FxPriority.AMBIENT, FxKind.AESTHETIC, p)
            .dustBurst(tint, 5, 0.3D, 1.0F)
            .sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.3F, 1.4F);
      });
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    if (e.potion().shooter() instanceof PlayerRef p) {
      shouldReturnForPlayer(p, e, () -> {
        Optional<PotionContents> found = e.item().potionContents();
        if (found.isEmpty()) {
          return;
        }
        PotionContents potion = found.get();
        if (!isBrewed(potion)) {
          return;
        }
        PlayerProfile a = getPlayer(p);
        addStat(p, "brewing.splashes", 1);
        addStat(p, "brewing.splash.hits", e.affected().size());
        double effectPower = sumPotionEffects(e.effects());
        handleCooldown(p, () -> {
          Loc loc = e.potion().location();
          splash.award(a.player(), loc, getConfig().splashXP + (getConfig().splashMultiplier * effectPower));
          Rgb tint = potion.color();
          timeline(loc, FxKind.AESTHETIC, a.player())
              .duration(4)
              .priority(FxPriority.TRANSITION)
              .cullRadius(24.0D)
              .frame((f, tick, progress) -> {
                f.dustRing(tint, 0.2D + (2.0D * progress), 16, 1.1F);
                if (tick == 0) {
                  f.sound(Sounds.BLOCK_GLASS_BREAK, 0.4F, 1.5F);
                }
              })
              .start();
        });
      });
    }
  }

  /** Tonic Rack: once the drink's effects land, the tonics it gave run a share longer. */
  @Handle(priority = EventPriority.MONITOR)
  public void onTonic(PlayerItemConsumeEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || !mastery(p, TonicRack.ID)) {
      return;
    }
    List<EffectInstance> drunk = Brews.effects(e.item());
    if (!drunk.isEmpty()) {
      AdaptApi.scheduler().runEntity(p, () -> TonicRack.lengthen(p, drunk, getConfig().tonicRackDurationBonus), 1);
    }
  }

  /** Poisoner's Rack: a splash of one of the six harmful brews leaves a cloud behind. */
  @Handle(priority = EventPriority.MONITOR)
  public void onPoisonersSplash(PotionSplashEvent e) {
    if (!(e.potion().shooter() instanceof PlayerRef p) || !mastery(p, PoisonersRack.ID) || getAdaptations().isEmpty()) {
      return;
    }
    List<EffectInstance> cloud = PoisonersRack.cloudEffects(Brews.effects(e.item()), getConfig().poisonersRackDoseFraction);
    if (cloud.isEmpty()) {
      return;
    }
    Loc center = e.potion().location();
    double radius = getConfig().poisonersRackCloudRadius;
    Rgb tint = BrewFx.color(e.item());
    int ticks = Math.max(1, (int) (getConfig().poisonersRackCloudMillis / 50L));
    PoisonersRack.leave(getAdaptations().getFirst(), p, center, cloud, radius, ticks);
    cue(center, new FxCue(BrewingDeclarations.Cues.POISONERS_CLOUD, FxArgs.builder().color("color", tint)
            .number("radius", radius).integer("ticks", ticks).build()), FxPriority.AMBIENT, FxKind.FUNCTIONAL, p,
        (FxEmitter fallback) -> FxTimeline.at(this, center, FxKind.FUNCTIONAL, p).duration(ticks)
            .frame((FxEmitter fx, int tick, double progress) -> {
              if (tick % 10 == 0) {
                FieldVolumeRig.fill(fx, BrewFx.swirl(tint), radius, 0.2D, 6);
              }
            }).start());
  }

  /** The masterwork perk: a splash of the thrower's own brew marks each creature it lands on, or sets off the brew already there. */
  @Handle(priority = EventPriority.MONITOR)
  public void onVolatileSplash(PotionSplashEvent e) {
    if (!(e.potion().shooter() instanceof PlayerRef p) || !masterworked(p) || !Brews.brewedBy(e.item(), p)) {
      return;
    }
    List<EffectInstance> effects = Brews.effects(e.item());
    for (LivingRef target : e.affected().keySet()) {
      mix(p, target, effects, e.potion().uuid());
    }
  }

  /** The masterwork perk for a lingering cloud of the thrower's own brew. */
  @Handle(priority = EventPriority.MONITOR)
  public void onVolatileCloud(AreaEffectCloudApplyEvent e) {
    if (!(e.source() instanceof PlayerRef p) || !masterworked(p) || !p.uuid().equals(Brews.cloudBrewer(e.cloud()))) {
      return;
    }
    PotionContents contents = e.basePotion() == null ? PotionContents.EMPTY : PotionContents.of(e.basePotion());
    List<EffectInstance> effects = Brews.effects(contents.withCustomEffects(e.customEffects()));
    for (LivingRef target : e.affected()) {
      mix(p, target, effects, e.cloud().uuid());
    }
  }

  /**
   * Marks {@code target} as under this brew, or, when it is still under a different brew of the same brewer, sets both
   * off: every creature within reach gets both brews one level stronger for the burst time. With the capstone the same
   * brew from another bottle or cloud ({@code source}) sets itself off too, wider and stronger by its own numbers.
   */
  private void mix(PlayerRef brewer, LivingRef target, List<EffectInstance> effects, UUID source) {
    if (effects.isEmpty() || target.uuid().equals(brewer.uuid())) {
      return;
    }
    long now = System.currentTimeMillis();
    String brew = brewKey(effects);
    Mix prior = mixes.get(target.uuid());
    boolean same = prior != null && prior.brew().equals(brew);
    boolean twice = same && !prior.source().equals(source) && capstone(brewer);
    if (prior == null || prior.until() < now || !prior.brewer().equals(brewer.uuid()) || same && !twice) {
      if (mixes.size() > MIX_PRUNE_SIZE) {
        mixes.values().removeIf((Mix mix) -> mix.until() < now);
      }
      mixes.put(target.uuid(), new Mix(brewer.uuid(), brew, List.copyOf(effects), now + lastingMillis(effects), source));
      return;
    }
    mixes.remove(target.uuid());
    Adaptation<?> gate = getAdaptations().isEmpty() ? null : getAdaptations().getFirst();
    if (gate == null) {
      return;
    }
    List<EffectInstance> burst = new ArrayList<>(prior.effects().size() + effects.size());
    int burstTicks = Math.max(1, (int) (getConfig().masterworkMixMillis / 50L));
    int levels = twice ? getConfig().capstoneSameBrewLevels : 1;
    if (!twice) {
      for (EffectInstance effect : prior.effects()) {
        burst.add(volatileEffect(effect, burstTicks, levels));
      }
    }
    for (EffectInstance effect : effects) {
      burst.add(volatileEffect(effect, burstTicks, levels));
    }
    double radius = twice ? getConfig().capstoneSameBrewRadius : getConfig().masterworkMixRadius;
    Loc center = target.location();
    Brews.dose(gate, brewer, target, burst);
    for (EntityRef near : target.nearbyEntities(radius, radius, radius)) {
      if (near instanceof LivingRef living && living.location().distanceSquared(center) <= radius * radius) {
        AdaptApi.scheduler().runEntity(living, () -> Brews.dose(gate, brewer, living, burst));
      }
    }
    fx(center.add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, brewer)
        .particle(Particles.CLOUD, 30, 0, 0, 0, radius * 0.4D, 0.05D)
        .chord(Sounds.BLOCK_GLASS_BREAK, 1F, 0.6F, Sounds.BLOCK_BREWING_STAND_BREW, 1F, 1.6F);
  }

  /** A brew's effect {@code levels} stronger for the burst; one that acts at once keeps acting at once. */
  private static EffectInstance volatileEffect(EffectInstance effect, int burstTicks, int levels) {
    int ticks = Brews.instant(effect.type()) ? effect.durationTicks() : burstTicks;
    return EffectInstance.of(effect.type(), ticks, effect.amplifier() + levels);
  }

  /** How long a creature counts as under a brew: its longest effect, and the mix window for one that acts at once. */
  private long lastingMillis(List<EffectInstance> effects) {
    long longest = Math.max(0L, getConfig().masterworkMixWindowMillis);
    for (EffectInstance effect : effects) {
      if (!Brews.instant(effect.type()) && !effect.isInfinite()) {
        longest = Math.max(longest, effect.durationTicks() * 50L);
      }
    }
    return longest;
  }

  /** Two brews are the same brew when they carry the same effect types. */
  private static String brewKey(List<EffectInstance> effects) {
    List<String> types = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      types.add(effect.type().toString());
    }
    Collections.sort(types);
    return String.join(",", types);
  }

  /** A brew on a creature; {@code source} is the bottle or cloud that put it there. */
  private record Mix(UUID brewer, String brew, List<EffectInstance> effects, long until, UUID source) {
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    if (!masterworked) {
      mixes.values().removeIf((Mix mix) -> mix.brewer().equals(player.uuid()));
    }
  }

  @Override
  public Map<String, String> masteryPerkValues(Id mastery) {
    if (TonicRack.ID.equals(mastery)) {
      return Map.of("share", Format.pc(getConfig().tonicRackDurationBonus, 0));
    }
    if (PoisonersRack.ID.equals(mastery)) {
      return Map.of("radius", Format.f(getConfig().poisonersRackCloudRadius, 0),
          "time", Format.duration((double) getConfig().poisonersRackCloudMillis, 0));
    }
    return Map.of();
  }

  @Override
  public Map<String, String> masterworkCapstoneValues() {
    return Map.of("radius", Format.f(getConfig().capstoneSameBrewRadius, 0), "levels", Format.f(getConfig().capstoneSameBrewLevels));
  }

  @Override
  public Map<String, String> masterworkPerkValues() {
    return Map.of("radius", Format.f(getConfig().masterworkMixRadius, 0),
        "time", Format.duration((double) getConfig().masterworkMixMillis, 0));
  }

  /** A potion with an effect: a brewed base type or custom effects, not water, mundane, thick or awkward. */
  public static boolean isBrewed(PotionContents potion) {
    return !isBasePotionExcluded(potion.potion()) || !potion.customEffects().isEmpty();
  }

  private static boolean isBasePotionExcluded(Id baseType) {
    return baseType == null || EXCLUDED_BASE_POTIONS.contains(baseType);
  }

  private static boolean isUpgraded(Id baseType) {
    return baseType != null && baseType.path().startsWith("strong_");
  }

  static double drinkXp(double baseXp, double multiplier, double customEffectPower, double powerCap, boolean upgraded) {
    double upgradeBonus = upgraded ? 50 : 25;
    return baseXp + multiplier * (Math.min(customEffectPower, Math.max(0D, powerCap)) + upgradeBonus);
  }

  private double sumPotionEffects(Iterable<EffectInstance> effects) {
    double sum = 0D;
    for (EffectInstance effect : effects) {
      sum += (effect.amplifier() + 1) * (effect.durationTicks() / 20D);
    }
    return sum;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    shouldReturnForPlayer(e.player(), e, () -> {
      if (e.block().type().equals(BREWING_STAND)) {
        BlockOwners.setOwner(e.block(), e.player().uuid());
        addStat(e.player(), "brewing.stands.placed", 1);
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    if (e.kind() != InventoryKind.BREWING) {
      return;
    }

    BlockRef block = e.holderBlock();
    if (block == null) return;
    if (!block.type().equals(BREWING_STAND)) return;

    PlayerRef player = e.player();
    shouldReturnForPlayer(player, e, () -> {
      if (BlockOwners.owner(block).isEmpty()) {
        BlockOwners.setOwner(block, player.uuid());
      }
      BlockOwners.owner(block).map(SkillBrewing::ownerName).ifPresent((String name) -> HudStatus.show(player,
          TextFormat.GRAY + Text.key("adapt.brewing.stand.owner").with("owner", name).resolve(player)));
    });
  }

  private static String ownerName(UUID owner) {
    PlayerRef online = AdaptApi.platform().host().player(owner);
    return online != null ? online.name() : AdaptApi.platform().host().knownPlayerName(owner);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    shouldReturnForPlayer(e.player(), e, () -> {
      if (!e.block().type().equals(BREWING_STAND)) {
        return;
      }
      BlockOwners.clearOwner(e.block());
    });
  }


  protected static class Config extends SkillConfig {
    @ConfigDoc(value = "Controls Challenge Brew1k for the Brewing skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeBrew1k = 1000;
    @ConfigDoc(value = "Controls Challenge Brew Splash1k for the Brewing skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double challengeBrewSplash1k = 1000;
    @ConfigDoc(value = "Controls Splash XP for the Brewing skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double splashXP = 100;
    @ConfigDoc(value = "Controls Cooldown Delay for the Brewing skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long cooldownDelay = 2500;
    @ConfigDoc(value = "Controls Splash Multiplier for the Brewing skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double splashMultiplier = 0.4;
    @ConfigDoc(value = "Most custom-effect power, the sum of (amplifier + 1) times seconds, that counts toward drink XP.", impact = "Lower values keep lengthened potions from paying much more than plain ones.")
    double drinkEffectPowerCap = 100D;
    @ConfigDoc(value = "Masterwork: blocks around the creature a set-off mix spreads both brews.", impact = "Higher values reach more creatures.")
    double masterworkMixRadius = 6D;
    @ConfigDoc(value = "Masterwork: milliseconds a set-off mix's stronger effects last.", impact = "Higher values keep the stronger effects for longer.")
    long masterworkMixMillis = 5000L;
    @ConfigDoc(value = "Masterwork: milliseconds a creature counts as under a brew that acts at once, such as Harming.", impact = "Higher values give more time to land the second brew.")
    long masterworkMixWindowMillis = 3000L;
    @ConfigDoc(value = "Poisoner's Rack: blocks around a harmful brew's splash its cloud reaches.", impact = "Higher values dose creatures farther from the splash.")
    double poisonersRackCloudRadius = 3D;
    @ConfigDoc(value = "Poisoner's Rack: milliseconds a harmful brew's cloud stays.", impact = "Higher values catch creatures that walk in later.")
    long poisonersRackCloudMillis = 4000L;
    @ConfigDoc(value = "Poisoner's Rack: share of the brew's time a creature walking into the cloud gets.", impact = "Higher values make the cloud's effects last longer.")
    double poisonersRackDoseFraction = 0.25D;
    @ConfigDoc(value = "Tonic Rack: share of its brewed time a drunk Absorption, Life, Resistance or Haste tonic runs longer.", impact = "Higher values keep each tonic you drink running longer.")
    double tonicRackDurationBonus = 0.25D;
    @ConfigDoc(value = "Capstone: blocks around the creature the same brew twice spreads.", impact = "Higher values reach more creatures.")
    double capstoneSameBrewRadius = 6D;
    @ConfigDoc(value = "Capstone: levels the same brew twice adds to its effects.", impact = "Higher values make the burst stronger.")
    int capstoneSameBrewLevels = 1;

    public Config() {
    }
  }
}
