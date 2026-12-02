package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationMotion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

/**
 * Excavation leading Agility, second ability: breaking soft blocks in front of you with a shovel while sprinting keeps
 * the sprint and its speed, so you come out of a dune still running. Wind Up's charge is its own and fused away in a
 * mutation, so the run is kept with a short burst of speed instead.
 */
public final class DiggingStride extends PairAbility<DiggingStride.Config> {
  private static final Id SPEED = Id.minecraft("speed");

  public DiggingStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().keptByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (player.isSprinting() && Digging.shovelDig(e) && ahead(player, e.block().center().position())
        && getActiveLevel(player) > 0) {
      fire(player, null, e.block().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    player.setSprinting(true);
    if (ExcavationFidelity.charge(player, ExcavationMotion.DIGGING_STRIDE, use.level(),
        Map.of("speed", 0.35D + (0.1D * use.level())), 1)) {
      return Outcome.INSTANT;
    }
    int ticks = (int) Math.round(getConfig().burstTicks * byLevel(getConfig().keptByLevel, use.level()));
    player.addEffect(EffectInstance.of(SPEED, Math.max(1, ticks), 0).withParticles(false));
    return Outcome.INSTANT;
  }

  /** Whether {@code block} lies in front of the player, inside a narrow cone along the look. */
  private static boolean ahead(PlayerRef player, Vec3 block) {
    Vec3 look = Vec3.fromRotation(player.location().yaw(), 0F);
    Vec3 to = block.subtract(player.location().position()).withY(0D);
    return to.lengthSquared() > 0.01D && look.withY(0D).normalize().dot(to.normalize()) > 0.5D;
  }

  @ConfigDescription("Sprinting shovel digs in front of you keep the run going.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the full speed burst a forward dig keeps at levels 1, 2 and 3.", impact = "Higher values keep more of your speed.")
    double[] keptByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Ticks of Speed a forward dig gives at the full share.", impact = "Higher values keep the burst longer.")
    int burstTicks = 30;
  }
}
