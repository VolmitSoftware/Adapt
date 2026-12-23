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

package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemArt;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryPickupItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class TragoulBoneHarvest extends SimpleAdaptation<TragoulBoneHarvest.Config> {
  public static final Id ID = Id.adapt("tragoul/bone_harvest");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id ABSORPTION = Id.minecraft("absorption");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");

  private static List<Id> effectPool() {
    return List.of(
        SPEED,
        REGENERATION,
        RESISTANCE,
        FIRE_RESISTANCE,
        ABSORPTION,
        JUMP_BOOST,
        NIGHT_VISION);
  }

  private static final Rgb GLOBE_BLOOD = new Rgb(170, 0, 0);
  private static final Rgb GLOBE_BONE = new Rgb(230, 225, 205);
  public static final DataKey<Byte> GLOBE_KEY = DataKey.adapt("tragoul-globe", DataCodecs.BYTE);
  private static final Id MAGMA_CREAM = Id.minecraft("magma_cream");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final long GLOBE_TRACK_GRACE_MILLIS = 5000L;
  private final Set<UUID> bloodGlobes = ConcurrentHashMap.newKeySet();
  private final Set<UUID> boneGlobes = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> globeTrackExpiry = new ConcurrentHashMap<>();

  public TragoulBoneHarvest() {
    super(ID);
    needs(PlatformNeed.attribute(Attributes.JUMP_STRENGTH), PlatformNeed.attribute(Attributes.SAFE_FALL_DISTANCE));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("bone_block"));
    setInterval(10000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("bone"))
        .key("challenge_tragoul_bone_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("bone_block"))
            .key("challenge_tragoul_bone_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_tragoul_bone_500", "tragoul.bone-harvest.orbs-collected", 500, 300);
    registerMilestone("challenge_tragoul_bone_5k", "tragoul.bone-harvest.orbs-collected", 5000, 1000);
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    globeTrackExpiry.entrySet().removeIf(entry -> {
      if (entry.getValue() >= now) {
        return false;
      }
      bloodGlobes.remove(entry.getKey());
      boneGlobes.remove(entry.getKey());
      return true;
    });
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TragoulPreferences.BLOOD, TragoulPreferences.BONE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getGlobeChance(level), 0), 1);
    statLore(v, Format.duration(getGlobeLifetimeTicks(level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.entity().killer();
    if (killer == null || GolemKillCredit.isGolemKill(e.entity())) {
      return;
    }

    withAdaptedPlayer(killer, () -> {
      if (!canDamageTarget(killer, e.entity())) {
        return;
      }

      int level = getActiveLevel(killer);
      ThreadLocalRandom random = ThreadLocalRandom.current();
      if (random.nextDouble() > getGlobeChance(level)) {
        return;
      }

      spawnGlobe(killer, e, random.nextBoolean(), level);
    });
  }

  /**
   * A globe is never picked up as an item: it is recognised by its saved marker, so one the in-memory sets no longer
   * know (after a reload) and one picked up by anyone who cannot take its buff both stay on the ground.
   */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityPickupItemEvent e) {
    if (!e.item().data().has(GLOBE_KEY)) {
      return;
    }
    e.setCancelled(true);
    UUID id = e.item().uuid();
    boolean blood = bloodGlobes.contains(id);
    boolean bone = boneGlobes.contains(id);
    if ((!blood && !bone) || !(e.entity() instanceof PlayerRef p)) {
      return;
    }

    withAdaptedPlayer(p, () -> {
      if ((blood && !preferenceEnabled(p, TragoulPreferences.BLOOD))
          || (bone && !preferenceEnabled(p, TragoulPreferences.BONE))) { return; }
      TragoulCues.flyIn(e.item().item(), e.item().location(), p);
      e.item().remove();
      bloodGlobes.remove(id);
      boneGlobes.remove(id);
      globeTrackExpiry.remove(id);
      applyBuff(p, blood, getActiveLevel(p));
      addStat(p, "tragoul.bone-harvest.orbs-collected", 1);
    });
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(InventoryPickupItemEvent e) {
    if (e.item().data().has(GLOBE_KEY)) {
      e.setCancelled(true);
    }
  }

  /** The stack a blood or bone globe drops as. */
  public static ItemRef globe(boolean blood) {
    if (TragoulCues.registered()) {
      return (blood ? TragOulDeclarations.BLOOD_GLOBE : TragOulDeclarations.BONE_GLOBE).create(1);
    }
    ItemRef item = AdaptApi.platform().host().items().create(blood ? MAGMA_CREAM : SNOWBALL);
    if (!item.isEmpty()) {
      item.setDisplayName((blood ? TextFormat.RED : TextFormat.WHITE) + (blood ? Text.key("adapt.tragoul.bone_harvest.blood_globe") : Text.key("adapt.tragoul.bone_harvest.bone_globe")).resolve());
      ItemArt.applyLook(item, blood ? "tragoul-blood-globe" : "tragoul-bone-globe");
    }
    return item;
  }

  private void spawnGlobe(PlayerRef owner, EntityDeathEvent e, boolean blood, int level) {
    dropGlobe(owner, masterworked(owner) ? owner.location() : e.entity().location(), blood, level);
    xp(owner, getConfig().xpPerGlobeSpawned);
  }

  /** Drops a blood or bone globe at {@code at} for {@code owner}, at Bone Harvest {@code level}, paying no XP. */
  public void dropGlobe(PlayerRef owner, Loc at, boolean blood, int level) {
    ItemEntityRef dropped = at.world().dropItemNaturally(at.add(0, 0.35, 0).position(), globe(blood));
    dropped.setPickupDelay(10);
    dropped.setOwner(owner.uuid());
    dropped.setCanMobPickup(false);
    dropped.data().set(GLOBE_KEY, (byte) 1);
    dropped.setPersistent(false);
    UUID droppedId = dropped.uuid();
    if (blood) {
      bloodGlobes.add(droppedId);
    } else {
      boneGlobes.add(droppedId);
    }

    TragoulCues.play(this, dropped.location().add(0, 0.2, 0), TragOulDeclarations.CUE_GLOBE_DROP,
        FxArgs.builder().color("tint", blood ? GLOBE_BLOOD : GLOBE_BONE).number("pitch", blood ? 0.9D : 1.4D).build(),
        FxPriority.AMBIENT, owner, (FxEmitter fx) -> fx
            .dustBurst(blood ? GLOBE_BLOOD : GLOBE_BONE, 3, 0.15, 1.0F)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, blood ? 0.9F : 1.4F));

    int life = getGlobeLifetimeTicks(level);
    globeTrackExpiry.put(droppedId, System.currentTimeMillis() + (life * 50L) + GLOBE_TRACK_GRACE_MILLIS);
    AdaptApi.scheduler().runEntity(dropped, () -> {
      bloodGlobes.remove(droppedId);
      boneGlobes.remove(droppedId);
      globeTrackExpiry.remove(droppedId);
      if (dropped.isValid()) {
        TragoulCues.play(this, dropped.location().add(0, 0.2, 0), TragOulDeclarations.CUE_GLOBE_FADE, FxArgs.EMPTY,
            FxPriority.AMBIENT, owner, (FxEmitter fx) -> fx
                .burst(Particles.SMOKE, 4, 0.2)
                .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.2F, 1.5F));
        dropped.remove();
      }
    }, life);
  }

  public void applyBuff(PlayerRef p, boolean blood, int level) {
    if (blood) {
      p.addEffect(EffectInstance.of(REGENERATION, getConfig().bloodBuffTicks, getConfig().bloodBuffAmplifier));
      if (TragoulCues.registered()) {
        TragoulCues.play(this, p, TragOulDeclarations.CUE_BLOOD_PICKUP, FxArgs.EMPTY, FxPriority.TRANSITION, p,
            (FxEmitter ignored) -> {
            });
      } else {
        playBloodPickup(p);
      }
    } else {
      applyRandomBoneBuffs(p, level);
      TragoulCues.play(this, p.location().add(0, 1.0, 0), TragOulDeclarations.CUE_BONE_BOON, FxArgs.EMPTY,
          FxPriority.TRANSITION, p, (FxEmitter fx) -> fx
              .dustBurst(GLOBE_BONE, 8, 0.4, 1.0F)
              .burst(Particles.CRIT, 4, 0.4)
              .chord(Sounds.ENTITY_SKELETON_HURT, 0.7F, 1.2F, Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5F, 1.2F));
    }
  }

  private void playBloodPickup(PlayerRef p) {
    Looks.gatherUncued(this, p.location(), 1.2D, 1.4D, 8, new Rgb(230, 60, 90), FxKind.AESTHETIC, p);
    fx(p.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, p)
        .chord(Sounds.ENTITY_PLAYER_LEVELUP, 0.7F, 1.4F, Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5F, 1.2F);

  }

  private void applyRandomBoneBuffs(PlayerRef p, int level) {
    int buffs = Math.max(1, (int) Math.round(getConfig().boneBuffCountBase + (getLevelPercent(level) * getConfig().boneBuffCountFactor)));
    List<Id> pool = new ArrayList<>(effectPool());
    Collections.shuffle(pool);
    buffs = Math.min(pool.size(), buffs);

    int duration = getConfig().boneBuffTicks;
    int amp = Math.max(0, getConfig().boneBuffAmplifier);
    for (int i = 0; i < buffs; i++) {
      Id type = pool.get(i);
      int a = type.equals(ABSORPTION) && getLevelPercent(level) >= 0.75 ? amp + 1 : amp;
      if (type.equals(SPEED)) {
        grantSpeedBoost(p, a, duration);
        continue;
      }
      if (type.equals(JUMP_BOOST)) {
        grantJumpBoost(p, a, duration);
        continue;
      }
      p.addEffect(EffectInstance.of(type, duration, a));
    }
  }

  private void grantSpeedBoost(PlayerRef p, int amplifier, int durationTicks) {
    if (durationTicks <= 0) {
      return;
    }
    AdaptAttributeService.get().applyTimed(p, getId().toString(), "speed", Attributes.MOVEMENT_SPEED, speedBonus(amplifier), AttributeOperation.ADD_MULTIPLIED_TOTAL, durationTicks);
  }

  private void grantJumpBoost(PlayerRef p, int amplifier, int durationTicks) {
    if (durationTicks <= 0) {
      return;
    }
    AdaptAttributeService attributes = AdaptAttributeService.get();
    attributes.applyTimed(p, getId().toString(), "jump", Attributes.JUMP_STRENGTH, jumpStrengthBonus(amplifier), AttributeOperation.ADD_VALUE, durationTicks);
    attributes.applyTimed(p, getId().toString(), "fall", Attributes.SAFE_FALL_DISTANCE, safeFallBonus(amplifier), AttributeOperation.ADD_VALUE, durationTicks);
  }

  static double speedBonus(int amplifier) {
    return 0.2D * (amplifier + 1);
  }

  static double jumpStrengthBonus(int amplifier) {
    return 0.1D * (amplifier + 1);
  }

  static double safeFallBonus(int amplifier) {
    return amplifier + 1.0D;
  }

  private double getGlobeChance(int level) {
    return Math.min(getConfig().maxGlobeChance, getConfig().globeChanceBase + (getLevelPercent(level) * getConfig().globeChanceFactor));
  }

  private int getGlobeLifetimeTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().globeLifetimeTicksBase + (getLevelPercent(level) * getConfig().globeLifetimeTicksFactor)));
  }

  @ConfigDescription("Kills can spawn temporary blood and bone globes that grant short buffs when picked up.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Globe Chance Base for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double globeChanceBase = 0.16;
    @ConfigDoc(value = "Controls Globe Chance Factor for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double globeChanceFactor = 0.42;
    @ConfigDoc(value = "Controls Max Globe Chance for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxGlobeChance = 0.7;
    @ConfigDoc(value = "Controls Globe Lifetime Ticks Base for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double globeLifetimeTicksBase = 120;
    @ConfigDoc(value = "Controls Globe Lifetime Ticks Factor for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double globeLifetimeTicksFactor = 220;
    @ConfigDoc(value = "Controls Blood Buff Ticks for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int bloodBuffTicks = 80;
    @ConfigDoc(value = "Controls Blood Buff Amplifier for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int bloodBuffAmplifier = 1;
    @ConfigDoc(value = "Controls Bone Buff Ticks for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int boneBuffTicks = 100;
    @ConfigDoc(value = "Controls Bone Buff Amplifier for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int boneBuffAmplifier = 0;
    @ConfigDoc(value = "Controls Bone Buff Count Base for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double boneBuffCountBase = 1;
    @ConfigDoc(value = "Controls Bone Buff Count Factor for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double boneBuffCountFactor = 2;
    @ConfigDoc(value = "Controls Xp Per Globe Spawned for the Tragoul Bone Harvest adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerGlobeSpawned = 8;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
