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

package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDefaultCost;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemCooldowns;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.fx.ShellRig;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

public class ChronosStasisField extends SimpleAdaptation<ChronosStasisField.Config> {
  static final int DOME_CLOSE_TICKS = 7;
  private static final int DOME_GROW_TICKS = 10;
  private static final int DOME_STEP_TICKS = 10;
  private static final double DOME_DEGREES_PER_STEP = 6D;
  private static final double DOME_PANEL_THICKNESS = 0.06D;
  private static final Id DOME_PANEL = Id.minecraft("purple_stained_glass");
  private static final Id DOME_CRYSTAL = Id.minecraft("amethyst_cluster");
  private static final Brightness DOME_PANEL_LIGHT = new Brightness(11, 15);
  private static final Brightness DOME_CRYSTAL_LIGHT = new Brightness(15, 15);
  public static final Id ID = Id.adapt("chronos/stasis_field");
  public static final PlayerPreference<CommonPreferences.Toggle> CLOCK_SOUNDS = CommonPreferences.toggle("clock-sounds", Text.key("adapt.chronos.preferences.chronosstasisfield.clock-sounds"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> OFFHAND = CommonPreferences.toggle("offhand-shard", Text.key("adapt.chronos.preferences.chronosstasisfield.offhand-shard"), CommonPreferences.Toggle.OFF);

  private static final Id AMETHYST_SHARD = Id.minecraft("amethyst_shard");

  private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
  private final ChronosStasis stasis = new ChronosStasis(this, () -> new ChronosStasis.Tuning(
      getConfig().removeProjectilesOnExpire, getConfig().slownessAmplifier, getConfig().jumpLockAmplifier,
      getConfig().effectRefreshTicks, getConfig().pulseIntervalMillis, getConfig().outlineParticleCount,
      getConfig().outlineRefreshMillis, getConfig().damageTakenBonus, getConfig().projectileDamageBonus,
      getConfig().lingerTicks));

  public ChronosStasisField() {
    super(ID);
    needs(PlatformNeed.partialAttribute(Attributes.JUMP_STRENGTH, "creatures in the field can still jump"));
    registerConfiguration(Config.class);
    setIcon(AMETHYST_SHARD);
    setInterval(50);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("amethyst_shard"))
        .key("challenge_chronos_stasis_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("clock"))
            .key("challenge_chronos_stasis_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_chronos_stasis_50", "chronos.stasis-field.casts", 50, 400);
    registerMilestone("challenge_chronos_stasis_500", "chronos.stasis-field.casts", 500, 1500);
  }

  @Override
  public void unregister() {
    stasis.shutdown();
    cooldowns.clear();
    super.unregister();
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CLOCK_SOUNDS, OFFHAND);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRadius(level), 1), 1);
    statLore(v, TextFormat.YELLOW, "+ ", Format.duration(getDurationMillis(level), 1), 2);
    statLore(v, TextFormat.RED, "* ", Format.duration(getCooldownMillis(), 1), 3);
    statLore(v, Format.pc(getConfig().damageTakenBonus, 0), 4);
    statLore(v, Format.pc(getConfig().projectileDamageBonus, 0), 5);
    statLore(v, Format.duration(getConfig().lingerTicks * 50D, 1), 6);
    if (getConfig().consumeShard) {
      v.addLore(TextFormat.RED + "* " + Text.key("adapt.chronos.stasis_field.lore_cost_shard").resolve());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    TemporalFreezeRegistry.thaw(e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    long now = System.currentTimeMillis();
    cooldowns.values().removeIf((Long until) -> until <= now);
    stasis.quit(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (e.entity() instanceof ProjectileRef projectile) {
      stasis.forgetProjectile(projectile.uuid());
    }
    ChronosFieldDamage.forget(e.entity().uuid());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    ChronosFieldDamage.handle(e);
  }

  /** Masterworked: a creature the caster kills inside their own field keeps the field up a little longer. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || e.entity() instanceof PlayerRef || !masterworked(killer)
        || getActiveLevel(killer) <= 0) {
      return;
    }
    stasis.extendHolding(killer.uuid(), e.entity().location(), getConfig().masterworkKillExtendTicks);
  }

  /** When the live field {@code ownerId} cast around {@code target} ends; 0 when none holds it. */
  long holdsUntil(UUID ownerId, LivingRef target) {
    return stasis.holdingUntil(ownerId, target.location());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK) {
      return;
    }

    PlayerRef player = e.player();
    // The shard has no vanilla use to protect, so modded casts on a plain right-click; Bukkit keeps its sneak.
    if (!BindingRoute.bound() && !player.isSneaking() || opensBlock(e)) {
      return;
    }
    Hand hand = e.hand();
    if (hand == null) {
      return;
    }

    ItemRef held = hand == Hand.OFF_HAND
        ? player.inventory().offHand()
        : player.inventory().mainHand();
    if (!held.type().equals(AMETHYST_SHARD)
        || preference(player, OFFHAND) == CommonPreferences.Toggle.ON && hand != Hand.OFF_HAND) {
      return;
    }

    Adaptation.BlockActionContext context = resolveInteractContext(player, player.location());
    if (context == null) {
      return;
    }
    if (deploy(player, context.level(), () -> {
      held.setAmount(held.amount() - 1);
      player.inventory().setHand(hand, held);
      return true;
    })) {
      e.setCancelled(true);
    }
  }

  /** A plain right-click on a chest, door, button or the like keeps its vanilla use; only a sneak casts there. */
  public static boolean opensBlock(PlayerInteractEvent e) {
    return e.action() == InteractAction.RIGHT_CLICK_BLOCK && !e.player().isSneaking() && e.clickedBlock() != null
        && AdaptApi.platform().host().items().isInteractable(e.clickedBlock().type());
  }

  /** Whether the field opened. */
  private boolean deploy(PlayerRef player, int level, AbilityDefaultCost takeShard) {
    if (!stasis.isAccepting()) {
      return false;
    }

    long now = System.currentTimeMillis();
    UUID ownerId = player.uuid();
    long until = cooldowns.getOrDefault(ownerId, 0L);
    if (until > now) {
      // The shard has no vanilla right-click use, so the whole material can
      // carry the sweep without blocking anything a player could otherwise do.
      ItemCooldowns.pushMaterial(player, AMETHYST_SHARD, until - now);
      playReject(player);
      return false;
    }
    cooldowns.remove(ownerId, until);

    Loc center = player.location().add(0D, getCenterYOffset(), 0D);
    ChronosStasis.StasisBubble bubble = stasis.open(player, center, getRadius(level), now,
        now + getDurationMillis(level));
    if (bubble == null) {
      if (stasis.isAccepting()) {
        playReject(player);
      }
      return false;
    }

    if (getConfig().consumeShard && !payItemCost(player, "shard",
        AdaptApi.platform().host().items().create(AMETHYST_SHARD, 1), 1, takeShard)) {
      stasis.retire(bubble);
      return false;
    }
    long cooldownMillis = getCooldownMillis();
    cooldowns.put(ownerId, now + cooldownMillis);
    HudStatus.cooldown(ownerId, this, now, cooldownMillis);
    ItemCooldowns.pushMaterial(player, AMETHYST_SHARD, cooldownMillis);
    emitDeploy(player, bubble, level);
    return true;
  }

  /**
   * Opens a field on the player for {@code millis} with no shard, cooldown or XP: the freeze of the Chronos masterwork
   * perk. False when no field could open.
   */
  public boolean stop(PlayerRef player, double radius, long millis) {
    if (!stasis.isAccepting()) {
      return false;
    }
    long now = System.currentTimeMillis();
    ChronosStasis.StasisBubble bubble = stasis.open(player, player.location().add(0D, getCenterYOffset(), 0D), radius, now,
        now + millis);
    if (bubble == null) {
      return false;
    }
    stasis.castFx(bubble);
    return true;
  }

  @Override
  public void onTick() {
    stasis.tick();
  }

  private void emitDeploy(PlayerRef player, ChronosStasis.StasisBubble bubble, int level) {
    Loc center = stasis.center(bubble);
    if ((getConfig().playClockSounds && preferenceEnabled(player, CLOCK_SOUNDS))) {
      ChronosSoundFX.playTimeBombDetonate(this, player, center);
    }
    stasis.castFx(bubble);
    addStat(player, "chronos.stasis-field.casts", 1D);
    xp(player, center, getCastXp(level));
  }

  /** The cast cue of a fresh bubble; vanilla clients see its dome grow instead of a particle burst. */
  public static void castFx(Adaptation<?> owner, Loc center, double radius) {
    ChronosCues.play(owner, center, ChronosCues.STASIS_CAST, FxArgs.builder().number("radius", radius).build(),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, null, (FxEmitter cueFx) -> cueFx
        .particle(Particles.END_ROD, 4, 0D, 0D, 0D, 0.25D, 0.02D)
        .chord(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.6F, 1.5F,
            Sounds.BLOCK_GLASS_PLACE, 0.5F, 0.7F));
  }

  /**
   * The bubble as a faceted amethyst dome of glass panels and crystals for players whose client does not draw it:
   * grows out of the centre, turns slowly while it holds; null when it cannot be shown.
   */
  static ShellRig dome(Adaptation<?> owner, Loc center, double radius, int lifetimeTicks) {
    DisplayRig rig = DisplayRig.open(owner, center, radius + 48D, lifetimeTicks, FxKind.FUNCTIONAL, null,
        PackLook::plainViewer);
    if (rig == null) {
      return null;
    }
    ShellRig dome = new ShellRig(rig, radius, 0.04D);
    int turn = dome.group(Vec3.UP, Math.toRadians(DOME_DEGREES_PER_STEP));
    dome.facets(DOME_PANEL, DOME_PANEL_THICKNESS, turn, DOME_PANEL_LIGHT, radius >= 2D ? DOME_CRYSTAL : null,
        DOME_CRYSTAL_LIGHT);
    dome.twin(crystalShell(owner, center, radius, lifetimeTicks), 20, 1.05D);
    dome.start(DOME_GROW_TICKS, DOME_STEP_TICKS);
    return dome;
  }

  /** The bubble for pack viewers: one crystal shell with a glint layer, turning slowly. */
  private static @Nullable PackScene crystalShell(Adaptation<?> owner, Loc center, double radius, int lifetimeTicks) {
    PackScene scene = PackScene.open(owner, center, radius + 48D, lifetimeTicks, FxKind.FUNCTIONAL, null, 0.35D);
    if (scene != null) {
      PackLook shell = PackLook.sized(PackLook.STASIS_SMALL, PackLook.STASIS, PackLook.STASIS_LARGE, radius);
      scene.part(shell, null, Vec3.ZERO, new Vec3(radius, radius, radius), Quat.IDENTITY, Math.toRadians(6D));
    }
    return scene;
  }

  public static void freezeFx(Adaptation<?> owner, Loc at, PlayerRef cause) {
    ChronosCues.play(owner, at, ChronosCues.FREEZE, FxPriority.COMBAT, FxKind.AESTHETIC, cause,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.END_ROD, 3, 0D, 0D, 0D, 0.1D, 0D));
  }

  /** The spinning shell of a live bubble; each point asks {@code budget} first. */
  public static void outlineFx(Adaptation<?> owner, Loc center, double radius, int points, long now, BooleanSupplier budget,
                               boolean domed) {
    double spin = ((now % 4_000L) / 4_000D) * Math.PI * 2D;
    if (!budget.getAsBoolean()) {
      return;
    }
    ChronosCues.play(owner, center, ChronosCues.STASIS_SHELL, FxArgs.builder().number("radius", radius).number("spin", spin)
            .integer("points", points).build(), FxPriority.AMBIENT, FxKind.FUNCTIONAL, null,
        (FxEmitter shell) -> {
          if (!domed) {
            shellPoints(shell, radius, points, spin, budget);
          }
        });
  }

  private static void shellPoints(FxEmitter shell, double radius, int points, double spin, BooleanSupplier budget) {
    double golden = Math.PI * (3D - Math.sqrt(5D));
    for (int index = 0; index < points; index++) {
      if (!budget.getAsBoolean()) {
        break;
      }
      double vertical = points == 1 ? 0D : (((2D * index) / (points - 1D)) - 1D);
      double ringRadius = Math.sqrt(Math.max(0D, 1D - (vertical * vertical)));
      double angle = (golden * index) + spin;
      shell.particle(
          Particles.END_ROD,
          1,
          Math.cos(angle) * ringRadius * radius,
          vertical * radius,
          Math.sin(angle) * ringRadius * radius,
          0D,
          0D
      );
    }
    if (budget.getAsBoolean()) {
      shell.particle(Particles.WAX_ON, 2, 0D, 0D, 0D, radius * 0.35D, 0D);
    }
  }

  public static void expiryFx(Adaptation<?> owner, Loc center, double radius) {
    ChronosCues.play(owner, center, ChronosCues.STASIS_END, FxArgs.builder().number("radius", radius).build(),
        FxPriority.TRANSITION, FxKind.FUNCTIONAL, null, (FxEmitter cueFx) -> cueFx
        .particle(Particles.END_ROD, 4, 0D, 0D, 0D, 0.25D, 0.02D)
        .chord(Sounds.BLOCK_AMETHYST_BLOCK_BREAK, 0.5F, 0.9F, Sounds.BLOCK_AMETHYST_CLUSTER_BREAK, 0.4F, 1.3F));
  }

  private void playReject(PlayerRef player) {
    if ((getConfig().playClockSounds && preferenceEnabled(player, CLOCK_SOUNDS))) {
      ChronosSoundFX.playClockReject(this, player);
    }
  }

  private double getRadius(int level) {
    double configured = getConfig().baseRadius
        + ((Math.max(1, level) - 1D) * getConfig().radiusPerLevel);
    return clamp(configured, 1D, 24D);
  }

  private long getDurationMillis(int level) {
    long configured = getConfig().baseDurationMillis
        + ((Math.max(1, level) - 1L) * getConfig().durationPerLevelMillis);
    return clamp(configured, 500L, 60_000L);
  }

  private long getCooldownMillis() {
    return clamp(getConfig().cooldownMillis, 0L, 3_600_000L);
  }

  private double getCenterYOffset() {
    return clamp(getConfig().centerYOffset, -8D, 8D);
  }

  /**
   * The field's hold on {@code living}: zero ticks where entities tick for real; elsewhere slower movement and, for
   * negative amplifiers, lower jumps.
   */
  public static void applyStasis(Adaptation<?> owner, LivingRef living, int slownessAmplifier, int jumpLockAmplifier,
                                 int refreshTicks) {
    if (ChronosTime.freeze(living, refreshTicks)) {
      return;
    }
    AdaptAttributeService attributes = AdaptAttributeService.get();
    attributes.applyTimed(
        living,
        owner.getId().toString(),
        "slow",
        Attributes.MOVEMENT_SPEED,
        stasisSlowScalar(slownessAmplifier),
        AttributeOperation.ADD_MULTIPLIED_TOTAL,
        refreshTicks
    );
    double jumpScalar = jumpLockScalar(jumpLockAmplifier);
    if (jumpScalar < 0D) {
      attributes.applyTimed(
          living,
          owner.getId().toString(),
          "jump",
          Attributes.JUMP_STRENGTH,
          jumpScalar,
          AttributeOperation.ADD_MULTIPLIED_TOTAL,
          refreshTicks
      );
    }
  }

  static double stasisSlowScalar(int amplifier) {
    return -Math.min(1.0D, 0.15D * (Math.max(0, amplifier) + 1.0D));
  }

  static double jumpLockScalar(int amplifier) {
    return Math.max(-1.0D, Math.min(0.0D, amplifier / 6.0D));
  }

  private double getCastXp(int level) {
    double configured = getConfig().xpOnCast + (Math.max(1, level) * getConfig().xpPerLevel);
    return clamp(configured, 0D, 10_000D);
  }

  private int clamp(int value, int minimum, int maximum) {
    return Math.max(minimum, Math.min(maximum, value));
  }

  private long clamp(long value, long minimum, long maximum) {
    return Math.max(minimum, Math.min(maximum, value));
  }

  private double clamp(double value, double minimum, double maximum) {
    return Math.max(minimum, Math.min(maximum, value));
  }

  @ConfigDescription("Sneak and right click with an amethyst shard to deploy a stasis bubble that freezes projectiles and locks down mobs inside.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Masterworked: ticks each kill inside your own field adds to it, up to the field's own limit.", impact = "Higher values hold the field open longer per kill.")
    int masterworkKillExtendTicks = 20;
    @ConfigDoc(value = "Controls clock sounds for Chronos Stasis Field.", impact = "True enables deployment and rejection sounds.")
    boolean playClockSounds = true;
    @ConfigDoc(value = "Consumes the amethyst shard used to deploy a stasis bubble.", impact = "True makes each admitted cast cost one shard.")
    boolean consumeShard = true;
    @ConfigDoc(value = "Base radius of the stasis bubble in blocks.", impact = "Higher values affect a larger area within the hard radius limit.")
    double baseRadius = 7D;
    @ConfigDoc(value = "Extra bubble radius granted per adaptation level.", impact = "Higher values make leveling expand the bubble faster.")
    double radiusPerLevel = 1.5D;
    @ConfigDoc(value = "Base bubble lifetime in milliseconds.", impact = "Higher values keep the bubble active longer within the hard duration limit.")
    long baseDurationMillis = 6_000L;
    @ConfigDoc(value = "Extra bubble lifetime in milliseconds per adaptation level.", impact = "Higher values make leveling extend the bubble duration faster.")
    long durationPerLevelMillis = 1_500L;
    @ConfigDoc(value = "Cooldown between bubble deployments in milliseconds.", impact = "Higher values force longer waits between casts.")
    long cooldownMillis = 20_000L;
    @ConfigDoc(value = "Vertical offset of the bubble center above the caster.", impact = "Higher values raise the bubble center off the ground.")
    double centerYOffset = 1D;
    @ConfigDoc(value = "Slowness amplifier applied to mobs inside the bubble.", impact = "Higher values slow trapped mobs more severely within the supported effect range.")
    int slownessAmplifier = 5;
    @ConfigDoc(value = "Jump suppression amplifier applied to mobs inside the bubble as a jump_strength reduction scaling linearly from 0 (none) to -6 (full lock); positive values apply no modifier.", impact = "More negative values suppress jumping more strongly; -6 or below locks jumping entirely.")
    int jumpLockAmplifier = -6;
    @ConfigDoc(value = "Duration in ticks of each refreshed stasis pulse.", impact = "The runtime preserves enough buffering to cover the bounded pulse scheduler delay.")
    int effectRefreshTicks = 20;
    @ConfigDoc(value = "Milliseconds between bubble scans.", impact = "Lower values refresh effects sooner within the supported pulse range.")
    long pulseIntervalMillis = 250L;
    @ConfigDoc(value = "Removes frozen projectiles when the bubble expires instead of restoring their motion.", impact = "True deletes trapped projectiles; false releases their buffered motion.")
    boolean removeProjectilesOnExpire = false;
    @ConfigDoc(value = "Number of outline particles requested per visual refresh.", impact = "Higher values make the edge denser within per-bubble and global FX limits.")
    int outlineParticleCount = 10;
    @ConfigDoc(value = "Milliseconds between bubble outline refreshes.", impact = "Lower values redraw the outline more often within the global FX limit.")
    long outlineRefreshMillis = 400L;
    @ConfigDoc(value = "Extra damage enemies inside the bubble take from every source, as a fraction; overlapping fields do not stack.", impact = "0.25 means +25%; 0 turns it off.")
    double damageTakenBonus = 0.25D;
    @ConfigDoc(value = "Extra damage a projectile deals to an enemy of the caster once it has been inside the bubble, as a fraction; applies to its first hit.", impact = "0.25 means +25%; 0 turns it off.")
    double projectileDamageBonus = 0.25D;
    @ConfigDoc(value = "Ticks enemies keep the damage taken bonus after the bubble ends or they leave it.", impact = "Higher values leave a longer window to follow up.")
    int lingerTicks = 30;
    @ConfigDoc(value = "XP granted when an admitted bubble is deployed.", impact = "Higher values grant more skill XP per cast.")
    double xpOnCast = 22D;
    @ConfigDoc(value = "Extra XP granted per adaptation level on an admitted cast.", impact = "Higher values scale cast XP faster.")
    double xpPerLevel = 3D;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }
}

final class StasisBubbleCoordinator {
  private final int activeLimit;
  private final int ownerLimit;
  private final Map<UUID, Slot> slots = new HashMap<>();
  private final Map<UUID, Set<UUID>> ownerSlots = new HashMap<>();
  private final ArrayDeque<UUID> activeQueue = new ArrayDeque<>();
  private long nextGeneration;

  StasisBubbleCoordinator(int activeLimit, int ownerLimit) {
    if (activeLimit <= 0 || ownerLimit <= 0) {
      throw new IllegalArgumentException("Stasis bubble limits must be positive");
    }
    this.activeLimit = activeLimit;
    this.ownerLimit = ownerLimit;
  }

  synchronized long reserve(UUID ownerId, UUID bubbleId) {
    if (slots.size() >= activeLimit || slots.containsKey(bubbleId)) {
      return -1L;
    }
    Set<UUID> owned = ownerSlots.computeIfAbsent(ownerId, ignored -> new HashSet<>());
    if (owned.size() >= ownerLimit) {
      return -1L;
    }
    long generation = ++nextGeneration;
    slots.put(bubbleId, new Slot(ownerId, generation));
    owned.add(bubbleId);
    return generation;
  }

  synchronized boolean activate(UUID bubbleId, long generation) {
    Slot slot = slots.get(bubbleId);
    if (slot == null || slot.generation != generation || slot.active) {
      return false;
    }
    slot.active = true;
    activeQueue.addLast(bubbleId);
    return true;
  }

  synchronized List<Lease> take(int limit) {
    int count = Math.min(Math.max(0, limit), activeQueue.size());
    if (count == 0) {
      return List.of();
    }
    List<Lease> leases = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      UUID bubbleId = activeQueue.removeFirst();
      Slot slot = slots.get(bubbleId);
      if (slot == null || !slot.active) {
        continue;
      }
      activeQueue.addLast(bubbleId);
      leases.add(new Lease(bubbleId, slot.generation));
    }
    return leases;
  }

  synchronized boolean remove(UUID bubbleId, long generation) {
    Slot slot = slots.get(bubbleId);
    if (slot == null || slot.generation != generation) {
      return false;
    }
    removeSlot(bubbleId, slot);
    return true;
  }

  synchronized List<Lease> removeOwner(UUID ownerId) {
    Set<UUID> owned = ownerSlots.remove(ownerId);
    if (owned == null || owned.isEmpty()) {
      return List.of();
    }
    List<Lease> removed = new ArrayList<>(owned.size());
    for (UUID bubbleId : owned) {
      Slot slot = slots.remove(bubbleId);
      if (slot != null) {
        activeQueue.remove(bubbleId);
        removed.add(new Lease(bubbleId, slot.generation));
      }
    }
    return removed;
  }

  synchronized boolean isCurrent(UUID bubbleId, long generation) {
    Slot slot = slots.get(bubbleId);
    return slot != null && slot.active && slot.generation == generation;
  }

  synchronized int activeCount() {
    return slots.size();
  }

  synchronized void clear() {
    slots.clear();
    ownerSlots.clear();
    activeQueue.clear();
  }

  private void removeSlot(UUID bubbleId, Slot slot) {
    slots.remove(bubbleId, slot);
    activeQueue.remove(bubbleId);
    Set<UUID> owned = ownerSlots.get(slot.ownerId);
    if (owned == null) {
      return;
    }
    owned.remove(bubbleId);
    if (owned.isEmpty()) {
      ownerSlots.remove(slot.ownerId, owned);
    }
  }

  record Lease(UUID bubbleId, long generation) {
  }

  private static final class Slot {
    private final UUID ownerId;
    private final long generation;
    private boolean active;

    private Slot(UUID ownerId, long generation) {
      this.ownerId = ownerId;
      this.generation = generation;
    }
  }
}

final class StasisCapacityGate {
  private final int limit;
  private final AtomicInteger count = new AtomicInteger();

  StasisCapacityGate(int limit) {
    if (limit <= 0) {
      throw new IllegalArgumentException("Stasis capacity must be positive");
    }
    this.limit = limit;
  }

  boolean tryAcquire() {
    int current = count.get();
    while (current < limit) {
      if (count.compareAndSet(current, current + 1)) {
        return true;
      }
      current = count.get();
    }
    return false;
  }

  void release() {
    int current = count.get();
    while (current > 0 && !count.compareAndSet(current, current - 1)) {
      current = count.get();
    }
  }

  int count() {
    return count.get();
  }

  void reset() {
    count.set(0);
  }
}

final class StasisWindowBudget {
  private final int inspectionLimit;
  private final int handoffLimit;
  private final int outlinePointLimit;
  private final int freezeFxLimit;
  private final int castFxLimit;
  private final int expiryFxLimit;
  private final long windowNanos;
  private final LongSupplier clock;
  private long window = Long.MIN_VALUE;
  private int inspections;
  private int handoffs;
  private int outlinePoints;
  private int freezeFx;
  private int castFx;
  private int expiryFx;

  StasisWindowBudget(int inspectionLimit, int handoffLimit, int outlinePointLimit,
                     int freezeFxLimit, int castFxLimit, int expiryFxLimit,
                     long windowNanos) {
    this(inspectionLimit, handoffLimit, outlinePointLimit, freezeFxLimit,
        castFxLimit, expiryFxLimit, windowNanos, System::nanoTime);
  }

  StasisWindowBudget(int inspectionLimit, int handoffLimit, int outlinePointLimit,
                     int freezeFxLimit, int castFxLimit, int expiryFxLimit,
                     long windowNanos, LongSupplier clock) {
    if (inspectionLimit <= 0 || handoffLimit <= 0 || outlinePointLimit <= 0
        || freezeFxLimit <= 0 || castFxLimit <= 0 || expiryFxLimit <= 0
        || windowNanos <= 0) {
      throw new IllegalArgumentException("Stasis work limits must be positive");
    }
    this.inspectionLimit = inspectionLimit;
    this.handoffLimit = handoffLimit;
    this.outlinePointLimit = outlinePointLimit;
    this.freezeFxLimit = freezeFxLimit;
    this.castFxLimit = castFxLimit;
    this.expiryFxLimit = expiryFxLimit;
    this.windowNanos = windowNanos;
    this.clock = clock;
  }

  synchronized boolean tryInspection() {
    rotate();
    if (inspections >= inspectionLimit) {
      return false;
    }
    inspections++;
    return true;
  }

  synchronized boolean tryEntityHandoff() {
    rotate();
    if (handoffs >= handoffLimit) {
      return false;
    }
    handoffs++;
    return true;
  }

  synchronized boolean tryOutlinePoint() {
    rotate();
    if (outlinePoints >= outlinePointLimit) {
      return false;
    }
    outlinePoints++;
    return true;
  }

  synchronized boolean tryFreezeFx() {
    rotate();
    if (freezeFx >= freezeFxLimit) {
      return false;
    }
    freezeFx++;
    return true;
  }

  synchronized boolean tryCastFx() {
    rotate();
    if (castFx >= castFxLimit) {
      return false;
    }
    castFx++;
    return true;
  }

  synchronized boolean tryExpiryFx() {
    rotate();
    if (expiryFx >= expiryFxLimit) {
      return false;
    }
    expiryFx++;
    return true;
  }

  private void rotate() {
    long currentWindow = Math.floorDiv(clock.getAsLong(), windowNanos);
    if (currentWindow == window) {
      return;
    }
    window = currentWindow;
    inspections = 0;
    handoffs = 0;
    outlinePoints = 0;
    freezeFx = 0;
    castFx = 0;
    expiryFx = 0;
  }
}
