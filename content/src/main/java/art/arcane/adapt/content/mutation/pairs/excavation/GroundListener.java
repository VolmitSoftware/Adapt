package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Excavation leading Hunter, second ability: a shovel dig also listens for hostile mobs hidden in the rock and caves
 * near you, outlining the ones you cannot see for two seconds.
 */
public final class GroundListener extends PairAbility<GroundListener.Config> {
  private static final Id GLOWING = Id.minecraft("glowing");
  private static final Rgb HOSTILE_RED = new Rgb(220, 70, 60);
  public GroundListener(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sculk_sensor"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (Digging.shovelDig(e) && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, e.block().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    int marked = 0;
    for (EntityRef entity : player.world().nearbyEntities(player.location().position(), radius, radius, radius)) {
      if (marked >= getConfig().maxMarks) {
        break;
      }
      if (entity instanceof LivingRef living && Digging.hostile(living) && !player.hasLineOfSight(living)
          && ExcavationFidelity.outline(getId().toString(), player, living, HOSTILE_RED, getConfig().glowTicks)) {
        ExcavationFidelity.cue(this, living.location(), "ground_listener", FxArgs.EMPTY, FxPriority.COMBAT,
            FxKind.FUNCTIONAL, player, (FxEmitter ignored) -> {
            });
        marked++;
      } else if (entity instanceof LivingRef living && Digging.hostile(living) && !player.hasLineOfSight(living)
          && !living.isGlowing()) {
        living.addEffect(EffectInstance.of(GLOWING, getConfig().glowTicks, 0).withParticles(false));
        marked++;
      }
    }
    return marked > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Shovel digs outline hidden hostiles near you for a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you searched at levels 1, 2 and 3.", impact = "Higher values hear farther.")
    double[] radiusByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Ticks a heard mob stays outlined.", impact = "Higher values keep it lit longer.")
    int glowTicks = 40;
    @ConfigDoc(value = "Most mobs one listen outlines.", impact = "Higher values show more of a crowd.")
    int maxMarks = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{3000L, 3000L, 3000L};
    }
  }
}
