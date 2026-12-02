package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Optional;

/** Nether leading Golemancy, second ability: when Blaze Leech feeds you, it also heals your golems near you. */
public final class EmberMending extends LeechAbility<EmberMending.Config> {
  public EmberMending(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().range, 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double heal = byLevel(getConfig().healByLevel, use.level());
    int healed = 0;
    for (GolemHandle handle : registry.get().loadedOf(player.uuid())) {
      MobRef golem = handle.entity();
      if (handle.isRetired() || golem == null || !golem.isValid() || golem.isDead() || golem.health() >= golem.maxHealth()
          || !NetherKit.within(player, golem, getConfig().range)) {
        continue;
      }
      golem.setHealth(Math.min(golem.maxHealth(), golem.health() + heal));
      cue(golem.location().add(0D, golem.height() * 0.6D, 0D),
          new FxCue(NetherDeclarations.Cues.EMBER_MEND, FxArgs.builder().entity("source", player.uuid()).build()),
          FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
          .burst(Particles.FLAME, 4, 0.3D));
      healed++;
    }
    return healed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Blaze Leech feeding you also heals your nearby golems.")
  public static class Config extends LeechAbility.Config {
    @ConfigDoc(value = "Health each nearby golem regains, at levels 1, 2 and 3.", impact = "Higher values mend golems faster.")
    double[] healByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How near your golems must be, in blocks.", impact = "Higher values mend golems further away.")
    double range = 8D;
  }
}
