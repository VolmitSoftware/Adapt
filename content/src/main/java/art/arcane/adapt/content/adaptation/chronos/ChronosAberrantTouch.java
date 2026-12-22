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

package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.ChronosBind;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import art.arcane.adapt.platform.value.Vec3;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ChronosAberrantTouch extends SimpleAdaptation<ChronosAberrantTouch.Config> {
  public static final Id ID = Id.adapt("chronos/aberrant_touch");
  public static final PlayerPreference<CommonPreferences.Toggle> CLOCK_SOUNDS = CommonPreferences.toggle("clock-sounds", Text.key("adapt.chronos.preferences.chronosaberranttouch.clock-sounds"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> PASSIVE = CommonPreferences.toggle("passive-targets", Text.key("adapt.chronos.preferences.chronosaberranttouch.passive-targets"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> PLAYERS = CommonPreferences.toggle("player-targets", Text.key("adapt.chronos.preferences.chronosaberranttouch.player-targets"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> FOOD_RESERVE = CommonPreferences.toggle("food-reserve", Text.key("adapt.chronos.preferences.chronosaberranttouch.food-reserve"), CommonPreferences.Toggle.OFF);

  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");
  private final Cooldowns cooldowns = cooldowns();
  private final Map<UUID, StackState> targetStacks = new ConcurrentHashMap<>();

  public ChronosAberrantTouch() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("spider_eye"));
    setInterval(1000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("clock"))
        .key("challenge_chronos_aberrant_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("clock"))
        .key("challenge_chronos_aberrant_frozen")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_chronos_aberrant_500", "chronos.aberrant-touch.slowness-stacks-applied", 500, 400);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CLOCK_SOUNDS, PASSIVE, PLAYERS, FOOD_RESERVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + "+ " + Text.key("adapt.chronos.aberrant_touch.lore1").resolve());
    statLore(v, TextFormat.YELLOW, "+ ", getPvEDurationCapTicks(level) / 20D + "s", 2);
    statLore(v, TextFormat.RED, "* ", getConfig().playerAmplifierCap, 3);
    v.addLore(TextFormat.AQUA + "* " + Text.key("adapt.chronos.aberrant_touch.root_lore").withMarkup("stacks", String.valueOf(getConfig().rootAtStacks)).withMarkup("seconds", String.valueOf(getConfig().rootDurationTicks / 20D)).resolve());
    v.addLore(TextFormat.AQUA + "* " + Text.key("adapt.chronos.aberrant_touch.root_player_lore").withMarkup("level", String.valueOf(getConfig().playerRootAmplifier + 1)).withMarkup("seconds", String.valueOf(getConfig().playerRootDurationTicks / 20D)).resolve());
    statLore(v, TextFormat.RED, "* ", getConfig().hungerCost, Text.key("adapt.chronos.aberrant_touch.lore_cost_hunger"));
  }

  private int getPvEAmplifierCap(int level) {
    return Math.max(0, Math.min(getConfig().entityAmplifierCap, level));
  }

  private int getPvEDurationCapTicks(int level) {
    return getConfig().entityDurationCapTicks + (level * getConfig().entityDurationCapPerLevelTicks);
  }

  private int getDurationAddedTicks(int level) {
    return getConfig().durationAddTicks + (level * getConfig().durationPerLevelTicks);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef attacker)) {
      return;
    }

    long now = System.currentTimeMillis();
    if (!cooldowns.isReady(attacker.uuid(), getConfig().cooldownMillis)) {
      return;
    }

    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null) {
      return;
    }

    attacker = combat.attacker();
    LivingRef target = combat.target();
    boolean masterworked = masterworked(attacker);
    if (target instanceof PlayerRef && !preferenceEnabled(attacker, PLAYERS)
        || !(target instanceof PlayerRef) && !target.has(EntityTrait.ENEMY) && !preferenceEnabled(attacker, PASSIVE)
        || preferenceEnabled(attacker, FOOD_RESERVE) && attacker.foodLevel() - getConfig().hungerCost < 8) {
      return;
    }
    PlayerRef payer = attacker;
    if (!payHungerCost(payer, "hunger", (int) Math.ceil(getConfig().hungerCost),
        () -> getPlayer(payer).consumeFood(getConfig().hungerCost, getConfig().minimumFoodLevel))) {
      return;
    }

    int level = combat.level();
    int amplifierCap = target instanceof PlayerRef ? getConfig().playerAmplifierCap : getPvEAmplifierCap(level);
    int durationCap = target instanceof PlayerRef ? getConfig().playerDurationCapTicks : getPvEDurationCapTicks(level);

    Id slowEffect = ChronosTime.slowEffect();
    EffectInstance existing = target.effect(slowEffect);
    int currentAmplifier = existing == null ? -1 : existing.amplifier();
    int currentDuration = existing == null ? 0 : existing.durationTicks();

    int gained = StillPoint.stacks(this, attacker, target);
    int newAmplifier = Math.min(amplifierCap, currentAmplifier + gained);
    int newDuration = Math.min(durationCap, currentDuration + getDurationAddedTicks(level));

    if (!ChronosTime.slow(target, Math.max(20, newDuration), Math.max(0, newAmplifier))) {
      target.addEffect(EffectInstance.of(SLOWNESS, Math.max(20, newDuration), Math.max(0, newAmplifier)).withAmbient(true));
    }
    addStat(attacker, "chronos.aberrant-touch.slowness-stacks-applied", 1);

    StackState state = targetStacks.getOrDefault(target.uuid(), new StackState(0, 0L));
    int stacks = (now - state.lastHitMillis() > getConfig().stackResetMillis) ? gained : state.stacks() + gained;
    boolean rooted = stacks >= getConfig().rootAtStacks;
    int chargeStacks = stacks;
    if (rooted) {
      if (target instanceof PlayerRef) {
        ChronosRoot.root(target, getConfig().playerRootDurationTicks, getConfig().playerRootAmplifier);
      } else {
        ChronosRoot.root(target, getConfig().rootDurationTicks, getConfig().rootAmplifier);
      }
      stacks = 0;
      if (masterworked) {
        spreadSlow(attacker, target, level);
      }
      if (AdaptApi.settings().advancements() && !getPlayer(attacker).isGranted(getId(), "challenge_chronos_aberrant_frozen")) {
        getPlayer(attacker).grant(getId(), "challenge_chronos_aberrant_frozen");
      }
    }
    targetStacks.put(target.uuid(), new StackState(stacks, now));

    if (getConfig().playClockSounds && preferenceEnabled(attacker, CLOCK_SOUNDS)) {
      ChronosSoundFX.playTouchProc(this, attacker, target.location());
    }
    emitTouchFx(attacker, target, Math.max(0, newAmplifier), rooted, chargeStacks);
    xp(attacker, attacker.location(), getConfig().xpPerProc + (getConfig().xpPerLevel * level));
    cooldowns.mark(attacker.uuid());
  }

  /** The values the Still Point text names. */
  public Map<String, String> stillPointValues() {
    return Map.of("stacks", String.valueOf(Math.max(1, getConfig().masteryStillPointStacks)));
  }

  /** Masterworked: a root gives every other hostile near {@code rooted} one stack of slowed time. */
  private void spreadSlow(PlayerRef attacker, LivingRef rooted, int level) {
    Loc center = rooted.location();
    double radius = getConfig().masterworkSpreadRadius;
    int left = getConfig().masterworkSpreadMaxTargets;
    int ticks = Math.max(20, getDurationAddedTicks(level));
    int amplifierCap = getPvEAmplifierCap(level);
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (left <= 0) {
        break;
      }
      if (!(entity instanceof LivingRef living) || entity instanceof PlayerRef || entity.uuid().equals(rooted.uuid())
          || !living.has(EntityTrait.ENEMY) || living.location().distanceSquared(center) > radius * radius
          || !canPVE(attacker, living.location())) {
        continue;
      }
      left--;
      AdaptApi.scheduler().runEntity(living, () -> {
        if (!living.isValid() || living.isDead()) {
          return;
        }
        EffectInstance existing = living.effect(ChronosTime.slowEffect());
        int amplifier = existing == null ? 0 : Math.min(amplifierCap, existing.amplifier() + 1);
        int duration = Math.max(ticks, existing == null ? 0 : existing.durationTicks());
        if (!ChronosTime.slow(living, duration, amplifier)) {
          living.addEffect(EffectInstance.of(SLOWNESS, duration, amplifier).withAmbient(true));
        }
        emitTouchFx(attacker, living, amplifier, false, 1);
      });
    }
  }

  /** A short catch at the target, aligned with the action that stopped it. */
  public static void rootFx(Adaptation<?> owner, LivingRef target, ChronosBind bind, PlayerRef source) {
    Vec3 approach = source == null ? target.location().direction()
        : target.location().position().subtract(source.location().position());
    Vec3 flat = approach.withY(0);
    Vec3 forward = flat.lengthSquared() > 1e-6 ? flat.normalize() : new Vec3(0, 0, 1);
    double width = target.width();
    FxArgs args = FxArgs.builder().text("bind", bind.name()).vector("direction", forward).number("width", width).build();
    Fx.cue(owner, target, new FxCue(ChronosCues.ROOT, args), FxPriority.COMBAT, FxKind.FUNCTIONAL, source, emitter -> {
      boolean prey = bind == ChronosBind.ROOTED_PREY;
      ParticleSpec thread = prey ? Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.8F) : Particles.WAX_OFF;
      for (int i = 1; i <= 4; i++) {
        Vec3 point = bind.point(forward, width, bind.ticks() * i / 4.0);
        emitter.particle(thread, 1, point.x(), point.y(), point.z(), 0, .005);
      }
      if (prey) {
        Vec3 end = bind.point(forward, width, bind.ticks());
        emitter.particle(ChronosCues.crack(BONE_BLOCK), 1, end.x(), end.y(), end.z(), 0, 0);
        emitter.particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), 2, end.x(), 0.05D, end.z(), 0.05D, 0);
      }
      emitter.sound(bind.sound, bind.volume, bind.pitch);
    });
  }

  private void emitTouchFx(PlayerRef source, LivingRef target, int amplifier, boolean rooted, int stacks) {
    if (rooted) {
      rootFx(this, target, ChronosBind.TOUCH, source);
      return;
    }

    int motes = Math.min(6, 2 + amplifier);
    int rootAt = Math.max(1, getConfig().rootAtStacks);
    float ratio = Math.min(1F, (float) stacks / rootAt);
    Rgb charge = new Rgb((int) (90 + (165 * ratio)), (int) (120 + (135 * ratio)), 255);
    Loc body = target.location().add(0, target.height() * 0.55D, 0);
    cue(body, FxCue.of(ChronosCues.SLOWED), FxPriority.COMBAT, FxKind.FUNCTIONAL, null, (FxEmitter cueFx) -> cueFx
        .particle(Particles.SCULK_SOUL, motes, 0, 0.15D, 0, 0.3D, 0.02D)
        .dustBurst(charge, 4, 0.3D, 0.8F));
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    targetStacks.entrySet().removeIf(entry -> now - entry.getValue().lastHitMillis() > getConfig().stackResetMillis);
  }

  @ConfigDescription("Melee attacks apply stacking slowness at the cost of hunger, with PvP caps.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Play Clock Sounds for the Chronos Aberrant Touch adaptation.", impact = "True enables this behavior and false disables it.")
    boolean playClockSounds = true;
    @ConfigDoc(value = "Controls Duration Add Ticks for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int durationAddTicks = 30;
    @ConfigDoc(value = "Controls Duration Per Level Ticks for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int durationPerLevelTicks = 6;
    @ConfigDoc(value = "Controls Player Duration Cap Ticks for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int playerDurationCapTicks = 80;
    @ConfigDoc(value = "Controls Player Amplifier Cap for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int playerAmplifierCap = 1;
    @ConfigDoc(value = "Controls Entity Duration Cap Ticks for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int entityDurationCapTicks = 120;
    @ConfigDoc(value = "Controls Entity Duration Cap Per Level Ticks for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int entityDurationCapPerLevelTicks = 10;
    @ConfigDoc(value = "Controls Entity Amplifier Cap for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int entityAmplifierCap = 4;
    @ConfigDoc(value = "Controls Hunger Cost for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double hungerCost = 1.0;
    @ConfigDoc(value = "Controls Minimum Food Level for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int minimumFoodLevel = 4;
    @ConfigDoc(value = "Controls Root At Stacks for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int rootAtStacks = 5;
    @ConfigDoc(value = "Mastery Still Point: stacks one hit adds to a mob inside your own Stasis Field.", impact = "Higher values slow and root mobs in the field in fewer hits.")
    int masteryStillPointStacks = 2;
    @ConfigDoc(value = "Controls Root Duration Ticks for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int rootDurationTicks = 20;
    @ConfigDoc(value = "Controls Root Amplifier for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int rootAmplifier = 10;
    @ConfigDoc(value = "Ticks of the heavy slow a player gets in place of the root.", impact = "Higher values hold players in place longer.")
    int playerRootDurationTicks = 10;
    @ConfigDoc(value = "Slowness amplifier a player gets in place of the root; 3 is Slowness IV.", impact = "Higher values slow players harder; 10 or more roots them like mobs.")
    int playerRootAmplifier = 3;
    @ConfigDoc(value = "Controls Stack Reset Millis for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long stackResetMillis = 2500;
    @ConfigDoc(value = "Controls Cooldown Millis for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long cooldownMillis = 250;
    @ConfigDoc(value = "Masterworked: radius in blocks round a rooted mob in which other hostiles take one stack of slowed time.", impact = "Higher values spread the slow further.")
    double masterworkSpreadRadius = 4;
    @ConfigDoc(value = "Masterworked: most hostiles one root spreads slowed time to.", impact = "Higher values slow more of a crowd at once.")
    int masterworkSpreadMaxTargets = 8;
    @ConfigDoc(value = "Controls Xp Per Proc for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerProc = 4;
    @ConfigDoc(value = "Controls Xp Per Level for the Chronos Aberrant Touch adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerLevel = 1.25;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }

  private record StackState(int stacks, long lastHitMillis) {
  }
}
