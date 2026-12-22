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

package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemArt;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockChange;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockFadeEvent;
import art.arcane.adapt.platform.event.block.BlockFertilizeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.block.StructureGrowEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class ArchitectElevator extends SimpleAdaptation<ArchitectElevator.Config> {
  private static final Rgb LIFT_PURPLE = new Rgb(150, 90, 220);
  public static final Id ID = Id.adapt("architect/elevator");
  public static final PlayerPreference<CommonPreferences.Toggle> ASCENT = CommonPreferences.toggle("ascent", Text.key("adapt.architectelevator.preferences.preference_ascent"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> DESCENT = CommonPreferences.toggle("descent", Text.key("adapt.architectelevator.preferences.preference_descent"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK_ASCENT = CommonPreferences.toggle("sneak-ascent", Text.key("adapt.architectelevator.preferences.preference_sneak_ascent"), CommonPreferences.Toggle.OFF);

  private static final int ELEVATOR_LEVELS = 1;
  private static final Id NOTE_BLOCK = Id.minecraft("note_block");
  private static final Id FIRE = Id.minecraft("fire");
  private static final DataKey<Byte> ELEVATOR_ITEM_KEY = DataKey.adapt("elevator", DataCodecs.BYTE);
  private static final DataKey<Integer> ELEVATOR_KEY = DataKey.adapt("elevator", DataCodecs.INT);
  private static final int RIDE_GRACE_TICKS = 4;
  private static final double ARRIVAL_SLACK = 0.5D;
  private static final DataKey<Integer> TARGET_DOWN = DataKey.adapt("target_down", DataCodecs.INT);
  private static final DataKey<Integer> TARGET_UP = DataKey.adapt("target_up", DataCodecs.INT);

  private static volatile ArchitectElevator active;

  private final Map<UUID, Boolean> players = playerState();
  private final Map<UUID, Boolean> riders = playerState();
  private final Map<Long, BrokenElevator> pendingBreaks = new ConcurrentHashMap<>();

  public ArchitectElevator() {
    super(ID);
    MotionLedger.onReset(this, (ArchitectElevator self, PlayerRef player) -> self.riders.remove(player.uuid()));
    registerConfiguration(ArchitectElevator.Config.class);
    setIcon(Id.minecraft("heavy_weighted_pressure_plate"));
    setInterval(988);

    registerGiveItem(Id.adapt("architect/elevator"), this::getElevatorItem);
    registerRecipe(RecipeSpec.shaped(Id.adapt("elevator"), List.of("XXX", "XYX", "XXX"), Map.of('X', new Ingredient.Tag(Id.minecraft("wool")), 'Y', Ingredient.of(Id.minecraft("ender_pearl"))), getElevatorItem()));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("white_wool"))
        .key("challenge_architect_elevator_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("white_wool"))
            .key("challenge_architect_elevator_penthouse")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_architect_elevator_100", "architect.elevator.trips", 100, 300);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, ASCENT, DESCENT, SNEAK_ASCENT);
  }


  @Override
  public void onPlayerPreferencesChanged(PlayerProfile profile) {
    riders.remove(profile.player().uuid());
  }

  /** The ride kernel carries the range it was granted with, so the next ride grants it again. */
  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    riders.remove(player.uuid());
  }

  private boolean sneakAscent(PlayerRef player) {
    return preference(player, SNEAK_ASCENT) == CommonPreferences.Toggle.ON;
  }

  @Override
  protected void onRuntimeActivated() {
    active = this;
  }

  @Override
  protected List<?> createCompanionListeners() {
    return List.of(new BlockGuard());
  }

  @Override
  public void unregister() {
    if (active == this) {
      active = null;
    }
    super.unregister();
  }

  public static boolean isElevator(BlockRef b) {
    return (NOTE_BLOCK.equals(b.type()) || ArchitectDeclarations.ELEVATOR.is(b))
        && b.hasData()
        && b.data().has(ELEVATOR_KEY);
  }

  /** A stack Adapt made as an elevator, or any stack of the registered elevator block, such as one from /give. */
  private static boolean isElevatorItem(ItemRef item) {
    return item.data().has(ELEVATOR_ITEM_KEY) || ArchitectDeclarations.ELEVATOR.id().equals(item.type());
  }

  private static boolean hasElevatorData(BlockRef b) {
    return b.hasData() && b.data().hasAny(ELEVATOR_KEY.id());
  }

  private static boolean hasEnoughSpace(PlayerRef player, int targetY) {
    Box box = player.boundingBox()
        .shift(0, -player.location().y(), 0)
        .shift(0, targetY, 0);

    double maxX = Math.ceil(box.maxX());
    double maxY = Math.ceil(box.maxY());
    double maxZ = Math.ceil(box.maxZ());
    WorldRef world = player.world();
    for (int x = (int) box.minX(); x <= maxX; x++) {
      for (int z = (int) box.minZ(); z <= maxZ; z++) {
        for (int y = (int) box.minY(); y <= maxY; y++) {
          BlockRef block = world.blockAt(x, y, z);
          if (block.isPassable() || block.isLiquid()) {
            continue;
          }
          for (Box shape : block.collisionBoxes()) {
            if (shape.overlaps(box)) {
              return false;
            }
          }
        }
      }
    }
    return true;
  }

  @Override
  public void addStats(int level, StatLines v) {

  }

  public ItemRef getElevatorItem() {
    ItemRef elevatorItem = ArchitectDeclarations.registered()
        ? AdaptApi.platform().host().items().create(ArchitectDeclarations.ELEVATOR.id(), 1)
        : ItemArt.modelledWithLook("architect-elevator", NOTE_BLOCK, "architect", "elevator", "item");
    elevatorItem.data().set(ELEVATOR_ITEM_KEY, (byte) 0);
    elevatorItem.setDisplayName(Text.key("adapt.items.elevator_block.name").resolve());
    elevatorItem.setLore(List.of(Text.key("adapt.items.elevator_block.usage1").resolve(),
        Text.key("adapt.items.elevator_block.usage2").resolve(),
        Text.key("adapt.items.elevator_block.usage3").resolve()));
    return elevatorItem;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerMoveEvent e) {
    if (e.to() == null) return;
    PlayerRef player = e.player();

    if (!players.isEmpty()) {
      UUID trackedId = player.uuid();
      if (players.containsKey(trackedId)) {
        if (player.isOnGround() || player.isFlying() || findElevator(player) == null)
          players.remove(trackedId);
        return;
      }
    }

    if (e.from().y() >= e.to().y() || player.isFlying() || player.velocity().y() <= 0)
      return;

    BlockRef block = findElevator(player);
    if (block == null) return;
    players.put(player.uuid(), Boolean.TRUE);
    handleElevatorMovement(block, player, false);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent event) {
    if (!event.isSneaking()) return;
    pressed(event.player(), true);
  }

  void pressed(PlayerRef player, boolean down) {
    if (player.vehicle() != null) return;
    BlockRef block = findElevator(player);
    if (block == null) return;
    handleElevatorMovement(block, player, down);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPlaceEvent event) {
    if (!isElevatorItem(event.itemInHand())) {
      return;
    }
    int maxDistance = getMaxDistance(event.player());
    if (maxDistance <= 0) {
      event.setCancelled(true);
      return;
    }

    link(event.block(), maxDistance);
  }

  /**
   * Turns {@code at} into an elevator for {@code player}, linked up and down the column as a placed one is: only an empty
   * or replaceable spot they may build in, and only while they have Elevator. Takes no item; false when refused.
   */
  public boolean placeElevator(PlayerRef player, BlockRef at) {
    int maxDistance = getMaxDistance(player);
    if (maxDistance <= 0 || !(at.isAir() || at.isReplaceable()) || !canBlockPlace(player, at.location())
        || !ProtectionProbes.attemptBlockPlaceProbe(player, at)) {
      return false;
    }
    at.setType(NOTE_BLOCK, false);
    XpProvenance.recordPlacement(at, player);
    link(at, maxDistance);
    return true;
  }

  private void link(BlockRef block, int maxDistance) {
    WorldRef world = block.world();
    DataHolder data = block.data();
    data.set(ELEVATOR_KEY, maxDistance);
    if (ArchitectDeclarations.registered()) {
      AdaptApi.scheduler().runAt(block.location(), () -> {
        if (NOTE_BLOCK.equals(block.type())) {
          ArchitectDeclarations.ELEVATOR.place(block, 0);
        }
      }, 1);
    }

    int lowerDist = Math.min(block.y() - world.minHeight(), maxDistance);
    for (int d = 1; d <= lowerDist; d++) {
      BlockRef lower = block.relative(BlockFace.DOWN, d);
      if (checkElevator(lower, TARGET_UP, d)) {
        data.set(TARGET_DOWN, d);
        break;
      }
    }

    int upperDist = upwardScanDistance(block.y(), world.maxHeight(), maxDistance);
    for (int d = 1; d <= upperDist; d++) {
      BlockRef upper = block.relative(BlockFace.UP, d);
      if (checkElevator(upper, TARGET_DOWN, d)) {
        data.set(TARGET_UP, d);
        break;
      }
    }
  }

  public int getMaxDistance(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level == 0) return 0;
    Config config = getConfig();
    int distance = config.baseDistance * (level * config.multiplier);
    return masterworked(player) ? Math.max(distance, config.masterworkDistance) : distance;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockExplodeEvent event) {
    event.blocks().removeIf(ArchitectElevator::isElevator);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityExplodeEvent event) {
    event.blocks().removeIf(ArchitectElevator::isElevator);
  }

  private static boolean touchesElevatorData(List<BlockRef> blocks) {
    for (BlockRef block : blocks) {
      if (hasElevatorData(block)) {
        return true;
      }
    }
    return false;
  }

  private static boolean touchesElevator(List<BlockChange> changes) {
    for (BlockChange change : changes) {
      if (hasElevatorData(change.block())) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void onBreaking(BlockBreakEvent event) {
    BlockRef block = event.block();
    if (!hasElevatorData(block)) {
      return;
    }
    DataHolder data = block.data();
    pendingBreaks.put(event.dispatchId(), new BrokenElevator(
        data.getOrDefault(TARGET_DOWN, 0), data.getOrDefault(TARGET_UP, 0)));
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent breakEvent) {
    BrokenElevator broken = pendingBreaks.remove(breakEvent.dispatchId());
    if (broken == null || breakEvent.isCancelled()) {
      return;
    }

    BlockRef block = breakEvent.block();
    WorldRef world = block.world();
    if (breakEvent.dropItems()) {
      breakEvent.setDropItems(false);
      world.dropItemNaturally(block.location().position(), getElevatorItem());
    }

    DataHolder data = block.data();
    data.remove(ELEVATOR_KEY);
    int y = block.y();
    int lowerY = broken.lowerY();
    int upperY = broken.upperY();
    data.remove(TARGET_DOWN);
    data.remove(TARGET_UP);

    if (!isWithinBuildHeight(y - lowerY, world.minHeight(), world.maxHeight()))
      lowerY = 0;

    if (!isWithinBuildHeight(y + upperY, world.minHeight(), world.maxHeight()))
      upperY = 0;

    if (lowerY != 0 && upperY != 0) {
      BlockRef lower = block.relative(BlockFace.DOWN, lowerY);
      BlockRef upper = block.relative(BlockFace.UP, upperY);

      boolean lowerElevator = isElevator(lower);
      boolean upperElevator = isElevator(upper);

      if (lowerElevator && upperElevator) {
        DataHolder lowerData = lower.data();
        DataHolder upperData = upper.data();

        int dist = upperY + lowerY;
        int lowerDist = lowerData.getOrDefault(ELEVATOR_KEY, 0);
        int upperDist = upperData.getOrDefault(ELEVATOR_KEY, 0);
        int maxDistance = Math.max(upperDist, lowerDist);

        if (dist <= maxDistance) {
          lowerData.set(TARGET_UP, dist);
          upperData.set(TARGET_DOWN, dist);
        } else {
          lowerData.remove(TARGET_UP);
          upperData.remove(TARGET_DOWN);
        }
      } else if (lowerElevator) {
        lower.data().remove(TARGET_UP);
      } else if (upperElevator) {
        upper.data().remove(TARGET_DOWN);
      }
    } else if (lowerY != 0) {
      BlockRef lower = block.relative(BlockFace.DOWN, lowerY);

      if (isElevator(lower)) {
        lower.data().remove(TARGET_UP);
      }
    } else if (upperY != 0) {
      BlockRef upper = block.relative(BlockFace.UP, upperY);

      if (isElevator(upper)) {
        upper.data().remove(TARGET_DOWN);
      }
    }
  }

  private BlockRef findElevator(PlayerRef player) {
    BlockRef base = player.world().blockAt(player.location());
    for (int d = 1; d <= 2; d++) {
      BlockRef rel = base.relative(BlockFace.DOWN, d);
      if (isElevator(rel))
        return rel;
    }
    return null;
  }

  private boolean checkElevator(BlockRef block, DataKey<Integer> key, int source) {
    if (!isElevator(block))
      return false;

    block.data().set(key, source);
    return true;
  }

  private void handleElevatorMovement(BlockRef block, PlayerRef player, boolean down) {
    if (!hasActiveAdaptation(player) || !preferenceEnabled(player, down ? DESCENT : ASCENT)
        || (!down && sneakAscent(player) && !player.isSneaking())
        || !isElevator(block) || player.vehicle() != null)
      return;

    DataHolder data = block.data();
    int distance = data.getOrDefault(down ? TARGET_DOWN : TARGET_UP, 0);
    if (distance == 0)
      return;
    int targetY = block.y() + (down ? -distance : distance);
    if (!isWithinBuildHeight(targetY, block.world().minHeight(), block.world().maxHeight()))
      return;

    BlockRef target = block.relative(down ? BlockFace.DOWN : BlockFace.UP, distance);
    if (!isElevator(target) || !canInteract(player, target.location()) || !ProtectionProbes.attemptBlockUse(player, target))
      return;

    Loc loc = player.location().withY(target.y() + 1);

    if (!isWithinBuildHeight(loc.blockY(), block.world().minHeight(), block.world().maxHeight()))
      return;

    if (!hasEnoughSpace(player, loc.blockY()))
      return;

    if (ride(player, block, target, distance, loc.y())) {
      return;
    }
    teleportPlayer(player, loc, distance);
  }

  /**
   * The predicted ride: the client's kernel already carries the player up or down an open column between registered
   * elevators, so the server keeps the reward and the light shaft. The first use only grants the kernel. A ride the
   * client never made is finished by the teleport once the trip's time is up.
   */
  private boolean ride(PlayerRef player, BlockRef from, BlockRef to, int distance, double arrivalY) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available()) {
      return false;
    }
    if (riders.putIfAbsent(player.uuid(), Boolean.TRUE) == null) {
      motion.grant(player, ArchitectDeclarations.ELEVATOR_RIDE,
          new MotionTuning(1, Map.of("range", (double) Math.max(2, getMaxDistance(player)),
              "sneakAscent", sneakAscent(player) ? 1.0D : 0.0D)));
      return false;
    }
    if (!ArchitectDeclarations.ELEVATOR.is(from) || !ArchitectDeclarations.ELEVATOR.is(to) || !openColumn(from, to)) {
      return false;
    }
    cue(from.location().add(0.5D, 1.0D, 0.5D), new FxCue(ArchitectDeclarations.Cues.LIFT,
            FxArgs.builder().integer("height", to.y() - from.y()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> fallback.column(Particles.END_ROD, 8, 2.0D));
    int travelTicks = (int) Math.ceil(distance / 0.9D) + 1 + RIDE_GRACE_TICKS;
    Loc start = player.location();
    AdaptApi.scheduler().runEntity(player, () -> settleRide(player, start, from, to, arrivalY, distance), travelTicks);
    return true;
  }

  /**
   * Once the trip's time is up: rewards a rider standing on the destination, teleports one the client never carried
   * (still at the start over the column it left) and leaves anyone who moved on by other means alone.
   */
  private void settleRide(PlayerRef player, Loc start, BlockRef from, BlockRef to, double arrivalY, int distance) {
    if (!player.isOnline() || player.isDead() || player.vehicle() != null
        || !player.world().uid().equals(start.world().uid())) {
      return;
    }
    Loc at = player.location();
    if (overColumn(at, to) && Math.abs(at.y() - arrivalY) <= ARRIVAL_SLACK) {
      finishElevatorTeleport(player, distance, Boolean.TRUE, null);
      return;
    }
    if (overColumn(at, from) && Math.abs(at.y() - start.y()) <= ARRIVAL_SLACK) {
      teleportPlayer(player, at.withY(arrivalY), distance);
    }
  }

  private static boolean overColumn(Loc at, BlockRef column) {
    return at.blockX() == column.x() && at.blockZ() == column.z();
  }

  static boolean openColumn(BlockRef from, BlockRef to) {
    int step = to.y() > from.y() ? 1 : -1;
    for (int y = from.y() + step; y != to.y(); y += step) {
      if (!from.world().blockAt(from.x(), y, from.z()).isAir()) {
        return false;
      }
    }
    return true;
  }

  private void teleportPlayer(PlayerRef p, Loc l, int distance) {
    cue(p.location(), new FxCue(ArchitectDeclarations.Cues.LIFT_DEPART,
            FxArgs.builder().number("dy", l.y() - p.location().y()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback
            .column(Particles.PORTAL, 12, 2.0D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.0f));

    CompletableFuture<Boolean> teleport;
    try {
      teleport = p.teleport(l, TeleportCause.PLUGIN);
    } catch (RuntimeException error) {
      AdaptApi.log().error("Architect Elevator could not start a teleport for " + p.uuid() + ".", null);
      AdaptApi.log().error("ArchitectElevator failed", error);
      return;
    }

    if (teleport == null) {
      return;
    }
    teleport.whenComplete((success, failure) -> finishElevatorTeleport(p, distance, success, failure));
  }

  private void finishElevatorTeleport(PlayerRef p, int distance, Boolean success, Throwable failure) {
    if (failure != null) {
      AdaptApi.log().error("Architect Elevator teleport failed for " + p.uuid() + ".", null);
      AdaptApi.log().error("ArchitectElevator failed", failure);
    }

    AdaptApi.scheduler().runEntity(p, () -> {
      if (!shouldRewardTeleport(success, failure, p.isOnline())) {
        return;
      }

      awardUsageBaselineXp(p, getLevel(p));
      Loc arrival = p.location();
      cue(arrival, FxCue.of(ArchitectDeclarations.Cues.LIFT_ARRIVE), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
        Looks.gatherRig(this, arrival, 0.9D, 2.5D, 14, LIFT_PURPLE, FxKind.AESTHETIC, p);
        fallback.chord(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f, Sounds.BLOCK_BEACON_POWER_SELECT, 0.3f, 1.5f);
      });
      addStat(p, "architect.elevator.trips", 1);
      if (distance >= 50 && grantOnce(p, "challenge_architect_elevator_penthouse")) {
        FxPresets.learnCelebration(this, p);
        fx(arrival, FxPriority.TRANSITION, FxKind.AESTHETIC, p)
            .sound(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.5f, 1.0f);
      }
    });
  }

  private record BrokenElevator(int lowerY, int upperY) {
  }

  static boolean shouldRewardTeleport(Boolean success, Throwable failure, boolean online) {
    return online && failure == null && Boolean.TRUE.equals(success);
  }

  static int upwardScanDistance(int blockY, int maxHeight, int maxDistance) {
    return Math.max(0, Math.min(maxHeight - 1 - blockY, Math.max(0, maxDistance)));
  }

  static boolean isWithinBuildHeight(int y, int minHeight, int maxHeight) {
    return y >= minHeight && y < maxHeight;
  }


  @ConfigDescription("Build wool elevators to teleport vertically.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Base Distance for the Architect Elevator adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseDistance = 32;
    @ConfigDoc(value = "Controls Multiplier for the Architect Elevator adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int multiplier = 1;
    @ConfigDoc(value = "How far above or below a masterworked player's new Elevator links to another, in blocks.", impact = "Higher values link Elevators farther apart.")
    int masterworkDistance = 96;

    public Config() {
      baseCost = 3;
      costFactor = 1;
      maxLevel = ELEVATOR_LEVELS;
      initialCost = 4;
    }
  }

  /**
   * Keeps elevator blocks from being moved, burnt, faded, grown over, blown up or replaced while the adaptation is
   * active. A companion listener of the adaptation.
   */
  public static final class BlockGuard {
    @Handle(priority = EventPriority.MONITOR)
    public void on(BlockPistonEvent event) {
      if (active == null) {
        return;
      }
      for (BlockRef block : event.blocks()) {
        if (hasElevatorData(block)) {
          event.setCancelled(true);
          return;
        }
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(BlockExplodeEvent event) {
      if (active != null && touchesElevatorData(event.blocks())) {
        event.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityExplodeEvent event) {
      if (active != null && touchesElevatorData(event.blocks())) {
        event.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(BlockBurnEvent event) {
      if (active != null && hasElevatorData(event.block())) {
        event.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(BlockFadeEvent event) {
      BlockRef block = event.block();
      if (active != null && !FIRE.equals(block.type()) && !block.type().equals(event.newState().type()) && hasElevatorData(block)) {
        event.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(EntityChangeBlockEvent event) {
      BlockRef block = event.block();
      if (active != null && !block.type().equals(event.to().type()) && hasElevatorData(block)) {
        event.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(StructureGrowEvent event) {
      if (active != null && touchesElevator(event.blocks())) {
        event.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(BlockFertilizeEvent event) {
      if (active != null && touchesElevator(event.blocks())) {
        event.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(BlockPlaceEvent event) {
      if (active != null && !isElevatorItem(event.itemInHand()) && hasElevatorData(event.block())) {
        event.setCancelled(true);
      }
    }
  }
}
