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

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

import java.util.List;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;

public class SwordsLungeStrike extends SimpleAdaptation<SwordsLungeStrike.Config> {
  public static final Id ID = Id.adapt("sword/lunge_strike");
  /** The surge lands on the player's next tick: a sprint hit slows its attacker right after the damage event. */
  private static final long SURGE_DELAY_TICKS = 1L;
  private static final Rgb LUNGE = Rgb.of(0xFFF2B0);
  private final Cooldowns lungeCooldown = cooldowns();
  private static final Map<String, ToDoubleFunction<PlayerRef>> REACH_BONUSES = new ConcurrentHashMap<>();
  private static final Map<Id, LungeShaper> SHAPERS = new ConcurrentHashMap<>();
  private static final Map<Id, LungeTakeover> TAKEOVERS = new ConcurrentHashMap<>();
  /** Ticks after a targeted lunge starts before its strike lands. */
  private static final long LAND_TICKS = 4L;
  private static final List<BiConsumer<PlayerRef, Vec3>> LUNGE_LISTENERS = new CopyOnWriteArrayList<>();
  /** The queued lunge kernel that plays server-decided lunges, shared by every ability that lunges. */
  public static final KernelGrants PUSH = new KernelGrants(SwordsDeclarations.KERNEL_LUNGE_PUSH);
  private final KernelGrants lunges = new KernelGrants(SwordsDeclarations.KERNEL_LUNGE, this::lungeTuning)
      .armedWhile((PlayerRef p) -> ItemKinds.isSword(p.inventory().mainHand()) && !takeoverReady(p))
      .onAct(this::lunged);

  public SwordsLungeStrike() {
    super(ID);
    needs(PlatformNeed.partialAttribute(Attributes.ENTITY_INTERACTION_RANGE, "the lunge gives no extra reach"));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_sword"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_swords_lunge_250")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond_sword"))
            .key("challenge_swords_lunge_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_swords_lunge_250", "swords.lunge-strike.lunges", 250, 400);
    registerMilestone("challenge_swords_lunge_2500", "swords.lunge-strike.lunges", 2500, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, SwordPreferences.AIRBORNE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getLungeForce(level), 2), 1);
    statLore(v, Format.f(getBonusReach(level), 1), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = SwordsHits.melee(this, e);
    if (combat == null) {
      return;
    }

    PlayerRef p = combat.attacker();
    if (!p.isSprinting() || (preferenceEnabled(p, SwordPreferences.AIRBORNE) && p.isOnGround()) || taken(p)) {
      return;
    }

    if (!lungeCooldown.isReady(p.uuid(), (long) getConfig().cooldownMillis)) {
      return;
    }

    lungeCooldown.mark(p.uuid(), (long) getConfig().cooldownMillis);
    Bladedance.surge(this, p);
    LivingRef target = combat.target();
    if (!lunges.armed(p)) {
      surge(p, getSurge(p, combat.level()), getConfig().verticalBoost);
      applyBonusReach(p, combat.level());
    }
    announceLunge(p);

    Loc tip = p.eyeLocation().add(p.location().direction().multiply(1.4D));
    cue(tip, new FxCue(SwordsDeclarations.CUE_LUNGE, FxArgs.builder().vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 8, 0, 0, 0, 0.25D, 0.05D)
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0, 0)
        .dustBurst(LUNGE, 4, 0.3D, 1.0F)
        .chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.7F, 1.3F, Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.4F, 1.5F));
    xp(p, target.location(), getConfig().xpPerLunge);
    addStat(p, "swords.lunge-strike.lunges", 1);
  }

  /**
   * Masterwork: a sprinting swing at a creature a few blocks past your reach lunges you to it. Without it, a swing whose
   * predicted lunge was withheld for a {@link LungeTakeover} that did not come is lunged from here.
   */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_AIR || e.hand() != Hand.MAIN_HAND) {
      return;
    }
    PlayerRef p = e.player();
    if (!p.isSprinting() || !ItemKinds.isSword(p.inventory().mainHand()) || taken(p)
        || (preferenceEnabled(p, SwordPreferences.AIRBORNE) && p.isOnGround())) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0 || !lungeCooldown.isReady(p.uuid(), (long) getConfig().cooldownMillis)) {
      return;
    }
    if (!masterworked(p)) {
      if (lunges.granted(p) && !lunges.armed(p)) {
        lungeCooldown.mark(p.uuid(), (long) getConfig().cooldownMillis);
        surge(p, getSurge(p, level), getConfig().verticalBoost, PUSH);
        applyBonusReach(p, level);
      }
      return;
    }
    Loc eye = p.eyeLocation();
    double attackReach = getConfig().masterworkAttackReach;
    UUID self = p.uuid();
    double shapedReach = shapedReach(p);
    RayHit hit = p.world().rayTraceEntityHit(eye.position(), eye.direction(), attackReach + getConfig().masterworkLungeBlocks + shapedReach, 0.3D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(self) && !entity.has(EntityTrait.ARMOR_STAND));
    if (hit == null || !(hit.entity() instanceof LivingRef target)) {
      return;
    }
    double distance = eye.position().distance(hit.position());
    boolean allowed = target instanceof PlayerRef ? canPVP(p, target.location()) : canPVE(p, target);
    if (distance <= attackReach || !allowed || isProtectedFriendly(p, target)) {
      return;
    }
    lungeCooldown.mark(p.uuid(), (long) getConfig().cooldownMillis);
    double surge = Math.min(getConfig().maxSurge, (distance - getConfig().masterworkStopShort) * getConfig().masterworkSurgePerBlock);
    long delay = shapedDelay(p);
    Runnable go = () -> {
      if (p.isOnline()) {
        surge(p, surge, getConfig().verticalBoost, PUSH);
        applyBonusReach(p, level);
        announceLunge(p);
      }
    };
    if (delay > 0L) {
      AdaptApi.scheduler().runEntity(p, go, delay);
    } else {
      go.run();
    }
    Loc tip = p.eyeLocation().add(p.location().direction().multiply(1.4D));
    cue(tip, new FxCue(SwordsDeclarations.CUE_LUNGE, FxArgs.builder().vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0, 0)
        .dustBurst(LUNGE, 4, 0.3D, 1.0F)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.7F, 1.3F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef p = e.player();
    if (lunges.granted(p)) {
      AdaptApi.scheduler().runEntity(p, () -> lunges.arm(p), 1);
    }
  }

  @Override
  public void onTick() {
    lunges.sync();
  }

  @Override
  public boolean hasTickDemand() {
    return KernelGrants.available();
  }

  @Override
  public void unregister() {
    lunges.close();
    super.unregister();
  }

  private @Nullable MotionTuning lungeTuning(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return null;
    }
    return new MotionTuning(level, Map.of(
        SwordsKernels.SPEED, getSurge(p, level),
        SwordsKernels.LIFT, getConfig().verticalBoost,
        SwordsKernels.COOLDOWN, Math.ceil(getConfig().cooldownMillis / 50D),
        SwordsKernels.AIRBORNE, preferenceEnabled(p, SwordPreferences.AIRBORNE) ? 1D : 0D));
  }

  private void lunged(PlayerRef p, MotionResult result) {
    int level = getActiveLevel(p);
    if (level > 0 && ItemKinds.isSword(p.inventory().mainHand())) {
      applyBonusReach(p, level);
    }
  }

  /**
   * As {@link #surge(PlayerRef, double, double)}, played at once on the player's client through the queued kernel
   * {@code via} where client-predicted movement runs.
   */
  public static void surge(PlayerRef p, double surge, double verticalBoost, KernelGrants via) {
    Vec3 forward = p.location().direction().withY(0);
    if (forward.lengthSquared() < 1.0E-6D) {
      forward = new Vec3(0, 0, 1);
    }
    Vec3 applied = forward.normalize().multiply(surge).withY(verticalBoost);
    if (!via.push(p, p.velocity().add(applied))) {
      surge(p, surge, verticalBoost);
    }
  }

  /** Pushes the player along their horizontal facing by {@code surge}, with a small upward hop. */
  public static void surge(PlayerRef p, double surge, double verticalBoost) {
    Vec3 forward = p.location().direction().withY(0);
    if (forward.lengthSquared() < 1.0E-6D) {
      forward = new Vec3(0, 0, 1);
    }
    Vec3 applied = forward.normalize().multiply(surge).withY(verticalBoost);
    AdaptApi.scheduler().runEntity(p, () -> {
      if (p.isOnline()) {
        p.setVelocity(p.velocity().add(applied));
      }
    }, SURGE_DELAY_TICKS);
  }

  /**
   * Lets an ability carry the player to their target in place of the lunge: a swing it took is neither pushed nor
   * charged to Lunge Strike's cooldown. Registering again under {@code key} replaces it.
   */
  public static Subscription takeover(Id key, LungeTakeover takeover) {
    TAKEOVERS.put(key, takeover);
    return () -> TAKEOVERS.remove(key, takeover);
  }

  public interface LungeTakeover {
    /** Whether it may take the player's next swing; their client's own lunge is withheld meanwhile. */
    default boolean ready(PlayerRef player) {
      return false;
    }

    /** Whether it took the swing being handled. */
    boolean took(PlayerRef player);
  }

  /** Whether a {@link LungeTakeover} took the swing being handled, so no other lunge may push the player. */
  public static boolean taken(PlayerRef p) {
    for (LungeTakeover takeover : TAKEOVERS.values()) {
      if (takeover.took(p)) {
        return true;
      }
    }
    return false;
  }

  private static boolean takeoverReady(PlayerRef p) {
    for (LungeTakeover takeover : TAKEOVERS.values()) {
      if (takeover.ready(p)) {
        return true;
      }
    }
    return false;
  }

  /** Has the player's client lunge, or not, by what a {@link LungeTakeover} answers now instead of at the next pulse. */
  public void rearm(PlayerRef player) {
    lunges.arm(player);
  }

  /**
   * Extra lunge reach for a player, in blocks, summed over keys; it widens the reach window and speeds the lunge,
   * the client-predicted one included. Registering again under {@code key} replaces it.
   */
  public static Subscription reachBonus(String key, ToDoubleFunction<PlayerRef> blocks) {
    REACH_BONUSES.put(key, blocks);
    return () -> REACH_BONUSES.remove(key, blocks);
  }

  /**
   * Runs Lunge Strike from the player toward {@code target}, up to {@code reach} blocks away: the landing spot must pass
   * {@link RiftBlink#admitPredicted}, the surge plays through the queued kernel, the strike lands once the player is
   * close, and Lunge Strike's cooldown applies. False without Lunge Strike, on cooldown, past reach, out of line of
   * sight or when the target cannot be harmed or the landing is refused; nothing happens then.
   */
  public boolean lungeTo(PlayerRef player, LivingRef target, double reach) {
    int level = getActiveLevel(player);
    long cooldown = (long) getConfig().cooldownMillis;
    if (level <= 0 || reach <= 0D || target.uuid().equals(player.uuid()) || !target.isValid() || target.isDead()
        || !lungeCooldown.isReady(player.uuid(), cooldown) || !canDamageTarget(player, target)) {
      return false;
    }
    Loc origin = player.location();
    Loc goal = target.location();
    if (!origin.sameWorld(goal)) {
      return false;
    }
    Vec3 flat = goal.position().subtract(origin.position()).withY(0D);
    double distance = flat.length();
    if (distance > reach || !player.hasLineOfSight(target)) {
      return false;
    }
    Vec3 heading = distance < 1.0E-6D ? player.location().direction().withY(0D).normalize() : flat.normalize();
    double stop = Math.min(getConfig().masterworkStopShort, distance);
    Loc landing = goal.add(heading.multiply(-stop));
    if (RiftBlink.admitPredicted(this, player, origin, landing) == null) {
      return false;
    }
    lungeCooldown.mark(player.uuid(), cooldown);
    Bladedance.surge(this, player);
    double speed = Math.min(getConfig().maxSurge, Math.max(getLungeForce(level),
        (distance - stop) * getConfig().masterworkSurgePerBlock));
    Vec3 push = player.velocity().add(heading.multiply(speed).withY(getConfig().verticalBoost));
    if (!PUSH.push(player, push)) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline()) {
          player.setVelocity(push);
        }
      }, SURGE_DELAY_TICKS);
    }
    applyBonusReach(player, level);
    announceLunge(player);
    AdaptApi.scheduler().runEntity(player, () -> land(player, target), LAND_TICKS);
    addStat(player, "swords.lunge-strike.lunges", 1);
    return true;
  }

  private void land(PlayerRef player, LivingRef target) {
    if (!player.isOnline() || !target.isValid() || target.isDead()
        || player.location().distance(target.location()) > getConfig().masterworkAttackReach + 1.5D) {
      return;
    }
    double damage = player.attributeValue(Attributes.ATTACK_DAMAGE);
    AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, player));
  }

  /**
   * Lets an ability widen the swing lunge and hold it back: each shaper adds reach to the sprinting swing's ray (summed)
   * and delays the surge (longest wins). Registering again under {@code key} replaces it.
   */
  public static Subscription onQueue(Id key, LungeShaper shaper) {
    SHAPERS.put(key, shaper);
    return () -> SHAPERS.remove(key, shaper);
  }

  public interface LungeShaper {
    /** Extra blocks of reach for this player's swing lunge. */
    double extraReach(PlayerRef player);

    /** Ticks to hold the surge back for this player's swing lunge. */
    int delayTicks(PlayerRef player);
  }

  private static double shapedReach(PlayerRef p) {
    double blocks = 0D;
    for (LungeShaper shaper : SHAPERS.values()) {
      blocks += Math.max(0D, shaper.extraReach(p));
    }
    return blocks;
  }

  private static long shapedDelay(PlayerRef p) {
    int ticks = 0;
    for (LungeShaper shaper : SHAPERS.values()) {
      ticks = Math.max(ticks, shaper.delayTicks(p));
    }
    return ticks;
  }

  /** Reports each Lunge Strike as its surge starts, with the horizontal direction, on the player's thread. */
  public static Subscription onLunge(BiConsumer<PlayerRef, Vec3> listener) {
    LUNGE_LISTENERS.add(listener);
    return () -> LUNGE_LISTENERS.remove(listener);
  }

  private static void announceLunge(PlayerRef p) {
    if (LUNGE_LISTENERS.isEmpty()) {
      return;
    }
    Vec3 forward = p.location().direction().withY(0);
    Vec3 direction = forward.lengthSquared() < 1.0E-6D ? new Vec3(0, 0, 1) : forward.normalize();
    for (BiConsumer<PlayerRef, Vec3> listener : LUNGE_LISTENERS) {
      listener.accept(p, direction);
    }
  }

  private double reach(PlayerRef p, int level) {
    double reach = getBonusReach(level);
    for (ToDoubleFunction<PlayerRef> bonus : REACH_BONUSES.values()) {
      reach += Math.max(0D, bonus.applyAsDouble(p));
    }
    return reach;
  }

  private double getSurge(PlayerRef p, int level) {
    double raw = getLungeForce(level) + (reach(p, level) * getConfig().reachVelocityFactor);
    return Math.min(getConfig().maxSurge, raw);
  }

  private double getLungeForce(int level) {
    return getConfig().forceBase + (getLevelPercent(level) * getConfig().forceFactor);
  }

  private double getBonusReach(int level) {
    return getConfig().reachBase + (getLevelPercent(level) * getConfig().reachFactor);
  }

  private void applyBonusReach(PlayerRef p, int level) {
    AdaptAttributeService.get().applyTimed(
        p,
        getId().toString(),
        "reach",
        Attributes.ENTITY_INTERACTION_RANGE,
        reach(p, level),
        AttributeOperation.ADD_VALUE,
        reachWindowTicks(getConfig().reachWindowTicks));
  }

  static int reachWindowTicks(double configuredTicks) {
    return Math.max(5, (int) Math.round(configuredTicks));
  }

  @ConfigDescription("Sprint-attacking with a sword lunges you into the strike with extra reach.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Force Base for the Swords Lunge Strike adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double forceBase = 0.35;
    @ConfigDoc(value = "Controls Force Factor for the Swords Lunge Strike adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double forceFactor = 0.45;
    @ConfigDoc(value = "Controls Reach Base for the Swords Lunge Strike adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double reachBase = 0.8;
    @ConfigDoc(value = "Controls Reach Factor for the Swords Lunge Strike adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double reachFactor = 1.8;
    @ConfigDoc(value = "Controls how much bonus reach translates into forward lunge velocity.", impact = "Higher values make the reach component carry you farther per strike.")
    double reachVelocityFactor = 0.12;
    @ConfigDoc(value = "Controls the small upward hop applied to the lunge.", impact = "Higher values add more lift so the lunge clears ground friction.")
    double verticalBoost = 0.18;
    @ConfigDoc(value = "How long the bonus entity-reach window lasts after a lunge, in ticks.", impact = "Higher values keep the extended attack range active longer per lunge.")
    double reachWindowTicks = 12;
    @ConfigDoc(value = "Hard cap on total horizontal lunge velocity.", impact = "Lower values keep the lunge shorter and more controlled.")
    double maxSurge = 1.1;
    @ConfigDoc(value = "Minimum delay between lunges in milliseconds.", impact = "Higher values space out lunges; lower values allow faster repeat lunges.")
    double cooldownMillis = 350;
    @ConfigDoc(value = "Controls Xp Per Lunge for the Swords Lunge Strike adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerLunge = 6;
    @ConfigDoc(value = "Masterwork: your normal attack reach in blocks; the swing lunge only fires on targets beyond it.", impact = "Higher values stop the swing lunge from firing on targets you could already hit.")
    double masterworkAttackReach = 3.0;
    @ConfigDoc(value = "Masterwork: extra blocks past your reach a sprinting swing lunges across.", impact = "Higher values let you lunge at farther targets.")
    double masterworkLungeBlocks = 3.0;
    @ConfigDoc(value = "Masterwork: lunge speed for each block between you and the target.", impact = "Higher values carry the swing lunge farther per block.")
    double masterworkSurgePerBlock = 0.3;
    @ConfigDoc(value = "Masterwork: blocks short of the target the swing lunge aims to stop.", impact = "Higher values land you farther from the target.")
    double masterworkStopShort = 1.5;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
