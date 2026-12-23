package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Pickaxe, third ability: Breaker golems harden as they mine, gaining Stone Skin stacks and the
 * Resistance that comes with them while they keep working.
 */
public final class TemperedFrames extends PairAbility<TemperedFrames.Config> {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id STONE = Id.minecraft("smooth_stone");
  private static final String BREAK = "break";
  private static final double PLATE_GAP = 0.2D;
  private static final int PLATE_TICKS = 30;
  private final Map<UUID, Temper> tempers = new ConcurrentHashMap<>();

  public TemperedFrames(MutationSlot slot) {
    super(slot, Config.class, STONE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxStacksByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    tempers.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (BREAK.equals(e.task().type()) && Golems.runs(e.golem(), GolemCoreType.BREAKER) && getActiveLevel(e.owner()) > 0) {
      fire(e.owner(), null, e.at(), false, e.golem());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    if (golem == null || !Golems.awake(golem)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Temper before = tempers.get(golem.id());
    int stacks = before == null || now - before.at() > getConfig().decayMillis ? 1
        : Math.min(byLevel(getConfig().maxStacksByLevel, use.level()), before.stacks() + 1);
    tempers.put(golem.id(), new Temper(stacks, now));
    if (tempers.size() > 256) {
      tempers.values().removeIf((Temper temper) -> now - temper.at() > getConfig().decayMillis);
    }
    MobRef body = golem.entity();
    int amplifier = Math.min(getConfig().maxAmplifier, (stacks - 1) / Math.max(1, getConfig().stacksPerAmplifier));
    body.addEffect(EffectInstance.of(RESISTANCE, (int) (getConfig().decayMillis / 50L), amplifier));
    LayerPort.current().show(body, LayerSpec.of(GolemancyDeclarations.LAYER_STONE_PLATES).value(stacks)
        .forTicks((int) (getConfig().decayMillis / 50L)));
    if (before == null || before.stacks() != stacks) {
      cue(body.location().add(0, 1, 0), new FxCue(GolemancyDeclarations.CUE_TEMPER, FxArgs.builder().integer("stacks", stacks)
              .build()), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx.burst(Particles.CRIT, 4, 0.4D));
      if (!LayerPort.current().available()) {
        plate(body, stacks, use);
      }
      return Outcome.INSTANT;
    }
    return Outcome.MISSED;
  }

  /** Stone slabs standing up round the golem's frame, higher with every stack, that settle back into the ground. */
  private void plate(MobRef body, int stacks, BlockUse use) {
    double share = Math.min(1D, stacks / (double) byLevel(getConfig().maxStacksByLevel, use.level()));
    GearRigs.fence(this, body.location(), body.width() * 0.5D + PLATE_GAP, body.height() * (0.35D + 0.4D * share), STONE,
        PLATE_TICKS, FxKind.AESTHETIC, use.player(), GearRigs.EVERYONE);
  }

  private record Temper(int stacks, long at) {
  }

  @ConfigDescription("Breaker golems harden as they mine, gaining Stone Skin stacks and Resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Stone Skin stacks one golem builds at levels 1, 2 and 3.", impact = "Higher values let golems harden further.")
    int[] maxStacksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Time without a break after which a golem's stacks are lost, in milliseconds.", impact = "Higher values keep golems hard through pauses.")
    long decayMillis = 10_000L;
    @ConfigDoc(value = "Stacks needed for each Resistance level above the first.", impact = "Lower values give stronger Resistance sooner.")
    int stacksPerAmplifier = 2;
    @ConfigDoc(value = "Highest Resistance amplifier; 1 is Resistance II.", impact = "Higher values allow tougher golems.")
    int maxAmplifier = 1;
  }
}
