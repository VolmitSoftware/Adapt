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

package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import art.arcane.adapt.api.input.Subscription;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToDoubleBiFunction;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.fx.ParticleSpec;

public class SwordsBloodyBlade extends SimpleAdaptation<SwordsBloodyBlade.Config> {
  public static final Id ID = Id.adapt("sword/bloody_blade");
  private static final Rgb BLOOD = Rgb.of(0x9E1414);
  private static final ParticleSpec WOUND_DROP = Particles.dust(BLOOD, 0.8F);
  private static final Id BLOOD_STAIN = Id.minecraft("red_concrete");
  private static final long KILL_CREDIT_GRACE_MS = 4000L;
  private final Cooldowns cooldowns = cooldowns();
  /** Masterwork cooldowns, one per attacker and target pair. */
  private final Cooldowns targetCooldowns = cooldowns();
  private final Map<UUID, BleedMark> bleedSource = playerState();
  private static final Map<String, ToDoubleBiFunction<PlayerRef, LivingRef>> BLEED_RATES = new ConcurrentHashMap<>();
  private final SwordBleed bleed = new SwordBleed(this,
      (PlayerRef source, double dealt) -> addStat(source, "swords.bloody-blade.bleed-damage", dealt));

  public SwordsBloodyBlade() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("red_dye"));
    setInterval(5534);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_swords_bloody_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_swords_bloody_500", "swords.bloody-blade.bleed-damage", 500, 400);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("diamond_sword"))
        .key("challenge_swords_bloody_kills_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_swords_bloody_kills_100", "swords.bloody-blade.bleed-kills", 100, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SwordPreferences.TARGETS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, "", 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getDurationOfEffect(level), 1), 2);
    statLore(v, TextFormat.RED, "* ", Format.duration(getCooldown(level), 1), 3);
  }

  public long getCooldown(int level) {
    return Math.max(getConfig().cooldown, getDurationOfEffect(level));
  }

  public long getDurationOfEffect(int level) {
    return getConfig().effectDuration * level;
  }


  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = SwordsHits.melee(this, e);
    if (combat != null) {
      strike(combat.attacker(), combat.target(), combat.level());
    }
  }

  /**
   * Bloody Blade's bleed on {@code target} as the attacker's sword hit would lay it, under its cooldowns and target
   * preference; for a hit that was not a melee swing. False when refused or not learned.
   */
  public boolean bleed(PlayerRef attacker, LivingRef target) {
    int level = getActiveLevel(attacker);
    return level > 0 && canDamageTarget(attacker, target) && strike(attacker, target, level);
  }

  /**
   * Scales the bleed pulse damage on chosen targets, multiplied over keys, so the bleed removes health faster at the
   * same pulse rhythm. Registering again under {@code key} replaces it.
   */
  public static Subscription bleedRate(String key, ToDoubleBiFunction<PlayerRef, LivingRef> multiplier) {
    BLEED_RATES.put(key, multiplier);
    return () -> BLEED_RATES.remove(key, multiplier);
  }

  private boolean strike(PlayerRef player, LivingRef target, int level) {
    if (!preference(player, SwordPreferences.TARGETS).accepts(target)) {
      return false;
    }
    UUID playerId = player.uuid();
    long durationMillis = getDurationOfEffect(level);
    long cooldownMillis = getCooldown(level);
    long now = System.currentTimeMillis();
    boolean masterworked = masterworked(player);
    UUID pairKey = masterworked ? pairKey(playerId, target.uuid()) : null;
    if (masterworked) {
      BleedMark live = bleedSource.get(target.uuid());
      if (!targetCooldowns.isReady(pairKey, cooldownMillis)
          || (live != null && live.source().equals(playerId) && live.expiresAt() - KILL_CREDIT_GRACE_MS > now)) {
        return false;
      }
    } else if (!cooldowns.isReady(playerId, cooldownMillis)) {
      return false;
    }

    if (!bleed.start(target, player, Math.max(0.01D, getConfig().damagePerBleedProc) * rate(player, target),
        SwordBleed.procCount(durationMillis))) {
      return false;
    }

    if (masterworked) {
      targetCooldowns.clearExpired(cooldownMillis);
      targetCooldowns.mark(pairKey);
    } else {
      cooldowns.mark(playerId, cooldownMillis);
    }
    pruneExpired(now);
    bleedSource.put(target.uuid(), new BleedMark(playerId, now + durationMillis + KILL_CREDIT_GRACE_MS,
        AdaptApi.clock().tick()));
    int bleedTicks = (int) (durationMillis / 50L);
    applyBleed(target, bleedTicks, 0);
    cue(target, new FxCue(SwordsDeclarations.CUE_BLEED, FxArgs.builder()
            .vector("direction", player.location().direction())
            .integer("ticks", bleedTicks)
            .number("height", target.height() * FxAnchors.CONTACT_HEIGHT)
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> {
          Loc nick = FxAnchors.contact(target, player.location());
          GearRigs.streak(this, nick.add(0, 0.08D, 0), nick.position().add(0, -0.08D, 0), BLOOD_STAIN, 0.04D, 10, FxKind.AESTHETIC,
              player, GearRigs.FALLBACK);
          Loc pool = GearRigs.floor(target.location());
          if (pool != null) {
            GearRigs.splat(this, pool, BLOOD_STAIN, 0.6D, bleedTicks + 10, FxKind.AESTHETIC, player, GearRigs.FALLBACK);
          }
          fx.sound(Sounds.BLOCK_HONEY_BLOCK_SLIDE, 0.6F, 0.7F);
        });
    return true;
  }

  private static double rate(PlayerRef player, LivingRef target) {
    double rate = 1D;
    for (ToDoubleBiFunction<PlayerRef, LivingRef> multiplier : BLEED_RATES.values()) {
      rate *= Math.max(0D, multiplier.applyAsDouble(player, target));
    }
    return rate;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    UUID victimId = e.entity().uuid();
    BleedMark mark = bleedSource.remove(victimId);
    if (mark == null || mark.expiresAt() < System.currentTimeMillis()) {
      return;
    }
    PlayerRef source = AdaptApi.platform().host().player(mark.source());
    if (source != null) {
      AdaptApi.scheduler().runEntity(source, () -> {
        if (source.isOnline()) {
          addStat(source, "swords.bloody-blade.bleed-kills", 1);
        }
      });
    }
    Loc died = e.entity().location();
    cue(died.add(0, 0.8D, 0), FxCue.of(SwordsDeclarations.CUE_BLEED_OUT), FxPriority.TRANSITION, FxKind.AESTHETIC, source, (FxEmitter emitter) -> {
      Loc pool = GearRigs.floor(died);
      if (pool != null) {
        GearRigs.splat(this, pool, BLOOD_STAIN, 0.9D, 70, FxKind.AESTHETIC, source, GearRigs.FALLBACK);
      }
      emitter.particle(Particles.SMOKE, 3, 0, 0, 0, 0.05D, 0.01D)
          .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.7F, 0.7F);
    });
  }

  /** Whether {@code target} still bleeds from this adaptation. */
  boolean bleeding(LivingRef target) {
    BleedMark mark = bleedSource.get(target.uuid());
    return mark != null && mark.expiresAt() - KILL_CREDIT_GRACE_MS > System.currentTimeMillis();
  }

  /** Whether Bloody Blade opened a bleed on {@code target} this tick, so the plain sword hit cue leaves the frame to the wound. */
  public static boolean openedThisTick(UUID target) {
    if (!(AdaptApi.content().adaptation(ID).orElse(null) instanceof SwordsBloodyBlade blade)) {
      return false;
    }
    BleedMark mark = blade.bleedSource.get(target);
    return mark != null && mark.openedTick() == AdaptApi.clock().tick();
  }

  static void pulseFx(Adaptation<?> owner, PlayerRef cause, LivingRef target) {
    Fx.cue(owner, target.location().add(0, 0.8D, 0), FxCue.of(SwordsDeclarations.CUE_BLEED_PULSE), FxPriority.COMBAT,
        FxKind.AESTHETIC, cause, (FxEmitter emitter) -> {
          Loc drop = GearRigs.floor(target.location());
          if (drop != null) {
            GearRigs.splat(owner, drop, BLOOD_STAIN, 0.3D, 28, FxKind.AESTHETIC, cause, GearRigs.FALLBACK);
          }
          emitter.particle(WOUND_DROP, 1, 0D, target.height() * FxAnchors.CONTACT_HEIGHT - 0.8D, 0D, 0.12D, 0D);
          emitter.sound(Sounds.BLOCK_HONEY_BLOCK_SLIDE, 0.2F, 0.7F);
        });
  }

  /**
   * Gives {@code target} the registered bleed effect for its icon and timer; false where declared content is not
   * registered. The blood itself is drawn by the pulses either way.
   */
  public static boolean applyBleed(LivingRef target, int ticks, int amplifier) {
    if (!Declarations.registered() || ticks <= 0) {
      return false;
    }
    target.addEffect(EffectInstance.of(AdaptIds.Effects.BLEED, ticks, amplifier));
    return true;
  }

  private static UUID pairKey(UUID player, UUID target) {
    return new UUID(player.getMostSignificantBits() ^ Long.rotateLeft(target.getMostSignificantBits(), 1),
        player.getLeastSignificantBits() ^ Long.rotateLeft(target.getLeastSignificantBits(), 1));
  }

  private void pruneExpired(long now) {
    bleedSource.values().removeIf(mark -> mark.expiresAt() < now);
  }

  private record BleedMark(UUID source, long expiresAt, long openedTick) {
  }




  @ConfigDescription("Sword strikes cause bleeding over time.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Cooldown for the Swords Bloody Blade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public long cooldown = 5000;
    @ConfigDoc(value = "Controls Damage Per Bleed Proc for the Swords Bloody Blade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public double damagePerBleedProc = 0.5;
    @ConfigDoc(value = "Controls Effect Duration for the Swords Bloody Blade adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    public long effectDuration = 1000;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 7;
      initialCost = 2;
    }

  }
}
