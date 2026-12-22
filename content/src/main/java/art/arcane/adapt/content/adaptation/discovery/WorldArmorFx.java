package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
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
 * When World Armor's change shows: chips of the nearby block fly in as the armor arrives, fly back out as it leaves,
 * and move again on a large shift, never more often than a doorway could make them flicker.
 */
public final class WorldArmorFx {
  static final long SHIFT_GAP_MILLIS = 12_000L;
  static final long FLOOR_MILLIS = 3_000L;
  static final Vec3 FLOOR_FACE = new Vec3(0D, -0.02D, 0D);
  private static final Id STONE = Id.minecraft("stone");
  private static final int[][] DIRECTIONS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
  private static final int REACH = 3;

  private final ContentComponent owner;
  private final Map<UUID, Shown> shown;

  /** {@code shown} is the owner's per-player map of the armor each last fire showed. */
  public WorldArmorFx(ContentComponent owner, Map<UUID, Shown> shown) {
    this.owner = owner;
    this.shown = shown;
  }

  /**
   * Shows the player's armor moving to {@code after} when the gate lets it, chips of {@code block} flying in or out;
   * whether it showed.
   */
  public boolean changed(PlayerRef player, double after, @Nullable Id block) {
    long now = System.currentTimeMillis();
    Shown last = shown.get(player.uuid());
    Fire fire = gate(last, after, now);
    if (fire == Fire.NONE) {
      return false;
    }
    shown.put(player.uuid(), last == null ? Shown.first(after, now, fire) : last.next(after, now, fire));
    Loc feet = player.location();
    Id shell = block == null ? STONE : block;
    Vec3 from = sourceFace(feet);
    boolean falling = fire.falling();
    Id sound = DiscoveryRigs.blockSound(shell, falling ? "hit" : "place");
    FxArgs args = FxArgs.builder().id("block", shell).vector("from", from).flag("falling", falling).number("armor", after)
        .id("sound", sound).build();
    Fx.cue(owner, player, new FxCue(DiscoveryDeclarations.CUE_WORLD_ARMOR, args), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter emitter) -> {
          chips(feet, from, shell, falling, player);
          DiscoveryRigs.crack(emitter, shell, 4, from.x(), from.y() + 0.1D, from.z(), 0.15D);
          emitter.sound(sound, falling ? 0.4F : 0.5F, falling ? 0.9F : 0.8F);
        });
    return true;
  }

  public void forget(UUID player) {
    shown.remove(player);
  }

  public void clear() {
    shown.clear();
  }

  /**
   * Whether a change to {@code after} fires: arriving from under 0.5 to at least 1, leaving from at least 1 to under
   * 0.5, or shifting 3 from the last shown armor at most once in 12 seconds; never twice within 3 seconds.
   */
  static Fire gate(@Nullable Shown last, double after, long now) {
    double before = last == null ? 0D : last.armor();
    if (last != null && now - last.at() < FLOOR_MILLIS) {
      return Fire.NONE;
    }
    if (before < 0.5D && after >= 1D) {
      return Fire.ARRIVE;
    }
    if (before >= 1D && after < 0.5D) {
      return Fire.LEAVE;
    }
    if (Math.abs(after - before) >= 3D && (last == null || now - last.shiftAt() >= SHIFT_GAP_MILLIS)) {
      return after > before ? Fire.RISE : Fire.DROP;
    }
    return Fire.NONE;
  }

  /**
   * The face the chips break from, from the feet: the nearest solid block at hip height along the eight level
   * directions within 3 blocks, at its face toward the player, or the floor under the feet when none is in reach.
   */
  static Vec3 sourceFace(Loc feet) {
    WorldRef world = feet.world();
    if (world == null) {
      return FLOOR_FACE;
    }
    int hip = (int) Math.floor(feet.y() + 0.9D);
    int x = feet.blockX();
    int z = feet.blockZ();
    if (hip < world.minHeight() || hip >= world.maxHeight()) {
      return FLOOR_FACE;
    }
    for (int step = 1; step <= REACH; step++) {
      for (int[] direction : DIRECTIONS) {
        int blockX = x + direction[0] * step;
        int blockZ = z + direction[1] * step;
        if (!world.isChunkLoaded(blockX >> 4, blockZ >> 4)) {
          continue;
        }
        BlockRef block = world.blockAt(blockX, hip, blockZ);
        if (!block.isSolid()) {
          continue;
        }
        Vec3 face = new Vec3(blockX + 0.5D - direction[0] * 0.5D, hip + 0.5D, blockZ + 0.5D - direction[1] * 0.5D);
        return face.subtract(feet.position());
      }
    }
    return FLOOR_FACE;
  }

  /** The seats chips settle on, from the feet: both shins and both shoulders. */
  static List<Vec3> seats(Loc feet) {
    Vec3 forward = Vec3.fromRotation(feet.yaw(), 0F);
    Vec3 side = new Vec3(-forward.z(), 0D, forward.x());
    List<Vec3> seats = new ArrayList<>(4);
    seats.add(side.multiply(0.15D).add(0D, 0.35D, 0D));
    seats.add(side.multiply(-0.15D).add(0D, 0.35D, 0D));
    seats.add(side.multiply(0.3D).add(0D, 1.35D, 0D));
    seats.add(side.multiply(-0.3D).add(0D, 1.35D, 0D));
    return seats;
  }

  /** Plain viewers: four thin slips of the block fly from the face to the shins and shoulders, or back. */
  private void chips(Loc feet, Vec3 from, Id block, boolean falling, PlayerRef player) {
    List<Vec3> seats = seats(feet);
    List<Vec3> starts = new ArrayList<>(seats.size());
    List<Vec3> ends = new ArrayList<>(seats.size());
    for (Vec3 seat : seats) {
      starts.add(falling ? seat : from);
      ends.add(falling ? from : seat);
    }
    DiscoveryRigs.fly(owner, feet, block, new Vec3(0.15D, 0.04D, 0.12D), starts, ends, 8, 3, player);
  }

  /** Which way a fire goes. */
  enum Fire {
    NONE, ARRIVE, LEAVE, RISE, DROP;

    boolean falling() {
      return this == LEAVE || this == DROP;
    }
  }

  /** The armor the last fire showed, when, and when the last shift fired. */
  public record Shown(double armor, long at, long shiftAt) {
    static Shown first(double armor, long now, Fire fire) {
      return new Shown(armor, now, fire == Fire.RISE || fire == Fire.DROP ? now : Long.MIN_VALUE / 2L);
    }

    Shown next(double armor, long now, Fire fire) {
      return new Shown(armor, now, fire == Fire.RISE || fire == Fire.DROP ? now : shiftAt);
    }
  }
}
