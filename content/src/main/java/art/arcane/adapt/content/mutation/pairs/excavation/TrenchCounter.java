package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Blocking, first ability: digging soft ground with a shield in the off hand banks counter stacks,
 * and the next clod that lands spends them all for extra damage and a shove per stack.
 */
public final class TrenchCounter extends PairAbility<TrenchCounter.Config> {
  private final Map<UUID, Integer> dug = new ConcurrentHashMap<>();
  private final Clods.Pending pending = new Clods.Pending();

  public TrenchCounter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksPerStackByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damagePerStackByLevel, level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (Digging.shovelDig(e) && BlockingShields.isShield(player.inventory().offHand()) && !Mutations.farmed(e.block())
        && getActiveLevel(player) > 0) {
      int cap = getConfig().maxStacks * byLevel(getConfig().blocksPerStackByLevel, getActiveLevel(player));
      dug.merge(player.uuid(), 1, (Integer a, Integer b) -> Math.min(cap, a + b));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit == null || getActiveLevel(hit.owner()) <= 0) {
      return;
    }
    int stacks = dug.getOrDefault(hit.owner().uuid(), 0)
        / Math.max(1, byLevel(getConfig().blocksPerStackByLevel, getActiveLevel(hit.owner())));
    if (stacks > 0) {
      pending.mark(hit, stacks);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    double stacks = pending.take(e);
    if (!Double.isNaN(stacks) && e.damager() instanceof PlayerRef owner) {
      fire(owner, e.entity(), e.entity().location(), false, new Spend(e, (int) stacks));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    dug.remove(e.player().uuid());
    pending.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Spend spend = context(Spend.class);
    if (spend == null || spend.stacks() <= 0) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    dug.remove(player.uuid());
    EntityDamageByEntityEvent e = spend.event();
    e.setDamage(e.damage() + (spend.stacks() * byLevel(getConfig().damagePerStackByLevel, use.level())));
    Vec3 away = e.entity().location().position().subtract(player.location().position()).withY(0D);
    if (away.lengthSquared() > 0.01D) {
      double push = Math.min(getConfig().maxShove, spend.stacks() * getConfig().shovePerStack);
      Vec3 shove = away.normalize().multiply(push).withY(0.2D);
      AdaptApi.scheduler().runEntity(e.entity(), () -> e.entity().setVelocity(shove), 1L);
    }
    cue(e.entity().location().add(0D, 1D, 0D), new FxCue(Id.adapt("excavation/trench_shove"), FxArgs.builder().integer("stacks", spend.stacks()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .particle(Particles.CRIT, 6 + (spend.stacks() * 2), 0, 0.3D, 0, 0.3D, 0.1D)
            .sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.3F));
    return Outcome.INSTANT;
  }

  private record Spend(EntityDamageByEntityEvent event, int stacks) {
  }

  @ConfigDescription("Digging with a shield in the off hand banks stacks the next clod spends for damage and a shove.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks dug per counter stack at levels 1, 2 and 3.", impact = "Lower values bank stacks faster.")
    int[] blocksPerStackByLevel = {8, 6, 4};
    @ConfigDoc(value = "Extra clod damage per stack spent at levels 1, 2 and 3.", impact = "Higher values make a banked clod hit harder.")
    double[] damagePerStackByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most stacks that can be banked at once.", impact = "Higher values let long digs bank a bigger hit.")
    int maxStacks = 5;
    @ConfigDoc(value = "Shove speed added per stack spent.", impact = "Higher values knock the target farther.")
    double shovePerStack = 0.25D;
    @ConfigDoc(value = "Strongest shove one clod can give.", impact = "Higher values allow bigger knockbacks.")
    double maxShove = 1.2D;
  }
}
