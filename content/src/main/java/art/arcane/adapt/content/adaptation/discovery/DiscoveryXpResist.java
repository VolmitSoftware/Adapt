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

package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.discovery.ResistCost;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public class DiscoveryXpResist extends SimpleAdaptation<DiscoveryXpResist.Config> {
  public static final Id ID = Id.adapt("discovery/xp_resist");
  public static final PlayerPreference<DiscoveryPreferences.Reserve> XP_RESERVE = DiscoveryPreferences.reserve("xp-reserve", Text.key("adapt.discovery.preferences.discoveryxpresist.xp-reserve"));

  private static final long COOLDOWN_MILLIS = 15000L;
  private static final long FAIL_FX_THROTTLE_MILLIS = 3000L;
  private static final Set<DamageCause> UNBLOCKABLE = Set.of(DamageCause.VOID, DamageCause.KILL, DamageCause.WORLD_BORDER);
  private static final List<CostSource> COST_SOURCES = new CopyOnWriteArrayList<>();
  private static final List<Consumer<ResistSave>> SAVES = new CopyOnWriteArrayList<>();
  private static final Map<UUID, SaveOverride> OVERRIDES = new ConcurrentHashMap<>();
  private final Cooldowns cooldowns = cooldowns();
  private final Cooldowns failFxThrottle = cooldowns();

  public DiscoveryXpResist() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.discovery.resist");
    setIcon(Id.minecraft("totem_of_undying"));
    setInterval(5215);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("totem_of_undying"))
        .key("challenge_discovery_xp_resist_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("enchanted_golden_apple"))
            .key("challenge_discovery_xp_resist_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("totem_of_undying"))
        .key("challenge_discovery_xp_resist_clutch")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_discovery_xp_resist_25", "discovery.xp-resist.saves", 25, 500);
    registerMilestone("challenge_discovery_xp_resist_250", "discovery.xp-resist.saves", 250, 2000);
  }



  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, XP_RESERVE);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + "+ " + TextFormat.GRAY + Text.key("adapt.discovery.resist.lore0").resolve());
    statLore(v, Format.pc(getEffectiveness(getLevelPercent(level)), 0), 1);
    statLore(v, getXpTaken(level), 2);
  }

  private double getEffectiveness(double factor) {
    return Math.min(getConfig().maxEffectiveness, factor * factor + getConfig().effectivenessBase);
  }

  private int getXpTaken(double level) {
    double d = (getConfig().levelCostAdd * getConfig().amplifier) - (level * getConfig().levelDrain);
    return Math.max(1, (int) Math.round(d));
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    if (!isCriticalHealthDamage(p, e)) {
      return;
    }

    UUID id = p.uuid();
    if (cooldowns.isReady(id, COOLDOWN_MILLIS)) {
      int xpCost = getXpTaken(level);
      OVERRIDES.remove(id);
      ResistCost.consumeFullBlock(p);
      ExperienceLevelCharge defaultCharge = new ExperienceLevelCharge(p, xpCost);
      boolean sourcePaid = paidBySource(p, xpCost);
      int reserve = preference(p, XP_RESERVE).amount();
      if (!sourcePaid && reserve > 0 && p.level() - xpCost < reserve) {
        playCostFailure(p, xpCost + reserve);
        return;
      }
      double effectiveness = getEffectiveness(getLevelPercent(level));
      double originalDamage = e.damage();
      if (!sourcePaid && !payExperienceCost(p, "experience-levels", xpCost, defaultCharge::take)) {
        playCostFailure(p, xpCost);
        return;
      }
      boolean breakable = !UNBLOCKABLE.contains(e.cause());
      SaveOverride paid = OVERRIDES.remove(id);
      boolean fullBlock = ResistCost.consumeFullBlock(p) && breakable;
      long cooldown = COOLDOWN_MILLIS;
      if (paid != null && breakable) {
        effectiveness = Math.max(effectiveness, Math.min(1D, paid.floorReduction()));
        cooldown = Math.min(cooldown, Math.max(0L, paid.cooldownMillis()));
      }
      if (fullBlock) {
        e.setCancelled(true);
      } else {
        e.setDamage(Math.max(0D, e.damage() * (1D - effectiveness)));
      }
      xp(p, 5);
      cooldowns.mark(id, cooldown);
      post(new ResistSave(p, attacker(e), defaultCharge.wasTaken() ? xpCost : 0, originalDamage,
          fullBlock ? 0D : e.damage()));
      addStat(p, "discovery.xp-resist.saves", 1);
      if (masterworked(p)) {
        StealthSmoke.shakeOff(p, getConfig().masterworkShakeOffRadius);
      }
      if (defaultCharge.wasTaken()) {
        HudStatus.show(p, TextFormat.YELLOW + "-" + xpCost + " XP " + Text.key("adapt.gui.common.levels").resolve());
      }

      double startRadius = 0.8D + (getLevelPercent(level) * 1.6D);
      EntityRef striker = attacker(e);
      Vec3 toward = striker == null ? p.location().direction() : striker.location().position().subtract(p.location().position());
      FxArgs shell = FxArgs.builder().number("radius", startRadius).integer("levels", xpCost)
          .vector("direction", toward.withY(0D)).build();
      CueTimelines.follow(this, p, DiscoveryDeclarations.CUE_XP_SHIELD, shell, FxKind.AESTHETIC, p, 12, () -> timeline(p, FxKind.AESTHETIC, p)
          .duration(12)
          .priority(FxPriority.COMBAT)
          .cullRadius(24)
          .frame((f, tick, progress) -> {
            if (tick == 0) {
              TradeLooks.pingUncued(this, p.location(), startRadius, 0.25D, 12, new Rgb(120, 250, 90), FxKind.AESTHETIC, p);
              f.chord(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.8F, 0.8F, Sounds.ITEM_TOTEM_USE, 0.5F, 1.2F);
            }
            if ((tick & 3) == 0) {
              f.sound(Sounds.BLOCK_BEACON_ACTIVATE, 0.3F, (float) (1.0D + (progress * 0.6D)));
            }
          })
          .onComplete(() -> fx(p.location(), FxPriority.COMBAT, FxKind.AESTHETIC, p).particle(Particles.TOTEM, 16, 0, 0, 0, 0.2, 0.1))
          .start());

      if (originalDamage >= 30.0 && grantOnce(p, "challenge_discovery_xp_resist_clutch")) {
        cue(p, new FxCue(DiscoveryDeclarations.CUE_XP_CLUTCH, FxArgs.builder().number("damage", originalDamage).build()),
            FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
              Looks.shellRig(this, p.location(), 2.0D, true, 16, new Rgb(255, 215, 0), FxKind.AESTHETIC, p);
              fallback.dustBurst(new Rgb(255, 215, 0), 20, 1.2D, 1.4F)
                  .sound(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.5F, 1.0F);
            });
      }
    } else if (failFxThrottle.isReady(id, FAIL_FX_THROTTLE_MILLIS)) {
      failFxThrottle.mark(id);
      cue(p.eyeLocation(), new FxCue(DiscoveryDeclarations.CUE_MAP_FIZZLE, FxArgs.builder().id("sound", Sounds.BLOCK_NOTE_BLOCK_BASS)
              .number("pitch", 0.5D).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p, (FxEmitter fallback) -> fallback
          .particle(Particles.SMOKE, 2, 0, 0, 0, 0.05, 0.01)
          .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.5F, 0.5F));
    }
  }

  /** Ends the save's own cooldown for the player. */
  public void clearCooldown(UUID player) {
    cooldowns.clear(player);
  }

  /**
   * Called by a cost source while it pays a save: that save removes at least {@code floorReduction} of the hit and
   * starts a cooldown of at most {@code cooldownMillis}. Never applies to void, kill command or world border damage.
   */
  public static void override(PlayerRef player, double floorReduction, long cooldownMillis) {
    OVERRIDES.put(player.uuid(), new SaveOverride(floorReduction, cooldownMillis));
  }

  /** Asked, in order, before levels are spent on a save; the first that pays covers it. */
  public static Subscription registerCostSource(CostSource source) {
    COST_SOURCES.add(source);
    return () -> COST_SOURCES.remove(source);
  }

  /** Called once after each save resolves. */
  public static Subscription onSave(Consumer<ResistSave> listener) {
    SAVES.add(listener);
    return () -> SAVES.remove(listener);
  }

  private static boolean paidBySource(PlayerRef player, int levels) {
    for (CostSource source : COST_SOURCES) {
      if (source.pay(player, levels)) {
        return true;
      }
    }
    return false;
  }

  private static void post(ResistSave save) {
    for (Consumer<ResistSave> listener : SAVES) {
      listener.accept(save);
    }
  }

  private static @Nullable EntityRef attacker(EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent byEntity)) {
      return null;
    }
    EntityRef damager = byEntity.damager();
    return damager instanceof ProjectileRef projectile && projectile.shooter() != null ? projectile.shooter() : damager;
  }

  /** Pays the levels of a save some other way. */
  public interface CostSource {
    /** Pays a save priced at {@code levels} levels; false when this source cannot. */
    boolean pay(PlayerRef player, int levels);
  }

  /**
   * One resolved save.
   *
   * @param levelsSpent the vanilla levels taken, 0 when a source or ability paid
   * @param attacker    the direct attacker or the shooter of the projectile, or null
   */
  public record ResistSave(PlayerRef player, @Nullable EntityRef attacker, int levelsSpent, double damageBefore,
                           double damageAfter) {
  }

  private record SaveOverride(double floorReduction, long cooldownMillis) {
  }

  private boolean isCriticalHealthDamage(PlayerRef p, EntityDamageEvent e) {
    return isCriticalHealthDamage(p.health(), e.finalDamage(), getConfig().triggerHealthThreshold);
  }

  static boolean isCriticalHealthDamage(double health, double finalDamage, double configuredThreshold) {
    if (!Double.isFinite(health) || !Double.isFinite(finalDamage) || finalDamage <= 0D) {
      return false;
    }

    double threshold = Double.isFinite(configuredThreshold) ? Math.max(0D, configuredThreshold) : 0D;
    return health - finalDamage <= threshold;
  }

  static boolean spendLevels(PlayerRef player, int amount) {
    if (player == null || amount <= 0) {
      return false;
    }

    int currentLevel = player.level();
    if (currentLevel < amount) {
      return false;
    }

    float progress = Math.max(0.0F, Math.min(1.0F, player.expProgress()));
    player.giveExpLevels(-amount);
    player.sendExperienceChange(progress, currentLevel - amount);
    return true;
  }

  private void playCostFailure(PlayerRef p, int levels) {
    if (!failFxThrottle.isReady(p.uuid(), FAIL_FX_THROTTLE_MILLIS)) {
      return;
    }

    failFxThrottle.mark(p.uuid());
    HudStatus.show(p, TextFormat.RED + Text.key("adapt.discovery.resist.needs").withMarkup("levels", String.valueOf(levels)).resolve());
    fx(p.location(), FxPriority.COMBAT, FxKind.FUNCTIONAL, p)
        .dustBurst(new Rgb(255, 0, 0), 10, 0.8D, 1.0F)
        .chord(Sounds.BLOCK_FUNGUS_BREAK, 0.6F, 0.6F, Sounds.BLOCK_GLASS_BREAK, 0.5F, 0.8F);
  }

  @ConfigDescription("Consume experience to mitigate damage when a hit would drop you below 5 hearts.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Effectiveness Base for the Discovery Xp Resist adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double effectivenessBase = 0.15;
    @ConfigDoc(value = "Controls Max Effectiveness for the Discovery Xp Resist adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxEffectiveness = 0.95;
    @ConfigDoc(value = "Controls Level Drain for the Discovery Xp Resist adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int levelDrain = 2;
    @ConfigDoc(value = "Controls Level Cost Add for the Discovery Xp Resist adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int levelCostAdd = 12;
    @ConfigDoc(value = "Controls Amplifier for the Discovery Xp Resist adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double amplifier = 1.0;
    @ConfigDoc(value = "Controls Trigger Health Threshold for the Discovery Xp Resist adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double triggerHealthThreshold = 10.0;
    @ConfigDoc(value = "Masterwork: radius in blocks within which mobs targeting you lose track of you when Experimental Resistance saves you.", impact = "Higher values shake off mobs from farther away.")
    double masterworkShakeOffRadius = 8.0;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }

  static final class ExperienceLevelCharge {
    private final PlayerRef player;
    private final int amount;
    private boolean attempted;
    private boolean taken;

    ExperienceLevelCharge(PlayerRef player, int amount) {
      this.player = player;
      this.amount = amount;
    }

    boolean take() {
      if (attempted) {
        return taken;
      }

      attempted = true;
      taken = spendLevels(player, amount);
      return taken;
    }

    boolean wasTaken() {
      return taken;
    }
  }
}
