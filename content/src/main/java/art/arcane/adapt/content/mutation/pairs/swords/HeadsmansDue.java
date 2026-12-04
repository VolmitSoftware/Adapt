package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsExecutionersEdge;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Vec3;

/** Swords leading Crafting, third ability: an Executioner's Edge kill on a skeleton, zombie or creeper can drop its head. */
public final class HeadsmansDue extends PairAbility<HeadsmansDue.Config> {
  private static final Map<Id, Id> HEADS = Map.of(
      Id.minecraft("skeleton"), Id.minecraft("skeleton_skull"),
      Id.minecraft("zombie"), Id.minecraft("zombie_head"),
      Id.minecraft("creeper"), Id.minecraft("creeper_head"));

  private final FallenKills kills = new FallenKills();

  public HeadsmansDue(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("skeleton_skull"));
    requires(SwordsExecutionersEdge.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    if (HEADS.containsKey(e.entity().type())) {
      kills.noteHit(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    if (head(victim.type()) == null) {
      return;
    }
    PlayerRef killer = kills.executioner(e);
    if (killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, victim.location().add(0, 0.5D, 0), Mutations.farmed(killer, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    Loc at = use.at();
    Id head = e == null ? null : head(e.entity().type());
    if (head == null || at == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    ItemRef dropped = AdaptApi.platform().host().items().create(head, 1);
    Vec3 hop = new Vec3(ThreadLocalRandom.current().nextDouble(-0.15D, 0.15D), 0.35D,
        ThreadLocalRandom.current().nextDouble(-0.15D, 0.15D));
    if (ThrownPort.current().available() && ThrownPort.current().throwItem(use.player(), dropped, at.add(0D, 1.4D, 0D),
        hop, ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_SKULL).spin(25D).keeps(dropped).build()).isPresent()) {
      return Outcome.INSTANT;
    }
    at.world().dropItemNaturally(at.position(), dropped);
    cue(at, new FxCue(SwordsPairCues.HEADSMANS_DUE, FxArgs.builder().vector("direction", use.player().location().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter.particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D));
    return Outcome.INSTANT;
  }

  static @Nullable Id head(Id species) {
    return HEADS.get(species);
  }

  @ConfigDescription("Executioner's Edge kills on skeletons, zombies and creepers can drop their heads.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an Executioner's Edge kill drops the head, at levels 1, 2 and 3.", impact = "Higher values drop more heads.")
    double[] chanceByLevel = {0.05D, 0.10D, 0.15D};
  }
}
