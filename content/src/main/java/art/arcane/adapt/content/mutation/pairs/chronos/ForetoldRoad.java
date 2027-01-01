package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.LocatedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Discovery, third ability: sneak and right-click the air with a compass and a ghost of your future
 * self walks ahead of you toward the nearest structure you have not discovered yet.
 */
public final class ForetoldRoad extends PairAbility<ForetoldRoad.Config> {
  static final Id CUE = Id.adapt("chronos/foretold_road");
  private static final Id COMPASS = Id.minecraft("compass");
  private static final String MARK_KEY = "foretold-road";
  private static final Vec3 BODY = new Vec3(0.6D, 1.8D, 0.6D);

  private final Map<UUID, Road> roads = new ConcurrentHashMap<>();
  private final Map<UUID, Search> searches = new ConcurrentHashMap<>();

  public ForetoldRoad(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rangeByLevel, level), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || e.action() != InteractAction.RIGHT_CLICK_AIR || !player.isSneaking()
        || !COMPASS.equals(player.inventory().mainHand().type()) || roads.containsKey(player.uuid())
        || getActiveLevel(player) <= 0 || !UseDebounce.mayUse(e)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerProfile profile = AdaptApi.players().find(player).orElse(null);
    if (profile == null || roads.containsKey(player.uuid())) {
      return Outcome.MISSED;
    }
    LocatedStructure found = nearest(player, profile, use.level());
    if (found == null) {
      HudStatus.show(player, this, message("none"));
      return Outcome.MISSED;
    }
    if (!ChronoTimeBottle.spendCarried(player, getConfig().costSeconds)) {
      HudStatus.show(player, this, message("no_time"));
      return Outcome.MISSED;
    }
    Road road = new Road(found, AdaptApi.clock().tick() + getConfig().ghostTicks);
    Loc ghost = ghostAt(player, road.found().at());
    road.attach = Fx.attachOwn(this, player, new FxCue(CUE, args(player, ghost)), FxKind.FUNCTIONAL);
    if (!road.attach.active()) {
      fx(player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).only(player)
          .sound(Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.7F, 0.8F);
    }
    roads.put(player.uuid(), road);
    long period = Math.max(1L, getConfig().updateTicks);
    road.task = AdaptApi.scheduler().repeatEntity(player, () -> walk(player, road), 0L, period, () -> end(player, road));
    if (road.task == null) {
      end(player, road);
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /**
   * The nearest structure of a kind the player has not discovered, within the level's range; one locate per structure
   * type, and the answer kept for the cooldown while the player stays near where they asked.
   */
  @Nullable LocatedStructure nearest(PlayerRef player, PlayerProfile profile, int level) {
    Loc origin = player.location();
    Search cached = searches.get(player.uuid());
    long now = AdaptApi.clock().millis();
    if (cached != null && now - cached.at() <= cooldownMillis(level) && cached.origin().sameWorld(origin)
        && cached.origin().distanceSquared(origin) <= getConfig().reuseSearchBlocks * getConfig().reuseSearchBlocks
        && cached.level() == level
        && (cached.found() == null || !FirstVisits.logged(profile, cached.found().structure()))) {
      return cached.found();
    }
    double range = byLevel(getConfig().rangeByLevel, level);
    int radiusChunks = Math.max(1, (int) Math.ceil(range / 16D));
    WorldRef world = origin.world();
    LocatedStructure best = null;
    double bestDistance = range * range;
    for (String type : getConfig().structureTypes) {
      LocatedStructure found = world.locateStructure(origin, Id.parse(type), radiusChunks, false);
      if (found == null || !getConfig().structures.contains(found.structure().toString())
          || FirstVisits.logged(profile, found.structure())) {
        continue;
      }
      double distance = flatDistanceSquared(origin, found.at());
      if (distance <= bestDistance) {
        best = found;
        bestDistance = distance;
      }
    }
    searches.put(player.uuid(), new Search(origin, now, level, best));
    return best;
  }

  /** One update of the ghost: it keeps the lead ahead of the player on the line to the structure until the walk ends. */
  void walk(PlayerRef player, Road road) {
    Loc at = player.location();
    Loc target = road.found().at();
    if (roads.get(player.uuid()) != road || !player.isOnline() || !at.sameWorld(target)
        || AdaptApi.clock().tick() >= road.endTick()
        || flatDistanceSquared(at, target) <= getConfig().arrivedBlocks * getConfig().arrivedBlocks) {
      end(player, road);
      return;
    }
    Loc ghost = ghostAt(player, target);
    if (road.attach.active()) {
      road.attach.update(args(player, ghost));
    } else if (!ChronosFidelity.box(player, MARK_KEY, ghost.add(-BODY.x() / 2D, 0D, -BODY.z() / 2D), BODY,
        SkillMaterial.CHRONOS_BRASS, (int) getConfig().updateTicks + 2)) {
      fx(ghost, FxPriority.TRAIL, FxKind.FUNCTIONAL, player).only(player)
          .column(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.7F), 6, 1.8D)
          .particle(Particles.dust(SkillMaterial.DISCOVERY_GLINT, 0.5F), 1, 0D, 0.05D, 0D, 0.1D, 0D);
    }
    if (road.updates++ % Math.max(1L, 20L / Math.max(1L, getConfig().updateTicks)) == 0L) {
      int distance = (int) Math.round(Math.sqrt(flatDistanceSquared(at, target)));
      HudStatus.show(player, this, message("heading").with("kind", kindName(road.found().structure()))
          .with("distance", Integer.toString(distance)));
    }
  }

  /** Where the ghost stands: the lead ahead of the player toward the target, never past it, on the ground when loaded. */
  Loc ghostAt(PlayerRef player, Loc target) {
    Loc at = player.location();
    Vec3 toward = target.position().subtract(at.position()).withY(0D);
    double length = Math.sqrt(toward.lengthSquared());
    if (length < 1.0E-6D) {
      return at;
    }
    double lead = Math.min(getConfig().leadBlocks, length);
    Vec3 step = toward.multiply(lead / length);
    Loc ghost = at.add(step.x(), 0D, step.z());
    WorldRef world = at.world();
    if (world.isChunkLoaded(ghost.blockX() >> 4, ghost.blockZ() >> 4)) {
      int top = world.highestBlockY(ghost.blockX(), ghost.blockZ()) + 1;
      if (Math.abs(top - at.y()) <= getConfig().groundSnapBlocks) {
        ghost = ghost.withY(top);
      }
    }
    float yaw = (float) Math.toDegrees(Math.atan2(-toward.x(), toward.z()));
    return ghost.withRotation(yaw, 0F);
  }

  private FxArgs args(PlayerRef player, Loc ghost) {
    Vec3 facing = ghost.position().subtract(player.location().position()).withY(0D);
    return FxArgs.builder().vector("ghost", ghost.position()).vector("facing", facing).build();
  }

  private void end(PlayerRef player, Road road) {
    if (!roads.remove(player.uuid(), road)) {
      return;
    }
    if (road.task != null) {
      road.task.cancel();
    }
    road.attach.end();
  }

  private static double flatDistanceSquared(Loc a, Loc b) {
    double dx = a.x() - b.x();
    double dz = a.z() - b.z();
    return dx * dx + dz * dz;
  }

  /** {@code minecraft:trial_chambers} read as "Trial Chambers". */
  static String kindName(Id structure) {
    StringBuilder name = new StringBuilder();
    for (String word : structure.path().split("_")) {
      if (word.isEmpty()) {
        continue;
      }
      if (!name.isEmpty()) {
        name.append(' ');
      }
      name.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
    }
    return name.toString();
  }

  private Text message(String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key);
  }

  private void endIfWalking(PlayerRef player) {
    Road road = roads.get(player.uuid());
    if (road != null) {
      end(player, road);
    }
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    endIfWalking(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    endIfWalking(e.player());
    searches.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (Map.Entry<UUID, Road> entry : List.copyOf(roads.entrySet())) {
      Road road = entry.getValue();
      roads.remove(entry.getKey(), road);
      if (road.task != null) {
        road.task.cancel();
      }
      road.attach.end();
    }
    searches.clear();
    super.unregister();
  }

  /** A ghost walk under way: the structure it leads to and the tick it fades. */
  static final class Road {
    private final LocatedStructure found;
    private final long endTick;
    FxAttach attach = FxAttach.NONE;
    TaskHandle task;
    long updates;

    Road(LocatedStructure found, long endTick) {
      this.found = found;
      this.endTick = endTick;
    }

    LocatedStructure found() {
      return found;
    }

    long endTick() {
      return endTick;
    }
  }

  /** The last search a player made: where, when, at which level, and what it found, if anything. */
  private record Search(Loc origin, long at, int level, @Nullable LocatedStructure found) {
  }

  @ConfigDescription("A ghost of you walks toward the nearest kind of structure you have not discovered yet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Search range in blocks at levels 1, 2 and 3.", impact = "Higher values find farther structures but search longer.")
    int[] rangeByLevel = {1000, 2000, 4000};
    @ConfigDoc(value = "Stored seconds taken from a carried Time in a Bottle per use.", impact = "Higher values cost more stored time.")
    double costSeconds = 120D;
    @ConfigDoc(value = "How long the ghost walks ahead, in ticks.", impact = "Higher values guide you longer.")
    long ghostTicks = 1200L;
    @ConfigDoc(value = "How far ahead of you the ghost walks, in blocks.", impact = "Higher values put the ghost farther ahead.")
    double leadBlocks = 20D;
    @ConfigDoc(value = "How close to the structure the ghost walk ends, in blocks.", impact = "Higher values end the walk sooner.")
    double arrivedBlocks = 24D;
    @ConfigDoc(value = "Most height the ghost steps up or down to stand on the surface, in blocks.", impact = "Higher values keep the ghost on the surface over rougher ground.")
    double groundSnapBlocks = 8D;
    @ConfigDoc(value = "Ticks between ghost updates.", impact = "Lower values move the ghost more smoothly at a small cost.")
    long updateTicks = 5L;
    @ConfigDoc(value = "How far you may move before a repeat use searches again, in blocks.", impact = "Lower values search more often.")
    double reuseSearchBlocks = 64D;
    @ConfigDoc(value = "Structure types searched, one locate each.", impact = "Remove types to search less.")
    List<String> structureTypes = List.of("minecraft:jigsaw", "minecraft:ocean_monument", "minecraft:woodland_mansion",
        "minecraft:desert_pyramid", "minecraft:jungle_temple", "minecraft:swamp_hut", "minecraft:igloo",
        "minecraft:stronghold", "minecraft:fortress", "minecraft:end_city");
    @ConfigDoc(value = "Structures the ghost may lead to.", impact = "Add structures to be led to more kinds.")
    List<String> structures = List.of("minecraft:village_plains", "minecraft:village_desert", "minecraft:village_savanna",
        "minecraft:village_snowy", "minecraft:village_taiga", "minecraft:pillager_outpost", "minecraft:monument",
        "minecraft:mansion", "minecraft:ancient_city", "minecraft:trial_chambers", "minecraft:desert_pyramid",
        "minecraft:jungle_pyramid", "minecraft:swamp_hut", "minecraft:igloo", "minecraft:stronghold",
        "minecraft:fortress", "minecraft:bastion_remnant", "minecraft:end_city");

    public Config() {
      cooldownMillisByLevel = new long[]{300_000L, 180_000L, 120_000L};
    }
  }
}
