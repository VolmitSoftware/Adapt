package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/** Unarmed leading Pickaxe, second ability: a creature thrown with Grapple into stone breaks a hole in it. */
public final class WallDriver extends HurlAbility<WallDriver.Config> {
  public WallDriver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().depthByLevel, level), 2);
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (flight.landed()) {
        return true;
      }
      BlockRef wall = flight.wall();
      if (wall == null) {
        return false;
      }
      if (stone(wall.type())) {
        fire(player, target, wall.center(), false, new Impact(wall, flight.velocity()));
      }
      return true;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    Impact impact = context(Impact.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (impact == null || target == null) {
      return Outcome.MISSED;
    }
    Vec3 travel = new Vec3(impact.velocity().x(), 0D, impact.velocity().z());
    Vec3 step = travel.lengthSquared() < 1.0E-6D ? Vec3.ZERO : travel.normalize();
    int depth = byLevel(getConfig().depthByLevel, use.level());
    List<BlockRef> hole = new ArrayList<>();
    for (int distance = 0; distance < depth; distance++) {
      for (int height = 0; height <= 1; height++) {
        BlockRef block = impact.wall().relative((int) Math.round(step.x() * distance), height,
            (int) Math.round(step.z() * distance));
        if (stone(block.type()) && !Mutations.farmed(block) && canBlockBreak(player, block.location())) {
          hole.add(block);
        }
      }
    }
    UnarmedFx.shock(impact.wall().center(), 1.5D, 0.6D, player);
    if (!UnarmedFx.breakWave(player, hole, (BlockRef block) -> block.breakNaturally(AdaptApi.platform().host().items().empty()))) {
      for (BlockRef block : hole) {
        block.breakNaturally(AdaptApi.platform().host().items().empty());
      }
    }
    AbilityDamage.deal(target, byLevel(getConfig().damageByLevel, use.level()), player);
    cue(impact.wall().center(), new FxCue(UnarmedDeclarations.cue("wall_crack"), FxArgs.builder()
        .id("block", impact.wall().type()).vector("direction", player.location().direction()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(impact.wall().state()), 16, 0.4D, 0.4D, 0.4D, 0.1D, 0D)
            .sound(Sounds.BLOCK_STONE_BREAK, 1F, 0.6F));
    return Outcome.INSTANT;
  }

  static boolean stone(Id type) {
    String path = type.path();
    return type.isMinecraft() && (path.equals("stone") || path.equals("cobblestone") || path.equals("deepslate")
        || path.equals("cobbled_deepslate") || path.equals("andesite") || path.equals("diorite")
        || path.equals("granite") || path.equals("tuff") || path.equals("netherrack") || path.equals("blackstone")
        || path.equals("calcite") || path.equals("sandstone"));
  }

  private record Impact(BlockRef wall, Vec3 velocity) {
  }

  @ConfigDescription("A creature thrown with Grapple into stone breaks a hole in it and takes extra damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage the thrown creature takes at levels 1, 2 and 3.", impact = "Higher values hurt it more.")
    double[] damageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How many blocks deep the hole goes at levels 1, 2 and 3.", impact = "Higher values break deeper.")
    int[] depthByLevel = {1, 2, 2};
    @ConfigDoc(value = "Longest a thrown creature is watched for a wall, in ticks.", impact = "Higher values catch longer throws.")
    int maxFlightTicks = 40;
  }
}
