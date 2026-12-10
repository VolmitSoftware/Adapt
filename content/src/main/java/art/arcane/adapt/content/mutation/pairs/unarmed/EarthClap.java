package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import art.arcane.adapt.platform.world.BlockStateRef;
import java.util.ArrayList;
import java.util.List;

/**
 * Unarmed leading Excavation, first ability: a Shockwave Clap on soft ground tears blocks out in front of you and throws
 * them as Clod Hurler clods at the creatures in the cone.
 */
public final class EarthClap extends ClapAbility<EarthClap.Config> {
  private static final double CLOD_SPEED = 0.9D;
  public EarthClap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().clodShareByLevel, level), 0), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockRef ground = player.world().blockAt(player.location()).relative(BlockFace.DOWN);
    if (!ExcavationSoftFall.isSoftGround(ground.type())) {
      return Outcome.MISSED;
    }
    List<BlockStateRef> states = new ArrayList<>();
    List<BlockRef> torn = tear(player, byLevel(getConfig().blocksByLevel, use.level()), states);
    if (torn.isEmpty()) {
      return Outcome.MISSED;
    }
    List<LivingRef> targets = inCone(player);
    double damage = getConfig().clodDamage * byLevel(getConfig().clodShareByLevel, use.level());
    for (int i = 0; i < torn.size() && !targets.isEmpty(); i++) {
      LivingRef target = targets.get(i % targets.size());
      if (!hurl(player, states.get(i), torn.get(i).center(), target, damage)) {
        AbilityDamage.repeat(target, damage, player);
      }
    }
    release(player, 0D);
    return Outcome.INSTANT;
  }

  /** Throws a torn clod at {@code target}, dealing {@code damage} when it really strikes; false where it cannot. */
  private boolean hurl(PlayerRef player, BlockStateRef clod, Loc from, LivingRef target, double damage) {
    Loc start = from.add(0D, 1D, 0D);
    Vec3 velocity = target.eyeLocation().position().subtract(start.position()).normalize().multiply(CLOD_SPEED);
    return ThrownPort.current().throwBlock(player, clod, start, velocity, ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK)
        .onHit((ThrownHit hit) -> {
          if (hit.entity() != null && hit.entity().uuid().equals(target.uuid())) {
            AbilityDamage.repeat(target, damage, player);
          }
        }).build()).isPresent();
  }

  private List<BlockRef> tear(PlayerRef player, int most, List<BlockStateRef> states) {
    List<BlockRef> torn = new ArrayList<>(most);
    Loc feet = player.location();
    Vec3 look = UnarmedKit.flatLook(player);
    for (int distance = 1; distance <= getConfig().tearReach && torn.size() < most; distance++) {
      for (int side = -1; side <= 1 && torn.size() < most; side++) {
        Loc at = feet.add(look.multiply(distance)).add(-look.z() * side, -1D, look.x() * side);
        BlockRef block = at.world().blockAt(at);
        if (ExcavationSoftFall.isSoftGround(block.type()) && !Mutations.farmed(block) && !torn.contains(block)
            && canBlockBreak(player, block.location())) {
          cue(block.center(), FxCue.of(UnarmedDeclarations.cue("clap")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
              (FxEmitter fx) -> fx
              .particle(Particles.blockCrack(block.state()), 8, 0.3D, 0.3D, 0.3D, 0.1D, 0D));
          states.add(block.state());
          block.breakNaturally(AdaptApi.platform().host().items().empty());
          torn.add(block);
        }
      }
    }
    return torn;
  }

  @ConfigDescription("A Shockwave Clap on soft ground tears blocks out of the cone and throws them as clods.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Blocks torn out at levels 1, 2 and 3.", impact = "Higher values throw more clods.")
    int[] blocksByLevel = {2, 4, 6};
    @ConfigDoc(value = "Share of a Clod Hurler clod's damage each clod deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] clodShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Damage of one Clod Hurler clod.", impact = "Match it to Clod Hurler's damage.")
    double clodDamage = 4D;
    @ConfigDoc(value = "Blocks ahead the clap tears ground from.", impact = "Higher values tear farther out.")
    int tearReach = 3;
  }
}
