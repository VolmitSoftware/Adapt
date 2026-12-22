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

package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.input.BindingRoute;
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
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerGameModeChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.api.world.BlockTagSet;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;

public class AgilityVault extends SimpleAdaptation<AgilityVault.Config> {
  public static final Id ID = Id.adapt("agility/vault");
  public static final PlayerPreference<Trigger> TRIGGER = PlayerPreference.of("trigger", Trigger.class, Trigger.ANY, List.of(
          new PlayerPreference.Choice<>(Trigger.ANY, Text.key("adapt.agilityvault.preferences.preference_trigger_any"), Id.minecraft("feather"), 1),
          new PlayerPreference.Choice<>(Trigger.SPRINT, Text.key("adapt.agilityvault.preferences.preference_trigger_sprint"), Id.minecraft("sugar"), 1),
          new PlayerPreference.Choice<>(Trigger.SNEAK, Text.key("adapt.agilityvault.preferences.preference_trigger_sneak"), Id.minecraft("leather_boots"), 1))).labelled(Text.key("adapt.agilityvault.preferences.preference_trigger"));

  private static final String SLOT_VAULT = "vault";
  private static final int VAULT_LEVELS = 1;
  private static final long RECONCILE_INTERVAL_MILLIS = 1000L;
  private static final double MINIMUM_VAULT_HEIGHT = 1.65D;
  private static final double MINIMUM_DIRECTION_SQUARED = 1.0E-6D;
  private static final double FENCE_PROBE_START = 0.35D;
  private static final double FENCE_PROBE_STEP = 0.20D;
  private static final double FENCE_PROBE_LIMIT = 1.60D;
  private static final double LEG_PROBE = 0.5D;
  /** Collision top of a fence, wall or gate above its block. */
  private static final double RAIL_COLLISION = 1.5D;
  /** Drawn top of a fence, wall or gate above its block, where the hand lands. */
  private static final double RAIL_TOP = 1.0D;
  private static final double RAIL_INSET = 0.3D;
  private static final double CLEAR_MARGIN = 0.05D;
  static final int MAX_PLANT_DELAY = 12;
  private static final BlockTagSet FENCES = new BlockTagSet(Id.minecraft("fences"));
  private static final BlockTagSet WALLS = new BlockTagSet(Id.minecraft("walls"));
  private static final BlockTagSet FENCE_GATES = new BlockTagSet(Id.minecraft("fence_gates"));

  private final Map<UUID, Double> armedBonuses = playerState();
  private static final List<Consumer<PlayerRef>> VAULT_WATCHERS = new CopyOnWriteArrayList<>();
  private static final double LEDGE_REACH = 1.7D;
  private static final double LEDGE_HEIGHT = 1.6D;
  private static final double MANTLE_MARGIN = 0.3D;
  private static final double MAX_MANTLE_SPEED = 0.6D;

  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_VAULT);

  public AgilityVault() {
    super(ID);
    needs(PlatformNeed.attribute(Attributes.JUMP_STRENGTH));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("oak_fence"));
    setInterval(RECONCILE_INTERVAL_MILLIS);
    pulseOwners(this::getInterval, () -> !armedBonuses.isEmpty(), this::requiresOwnerMaintenance,
        this::reconcilePlayer);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("oak_fence"))
        .key("challenge_agility_vault_250")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("nether_brick_fence"))
            .key("challenge_agility_vault_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_agility_vault_250", "agility.vault.vaults", 250, 300);
    registerMilestone("challenge_agility_vault_2500", "agility.vault.vaults", 2500, 1200);
    kernel.onAct(ID, this::vaulted);
    pulseOwners(() -> 1000L, kernel::hasGrants, (UUID id) -> MotionGrant.live(), this::grantKernel);
  }

  private void grantKernel(PlayerRef p) {
    kernel.sync(p, ID, new MotionTuning(getActiveLevel(p), Map.of(
        "fenceLift", AgilityHighJump.launchVelocity(vaultHeight(getConfig().jumpHeight)),
        "ledgeLift", AgilityHighJump.launchVelocity(1.2D))));
  }

  private void vaulted(PlayerRef p, MotionResult result) {
    if (getActiveLevel(p) > 0) {
      addStat(p, "agility.vault.vaults", 1);
      SkillAgility.flow(this, p, "vault");
      announceVault(p);
    }
  }

  /** Ends any cooldown the player's predicted Vault carries; Vault itself holds none on the server. */
  public void clearCooldown(UUID player) {
    PlayerRef p = AdaptApi.platform().host().player(player);
    if (p != null && kernel.granted(player)) {
      kernel.charge(p, kernel.state(p).charges(), 0);
    }
  }

  /** Called as a vault launches, on the kernel and the server path. */
  public static Subscription onVault(Consumer<PlayerRef> watcher) {
    VAULT_WATCHERS.add(watcher);
    return () -> VAULT_WATCHERS.remove(watcher);
  }

  private static void announceVault(PlayerRef p) {
    for (Consumer<PlayerRef> watcher : VAULT_WATCHERS) {
      watcher.accept(p);
    }
  }

  /** The up-and-forward launch that lands the player on {@code ledgeTop}, as Vault's corrected jump aims it. */
  public static Vec3 mantleVelocity(PlayerRef player, Loc ledgeTop) {
    Loc feet = player.location();
    double rise = Math.max(0D, ledgeTop.y() - feet.y()) + MANTLE_MARGIN;
    double up = AgilityJumpPhysics.strengthForHeight(rise);
    Vec3 flat = new Vec3(ledgeTop.x() - feet.x(), 0D, ledgeTop.z() - feet.z());
    double distance = flat.length();
    if (distance <= 1.0E-4D) {
      return new Vec3(0D, up, 0D);
    }
    double ticks = Math.max(1D, up / 0.08D);
    double forward = Math.min(MAX_MANTLE_SPEED, distance * 0.09D / (1D - Math.pow(0.91D, ticks)));
    Vec3 along = flat.multiply(forward / distance);
    return new Vec3(along.x(), up, along.z());
  }

  /**
   * Vaults the player onto {@code ledge} with Vault's reach and headroom checks, client-applied where kernels run;
   * false when the player has no Vault, is not eligible or the ledge is out of reach or roofed.
   */
  public boolean vaultOnto(PlayerRef player, BlockRef ledge) {
    if (getActiveLevel(player) <= 0 || !isVaultEligible(player) || ledge.isPassable()) {
      return false;
    }
    Loc feet = player.location();
    double rise = (ledge.y() + 1D) - feet.y();
    double dx = (ledge.x() + 0.5D) - feet.x();
    double dz = (ledge.z() + 0.5D) - feet.z();
    if (rise < 0D || rise > LEDGE_HEIGHT || (dx * dx) + (dz * dz) > LEDGE_REACH * LEDGE_REACH
        || !ledge.relative(0, 1, 0).isPassable() || !ledge.relative(0, 2, 0).isPassable()) {
      return false;
    }
    Loc top = new Loc(feet.world(), ledge.x() + 0.5D, ledge.y() + 1D, ledge.z() + 0.5D);
    MotionPush.velocity(player, mantleVelocity(player, top));
    player.setFallDistance(0F);
    addStat(player, "agility.vault.vaults", 1);
    SkillAgility.flow(this, player, "vault");
    announceVault(player);
    return true;
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return BindingRoute.preferences(List.of(CommonPreferences.ENABLED, TRIGGER), TRIGGER);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    clearArmedState(player.player());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(vaultHeight(getConfig().jumpHeight), 2), 1);
  }

  @Override
  public void unregister() {
    armedBonuses.clear();
    kernel.clear(ID);
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (e.to() == null || MotionGrant.live()) {
      return;
    }

    PlayerRef p = e.player();
    if (!p.isOnGround() || !isVaultEligible(p)) {
      if (!armedBonuses.isEmpty()) {
        withPlayerThread(p, e, () -> disarm(p));
      }
      return;
    }

    Loc target = e.to();
    Vec3 direction = horizontalDirection(target.position().subtract(e.from().position()), target.direction());
    withPlayerThread(p, e, () -> refreshPreArm(p, target, direction));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef p = e.player();
    if (MotionGrant.live() || !hasActiveAdaptation(p)) {
      return;
    }

    Loc origin = e.from();
    Vec3 moved = e.to().position().subtract(origin.position());
    Vec3 direction = horizontalDirection(moved, origin.direction());
    double pace = moved.isFinite() ? moved.withY(0D).length() : 0D;
    withPlayerThread(p, e, () -> attemptVault(p, origin, direction, pace));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    withPlayerThread(e.player(), e, () -> clearArmedState(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerGameModeChangeEvent e) {
    clearArmedState(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    clearArmedState(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    clearArmedState(e.player());
  }

  @Handle
  public void on(ResourcesReloadedEvent e) {
    FENCES.invalidate();
    WALLS.invalidate();
    FENCE_GATES.invalidate();
  }

  static Vec3 horizontalDirection(Vec3 movement, Vec3 facing) {
    Vec3 direction = movement == null ? Vec3.ZERO : movement.withY(0D);
    if (!direction.isFinite() || direction.lengthSquared() < MINIMUM_DIRECTION_SQUARED) {
      direction = facing == null ? Vec3.ZERO : facing.withY(0D);
    }
    if (!direction.isFinite() || direction.lengthSquared() < MINIMUM_DIRECTION_SQUARED) {
      return Vec3.ZERO;
    }
    return direction.normalize();
  }

  static double vaultHeight(double configuredHeight) {
    if (!Double.isFinite(configuredHeight)) {
      return MINIMUM_VAULT_HEIGHT;
    }
    return Math.max(MINIMUM_VAULT_HEIGHT, configuredHeight);
  }

  static boolean shouldPreArm(int level, boolean eligible, boolean grounded, boolean fenceAhead) {
    return level > 0 && eligible && grounded && fenceAhead;
  }

  static double correctedVerticalVelocity(double existingVelocity, double risenHeight, double targetHeight) {
    double safeExisting = Double.isFinite(existingVelocity) ? existingVelocity : 0D;
    double safeRise = Double.isFinite(risenHeight) ? Math.max(0D, risenHeight) : 0D;
    double remainingHeight = Math.max(0D, vaultHeight(targetHeight) - safeRise);
    return Math.max(safeExisting, AgilityJumpPhysics.strengthForHeight(remainingHeight));
  }

  static Vec3 correctedVelocity(Vec3 existingVelocity, double risenHeight, double targetHeight) {
    Vec3 corrected = existingVelocity == null ? Vec3.ZERO : existingVelocity;
    return corrected.withY(correctedVerticalVelocity(corrected.y(), risenHeight, targetHeight));
  }

  static Vec3 synchronizeCorrectedVelocity(PlayerRef player, Vec3 existingVelocity, double risenHeight, double targetHeight) {
    Vec3 corrected = correctedVelocity(existingVelocity, risenHeight, targetHeight);
    player.setVelocity(corrected);
    return corrected;
  }

  /**
   * The level part of whichever is faster: the server velocity, which holds pushes other abilities gave, or the
   * movement the client last reported, which alone holds the player's own running.
   */
  static Vec3 carriedHorizontal(Vec3 serverVelocity, Vec3 clientMovement) {
    Vec3 server = serverVelocity == null || !serverVelocity.isFinite() ? Vec3.ZERO : serverVelocity.withY(0D);
    Vec3 client = clientMovement == null || !clientMovement.isFinite() ? Vec3.ZERO : clientMovement.withY(0D);
    return client.lengthSquared() > server.lengthSquared() ? client : server;
  }

  /**
   * Ticks after the lift at which the feet, {@code risenHeight} up and rising at {@code verticalVelocity}, first clear
   * {@code clearance}; the apex tick when they never do.
   */
  static int plantDelay(double risenHeight, double verticalVelocity, double clearance) {
    double rise = risenHeight;
    double velocity = verticalVelocity;
    for (int tick = 1; tick <= MAX_PLANT_DELAY; tick++) {
      rise += velocity;
      velocity = AgilityJumpPhysics.nextVerticalVelocity(velocity);
      if (rise >= clearance || velocity <= 0D) {
        return tick;
      }
    }
    return MAX_PLANT_DELAY;
  }

  /** Where the hand lands on {@code rail}: its drawn top, under the player's line and inside the post. */
  static Vec3 railContact(BlockRef rail, Loc player) {
    double x = Math.max(rail.x() + RAIL_INSET, Math.min(rail.x() + 1D - RAIL_INSET, player.x()));
    double z = Math.max(rail.z() + RAIL_INSET, Math.min(rail.z() + 1D - RAIL_INSET, player.z()));
    return new Vec3(x, rail.y() + RAIL_TOP, z);
  }

  private void refreshPreArm(PlayerRef p, Loc origin, Vec3 direction) {
    boolean grounded = p.isOnGround();
    boolean eligible = grounded && isVaultEligible(p);
    int level = eligible ? resolvePreArmLevel(p) : 0;
    BlockRef fence = level > 0 && direction.lengthSquared() >= MINIMUM_DIRECTION_SQUARED
        ? findObstacle(p, origin, direction)
        : null;
    if (!shouldPreArm(level, eligible, grounded, fence != null)) {
      disarm(p);
      return;
    }
    arm(p);
  }

  private int resolvePreArmLevel(PlayerRef p) {
    return getActiveLevel(p);
  }

  private void attemptVault(PlayerRef p, Loc origin, Vec3 direction, double pace) {
    if (getActiveLevel(p) <= 0 || !isVaultEligible(p)) {
      disarm(p);
      return;
    }

    BlockRef fence = findObstacle(p, origin, direction);
    if (fence == null) {
      disarm(p);
      return;
    }

    arm(p);
    double originY = origin.y();
    WorldRef originWorld = origin.world();
    if (!AdaptApi.scheduler().runEntity(p, () -> finishVaultJump(p, originWorld, originY, fence, direction, pace), 1)) {
      disarm(p);
    }

    addStat(p, "agility.vault.vaults", 1);
    SkillAgility.flow(this, p, "vault");
    announceVault(p);
  }

  private void arm(PlayerRef p) {
    double bonus = AgilityJumpPhysics.bonusForHeight(vaultHeight(getConfig().jumpHeight));
    Double armedBonus = armedBonuses.get(p.uuid());
    if (armedBonus != null && Double.compare(armedBonus, bonus) == 0) {
      return;
    }

    AdaptAttributeService.get().apply(p, getId().toString(), SLOT_VAULT, Attributes.JUMP_STRENGTH,
        bonus, AttributeOperation.ADD_VALUE);
    armedBonuses.put(p.uuid(), bonus);
  }

  private void disarm(PlayerRef p) {
    if (armedBonuses.remove(p.uuid()) == null) {
      return;
    }
    AdaptAttributeService.get().remove(p, getId().toString(), SLOT_VAULT, Attributes.JUMP_STRENGTH);
  }

  private void clearArmedState(PlayerRef p) {
    armedBonuses.remove(p.uuid());
    AdaptAttributeService.get().remove(p, getId().toString(), SLOT_VAULT, Attributes.JUMP_STRENGTH);
  }

  private void finishVaultJump(PlayerRef p, WorldRef originWorld, double originY, BlockRef fence, Vec3 direction,
                               double pace) {
    disarm(p);
    if (!stillVaulting(p, originWorld)) {
      return;
    }

    double rise = p.location().y() - originY;
    Vec3 server = p.velocity();
    Vec3 lift = synchronizeCorrectedVelocity(p, carriedHorizontal(server, p.movement()).withY(server.y()), rise,
        getConfig().jumpHeight);
    double clearance = fence.y() + RAIL_COLLISION + CLEAR_MARGIN - originY;
    int delay = plantDelay(rise, lift.y(), clearance);
    double planted = lift.y();
    for (int tick = 0; tick < delay; tick++) {
      planted = AgilityJumpPhysics.nextVerticalVelocity(planted);
    }
    double fall = planted;
    AdaptApi.scheduler().runEntity(p, () -> plant(p, originWorld, fence, direction, pace, fall), delay);
  }

  /** The hand lands on the rail and throws the player over it at no less than their running pace. */
  private void plant(PlayerRef p, WorldRef originWorld, BlockRef fence, Vec3 direction, double pace, double fall) {
    if (!stillVaulting(p, originWorld)) {
      return;
    }
    double speed = Math.max(Math.max(pace, carriedHorizontal(p.velocity(), p.movement()).length()),
        getConfig().plantSpeed);
    p.setVelocity(direction.multiply(speed).withY(fall));
    p.setFallDistance(0F);
    plantFx(p, fence, direction);
  }

  private boolean stillVaulting(PlayerRef p, WorldRef originWorld) {
    return isRuntimeRegistered() && p.isOnline() && p.isValid() && !p.isDead() && !p.isOnGround()
        && p.world().uid().equals(originWorld.uid()) && getActiveLevel(p) > 0 && isVaultEligible(p);
  }

  private void plantFx(PlayerRef p, BlockRef fence, Vec3 direction) {
    Loc feet = p.location();
    Vec3 rail = railContact(fence, feet);
    FxCue cue = new FxCue(AgilityMotionIds.CUE_VAULT, FxArgs.builder().vector("direction", direction)
        .vector("rail", rail).id("block", fence.type()).build());
    Fx.cue(this, p, cue, FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(fence.state()), 4, rail.x() - feet.x(), rail.y() - feet.y(),
            rail.z() - feet.z(), 0.12D, 0.04D)
        .sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.6F, 1.25F));
  }

  private boolean requiresOwnerMaintenance(UUID playerId) {
    return armedBonuses.containsKey(playerId) || ownerLevel(playerId) > 0;
  }

  private void reconcilePlayer(PlayerRef p) {
    if (MotionGrant.live()) {
      disarm(p);
      return;
    }
    Loc origin = p.location();
    refreshPreArm(p, origin, horizontalDirection(null, origin.direction()));
  }

  static BlockRef findFence(Loc origin, Vec3 direction) {
    return findFence(origin, direction, FENCES::contains);
  }

  /** A fence ahead, or for a masterworked player also a wall or fence gate. */
  private BlockRef findObstacle(PlayerRef p, Loc origin, Vec3 direction) {
    if (!masterworked(p)) {
      return findFence(origin, direction);
    }
    return findFence(origin, direction,
        (Id type) -> FENCES.contains(type) || WALLS.contains(type) || FENCE_GATES.contains(type));
  }

  static BlockRef findFence(Loc origin, Vec3 direction, Predicate<Id> fencePredicate) {
    WorldRef world = origin.world();
    // The legs' row, not floor(feet): feet on a path, farmland or slab sit inside the floor block's own row.
    int legs = (int) Math.floor(origin.y() + LEG_PROBE);
    for (double distance = FENCE_PROBE_START; distance <= FENCE_PROBE_LIMIT; distance += FENCE_PROBE_STEP) {
      BlockRef block = world.blockAt(
          (int) Math.floor(origin.x() + (direction.x() * distance)),
          legs,
          (int) Math.floor(origin.z() + (direction.z() * distance)));
      if (fencePredicate.test(block.type())) {
        return block;
      }
      if (!block.isPassable()) {
        return null;
      }
    }
    return null;
  }

  private boolean isVaultEligible(PlayerRef p) {
    if ((preference(p, TRIGGER) == Trigger.SPRINT && !p.isSprinting())
        || (preference(p, TRIGGER) == Trigger.SNEAK && !p.isSneaking())) {
      return false;
    }
    GameMode mode = p.gameMode();
    if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) {
      return false;
    }

    return p.isOnline()
        && !p.isDead()
        && !p.isSwimming()
        && !p.isFlying()
        && !p.isGliding()
        && !p.isClimbing()
        && p.vehicle() == null;
  }

  @ConfigDescription("Jump toward a fence to clear it.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Jump apex in blocks when clearing a fence.", impact = "Higher values clear fences with more vertical margin.")
    double jumpHeight = 1.75D;
    @ConfigDoc(value = "Least level speed in blocks per tick the hand plant throws you over the rail; a faster runner keeps their own speed.", impact = "Higher values carry a walking vault further past the fence.")
    double plantSpeed = 0.32D;

    public Config() {
      baseCost = 1;
      costFactor = 1;
      maxLevel = VAULT_LEVELS;
      initialCost = 1;
    }
  }

  public enum Trigger { ANY, SPRINT, SNEAK }
}
