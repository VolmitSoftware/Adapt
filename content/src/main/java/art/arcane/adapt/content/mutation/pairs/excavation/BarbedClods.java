package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Excavation leading Axes, third ability: clods carry splinters that strip armor as Sunder stacks. */
public final class BarbedClods extends PairAbility<BarbedClods.Config> {
  private final Map<UUID, Integer> hits = new ConcurrentHashMap<>();
  private final AxeSunderMarks marks = new AxeSunderMarks(this, Id.adapt("excavation-barbed-clods"),
      (LivingRef target) -> {
      }, (PlayerRef player) -> {
      });

  public BarbedClods(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsPerStackByLevel, level), 1);
    statLore(v, byLevel(getConfig().maxStacksByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0) {
      fire(hit.owner(), hit.target(), hit.impact(), false, hit);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hits.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    marks.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    Clods.Hit hit = context(Clods.Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int count = hits.merge(player.uuid(), 1, Integer::sum);
    if (count < Math.max(1, byLevel(getConfig().hitsPerStackByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    hits.remove(player.uuid());
    marks.apply(player, hit.target(), byLevel(getConfig().maxStacksByLevel, use.level()), getConfig().shredPerStack,
        getConfig().toughnessShredRatio, getConfig().durationTicks);
    ExcavationFidelity.layer(hit.target(), "sunder_cracks", byLevel(getConfig().maxStacksByLevel, use.level()), null,
        getConfig().durationTicks);
    ExcavationFidelity.cue(this, hit.target().location().add(0D, 1D, 0D), "barb_shred", FxArgs.builder()
            .vector("direction", player.location().direction()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.CRIT, 6, 0, 0.3D, 0, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Clod hits strip armor from their target as Sunder stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Clod hits needed for one Sunder stack at levels 1, 2 and 3.", impact = "Lower values strip armor faster.")
    int[] hitsPerStackByLevel = {2, 1, 1};
    @ConfigDoc(value = "Most Sunder stacks clods can put on one mob at levels 1, 2 and 3.", impact = "Higher values let clods strip more armor.")
    int[] maxStacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Armor points stripped per stack.", impact = "Higher values make each stack count for more.")
    double shredPerStack = 1.5D;
    @ConfigDoc(value = "Share of the armor shred also taken from armor toughness.", impact = "Higher values strip toughness too.")
    double toughnessShredRatio = 0.5D;
    @ConfigDoc(value = "Ticks the stacks last after the last clod.", impact = "Higher values keep the armor stripped longer.")
    int durationTicks = 120;
  }
}
