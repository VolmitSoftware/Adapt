package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Rift, second ability: a plain ender pearl thrown while your Shadow Decoy stands sends the decoy where
 * the pearl lands instead of you, as Ender Taglock sends a tagged mob, and the hunters follow it. Once per decoy.
 */
public final class PearlDecoy extends PairAbility<PearlDecoy.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  private final Map<UUID, Throw> pearls = new ConcurrentHashMap<>();
  private final Map<UUID, Long> keepPlayer = new ConcurrentHashMap<>();
  private final Set<UUID> sent = ConcurrentHashMap.newKeySet();

  public PearlDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    if (e.isCancelled() || !ENDER_PEARL.equals(pearl.type()) || !(pearl.shooter() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef decoy = StealthKit.decoy(player);
    if (decoy != null && !sent.contains(decoy.uuid())) {
      pearls.put(pearl.uuid(), new Throw(player, decoy));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileHitEvent e) {
    Throw thrown = pearls.remove(e.projectile().uuid());
    if (thrown == null) {
      return;
    }
    Loc landing = e.hitBlock() != null && e.hitFace() != null
        ? e.hitBlock().relative(e.hitFace()).center().add(0, -0.5D, 0) : e.projectile().location();
    if (fire(thrown.owner(), null, landing, false, new Landing(thrown.decoy(), landing))) {
      e.projectile().remove();
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerTeleportEvent e) {
    if (e.cause() != TeleportCause.ENDER_PEARL) {
      return;
    }
    Long until = keepPlayer.remove(e.player().uuid());
    if (until != null && System.currentTimeMillis() <= until) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    keepPlayer.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    PlayerRef player = use.player();
    EntityRef standing = StealthKit.decoy(player);
    if (landing == null || standing == null || !standing.uuid().equals(landing.decoy().uuid())) {
      return Outcome.MISSED;
    }
    double range = byLevel(getConfig().rangeByLevel, use.level());
    Loc from = standing.location();
    if (!from.sameWorld(landing.at()) || from.distanceSquared(landing.at()) > range * range) {
      return Outcome.MISSED;
    }
    keepPlayer.put(player.uuid(), System.currentTimeMillis() + getConfig().keepMillis);
    sent.add(standing.uuid());
    if (sent.size() > getConfig().maxRememberedDecoys) {
      sent.clear();
      sent.add(standing.uuid());
    }
    standing.teleport(landing.at().withRotation(from.yaw(), 0F), TeleportCause.PLUGIN);
    cue(from.add(0, 1, 0), FxCue.of(StealthDeclarations.cue("pearl_rift")), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.REVERSE_PORTAL, 10, 0.3D));
    Loc arrival = landing.at().add(0, 1, 0);
    cue(arrival, new FxCue(StealthDeclarations.cue("pearl_land"), StealthFx.toward(arrival, from.add(0, 1, 0)).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.PORTAL, 12, 0.4D));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    pearls.clear();
    keepPlayer.clear();
    sent.clear();
    super.unregister();
  }

  private record Throw(PlayerRef owner, EntityRef decoy) {
  }

  private record Landing(EntityRef decoy, Loc at) {
  }

  @ConfigDescription("A pearl thrown while your decoy stands sends the decoy where it lands instead of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest the decoy can be sent at levels 1, 2 and 3, in blocks.", impact = "Higher values send it farther.")
    double[] rangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "How long after the landing your own pearl teleport is held back, in milliseconds.", impact = "Raise it if lag lets the pearl move you.")
    long keepMillis = 1_000L;
    @ConfigDoc(value = "Decoys remembered as already sent before the record is cleared.", impact = "Bounds memory.")
    int maxRememberedDecoys = 1024;
  }
}
