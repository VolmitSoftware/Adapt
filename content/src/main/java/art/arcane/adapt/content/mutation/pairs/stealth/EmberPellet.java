package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.Environment;

import java.util.Set;

/**
 * Stealth leading Nether, first ability: a Smoke Pellet cloud thrown in the Nether or near fire burns: mobs inside catch
 * fire, and you get Fire Resistance while you stand in it.
 */
public final class EmberPellet extends SmokeAbility<EmberPellet.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Set<String> FIRE = Set.of("fire", "soul_fire", "lava", "campfire", "soul_campfire",
      "magma_block");

  public EmberPellet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().fireMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().fireResistanceMillisByLevel, level), 0), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    SmokeThrow.Cloud cloud = context(SmokeThrow.Cloud.class);
    if (cloud == null || !(cloud.center().world().environment() == Environment.NETHER || nearFire(cloud.center()))) {
      return Outcome.MISSED;
    }
    int fireTicks = (int) (byLevel(getConfig().fireMillisByLevel, use.level()) / 50L);
    int shieldTicks = (int) (byLevel(getConfig().fireResistanceMillisByLevel, use.level()) / 50L);
    PlayerRef thrower = cloud.thrower();
    cloud.look(FxArgs.builder().id("ammo", cloud.ammo()).flag("ember", true).build());
    cloud.each((int left) -> {
      for (LivingRef inside : cloud.occupants(getConfig().maxTargets)) {
        if (inside.uuid().equals(thrower.uuid())) {
          inside.addEffect(EffectInstance.of(FIRE_RESISTANCE, shieldTicks, 0).withParticles(false));
        } else if (!(inside instanceof PlayerRef) && canDamageTarget(thrower, inside)) {
          inside.setFireTicks(Math.max(inside.fireTicks(), fireTicks));
        }
      }
      cue(cloud.center(), FxCue.of(StealthDeclarations.cue("pellet_burst")), FxPriority.GAMEPLAY, FxKind.AESTHETIC, thrower,
          (FxEmitter fx) -> fx.burst(Particles.SMOKE, 1, cloud.radius() * 0.18D));
    });
    return Outcome.INSTANT;
  }

  private boolean nearFire(Loc center) {
    BlockRef middle = center.world().blockAt(center);
    int reach = getConfig().fireReach;
    for (int x = -reach; x <= reach; x++) {
      for (int y = -reach; y <= reach; y++) {
        for (int z = -reach; z <= reach; z++) {
          Id type = middle.relative(x, y, z).type();
          if (type != null && type.isMinecraft() && FIRE.contains(type.path())) {
            return true;
          }
        }
      }
    }
    return false;
  }

  @ConfigDescription("A Smoke Pellet cloud in the Nether or near fire sets mobs alight and fireproofs you inside.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Burn time put on mobs in the cloud at levels 1, 2 and 3, in milliseconds.", impact = "Higher values burn hunters longer.")
    long[] fireMillisByLevel = {1_000L, 2_000L, 3_000L};
    @ConfigDoc(value = "Fire Resistance you get in the cloud at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you fireproof longer after leaving it.")
    long[] fireResistanceMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Reach in blocks around the cloud searched for fire or lava outside the Nether.", impact = "Higher values light clouds farther from fire but scan more.")
    int fireReach = 2;
    @ConfigDoc(value = "Most creatures affected on each pulse.", impact = "Bounds work in crowded clouds.")
    int maxTargets = 32;
  }
}
