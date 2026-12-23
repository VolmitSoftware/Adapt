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

package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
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
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

public class BlockingPerfectGuard extends SimpleAdaptation<BlockingPerfectGuard.Config> {
  public static final Id ID = Id.adapt("blocking/perfect_guard");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id PANE_BLOCK = Id.minecraft("light_blue_stained_glass");
  private static final Id SLATE_BLOCK = Id.minecraft("polished_deepslate");
  private static final Vec3 PLATE_SIZE = new Vec3(0.6D, 0.8D, 0.04D);
  private static final Vec3 FACE_SIZE = new Vec3(0.48D, 0.68D, 0.04D);
  private static final Brightness LIT = new Brightness(15, 15);
  /** How long the plain ward stays on the shield and when its glass drops off. */
  static final int WARD_TICKS = 12;
  static final int WARD_BREAK_TICK = 6;
  private static final List<BiConsumer<PlayerRef, EntityDamageByEntityEvent>> GUARD_LISTENERS = new CopyOnWriteArrayList<>();
  private final BlockingParry parry = new BlockingParry(this, playerState());
  private final Map<UUID, Long> openWindows = playerState();
  private final Map<UUID, Extension> extensions = playerState();

  public BlockingPerfectGuard() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(BlockingShields.SHIELD);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shield"))
        .key("challenge_blocking_perfect_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_sword"))
            .key("challenge_blocking_perfect_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_blocking_perfect_100", "blocking.perfect-guard.hits-negated", 100, 600);
    registerMilestone("challenge_blocking_perfect_1k", "blocking.perfect-guard.hits-negated", 1000, 2500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, BlockingPreferences.STAGGER);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getWindowMillis(level), 2), 1);
    statLore(v, Format.duration(getStaggerTicks(level) * 50D, 1), 2);
    statLore(v, Format.f(getStaggerAmplifier(level) + 1, 0), 3);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    parry.raise(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef defender)) {
      return;
    }

    long now = System.currentTimeMillis();
    if (!parries(defender, e.damager(), now)) {
      return;
    }
    guard(defender, e, now);
  }

  /** Hears each Perfect Guard with the hit it negated, melee or ranged, including ones run for another item's block. */
  public static Subscription onPerfectGuard(BiConsumer<PlayerRef, EntityDamageByEntityEvent> listener) {
    GUARD_LISTENERS.add(listener);
    return () -> GUARD_LISTENERS.remove(listener);
  }

  /** Widens the player's next Perfect Guard window by {@code share} of itself while the next {@code ticks} run. */
  public void extendWindow(PlayerRef player, double share, int ticks) {
    extensions.put(player.uuid(), new Extension(Math.max(0D, share), System.currentTimeMillis() + (Math.max(0, ticks) * 50L)));
  }

  /** Opens a window of {@code millis} in which the player's next block counts as a Perfect Guard without a raise. */
  public void openWindow(PlayerRef player, long millis) {
    openWindows.put(player.uuid(), System.currentTimeMillis() + Math.max(0L, millis));
  }

  /**
   * Runs Perfect Guard for a hit another held item stopped, timed from {@code raisedAtMillis} instead of a shield raise.
   * False when the timing, cooldown or facing refuse it.
   */
  boolean guardFrom(PlayerRef defender, EntityDamageByEntityEvent e, long raisedAtMillis) {
    long now = System.currentTimeMillis();
    int level = getActiveLevel(defender);
    if (level <= 0 || now - raisedAtMillis > window(defender, level, now) + GuardRaise.slack()
        || getStorageLong(defender, "perfectGuardNext", 0L) > now
        || !BlockingParry.faces(defender, e.damager(), getConfig().minFacingAlignment)) {
      return false;
    }
    guard(defender, e, now);
    return true;
  }

  private void guard(PlayerRef defender, EntityDamageByEntityEvent e, long now) {
    int level = getActiveLevel(defender);
    LivingRef attacker = BlockingParry.attacker(e.damager());
    e.setCancelled(true);
    parry.consume(defender);
    openWindows.remove(defender.uuid());
    extensions.remove(defender.uuid());
    boolean masterworked = masterworked(defender);
    long cooldownMillis = masterworked ? getConfig().masterworkCooldownMillis : getConfig().cooldownMillis;
    setStorage(defender, "perfectGuardNext", now + cooldownMillis);
    if (!masterworked || cooldownMillis > 0) {
      HudStatus.cooldown(defender.uuid(), this, now, cooldownMillis);
    }
    xp(defender, getConfig().xpOnNegate);
    addStat(defender, "blocking.perfect-guard.hits-negated", 1);
    parryFlash(this, defender);
    Turnabout.sendBack(this, defender, e.damager());
    if (masterworked) {
      masterworkFollowUps(defender, attacker);
    }
    for (BiConsumer<PlayerRef, EntityDamageByEntityEvent> listener : GUARD_LISTENERS) {
      listener.accept(defender, e);
    }

    if (!preferenceEnabled(defender, BlockingPreferences.STAGGER) || attacker == null || !canDamageTarget(defender, attacker)) {
      return;
    }

    LivingRef staggered = attacker;
    Loc origin = defender.location();
    int staggerTicks = getStaggerTicks(level);
    int staggerAmplifier = getStaggerAmplifier(level);
    double knockback = getConfig().staggerKnockback;
    AdaptApi.scheduler().runEntity(staggered, () -> applyStagger(defender, staggered, origin, staggerTicks, staggerAmplifier, knockback, !masterworked));
  }

  /** Whether a hit on {@code defender} from {@code damager} at {@code now} lands in a ready Perfect Guard it faces. */
  boolean parries(PlayerRef defender, EntityRef damager, long now) {
    int level = getActiveLevel(defender);
    return level > 0 && BlockingShields.held(this, defender)
        && (parry.timed(defender, window(defender, level, now) + Turnabout.easing(this, defender), now)
        || openWindows.getOrDefault(defender.uuid(), 0L) >= now)
        && getStorageLong(defender, "perfectGuardNext", 0L) <= now
        && BlockingParry.faces(defender, damager, getConfig().minFacingAlignment);
  }

  /** Masterwork: a landed parry opens the Riposte, readies Bulwark Bash and sets off Counter Guard's strike-back. */
  private void masterworkFollowUps(PlayerRef defender, LivingRef attacker) {
    if (getSkill() instanceof SkillBlocking blocking) {
      blocking.openRiposte(defender);
    }
    for (Adaptation<?> adaptation : getSkill().getAdaptations()) {
      if (adaptation instanceof BlockingBulwarkBash bash) {
        bash.readyBash(defender);
      } else if (adaptation instanceof BlockingCounterGuard counter && attacker != null) {
        counter.perfectStrike(defender, attacker);
      }
    }
  }

  /**
   * Staggers the parried attacker. A masterworked defender does not weaken it: Weakness takes a weak attacker's hits
   * down to nothing, and the Riposte answers hits that land.
   */
  private void applyStagger(PlayerRef defender, LivingRef attacker, Loc origin, int staggerTicks, int staggerAmplifier, double knockback, boolean weaken) {
    if (!attacker.isValid()) {
      return;
    }

    if (weaken) {
      stagger(attacker, origin, staggerTicks, staggerAmplifier, knockback);
    } else {
      attacker.addEffect(EffectInstance.of(SLOWNESS, staggerTicks, staggerAmplifier).withParticles(false));
      push(attacker, origin, knockback);
    }

    cue(attacker.location().add(0, 1.0D, 0), new FxCue(BlockingDeclarations.CUE_STAGGER, FxArgs.builder().vector("direction", attacker.location().position().subtract(defender.location().position())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fallback) -> fallback
        .burst(Particles.CRIT, 6, 0.3D)
        .chord(Sounds.ITEM_SHIELD_BLOCK, 1.0F, 0.7F, Sounds.BLOCK_ANVIL_LAND, 0.35F, 1.5F));
  }

  /** Slows and weakens the target for {@code ticks} and pushes it away from {@code origin}. */
  public static void stagger(LivingRef target, Loc origin, int ticks, int slownessAmplifier, double knockback) {
    target.addEffect(EffectInstance.of(SLOWNESS, ticks, slownessAmplifier).withParticles(false));
    target.addEffect(EffectInstance.of(WEAKNESS, ticks, 0).withParticles(false));
    push(target, origin, knockback);
  }

  /** Pushes the target horizontally away from {@code origin}, or along its facing when they overlap. */
  public static void push(LivingRef target, Loc origin, double knockback) {
    Vec3 push = target.location().position().subtract(origin.position()).withY(0);
    if (push.lengthSquared() < 1.0E-6) {
      push = origin.direction().withY(0);
    }
    if (push.lengthSquared() < 1.0E-6) {
      push = new Vec3(1, 0, 0);
    }
    push = push.normalize();
    target.setVelocity(target.velocity().multiply(0.3D).add(push.multiply(knockback).withY(0.2D)));
  }

  public static void parryFlash(Adaptation<?> owner, PlayerRef defender) {
    Vec3 level = GuardFx.level(defender);
    Vec3 shield = GuardFx.shieldOffset(defender);
    Loc shieldLoc = defender.location().add(shield.x(), shield.y(), shield.z());
    FxArgs args = FxArgs.builder().integer("hitstop", 3).vector("dir", level).build();
    GuardFx.cue(owner, (EntityRef) defender, BlockingDeclarations.CUE_PARRY, args, FxPriority.COMBAT, defender, (FxEmitter emitter) -> {
      plainWard(owner, shieldLoc, level, defender);
      emitter.particle(GuardFx.crack(PANE_BLOCK), 4, shield.x(), shield.y(), shield.z(), 0.15D, 0.05D)
          .chord(Sounds.ITEM_SHIELD_BLOCK, 1.0F, 1.6F, Sounds.BLOCK_BELL_USE, 0.6F, 1.9F);
    });
    GuardFx.packCard(owner, shieldLoc, defender, PackLook.WARD, SkillMaterial.BLOCKING_GLASS, 0.8D, GuardFx.facing(level),
        WARD_BREAK_TICK + 4, GuardFx.others(defender));
  }

  /**
   * For plain viewers other than the defender: a slate plate with a lit blue-glass face set on the raised shield, held
   * until {@link #WARD_BREAK_TICK}, when the glass drops off and the plate shrinks away.
   */
  private static void plainWard(Adaptation<?> owner, Loc shieldLoc, Vec3 level, PlayerRef defender) {
    DisplayRig rig = DisplayRig.open(owner, shieldLoc, 48D, WARD_TICKS, FxKind.AESTHETIC, defender,
        GuardFx.others(defender).and(PackLook::plainViewer));
    if (rig == null) {
      return;
    }
    Quat turn = GuardFx.facing(level);
    Vec3 plateAt = level.multiply(0.04D);
    Vec3 faceAt = level.multiply(0.08D);
    BlockDisplayRef plate = rig.block(SLATE_BLOCK, wardPose(plateAt, turn, PLATE_SIZE, 0.7D), null);
    BlockDisplayRef face = rig.block(PANE_BLOCK, wardPose(faceAt, turn, FACE_SIZE, 0.7D), LIT);
    if (plate == null || face == null) {
      rig.close();
      return;
    }
    rig.reveal();
    rig.later(1, () -> {
      rig.pose(plate, wardPose(plateAt, turn, PLATE_SIZE, 1D), 2);
      rig.pose(face, wardPose(faceAt, turn, FACE_SIZE, 1D), 2);
    });
    rig.later(WARD_BREAK_TICK, () -> {
      rig.pose(face, wardPose(faceAt.add(level.multiply(0.15D)).add(0D, -0.6D, 0D), turn, FACE_SIZE, 0.15D), 5);
      rig.pose(plate, wardPose(plateAt, turn, PLATE_SIZE, 0.1D), 5);
    });
  }

  private static Transform wardPose(Vec3 center, Quat turn, Vec3 size, double scale) {
    return DisplayRig.pinned(center, turn, size.multiply(scale), new Vec3(0.5D, 0.5D, 0.5D));
  }

  /** The Turnabout joint effect's values. */
  public Map<String, String> turnaboutValues() {
    return Map.of("window", Format.duration((double) getConfig().masteryTurnaboutWindowMillis, 1));
  }

  private long window(PlayerRef defender, int level, long now) {
    long timed = timedMillis(level);
    Extension extension = extensions.get(defender.uuid());
    long widened = extension == null || extension.untilMillis() < now ? timed : Math.round(timed * (1D + extension.share()));
    return raiseMillis() + widened;
  }

  private record Extension(double share, long untilMillis) {
  }

  /** Milliseconds from the raise in which a hit is a Perfect Guard: the shield's raise delay, then the timed window. */
  public long getWindowMillis(int level) {
    return raiseMillis() + timedMillis(level);
  }

  private long timedMillis(int level) {
    return Math.round(getConfig().windowMillisBase + (getLevelPercent(level) * getConfig().windowMillisFactor));
  }

  private long raiseMillis() {
    return Math.max(0L, getConfig().raiseDelayMillis);
  }

  private int getStaggerTicks(int level) {
    return Math.max(10, (int) Math.round(getConfig().staggerTicksBase + (getLevelPercent(level) * getConfig().staggerTicksFactor)));
  }

  private int getStaggerAmplifier(int level) {
    return Math.max(0, (int) Math.round(getConfig().staggerAmplifierBase + (getLevelPercent(level) * getConfig().staggerAmplifierFactor)));
  }


  @ConfigDescription("Raise your shield in the instant before a hit lands to negate it and stagger the attacker.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Milliseconds a raised shield takes to start blocking. Hits in this time are guarded too, and the timed window follows it.", impact = "Match it to the shield's block delay (vanilla 250 ms) so the window starts when the shield is up.")
    long raiseDelayMillis = 250L;
    @ConfigDoc(value = "Milliseconds after the shield comes up in which a hit is a Perfect Guard, at level 1.", impact = "Higher values widen the perfect-guard timing window at every level.")
    double windowMillisBase = 150;
    @ConfigDoc(value = "Extra timing window milliseconds added across the full level range.", impact = "Higher values widen the perfect-guard timing window as you level up.")
    double windowMillisFactor = 150;
    @ConfigDoc(value = "Controls Stagger Ticks Base for the Blocking Perfect Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double staggerTicksBase = 20;
    @ConfigDoc(value = "Controls Stagger Ticks Factor for the Blocking Perfect Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double staggerTicksFactor = 40;
    @ConfigDoc(value = "Controls Stagger Amplifier Base for the Blocking Perfect Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double staggerAmplifierBase = 1;
    @ConfigDoc(value = "Controls Stagger Amplifier Factor for the Blocking Perfect Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double staggerAmplifierFactor = 2;
    @ConfigDoc(value = "Controls Stagger Knockback for the Blocking Perfect Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double staggerKnockback = 0.55;
    @ConfigDoc(value = "Controls Min Facing Alignment for the Blocking Perfect Guard adaptation.", impact = "Higher values require the attacker to be more directly in front to be parried.")
    double minFacingAlignment = 0.15;
    @ConfigDoc(value = "Controls Cooldown Millis for the Blocking Perfect Guard adaptation.", impact = "Higher values space out how often a perfect guard can fire and bound abuse.")
    long cooldownMillis = 1500;
    @ConfigDoc(value = "Cooldown between parries while Blocking is masterworked, in milliseconds.", impact = "Higher values space out masterworked parries; 0 lets every timed raise parry.")
    long masterworkCooldownMillis = 0;
    @ConfigDoc(value = "Controls Xp On Negate for the Blocking Perfect Guard adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpOnNegate = 14;
    @ConfigDoc(value = "Mastery Turnabout: how much longer the Perfect Guard timing window is, in milliseconds.", impact = "Higher values make a Perfect Guard easier to time.")
    long masteryTurnaboutWindowMillis = 100L;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}
