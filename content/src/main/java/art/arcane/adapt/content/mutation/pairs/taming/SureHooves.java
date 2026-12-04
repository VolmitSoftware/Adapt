package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.agility.AgilityFeatherfoot;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityInsideBlockEvent;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.Nullable;

/**
 * Taming leading Agility, second ability: mounts you own use Vault and Featherfoot, hopping fences in their path and
 * never trampling crops or slowing in berry bushes or powder snow.
 */
public final class SureHooves extends PairAbility<SureHooves.Config> {
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final List<Set<Id>> SURFACES = List.of(
      Set.of(FARMLAND, Id.minecraft("sweet_berry_bush")),
      Set.of(FARMLAND, Id.minecraft("sweet_berry_bush"), Id.minecraft("powder_snow")),
      Set.of(FARMLAND, Id.minecraft("sweet_berry_bush"), Id.minecraft("powder_snow"), Id.minecraft("cobweb"),
          Id.minecraft("honey_block"), Id.minecraft("soul_sand")));
  private static final int CARRY_TICKS = 20;
  private final Set<UUID> carrying = ConcurrentHashMap.newKeySet();

  public SureHooves(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
    requires(AgilityVault.ID);
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().vaultHeightByLevel, level), 1);
    statLore(v, level >= 3 ? "all" : String.valueOf(SURFACES.get(level - 1).size()), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.vehicle() != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          LivingRef mount = mount(player);
          if (mount != null) {
            fire(player, null, mount.location(), false, mount);
          }
        });
      }
    }
  }

  /** The mount of yours the player rides, or null. */
  private static @Nullable LivingRef mount(PlayerRef player) {
    return player.vehicle() instanceof LivingRef mount && PetEvents.ownedBy(mount, player) ? mount : null;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityChangeBlockEvent e) {
    if (FARMLAND.equals(e.block().type()) && guards(e.entity(), FARMLAND)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityInsideBlockEvent e) {
    if (guards(e.entity(), e.block().type())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mount = context(LivingRef.class);
    return mount != null && vault(use.player(), mount, use.level()) ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Hops {@code mount} over a fence or wall just ahead of it; false when there is none it can clear. */
  boolean vault(PlayerRef player, LivingRef mount, int level) {
    if (!mount.isOnGround() || carrying.contains(mount.uuid()) || PetEvents.level(AgilityVault.ID, player) <= 0) {
      return false;
    }
    if (GuardFx.grant(player, TamingDeclarations.KERNEL_HOOVES, level)) {
      return false;
    }
    Vec3 heading = heading(player, mount);
    if (heading == null) {
      return false;
    }
    Vec3 step = heading.normalize();
    Loc ahead = mount.location().add(step.x() * getConfig().lookAhead, 0D, step.z() * getConfig().lookAhead);
    int height = wall(ahead);
    if (height <= 0 || height > byLevel(getConfig().vaultHeightByLevel, level)) {
      return false;
    }
    mount.setVelocity(step.multiply(getConfig().forward).withY(height == 1 ? getConfig().hopOne : getConfig().hopTwo));
    carrying.add(mount.uuid());
    carry(mount, step, Math.floor(mount.location().y()) + height + 0.5D, CARRY_TICKS);
    cue(mount.location(), new FxCue(TamingDeclarations.CUE_HOOF_VAULT,
            FxArgs.builder().vector("direction", step).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.CLOUD, 4, 0.3D));
    return true;
  }

  /**
   * Pushes the mount forward once it rises above {@code topY}, the top of the wall: while still rising it runs into
   * the wall, which stops the hop's own forward push. Fences and walls stand half a block above their top block.
   */
  private void carry(LivingRef mount, Vec3 step, double topY, int ticksLeft) {
    Runnable done = () -> carrying.remove(mount.uuid());
    boolean scheduled = ticksLeft > 0 && AdaptApi.scheduler().runEntity(mount, () -> {
      if (mount.location().y() >= topY) {
        done.run();
        mount.setVelocity(step.multiply(getConfig().forward).withY(getConfig().carryLift));
      } else {
        carry(mount, step, topY, ticksLeft - 1);
      }
    }, 1L, done);
    if (!scheduled) {
      done.run();
    }
  }

  /**
   * Where the mount is going: its own motion when the server moves it, else the rider's facing while they hold
   * forward. The client moves a ridden mount, so its server-side velocity stays zero, and a mount held at a fence does
   * not move at all.
   */
  private @Nullable Vec3 heading(PlayerRef rider, LivingRef mount) {
    Vec3 motion = mount.velocity().withY(0);
    if (motion.lengthSquared() >= getConfig().minSpeed * getConfig().minSpeed) {
      return motion;
    }
    PlayerInput input = Integrations.input(rider).orElse(null);
    if (input == null || !input.forward() || input.backward()) {
      return null;
    }
    Vec3 facing = rider.location().direction().withY(0);
    return facing.lengthSquared() < 1.0E-6D ? null : facing;
  }

  /** Height in blocks of the fence or wall at {@code at} with free space on top, 0 when there is none. */
  private static int wall(Loc at) {
    int height = 0;
    while (height < 3) {
      BlockRef block = at.world().blockAt(at.add(0, height, 0));
      String path = block.type().path();
      if (!(path.endsWith("_fence") || path.endsWith("_wall") || path.endsWith("_fence_gate"))) {
        break;
      }
      height++;
    }
    return height > 0 && at.world().blockAt(at.add(0, height, 0)).isPassable()
        && at.world().blockAt(at.add(0, height + 1, 0)).isPassable() ? height : 0;
  }

  private boolean guards(EntityRef entity, Id surface) {
    if (!(entity instanceof LivingRef mount)) {
      return false;
    }
    for (EntityRef rider : mount.passengers()) {
      if (rider instanceof PlayerRef player && PetEvents.ownedBy(mount, player)) {
        int level = getActiveLevel(player);
        return level > 0 && PetEvents.level(AgilityFeatherfoot.ID, player) > 0 && SURFACES.get(Math.min(level, 3) - 1).contains(surface);
      }
    }
    return false;
  }

  @ConfigDescription("Mounts you own hop fences and cross crops, berry bushes and powder snow freely.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tallest fence or wall the mount hops at levels 1, 2 and 3, in blocks.", impact = "Higher values clear taller walls.")
    int[] vaultHeightByLevel = {1, 1, 2};
    @ConfigDoc(value = "Blocks ahead of the mount checked for a fence.", impact = "Higher values hop earlier.")
    double lookAhead = 1.2D;
    @ConfigDoc(value = "Slowest the server must move the mount to hop, in blocks per tick; a ridden mount hops while its rider holds forward.", impact = "Lower values hop from a walk.")
    double minSpeed = 0.08D;
    @ConfigDoc(value = "Forward push of the hop.", impact = "Higher values carry the mount farther over.")
    double forward = 0.35D;
    @ConfigDoc(value = "Upward speed of a hop over a one block wall.", impact = "Higher values hop higher.")
    double hopOne = 0.55D;
    @ConfigDoc(value = "Upward speed of a hop over a two block wall.", impact = "Higher values hop higher.")
    double hopTwo = 0.8D;
    @ConfigDoc(value = "Upward speed given with the forward push once the mount is above the wall.", impact = "Higher values carry the mount farther past the wall.")
    double carryLift = 0.2D;
  }
}
