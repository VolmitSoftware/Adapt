package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.chronos.RecallKit;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Chronos, first ability: the first visit to a biome or structure marks the spot, and for a while a
 * clock click returns you there.
 */
public final class FirstSightMark extends PairAbility<FirstSightMark.Config> {
  static final Id CLOCK = Id.minecraft("clock");

  private final FirstSight firsts = new FirstSight("first-sight-mark");
  private final Map<UUID, Mark> marks = playerState();

  public FirstSightMark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(markMillis(level), 0), 1);
    statLore(v, reach(level), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    if (!marks.isEmpty()) {
      long now = System.currentTimeMillis();
      marks.values().removeIf((Mark mark) -> mark.until() < now);
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          int level = getActiveLevel(player);
          if (level > 0 && player.isOnGround() && firsts.check(data, player) != null) {
            marks.put(player.uuid(), new Mark(player.location(), System.currentTimeMillis() + markMillis(level)));
            AnchorPort.current().place(player.location(), new AnchorSpec(getId(), player.uuid().toString(),
                new FxCue(DiscoveryDeclarations.CUE_MAP_PIN, FxArgs.builder().entity("viewer", player.uuid()).build()),
                (int) (markMillis(level) / 50L), false));
          }
        });
      }
    }
  }

  /**
   * A plain clock click away from a spawner; sneaking clock clicks stay with the Chronos clock abilities, and a click at a
   * spawner is Stalled Spawner's. Only a return denies the click's use; a refused one leaves it open.
   */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !e.action().isRightClick() || RecallKit.clickTaken(e) || player.isSneaking()
        || !CLOCK.equals(player.inventory().mainHand().type()) || StalledSpawner.lookedSpawner(player) != null) {
      return;
    }
    Mark mark = marks.isEmpty() ? null : marks.get(player.uuid());
    if (mark == null || getActiveLevel(player) <= 0) {
      return;
    }
    if (mark.until() < System.currentTimeMillis()) {
      marks.remove(player.uuid());
      return;
    }
    fire(player, null, mark.at(), false, e);
  }

  private void refuse(PlayerRef player) {
    cue(player.eyeLocation(), new FxCue(DiscoveryDeclarations.CUE_MAP_FIZZLE, FxArgs.builder().id("sound", Sounds.BLOCK_NOTE_BLOCK_BASS)
            .number("pitch", 0.6D).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
        .particle(Particles.SMOKE, 2, 0, 0, 0, 0.05, 0.01)
        .sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.5F, 0.6F));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    PlayerRef player = use.player();
    Mark mark = marks.get(player.uuid());
    if (e == null || mark == null) {
      return Outcome.MISSED;
    }
    if (!mark.at().sameWorld(player.location())
        || mark.at().distanceSquared(player.location()) > (double) reach(use.level()) * reach(use.level())
        || !safe(mark.at())) {
      refuse(player);
      return Outcome.MISSED;
    }
    marks.remove(player.uuid());
    AnchorPort.current().find(getId(), player.uuid().toString()).ifPresent(Anchor::remove);
    e.setCancelled(true);
    Loc from = player.location();
    player.teleport(mark.at().withRotation(from.yaw(), from.pitch()), TeleportCause.PLUGIN);
    cue(from, new FxCue(DiscoveryDeclarations.CUE_BOOKMARK, FxArgs.builder()
        .vector("direction", from.direction()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        fx -> fx.particle(Particles.REVERSE_PORTAL, 3, 0, 0.6, 0, 0.15, 0.01));
    cue(mark.at(), new FxCue(DiscoveryDeclarations.CUE_BOOKMARK, FxArgs.builder()
        .vector("direction", from.direction()).flag("arrival", true).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, fx -> fx
            .particle(Particles.dust(new Rgb(215, 75, 61), 0.6F), 2, 0, 0.3, 0, 0.1, 0)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.48F, 0.75F));
    return Outcome.INSTANT;
  }

  /** Whether the marked spot still has room to stand and ground underfoot. */
  static boolean safe(Loc at) {
    BlockRef feet = at.world().blockAt(at);
    return feet.isPassable() && feet.relative(0, 1, 0).isPassable() && feet.relative(0, -1, 0).isSolid()
        && !feet.isLiquid();
  }

  long markMillis(int level) {
    return Math.max(1000L, byLevel(getConfig().markMillisByLevel, level));
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  private record Mark(Loc at, long until) {
  }

  @ConfigDescription("A first visit marks the spot, and for a while a clock click returns you there.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the mark lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the way back open longer.")
    long[] markMillisByLevel = {30_000L, 60_000L, 120_000L};
    @ConfigDoc(value = "Farthest you can be from the mark and return, at levels 1, 2 and 3, in blocks.", impact = "Higher values let you return from farther away.")
    int[] reachByLevel = {128, 256, 512};
  }
}
