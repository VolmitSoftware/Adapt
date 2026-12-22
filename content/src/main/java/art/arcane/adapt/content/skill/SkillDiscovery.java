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
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.XpSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.MutationKit;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.api.player.DiscoverySubject;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.discovery.FieldGuide;
import art.arcane.adapt.content.adaptation.discovery.LongRoad;
import art.arcane.adapt.content.adaptation.discovery.Scholar;
import art.arcane.adapt.content.adaptation.discovery.Survivor;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryBetterMending;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFindEvent;
import art.arcane.adapt.content.adaptation.discovery.FoundGear;
import art.arcane.adapt.content.adaptation.discovery.InsightLens;
import art.arcane.adapt.content.adaptation.discovery.InsightReads;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryInsight;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryNames;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryPolymath;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryRelicAppraiser;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryTrailblazer;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryUnity;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryVillagerAtt;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.adaptation.discovery.blocks.DiscoveryFuel;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.discovery.upgraded.UnityPrime;
import art.arcane.adapt.content.motion.RideTracker;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerAdvancementDoneEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.platform.world.WorldRef;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

public class SkillDiscovery extends SimpleSkill<SkillDiscovery.Config> {
  public static final Id ID = Id.adapt("discovery");
  private final XpSource discovered = xpSource("new", Text.key("adapt.xp_guide.discovery.new"));
  private final XpSource chunk = xpSource("chunk", Text.key("adapt.xp_guide.discovery.chunk"));
  private final XpSource lootContainer = xpSource("loot-container", Text.key("adapt.xp_guide.discovery.loot"));
  private final XpSource advancement = xpSource("advancement", Text.key("adapt.xp_guide.discovery.advancement"));
  private final XpSource worlds = xpSource("world", Text.key("adapt.xp_guide.discovery.world"));
  private final XpSource orbs = xpSource("orbs", Text.key("adapt.xp_guide.discovery.orbs"));
  static final String UNKNOWN_ENTITY_TYPE = "UNKNOWN";
  private static final double DISCOVERY_RARE_VALUE = 24.0D;
  private static final long TARGET_CHECK_INTERVAL_MILLIS = 500L;
  private static final long STUDIED_CHECK_INTERVAL_MILLIS = 500L;
  private static final String STUDIED_CHANNEL = ID + "/studied";
  private static final Rgb STUDIED = new Rgb(85, 255, 255);
  private static final GlowLayer STUDIED_LAYER = new GlowLayer(Id.adapt("glow/discovery_studied"), 440);

  private static final List<BiConsumer<PlayerRef, Double>> NOVELTY = new CopyOnWriteArrayList<>();
  private final Cooldowns targetCheckThrottle = cooldowns();
  private final Map<UUID, TargetObservation> lastTargetObservations = playerState();
  private final Map<UUID, ItemScans> itemScans = playerState();
  private final Map<UUID, OrbBurst> orbBursts = playerState();
  private final Map<UUID, Map<UUID, Integer>> studiedGlows = playerState();
  private final Map<UUID, Map<UUID, Long>> fightHits = playerState();
  private final Map<UUID, Map<UUID, Long>> fightStrikes = playerState();
  private final RideTracker rides = new RideTracker(playerState(), (EntityRef vehicle) -> true,
      (PlayerRef rider, EntityRef vehicle, double distance) -> discoverChunk(rider, rider.location()));
  private int targetCursor;



  public SkillDiscovery() {
    super(ID);
    registerConfiguration(Config.class);
    setColor(SkillMaterial.DISCOVERY.primary());
    setInterval(50);
    setIcon(Id.minecraft("filled_map"));
    registerAdaptation(DiscoveryUnity.ID, DiscoveryUnity::new);
    registerAdaptation(DiscoveryArmor.ID, DiscoveryArmor::new);
    registerAdaptation(DiscoveryXpResist.ID, DiscoveryXpResist::new);
    registerAdaptation(DiscoveryVillagerAtt.ID, DiscoveryVillagerAtt::new);
    registerAdaptation(DiscoveryBetterMending.ID, DiscoveryBetterMending::new);
    registerAdaptation(DiscoveryArchaeologist.ID, DiscoveryArchaeologist::new);
    registerAdaptation(DiscoveryCartographerPulse.ID, DiscoveryCartographerPulse::new);
    registerAdaptation(DiscoveryInsight.ID, DiscoveryInsight::new);
    registerAdaptation(DiscoveryTrailblazer.ID, DiscoveryTrailblazer::new);
    registerAdaptation(DiscoveryFieldNotes.ID, DiscoveryFieldNotes::new);
    registerAdaptation(DiscoveryPolymath.ID, DiscoveryPolymath::new);
    registerAdaptation(DiscoveryRelicAppraiser.ID, DiscoveryRelicAppraiser::new);
    registerAdaptation(DiscoverySixthSense.ID, DiscoverySixthSense::new);
    registerAdaptation(DiscoveryKeenEye.ID, DiscoveryKeenEye::new);
    registerMastery(FieldGuide.ID, Text.key("adapt.skill.discovery.mastery.field_guide"), FieldGuide.MEMBERS,
        new Mastery.Voice(Sounds.ITEM_BOOK_PAGE_TURN, 0.8F));
    registerMastery(LongRoad.ID, Text.key("adapt.skill.discovery.mastery.long_road"), LongRoad.MEMBERS,
        new Mastery.Voice(Sounds.ITEM_LODESTONE_COMPASS_LOCK, 0.9F));
    registerMastery(Scholar.ID, Text.key("adapt.skill.discovery.mastery.scholar"), Scholar.MEMBERS,
        new Mastery.Voice(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 1.1F));
    registerMastery(Survivor.ID, Text.key("adapt.skill.discovery.mastery.survivor"), Survivor.MEMBERS,
        new Mastery.Voice(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.7F));
    registerMutationKit(MutationKit.builder()
        .words(Text.key("adapt.mutated.noun.discovery"), Text.key("adapt.mutated.adjective.discovery"))
        .fuel(DiscoveryFuel::new)
        .toolUpgrade(Omniscience.ID, Omniscience::new,
            List.of(DiscoveryInsight.ID, DiscoveryKeenEye.ID, DiscoverySixthSense.ID), Set.of())
        .upgrade(UnityPrime.ID, UnityPrime::new, List.of(DiscoveryUnity.ID, DiscoveryPolymath.ID), Set.of())
        .upgrade(ExplorersLuck.ID, ExplorersLuck::new,
            List.of(DiscoveryTrailblazer.ID, DiscoveryFieldNotes.ID, DiscoveryRelicAppraiser.ID), Set.of())
        .sounds(SoundPalette.of(Id.minecraft("block.lodestone.hit"), Id.minecraft("item.spyglass.use"),
            Id.minecraft("item.spyglass.stop_using"), Id.minecraft("entity.item_frame.rotate_item")))
        .tint(Rgb.of(0xd8f4ff))
        // Better Mending, also run by Unity Prime.
        .build());

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("item_frame")).key("challenge_discover_items_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("chest"))
            .key("challenge_discover_items_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_discover_items_50", "discovery.items", 50, 500);
    registerMilestone("challenge_discover_items_250", "discovery.items", 250, 1500);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("grass_block")).key("challenge_discover_blocks_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("stone_bricks"))
            .key("challenge_discover_blocks_250")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_discover_blocks_50", "discovery.blocks", 50, 500);
    registerMilestone("challenge_discover_blocks_250", "discovery.blocks", 250, 1500);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("egg")).key("challenge_discover_mobs_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("spawner"))
            .key("challenge_discover_mobs_75")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_discover_mobs_25", "discovery.mobs", 25, 500);
    registerMilestone("challenge_discover_mobs_75", "discovery.mobs", 75, 1500);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("map")).key("challenge_discover_biomes_10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("filled_map"))
            .key("challenge_discover_biomes_40")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_discover_biomes_10", "discovery.biomes", 10, 500);
    registerMilestone("challenge_discover_biomes_40", "discovery.biomes", 40, 1500);

    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("apple")).key("challenge_discover_foods_10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("golden_apple"))
            .key("challenge_discover_foods_30")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_discover_foods_10", "discovery.foods", 10, 500);
    registerMilestone("challenge_discover_foods_30", "discovery.foods", 30, 1500);
    pulseLearners(this::getInterval, this::pulseItemScans);
    pulseLearners(() -> STUDIED_CHECK_INTERVAL_MILLIS, this::markStudied);
    registerGroup(Text.key("adapt.skill.discovery.group.exploring"), List.of(Id.parseAdapt("adapt:discovery/insight"), Id.parseAdapt("adapt:discovery/keen_eye"), Id.parseAdapt("adapt:discovery/sixth_sense"), Id.parseAdapt("adapt:discovery/cartographer_pulse"), Id.parseAdapt("adapt:discovery/trailblazer"), Id.parseAdapt("adapt:discovery/archaeologist"), Id.parseAdapt("adapt:discovery/relic_appraiser"), Id.parseAdapt("adapt:discovery/world_armor")));
    registerGroup(Text.key("adapt.skill.discovery.group.experience"), List.of(Id.parseAdapt("adapt:discovery/field_notes"), Id.parseAdapt("adapt:discovery/villager_att"), Id.parseAdapt("adapt:discovery/better_mending"), Id.parseAdapt("adapt:discovery/xp_resist"), Id.parseAdapt("adapt:discovery/polymath"), Id.parseAdapt("adapt:discovery/unity")));
  }


  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    shouldReturnForPlayer(e.player(), () -> scheduleSeeWorld(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEntityEvent e) {
    if (e.clickedPosition() == null) {
      return;
    }
    shouldReturnForPlayer(e.player(), e, () -> seeEntity(e.player(), e.clicked()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPickupItemEvent e) {
    if (e.entity() instanceof PlayerRef p) {
      shouldReturnForPlayer(p, e, () -> seeItem(p, e.item().item()));
    }

  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    if (!getConfig().discoverContainerItems) {
      return;
    }
    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> {
      if (!getConfig().discoverVirtualContainers && !realContainer(p, e)) {
        return;
      }
      ItemScans scans = itemScans.computeIfAbsent(p.uuid(), (UUID ignored) -> new ItemScans());
      long now = System.currentTimeMillis();
      if (scans.open(e.inventory(), e.holderBlock(), e.holderEntity(), now, getConfig().containerRescanSeconds * 1000L)) {
        scans.step(p, getConfig().itemScanSlotsPerTick, now, getConfig().inventorySweepMillis, (Id type) -> seeItem(p, type));
      }
    });
  }

  /** A block, an entity or the player's own ender chest holds it; plugin menus and other made-up inventories do not. */
  private static boolean realContainer(PlayerRef p, InventoryOpenEvent e) {
    return e.holderBlock() != null || e.holderEntity() != null || e.inventory().equals(p.enderChest());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    ItemScans scans = itemScans.get(e.player().uuid());
    if (scans != null) {
      scans.close();
    }
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    if (!masterworked) {
      fightHits.remove(player.uuid());
      markStudied(player, 0L);
    }
    if (!capstone(player)) {
      fightStrikes.remove(player.uuid());
    }
  }

  @Override
  public Map<String, String> masteryPerkValues(Id mastery) {
    if (FieldGuide.ID.equals(mastery)) {
      return adaptation(DiscoveryFieldNotes.class).map(DiscoveryFieldNotes::fieldGuideValues).orElse(Map.of());
    }
    if (Scholar.ID.equals(mastery)) {
      return adaptation(DiscoveryUnity.class).map(DiscoveryUnity::scholarValues).orElse(Map.of());
    }
    if (Survivor.ID.equals(mastery)) {
      return adaptation(DiscoveryArmor.class).map(DiscoveryArmor::survivorValues).orElse(Map.of());
    }
    return Map.of();
  }

  @Override
  public Map<String, String> masterworkCapstoneValues() {
    return Map.of("range", Format.f(getConfig().capstoneStudiedRange, 0));
  }

  @Override
  public Optional<Text> masteryMenu(Id mastery) {
    return Scholar.ID.equals(mastery) && adaptation(DiscoveryUnity.class).isPresent() ? Optional.of(Scholar.menuLabel())
        : Optional.empty();
  }

  @Override
  public boolean openMasteryMenu(PlayerRef player, Id mastery) {
    return Scholar.ID.equals(mastery)
        && adaptation(DiscoveryUnity.class).map((DiscoveryUnity unity) -> Scholar.open(unity, player)).orElse(false);
  }

  private <A extends Adaptation<?>> Optional<A> adaptation(Class<A> type) {
    for (Adaptation<?> adaptation : getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return Optional.of(type.cast(adaptation));
      }
    }
    return Optional.empty();
  }

  @Override
  public Map<String, String> masterworkPerkValues() {
    return Map.of("range", Format.f(getConfig().masterworkStudiedRange, 0),
        "fight", Format.duration((double) getConfig().masterworkFightGapMillis, 0));
  }

  /**
   * The masterwork perk: a species whose Field Notes bonus has reached the player's cap is Studied. Never for players
   * or for a player without the masterwork.
   */
  public boolean studied(PlayerRef p, Id species) {
    if (species == null || !masterworked(p) || shouldReturnForPlayer(p)) {
      return false;
    }
    DiscoveryFieldNotes notes = fieldNotes();
    return notes != null && notes.capped(p, species);
  }

  private DiscoveryFieldNotes fieldNotes() {
    return adaptation(DiscoveryFieldNotes.class).orElse(null);
  }

  /** The masterwork perk: Studied creatures near the player glow for them alone, through walls; farther with the Capstone. */
  void markStudied(PlayerRef p, long elapsedMillis) {
    Map<UUID, Integer> marked = studiedGlows.get(p.uuid());
    DiscoveryFieldNotes notes = fieldNotes();
    if (notes == null || !masterworked(p) || shouldReturnForPlayer(p)) {
      if (marked != null) {
        studiedGlows.remove(p.uuid());
        marked.forEach((UUID mob, Integer entityId) -> unmarkStudied(p, mob, entityId));
      }
      return;
    }
    double reach = capstone(p) ? getConfig().capstoneStudiedRange : getConfig().masterworkStudiedRange;
    Vec3 eye = p.location().position();
    List<LivingRef> seen = new ArrayList<>();
    for (EntityRef entity : p.nearbyEntities(reach, reach, reach)) {
      if (entity instanceof LivingRef living && !(living instanceof PlayerRef) && living.isValid() && !living.isDead()
          && eye.distanceSquared(living.location().position()) <= reach * reach && notes.capped(p, living.type())) {
        seen.add(living);
      }
    }
    seen.sort(Comparator.comparingDouble((LivingRef living) -> eye.distanceSquared(living.location().position())));
    Map<UUID, Integer> current = new HashMap<>();
    for (LivingRef living : seen.subList(0, Math.min(seen.size(), Math.max(0, getConfig().masterworkMaxStudiedGlows)))) {
      current.put(living.uuid(), living.entityId());
      if ((marked == null || !marked.containsKey(living.uuid()))
          && !MarkViews.entity(STUDIED_CHANNEL, living.uuid().toString(), p, living, STUDIED, 0)) {
        ViewerGlowPort.current().set(STUDIED_LAYER, living, p, GlowColor.AQUA);
      }
    }
    if (marked != null) {
      marked.forEach((UUID mob, Integer entityId) -> {
        if (!current.containsKey(mob)) {
          unmarkStudied(p, mob, entityId);
        }
      });
    }
    if (current.isEmpty()) {
      studiedGlows.remove(p.uuid());
    } else {
      studiedGlows.put(p.uuid(), current);
    }
  }

  private static void unmarkStudied(PlayerRef p, UUID mob, int entityId) {
    MarkViews.clearViewerKey(STUDIED_CHANNEL, mob.toString(), p.uuid());
    ViewerGlowPort.current().unset(STUDIED_LAYER, mob, entityId, p);
  }

  /**
   * The masterwork perk: a Studied creature's first hit on the player in each fight deals nothing. A fight with that
   * creature ends once it has gone the fight gap without hitting the player.
   */
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || AbilityDamage.fixed(e)) {
      return;
    }
    EntityRef damager = e.damager() instanceof ProjectileRef projectile ? projectile.shooter() : e.damager();
    if (!(damager instanceof LivingRef mob) || mob instanceof PlayerRef || !studied(p, mob.type())) {
      return;
    }
    long now = System.currentTimeMillis();
    long gap = Math.max(0L, getConfig().masterworkFightGapMillis);
    Map<UUID, Long> fights = fightHits.computeIfAbsent(p.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    fights.values().removeIf((Long at) -> now - at > gap);
    if (fights.put(mob.uuid(), now) == null) {
      e.setDamage(0D);
      fx(p.location().add(0D, 1D, 0D), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p)
          .sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.4F);
    }
  }

  /**
   * The Capstone: the player's first hit on a Studied creature in each fight is a critical hit, the vanilla critical
   * multiplier on a hit that was not one already. A fight ends once the player has gone the fight gap without hitting it.
   */
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onStrike(EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager() instanceof ProjectileRef projectile ? projectile.shooter() : e.damager();
    if (!(damager instanceof PlayerRef p) || !(e.entity() instanceof LivingRef mob) || mob instanceof PlayerRef
        || AbilityDamage.fixed(e) || !capstone(p) || !studied(p, mob.type())) {
      return;
    }
    long now = System.currentTimeMillis();
    long gap = Math.max(0L, getConfig().masterworkFightGapMillis);
    Map<UUID, Long> fights = fightStrikes.computeIfAbsent(p.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    fights.values().removeIf((Long at) -> now - at > gap);
    if (fights.put(mob.uuid(), now) == null && !e.isCritical()) {
      e.setDamage(e.damage() * getConfig().capstoneCritMultiplier);
      fx(mob.location().add(0D, 1D, 0D), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p)
          .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.8F, 1.0F);
    }
  }

  private void pulseItemScans(PlayerRef p, long elapsedMillis) {
    if (!getConfig().discoverContainerItems || shouldReturnForPlayer(p)) {
      return;
    }
    ItemScans scans = itemScans.computeIfAbsent(p.uuid(), (UUID ignored) -> new ItemScans());
    scans.step(p, getConfig().itemScanSlotsPerTick, System.currentTimeMillis(), getConfig().inventorySweepMillis,
        (Id type) -> seeItem(p, type));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> {
      if (e.recipeKey() != null) {
        seeCraftedRecipe(p, e.recipeKey().toString());
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    shouldReturnForPlayer(e.player(), e, () -> {
      seeItem(e.player(), e.item());
      seeFood(e.player(), e.item().type());
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    shouldReturnForPlayer(e.player(), e, () -> {
      if (e.clickedBlock() != null) {
        seeBlock(e.player(), e.clickedBlock().state(), e.clickedBlock().location());
      }
    });

  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerExpChangeEvent e) {
    shouldReturnForPlayer(e.player(), () -> {
      if (e.amount() > 0 && e.player().level() > 0) {
        int payable = orbBursts.computeIfAbsent(e.player().uuid(), (UUID id) -> new OrbBurst()).take(e.amount(),
            System.currentTimeMillis(), getConfig().orbXpWindowSeconds * 1000L, getConfig().orbXpPerWindow);
        if (payable > 0) {
          orbs.award(e.player(), payable);
        }
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    Loc from = e.from();
    Loc to = e.to();
    if (to == null || to.world() == null || !from.sameWorld(to)
        || (from.chunkX() == to.chunkX() && from.chunkZ() == to.chunkZ())) {
      return;
    }
    PlayerRef p = e.player();
    shouldReturnForPlayer(p, e, () -> discoverChunk(p, to));
  }

  /** Bukkit fires no move event for a passenger of a living mount they do not steer, so the tick samples rides. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityMountEvent e) {
    if (e.entity() instanceof PlayerRef p) {
      rides.mounted(p, e.mount());
    }
  }

  private void discoverChunk(PlayerRef p, Loc at) {
    PlayerProfile profile = getPlayer(p);
    if (at.world() != null && profile != null && profile.discoverChunk(at.world().uid(), at.chunkX(), at.chunkZ())) {
      chunk.awardSilent(p, getConfig().discoverChunkXP);
      novelty(p, getConfig().discoverChunkXP);
      found(p, at, null);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerLootGenerateEvent e) {
    shouldReturnForPlayer(e.player(), () -> {
      lootContainer.award(e.player(), e.location(), getConfig().discoverLootContainerXP);
      novelty(e.player(), getConfig().discoverLootContainerXP);
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAdvancementDoneEvent e) {
    double amount = advancementXp(e.advancement(), e.frame(), getConfig().advancementTaskXP,
        getConfig().advancementGoalXP, getConfig().advancementChallengeXP);
    if (amount > 0D) {
      shouldReturnForPlayer(e.player(), () -> advancement.award(e.player(), amount));
    }
  }

  static double advancementXp(Id advancement, AdvancementFrame frame, double taskXp, double goalXp, double challengeXp) {
    if (frame == null || Id.ADAPT.equals(advancement.namespace()) || advancement.path().startsWith("recipes/")) {
      return 0D;
    }
    double amount = switch (frame) {
      case TASK -> taskXp;
      case GOAL -> goalXp;
      case CHALLENGE -> challengeXp;
    };
    return Math.max(0D, amount);
  }

  private void scheduleSeeWorld(PlayerRef p) {
    try {
      AdaptApi.scheduler().runEntity(p, () -> seeWorld(p, p.world()), 15);
    } catch (Exception e) {
      AdaptApi.log().error("Failed to discover world " + p.world().name(), null);
    }
  }

  public void seeBlock(PlayerRef p, BlockStateRef bd, Loc l) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null) {
      return;
    }
    if (playerData.discover(DiscoveryKind.BLOCK, bd.type().toString(), new DiscoverySubject.Block(l))) {
      double value = getValue(bd);
      discovered.award(p, getConfig().discoverBlockBaseXP + (value * getConfig().discoverBlockValueXPMultiplier));
      novelty(p, getConfig().discoverBlockBaseXP + (value * getConfig().discoverBlockValueXPMultiplier));
      addStat(p, "discovery.blocks", 1);
      celebrateDiscovery(p, l.add(0.5, 0.5, 0.5), value, bd.type());
      found(p, l, DiscoveryKind.BLOCK);
    }

    seeItem(p, bd.type());
  }

  private void celebrateDiscovery(PlayerRef cause, Loc loc, double value, Id found) {
    boolean force = getConfig().forceDiscoveryParticles;
    FxPriority priority = force ? FxPriority.GAMEPLAY : FxPriority.AMBIENT;
    if (Declarations.registered()) {
      cue(loc, new FxCue(DiscoveryDeclarations.CUE_DISCOVERY_FIND, FxArgs.builder().flag("rare", value >= DISCOVERY_RARE_VALUE)
          .flag("force", force).build()), priority, FxKind.AESTHETIC, cause, (FxEmitter fallback) -> {
      });
      return;
    }
    boolean rare = value >= DISCOVERY_RARE_VALUE;
    FxPresets.discovery(this, cause, loc.add(0D, 0.75D, 0D), FxArgs.builder().id("item", found).build(), found, priority,
        (FxEmitter accents) -> {
      if (force) {
        accents.forced();
      }
      if (rare) {
        accents.chord(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.0F, Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.3F, 1.0F);
      }
    });
  }

  public void seeItem(PlayerRef p, Id bd) {
    seeItem(p, bd, null);
  }

  private void seeItem(PlayerRef p, Id bd, ItemRef stack) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null) {
      return;
    }
    DiscoverySubject subject = stack == null ? null : new DiscoverySubject.Item(stack);
    if (playerData.discover(DiscoveryKind.ITEM, DiscoveryNames.enumName(bd), subject)) {
      discovered.award(p, getConfig().discoverItemBaseXP + (getValue(bd) * getConfig().discoverItemValueXPMultiplier));
      novelty(p, getConfig().discoverItemBaseXP + (getValue(bd) * getConfig().discoverItemValueXPMultiplier));
      addStat(p, "discovery.items", 1);
      found(p, p.location(), DiscoveryKind.ITEM);
    }
  }

  public void seeItem(PlayerRef p, ItemRef bd) {
    seeItem(p, bd.type(), bd);
    Map<Id, Integer> m = bd.enchantments();

    for (Id i : m.keySet()) {
      seeEnchant(p, i, m.get(i));
    }
  }

  public void seeCraftedRecipe(PlayerRef p, String key) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null) {
      return;
    }
    if (playerData.discover(DiscoveryKind.RECIPE, key)) {
      discovered.award(p, getConfig().discoverRecipeBaseXP);
      novelty(p, getConfig().discoverRecipeBaseXP);
      found(p, p.location(), DiscoveryKind.RECIPE);
    }
  }

  public void seeFood(PlayerRef p, Id bd) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null) {
      return;
    }
    if (playerData.discover(DiscoveryKind.FOOD, DiscoveryNames.enumName(bd))) {
      discovered.award(p, getConfig().discoverFoodTypeXP);
      novelty(p, getConfig().discoverFoodTypeXP);
      addStat(p, "discovery.foods", 1);
      found(p, p.location(), DiscoveryKind.FOOD);
    }
  }

  public void seeEntity(PlayerRef p, EntityRef bd) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null) {
      return;
    }
    if (playerData.discover(DiscoveryKind.MOB, bd.type() == null ? UNKNOWN_ENTITY_TYPE : DiscoveryNames.enumName(bd.type()),
        new DiscoverySubject.Mob(bd))) {
      discovered.award(p, getConfig().discoverEntityTypeXP);
      novelty(p, getConfig().discoverEntityTypeXP);
      addStat(p, "discovery.mobs", 1);
      found(p, p.location(), DiscoveryKind.MOB);
    }

    if (bd instanceof PlayerRef seen) {
      seePlayer(p, seen);
    }

    if (bd instanceof LivingRef living) {
      for (EffectInstance i : living.effects()) {
        seePotionEffect(p, i);
      }
    }
  }

  public void seePlayer(PlayerRef p, PlayerRef bd) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null) {
      return;
    }
    if (playerData.discover(DiscoveryKind.PERSON, bd.uuid().toString())) {
      discovered.award(p, getConfig().discoverPlayerXP);
      novelty(p, getConfig().discoverPlayerXP);
      found(p, p.location(), DiscoveryKind.PERSON);
    }
  }

  public void seeEnchant(PlayerRef p, Id bd, int level) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null) {
      return;
    }
    if (playerData.discover(DiscoveryKind.ENCHANTMENT, DiscoveryNames.enchantment(bd) + " " + Format.toRoman(level))) {
      discovered.award(p, getConfig().discoverEnchantBaseXP + Math.min(getConfig().discoverEnchantMaxXP, level * getConfig().discoverEnchantLevelXPMultiplier));
      novelty(p, getConfig().discoverEnchantBaseXP + Math.min(getConfig().discoverEnchantMaxXP, level * getConfig().discoverEnchantLevelXPMultiplier));
      found(p, p.location(), DiscoveryKind.ENCHANTMENT);
    }
  }

  public void seeWorld(PlayerRef p, WorldRef world) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null) {
      return;
    }
    if (playerData.discover(DiscoveryKind.WORLD, world.key() + "-" + world.seed())) {
      worlds.award(p, getConfig().discoverWorldXP);
      novelty(p, getConfig().discoverWorldXP);
      found(p, p.location(), DiscoveryKind.WORLD);
    }

    seeEnvironment(p, world.environment());
  }

  public void seeEnvironment(PlayerRef p, Environment world) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null) {
      return;
    }
    if (playerData.discover(DiscoveryKind.ENVIRONMENT, world.name())) {
      worlds.award(p, getConfig().discoverEnvironmentXP);
      novelty(p, getConfig().discoverEnvironmentXP);
      found(p, p.location(), DiscoveryKind.ENVIRONMENT);
    }
  }

  public void seePotionEffect(PlayerRef p, EffectInstance e) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null) {
      return;
    }
    if (playerData.discover(DiscoveryKind.POTION_EFFECT, DiscoveryNames.effect(e.type()) + " " + Format.toRoman(e.amplifier()).trim())) {
      discovered.award(p, getConfig().discoverPotionXP);
      novelty(p, getConfig().discoverPotionXP);
      found(p, p.location(), DiscoveryKind.POTION_EFFECT);
    }
  }

  public boolean seeBiome(PlayerRef p, Id e) {
    PlayerProfile playerData = getPlayer(p);
    if (playerData == null || e == null) {
      return false;
    }
    if (playerData.discover(DiscoveryKind.BIOME, e.toString())) {
      discovered.award(p, getConfig().discoverBiomeXP);
      novelty(p, getConfig().discoverBiomeXP);
      addStat(p, "discovery.biomes", 1);
      found(p, p.location(), DiscoveryKind.BIOME);
      return true;
    }

    return false;
  }

  private static void found(PlayerRef p, Loc at, @Nullable DiscoveryKind kind) {
    if (at != null) {
      AdaptApi.events().post(new DiscoveryFindEvent(p, at, kind));
    }
  }

  /**
   * Calls {@code listener} with the player and the configured amount each time Discovery pays novelty XP: a new
   * chunk, loot container or first find. Orb experience and advancements are not novelty.
   */
  public static Subscription onNoveltyXp(BiConsumer<PlayerRef, Double> listener) {
    NOVELTY.add(listener);
    return () -> NOVELTY.remove(listener);
  }

  private static void novelty(PlayerRef player, double amount) {
    for (BiConsumer<PlayerRef, Double> listener : NOVELTY) {
      listener.accept(player, amount);
    }
  }

  @Override
  public void onTick() {
    if (!isEnabled()) {
      return;
    }
    rides.tick(this::shouldReturnForPlayer);

    List<PlayerProfile> online = AdaptApi.players().online();
    int size = online.size();
    int limit = targetCheckBatchSize(size, getConfig().maxTargetChecksPerPass);
    if (limit == 0) {
      targetCursor = 0;
      return;
    }

    int start = Math.floorMod(targetCursor, size);
    for (int offset = 0; offset < limit; offset++) {
      queueTargetCheck(online.get((start + offset) % size));
    }
    targetCursor = (start + limit) % size;
  }

  static int targetCheckBatchSize(int playerCount, int configuredLimit) {
    if (playerCount <= 0) {
      return 0;
    }
    return Math.max(1, Math.min(playerCount, configuredLimit));
  }

  private void queueTargetCheck(PlayerProfile adaptPlayer) {
    PlayerRef player = adaptPlayer.player();
    if (player == null || !player.isOnline()) {
      return;
    }

    UUID playerId = player.uuid();
    if (!targetCheckThrottle.isReady(playerId, TARGET_CHECK_INTERVAL_MILLIS)) {
      return;
    }

    targetCheckThrottle.mark(playerId);
    shouldReturnForPlayer(player, () -> {
      seeTargetBlock(player);
      gaze(adaptPlayer, player);
    });
  }

  /** One gaze sample for the Insight read registry, taken for players whose Discovery is mutated. */
  private void gaze(PlayerProfile adaptPlayer, PlayerRef player) {
    if (adaptPlayer.mutationOf(ID).isEmpty()) {
      return;
    }
    InsightReads.observe(player, InsightLens.lookTarget(player, player.eyeLocation(), getConfig().insightReadRange),
        AdaptApi.clock().millis(), getConfig().insightReadHoldMillis);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    InsightReads.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    InsightReads.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(CreatureSpawnEvent e) {
    FoundGear.markSpawned(e.entity(), e.reason());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void markFoundLoot(PlayerLootGenerateEvent e) {
    FoundGear.markLoot(e.loot());
  }

  private void seeTargetBlock(PlayerRef player) {
    try {
      BlockRef block = player.targetBlock(5);
      UUID playerId = player.uuid();
      if (block == null) {
        lastTargetObservations.remove(playerId);
        return;
      }

      BlockStateRef blockData = block.state();
      Id biome = block.biome();
      UUID worldId = block.world().uid();
      TargetObservation previous = lastTargetObservations.get(playerId);
      if (previous != null && previous.matches(worldId, block.x(), block.y(), block.z(), blockData, biome)) {
        return;
      }

      TargetObservation observation = new TargetObservation(
          worldId,
          block.x(),
          block.y(),
          block.z(),
          blockData,
          biome
      );
      seeBlock(player, blockData, block.location());
      boolean discoveredBiome = seeBiome(player, biome);
      lastTargetObservations.put(playerId, observation);
      if (discoveredBiome) {
        fx(player, FxPriority.TRANSITION, FxKind.AESTHETIC, player)
            .chord(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.2F, Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.3F, 1.4F);
      }
    } catch (Throwable ex) {
      AdaptApi.log().verbose("Failed to get target block for " + player.name() + ": "
          + ex.getClass().getSimpleName()
          + (ex.getMessage() == null ? "" : " - " + ex.getMessage()));
    }
  }


  protected static class Config extends SkillConfig {
    @ConfigDoc(value = "Controls Show Particles for the Discovery skill.", impact = "True enables this behavior and false disables it.")
    boolean showParticles = true;
    @ConfigDoc(value = "Sends new-discovery particles forced, so they show on reduced particle settings and are never thinned under load.", impact = "True forces them and false treats them as ambient effects.")
    boolean forceDiscoveryParticles = true;
    @ConfigDoc(value = "Controls Discover Biome XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverBiomeXP = 15;
    @ConfigDoc(value = "Controls Discover Potion XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverPotionXP = 36;
    @ConfigDoc(value = "Controls Discover Entity Type XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverEntityTypeXP = 125;
    @ConfigDoc(value = "Controls Discover Food Type XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverFoodTypeXP = 75;
    @ConfigDoc(value = "Controls Discover Player XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverPlayerXP = 125;
    @ConfigDoc(value = "Controls Discover Environment XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverEnvironmentXP = 750;
    @ConfigDoc(value = "XP for completing a non-Adapt task advancement.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double advancementTaskXP = 150;
    @ConfigDoc(value = "XP the first time you enter each chunk.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverChunkXP = 2;
    @ConfigDoc(value = "XP for opening a naturally generated loot container before anyone else.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverLootContainerXP = 40;
    @ConfigDoc(value = "XP for completing a non-Adapt goal advancement.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double advancementGoalXP = 400;
    @ConfigDoc(value = "XP for completing a non-Adapt challenge advancement.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double advancementChallengeXP = 1000;
    @ConfigDoc(value = "Controls Discover World XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverWorldXP = 750;
    @ConfigDoc(value = "Controls Discover Enchant Max XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverEnchantMaxXP = 250;
    @ConfigDoc(value = "Controls Discover Enchant Level XPMultiplier for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverEnchantLevelXPMultiplier = 52;
    @ConfigDoc(value = "Controls Discover Enchant Base XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverEnchantBaseXP = 5;
    @ConfigDoc(value = "Controls Discover Item Base XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverItemBaseXP = 10;
    @ConfigDoc(value = "Controls Discover Recipe Base XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverRecipeBaseXP = 15;
    @ConfigDoc(value = "Controls Discover Item Value XPMultiplier for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverItemValueXPMultiplier = 1;
    @ConfigDoc(value = "Controls Discover Block Base XP for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverBlockBaseXP = 3;
    @ConfigDoc(value = "Controls Discover Block Value XPMultiplier for the Discovery skill.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double discoverBlockValueXPMultiplier = 0.333;
    @ConfigDoc(value = "Maximum target-block checks per scheduler pass.", impact = "Higher values refresh very large servers faster but increase per-tick ray tracing.")
    int maxTargetChecksPerPass = 64;
    @ConfigDoc(value = "Pays item discovery XP for every new item type in a container you open and in your own inventory, however the items got there.", impact = "True enables this behavior and false disables it.")
    boolean discoverContainerItems = true;
    @ConfigDoc(value = "Also pays container item discovery for inventories no block or entity holds, such as plugin menus and their icons.", impact = "True enables this behavior and false disables it.")
    boolean discoverVirtualContainers = false;
    @ConfigDoc(value = "Most container and inventory slots read for one player per tick while looking for new item types. Larger containers are read over several ticks.", impact = "Higher values pay faster in very large containers but cost more server time per tick.")
    int itemScanSlotsPerTick = 2048;
    @ConfigDoc(value = "Seconds after a container has been read to the end before reopening it reads it again.", impact = "Higher values make reopening cheaper but delay XP for items added to it in the meantime.")
    int containerRescanSeconds = 300;
    @ConfigDoc(value = "Milliseconds between checks of each player's own inventory for new item types, which catches items from commands, other plugins and any other route.", impact = "Lower values pay sooner but read player inventories more often.")
    long inventorySweepMillis = 1000;
    @ConfigDoc(value = "Length of the rolling window, in seconds, over which vanilla experience pays Discovery XP up to orbXpPerWindow.", impact = "Longer windows clamp large experience dumps harder; shorter windows let them pay sooner again.")
    int orbXpWindowSeconds = 60;
    @ConfigDoc(value = "Most vanilla experience points that pay Discovery XP per player within one orbXpWindowSeconds window; points past it pay nothing. 0 removes the limit.", impact = "Higher values let larger bursts such as furnace and farm dumps pay; lower values clamp them sooner.")
    int orbXpPerWindow = 250;
    @ConfigDoc(value = "Masterwork: how far from you a Studied creature glows for you through walls, in blocks.", impact = "Higher values show Studied creatures farther away but check more entities.")
    double masterworkStudiedRange = 24;
    @ConfigDoc(value = "Masterwork: most Studied creatures glowing at once per player, nearest first.", impact = "Lower values bound the glow work.")
    int masterworkMaxStudiedGlows = 16;
    @ConfigDoc(value = "Masterwork: milliseconds a Studied creature must go without hitting you before its next hit opens a new fight and deals nothing.", impact = "Lower values void hits more often.")
    long masterworkFightGapMillis = 30000;
    @ConfigDoc(value = "Capstone: how far from you a Studied creature glows for you through walls, in blocks.", impact = "Higher values show Studied creatures farther away but check more entities.")
    double capstoneStudiedRange = 32;
    @ConfigDoc(value = "Capstone: damage multiplier of your first hit on a Studied creature in each fight; 1.5 is the vanilla critical hit.", impact = "Higher values open fights harder.")
    double capstoneCritMultiplier = 1.5D;
    @ConfigDoc(value = "Farthest creature a look counts as an Insight read for mutated Discovery abilities, in blocks.", impact = "Higher values let reads land from farther away but trace farther each check.")
    double insightReadRange = 32D;
    @ConfigDoc(value = "How long a look must stay on one creature to count as a read, in milliseconds. Checks run every half second.", impact = "Lower values read faster.")
    long insightReadHoldMillis = 500L;

    public Config() {
    }
  }

  private record TargetObservation(UUID worldId, int x, int y, int z, BlockStateRef blockData, Id biome) {
    private boolean matches(UUID worldId, int x, int y, int z, BlockStateRef blockData, Id biome) {
      return this.x == x
          && this.y == y
          && this.z == z
          && this.worldId.equals(worldId)
          && this.blockData.equals(blockData)
          && Objects.equals(this.biome, biome);
    }
  }
}
