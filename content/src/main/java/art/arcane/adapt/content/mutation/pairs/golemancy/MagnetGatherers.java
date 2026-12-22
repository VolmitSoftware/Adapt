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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Golemancy leading Rift, third ability: Gatherer golems pull nearby drops to them on a pulse, as Void Magnet does. */
public final class MagnetGatherers extends PairAbility<MagnetGatherers.Config> {
  private static final int MAX_THREADS = 4;
  private static final Id PORTAL_FILL = Id.minecraft("block.end_portal_frame.fill");
  private final Map<UUID, Set<UUID>> pulledLast = new ConcurrentHashMap<>();
  public MagnetGatherers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    pulledLast.clear();
    super.unregister();
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    List<GolemHandle> gatherers = Golems.near(use.player(), getConfig().reach, (GolemHandle h) -> h.state().mode() == GolemMode.WORK
        && Golems.runs(h, GolemCoreType.GATHERER));
    double r = byLevel(getConfig().radiusByLevel, use.level());
    for (GolemHandle golem : gatherers.subList(0, Math.min(gatherers.size(), getConfig().maxGolems))) {
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> pull(use.player(), body, r));
    }
    return Outcome.MISSED;
  }

  private void pull(PlayerRef owner, MobRef body, double r) {
    List<Vec3> moved = new ArrayList<>();
    Set<UUID> pulled = new HashSet<>();
    for (EntityRef near : body.nearbyEntities(r, r, r)) {
      if (pulled.size() >= getConfig().maxItems) {
        break;
      }
      if (near instanceof ItemEntityRef item && item.isValid()) {
        Vec3 toward = body.location().add(0, 0.5D, 0).position().subtract(item.location().position());
        if (toward.length() > getConfig().closeEnough) {
          Vec3 velocity = toward.normalize().multiply(getConfig().pullSpeed);
          AdaptApi.scheduler().runEntity(item, () -> item.setVelocity(velocity));
          pulled.add(item.uuid());
          moved.add(item.location().position());
        }
      }
    }
    Set<UUID> before = pulledLast.put(body.uuid(), pulled);
    if (!pulled.isEmpty()) {
      pullFx(owner, body, moved, before == null || !before.containsAll(pulled));
    }
  }

  /** A violet fold opens at the gatherer's chest and threads reach from the drops to it. */
  private void pullFx(PlayerRef owner, MobRef body, List<Vec3> moved, boolean fresh) {
    Loc chest = body.location().add(0D, body.height() * 0.55D, 0D);
    Vec3 centre = chest.position();
    Vec3 mean = Vec3.ZERO;
    for (Vec3 at : moved) {
      mean = mean.add(at);
    }
    mean = mean.multiply(1D / moved.size());
    Vec3 toward = new Vec3(mean.x() - centre.x(), 0D, mean.z() - centre.z());
    Vec3 look = body.location().direction();
    Vec3 facing = new Vec3(look.x(), 0D, look.z());
    Vec3 direction = toward.lengthSquared() > 1.0E-4D ? toward.normalize()
        : facing.lengthSquared() > 1.0E-6D ? facing.normalize() : new Vec3(0D, 0D, 1D);
    FxArgs.Builder args = FxArgs.builder().vector("direction", direction).flag("fresh", fresh);
    List<Vec3> shown = moved.subList(0, Math.min(MAX_THREADS, moved.size()));
    for (int index = 0; index < shown.size(); index++) {
      args.vector("i" + index, shown.get(index).subtract(centre));
    }
    cue(chest, new FxCue(GolemancyDeclarations.CUE_MAGNET_PULL, args.build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> {
          fx.particle(Particles.REVERSE_PORTAL, 3, 0D, 0D, 0D, 0.2D, 0D);
          for (Vec3 at : shown) {
            Vec3 offset = at.subtract(centre);
            fx.particle(Particles.REVERSE_PORTAL, 2, offset.x(), offset.y(), offset.z(), 0.1D, 0D);
          }
          if (fresh) {
            fx.sound(PORTAL_FILL, 0.25F, 1.6F);
          }
        });
  }

  @ConfigDescription("Gatherer golems pull nearby drops to them on a pulse.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around a Gatherer its pull reaches at levels 1, 2 and 3.", impact = "Higher values pull drops from farther.")
    double[] radiusByLevel = {6D, 10D, 14D};
    @ConfigDoc(value = "Speed drops are pulled at.", impact = "Higher values pull drops in faster.")
    double pullSpeed = 0.4D;
    @ConfigDoc(value = "Blocks from the golem at which a drop is left alone.", impact = "Higher values stop pulling sooner.")
    double closeEnough = 1D;
    @ConfigDoc(value = "Most drops one Gatherer pulls per pulse.", impact = "Higher values clear bigger piles at once.")
    int maxItems = 16;
    @ConfigDoc(value = "Most Gatherers that pull at once.", impact = "Higher values cover more work areas at once.")
    int maxGolems = 8;
    @ConfigDoc(value = "Blocks from you within which Gatherers pull.", impact = "Higher values reach farther work areas.")
    double reach = 96D;
  }
}
