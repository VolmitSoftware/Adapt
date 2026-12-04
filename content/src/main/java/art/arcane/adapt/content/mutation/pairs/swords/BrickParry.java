package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Swords leading Architect, second ability: a block placed between you and an attacker just before its swing lands
 * takes the hit as a block would, and arms your Riposte Window.
 */
public final class BrickParry extends PairAbility<BrickParry.Config> {
  private final Map<UUID, Placement> placements = new ConcurrentHashMap<>();

  public BrickParry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0) {
      Vec3 center = e.block().location().position().add(0.5D, 0.5D, 0.5D);
      placements.put(player.uuid(), new Placement(center, System.currentTimeMillis()));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof LivingRef attacker)
        || (e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK)
        || getActiveLevel(player) <= 0 || Ripostes.riposteLevel(player) <= 0) {
      return;
    }
    Placement placement = placements.get(player.uuid());
    if (placement == null
        || System.currentTimeMillis() - placement.at() > byLevel(getConfig().windowMillisByLevel, getActiveLevel(player))
        || !between(placement.center(), attacker.location().position().add(0D, attacker.height() * 0.5D, 0D),
        player.location().position().add(0D, 0.9D, 0D))) {
      return;
    }
    if (fire(player, attacker, attacker.location(), false, e)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    placements.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    SwordsRiposteWindow riposte = SwordsKit.riposteWindow();
    int riposteLevel = Ripostes.riposteLevel(player);
    if (riposte == null || riposteLevel <= 0 || !SwordsKit.armRiposte(player, riposte.getWindowMillis(riposteLevel))) {
      return Outcome.MISSED;
    }
    Placement placement = placements.remove(player.uuid());
    if (placement != null) {
      cue(player.location().withPosition(placement.center()), new FxCue(SwordsDeclarations.CUE_BRICK_PARRY, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
          .particle(Particles.CRIT, 10, 0.3D, 0.3D, 0.3D, 0.2D, 0D));
    }
    return Outcome.INSTANT;
  }

  /** Whether {@code block} sits between {@code from} and {@code to}, within a block of the line joining them. */
  static boolean between(Vec3 block, Vec3 from, Vec3 to) {
    Vec3 line = to.subtract(from);
    double length = line.lengthSquared();
    if (length < 1.0E-6D) {
      return false;
    }
    double along = block.subtract(from).dot(line) / length;
    if (along <= 0D || along >= 1D) {
      return false;
    }
    Vec3 nearest = from.add(line.multiply(along));
    return nearest.distanceSquared(block) <= 1D;
  }

  private record Placement(Vec3 center, long at) {
  }

  @ConfigDescription("A block placed between you and an attacker just before its swing takes the hit and arms your riposte.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds before a swing lands in which the placement counts, at levels 1, 2 and 3.", impact = "Higher values make the timing easier.")
    long[] windowMillisByLevel = {300L, 400L, 500L};

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
