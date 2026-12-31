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

package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.integration.HiddenVein;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.api.item.ItemWear;
import art.arcane.adapt.api.item.MaxDurability;
import art.arcane.adapt.content.adaptation.pickaxe.QuarryMarkers.Renderer;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.fx.TradeLooks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public class PickaxeQuarrySense extends SimpleAdaptation<PickaxeQuarrySense.Config> {
  private static final Rgb DULL = new Rgb(120, 120, 120);
  private static final Rgb SONAR_GLOW = new Rgb(159, 232, 255);
  public static final Id ID = Id.adapt("pickaxe/quarry_sense");
  private static final int MAX_SCAN_RADIUS = 32;
  private static final int MAX_BLOCK_CHECKS_PER_ACTIVATION = 4096;
  private static final int MAX_HIGHLIGHTS_PER_ACTIVATION = 16;
  /** How many more matches than the marker cap a scan gathers when match rules may reorder them. */
  private static final int RULE_OVERSCAN = 4;
  private static final List<Consumer<Scan>> SCAN_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<MatchRule> MATCH_RULES = new CopyOnWriteArrayList<>();
  private static final int SONAR_TICKS = 20;
  private static final Vec3 ORE_BOX = new Vec3(1D, 1D, 1D);
  private static final Id DIAMOND_ORE = Id.minecraft("diamond_ore");
  private static final Set<String> ELIGIBLE_PICKAXES = Set.of("iron_pickaxe", "diamond_pickaxe", "netherite_pickaxe");
  private static final Set<String> QUARRY_ORES = Set.of(
      "copper_ore", "deepslate_copper_ore", "coal_ore", "gold_ore", "iron_ore",
      "diamond_ore", "lapis_ore", "emerald_ore", "nether_quartz_ore",
      "nether_gold_ore", "redstone_ore", "deepslate_coal_ore",
      "deepslate_iron_ore", "deepslate_gold_ore", "deepslate_lapis_ore",
      "deepslate_diamond_ore", "deepslate_emerald_ore",
      "deepslate_redstone_ore");
  private final QuarryMarkers markers = new QuarryMarkers();
  private final Map<UUID, UUID> activeScans = new ConcurrentHashMap<>();
  /** Per player, so another pickaxe type or a relog does not skip the cooldown the item overlay shows. */
  private final Cooldowns scanCooldowns = cooldowns();

  public PickaxeQuarrySense() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("map"));
    setInterval(1200);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("spyglass"))
        .key("challenge_pickaxe_quarry_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_pickaxe_quarry_200", "pickaxe.quarry-sense.scans", 200, 300);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, PickaxePreferences.TRIGGER, PickaxePreferences.MATERIALS, PickaxePreferences.GLOW);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getScanRadius(level)), 1);
    statLore(v, Format.pc(getDurabilityCostPercent(level), 2), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownTicks(level) * 50D, 1), 3);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    if (!e.startsItemUse()) {
      return;
    }

    if (e.hand() != null && e.hand() != Hand.MAIN_HAND) {
      return;
    }

    PlayerRef p = e.player();
    if (!preference(p, PickaxePreferences.TRIGGER).accepts(p.isSneaking())) {
      return;
    }
    if (!p.isSneaking()) {
      if (BlockClicks.opensBlock(e)) {
        return;
      }
      for (Adaptation<?> sibling : getSkill().getAdaptations()) {
        if (sibling instanceof PickaxeChisel && sibling.getActiveLevel(p) > 0) {
          return;
        }
      }
    }
    if (scan(p)) {
      e.setCancelled(true);
    }
  }

  private boolean scan(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return false;
    }

    ItemRef hand = p.inventory().mainHand();
    if (ItemKinds.isPickaxe(hand) && !isEligiblePickaxe(hand)) {
      showPickaxeCostFailure(p);
      HudStatus.show(p, this, Text.key("adapt.pickaxe.quarry_sense.weak_pickaxe"));
      return false;
    }
    if (!isEligiblePickaxe(hand) || p.hasCooldown(hand.type())
        || !scanCooldowns.isReady(p.uuid(), getCooldownTicks(level) * 50L)) {
      return false;
    }

    if (activeScans.containsKey(p.uuid())) {
      return true;
    }

    cue(p.eyeLocation(), new FxCue(PickaxesDeclarations.CUE_SENSE_DRAW, FxArgs.builder()
            .vector("direction", p.location().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback
        .particle(Particles.ENCHANT, 14, 0, 0, 0, 0.22, 0.15)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.35f));

    int durabilityCost = getDurabilityCost(hand, level);
    if (!canApplyPickaxeCost(hand, durabilityCost)) {
      showPickaxeCostFailure(p);
      return false;
    }

    int scanRadius = getScanRadius(level);
    startScan(p, p.location(), hand.type(), level, scanRadius);
    return true;
  }

  private void startScan(PlayerRef p, Loc origin, Id pickaxeType, int level, int radius) {
    WorldRef world = origin.world();
    if (world == null) {
      return;
    }

    PickaxePreferences.Materials filter = preference(p, PickaxePreferences.MATERIALS);
    boolean anyOre = masterworked(p);
    ArrayList<BlockScan.Supplied> hiddenMatches = new ArrayList<>();
    for (HiddenVein vein : Integrations.hiddenVeins(origin, radius)) {
      Loc at = vein.location();
      if (!filter.accepts(vein.display()) || at.world() == null || !at.world().uid().equals(world.uid())
          || at.blockY() < world.minHeight()
          || at.blockY() >= world.maxHeight()) {
        continue;
      }
      double dx = at.x() - origin.x();
      double dy = at.y() - origin.y();
      double dz = at.z() - origin.z();
      double distanceSquared = (dx * dx) + (dy * dy) + (dz * dz);
      if (distanceSquared <= (double) radius * radius) {
        hiddenMatches.add(BlockScan.Supplied.at(
            at.blockX(), at.blockY(), at.blockZ(), vein.display(), distanceSquared
        ));
      }
    }

    int checks = Math.min(MAX_BLOCK_CHECKS_PER_ACTIVATION, Math.max(1, getConfig().maxBlockChecks));
    BlockScan request = BlockScan.around(origin)
        .radius(radius)
        .denseRadius(getConfig().denseScanRadius)
        .maxSamples(checks)
        .maxResults(getMaxHighlights(level) * (MATCH_RULES.isEmpty() ? 1 : RULE_OVERSCAN))
        .supply(hiddenMatches)
        .matching((Id material) -> ((anyOre ? PickaxeVein.isOre(material) : isQuarryOre(material))
            || ruled(p, material)) && filter.accepts(material))
        .onComplete((BlockScan.Result result) -> completeScan(p, pickaxeType, radius, result))
        .build();
    UUID scanId = request.submit(this, p.uuid());
    activeScans.put(p.uuid(), scanId);
  }

  private void completeScan(PlayerRef p, Id pickaxeType, int scanRadius, BlockScan.Result result) {
    UUID playerId = p.uuid();
    if (!result.scan().equals(activeScans.get(playerId))) {
      return;
    }

    boolean scheduled = AdaptApi.scheduler().runEntity(p, () -> {
      if (!activeScans.remove(playerId, result.scan()) || !p.isOnline()) {
        return;
      }

      int activeLevel = getActiveLevel(p);
      if (!canCompleteScan(activeLevel, result.world(), p.world())) {
        return;
      }

      List<BlockScan.Match> ores = ranked(p, result.matches(), getMaxHighlights(activeLevel));
      int cooldownTicks = getCooldownTicks(activeLevel);
      if (ores.isEmpty()) {
        showEmptyScan(p);
        p.setCooldown(pickaxeType, cooldownTicks);
        scanCooldowns.mark(playerId, cooldownTicks * 50L);
        return;
      }

      ItemRef currentHand = p.inventory().mainHand();
      int durabilityCost = getDurabilityCost(currentHand, activeLevel);
      if (!currentHand.type().equals(pickaxeType)
          || !isEligiblePickaxe(currentHand)
          || !canApplyPickaxeCost(currentHand, durabilityCost)
          || !applyPickaxeCost(p, currentHand, durabilityCost)) {
        showPickaxeCostFailure(p);
        p.setCooldown(pickaxeType, cooldownTicks);
        scanCooldowns.mark(playerId, cooldownTicks * 50L);
        return;
      }

      int highlightTicks = getHighlightTicks(activeLevel);
      for (BlockScan.Match ore : ores) {
        showOreMarker(p, result.world(), ore, highlightTicks, scanRadius);
      }
      p.setCooldown(pickaxeType, cooldownTicks);
      scanCooldowns.mark(playerId, cooldownTicks * 50L);
      showSuccessfulScan(p, scanRadius, ores.size());
      OreReader.scanned(this, p);
      Scan scan = new Scan(p, result.world(), scanRadius, activeLevel, List.copyOf(ores),
          System.currentTimeMillis() + (highlightTicks * 50L));
      for (Consumer<Scan> listener : SCAN_LISTENERS) {
        listener.accept(scan);
      }
    });
    if (!scheduled) {
      activeScans.remove(playerId, result.scan());
    }
  }

  private static boolean ruled(PlayerRef player, Id block) {
    for (MatchRule rule : MATCH_RULES) {
      if (rule.matches(player, block)) {
        return true;
      }
    }
    return false;
  }

  /**
   * The matches a scan outlines: with match rules, the highest rule priority first, nearer first within a priority,
   * cut to the marker cap; without, as the scan found them.
   */
  static List<BlockScan.Match> ranked(PlayerRef player, List<BlockScan.Match> matches, int cap) {
    if (MATCH_RULES.isEmpty()) {
      return matches;
    }
    List<BlockScan.Match> ordered = new ArrayList<>(matches);
    ordered.sort(Comparator.comparingInt((BlockScan.Match match) -> -priority(player, match.block()))
        .thenComparingDouble(BlockScan.Match::distanceSquared));
    return ordered.size() > cap ? List.copyOf(ordered.subList(0, cap)) : ordered;
  }

  private static int priority(PlayerRef player, Id block) {
    int best = 0;
    for (MatchRule rule : MATCH_RULES) {
      if (rule.matches(player, block)) {
        best = Math.max(best, rule.priority(player, block));
      }
    }
    return best;
  }

  /** Hears every Quarry Sense scan that outlined ores, on the player's thread. */
  public static Subscription onScan(Consumer<Scan> listener) {
    SCAN_LISTENERS.add(listener);
    return () -> SCAN_LISTENERS.remove(listener);
  }

  /** Adds block kinds a scan finds and ranks them inside the marker cap; plain ores rank 0. */
  public static Subscription extendMatches(MatchRule rule) {
    MATCH_RULES.add(rule);
    return () -> MATCH_RULES.remove(rule);
  }

  /** A scan that outlined ores: where, how wide, at what level, what it found, and when the outlines go out. */
  public record Scan(PlayerRef player, WorldRef world, int radius, int level, List<BlockScan.Match> matches,
                     long expiresAt) {
  }

  /** Extra block kinds a scan finds for a player, and their rank inside the marker cap. */
  public interface MatchRule {
    boolean matches(PlayerRef player, Id block);

    int priority(PlayerRef player, Id block);
  }

  static boolean canCompleteScan(int activeLevel, WorldRef scannedWorld, WorldRef currentWorld) {
    return activeLevel > 0 && scannedWorld != null && currentWorld != null
        && scannedWorld.uid().equals(currentWorld.uid());
  }

  private void showEmptyScan(PlayerRef p) {
    cue(p.eyeLocation(), new FxCue(PickaxesDeclarations.CUE_SENSE_EMPTY, FxArgs.EMPTY), FxPriority.TRANSITION,
        FxKind.FUNCTIONAL, p, (FxEmitter fallback) -> {
          TradeLooks.pingRig(this, p.location(), 0.3D, 1.1D, 10, DULL, FxKind.FUNCTIONAL, p);
          fallback.particle(Particles.SMOKE, 6, 0, 0, 0, 0.22, 0.02)
              .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.75f);
        });
  }

  private void showSuccessfulScan(PlayerRef p, int scanRadius, int oreCount) {
    if (MarkPort.current().renders(p)) {
      cue(p.location().add(0, 1, 0), new FxCue(PickaxesDeclarations.CUE_SONAR, FxArgs.builder().number("radius", scanRadius)
              .integer("ticks", SONAR_TICKS).build()), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p,
          (FxEmitter fallback) -> TradeLooks.pingRig(this, p.location(), 0.5D, Math.min(8D, scanRadius * 0.5D), 20,
              SONAR_GLOW, FxKind.FUNCTIONAL, p));
      fx(p.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p).sound(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.9f, 1.6f);
      xp(p, oreCount * getConfig().xpPerFoundOre);
      addStat(p, "pickaxe.quarry-sense.scans", 1);
      return;
    }
    TradeLooks.ping(this, p.location(), 0.5D, Math.min(8D, scanRadius * 0.5D), 20, SONAR_GLOW, FxKind.FUNCTIONAL, p);
    timeline(p.location().add(0, 1, 0), FxKind.FUNCTIONAL, p)
        .duration(8)
        .priority(FxPriority.GAMEPLAY)
        .cullRadius(Math.min(48, scanRadius + 8))
        .frame((fxE, tick, progress) -> {
          if (tick == 0 || tick == 3 || tick == 6) {
            fxE.sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5f, (float) (1.0D + (progress * 0.8D)));
          }
        })
        .start();
    fx(p.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p).sound(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.9f, 1.6f);
    xp(p, oreCount * getConfig().xpPerFoundOre);
    addStat(p, "pickaxe.quarry-sense.scans", 1);
  }

  /** Ticks until the sonar ring, sweeping out to {@code radius} in {@link #SONAR_TICKS}, reaches {@code distance}. */
  static int sonarDelay(double distance, double radius) {
    if (radius <= 0D || distance <= 0D) {
      return 0;
    }
    return (int) Math.round(Math.min(1D, distance / radius) * SONAR_TICKS);
  }

  private void showOreMarker(PlayerRef p, WorldRef world, BlockScan.Match ore, int durationTicks, int scanRadius) {
    Loc location = new Loc(world, ore.x(), ore.y(), ore.z());
    Rgb color = preference(p, PickaxePreferences.GLOW).color(oreColor(ore.block()));
    QuarryMarkers.Marker marker = markers.reserve(p.uuid(), world.uid(), ore.x(), ore.y(), ore.z());
    if (marker == null) {
      return;
    }
    int delay = MarkPort.current().renders(p) ? sonarDelay(Math.sqrt(ore.distanceSquared()), scanRadius) : 0;
    if (!AdaptApi.scheduler().runAt(location, () -> {
      if (!markers.current(marker)) {
        return;
      }
      if (!world.isChunkLoaded(ore.x() >> 4, ore.z() >> 4)
          || (!ore.supplied() && !world.blockAt(ore.x(), ore.y(), ore.z()).type().equals(ore.block()))
          || !AdaptApi.scheduler().runEntity(p, () -> reveal(p, marker, location, ore.block(), color, durationTicks),
              () -> markers.discard(marker))) {
        markers.discard(marker);
      }
    }, delay)) {
      markers.discard(marker);
    }
  }

  private void reveal(PlayerRef player, QuarryMarkers.Marker marker, Loc location, Id material, Rgb color, int ticks) {
    if (!player.isOnline() || !location.world().uid().equals(player.world().uid()) || !markers.current(marker)) {
      markers.discard(marker);
      return;
    }
    Renderer renderer = submitOre(this, player, location, material, color, ticks);
    if (renderer == null) {
      markers.discard(marker);
      return;
    }
    // The block can break on another region while the ports are submitting the mark or display.
    if (!markers.shown(marker, renderer) || !AdaptApi.scheduler().runGlobal(() -> markers.discard(marker), ticks + 1L)) {
      markers.discard(marker);
      clearOre(marker.clear(renderer));
    }
  }

  private void clearOre(QuarryMarkers.Clear marker) {
    String key = marker.spot().key();
    if (marker.renderer() == Renderer.MARK) {
      MarkPort.current().clearViewerKey(getId().toString(), key, marker.viewer());
    } else {
      displays().clearViewerKey(getId().toString(), key, marker.viewer());
    }
  }

  /** Shows {@code material} at {@code location} as a glowing block only {@code viewer} sees, on the owner's channel. */
  public static boolean showOre(Adaptation<?> owner, PlayerRef viewer, Loc location, Id material, Rgb color,
                                int durationTicks) {
    return submitOre(owner, viewer, location, material, color, durationTicks) != null;
  }

  private static Renderer submitOre(Adaptation<?> owner, PlayerRef viewer, Loc location, Id material, Rgb color,
                                    int durationTicks) {
    MarkPort marks = MarkPort.current();
    String key = "ore-" + location.blockX() + ":" + location.blockY() + ":" + location.blockZ();
    if (marks.renders(viewer) && marks.box(owner.getId().toString(), key, viewer,
        new Loc(location.world(), location.blockX(), location.blockY(), location.blockZ()), ORE_BOX,
        MarkStyle.outline(color).filled(0.18F).seenThroughWalls(), durationTicks)) {
      return Renderer.MARK;
    }
    BlockStateRef block = items().blockState(material);
    if (block == null) {
      return null;
    }
    return displays().showBlock(
        owner.getId().toString(),
        key,
        viewer,
        location,
        block,
        color,
        durationTicks
    ) ? Renderer.DISPLAY : null;
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    clearViewer(player.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    for (QuarryMarkers.Clear marker : markers.broken(e.block())) {
      clearOre(marker);
    }
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    clearViewer(e.player().uuid());
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    clearViewer(e.player().uuid());
  }

  private void clearViewer(UUID playerId) {
    markers.clear(playerId);
    activeScans.remove(playerId);
    BlockScan.cancel(this, playerId);
    displays().clearViewer(getId().toString(), playerId);
    MarkPort.current().clearViewer(getId().toString(), playerId);
  }

  @Override
  public void unregister() {
    markers.close();
    activeScans.clear();
    BlockScan.cancelAll(this);
    displays().clearChannel(getId().toString());
    MarkPort.current().clearChannel(getId().toString());
    super.unregister();
  }

  public static Rgb oreColor(Id material) {
    String name = material.path();
    if (name.contains("redstone")) {
      return new Rgb(255, 60, 60);
    }
    if (name.contains("diamond")) {
      return new Rgb(90, 230, 235);
    }
    if (name.contains("emerald")) {
      return new Rgb(70, 230, 100);
    }
    if (name.contains("gold")) {
      return new Rgb(255, 205, 55);
    }
    if (name.contains("lapis")) {
      return new Rgb(55, 105, 230);
    }
    if (name.contains("copper")) {
      return new Rgb(220, 120, 75);
    }
    if (name.contains("iron")) {
      return new Rgb(225, 205, 185);
    }
    return new Rgb(170, 220, 235);
  }

  private boolean isEligiblePickaxe(ItemRef hand) {
    return PickaxeTiers.reaches(hand, ELIGIBLE_PICKAXES, DIAMOND_ORE);
  }

  private boolean isQuarryOre(Id type) {
    return type.isMinecraft() && QUARRY_ORES.contains(type.path());
  }

  private boolean canApplyPickaxeCost(ItemRef hand, int durabilityCost) {
    if (hand == null || hand.isEmpty()) {
      return false;
    }
    int typeMax = items().maxDurability(hand.type());
    if (!reducesMaxDurability()) {
      return (long) hand.damage() + durabilityCost < typeMax;
    }

    int currentMax = Math.max(1, hand.maxDamage());
    int currentDamage = Math.max(0, hand.damage());
    return (long) currentMax - durabilityCost > currentDamage + 1L;
  }

  private void showPickaxeCostFailure(PlayerRef p) {
    cue(p.eyeLocation(), new FxCue(PickaxesDeclarations.CUE_COST_FAIL, FxArgs.builder()
            .vector("direction", p.location().direction()).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p,
        (FxEmitter fallback) -> fallback
        .particle(Particles.SMOKE, 8, 0, 0, 0, 0.2, 0.03)
        .dustBurst(Rgb.of(0x555555), 6, 0.2, 1.0f)
        .sound(Sounds.BLOCK_ANVIL_PLACE, 0.5f, 0.55f));
  }

  private boolean applyPickaxeCost(PlayerRef p, ItemRef hand, int durabilityCost) {
    if (reducesMaxDurability()) {
      return tryReduceMaxDurability(p, hand, durabilityCost);
    }

    return tryDamagePickaxe(p, hand, durabilityCost);
  }

  /** Without per-stack max durability (before 1.20.5) the cost is taken as damage instead. */
  private boolean reducesMaxDurability() {
    return getConfig().costsReduceMaxDurability && MaxDurability.perStack();
  }

  private boolean tryDamagePickaxe(PlayerRef p, ItemRef hand, int durabilityCost) {
    if (hand.isEmpty()) {
      return false;
    }

    int maxDurability = items().maxDurability(hand.type());
    int currentDamage = hand.damage();
    if (currentDamage + durabilityCost >= maxDurability) {
      return false;
    }

    return ItemWear.setDamage(p, p.inventory().heldSlot(), currentDamage + durabilityCost);
  }

  private boolean tryReduceMaxDurability(PlayerRef p, ItemRef hand, int durabilityCost) {
    if (hand.isEmpty()) {
      return false;
    }

    int currentMax = Math.max(1, hand.maxDamage());
    int currentDamage = Math.max(0, hand.damage());
    int newMax = currentMax - durabilityCost;
    if (newMax <= currentDamage + 1) {
      return false;
    }

    hand.setMaxDamage(Math.max(1, newMax));
    if (p.inventory().mainHand().maxDamage() != hand.maxDamage()) {
      p.inventory().setMainHand(hand);
    }
    return true;
  }

  public int getScanRadius(int level) {
    return Math.min(MAX_SCAN_RADIUS, Math.max(4, (int) Math.round(getConfig().scanRadiusBase + (getLevelPercent(level) * getConfig().scanRadiusFactor))));
  }

  private int getMaxHighlights(int level) {
    return Math.min(MAX_HIGHLIGHTS_PER_ACTIVATION, Math.max(1, (int) Math.round(getConfig().maxHighlightsBase + (getLevelPercent(level) * getConfig().maxHighlightsFactor))));
  }

  private int getHighlightTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().highlightTicksBase + (getLevelPercent(level) * getConfig().highlightTicksFactor)));
  }

  private int getCooldownTicks(int level) {
    return Math.max(10, (int) Math.round(getConfig().cooldownTicksBase - (getLevelPercent(level) * getConfig().cooldownTicksFactor)));
  }

  private int getDurabilityCost(ItemRef hand, int level) {
    int maxDurability = Math.max(1, items().maxDurability(hand.type()));
    return Math.max(1, (int) Math.round(maxDurability * getDurabilityCostPercent(level)));
  }

  private double getDurabilityCostPercent(int level) {
    return Math.max(getConfig().minDurabilityCostPercent,
        getConfig().durabilityCostPercentBase - (costLevelPercent(level) * getConfig().durabilityCostPercentFactor));
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  private static ViewerDisplayPort displays() {
    return ViewerDisplayPort.current();
  }

  @ConfigDescription("Sneak-right-click a block with an iron+ pickaxe to reveal nearby ores as private glowing block displays.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Costs Reduce Max Durability for the Pickaxe Quarry Sense adaptation.", impact = "True reduces max durability instead of adding normal damage.")
    boolean costsReduceMaxDurability = false;
    @ConfigDoc(value = "Controls Scan Radius Base for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double scanRadiusBase = 10;
    @ConfigDoc(value = "Controls Scan Radius Factor for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double scanRadiusFactor = 18;
    @ConfigDoc(value = "Maximum world block checks made by one Quarry Sense activation.", impact = "Higher values improve ore detection but increase total budgeted scan work; values above the hard safety cap are clamped.")
    int maxBlockChecks = 2048;
    @ConfigDoc(value = "Radius searched completely before the remaining Quarry Sense budget is spread across the full range.", impact = "Higher values prioritize nearby accuracy; lower values reserve more samples for distant ore.")
    int denseScanRadius = 6;
    @ConfigDoc(value = "Controls Max Highlights Base for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxHighlightsBase = 6;
    @ConfigDoc(value = "Controls Max Highlights Factor for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxHighlightsFactor = 10;
    @ConfigDoc(value = "Controls Highlight Ticks Base for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double highlightTicksBase = 90;
    @ConfigDoc(value = "Controls Highlight Ticks Factor for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double highlightTicksFactor = 90;
    @ConfigDoc(value = "Controls Cooldown Ticks Base for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksBase = 60;
    @ConfigDoc(value = "Controls Cooldown Ticks Factor for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownTicksFactor = 40;
    @ConfigDoc(value = "Controls Durability Cost Percent Base for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double durabilityCostPercentBase = 0.006;
    @ConfigDoc(value = "Controls Durability Cost Percent Factor for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double durabilityCostPercentFactor = 0.0045;
    @ConfigDoc(value = "Controls Min Durability Cost Percent for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double minDurabilityCostPercent = 0.001;
    @ConfigDoc(value = "Controls Xp Per Found Ore for the Pickaxe Quarry Sense adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerFoundOre = 6;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}
