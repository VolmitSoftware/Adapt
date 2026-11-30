package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.platform.world.WorldRef;

/** Golemancy leading Nether, second ability: your Breaker golems work faster in the Nether. */
public final class BasaltBreakers extends PairAbility<BasaltBreakers.Config> {
  private final GolemWorkSpeed.Source speed = new GolemWorkSpeed.Source() {
    @Override
    public String id() {
      return "golemancy-nether-basalt-breakers";
    }

    @Override
    public double intervalMultiplier(GolemHandle handle) {
      return multiplier(handle);
    }
  };

  public BasaltBreakers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("basalt"));
    GolemWorkSpeed.register(speed);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fasterByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    GolemWorkSpeed.unregister(speed);
    super.unregister();
  }

  /** How much shorter each break takes for this golem: below 1 for a Breaker of a holder in the Nether, else 1. */
  double multiplier(GolemHandle handle) {
    if (!Golems.runs(handle, GolemCoreType.BREAKER)) {
      return 1D;
    }
    WorldRef world = handle.entity().world();
    PlayerRef owner = world == null || world.environment() != Environment.NETHER ? null : Golems.owner(handle);
    int level = owner == null ? 0 : getActiveLevel(owner);
    return level <= 0 ? 1D : 1D / (1D + byLevel(getConfig().fasterByLevel, level));
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("Your Breaker golems break basalt, blackstone and netherrack faster in the Nether.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much faster Breakers work in the Nether at levels 1, 2 and 3. 0.25 is 25% faster.", impact = "Higher values clear Nether rock faster.")
    double[] fasterByLevel = {0.25D, 0.5D, 0.75D};
  }
}
