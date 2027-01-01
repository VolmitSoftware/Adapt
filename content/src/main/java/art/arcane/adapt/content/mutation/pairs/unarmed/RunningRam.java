package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Unarmed leading Kinetics, second ability: a Battering Charge hits harder the faster you run, as Charge Lance does. */
public final class RunningRam extends PairAbility<RunningRam.Config> {
  private final Map<UUID, Sample> samples = new ConcurrentHashMap<>();

  public RunningRam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxBonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (e.changedPosition() && e.to() != null && e.from().sameWorld(e.to())) {
      double dx = e.to().x() - e.from().x();
      double dz = e.to().z() - e.from().z();
      samples.put(e.player().uuid(), new Sample(Math.sqrt((dx * dx) + (dz * dz)), System.currentTimeMillis()));
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.damager() instanceof PlayerRef player && UnarmedKit.sprintPunch(player)
        && getActiveLevel(player) > 0 && speedShare(player) > 0D) {
      fire(player, null, e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    double share = speedShare(use.player());
    if (e == null || share <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + (share * byLevel(getConfig().maxBonusByLevel, use.level())));
    UnarmedFx.shock(e.entity().location(), 1D + (2D * share), share, use.player());
    return Outcome.INSTANT;
  }

  /** How far between a walk and a full dash the player's latest fresh speed sample sits, 0 to 1. */
  double speedShare(PlayerRef player) {
    Sample sample = samples.get(player.uuid());
    if (sample == null || System.currentTimeMillis() - sample.at() > getConfig().freshMillis) {
      return 0D;
    }
    double share = (sample.blocks() - getConfig().walkSpeed) / (getConfig().topSpeed - getConfig().walkSpeed);
    return Math.max(0D, Math.min(1D, share));
  }

  private record Sample(double blocks, long at) {
  }

  @ConfigDescription("A Battering Charge hits harder the faster you are moving.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most extra damage at full speed at levels 1, 2 and 3.", impact = "Higher values reward fast charges more.")
    double[] maxBonusByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Blocks per tick that count as walking, with no bonus.", impact = "Higher values need more speed for any bonus.")
    double walkSpeed = 0.2D;
    @ConfigDoc(value = "Blocks per tick that give the full bonus.", impact = "Lower values reach the full bonus sooner.")
    double topSpeed = 0.6D;
    @ConfigDoc(value = "Time a speed sample stays fresh, in milliseconds.", impact = "Higher values accept older samples.")
    long freshMillis = 750L;
  }
}
