package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Pickaxe, third ability: step into a one by two gap you mined yourself in the last half minute,
 * walled in on its sides, and Shadowmeld's veil takes you at once, with no wait, for as long as you stay crouched in it.
 */
public final class HideyHole extends PairAbility<HideyHole.Config> {
  private static final int SHEET_TICKS = 40;
  private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

  private final Map<UUID, Map<BlockPos, Long>> mined = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nextCheck = new ConcurrentHashMap<>();
  private final Cover cover = new Cover();
  private final Map<UUID, FxAttach> sheets = new ConcurrentHashMap<>();

  public HideyHole(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holeMillisByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0) {
      return;
    }
    Map<BlockPos, Long> breaks = mined.computeIfAbsent(player.uuid(), (UUID id) -> new LinkedHashMap<>());
    synchronized (breaks) {
      breaks.put(e.block().pos(), System.currentTimeMillis());
      while (breaks.size() > getConfig().maxRemembered) {
        breaks.remove(breaks.keySet().iterator().next());
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking()) {
      release(player);
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextCheck.get(player.uuid());
    if (next != null && now < next) {
      return;
    }
    nextCheck.put(player.uuid(), now + getConfig().checkMillis);
    int level = getActiveLevel(player);
    if (level <= 0 || !inHole(player, level)) {
      release(player);
      return;
    }
    if (cover.holds(player.uuid())) {
      cover.hold(player);
    } else {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    mined.remove(e.player().uuid());
    nextCheck.remove(e.player().uuid());
    cover.forget(e.player().uuid());
    end(sheets.remove(e.player().uuid()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    cover.hold(player);
    sheet(player);
    return Outcome.INSTANT;
  }

  private void release(PlayerRef player) {
    cover.release(player);
    end(sheets.remove(player.uuid()));
  }

  /**
   * The owner alone sees stone dust shake loose and a sheet of smoke and wool drop across the hole's open side, left
   * in the hole's mouth in world space.
   */
  private void sheet(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    BlockFace open = openSide(feet, player.location().direction());
    BlockRef wall = null;
    for (BlockFace side : SIDES) {
      if (side != open && feet.relative(side).isSolid()) {
        wall = feet.relative(side);
        break;
      }
    }
    Id wallType = wall == null ? Id.minecraft("stone") : wall.type();
    Vec3 normal = new Vec3(open.dx(), 0D, open.dz());
    Loc face = feet.center().add(normal.x() * 0.5D, 0.4D, normal.z() * 0.5D);
    FxAttach shown = Fx.attachOwn(this, player, new FxCue(StealthDeclarations.cue("hidey_hole"), FxArgs.builder()
        .vector("face", face.position()).vector("normal", normal).id("wall", wallType).build()), FxKind.AESTHETIC);
    if (shown.active()) {
      end(sheets.put(player.uuid(), shown));
      if (!AdaptApi.scheduler().runEntity(player, () -> {
        if (sheets.remove(player.uuid(), shown)) {
          shown.end();
        }
      }, SHEET_TICKS)) {
        sheets.remove(player.uuid(), shown);
        shown.end();
      }
    } else {
      fx(feet.center().add(0D, 1.6D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player).only(player)
          .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(wallType)), 4, 0D, 0D, 0D, 0.3D, 0D);
      fx(face, FxPriority.TRANSITION, FxKind.AESTHETIC, player).only(player)
          .particle(Particles.SMOKE, 3, 0D, 0D, 0D, 0.3D, 0.01D)
          .sound(Sounds.BLOCK_STONE_HIT, 0.3F, 0.8F).sound(Sounds.BLOCK_WOOL_PLACE, 0.3F, 0.75F);
    }
    StealthFx.pack(this, face, player, PackLook.VEIL, null, 0.9D, SHEET_TICKS, player);
  }

  /** The side of the hole that is open: not solid at the feet or the head; of two, the one nearest {@code look}. */
  static BlockFace openSide(BlockRef feet, Vec3 look) {
    BlockRef head = feet.relative(0, 1, 0);
    BlockFace best = null;
    double bestDot = Double.NEGATIVE_INFINITY;
    for (BlockFace side : SIDES) {
      if (feet.relative(side).isSolid() && head.relative(side).isSolid()) {
        continue;
      }
      double dot = side.dx() * look.x() + side.dz() * look.z();
      if (dot > bestDot) {
        bestDot = dot;
        best = side;
      }
    }
    if (best != null) {
      return best;
    }
    return Math.abs(look.x()) > Math.abs(look.z()) ? (look.x() > 0D ? BlockFace.EAST : BlockFace.WEST)
        : (look.z() > 0D ? BlockFace.SOUTH : BlockFace.NORTH);
  }

  private static void end(@Nullable FxAttach attach) {
    if (attach != null) {
      attach.end();
    }
  }

  private boolean inHole(PlayerRef player, int level) {
    Map<BlockPos, Long> breaks = mined.get(player.uuid());
    if (breaks == null) {
      return false;
    }
    BlockRef feet = player.world().blockAt(player.location());
    BlockRef head = feet.relative(0, 1, 0);
    long since = System.currentTimeMillis() - byLevel(getConfig().holeMillisByLevel, level);
    synchronized (breaks) {
      Long feetAt = breaks.get(feet.pos());
      Long headAt = breaks.get(head.pos());
      if (feetAt == null || headAt == null || feetAt < since || headAt < since) {
        return false;
      }
    }
    return walled(feet) && walled(head);
  }

  private boolean walled(BlockRef block) {
    int solid = 0;
    for (BlockFace side : SIDES) {
      if (block.relative(side).isSolid()) {
        solid++;
      }
    }
    return solid >= getConfig().wallsNeeded;
  }

  @Override
  public void unregister() {
    mined.clear();
    nextCheck.clear();
    cover.clear();
    sheets.values().forEach(FxAttach::end);
    sheets.clear();
    super.unregister();
  }

  @ConfigDescription("Crouching in a fresh one by two hole you mined veils you at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How recently the hole must have been mined at levels 1, 2 and 3, in milliseconds.", impact = "Higher values let older holes hide you.")
    long[] holeMillisByLevel = {20_000L, 40_000L, 60_000L};
    @ConfigDoc(value = "Solid sides each of the two hole blocks needs, out of 4.", impact = "Lower values let open trenches count.")
    int wallsNeeded = 3;
    @ConfigDoc(value = "Blocks you mined remembered per player.", impact = "Bounds memory.")
    int maxRemembered = 64;
    @ConfigDoc(value = "Time between two hole checks while you crouch, in milliseconds.", impact = "Lower values hide you sooner but check more.")
    long checkMillis = 250L;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 21_000L, 14_000L};
    }
  }
}
