package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordDuels;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Discovery leading Swords, third ability: World Armor's bonus counts for more while you fight one foe alone, as
 * Duelist's Focus does.
 */
public final class GroundTruth extends WorldArmorBonus<GroundTruth.Config> {
  static final Id CUE_TRUTH = Id.adapt("discovery/ground_truth");

  public GroundTruth(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(multiplier(level), 2), 1);
  }

  @Override
  protected double bonus(PlayerRef player, int level) {
    if (SwordDuels.countEngaged(player, getConfig().engageRadius) != 1) {
      return 0D;
    }
    return PairFinds.worldArmor(player) * (multiplier(level) - 1D);
  }

  /** The duel begins: one steel glint climbs the flank facing the foe; plain viewers see two crits there. */
  @Override
  protected void risingCue(PlayerRef player, boolean first) {
    EntityRef foe = first ? foe(player, getConfig().engageRadius) : null;
    if (foe == null) {
      return;
    }
    Loc feet = player.location();
    Vec3 toward = attackerSide(feet, foe.location());
    cue(player, new FxCue(CUE_TRUTH, FxArgs.builder().entity("foe", foe.uuid()).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.particle(Particles.CRIT, 2, toward.x() * 0.4D, 1.0D,
            toward.z() * 0.4D, 0.1D, 0D));
  }

  /** The nearest monster or other player in a survival or adventure game within {@code radius}, the duel's foe. */
  static @Nullable EntityRef foe(PlayerRef player, double radius) {
    Loc feet = player.location();
    EntityRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity.uuid().equals(player.uuid()) || !(entity.has(EntityTrait.MONSTER) || entity instanceof PlayerRef other
          && (other.gameMode() == GameMode.SURVIVAL || other.gameMode() == GameMode.ADVENTURE))) {
        continue;
      }
      double squared = entity.location().distanceSquared(feet);
      if (squared < best) {
        best = squared;
        nearest = entity;
      }
    }
    return nearest;
  }

  /** The level unit direction from the feet toward the foe; the player's own heading without one. */
  private static Vec3 attackerSide(Loc feet, Loc foe) {
    Vec3 flat = new Vec3(foe.x() - feet.x(), 0D, foe.z() - feet.z());
    return flat.lengthSquared() < 1.0E-6D ? Vec3.fromRotation(feet.yaw(), 0F) : flat.normalize();
  }

  double multiplier(int level) {
    return Math.max(1D, byLevel(getConfig().multiplierByLevel, level));
  }

  @ConfigDescription("World Armor's bonus counts for more while you fight one foe alone.")
  public static class Config extends WorldArmorBonus.Config {
    @ConfigDoc(value = "World Armor multiplier in a duel at levels 1, 2 and 3.", impact = "Higher values make you harder to hurt one on one.")
    double[] multiplierByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Radius in which foes count toward the duel, in blocks.", impact = "Higher values need a wider empty space for a duel.")
    double engageRadius = 8D;

    public Config() {
      updateMillis = 1000L;
    }
  }
}
