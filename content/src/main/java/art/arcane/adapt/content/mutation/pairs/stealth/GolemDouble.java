package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Golemancy, first ability: a Shadow Decoy wraps your nearest golem instead of leaving a copy. The
 * hunters around you go for the golem, which takes less damage for a few seconds, and the swap hands key trades places
 * with it as Decoy Swap would with the decoy.
 */
public final class GolemDouble extends PairAbility<GolemDouble.Config> {
  private final DecoyWatch watch = new DecoyWatch();
  private final Map<UUID, Double> guarded = new ConcurrentHashMap<>();
  private final Map<UUID, Wrap> wraps = new ConcurrentHashMap<>();

  public GolemDouble(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().reductionByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().wrapMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef decoy = watch.spawned(player);
    GolemHandle golem = decoy == null ? null
        : OwnedGolems.nearest(player, player.location(), getConfig().golemRadius, (GolemHandle handle) -> true);
    if (golem != null && golem.entity() != null) {
      fire(player, golem.entity(), golem.entity().location(), false, decoy);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    Double reduction = guarded.get(e.entity().uuid());
    if (reduction != null && !e.isCancelled()) {
      e.setDamage(e.damage() * (1D - reduction));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    Wrap wrap = wraps.get(player.uuid());
    if (wrap == null || System.currentTimeMillis() > wrap.until() || !wrap.golem().isValid()) {
      return;
    }
    e.setCancelled(true);
    wraps.remove(player.uuid(), wrap);
    Loc mine = player.location();
    Loc theirs = wrap.golem().location().withRotation(mine.yaw(), mine.pitch());
    player.teleport(theirs, TeleportCause.PLUGIN);
    wrap.golem().teleport(mine, TeleportCause.PLUGIN);
    fx(theirs.add(0, 1, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, player).burst(Particles.REVERSE_PORTAL, 10, 0.3D);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
    wraps.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef golem = use.target();
    EntityRef decoy = context(EntityRef.class);
    if (golem == null || decoy == null) {
      return Outcome.MISSED;
    }
    decoy.remove();
    long millis = byLevel(getConfig().wrapMillisByLevel, use.level());
    guarded.put(golem.uuid(), byLevel(getConfig().reductionByLevel, use.level()));
    wraps.put(player.uuid(), new Wrap(golem, System.currentTimeMillis() + millis));
    AdaptApi.scheduler().runEntity(golem, () -> guarded.remove(golem.uuid()), (int) (millis / 50L));
    for (EntityRef entity : StealthCore.nearbyEntities(player.location(), getConfig().aggroRadius,
        (EntityRef candidate) -> candidate instanceof MobRef && !candidate.uuid().equals(golem.uuid()))) {
      MobRef mob = (MobRef) entity;
      LivingRef current = mob.target();
      if (current != null && (current.uuid().equals(player.uuid()) || current.uuid().equals(decoy.uuid()))) {
        mob.setTarget(golem);
      }
    }
    fx(golem.location().add(0, 1.5D, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .burst(Particles.SQUID_INK, 12, 0.5D)
        .burst(Particles.SMOKE, 8, 0.5D);
    return Outcome.lasting(golem, (int) (millis / 50L));
  }

  @Override
  public void unregister() {
    watch.clear();
    guarded.clear();
    wraps.clear();
    super.unregister();
  }

  private record Wrap(LivingRef golem, long until) {
  }

  @ConfigDescription("Your decoy wraps your nearest golem, which draws the hunters and takes less damage for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of damage the wrapped golem is spared at levels 1, 2 and 3.", impact = "Higher values keep the golem standing longer.")
    double[] reductionByLevel = {0.25D, 0.4D, 0.5D};
    @ConfigDoc(value = "How long the golem stays wrapped at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep hunters on the golem longer.")
    long[] wrapMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Reach in blocks searched for your golem.", impact = "Higher values wrap golems farther away.")
    double golemRadius = 16D;
    @ConfigDoc(value = "Reach in blocks of the hunters sent at the golem.", impact = "Higher values turn more hunters.")
    double aggroRadius = 12D;
  }
}
