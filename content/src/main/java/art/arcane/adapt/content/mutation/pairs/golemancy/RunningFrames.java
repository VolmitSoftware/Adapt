package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mob.NavigationPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Agility, first ability: golems following you match part of your sprint speed and hop fences and
 * one block walls, so they keep up on a run. From level 2, frost golems lay snow as they go.
 */
public final class RunningFrames extends PairAbility<RunningFrames.Config> {
  private static final Id MODIFIER = Id.adapt("running-frames");
  private static final Id SNOW = Id.minecraft("snow");
  private final Map<UUID, Map<UUID, MobRef>> running = new ConcurrentHashMap<>();

  public RunningFrames(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedShareByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public boolean hasTickDemand() {
    return !running.isEmpty() || super.hasTickDemand();
  }

  @Override
  public void unregister() {
    for (UUID owner : List.copyOf(running.keySet())) {
      settle(owner, Map.of());
    }
    super.unregister();
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      settle(player.uuid(), Map.of());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    settle(e.player().uuid(), Map.of());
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
    if (getActiveLevel(player) > 0 && player.isSprinting()) {
      fire(player, null, player.location(), false);
    } else {
      settle(player.uuid(), Map.of());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    double base = owner.attributeBase(Attributes.MOVEMENT_SPEED);
    double bonus = base <= 0D ? 0D : Math.max(0D, owner.attributeValue(Attributes.MOVEMENT_SPEED) / base - 1D);
    double share = bonus * byLevel(getConfig().speedShareByLevel, use.level());
    boolean snow = use.level() >= getConfig().snowTrailLevel;
    Map<UUID, MobRef> now = new HashMap<>();
    for (GolemHandle golem : Golems.near(owner, getConfig().followRadius, (GolemHandle h) -> h.state().mode() == GolemMode.FOLLOW)) {
      MobRef body = golem.entity();
      now.put(body.uuid(), body);
      boolean frost = golem.body() == GolemBody.FROST;
      AdaptApi.scheduler().runEntity(body, () -> {
        body.setTransientModifier(Attributes.MOVEMENT_SPEED, new AttributeMod(MODIFIER, share, AttributeOperation.ADD_MULTIPLIED_TOTAL));
        if (!NavigationPort.current().jumpNodes(body, true)) {
          vault(body);
        }
        if (snow && frost && canBlockPlace(owner, body.location())) {
          trail(body);
        }
      });
    }
    settle(owner.uuid(), now);
    if (!now.isEmpty()) {
      running.put(owner.uuid(), now);
    }
    return Outcome.MISSED;
  }

  /** A golem walking into a fence or a one block wall hops it. */
  private void vault(MobRef body) {
    Loc at = body.location();
    WorldRef world = at.world();
    Vec3 heading = new Vec3(body.velocity().x(), 0D, body.velocity().z());
    if (world == null || !body.isOnGround() || heading.length() < 1.0E-3D) {
      return;
    }
    Vec3 ahead = at.position().add(heading.normalize().multiply(0.8D));
    BlockRef wall = world.blockAt((int) Math.floor(ahead.x()), at.blockY(), (int) Math.floor(ahead.z()));
    BlockRef over = world.blockAt((int) Math.floor(ahead.x()), at.blockY() + 1, (int) Math.floor(ahead.z()));
    String path = wall.type().path();
    boolean hurdle = path.endsWith("_fence") || path.endsWith("_wall") || (!wall.isAir() && !wall.isLiquid() && over.isAir());
    if (hurdle && over.isAir()) {
      body.setVelocity(new Vec3(body.velocity().x(), getConfig().hop, body.velocity().z()));
    }
  }

  private void trail(MobRef body) {
    Loc at = body.location();
    WorldRef world = at.world();
    if (world == null) {
      return;
    }
    BlockRef feet = world.blockAt(at.blockX(), at.blockY(), at.blockZ());
    BlockRef ground = world.blockAt(at.blockX(), at.blockY() - 1, at.blockZ());
    if (feet.isAir() && !ground.isAir() && !ground.isLiquid() && ground.isSolid()) {
      feet.setType(SNOW, true);
    }
  }

  /** Takes the speed off every golem that ran with {@code owner} and is not in {@code keep}. */
  private void settle(UUID owner, Map<UUID, MobRef> keep) {
    Map<UUID, MobRef> before = running.remove(owner);
    if (before == null) {
      return;
    }
    for (Map.Entry<UUID, MobRef> entry : before.entrySet()) {
      if (!keep.containsKey(entry.getKey())) {
        MobRef body = entry.getValue();
        AdaptApi.scheduler().runEntity(body, () -> {
          body.removeModifier(Attributes.MOVEMENT_SPEED, MODIFIER);
          NavigationPort.current().jumpNodes(body, false);
        });
      }
    }
  }

  @ConfigDescription("Golems following you match part of your sprint speed and hop fences; frost golems lay snow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your sprint speed bonus following golems get at levels 1, 2 and 3.", impact = "Higher values let golems keep up better.")
    double[] speedShareByLevel = {0.7D, 0.85D, 1D};
    @ConfigDoc(value = "Level from which frost golems lay a snow trail while they run with you.", impact = "Lower values give the trail sooner.")
    int snowTrailLevel = 2;
    @ConfigDoc(value = "Blocks from you within which following golems run with you.", impact = "Higher values speed up golems that fell behind.")
    double followRadius = 24D;
    @ConfigDoc(value = "Upward speed of a golem's hop over a fence or wall.", impact = "Higher values hop taller obstacles.")
    double hop = 0.5D;
  }
}
