package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.tragoul.ServantRise;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Rift, second ability: servants raised while your ender pearl is in flight rise where it lands
 * instead of at your feet.
 */
public final class PearlGrave extends ServantRaiseAbility<PearlGrave.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  private final Map<UUID, Flight> flights = playerState();

  public PearlGrave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().servantsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    if (ENDER_PEARL.equals(pearl.type()) && pearl.shooter() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      flights.put(player.uuid(), new Flight(pearl.uuid(), new ArrayList<>()));
      Fx.attach(this, pearl, FxCue.of(TragOulDeclarations.CUE_PEARL_GRAVE), FxKind.AESTHETIC, player);
    }
  }

  @Override
  protected boolean ready(PlayerRef player) {
    return flights.containsKey(player.uuid());
  }

  @Override
  protected void raised(PlayerRef player, MobRef servant) {
    Flight flight = flights.get(player.uuid());
    if (flight == null) {
      return;
    }
    synchronized (flight) {
      if (flight.servants().size() < byLevel(getConfig().servantsByLevel, getActiveLevel(player))) {
        flight.servants().add(servant);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    ProjectileRef pearl = e.projectile();
    if (!ENDER_PEARL.equals(pearl.type()) || !(pearl.shooter() instanceof PlayerRef player)) {
      return;
    }
    Flight flight = flights.get(player.uuid());
    if (flight == null || !flight.pearl().equals(pearl.uuid())) {
      return;
    }
    flights.remove(player.uuid());
    Loc landing = e.hitBlock() != null && e.hitFace() != null
        ? e.hitBlock().relative(e.hitFace()).location().add(0.5D, 0D, 0.5D) : pearl.location();
    if (!flight.servants().isEmpty()) {
      fire(player, null, landing, false, flight);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Flight flight = context(Flight.class);
    Loc landing = use.at();
    if (flight == null || landing == null) {
      return Outcome.MISSED;
    }
    int moved = 0;
    for (MobRef servant : flight.servants()) {
      if (servant.isValid() && !servant.isDead() && servant.location().sameWorld(landing)) {
        if (!ServantRise.rise(this, servant, landing, use.player(), false)) {
          servant.teleport(landing, TeleportCause.PLUGIN);
        }
        moved++;
      }
    }
    if (moved == 0) {
      return Outcome.MISSED;
    }
    TragoulCues.play(this, landing.add(0, 0.5D, 0), TragOulDeclarations.CUE_PEARL_LANDING, FxArgs.EMPTY,
        FxPriority.GAMEPLAY, use.player(), (FxEmitter fx) -> fx
            .burst(Particles.PORTAL, 20, 0.5D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.8F, 0.6F));
    return Outcome.INSTANT;
  }

  private record Flight(UUID pearl, List<MobRef> servants) {
  }

  @ConfigDescription("Servants raised while your ender pearl flies rise where it lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Servants one pearl carries at levels 1, 2 and 3.", impact = "Higher values send more servants with one throw.")
    int[] servantsByLevel = {1, 1, 2};

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
