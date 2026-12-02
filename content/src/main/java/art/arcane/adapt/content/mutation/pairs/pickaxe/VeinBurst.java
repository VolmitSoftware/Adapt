package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Pickaxes leading Kinetics, third ability: the last ore of a Veinminer chain bursts, throwing nearby mobs away. */
public final class VeinBurst extends PairAbility<VeinBurst.Config> {
  private final Map<UUID, Loc> last = new ConcurrentHashMap<>();

  public VeinBurst(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("firework_star"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (!PickaxeSignals.veinBreak(e) || getActiveLevel(player) <= 0) {
      return;
    }
    if (last.put(player.uuid(), e.block().center()) == null) {
      AdaptApi.scheduler().runEntity(player, () -> burst(player), 1);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    last.remove(e.player().uuid());
  }

  private void burst(PlayerRef player) {
    Loc at = last.remove(player.uuid());
    if (at != null) {
      fire(player, null, at, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.at();
    if (at == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    Vec3 origin = player.location().position();
    int thrown = 0;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (!entity.has(EntityTrait.MONSTER) || !entity.isValid() || !canPVE(player, entity)) {
        continue;
      }
      Vec3 away = entity.location().position().subtract(origin).withY(0D);
      Vec3 push = away.lengthSquared() < 1.0E-4D ? new Vec3(0D, 0D, 0D) : away.normalize().multiply(getConfig().strength);
      entity.setVelocity(push.withY(getConfig().lift));
      thrown++;
    }
    if (ShockPort.current().available()
        && ShockPort.current().shock(at, new ShockSpec(radius, getConfig().strength, Math.max(2, (int) Math.ceil(radius / 2D)), player))) {
      return thrown > 0 ? Outcome.INSTANT : Outcome.MISSED;
    }
    fx(at, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.GUST, 1, 0, 0, 0, 0D, 0D)
        .sound(Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.7F, 1.1F);
    return thrown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("The last ore of a Veinminer chain bursts like a Windburst, throwing nearby mobs away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Burst radius in blocks at levels 1, 2 and 3.", impact = "Higher values throw mobs from farther away.")
    double[] radiusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Horizontal speed given to each thrown mob.", impact = "Higher values throw mobs farther.")
    double strength = 1.2D;
    @ConfigDoc(value = "Upward speed given to each thrown mob.", impact = "Higher values lift mobs higher.")
    double lift = 0.45D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
