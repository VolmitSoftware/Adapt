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

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public class DiscoveryCartographerPulse extends SimpleAdaptation<DiscoveryCartographerPulse.Config> {
  public static final Id ID = Id.adapt("discovery/cartographer_pulse");
  public static final PlayerPreference<DiscoveryPreferences.Structures> STRUCTURES = DiscoveryPreferences.structures("structures", Text.key("adapt.discovery.preferences.discoverycartographerpulse.structures"));
  public static final PlayerPreference<DiscoveryPreferences.Palette> COLOR = DiscoveryPreferences.palette("color", Text.key("adapt.discovery.preferences.discoverycartographerpulse.color"));
  public static final PlayerPreference<CommonPreferences.Toggle> LINE = CommonPreferences.toggle("direction-line", Text.key("adapt.discovery.preferences.discoverycartographerpulse.direction-line"), CommonPreferences.Toggle.ON);

  /** Every structure type the pulse can lock onto: one per structure choice, which covers each dimension's default. */
  public static final List<Id> SEARCHED_TYPES = Arrays.stream(DiscoveryPreferences.Structures.values())
      .map((DiscoveryPreferences.Structures choice) -> searchedType(choice, Environment.NORMAL)).distinct().toList();
  private static final int MAX_SEARCH_RADIUS_CHUNKS = 96;
  private static final Id COMPASS = Id.minecraft("compass");
  private static final Id LINE_BLOCK = Id.minecraft("cyan_stained_glass");
  private final Cooldowns cooldowns = cooldowns();

  public DiscoveryCartographerPulse() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("compass"));
    setInterval(2000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("compass"))
        .key("challenge_discovery_cartographer_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("filled_map"))
            .key("challenge_discovery_cartographer_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_discovery_cartographer_100", "discovery.cartographer-pulse.pulses", 100, 300);
    registerMilestone("challenge_discovery_cartographer_1k", "discovery.cartographer-pulse.pulses", 1000, 1000);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    MarkViews.clearViewer(getId().toString(), player.player().uuid());
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, STRUCTURES, COLOR, LINE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getSearchRange(level)), 1);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownMillis(level), 1), 2);
    if (getConfig().hungerCost > 0) {
      statLore(v, TextFormat.RED, "* ", getConfig().hungerCost, Text.key("adapt.discovery.cartographer_pulse.lore_cost_hunger"));
    }
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND) {
      return;
    }

    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK) {
      return;
    }

    PlayerRef p = e.player();
    if (p.isSneaking() && COMPASS.equals(p.inventory().mainHand().type())) {
      pulse(p);
    }
  }

  private void pulse(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    long cooldownMillis = getCooldownMillis(level);
    if (!cooldowns.isReady(p.uuid(), cooldownMillis)) {
      cue(p.eyeLocation(), new FxCue(DiscoveryDeclarations.CUE_MAP_FIZZLE, FxArgs.builder().id("sound", Sounds.BLOCK_NOTE_BLOCK_BASS)
              .number("pitch", 0.6D).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p, (FxEmitter fallback) -> fallback
          .particle(Particles.SMOKE, 2, 0, 0, 0, 0.05, 0.01)
          .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.5F, 0.6F));
      return;
    }

    int hungerCost = Math.max(0, getConfig().hungerCost);
    if (hungerCost > 0 && p.foodLevel() < hungerCost) {
      cue(p.eyeLocation(), new FxCue(DiscoveryDeclarations.CUE_MAP_FIZZLE, FxArgs.builder().id("sound", Sounds.BLOCK_NOTE_BLOCK_BASS)
              .number("pitch", 0.6D).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p, (FxEmitter fallback) -> fallback
          .particle(Particles.SMOKE, 2, 0, 0, 0, 0.05, 0.01)
          .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.5F, 0.6F));
      return;
    }

    int range = masterworked(p) ? (int) Math.round(getSearchRange(level) * getConfig().masterworkSearchRangeMultiplier)
        : getSearchRange(level);
    Loc target = locateNearestStructure(p, p.world(), p.location(), range);
    cooldowns.mark(p.uuid(), cooldownMillis);
    if (target == null) {
      cue(p.eyeLocation(), new FxCue(DiscoveryDeclarations.CUE_MAP_FIZZLE, FxArgs.builder().id("sound", Sounds.BLOCK_NOTE_BLOCK_BASS)
              .number("pitch", 0.5D).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p, (FxEmitter fallback) -> fallback
          .particle(Particles.SMOKE, 2, 0, 0, 0, 0.05, 0.01)
          .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.5F, 0.5F));
      report(p, TextFormat.GRAY, Text.key("adapt.discovery.cartographer_pulse.not_found").withMarkup("range", Format.f(range)));
      return;
    }

    p.setCompassTarget(target);
    report(p, TextFormat.AQUA, Text.key("adapt.discovery.cartographer_pulse.target").withMarkup("x", TextFormat.WHITE + Format.f(target.blockX())).withMarkup("z", Format.f(target.blockZ())));
    if (hungerCost > 0) {
      p.setFoodLevel(Math.max(0, p.foodLevel() - hungerCost));
    }

    Loc eye = p.eyeLocation();
    Vec3 direction = target.position().subtract(eye.position()).normalize();
    FxArgs ribbon = FxArgs.builder().vector("toward", direction).number("distance", Math.sqrt(target.distanceSquared(eye))).build();
    CueTimelines.follow(this, p, DiscoveryDeclarations.CUE_WAYPOINT, ribbon, FxKind.AESTHETIC, p, 20, () -> {
      TradeLooks.roseRig(this, p.location(), 1.3D, Math.atan2(-direction.x(), direction.z()), 30, new Rgb(170, 240, 245),
          FxKind.AESTHETIC, p);
      fx(p.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p)
          .chord(Sounds.ITEM_LODESTONE_COMPASS_LOCK, 0.8F, 1.3F, Sounds.BLOCK_BEACON_ACTIVATE, 0.4F, 1.4F);
    });
    boolean beamed = MarkViews.beam(getId().toString(), "waypoint", p, target, preference(p, COLOR).color(new Rgb(45, 220, 235)), 1200);

    Loc lineStart = eye.add(direction.multiply(0.65D));
    Loc lineEnd = lineStart.add(direction.multiply(8D));
    double dx = target.x() - eye.x();
    double dz = target.z() - eye.z();
    double horizontal = Math.sqrt((dx * dx) + (dz * dz));
    if (preferenceEnabled(p, LINE) && beamed && horizontal > 0.0D) {
      DiscoverySixthSense.pointTowards(this, p, "compass-direction", dx / horizontal, dz / horizontal, horizontal, 80);
    } else if (preferenceEnabled(p, LINE)) {
    MarkViews.line(
        getId().toString(),
        "compass-direction",
        p,
        lineStart,
        lineEnd,
        AdaptApi.platform().host().items().blockState(LINE_BLOCK),
        preference(p, COLOR).color(new Rgb(45, 220, 235)),
        0.09D,
        80
    );

    }
    xp(p, getConfig().xpPerPulse);
    addStat(p, "discovery.cartographer-pulse.pulses", 1);
  }

  /** The pulse result: above the hotbar where the client draws the HUD, in chat elsewhere. */
  private void report(PlayerRef p, TextFormat color, Text line) {
    if (HudStatus.capable(p.uuid())) {
      HudStatus.show(p, color + line.resolve(p));
    } else {
      p.sendMessage(color + line.resolve(p));
    }
  }

  /** Lets the player pulse again at once. */
  public void clearCooldown(UUID playerId) {
    cooldowns.clear(playerId);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent event) {
    MarkViews.clearViewer(getId().toString(), event.player().uuid());
  }

  @Override
  public void unregister() {
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  public @Nullable Loc locateNearestStructure(PlayerRef player, WorldRef world, Loc from, int rangeBlocks) {
    int radiusChunks = Math.max(1, Math.min(MAX_SEARCH_RADIUS_CHUNKS, (int) Math.ceil(rangeBlocks / 16D)));
    try {
      return withinRange(from, world.locateNearestStructure(from, searchedType(preference(player, STRUCTURES), world.environment()),
          radiusChunks, false), rangeBlocks);
    } catch (Throwable t) {
      return null;
    }
  }

  /**
   * The found structure when it lies within {@code rangeBlocks} horizontally of {@code from}, else null. The game reads a
   * search radius as rings of its structure placement grid, so a find can lie far past the radius it was given.
   */
  public static @Nullable Loc withinRange(Loc from, @Nullable Loc found, double rangeBlocks) {
    if (found == null) {
      return null;
    }
    double dx = found.x() - from.x();
    double dz = found.z() - from.z();
    return (dx * dx) + (dz * dz) <= rangeBlocks * rangeBlocks ? found : null;
  }

  /** The chosen structure kind, or by default the one of the dimension: fortresses, end cities, else settlements. */
  static Id searchedType(DiscoveryPreferences.Structures choice, Environment environment) {
    if (choice.type() != null) {
      return choice.type();
    }
    return switch (environment) {
      case NETHER -> DiscoveryStructures.FORTRESS;
      case THE_END -> DiscoveryStructures.END_CITY;
      case NORMAL, CUSTOM -> DiscoveryStructures.JIGSAW;
    };
  }

  public int getSearchRange(int level) {
    return Math.max(128, (int) Math.round(getConfig().searchRangeBase + (getLevelPercent(level) * getConfig().searchRangeFactor)));
  }

  private long getCooldownMillis(int level) {
    return Math.max(1500L, (long) Math.round(getConfig().cooldownMillisBase - (getLevelPercent(level) * getConfig().cooldownMillisFactor)));
  }


  @ConfigDescription("Lock a compass onto a nearby structure and show a private glowing direction line.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Search Range Base for the Discovery Cartographer Pulse adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double searchRangeBase = 640;
    @ConfigDoc(value = "Controls Search Range Factor for the Discovery Cartographer Pulse adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double searchRangeFactor = 768;
    @ConfigDoc(value = "Controls Cooldown Millis Base for the Discovery Cartographer Pulse adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownMillisBase = 26000;
    @ConfigDoc(value = "Controls Cooldown Millis Factor for the Discovery Cartographer Pulse adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownMillisFactor = 14000;
    @ConfigDoc(value = "Controls Xp Per Pulse for the Discovery Cartographer Pulse adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerPulse = 25;
    @ConfigDoc(value = "Food points consumed per compass pulse.", impact = "Higher values make each pulse cost more hunger; 0 disables the cost.")
    int hungerCost = 2;
    @ConfigDoc(value = "Masterwork: multiplier on the search range of a masterworked pulse.", impact = "Higher values let masterworked players find structures farther away.")
    double masterworkSearchRangeMultiplier = 1.5;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 4;
      initialCost = 1;
    }
  }
}
