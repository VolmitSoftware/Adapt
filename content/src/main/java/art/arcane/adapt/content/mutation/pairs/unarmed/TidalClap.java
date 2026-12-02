package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** Unarmed leading Seaborne, second ability: a Shockwave Clap underwater pushes a wave that also washes items back. */
public final class TidalClap extends ClapAbility<TidalClap.Config> {
  public TidalClap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraBlocksByLevel, level), 0), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!player.isInWater()) {
      return Outcome.MISSED;
    }
    release(player, byLevel(getConfig().extraBlocksByLevel, use.level()) * getConfig().forcePerBlock);
    Loc origin = player.location();
    Vec3 look = origin.direction().normalize();
    double range = getConfig().range;
    int pulled = 0;
    for (EntityRef entity : origin.world().entitiesIn(Box.around(origin.position(), range, range, range),
        (EntityRef candidate) -> candidate instanceof ItemEntityRef)) {
      Vec3 to = entity.location().position().subtract(origin.position());
      if (pulled >= getConfig().maxItems || to.lengthSquared() < 1.0E-4D || look.dot(to.normalize()) < getConfig().coneDot) {
        continue;
      }
      entity.setVelocity(to.normalize().multiply(-getConfig().itemPull).withY(0.1D));
      pulled++;
    }
    cue(origin.add(look.multiply(1.5D)).add(0D, 1D, 0D), new FxCue(UnarmedDeclarations.cue("tidal"),
        UnarmedFx.facing(FxArgs.builder(), UnarmedKit.flatLook(player), 120D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.BUBBLE, 24, 0.8D, 0.5D, 0.8D, 0.2D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Shockwave Clap underwater carries creatures much further and washes loose items back to you.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Extra blocks of push underwater at levels 1, 2 and 3.", impact = "Higher values carry creatures farther.")
    double[] extraBlocksByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Push added per extra block.", impact = "Higher values make each extra block stronger.")
    double forcePerBlock = 0.25D;
    @ConfigDoc(value = "Speed loose items wash back toward you.", impact = "Higher values pull items in faster.")
    double itemPull = 0.6D;
    @ConfigDoc(value = "Most items one clap washes back.", impact = "Higher values gather more at once.")
    int maxItems = 16;
  }
}
