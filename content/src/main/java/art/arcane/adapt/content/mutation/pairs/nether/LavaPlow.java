package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaRetort;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Nether leading Blocking, first ability: stride across lava with your shield raised and it pushes a wave ahead of
 * you that sets mobs burning and throws them back.
 */
public final class LavaPlow extends PairAbility<LavaPlow.Config> {
  public LavaPlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
    requires(Hellwalker.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().waveByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().burnTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (e.changedPosition() && player.isBlocking() && player.foodLevel() > 0 && getActiveLevel(player) > 0
        && NetherKit.striding(player)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int wave = byLevel(getConfig().waveByLevel, use.level());
    Vec3 ahead = player.location().direction().withY(0D);
    if (ahead.lengthSquared() <= 1.0E-6D) {
      return Outcome.MISSED;
    }
    ahead = ahead.normalize();
    Vec3 origin = player.location().position();
    double reach = wave + 1.5D;
    int hit = 0;
    for (EntityRef nearby : player.nearbyEntities(reach, 2D, reach)) {
      if (!(nearby instanceof LivingRef target) || target instanceof PlayerRef || !canDamageTarget(player, target)) {
        continue;
      }
      Vec3 to = target.location().position().subtract(origin).withY(0D);
      double along = to.dot(ahead);
      double side = to.subtract(ahead.multiply(along)).length();
      if (along <= 0D || along > reach || side > getConfig().halfWidth) {
        continue;
      }
      NetherMagmaRetort.burn(target, byLevel(getConfig().burnTicksByLevel, use.level()));
      target.setVelocity(ahead.multiply(getConfig().knockback).withY(getConfig().lift));
      hit++;
    }
    if (hit <= 0) {
      return Outcome.MISSED;
    }
    player.setFoodLevel(Math.max(0, player.foodLevel() - getConfig().foodCost));
    Loc front = player.location().add(ahead.multiply(1.5D));
    NetherKit.shock(front, reach, getConfig().knockback, player);
    cue(front, new FxCue(NetherDeclarations.Cues.LAVA_PLOW, FxArgs.builder()
            .vector("ahead", ahead).number("width", getConfig().halfWidth * 2D).number("reach", reach).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          Looks.waveRig(this, front, 0.3D, wave + 1D, 10, ElementLooks.EMBER, FxKind.AESTHETIC, player);
          ElementLooks.flamesRig(this, front, 0.6D, 0.5D, false, 10, FxKind.AESTHETIC, player);
          fx.sound(Sounds.BLOCK_LAVA_POP, 0.8F, 0.8F);
        });

    return Outcome.INSTANT;
  }

  @ConfigDescription("Striding over lava with your shield up pushes a burning wave ahead of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Length of the wave ahead of you in blocks, at levels 1, 2 and 3.", impact = "Higher values reach mobs further ahead.")
    int[] waveByLevel = {1, 2, 3};
    @ConfigDoc(value = "How long struck mobs burn, in ticks, at levels 1, 2 and 3.", impact = "Higher values burn them longer.")
    int[] burnTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Half the wave's width in blocks.", impact = "Higher values catch mobs further to the side.")
    double halfWidth = 1.5D;
    @ConfigDoc(value = "Speed the wave throws mobs back with.", impact = "Higher values throw them further.")
    double knockback = 0.9D;
    @ConfigDoc(value = "Upward speed the wave adds.", impact = "Higher values toss mobs higher.")
    double lift = 0.35D;
    @ConfigDoc(value = "Hunger each wave costs.", impact = "Higher values make plowing hungrier.")
    int foodCost = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{3000L, 3000L, 3000L};
    }
  }
}
