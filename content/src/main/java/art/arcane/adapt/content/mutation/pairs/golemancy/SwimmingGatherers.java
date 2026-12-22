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
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Seaborne, second ability: Gatherer golems reach drops floating in water or sunk on the bottom
 * near them, wading as Dolphin's Grace moves you and drawing the drops in.
 */
public final class SwimmingGatherers extends PairAbility<SwimmingGatherers.Config> {
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");
  private static final Id BUBBLE_POP = Id.minecraft("block.bubble_column.bubble_pop");
  private static final ParticleSpec BUBBLE_COLUMN_UP = ParticleSpec.of(Id.minecraft("bubble_column_up"));
  private static final int MAX_ITEMS_SHOWN = 4;
  private static final int SURFACE_SEARCH = 4;
  private final Map<UUID, Set<UUID>> pulledLast = new ConcurrentHashMap<>();

  public SwimmingGatherers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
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
    List<GolemHandle> gatherers = Golems.near(use.player(), getConfig().radius, (GolemHandle h) -> h.state().mode() == GolemMode.WORK
        && Golems.runs(h, GolemCoreType.GATHERER));
    double reach = byLevel(getConfig().reachByLevel, use.level());
    for (GolemHandle golem : gatherers.subList(0, Math.min(gatherers.size(), getConfig().maxGolems))) {
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> wade(use.player(), body, reach));
    }
    return Outcome.MISSED;
  }

  private void wade(PlayerRef owner, MobRef body, double reach) {
    if (body.isInWater()) {
      body.addEffect(EffectInstance.of(DOLPHINS_GRACE, getConfig().graceTicks, 0));
    }
    List<Vec3> moved = new ArrayList<>();
    Set<UUID> pulled = new HashSet<>();
    for (EntityRef near : body.nearbyEntities(reach, reach, reach)) {
      if (pulled.size() >= getConfig().maxItems) {
        break;
      }
      if (near instanceof ItemEntityRef item && item.isValid() && item.isInWater()) {
        Vec3 toward = body.location().add(0, 0.5D, 0).position().subtract(item.location().position());
        if (toward.length() > 1D) {
          Vec3 velocity = toward.normalize().multiply(getConfig().pullSpeed);
          AdaptApi.scheduler().runEntity(item, () -> item.setVelocity(velocity));
          pulled.add(item.uuid());
          moved.add(item.location().position());
        }
      }
    }
    Set<UUID> before = pulledLast.put(body.uuid(), pulled);
    if (!pulled.isEmpty()) {
      wadeFx(owner, body, moved, before == null || !before.containsAll(pulled));
    }
  }

  /** The water shows the golem's pull: a ripple and wake round a wading golem, or bubbles from one on the bed. */
  private void wadeFx(PlayerRef owner, MobRef body, List<Vec3> moved, boolean fresh) {
    Loc feet = body.location();
    double height = body.height();
    double surface = surface(feet.world(), feet.position(), height);
    if (Double.isNaN(surface)) {
      surface = surface(feet.world(), moved.getFirst(), 1D);
    }
    if (Double.isNaN(surface)) {
      surface = feet.y() + height * 0.5D;
    }
    boolean submerged = surface > feet.y() + height;
    Vec3 velocity = body.velocity();
    FxArgs.Builder args = FxArgs.builder().number("surface", surface).number("height", height).flag("submerged", submerged)
        .vector("motion", new Vec3(velocity.x(), 0D, velocity.z())).flag("fresh", fresh);
    List<Vec3> shown = moved.subList(0, Math.min(MAX_ITEMS_SHOWN, moved.size()));
    int sunk = 0;
    for (int index = 0; index < shown.size(); index++) {
      Vec3 at = shown.get(index);
      args.vector("i" + index, at.subtract(feet.position()));
      if (at.y() < surface - 0.5D) {
        sunk |= 1 << index;
      }
    }
    args.integer("sunk", sunk);
    int sunkMask = sunk;
    double top = surface;
    cue(feet, new FxCue(GolemancyDeclarations.CUE_WADE_PULL, args.build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> {
          if (submerged) {
            fx.particle(BUBBLE_COLUMN_UP, 3, 0D, height + 0.2D, 0D, 0.15D, 0.05D);
          } else {
            Vec3 behind = velocity.lengthSquared() > 1.0E-6D ? new Vec3(-velocity.x(), 0D, -velocity.z()).normalize().multiply(0.6D) : Vec3.ZERO;
            fx.particle(Particles.SPLASH, 3, behind.x(), top - feet.y(), behind.z(), 0.2D, 0D);
          }
          for (int index = 0; index < shown.size(); index++) {
            Vec3 offset = shown.get(index).subtract(feet.position());
            if ((sunkMask & (1 << index)) != 0) {
              fx.particle(Particles.BUBBLE, 2, offset.x(), offset.y(), offset.z(), 0.1D, 0.02D);
            } else {
              fx.particle(Particles.SPLASH, 1, offset.x(), top - feet.y(), offset.z(), 0.1D, 0D);
            }
          }
          if (fresh) {
            fx.sound(BUBBLE_POP, 0.35F, 1F);
          }
        });
  }

  /** The top of the highest water block in the column at {@code at}, searched up to 4 blocks over {@code height}; NaN for none. */
  private static double surface(WorldRef world, Vec3 at, double height) {
    int x = (int) Math.floor(at.x());
    int z = (int) Math.floor(at.z());
    int from = (int) Math.floor(at.y()) - 1;
    int to = (int) Math.floor(at.y() + height) + SURFACE_SEARCH;
    double top = Double.NaN;
    for (int y = from; y <= to; y++) {
      String type = world.blockAt(x, y, z).type().path();
      if (type.equals("water") || type.equals("bubble_column")) {
        top = y + 1D;
      } else if (!Double.isNaN(top)) {
        break;
      }
    }
    return top;
  }

  @ConfigDescription("Gatherer golems wade out for drops floating in water or sunk on the bottom near them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around a Gatherer it reaches drops in water at levels 1, 2 and 3.", impact = "Higher values reach farther into water.")
    double[] reachByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Speed drops in water are drawn in at.", impact = "Higher values draw drops in faster.")
    double pullSpeed = 0.3D;
    @ConfigDoc(value = "Ticks of Dolphin's Grace a Gatherer in water gets each pulse.", impact = "Higher values keep golems swimming fast between pulses.")
    int graceTicks = 40;
    @ConfigDoc(value = "Most drops one Gatherer draws in per pulse.", impact = "Higher values clear more at once.")
    int maxItems = 16;
    @ConfigDoc(value = "Most Gatherers that wade at once.", impact = "Higher values cover more work areas.")
    int maxGolems = 8;
    @ConfigDoc(value = "Blocks from you within which Gatherers wade.", impact = "Higher values reach farther work areas.")
    double radius = 96D;
  }
}
