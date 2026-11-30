package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Unarmed leading Excavation, first ability: a Shockwave Clap on soft ground tears blocks out in front of you and throws
 * them as Clod Hurler clods at the creatures in the cone.
 */
public final class EarthClap extends ClapAbility<EarthClap.Config> {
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
    List<BlockRef> torn = tear(player, byLevel(getConfig().blocksByLevel, use.level()));
    if (torn.isEmpty()) {
      return Outcome.MISSED;
    }
    List<LivingRef> targets = inCone(player);
    double damage = getConfig().clodDamage * byLevel(getConfig().clodShareByLevel, use.level());
    for (int i = 0; i < torn.size() && !targets.isEmpty(); i++) {
      AbilityDamage.deal(targets.get(i % targets.size()), damage, player);
    }
    release(player, 0D);
    return Outcome.INSTANT;
  }

  private List<BlockRef> tear(PlayerRef player, int most) {
    List<BlockRef> torn = new ArrayList<>(most);
    Loc feet = player.location();
    Vec3 look = UnarmedKit.flatLook(player);
    for (int distance = 1; distance <= getConfig().tearReach && torn.size() < most; distance++) {
      for (int side = -1; side <= 1 && torn.size() < most; side++) {
        Loc at = feet.add(look.multiply(distance)).add(-look.z() * side, -1D, look.x() * side);
        BlockRef block = at.world().blockAt(at);
        if (ExcavationSoftFall.isSoftGround(block.type()) && !Mutations.farmed(block) && !torn.contains(block)
            && canBlockBreak(player, block.location())) {
          fx(block.center(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
              .particle(Particles.blockCrack(block.state()), 8, 0.3D, 0.3D, 0.3D, 0.1D, 0D);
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
