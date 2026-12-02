package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/** Unarmed leading Architect, third ability: Meditation builds faster inside a small room of placed blocks. */
public final class QuietRoom extends MeditationAbility<QuietRoom.Config> {
  private static final Rgb ROOM_TINT = new Rgb(214, 200, 160);
  private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};

  public QuietRoom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_door"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedByLevel, level), 2), 1);
    statLore(v, byLevel(getConfig().sidesByLevel, level), 2);
  }

  @Override
  protected boolean pulse(PlayerRef player, int level) {
    if (walls(player.location()) < byLevel(getConfig().sidesByLevel, level)) {
      return false;
    }
    double extra = getConfig().meditationGain * (byLevel(getConfig().speedByLevel, level) - 1D);
    if (UnarmedKit.absorb(player, extra, UnarmedKit.meditationCap(player)) <= 0D) {
      return false;
    }
    if (MarkPort.current().renders(player)) {
      outline(player);
    }
    cue(player.location().add(0D, 1D, 0D), FxCue.of(UnarmedDeclarations.cue("quiet_room")), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.END_ROD, 2, 0.2D, 0.3D, 0.2D, 0.01D, 0D));
    return true;
  }

  /** How many of the four sides and the roof have a placed block within reach. */
  int walls(Loc at) {
    int walls = 0;
    for (int[] side : SIDES) {
      for (int step = 1; step <= getConfig().reach; step++) {
        int height = side[1] == 0 ? 0 : 1;
        BlockRef block = at.world().blockAt(at.blockX() + (side[0] * step), at.blockY() + height + (side[1] * step),
            at.blockZ() + (side[2] * step));
        if (block.isSolid()) {
          walls += Mutations.farmed(block) ? 1 : 0;
          break;
        }
      }
    }
    return walls;
  }

  /** Outlines, for the player alone, the placed blocks that close the room in. */
  private void outline(PlayerRef player) {
    Loc at = player.location();
    for (int[] side : SIDES) {
      for (int step = 1; step <= getConfig().reach; step++) {
        int height = side[1] == 0 ? 0 : 1;
        BlockRef block = at.world().blockAt(at.blockX() + (side[0] * step), at.blockY() + height + (side[1] * step),
            at.blockZ() + (side[2] * step));
        if (block.isSolid()) {
          if (Mutations.farmed(block)) {
            MarkPort.current().box("unarmed/quiet_room", side[0] + "," + side[1] + "," + side[2], player,
                Loc.of(at.world(), new Vec3(block.x(), block.y(), block.z())), new Vec3(1D, 1D, 1D),
                MarkStyle.outline(ROOM_TINT), 25);
          }
          break;
        }
      }
    }
  }

  @ConfigDescription("Meditation builds absorption faster when blocks you placed close in around you.")
  public static class Config extends MeditationAbility.Config {
    @ConfigDoc(value = "How many times as fast Meditation builds inside at levels 1, 2 and 3.", impact = "Higher values rest you faster.")
    double[] speedByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Sides, out of four walls and the roof, that must be placed blocks at levels 1, 2 and 3.", impact = "Lower values accept a more open room.")
    int[] sidesByLevel = {4, 4, 3};
    @ConfigDoc(value = "Blocks away a wall may stand and still close you in.", impact = "Higher values accept a bigger room.")
    int reach = 3;
    @ConfigDoc(value = "Absorption Meditation builds per second on its own, which this multiplies.", impact = "Match it to Meditation's gain per pulse.")
    double meditationGain = 0.5D;
  }
}
