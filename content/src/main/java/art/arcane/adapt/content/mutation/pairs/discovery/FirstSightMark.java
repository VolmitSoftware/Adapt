package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.chronos.RecallKit;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Chronos, first ability: walking into a generated structure leaves a mark at the door, and a clock
 * click after a short stand-still carries you back to it. Within a minute the same click returns you to where you
 * recalled from. Sneaking with the clock picks an older mark.
 */
public final class FirstSightMark extends PairAbility<FirstSightMark.Config> {
  static final Id CLOCK = Id.minecraft("clock");
  static final Id CUE = Id.adapt("discovery/first_sight_mark");
  static final int MODE_MARK = 0;
  static final int MODE_DEPART = 1;
  static final int MODE_ARRIVE = 2;
  private static final long TICK_MILLIS = 50L;
  private static final double STILL_REACH = 0.4D;

  private final StructureEntries entries = new StructureEntries(playerState());
  private final MutationStore.PlayerSlot<List<String>> saved = MutationStore.player(this, "marks", DataCodecs.STRING_LIST, 1024);
  final Map<UUID, List<Mark>> marks = playerState();
  final Map<UUID, Integer> picked = playerState();
  final Map<UUID, Channel> channels = playerState();
  final Map<UUID, Back> backs = playerState();
  private long lastScan;

  public FirstSightMark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
    setInterval((int) TICK_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
    statLore(v, marksKept(level), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    if (!channels.isEmpty()) {
      for (Map.Entry<UUID, Channel> entry : channels.entrySet()) {
        PlayerRef player = AdaptApi.platform().host().player(entry.getKey());
        if (player == null || !player.isOnline()) {
          channels.remove(entry.getKey());
        } else {
          AdaptApi.scheduler().runEntity(player, () -> advance(player, entry.getValue(), now));
        }
      }
    }
    if (!backs.isEmpty()) {
      backs.values().removeIf((Back back) -> back.until() < now);
    }
    if (now - lastScan < getConfig().scanMillis) {
      return;
    }
    lastScan = now;
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> scan(player));
      }
    }
  }

  private void scan(PlayerRef player) {
    int level = getActiveLevel(player);
    long now = AdaptApi.clock().millis();
    if (level <= 0 || !player.isOnGround() || entries.entered(player, now, getConfig().revisitMillis) == null) {
      return;
    }
    List<Mark> own = live(player, level);
    Loc at = player.location();
    own.add(0, new Mark(at.world().uid(), at.x(), at.y(), at.z(), now));
    while (own.size() > marksKept(level)) {
      own.remove(own.size() - 1);
    }
    picked.remove(player.uuid());
    store(player, own);
    cue(at, new FxCue(CUE, FxArgs.builder().integer("mode", MODE_MARK).entity("viewer", player.uuid()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.only(player)
            .particle(Particles.END_ROD, 6, 0D, 0.05D, 0D, 0.35D, 0.005D));
  }

  /** The player's marks, newest first, with the ones past their life dropped. */
  List<Mark> live(PlayerRef player, int level) {
    List<Mark> own = marks.computeIfAbsent(player.uuid(), (UUID id) -> load(player));
    long now = AdaptApi.clock().millis();
    long life = markMillis(level);
    if (own.removeIf((Mark mark) -> now - mark.setAt() > life)) {
      store(player, own);
    }
    return own;
  }

  private List<Mark> load(PlayerRef player) {
    List<Mark> loaded = new ArrayList<>();
    List<String> lines = saved.get(player);
    if (lines != null) {
      for (String line : lines) {
        Mark mark = Mark.parse(line);
        if (mark != null) {
          loaded.add(mark);
        }
      }
    }
    return loaded;
  }

  private void store(PlayerRef player, List<Mark> own) {
    List<String> lines = new ArrayList<>();
    for (Mark mark : own) {
      lines.add(mark.encode());
    }
    saved.set(player, lines.isEmpty() ? null : lines);
  }

  /**
   * A plain clock click: starts the stand-still that carries the player to the picked mark, or back to where the last
   * recall started. A sneaking click picks the next older mark. A click this ability does not act on stays open.
   */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !e.action().isRightClick() || RecallKit.clickTaken(e)
        || !CLOCK.equals(player.inventory().mainHand().type())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || channels.containsKey(player.uuid())) {
      return;
    }
    List<Mark> own = live(player, level);
    Back back = backs.get(player.uuid());
    if (back != null && back.until() < AdaptApi.clock().millis()) {
      backs.remove(player.uuid());
      back = null;
    }
    if (player.isSneaking()) {
      if (own.size() > 1) {
        pick(player, own);
        e.setCancelled(true);
      }
      return;
    }
    if (back == null && (own.isEmpty() || !readyToFire(player))) {
      return;
    }
    channels.put(player.uuid(), new Channel(player.location(), AdaptApi.clock().millis(), back != null));
    e.setCancelled(true);
  }

  private void pick(PlayerRef player, List<Mark> own) {
    int next = (picked.getOrDefault(player.uuid(), 0) + 1) % own.size();
    picked.put(player.uuid(), next);
    cue(player.location(), new FxCue(CUE, FxArgs.builder().integer("mode", MODE_MARK).integer("slot", next)
        .entity("viewer", player.uuid()).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.only(player).sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.4F, 1.1F));
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (!channels.isEmpty() && e.entity() instanceof PlayerRef player && channels.remove(player.uuid()) != null) {
      refuse(player);
    }
  }

  private void advance(PlayerRef player, Channel channel, long now) {
    if (channels.get(player.uuid()) != channel) {
      return;
    }
    Loc here = player.location();
    if (!here.sameWorld(channel.from()) || here.distanceSquared(channel.from()) > STILL_REACH * STILL_REACH
        || !CLOCK.equals(player.inventory().mainHand().type())) {
      channels.remove(player.uuid());
      refuse(player);
      return;
    }
    if (now - channel.startedAt() < getConfig().channelTicks * TICK_MILLIS) {
      return;
    }
    channels.remove(player.uuid());
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    if (channel.back()) {
      Back back = backs.get(player.uuid());
      if (back != null && back.until() >= now) {
        returnTrip(player, back);
      }
      return;
    }
    List<Mark> own = live(player, level);
    if (own.isEmpty()) {
      return;
    }
    Mark mark = own.get(Math.min(picked.getOrDefault(player.uuid(), 0), own.size() - 1));
    fire(player, null, here, false, mark);
  }

  @Override
  public Outcome run(BlockUse use) {
    Mark mark = context(Mark.class);
    PlayerRef player = use.player();
    Loc dest = mark == null ? null : mark.at();
    if (dest == null) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    if (!dest.sameWorld(from) || dest.distanceSquared(from) > (double) reach(use.level()) * reach(use.level())
        || !safe(dest) || !SafeTeleport.moveEntity(this, player, player, dest.withRotation(from.yaw(), from.pitch()))) {
      refuse(player);
      return Outcome.MISSED;
    }
    backs.put(player.uuid(), new Back(from, AdaptApi.clock().millis() + getConfig().returnWindowMillis));
    long cooldown = cooldownMillis(use.level());
    if (cooldown >= 1000L) {
      HudStatus.cooldown(player, this, cooldown);
    }
    trail(player, from, dest, false);
    return Outcome.QUIET;
  }

  private void returnTrip(PlayerRef player, Back back) {
    Loc from = player.location();
    Loc dest = back.at();
    if (!dest.sameWorld(from) || !safe(dest)
        || !SafeTeleport.moveEntity(this, player, player, dest.withRotation(from.yaw(), from.pitch()))) {
      refuse(player);
      return;
    }
    backs.remove(player.uuid());
    trail(player, from, dest, true);
  }

  /** The rewind trail from where the player stood to where they arrive, heard and seen by those nearby. */
  private void trail(PlayerRef player, Loc from, Loc to, boolean back) {
    Vec3 path = to.position().subtract(from.position());
    cue(from, new FxCue(CUE, FxArgs.builder().integer("mode", MODE_DEPART).flag("back", back)
        .number("dx", path.x()).number("dy", path.y()).number("dz", path.z()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.REVERSE_PORTAL, 6, 0D, 0.8D, 0D, 0.4D, 0.1D)
            .sound(Sounds.BLOCK_BELL_RESONATE, 0.5F, 0.6F));
    cue(to, new FxCue(CUE, FxArgs.builder().integer("mode", MODE_ARRIVE).flag("back", back).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.END_ROD, 6, 0D, 0.8D, 0D, 0.3D, 0.02D));
  }

  private void refuse(PlayerRef player) {
    cue(player.eyeLocation(), new FxCue(DiscoveryDeclarations.CUE_MAP_FIZZLE, FxArgs.builder().id("sound", Sounds.BLOCK_NOTE_BLOCK_BASS)
            .number("pitch", 0.6D).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
        .particle(Particles.SMOKE, 2, 0, 0, 0, 0, 0.01)
        .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.5F, 0.6F));
  }

  /** Whether the spot still has room to stand and ground underfoot. */
  static boolean safe(Loc at) {
    BlockRef feet = at.world().blockAt(at);
    return feet.isPassable() && feet.relative(0, 1, 0).isPassable() && feet.relative(0, -1, 0).isSolid()
        && !feet.isLiquid();
  }

  @Override
  public void unregister() {
    channels.clear();
    backs.clear();
    super.unregister();
  }

  long markMillis(int level) {
    return Math.max(1000L, byLevel(getConfig().markMillisByLevel, level));
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  int marksKept(int level) {
    return Math.max(1, byLevel(getConfig().marksByLevel, level));
  }

  /** One structure door: the world and spot, and when it was set. */
  record Mark(UUID world, double x, double y, double z, long setAt) {
    @Nullable Loc at() {
      WorldRef ref = AdaptApi.platform().host().world(world);
      return ref == null ? null : new Loc(ref, x, y, z);
    }

    String encode() {
      return world + "," + x + "," + y + "," + z + "," + setAt;
    }

    static @Nullable Mark parse(String line) {
      String[] parts = line.split(",");
      if (parts.length != 5) {
        return null;
      }
      try {
        return new Mark(UUID.fromString(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2]),
            Double.parseDouble(parts[3]), Long.parseLong(parts[4]));
      } catch (IllegalArgumentException e) {
        return null;
      }
    }
  }

  /** A recall waiting out its stand-still: where it started, when, and whether it is the trip back. */
  record Channel(Loc from, long startedAt, boolean back) {
  }

  /** Where the last recall started, kept for the trip back until {@code until}. */
  record Back(Loc at, long until) {
  }

  @ConfigDescription("Walking into a structure marks its door; a clock click returns you there, and again within a minute back to where you were.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a mark lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the way back open longer.")
    long[] markMillisByLevel = {600_000L, 1_200_000L, 1_800_000L};
    @ConfigDoc(value = "How long you must stay out of a structure before walking in marks it again, in milliseconds.", impact = "Higher values keep the first entrance marked while you wander in and out.")
    long revisitMillis = 300_000L;
    @ConfigDoc(value = "Farthest you can be from the mark and return, at levels 1, 2 and 3, in blocks.", impact = "Higher values let you return from farther away.")
    int[] reachByLevel = {256, 512, 1024};
    @ConfigDoc(value = "How many marks are kept at levels 1, 2 and 3, newest first.", impact = "Higher values let you choose among more doors.")
    int[] marksByLevel = {1, 2, 3};
    @ConfigDoc(value = "How long after a recall the same click returns you to where you recalled from, in milliseconds.", impact = "Higher values leave more time to come back.")
    long returnWindowMillis = 60_000L;
    @ConfigDoc(value = "Ticks you must stand still after the click before the recall happens.", impact = "Higher values make the recall slower and easier to interrupt.")
    int channelTicks = 20;
    @ConfigDoc(value = "How often players are checked for walking into a structure, in milliseconds.", impact = "Lower values mark sooner at a small cost per check.")
    long scanMillis = 500L;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
