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
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.discovery.upgraded.UnityPrime;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

public class DiscoveryArmor extends SimpleAdaptation<DiscoveryArmor.Config> {
  public static final Id ID = Id.adapt("discovery/world_armor");
  static final UUID LEGACY_MODIFIER = UUID.nameUUIDFromBytes("adapt-discovery-armor".getBytes());
  static final Id LEGACY_MODIFIER_KEY = Id.adapt("discovery-armor");
  private static final Id LEGACY_UUID_MODIFIER_KEY = Id.minecraft(LEGACY_MODIFIER.toString());
  private static final String LEGACY_MODIFIER_NAME = LEGACY_MODIFIER_KEY.namespace() + "-" + LEGACY_MODIFIER_KEY.path();
  private static final long UPDATE_COOLDOWN = TimeUnit.SECONDS.toMillis(3);

  private final Cooldowns updateThrottle = cooldowns();
  private final Map<UUID, Double> appliedArmor = playerState();
  private final WorldArmor armor = new WorldArmor(this, appliedArmor);
  private final Map<UUID, Long> bonusStatAt = playerState();
  private final Map<UUID, Boolean> legacyPurged = playerState();
  private final Map<UUID, Long> coverAt = playerState();
  private Iterator<UUID> cleanupCursor = Map.<UUID, Double>of().keySet().iterator();
  private int playerCursor;

  public DiscoveryArmor() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.discovery.armor");
    setIcon(Id.minecraft("turtle_helmet"));
    setInterval(50);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_chestplate"))
        .key("challenge_discovery_armor_1hr")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_discovery_armor_1hr", "discovery.armor.ticks-with-bonus", 72000, 400);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    if (!hasActiveAdaptation(player.player())) {
      removeArmorModifier(player.player());
    }
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    if (!masterworked) {
      AdaptAttributeService.get().remove(player, getId().toString(), "masterwork-hit", Attributes.ARMOR);
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + "+ " + Text.key("adapt.discovery.armor.passive").resolve());
    v.addLore(TextFormat.YELLOW + "~ " + Text.key("adapt.discovery.armor.strength").withMarkup("strength", TextFormat.BLUE + Format.f(WorldArmor.maximumArmor(level), 1)).resolve());
  }

  @Override
  public void unregister() {
    armor.clear();
    bonusStatAt.clear();
    legacyPurged.clear();
    super.unregister();
  }

  static double elapsedActiveTicks(Long previous, long now) {
    if (previous == null || now <= previous) {
      return 0D;
    }
    return (now - previous) / 50D;
  }

  @Override
  public boolean hasTickDemand() {
    return super.hasTickDemand() || !armor.isEmpty();
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    List<PlayerProfile> candidates = learnedCandidates(now);
    int size = candidates.size();
    if (size == 0) {
      playerCursor = 0;
    } else {
      int limit = Math.max(1, Math.min(size, getConfig().maxPlayersPerPass));
      int start = Math.floorMod(playerCursor, size);
      for (int i = 0; i < limit; i++) {
        queueArmorUpdate(candidates.get((start + i) % size));
      }
      playerCursor = (start + limit) % size;
    }

    cleanupInactivePlayers();
  }

  @Handle
  public void on(PlayerJoinEvent event) {
    PlayerRef player = event.player();
    withPlayerThread(player, () -> purgeLegacyModifier(player));
  }

  /** Masterworked: a hit taken while World Armor holds raises it for a few seconds. */
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damager() == null || e.damager().uuid().equals(player.uuid())
        || appliedArmor.getOrDefault(player.uuid(), 0D) <= 0D || !masterworked(player)
        || !hasActiveAdaptation(player) || UnityPrime.covers(this, player)) {
      return;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), "masterwork-hit", Attributes.ARMOR,
        getConfig().masterworkHitArmor, AttributeOperation.ADD_VALUE, getConfig().masterworkHitArmorTicks);
  }

  private void queueArmorUpdate(PlayerProfile adaptPlayer) {
    PlayerRef player = adaptPlayer.player();
    if (player == null || !player.isOnline()) {
      return;
    }

    UUID playerId = player.uuid();
    if (!updateThrottle.isReady(playerId, UPDATE_COOLDOWN)) {
      return;
    }
    updateThrottle.mark(playerId);
    withPlayerThread(player, () -> updateArmor(adaptPlayer, player));
  }

  private void updateArmor(PlayerProfile adaptPlayer, PlayerRef player) {
    purgeLegacyModifier(player);
    if (!hasActiveAdaptation(player) || UnityPrime.covers(this, player)) {
      removeArmorModifier(player);
      return;
    }

    UUID playerId = player.uuid();
    WorldArmor.Change change = mastery(player, Survivor.ID) ? armor.toward(player, survivorTarget(player))
        : armor.update(player, getActiveLevel(player));
    double oldArmor = change.before();
    double lerpedArmor = change.after();
    if (lerpedArmor > 0D) {
      double activeTicks = activeTicksSinceLastUpdate(playerId);
      if (activeTicks > 0D) {
        adaptPlayer.addStat("discovery.armor.ticks-with-bonus", activeTicks);
      }
    } else {
      bonusStatAt.remove(playerId);
    }

    if (Math.round(lerpedArmor) != Math.round(oldArmor) && Math.round(lerpedArmor) > 0) {
      cue(player.location(), new FxCue(DiscoveryDeclarations.CUE_WORLD_ARMOR, FxArgs.builder().number("armor", lerpedArmor).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
        TradeLooks.frameRig(this, player.location().add(0D, 0.9D, 0D), Vec3.UP, TradeLooks.Frame.GEM, 0.95D, 0.5D, 0D, 10,
            new Rgb(150, 170, 190), FxKind.AESTHETIC, player);
        emitter.chord(Sounds.BLOCK_STONE_PLACE, 0.5F, 0.7F, Sounds.BLOCK_AMETHYST_BLOCK_STEP, 0.3F, 1.2F);
      });
    } else if (lerpedArmor > 6D && ThreadLocalRandom.current().nextInt(20) == 0) {
      cue(player, new FxCue(DiscoveryDeclarations.CUE_ARMOR_GLEAM, FxArgs.builder().number("armor", lerpedArmor).build()),
          FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
              .particle(Particles.CRIT, 2, 0, 0, 0, 0.05D, 0.01D));
    }
  }

  /** Survivor: the cover's armor plus the extra, held at the last applied armor for the hold time after leaving cover. */
  double survivorTarget(PlayerRef player) {
    long now = System.currentTimeMillis();
    double cover = armor.armorAt(player.location(), getActiveLevel(player));
    if (cover > 0D) {
      coverAt.put(player.uuid(), now);
    }
    Long left = coverAt.get(player.uuid());
    return Survivor.target(cover, armor.applied(player), left == null ? Long.MAX_VALUE : now - left,
        getConfig().survivorArmor, getConfig().survivorHoldMillis);
  }

  /** The joint-effect values of Survivor, by placeholder. */
  public Map<String, String> survivorValues() {
    return Map.of("armor", Format.f(getConfig().survivorArmor, 0),
        "time", Format.duration((double) getConfig().survivorHoldMillis, 0));
  }

  private void cleanupInactivePlayers() {
    if (!cleanupCursor.hasNext()) {
      cleanupCursor = armor.players().iterator();
    }

    int limit = Math.max(1, getConfig().maxPlayersPerPass);
    int examined = 0;
    while (examined < limit && cleanupCursor.hasNext()) {
      UUID playerId = cleanupCursor.next();
      examined++;
      PlayerRef player = AdaptApi.platform().host().player(playerId);
      if (player == null || !player.isOnline()) {
        armor.forget(playerId);
        continue;
      }

      PlayerProfile adaptPlayer = getPlayer(player);
      if (getLevel(adaptPlayer) > 0 && !UnityPrime.covers(this, player)) {
        continue;
      }
      withPlayerThread(player, () -> removeInactiveModifier(player));
    }
  }

  private void removeInactiveModifier(PlayerRef player) {
    if (hasActiveAdaptation(player) && !UnityPrime.covers(this, player)) {
      return;
    }

    removeArmorModifier(player);
  }

  private void removeArmorModifier(PlayerRef player) {
    armor.remove(player);
    bonusStatAt.remove(player.uuid());
  }

  private void purgeLegacyModifier(PlayerRef player) {
    if (legacyPurged.putIfAbsent(player.uuid(), Boolean.TRUE) != null) {
      return;
    }

    if (!player.hasAttribute(Attributes.ARMOR)) {
      return;
    }
    for (AttributeMod modifier : List.copyOf(player.modifiers(Attributes.ARMOR))) {
      if (isLegacyModifier(modifier.key())) {
        player.removeModifier(Attributes.ARMOR, modifier.key());
      }
    }
  }

  static boolean isLegacyModifier(Id key) {
    return LEGACY_MODIFIER_KEY.equals(key) || LEGACY_UUID_MODIFIER_KEY.equals(key) || LEGACY_MODIFIER_NAME.equals(key.path());
  }

  private double activeTicksSinceLastUpdate(UUID playerId) {
    long now = System.currentTimeMillis();
    Long previous = bonusStatAt.put(playerId, now);
    return elapsedActiveTicks(previous, now);
  }

  @ConfigDescription("Gain passive armor based on nearby block hardness.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Maximum players examined per scheduler pass.", impact = "Higher values refresh large servers faster but increase per-tick block reads.")
    public int maxPlayersPerPass = 16;
    @ConfigDoc(value = "Masterwork: armor points World Armor gains for a few seconds after you take a hit.", impact = "Higher values make you harder to hurt after a hit.")
    public double masterworkHitArmor = 3D;
    @ConfigDoc(value = "Masterwork: how long the extra armor after a hit lasts, in ticks.", impact = "Higher values keep it up longer.")
    public int masterworkHitArmorTicks = 120;
    @ConfigDoc(value = "Survivor Mastery: armor points World Armor adds while you are in cover.", impact = "Higher values make you harder to hurt near blocks.")
    public double survivorArmor = 3D;
    @ConfigDoc(value = "Survivor Mastery: how long World Armor holds after you leave cover, in milliseconds.", impact = "Higher values keep the armor up longer in the open.")
    public long survivorHoldMillis = 7000L;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }
  }
}
