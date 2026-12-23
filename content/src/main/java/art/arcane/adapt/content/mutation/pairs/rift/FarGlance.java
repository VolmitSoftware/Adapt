package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Discovery, third ability: a pearl thrown while sneaking scouts instead of travelling. Where it lands,
 * the creatures and containers around are outlined for you, studied for Field Notes, and the creatures take extra
 * damage from you for a while.
 */
public final class FarGlance extends PairAbility<FarGlance.Config> {
  private static final Id CUE = Id.adapt("rift/far_glance");
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/rift_far_glance"), 260);
  private static final long TELEPORT_WINDOW_MILLIS = 2_000L;
  private static final long PEARL_MEMORY_MILLIS = 60_000L;

  private final Map<UUID, Long> scouting = new ConcurrentHashMap<>();
  private final Map<UUID, Long> noTeleport = playerState();
  private final Map<UUID, Mark> marks = playerState();

  public FarGlance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
  }

  @Override
  public void unregister() {
    scouting.clear();
    noTeleport.clear();
    marks.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().durationTicks * 50D, 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    noTeleport.remove(e.player().uuid());
    marks.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef pearl = e.projectile();
    if (!ENDER_PEARL.equals(pearl.type()) || !(pearl.shooter() instanceof PlayerRef player) || !player.isSneaking()
        || getActiveLevel(player) <= 0) {
      return;
    }
    long now = AdaptApi.clock().millis();
    scouting.values().removeIf((Long thrown) -> now - thrown > PEARL_MEMORY_MILLIS);
    scouting.put(pearl.uuid(), now);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileHitEvent e) {
    ProjectileRef pearl = e.projectile();
    if (scouting.remove(pearl.uuid()) == null || !(pearl.shooter() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    Loc landing = pearl.location();
    if (!fire(player, null, landing, false, e)) {
      return;
    }
    e.setCancelled(true);
    pearl.remove();
    noTeleport.put(player.uuid(), AdaptApi.clock().millis());
  }

  /** The scouting pearl does not carry the thrower. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerTeleportEvent e) {
    Long scouted = noTeleport.get(e.player().uuid());
    if (e.cause() != TeleportCause.ENDER_PEARL || scouted == null) {
      return;
    }
    if (AdaptApi.clock().millis() - scouted > TELEPORT_WINDOW_MILLIS) {
      noTeleport.remove(e.player().uuid());
      return;
    }
    e.setCancelled(true);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.causingEntity() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Mark mark = marks.get(player.uuid());
    if (mark == null) {
      return;
    }
    if (AdaptApi.clock().millis() > mark.until()) {
      marks.remove(player.uuid(), mark);
      return;
    }
    if (mark.targets().contains(target.uuid())) {
      e.setDamage(e.damage() * (1D + mark.bonus()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent hit = context(ProjectileHitEvent.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc landing = hit.projectile().location();
    WorldRef world = landing.world();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    int ticks = getConfig().durationTicks;
    Set<UUID> targets = new HashSet<>();
    List<LivingRef> seen = new ArrayList<>();
    for (EntityRef entity : world.entitiesIn(Box.around(landing.position(), radius, radius, radius),
        (EntityRef found) -> found instanceof LivingRef)) {
      if (entity instanceof LivingRef living && !(living instanceof PlayerRef) && !living.isDead() && living.isValid()
          && living.location().distanceSquared(landing) <= radius * radius && !TargetRules.isAlly(player, living)
          && seen.size() < getConfig().maxCreatures) {
        seen.add(living);
        targets.add(living.uuid());
      }
    }
    DiscoveryFieldNotes notes = owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    for (LivingRef living : seen) {
      outline(player, living, ticks);
      if (notes != null && !Mutations.farmed(player, living)) {
        notes.observe(player, living.type());
      }
    }
    for (BlockRef container : KeenEyeScan.scanAround(player, landing, radius, getConfig().maxContainers,
        (BlockRef block) -> List.of(getConfig().containerTypes).contains(block.type().toString()))) {
      KeenEyeScan.glimmer(this, player, container, RiftFidelity.RIFT, ticks);
    }
    marks.put(player.uuid(), new Mark(targets, AdaptApi.clock().millis() + ticks * 50L,
        byLevel(getConfig().bonusByLevel, use.level())));
    glanceCue(landing, player, radius);
    return Outcome.QUIET;
  }

  private void outline(PlayerRef player, LivingRef living, int ticks) {
    if (MarkPort.current().renders(player)) {
      RiftFidelity.outline(player, "glance-" + living.uuid(), living, RiftFidelity.RIFT, ticks, true);
    } else {
      ViewerGlowPort.current().setFor(LAYER, living, player, RiftFidelity.RIFT, ticks);
    }
  }

  private void glanceCue(Loc at, PlayerRef player, double radius) {
    FxArgs args = FxArgs.builder().number("radius", radius).build();
    cue(at.add(0D, 1D, 0D), new FxCue(CUE, args), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.burst(Particles.REVERSE_PORTAL, 8, 0.4D).chord(Sounds.ENTITY_ENDER_EYE_DEATH, 0.5F, 1.2F,
          Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.5F);
      RiftCues.ringRig(this, at, player, 0.4D, 1.6D);
    });
  }

  private record Mark(Set<UUID> targets, long until, double bonus) {
  }

  @ConfigDescription("A pearl thrown while sneaking scouts where it lands instead of carrying you there.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius around the landing that is scouted at levels 1, 2 and 3, in blocks.", impact = "Higher values outline more of what surrounds the landing.")
    double[] radiusByLevel = {12D, 16D, 24D};
    @ConfigDoc(value = "How long the outlines and the damage bonus last, in ticks.", impact = "Higher values keep the scouted creatures marked longer.")
    int durationTicks = 300;
    @ConfigDoc(value = "Extra damage you deal to outlined creatures at levels 1, 2 and 3, as a fraction.", impact = "Higher values make the first fight shorter.")
    double[] bonusByLevel = {0.15D, 0.2D, 0.25D};
    @ConfigDoc(value = "Most creatures one glance outlines.", impact = "Higher values mark crowded places fully but send more outlines.")
    int maxCreatures = 32;
    @ConfigDoc(value = "Most containers one glance outlines.", impact = "Higher values show more chests in big structures.")
    int maxContainers = 16;
    @ConfigDoc(value = "Block types counted as containers to outline.", impact = "Adding a type outlines it too; removing one hides it.")
    String[] containerTypes = {"minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel", "minecraft:spawner"};

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
