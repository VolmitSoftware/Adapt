package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/**
 * Taming leading Axes, third ability: damage Shared Pain passes to your pets is soaked up by your Bark Hide stacks
 * first, so a stocked woodsman spares his dogs.
 */
public final class BarkSharedPain extends PairAbility<BarkSharedPain.Config> {
  private static final double STACK_ABSORPTION = 4D;
  private final SharedPainWatch watch = new SharedPainWatch();

  public BarkSharedPain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    requires(BloodBond.ID, AxeBarkHide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().soakByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef owner && getActiveLevel(owner) > 0 && owner.absorption() >= STACK_ABSORPTION && PetEvents.level(AxeBarkHide.ID, owner) > 0) {
      watch.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef owner)) {
      return;
    }
    Map<LivingRef, Double> losses = watch.after(e);
    if (!losses.isEmpty() && !e.isCancelled()) {
      fire(owner, null, owner.location(), false, new Losses(losses));
    }
  }

  private record Losses(Map<LivingRef, Double> byPet) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Losses losses = context(Losses.class);
    PlayerRef owner = use.player();
    int stacks = (int) Math.floor(owner.absorption() / STACK_ABSORPTION);
    if (losses == null || stacks <= 0) {
      return Outcome.MISSED;
    }
    double soak = byLevel(getConfig().soakByLevel, use.level());
    double room = stacks * soak;
    double soaked = 0D;
    for (Map.Entry<LivingRef, Double> loss : losses.byPet().entrySet()) {
      double taken = Math.min(loss.getValue(), room - soaked);
      if (taken <= 0D) {
        break;
      }
      loss.getKey().heal(taken);
      soaked += taken;
    }
    int broken = (int) Math.ceil(soaked / soak);
    owner.setAbsorption(Math.max(0D, owner.absorption() - (broken * STACK_ABSORPTION)));
    GuardFx.layer(owner, LayerSpec.of(TamingDeclarations.LAYER_BARK).value(Math.max(0, stacks - broken)));
    cue(owner.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_BARK_SHED, FxArgs.EMPTY),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback.burst(Particles.WAX_OFF, 6, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your Bark Hide stacks soak up the damage Shared Pain passes to your pets.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shared damage one Bark Hide stack soaks before it breaks, at levels 1, 2 and 3.", impact = "Higher values spare pets more per stack.")
    double[] soakByLevel = {2D, 3D, 4D};
  }
}
