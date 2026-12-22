package art.arcane.adapt.bukkit.platform.entity;

import art.arcane.adapt.bukkit.animation.ServerHealth;
import art.arcane.adapt.bukkit.motion.ServerMountMotion;
import art.arcane.adapt.bukkit.platform.BukkitConversions;
import art.arcane.adapt.bukkit.platform.BukkitNatives;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.bukkit.platform.BukkitResolve;
import art.arcane.adapt.bukkit.platform.BukkitText;
import art.arcane.adapt.bukkit.platform.InventoryBlocks;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.util.common.compat.PaperApi;
import art.arcane.adapt.util.common.compat.PaperCompat;
import art.arcane.volmlib.nativelib.player.PlayerClientAccess;
import art.arcane.volmlib.util.plugin.ComponentMessenger;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MainHand;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.scoreboard.Team;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Online player handle. One instance per UUID for the whole session; {@link #rebind} follows the
 * native player object if the server replaces it.
 */
public final class BukkitPlayerRef extends BukkitLivingRef implements PlayerRef {
  private static final long NO_MOVE = Long.MIN_VALUE;
  private static volatile Optional<PlayerClientAccess> clientAccess;
  private static volatile boolean attackSupported = true;
  private static volatile boolean riptideSupported = true;
  private final String name;
  private long moveTick = NO_MOVE;
  private double moveX;
  private double moveY;
  private double moveZ;

  public BukkitPlayerRef(Player player) {
    super(player);
    this.name = player.getName();
  }

  @Override
  public void syncHealthMetadata() {
    ServerHealth.sync(player());
  }

  public Player player() {
    return (Player) handle();
  }

  public void rebind(Player player) {
    super.rebind(player);
  }

  @Override
  public boolean isValid() {
    Player player = player();
    return player.isOnline() && player.isValid();
  }

  @Override
  public String name() {
    return name;
  }

  @Override
  public boolean isOnline() {
    return player().isOnline();
  }

  @Override
  public boolean isFakePlayer() {
    return !BukkitNatives.isServerPlayer(player());
  }

  /**
   * The step of the last move the server accepted, held through the world tick after the one it arrived in, the way a
   * mod server clears its known client movement once a client tick passes without one.
   */
  @Override
  public Vec3 movement() {
    if (moveTick == NO_MOVE) {
      return Vec3.ZERO;
    }
    long age = player().getWorld().getGameTime() - moveTick;
    return age >= 0L && age <= 1L ? new Vec3(moveX, moveY, moveZ) : Vec3.ZERO;
  }

  /** Takes an accepted move as this player's movement; a later move in the same tick replaces it. */
  public void recordMove(Location from, Location to) {
    World world = to.getWorld();
    if (world == null || world != from.getWorld()) {
      clearMovement();
      return;
    }
    moveX = to.getX() - from.getX();
    moveY = to.getY() - from.getY();
    moveZ = to.getZ() - from.getZ();
    moveTick = world.getGameTime();
  }

  public void clearMovement() {
    moveTick = NO_MOVE;
  }

  @Override
  public String locale() {
    return player().getLocale();
  }

  @Override
  public GameMode gameMode() {
    return BukkitConversions.gameMode(player().getGameMode());
  }

  @Override
  public void setGameMode(GameMode mode) {
    player().setGameMode(BukkitConversions.gameMode(mode));
  }

  @Override
  public boolean isSneaking() {
    return player().isSneaking();
  }

  @Override
  public boolean leftHanded() {
    return player().getMainHand() == MainHand.LEFT;
  }

  @Override
  public boolean isSprinting() {
    return player().isSprinting();
  }

  @Override
  public void setSprinting(boolean sprinting) {
    player().setSprinting(sprinting);
  }

  @Override
  public boolean isFlying() {
    return player().isFlying();
  }

  @Override
  public void setFlying(boolean flying) {
    player().setFlying(flying);
  }

  @Override
  public boolean allowFlight() {
    Player player = player();
    return player.getAllowFlight() && !BukkitFlightRequests.granted(player);
  }

  @Override
  public void setAllowFlight(boolean allow) {
    Player player = player();
    BukkitFlightRequests.release(player);
    player.setAllowFlight(allow);
  }

  @Override
  public boolean grantFlightRequests() {
    return BukkitFlightRequests.grant(player());
  }

  @Override
  public void revokeFlightRequests() {
    BukkitFlightRequests.revoke(player());
  }

  @Override
  public boolean flightRequestsGranted() {
    return BukkitFlightRequests.granted(player());
  }

  @Override
  public boolean isBlocking() {
    return player().isBlocking();
  }

  @Override
  public boolean isOnTeamWith(PlayerRef other) {
    Player owner = player();
    Team team = owner.getScoreboard().getEntryTeam(owner.getName());
    return team != null && team.hasEntry(other.name());
  }

  @Override
  public Pose pose() {
    return corePose(player().getPose());
  }

  @Override
  public boolean hasFixedPose() {
    return PaperCompat.hasFixedPose(player());
  }

  @Override
  public void setPose(Pose pose, boolean fixed) {
    PaperCompat.setPose(player(), bukkitPose(pose), fixed);
  }

  @Override
  public boolean sendVerticalMotion(double verticalVelocity) {
    return clientAccess().map((PlayerClientAccess access) -> access.sendVerticalMotion(player(), verticalVelocity)).orElse(false);
  }

  @Override
  public boolean sendMountMotion(EntityRef mount, Vec3 velocity) {
    if (!velocity.isFinite()) {
      return false;
    }
    try {
      return ServerMountMotion.send(player(), mount.entityId(), velocity.x(), velocity.y(), velocity.z());
    } catch (LinkageError unsupportedServer) {
      return false;
    }
  }

  @Override
  public boolean sendClimbableTagOverride(Id block) {
    Material suppressed = block == null ? null : BukkitResolve.material(block);
    if (block != null && suppressed == null) {
      return false;
    }
    return clientAccess().map((PlayerClientAccess access) -> access.createBlockTags().sendClimbingState(player(), suppressed))
        .orElse(false);
  }

  private static Pose corePose(org.bukkit.entity.Pose pose) {
    for (Pose candidate : Pose.values()) {
      if (candidate.name().equals(pose.name())) {
        return candidate;
      }
    }
    return Pose.STANDING;
  }

  private static org.bukkit.entity.Pose bukkitPose(Pose pose) {
    for (org.bukkit.entity.Pose candidate : org.bukkit.entity.Pose.values()) {
      if (candidate.name().equals(pose.name())) {
        return candidate;
      }
    }
    return org.bukkit.entity.Pose.STANDING;
  }

  private static Optional<PlayerClientAccess> clientAccess() {
    Optional<PlayerClientAccess> access = clientAccess;
    if (access == null) {
      access = BukkitNatives.find(PlayerClientAccess.class);
      clientAccess = access;
    }
    return access;
  }

  @Override
  public boolean isSleeping() {
    return player().isSleeping();
  }

  @Override
  public float walkSpeed() {
    return player().getWalkSpeed();
  }

  @Override
  public void setWalkSpeed(float speed) {
    player().setWalkSpeed(speed);
  }

  @Override
  public PlayerInventoryRef inventory() {
    return new BukkitPlayerInventoryRef(player().getInventory());
  }

  @Override
  public InventoryRef enderChest() {
    return new BukkitInventoryRef(player().getEnderChest());
  }

  @Override
  public void closeInventory() {
    player().closeInventory();
  }

  @Override
  public void updateInventory() {
    player().updateInventory();
  }

  @Override
  public boolean hasOpenContainer() {
    return player().getOpenInventory().getTopInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING;
  }

  @Override
  public boolean openStation(CraftingStation station, String title) {
    MenuType.Typed<?, ?> menu = switch (station) {
      case WORKBENCH -> MenuType.CRAFTING;
      case GRINDSTONE -> MenuType.GRINDSTONE;
      case ANVIL -> MenuType.ANVIL;
      case STONECUTTER -> MenuType.STONECUTTER;
      case CARTOGRAPHY -> MenuType.CARTOGRAPHY_TABLE;
      case LOOM -> MenuType.LOOM;
      default -> null;
    };
    if (menu == null) {
      return false;
    }
    Player player = player();
    InventoryView view = menu.create(player, title);
    player.openInventory(view);
    return player.getOpenInventory() == view;
  }

  @Override
  public EntityRef openMerchant() {
    if (!(player().getOpenInventory().getTopInventory() instanceof MerchantInventory merchant)) {
      return null;
    }
    if (merchant.getMerchant() instanceof Entity trader) {
      return BukkitRefs.entity(trader);
    }
    return PaperApi.holder(merchant) instanceof Entity holder ? BukkitRefs.entity(holder) : null;
  }

  @Override
  public InventoryRef openMenuInventory() {
    Inventory top = player().getOpenInventory().getTopInventory();
    return top.getType() == InventoryType.CRAFTING ? null : new BukkitInventoryRef(top);
  }

  @Override
  public Loc openMenuLocation() {
    Inventory top = player().getOpenInventory().getTopInventory();
    if (top.getType() == InventoryType.CRAFTING) {
      return null;
    }
    Location location = InventoryBlocks.location(top);
    return location == null ? null : BukkitRefs.loc(location);
  }

  @Override
  public int enchantmentSeed() {
    return player().getEnchantmentSeed();
  }

  @Override
  public void setEnchantmentSeed(int seed) {
    player().setEnchantmentSeed(seed);
  }

  @Override
  public Optional<BlockRef> openContainerBlock() {
    return Optional.ofNullable(InventoryBlocks.block(player().getOpenInventory().getTopInventory())).map(BukkitRefs::block);
  }

  @Override
  public int foodLevel() {
    return player().getFoodLevel();
  }

  @Override
  public void setFoodLevel(int level) {
    player().setFoodLevel(level);
  }

  @Override
  public float saturation() {
    return player().getSaturation();
  }

  @Override
  public void setSaturation(float saturation) {
    player().setSaturation(saturation);
  }

  @Override
  public float exhaustion() {
    return player().getExhaustion();
  }

  @Override
  public void setExhaustion(float exhaustion) {
    player().setExhaustion(exhaustion);
  }

  @Override
  public int level() {
    return player().getLevel();
  }

  @Override
  public void setLevel(int level) {
    player().setLevel(level);
  }

  @Override
  public float expProgress() {
    return player().getExp();
  }

  @Override
  public void setExpProgress(float progress) {
    player().setExp(Math.max(0.0F, Math.min(1.0F, progress)));
  }

  @Override
  public int totalExperience() {
    return player().getTotalExperience();
  }

  @Override
  public void giveExp(int amount) {
    player().giveExp(amount);
  }

  @Override
  public void giveExpLevels(int levels) {
    player().giveExpLevels(levels);
  }

  @Override
  public void sendExperienceChange(float progress, int level) {
    player().sendExperienceChange(progress, level);
  }

  @Override
  public void setCompassTarget(Loc target) {
    player().setCompassTarget(BukkitRefs.location(target));
  }

  @Override
  public void saveData() {
    player().saveData();
  }

  @Override
  public boolean hasCooldown(Id item) {
    return cooldownTicks(item) > 0;
  }

  @Override
  public int cooldownTicks(Id item) {
    return item == null ? 0 : BukkitPlayerVersion.cooldownTicks(player(), item);
  }

  @Override
  public void setCooldown(Id item, int ticks) {
    if (item != null) {
      BukkitPlayerVersion.setCooldown(player(), item, Math.max(0, ticks));
    }
  }

  @Override
  public boolean hasPermission(String node) {
    return player().hasPermission(node);
  }

  @Override
  public boolean isOp() {
    return player().isOp();
  }

  @Override
  public void sendMessage(String markup) {
    ComponentMessenger.sendMarkup(player(), markup);
  }

  @Override
  public void sendActionBar(String markup) {
    if (PaperApi.isPaper()) {
      PaperApi.sendActionBar(player(), BukkitText.component(markup));
    } else {
      ComponentMessenger.sendActionBarMarkup(player(), markup);
    }
  }

  @Override
  public void sendTitle(String titleMarkup, String subtitleMarkup, int fadeInTicks, int stayTicks, int fadeOutTicks) {
    ComponentMessenger.showTitleMarkup(player(), titleMarkup == null ? "" : titleMarkup,
        subtitleMarkup == null ? "" : subtitleMarkup, ticks(fadeInTicks), ticks(stayTicks), ticks(fadeOutTicks));
  }

  @Override
  public void playSound(Loc at, Id sound, SoundCategory category, float volume, float pitch) {
    Location location = at == null ? player().getLocation() : BukkitRefs.location(at);
    if (location == null || sound == null) {
      return;
    }
    org.bukkit.Sound resolved = BukkitResolve.sound(sound);
    if (resolved != null) {
      player().playSound(location, resolved, BukkitConversions.category(category), volume, pitch);
    } else {
      player().playSound(location, sound.toString(), BukkitConversions.category(category), volume, pitch);
    }
  }

  @Override
  public Loc respawnLocation() {
    Location respawn = BukkitPlayerVersion.respawnLocation(player());
    if (respawn != null) {
      return BukkitRefs.loc(respawn);
    }
    List<World> worlds = Bukkit.getWorlds();
    return worlds.isEmpty() ? null : BukkitRefs.loc(worlds.getFirst().getSpawnLocation());
  }

  @Override
  public Loc bedSpawnLocation() {
    Location respawn = BukkitPlayerVersion.respawnLocation(player());
    return respawn == null ? null : BukkitRefs.loc(respawn);
  }

  @Override
  public EntityRef spectatorTarget() {
    Entity target = player().getSpectatorTarget();
    return target == null ? null : BukkitRefs.entity(target);
  }

  @Override
  public void setSpectatorTarget(EntityRef target) {
    Player player = player();
    if (player.getGameMode() != org.bukkit.GameMode.SPECTATOR) {
      return;
    }
    player.setSpectatorTarget(target == null ? null : BukkitRefs.entity(target));
  }

  private static Duration ticks(int ticks) {
    return Duration.ofMillis(Math.max(0L, ticks) * 50L);
  }

  @Override
  public InventoryRef openBlockInventory(BlockRef block, String title) {
    Block target = BukkitRefs.block(block);
    if (target.getType() == Material.ENCHANTING_TABLE) {
      return titled(player().openEnchanting(target.getLocation(), true), title);
    }
    if (!(target.getState() instanceof InventoryHolder holder)) {
      return null;
    }
    return titled(player().openInventory(holder.getInventory()), title);
  }

  @Override
  public InventoryRef openEnderChest(String title) {
    Player player = player();
    return titled(player.openInventory(player.getEnderChest()), title);
  }

  /** The opened view's top inventory once the view is shown under {@code title}; null when nothing opened. */
  private static InventoryRef titled(InventoryView view, String title) {
    if (view == null) {
      return null;
    }
    view.setTitle(title);
    return topInventory(view);
  }

  @Override
  public ProjectileRef launchProjectile(Id type, Consumer<ProjectileRef> beforeSpawn) {
    EntityType entityType = BukkitRefs.entityType(type);
    Class<? extends Entity> entityClass = entityType == null ? null : entityType.getEntityClass();
    if (entityClass == null || !Projectile.class.isAssignableFrom(entityClass)) {
      return null;
    }
    Projectile projectile = PaperApi.launchProjectile(player(), entityClass.asSubclass(Projectile.class),
        (Projectile launched) -> beforeSpawn.accept(BukkitRefs.projectile(launched)));
    return BukkitRefs.projectile(projectile);
  }

  private static InventoryRef topInventory(InventoryView view) {
    return view == null ? null : new BukkitInventoryRef(view.getTopInventory());
  }

  @Override
  public float attackStrength() {
    return player().getAttackCooldown();
  }

  /** Bukkit can only empty the server charge, never set it, so this always refuses. */
  @Override
  public boolean setAttackStrength(float charge) {
    return false;
  }

  @Override
  public boolean attack(EntityRef target) {
    Entity entity = target == null ? null : BukkitRefs.entity(target);
    if (entity == null || !entity.isValid() || !attackSupported) {
      return false;
    }
    try {
      player().attack(entity);
      return true;
    } catch (NoSuchMethodError absent) {
      attackSupported = false;
      return false;
    }
  }

  @Override
  public boolean startRiptide(int ticks, float damage, ItemRef trident) {
    if (!riptideSupported || ticks <= 0) {
      return false;
    }
    ItemStack weapon = trident == null ? player().getInventory().getItemInMainHand() : BukkitRefs.item(trident);
    try {
      player().startRiptideAttack(ticks, damage, weapon);
      return true;
    } catch (NoSuchMethodError absent) {
      riptideSupported = false;
      return false;
    }
  }

  @Override
  public int pingMillis() {
    return Math.max(0, player().getPing());
  }

  @Override
  public int minedCount(Id block) {
    Material material = block == null ? null : BukkitRefs.material(block);
    if (material == null || !material.isBlock()) {
      return 0;
    }
    return player().getStatistic(Statistic.MINE_BLOCK, material);
  }
}
