package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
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
  private static final Set<String> SOUL_FIRE = Set.of("soul_fire", "soul_campfire");
  private static final Id SOUL_VALLEY = Id.minecraft("soul_sand_valley");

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
    Fire fire = cloud == null ? Fire.NONE : fireNear(cloud.center());
    if (cloud == null || !(cloud.center().world().environment() == Environment.NETHER || fire != Fire.NONE)) {
      return Outcome.MISSED;
    }
    boolean soul = fire == Fire.SOUL || SOUL_VALLEY.equals(cloud.center().world().blockAt(cloud.center()).biome());
    int fireTicks = (int) (byLevel(getConfig().fireMillisByLevel, use.level()) / 50L);
    int shieldTicks = (int) (byLevel(getConfig().fireResistanceMillisByLevel, use.level()) / 50L);
    PlayerRef thrower = cloud.thrower();
    FxArgs.Builder look = FxArgs.builder().id("ammo", cloud.ammo()).flag("ember", true);
    if (soul) {
      look.flag("soul", true);
    }
    cloud.look(look.build());
    Fx.now(this, cloud.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, thrower)
        .sound(Sounds.ITEM_FIRECHARGE_USE, 0.5F, 0.8F);
    FxCue pulse = new FxCue(StealthDeclarations.cue("ember_pulse"), FxArgs.builder()
        .number("radius", cloud.radius()).flag("soul", soul).build());
    double floor = -cloud.radius() * 0.5D;
    cloud.each((int left) -> {
      for (LivingRef inside : cloud.occupants(getConfig().maxTargets)) {
        if (inside.uuid().equals(thrower.uuid())) {
          inside.addEffect(EffectInstance.of(FIRE_RESISTANCE, shieldTicks, 0).withParticles(false));
        } else if (!(inside instanceof PlayerRef) && canDamageTarget(thrower, inside)) {
          inside.setFireTicks(Math.max(inside.fireTicks(), fireTicks));
        }
      }
      cue(cloud.center(), pulse, FxPriority.GAMEPLAY, FxKind.AESTHETIC, thrower,
          (FxEmitter fx) -> fx.burst(Particles.SMOKE, 1, cloud.radius() * 0.18D)
              .particle(soul ? Particles.SOUL_FIRE_FLAME : Particles.FLAME, 1, 0D, floor, 0D,
                  cloud.radius() * 0.35D, 0.01D));
    });
    return Outcome.INSTANT;
  }

  private Fire fireNear(Loc center) {
    BlockRef middle = center.world().blockAt(center);
    int reach = getConfig().fireReach;
    Fire found = Fire.NONE;
    for (int x = -reach; x <= reach; x++) {
      for (int y = -reach; y <= reach; y++) {
        for (int z = -reach; z <= reach; z++) {
          Id type = middle.relative(x, y, z).type();
          if (type != null && type.isMinecraft() && FIRE.contains(type.path())) {
            if (SOUL_FIRE.contains(type.path())) {
              return Fire.SOUL;
            }
            found = Fire.PLAIN;
          }
        }
      }
    }
    return found;
  }

  private enum Fire {
    NONE, PLAIN, SOUL
  }

  @ConfigDescription("A Smoke Pellet cloud in the Nether or near fire sets mobs alight and fireproofs you inside.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Burn time put on mobs in the cloud at levels 1, 2 and 3, in milliseconds.", impact = "Higher values burn hunters longer.")
    long[] fireMillisByLevel = {1_000L, 2_000L, 3_000L};
    @ConfigDoc(value = "Fire Resistance you get in the cloud at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you fireproof longer after leaving it.")
    long[] fireResistanceMillisByLevel = {8000L, 12_000L, 16_000L};
    @ConfigDoc(value = "Reach in blocks around the cloud searched for fire or lava outside the Nether.", impact = "Higher values light clouds farther from fire but scan more.")
    int fireReach = 2;
    @ConfigDoc(value = "Most creatures affected on each pulse.", impact = "Bounds work in crowded clouds.")
    int maxTargets = 32;
  }
}
