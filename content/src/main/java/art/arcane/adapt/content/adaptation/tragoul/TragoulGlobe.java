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
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.fx.ShellRig;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class TragoulGlobe extends SimpleAdaptation<TragoulGlobe.Config> {
  public static final Id ID = Id.adapt("tragoul/globe");
  private static final double HARD_MAX_RANGE = 24D;
  private static final int MAX_CANDIDATES_PER_ACTIVATION = 24;
  private static final int MAX_SHARED_TARGETS_PER_ACTIVATION = 8;
  private static final int MAX_ACTIVATIONS_PER_WINDOW = 32;
  private static final int MAX_SHARED_TARGETS_PER_WINDOW = 256;
  private static final long WORK_WINDOW_MILLIS = 50L;
  private static final long MIN_COOLDOWN_MILLIS = 500L;
  private static final int GLOBE_LIFETIME_TICKS = 40;
  private static final int GLOBE_GROW_TICKS = 5;
  private static final int GLOBE_STEP_TICKS = 4;
  private static final int GLOBE_HOLD_TICKS = 6;
  private static final int GLOBE_FADE_TICKS = 8;
  private static final double GLOBE_START_SIZE = 0.3D;
  private static final double GLOBE_INNER = 0.9D;
  private static final double PACK_ORB_SIZE = 0.5D;
  private static final double GLOBE_DEGREES_PER_STEP = 5D;
  private static final double ORB_SIZE = 0.8D;
  private static final double ORB_LIFT = 1.2D;
  private static final double ORB_FRONT = 0.55D;
  private static final Id GLOBE_PANEL = Id.minecraft("red_stained_glass");
  private static final Brightness GLOBE_LIGHT = new Brightness(9, 15);
  private static final Brightness ORB_LIGHT = new Brightness(15, 15);
  private final Cooldowns cooldowns = cooldowns();
  private final Map<UUID, Boolean> sharingDamage = playerState();
  private final GlobeWorkBudget workBudget = new GlobeWorkBudget(
      MAX_ACTIVATIONS_PER_WINDOW,
      MAX_SHARED_TARGETS_PER_WINDOW,
      WORK_WINDOW_MILLIS
  );

  public TragoulGlobe() {
    super(ID);
    registerConfiguration(TragoulGlobe.Config.class);
    setIcon(Id.minecraft("crying_obsidian"));
    setInterval(25000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("glass"))
        .key("challenge_tragoul_globe_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_tragoul_globe_1k", "tragoul.globe.mobs-shared-with", 1000, 400);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("glass"))
        .key("challenge_tragoul_globe_5")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, TragoulPreferences.PASSIVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + Text.key("adapt.tragoul.globe.lore1").resolve());
    v.addLore(TextFormat.YELLOW + Text.key("adapt.tragoul.globe.range").withMarkup("range", Format.f((getConfig().rangePerLevel * level) + getConfig().initalRange, 1)).resolve());
    v.addLore(TextFormat.YELLOW + Text.key("adapt.tragoul.globe.damage").withMarkup("damage", Format.f(getConfig().bonusDamagePerLevel * level, 1)).resolve());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef originalTarget) || AbilityDamage.fixed(e)
        || AbilityDamage.dealing() || TragoulReactiveDamage.isActive()) {
      return;
    }
    PlayerRef p = sharingPlayer(e);
    if (p == null) {
      return;
    }

    if (!AdaptApi.scheduler().owns(p) || !AdaptApi.scheduler().owns(originalTarget)) {
      return;
    }

    UUID playerId = p.uuid();
    int level = getActiveLevel(p);
    if (level <= 0 || sharingDamage.containsKey(playerId) || !canDamageTarget(p, originalTarget)) {
      return;
    }

    long cooldownMillis = getCooldownMillis();
    long now = System.currentTimeMillis();
    if (!cooldowns.isReady(playerId, cooldownMillis) || !workBudget.tryActivation(now)) {
      return;
    }

    double range = getRange(level);
    Loc playerLocation = p.location();
    Collection<LivingRef> nearby = nearbyLiving(playerLocation, range);
    List<LivingRef> targets = collectTargets(p, originalTarget, nearby);
    int targetLimit = workBudget.reserveTargets(targets.size(), now);
    if (targetLimit <= 0) {
      return;
    }

    double originalDamage = e.damage();
    double damagePerEntity = damagePerEntity(originalDamage, targetLimit, getBonusDamage(level));
    e.setDamage(damagePerEntity);

    Loc chest = playerLocation.add(0, 1.0, 0);
    List<Shared> linked = shareDamage(p, playerId, targets, targetLimit, damagePerEntity);
    int mobsSharedWith = linked.size();
    if (mobsSharedWith <= 0) {
      e.setDamage(originalDamage);
      return;
    }

    cooldowns.mark(playerId, cooldownMillis);
    addStat(p, "tragoul.globe.mobs-shared-with", mobsSharedWith);
    playBloodWave(chest, originalTarget, linked, range, p);
    if (mobsSharedWith >= 5) {
      TragoulCues.play(this, chest, TragOulDeclarations.CUE_GLOBE_CROWD,
          FxArgs.builder().integer("count", mobsSharedWith).build(), FxPriority.TRANSITION, p, (FxEmitter fx) -> fx
              .burst(Particles.SCULK_SOUL, 12, 0.5D)
              .sound(Sounds.BLOCK_SCULK_CATALYST_BLOOM, 0.6F, 1.2F));
      grantOnce(p, "challenge_tragoul_globe_5");
    }
  }

  /** The player whose melee swing, or once masterworked whose arrow or trident, made the hit; null otherwise. */
  private @Nullable PlayerRef sharingPlayer(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef p) {
      return e.cause() == DamageCause.ENTITY_ATTACK || e.cause() == DamageCause.ENTITY_SWEEP_ATTACK ? p : null;
    }
    return e.cause() == DamageCause.PROJECTILE && e.damager() instanceof ProjectileRef projectile
        && projectile.shooter() instanceof PlayerRef shooter && masterworked(shooter) ? shooter : null;
  }

  private static Collection<LivingRef> nearbyLiving(Loc center, double range) {
    List<LivingRef> found = new ArrayList<>();
    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(center, range, range)) {
      return found;
    }
    for (EntityRef entity : center.world().nearbyEntities(center.position(), range, range, range)) {
      if (entity instanceof LivingRef living) {
        found.add(living);
      }
    }
    return found;
  }

  private List<LivingRef> collectTargets(PlayerRef player, LivingRef originalTarget,
                                         Collection<LivingRef> nearby) {
    List<LivingRef> targets = new ArrayList<>(MAX_SHARED_TARGETS_PER_ACTIVATION);
    int examined = 0;
    for (LivingRef candidate : nearby) {
      if (examined++ >= MAX_CANDIDATES_PER_ACTIVATION) {
        break;
      }
      if (candidate.uuid().equals(player.uuid()) || candidate.uuid().equals(originalTarget.uuid()) || !AdaptApi.scheduler().owns(candidate)) {
        continue;
      }
      if (!candidate.isValid() || candidate.isDead() || candidate.has(EntityTrait.ARMOR_STAND)
          || !AdaptationDamageTargets.allows(candidate, getConfig().ignorePassiveMobs || preferenceEnabled(player, TragoulPreferences.PASSIVE))
          || !canDamageTarget(player, candidate)) {
        continue;
      }
      targets.add(candidate);
      if (targets.size() >= MAX_SHARED_TARGETS_PER_ACTIVATION) {
        break;
      }
    }
    return targets;
  }

  private List<Shared> shareDamage(PlayerRef player, UUID playerId, List<LivingRef> targets, int targetLimit,
                                   double damage) {
    List<Shared> shared = new ArrayList<>(targetLimit);
    sharingDamage.put(playerId, Boolean.TRUE);
    try {
      for (int index = 0; index < targetLimit; index++) {
        LivingRef target = targets.get(index);
        double healthBefore = target.health() + target.absorption();
        AbilityDamage.deal(target, damage, player);
        double healthAfter = target.isDead() ? 0D : target.health() + target.absorption();
        if (healthAfter >= healthBefore) {
          continue;
        }
        shared.add(new Shared(target.uuid(), target.location(), healthBefore - healthAfter));
      }
    } finally {
      sharingDamage.remove(playerId);
    }
    return shared;
  }

  /** One mob that took part of the hit and how much health it lost. */
  record Shared(UUID id, Loc location, double dealt) {
  }

  /**
   * The blood wave links the struck mob to the mobs sharing the hit, in order of the share each one took, as many as fit
   * in one cue's arguments.
   */
  static FxArgs waveArgs(UUID struck, List<Shared> linked, double range) {
    List<Shared> ordered = new ArrayList<>(linked);
    ordered.sort((Shared a, Shared b) -> Double.compare(b.dealt(), a.dealt()));
    int count = Math.min(ordered.size(), (FxArgs.MAX_ENTRIES - 3) / 2);
    FxArgs.Builder args = FxArgs.builder()
        .entity("struck", struck)
        .number("range", range)
        .integer("count", count);
    for (int index = 0; index < count; index++) {
      args.entity("t" + index, ordered.get(index).id()).number("d" + index, ordered.get(index).dealt());
    }
    return args.build();
  }

  private void playBloodWave(Loc chest, LivingRef struck, List<Shared> linked, double range, PlayerRef cause) {
    TragoulCues.play(this, chest, TragOulDeclarations.CUE_BLOOD_WAVE, waveArgs(struck.uuid(), linked, range),
        FxPriority.COMBAT, cause, (FxEmitter tether) -> {
          if (TragoulCues.registered()) {
            for (Shared shared : linked) {
              Loc at = shared.location();
              tether.particle(Particles.SOUL, 1, at.x() - chest.x(), at.y() + 1.0 - chest.y(), at.z() - chest.z(), 0.1D, 0.01D);

            }
            return;
          }
          tether.chord(Sounds.ENTITY_WITHER_SHOOT, 0.4F, 1.6F, Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.5F, 0.9F);
          showGlobe(chest, linked, range, cause);
        });
  }

  /**
   * The globe for players whose client does not draw the wave: a faceted shell of blood glass {@code range} wide around
   * the chest that swells out, holds and shrinks away, and a small blood orb at each mob that shared the hit.
   */
  private void showGlobe(Loc chest, List<Shared> linked, double range, PlayerRef cause) {
    DisplayRig rig = DisplayRig.open(this, chest, range + 48D, GLOBE_LIFETIME_TICKS, FxKind.AESTHETIC, cause,
        PackLook::plainViewer);
    if (rig == null) {
      return;
    }
    ShellRig globe = new ShellRig(rig, range, GLOBE_START_SIZE);
    globe.twin(fleshGlobe(chest, linked, range, cause), GLOBE_STEP_TICKS, GLOBE_START_SIZE);
    int turn = globe.group(Vec3.UP, Math.toRadians(GLOBE_DEGREES_PER_STEP));
    int counter = globe.group(Vec3.UP, -Math.toRadians(GLOBE_DEGREES_PER_STEP));
    globe.facets(GLOBE_PANEL, 0.06D, turn, GLOBE_LIGHT, null, null);
    globe.facets(GLOBE_PANEL, 0.06D, counter, GLOBE_LIGHT, null, null, GLOBE_INNER);
    ItemRef blood = TragoulBoneHarvest.globe(true);
    List<ItemDisplayRef> orbs = new ArrayList<>(linked.size());
    for (Shared shared : linked) {
      Loc at = shared.location();
      Vec3 toward = new Vec3(chest.x() - at.x(), 0D, chest.z() - at.z());
      Vec3 front = toward.lengthSquared() < 1.0E-4D ? Vec3.ZERO : toward.normalize().multiply(ORB_FRONT);
      Vec3 offset = new Vec3(at.x() - chest.x(), at.y() + ORB_LIFT - chest.y(), at.z() - chest.z()).add(front);
      ItemDisplayRef orb = rig.item(blood, orb(offset, 0.05D), Billboard.CENTER, ORB_LIGHT);
      if (orb != null) {
        orbs.add(orb);
      }
    }
    globe.start(GLOBE_GROW_TICKS, GLOBE_STEP_TICKS);
    rig.later(2, () -> {
      for (ItemDisplayRef orb : orbs) {
        rig.pose(orb, orb(orb.transform().translation(), ORB_SIZE), GLOBE_GROW_TICKS);
      }
    });
    rig.later(2 + GLOBE_GROW_TICKS + GLOBE_HOLD_TICKS, () -> {
      globe.collapse(GLOBE_FADE_TICKS);
      for (ItemDisplayRef orb : orbs) {
        rig.pose(orb, orb(orb.transform().translation(), 0.02D), GLOBE_FADE_TICKS);
      }
    });
  }

  /** The globe for pack viewers: a shell of flesh with blood running down it, and a small one at each mob that shared the hit. */
  private @Nullable PackScene fleshGlobe(Loc chest, List<Shared> linked, double range, PlayerRef cause) {
    PackScene scene = PackScene.open(this, chest, range + 48D, GLOBE_LIFETIME_TICKS, FxKind.AESTHETIC, cause,
        GLOBE_START_SIZE);
    if (scene == null) {
      return null;
    }
    PackLook flesh = PackLook.sized(PackLook.BLOOD_SMALL, PackLook.BLOOD, PackLook.BLOOD_LARGE, range);
    scene.part(flesh, null, Vec3.ZERO, new Vec3(range, range, range), Quat.IDENTITY, Math.toRadians(GLOBE_DEGREES_PER_STEP));
    Vec3 orb = new Vec3(PACK_ORB_SIZE, PACK_ORB_SIZE, PACK_ORB_SIZE);
    for (Shared shared : linked) {
      Loc at = shared.location();
      scene.part(PackLook.BLOOD_SMALL, null, new Vec3(at.x() - chest.x(), at.y() + ORB_LIFT - chest.y(), at.z() - chest.z()),
          orb, Quat.IDENTITY, -Math.toRadians(GLOBE_DEGREES_PER_STEP * 3D));
    }
    return scene;
  }

  private static Transform orb(Vec3 at, double size) {
    return new Transform(at, Quat.IDENTITY, new Vec3(size, size, size), Quat.IDENTITY);
  }

  private double getRange(int level) {
    double configured = (getConfig().rangePerLevel * level) + getConfig().initalRange;
    if (!Double.isFinite(configured)) {
      return 1D;
    }
    return Math.max(1D, Math.min(HARD_MAX_RANGE, configured));
  }

  private long getCooldownMillis() {
    double configured = getConfig().cooldown;
    if (!Double.isFinite(configured)) {
      return MIN_COOLDOWN_MILLIS;
    }
    return Math.max(MIN_COOLDOWN_MILLIS, (long) (1000D * configured));
  }

  private double getBonusDamage(int level) {
    double configured = getConfig().bonusDamagePerLevel * level;
    return Double.isFinite(configured) ? Math.max(0D, configured) : 0D;
  }

  static double damagePerEntity(double originalDamage, int sharedTargets, double bonusDamage) {
    if (!Double.isFinite(originalDamage) || !Double.isFinite(bonusDamage)) {
      return 0D;
    }
    int divisor = Math.max(0, sharedTargets) + 1;
    return Math.max(0D, (originalDamage / divisor) + Math.max(0D, bonusDamage));
  }

  @ConfigDescription("Spread your damage among all nearby enemies.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Exclude passive and neutral mobs from secondary shared damage.", impact = "When enabled, protected mobs do not count toward the damage split. Direct attacks and player targeting are unchanged.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Controls Cooldown for the Tragoul Globe adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldown = 1;
    @ConfigDoc(value = "Controls Range Per Level for the Tragoul Globe adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double rangePerLevel = 3.0;
    @ConfigDoc(value = "Controls Inital Range for the Tragoul Globe adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double initalRange = 5.0;
    @ConfigDoc(value = "Controls Bonus Damage Per Level for the Tragoul Globe adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusDamagePerLevel = 1;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }

  static final class GlobeWorkBudget {
    private final int activationLimit;
    private final int targetLimit;
    private final long windowMillis;
    private long windowStartedAt = Long.MIN_VALUE;
    private int activations;
    private int targets;

    GlobeWorkBudget(int activationLimit, int targetLimit, long windowMillis) {
      this.activationLimit = Math.max(1, activationLimit);
      this.targetLimit = Math.max(1, targetLimit);
      this.windowMillis = Math.max(1L, windowMillis);
    }

    synchronized boolean tryActivation(long now) {
      refresh(now);
      if (activations >= activationLimit) {
        return false;
      }
      activations++;
      return true;
    }

    synchronized int reserveTargets(int requested, long now) {
      refresh(now);
      int granted = Math.min(Math.max(0, requested), targetLimit - targets);
      targets += granted;
      return granted;
    }

    private void refresh(long now) {
      if (windowStartedAt == Long.MIN_VALUE || now - windowStartedAt >= windowMillis || now < windowStartedAt) {
        windowStartedAt = now;
        activations = 0;
        targets = 0;
      }
    }
  }
}
