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

package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class HunterBloodTrail extends SimpleAdaptation<HunterBloodTrail.Config> {
  public static final Id ID = Id.adapt("hunter/blood_trail");
  private static final String METER_KEY = "blood-trail";
  private static final double DROP_SPACING = 1.0D;
  private static final double MIN_MOVE = 0.6D;
  private static final int LOOK_AHEAD = 3;
  private static final List<BiConsumer<PlayerRef, LivingRef>> TRAIL_LISTENERS = new CopyOnWriteArrayList<>();
  private final Map<UUID, Shown> shown = new ConcurrentHashMap<>();
  public final HunterWounds wounds = new HunterWounds(this,
      (PlayerRef hunter) -> addStat(hunter, "hunter.blood-trail.trails-followed", 1));

  public HunterBloodTrail() {
    super(ID);
    registerConfiguration(Config.class);
    wounds.tracking(new HunterWounds.Tracking() {
      @Override
      public HunterTrack.Rules rules(PlayerRef hunter) {
        return trackingRules(getActiveLevel(hunter));
      }

      @Override
      public void show(PlayerRef hunter, double bonus, double max) {
        showTracking(hunter, bonus, max);
      }

      @Override
      public long trailTicks(PlayerRef hunter) {
        return getTrailDurationTicks(Math.max(1, getActiveLevel(hunter)));
      }

      @Override
      public double range(PlayerRef hunter) {
        return getTrackingRange(Math.max(1, getActiveLevel(hunter)));
      }

      @Override
      public int maxTracked() {
        return getConfig().maxTrackedWounds;
      }
    });
    setIcon(Id.minecraft("redstone"));
    setInterval(250);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("redstone"))
        .key("challenge_hunter_blood_trail_250")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("redstone_block"))
            .key("challenge_hunter_blood_trail_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_hunter_blood_trail_250", "hunter.blood-trail.trails-followed", 250, 400);
    registerMilestone("challenge_hunter_blood_trail_2500", "hunter.blood-trail.trails-followed", 2500, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, HunterPreferences.TRAIL, HunterPreferences.GLOW);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getTrailDurationTicks(level) / 20.0D, 1), 1);
    statLore(v, TextFormat.YELLOW, "+ ", Format.f(getTrackingRange(level), 1), 2);
    statLore(v, TextFormat.RED, "x", Format.f(1D + getTrackingBonusMax(level), 2), 3);
    statLore(v, TextFormat.RED, "+ ", Format.pc(getConfig().trackingBonusPerDrop, 0), 4);
  }

  public double getTrackingBonusMax(int level) {
    return Math.max(0D, getConfig().trackingBonusMaxBase + getLevelPercent(level) * getConfig().trackingBonusMaxFactor);
  }

  HunterTrack.Rules trackingRules(int level) {
    Config config = getConfig();
    return new HunterTrack.Rules(DROP_SPACING, config.trackingReach, MIN_MOVE, LOOK_AHEAD, config.trackingBonusPerDrop,
        getTrackingBonusMax(level), Math.max(1, config.dropLingerTicks) * 50L, config.trackingGraceTicks * 50L,
        config.trackingDecayPerSecond);
  }

  private record Shown(double bonus, long at) {
  }

  /** The best tracking bonus as a meter on clients that draw one, otherwise the action bar while it is up. */
  private void showTracking(PlayerRef hunter, double bonus, double max) {
    long now = System.currentTimeMillis();
    Shown last = shown.get(hunter.uuid());
    if (last == null ? bonus <= 0D : Math.abs(last.bonus() - bonus) < 0.005D && now - last.at() < 500L) {
      return;
    }
    if (bonus <= 0D) {
      shown.remove(hunter.uuid());
    } else {
      shown.put(hunter.uuid(), new Shown(bonus, now));
    }
    String label = "x" + Format.f(1D + bonus, 2);
    ScreenPort screen = ScreenPort.current();
    if (screen.renders(hunter)) {
      screen.hud(hunter, HudWidgets.METER, FxArgs.builder()
          .text(HudWidgets.KEY, METER_KEY)
          .number(HudWidgets.VALUE, max > 0D ? Math.min(1D, bonus / max) : 0D)
          .text(HudWidgets.LABEL, label)
          .color(HudWidgets.COLOR, preference(hunter, HunterPreferences.GLOW).color())
          .integer(HudWidgets.TICKS, bonus > 0D ? 30 : 1)
          .build());
    } else if (bonus > 0D) {
      HudStatus.show(hunter, this, Text.literal(TextFormat.RED + label));
    }
  }

  static double trackingRange(double levelPercent, double base, double factor) {
    return base + (levelPercent * factor);
  }

  static long trailDurationTicks(double levelPercent, long base, double factor) {
    return base + Math.round(levelPercent * factor);
  }

  public long getTrailDurationTicks(int level) {
    return trailDurationTicks(getLevelPercent(level), getConfig().trailDurationTicksBase, getConfig().trailDurationTicksFactor);
  }

  public double getTrackingRange(int level) {
    return trackingRange(getLevelPercent(level), getConfig().rangeBase, getConfig().rangeFactor);
  }

  /** Told the hunter and the creature each time a hunter's hit or a hook starts a new Blood Trail. */
  public static void onTrail(BiConsumer<PlayerRef, LivingRef> listener) {
    TRAIL_LISTENERS.removeIf((BiConsumer<PlayerRef, LivingRef> existing) -> existing.getClass() == listener.getClass());
    TRAIL_LISTENERS.add(listener);
  }

  /** Where {@code target} has been seen along its live Blood Trail, oldest first. */
  public List<Loc> points(UUID target) {
    return wounds.points(target);
  }

  /** True while {@code target} leaves the hunter's live Blood Trail. */
  public boolean bleeding(PlayerRef hunter, LivingRef target) {
    return wounds.trails(hunter.uuid(), target.uuid());
  }

  /** Starts a Blood Trail on {@code target} at any health, at the hunter's level and duration; false without it. */
  public boolean start(PlayerRef hunter, LivingRef target) {
    int level = getActiveLevel(hunter);
    if (level <= 0) {
      return false;
    }
    if (wounds.mark(hunter, target, getTrailDurationTicks(level), getTrackingRange(level), getConfig().maxTrackedWounds)) {
      started(hunter, target);
    }
    return true;
  }

  /** The live creatures on the hunter's Blood Trail within the hunter's tracking range, nearest first. */
  public List<LivingRef> trailed(PlayerRef hunter) {
    int level = getActiveLevel(hunter);
    return level <= 0 ? List.of() : wounds.prey(hunter, getTrackingRange(level));
  }

  private static void started(PlayerRef hunter, LivingRef target) {
    for (BiConsumer<PlayerRef, LivingRef> listener : TRAIL_LISTENERS) {
      listener.accept(hunter, target);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void tracked(EntityDamageByEntityEvent e) {
    AttackContext attack = resolveAttackContext(e);
    if (attack == null || attack.target() instanceof PlayerRef) {
      return;
    }
    double bonus = wounds.consumeBonus(attack.attacker(), attack.target().uuid());
    if (bonus <= 0D) {
      return;
    }
    e.setDamage(e.damage() * (1D + bonus));
    addStat(attack.attacker(), "hunter.blood-trail.tracked-hits", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    AttackContext attack = resolveAttackContext(e);
    if (attack == null || attack.target() instanceof PlayerRef || !(attack.target() instanceof LivingRef victim)) {
      return;
    }

    PlayerRef p = attack.attacker();
    double maxHealth = victim.maxHealth();
    double healthAfter = victim.health() - e.finalDamage();
    double fraction = masterworked(p) ? getConfig().masterworkWoundHealthFraction : getConfig().woundHealthFraction;
    if (!HunterWounds.isWounded(healthAfter, maxHealth, fraction)) {
      return;
    }

    int level = attack.level();
    if (wounds.mark(p, victim, getTrailDurationTicks(level), getTrackingRange(level), getConfig().maxTrackedWounds)) {
      started(p, victim);
      if (MobOrigin.paysKillReward(getSkill(), p, victim)) {
        xpSilent(p, getConfig().xpPerWound);
      }
    }
  }

  @Override
  public boolean hasTickDemand() {
    return !wounds.isEmpty();
  }

  @Override
  public void onTick() {
    wounds.tick(getConfig().maxTrackedWounds, new HunterWounds.Style(getConfig().trailThickness, getConfig().displayDurationTicks,
        getConfig().dropLingerTicks));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent event) {
    wounds.forget(event.player().uuid());
    shown.remove(event.player().uuid());
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    wounds.forget(player.player().uuid());
  }

  @Override
  public void unregister() {
    wounds.clear();
    shown.clear();
    super.unregister();
  }

  @ConfigDescription("Mobs you wound below half health leave a private glowing blood trail only you can see. Following it builds bonus damage for your next hit on that mob.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base blood-trail duration in ticks for the Hunter Blood Trail adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long trailDurationTicksBase = 200;
    @ConfigDoc(value = "Additional blood-trail duration in ticks gained across levels for the Hunter Blood Trail adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double trailDurationTicksFactor = 400;
    @ConfigDoc(value = "Base tracking range in blocks for the Hunter Blood Trail adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double rangeBase = 16;
    @ConfigDoc(value = "Additional tracking range in blocks gained across levels for the Hunter Blood Trail adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double rangeFactor = 32;
    @ConfigDoc(value = "Fraction of max health a target must fall to or below to bleed for the Hunter Blood Trail adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double woundHealthFraction = 0.5;
    @ConfigDoc(value = "Fraction of max health a target must fall to or below to bleed when the Hunter skill is masterworked.", impact = "Higher values start trails sooner.")
    double masterworkWoundHealthFraction = 0.75;
    @ConfigDoc(value = "Maximum simultaneously tracked blood trails for the Hunter Blood Trail adaptation.", impact = "Lower values reduce scheduling and particle work.")
    int maxTrackedWounds = 64;
    @ConfigDoc(value = "Thickness of each private glowing blood trail segment.", impact = "Higher values make the trail wider and easier to follow.")
    double trailThickness = 0.06;
    @ConfigDoc(value = "Duration of each private glowing blood trail segment, in ticks.", impact = "Higher values leave a longer-lived trail behind wounded targets.")
    int displayDurationTicks = 60;
    @ConfigDoc(value = "How long each blood drop stays on the ground on a client running the Adapt mod, in ticks.", impact = "Higher values leave a longer trail behind wounded targets.")
    int dropLingerTicks = 540;
    @ConfigDoc(value = "How close in blocks the hunter must pass to a blood drop for it to count as followed.", impact = "Higher values make the trail easier to follow.")
    double trackingReach = 1.25;
    @ConfigDoc(value = "Bonus damage fraction gained for each blood drop reached in order along the trail.", impact = "Higher values build the bonus faster.")
    double trackingBonusPerDrop = 0.05;
    @ConfigDoc(value = "Base cap on the trail-following damage bonus, as a fraction of damage.", impact = "Higher values allow a bigger hit.")
    double trackingBonusMaxBase = 0.4;
    @ConfigDoc(value = "Additional cap on the trail-following damage bonus gained across levels; 1.0 total doubles damage.", impact = "Higher values allow a bigger hit at high levels.")
    double trackingBonusMaxFactor = 0.6;
    @ConfigDoc(value = "Ticks without reaching a new drop before the trail-following bonus starts to fade.", impact = "Higher values forgive longer pauses.")
    int trackingGraceTicks = 40;
    @ConfigDoc(value = "Bonus damage fraction lost per second once the hunter stops following the trail.", impact = "Higher values make the bonus fade faster.")
    double trackingDecayPerSecond = 0.25;
    @ConfigDoc(value = "Silent xp granted when a fresh target starts bleeding for the Hunter Blood Trail adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerWound = 3;

    public Config() {
      baseCost = 1;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
