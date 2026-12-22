package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/** Hunter leading Nether, second ability: clean kills of blazes, ghasts and wither skeletons drop their rare loot more often. */
public final class NetherTrophies extends PairAbility<NetherTrophies.Config> {
  public NetherTrophies(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_rod"));
    requires(StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || rare(victim.type()) == null || getActiveLevel(killer) <= 0 || !HunterKit.cleanKill(e, killer)) {
      return;
    }
    fire(killer, victim, null, Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    Id rare = e == null ? null : rare(e.entity().type());
    if (rare == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    e.drops().add(AdaptApi.platform().host().items().create(rare));
    LivingRef victim = e.entity();
    cue(victim.location().add(0D, victim.height() * 0.5D, 0D), FxCue.of(HunterPairCues.NETHER_TROPHIES), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter
        .burst(Particles.FLAME, 8, 0.3D));
    return Outcome.INSTANT;
  }

  private static @Nullable Id rare(Id type) {
    return switch (type.isMinecraft() ? type.path() : "") {
      case "blaze" -> Id.minecraft("blaze_rod");
      case "ghast" -> Id.minecraft("ghast_tear");
      case "wither_skeleton" -> Id.minecraft("wither_skeleton_skull");
      default -> null;
    };
  }

  @ConfigDescription("Clean kills of blazes, ghasts and wither skeletons can drop a blaze rod, ghast tear or wither skull.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the extra rare drop at levels 1, 2 and 3.", impact = "Higher values drop rare loot more often.")
    double[] chanceByLevel = {0.15D, 0.25D, 0.4D};
  }
}
