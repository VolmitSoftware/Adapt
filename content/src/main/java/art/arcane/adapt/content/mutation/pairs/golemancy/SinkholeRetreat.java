package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Excavation, third ability: a golem of yours that drops low on soft ground burrows in, cannot be
 * hurt, heals there for a few seconds, then climbs back out where it went down.
 */
public final class SinkholeRetreat extends PairAbility<SinkholeRetreat.Config> {
  private static final Rgb MOUND = new Rgb(120, 90, 60);
  private final Golems.Cooldowns golems = new Golems.Cooldowns();
  private final Map<UUID, Burrowed> burrowed = new ConcurrentHashMap<>();

  public SinkholeRetreat(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().buriedMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().healPerSecondByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    for (Burrowed hole : burrowed.values()) {
      surface(hole);
    }
    burrowed.clear();
    golems.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof MobRef body) || burrowed.containsKey(body.uuid())) {
      return;
    }
    GolemHandle golem = Golems.of(body).orElse(null);
    PlayerRef owner = golem == null ? null : Golems.owner(golem);
    if (owner == null || getActiveLevel(owner) <= 0 || !golems.ready(golem.id(), System.currentTimeMillis())) {
      return;
    }
    double after = body.health() - e.finalDamage();
    if (after <= 0D || after > body.maxHealth() * getConfig().lowHealthShare || !softGround(body)) {
      return;
    }
    fire(owner, null, body.location(), Mutations.farmed(owner, null), golem);
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    if (golem == null) {
      return Outcome.MISSED;
    }
    MobRef body = golem.entity();
    golems.start(golem.id(), System.currentTimeMillis(), getConfig().golemCooldownMillis);
    Loc surface = body.location();
    Burrowed hole = new Burrowed(body, surface, body.isInvulnerable());
    burrowed.put(body.uuid(), hole);
    long buried = byLevel(getConfig().buriedMillisByLevel, use.level());
    double heal = byLevel(getConfig().healPerSecondByLevel, use.level());
    cue(surface, new FxCue(GolemancyDeclarations.CUE_SINK, FxArgs.builder().integer("ticks", 20).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter.burst(Particles.POOF, 12, 0.6D));
    MarkPort.current().box(getId().toString(), "mound-" + body.uuid(), use.player(), new Loc(surface.world(), surface.blockX(),
        surface.blockY(), surface.blockZ()), new Vec3(1D, 0.2D, 1D), MarkStyle.outline(MOUND).filled(0.3F), (int) (buried / 50L));
    AdaptApi.scheduler().runEntity(body, () -> {
      body.setInvulnerable(true);
      body.teleport(surface.add(0, -getConfig().depth, 0), TeleportCause.PLUGIN);
    }, 1L);
    long seconds = Math.max(1L, buried / 1000L);
    for (long second = 1; second <= seconds; second++) {
      AdaptApi.scheduler().runEntity(body, () -> {
        if (burrowed.get(body.uuid()) == hole) {
          body.heal(heal);
        }
      }, second * 20L);
    }
    AdaptApi.scheduler().runEntity(body, () -> surface(hole), Math.max(2L, buried / 50L), () -> burrowed.remove(body.uuid(), hole));
    return Outcome.lasting(body, (int) Math.min(Integer.MAX_VALUE, buried / 50L));
  }

  private void surface(Burrowed hole) {
    if (!burrowed.remove(hole.body().uuid(), hole)) {
      return;
    }
    MobRef body = hole.body();
    body.teleport(hole.surface(), TeleportCause.PLUGIN);
    body.setInvulnerable(hole.wasInvulnerable());
  }

  private static boolean softGround(MobRef body) {
    Loc at = body.location();
    return at.world() != null && ExcavationSoftFall.isSoftGround(at.world().blockAt(at.blockX(), at.blockY() - 1, at.blockZ()).type());
  }

  private record Burrowed(MobRef body, Loc surface, boolean wasInvulnerable) {
  }

  @ConfigDescription("A golem of yours that drops low on soft ground burrows in, heals safely, then climbs back out.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the golem stays buried at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep it safe longer.")
    long[] buriedMillisByLevel = {8_000L, 6_000L, 5_000L};
    @ConfigDoc(value = "Health the buried golem heals each second at levels 1, 2 and 3.", impact = "Higher values bring it back healthier.")
    double[] healPerSecondByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Share of its maximum health below which a hit sends the golem under.", impact = "Higher values make golems retreat sooner.")
    double lowHealthShare = 0.25D;
    @ConfigDoc(value = "Time each golem waits before it can burrow again, in milliseconds.", impact = "Lower values let golems retreat more often.")
    long golemCooldownMillis = 60_000L;
    @ConfigDoc(value = "Blocks below the surface the golem sinks.", impact = "Higher values hide it deeper.")
    double depth = 1.5D;
  }
}
