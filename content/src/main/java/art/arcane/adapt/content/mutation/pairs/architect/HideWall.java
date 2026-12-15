package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Stealth, first ability: a block you sneak-place between yourself and a mob hunting you breaks its
 * sight. It drops you as if Silent Step had hidden you, and for a moment your hits on it land as from hiding.
 */
public final class HideWall extends PairAbility<HideWall.Config> {
  private final Map<UUID, Hidden> hidden = new ConcurrentHashMap<>();
  private final Map<UUID, Hunt> hunts = new ConcurrentHashMap<>();

  /** A mob that lost you: who it lost and until when. */
  record Hidden(UUID player, long untilMillis) {
  }

  /** A mob's last try to target a player, kept even when refused: Silent Step refuses every try while you sneak. */
  record Hunt(UUID player, long atMillis) {
  }

  public HideWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hiddenMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if ((!BindingRoute.vanilla(player, ArchitectDeclarations.BIND_SNEAK_PLACE) ? BindingRoute.down(player, ArchitectDeclarations.BIND_SNEAK_PLACE) : player.isSneaking()) && getActiveLevel(player) > 0) {
      fire(player, null, e.block().center(), false, e.block());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    Hidden lost = hidden.get(e.entity().uuid());
    if (lost != null && e.target() != null && lost.player().equals(e.target().uuid())
        && lost.untilMillis() >= System.currentTimeMillis()) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void hunted(EntityTargetEvent e) {
    if (e.entity() instanceof MobRef mob && e.target() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      long now = System.currentTimeMillis();
      if (hunts.size() > 256) {
        hunts.values().removeIf((Hunt entry) -> now - entry.atMillis() > getConfig().huntMemoryMillis);
      }
      hunts.put(mob.uuid(), new Hunt(player.uuid(), now));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Hidden lost = hidden.get(e.entity().uuid());
    EntityRef damager = e.damager();
    if (lost != null && damager != null && lost.player().equals(damager.uuid())) {
      hidden.remove(e.entity().uuid());
      if (lost.untilMillis() >= System.currentTimeMillis()) {
        e.setDamage(e.damage() * (1D + getConfig().hiddenHitBonus));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef wall = context(BlockRef.class);
    PlayerRef player = use.player();
    if (wall == null) {
      return Outcome.MISSED;
    }
    double reach = getConfig().reach;
    long now = System.currentTimeMillis();
    long until = now + byLevel(getConfig().hiddenMillisByLevel, use.level());
    int lost = 0;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (entity instanceof MobRef mob && hunting(mob, player, now) && between(player, mob, wall)) {
        LoseTarget.drop(mob);
        hunts.remove(mob.uuid());
        hidden.put(mob.uuid(), new Hidden(player.uuid(), until));
        lost++;
      }
    }
    if (lost == 0) {
      return Outcome.MISSED;
    }
    if (hidden.size() > 256) {
      hidden.values().removeIf((Hidden entry) -> entry.untilMillis() < now);
    }
    cue(player.location(), FxCue.of(ArchitectDeclarations.Cues.SIGHT_CUT), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.only(player).burst(Particles.SMOKE, 1, 0.08D));
    return Outcome.INSTANT;
  }

  /** Whether {@code mob} targets {@code player} or tried to within {@link Config#huntMemoryMillis}. */
  private boolean hunting(MobRef mob, PlayerRef player, long now) {
    if (mob.target() != null && mob.target().uuid().equals(player.uuid())) {
      return true;
    }
    Hunt hunt = hunts.get(mob.uuid());
    return hunt != null && hunt.player().equals(player.uuid()) && now - hunt.atMillis() <= getConfig().huntMemoryMillis;
  }

  /** True when the block sits on the line from the mob's eyes to the player's eyes. */
  static boolean between(PlayerRef player, MobRef mob, BlockRef wall) {
    Vec3 from = mob.eyeLocation().position();
    Vec3 to = player.eyeLocation().position();
    Vec3 path = to.subtract(from);
    double length = Math.sqrt(path.lengthSquared());
    if (length < 1D) {
      return false;
    }
    Vec3 step = path.normalize().multiply(0.25D);
    Vec3 point = from;
    for (double walked = 0D; walked < length; walked += 0.25D) {
      if (point.toBlockPos().equals(wall.pos())) {
        return true;
      }
      point = point.add(step);
    }
    return false;
  }

  @ConfigDescription("A block you sneak-place between you and a hunting mob makes it lose you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the mob cannot find you again at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you hidden longer.")
    long[] hiddenMillisByLevel = {1_000L, 2_000L, 3_000L};
    @ConfigDoc(value = "Share added to your first hit on a mob that lost you.", impact = "Higher values reward striking from hiding.")
    double hiddenHitBonus = 0.5D;
    @ConfigDoc(value = "How far from you hunting mobs are checked, in blocks.", impact = "Higher values hide you from farther mobs.")
    double reach = 16D;
    @ConfigDoc(value = "How long after a mob last tried to target you it still counts as hunting you, in milliseconds.", impact = "Higher values let a wall hide you from mobs that went for you longer ago.")
    long huntMemoryMillis = 3_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 9_000L};
    }
  }
}
