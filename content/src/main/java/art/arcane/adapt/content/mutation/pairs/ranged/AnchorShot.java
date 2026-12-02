package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Rift, third ability: your arrows strike endermen instead of being dodged, and a struck enderman is
 * anchored: for a while it is pulled back whenever it teleports away.
 */
public final class AnchorShot extends PairAbility<AnchorShot.Config> {
  private static final Id ENDERMAN = Id.minecraft("enderman");
  private static final int ANCHOR_LIMIT = 32;
  private final Map<UUID, Anchor> anchors = new ConcurrentHashMap<>();

  public AnchorShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
    setInterval(100);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().anchorTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  public boolean hasTickDemand() {
    return !anchors.isEmpty();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = e.isCancelled() ? null : ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (player == null || !(e.hitEntity() instanceof LivingRef enderman) || !ENDERMAN.equals(enderman.type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, enderman, enderman.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null || !(use.target() instanceof LivingRef enderman) || !canDamageTarget(use.player(), enderman)) {
      return Outcome.MISSED;
    }
    ProjectileRef arrow = e.projectile();
    double damage = Math.ceil(arrow.velocity().length() * arrow.damage());
    e.setCancelled(true);
    if (ArrowShots.movable(arrow)) {
      arrow.remove();
    } else {
      arrow.setVelocity(arrow.velocity().multiply(-0.1D));
    }
    enderman.damage(Math.max(1D, damage), use.player());
    if (anchors.size() < ANCHOR_LIMIT || anchors.containsKey(enderman.uuid())) {
      anchors.put(enderman.uuid(), new Anchor(enderman, enderman.location(),
          AdaptApi.clock().tick() + byLevel(getConfig().anchorTicksByLevel, use.level())));
    }
    cue(enderman, FxCue.of(RangedPairCues.ANCHOR_LODGE), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.REVERSE_PORTAL, 14, 0.5D));
    return Outcome.INSTANT;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().tick();
    Iterator<Anchor> it = anchors.values().iterator();
    while (it.hasNext()) {
      Anchor anchor = it.next();
      LivingRef enderman = anchor.enderman();
      if (now > anchor.untilTick() || !enderman.isValid() || enderman.isDead()) {
        it.remove();
        continue;
      }
      AdaptApi.scheduler().runEntity(enderman, () -> hold(anchor));
    }
  }

  private void hold(Anchor anchor) {
    LivingRef enderman = anchor.enderman();
    Loc at = enderman.location();
    double drift = getConfig().driftAllowed;
    if (!at.world().uid().equals(anchor.spot().world().uid()) || at.distanceSquared(anchor.spot()) > drift * drift) {
      enderman.teleport(anchor.spot(), TeleportCause.PLUGIN);
      cue(anchor.spot(), new FxCue(RangedFidelity.CUE_ANCHOR_SHOT, FxArgs.builder().vector("from", at.position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, null,
          (FxEmitter emitter) -> emitter.burst(Particles.PORTAL, 8, 0.4D));
    }
  }

  private record Anchor(LivingRef enderman, Loc spot, long untilTick) {
  }

  @ConfigDescription("Arrows strike endermen instead of being dodged, and a struck enderman cannot teleport away for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks a struck enderman stays anchored at levels 1, 2 and 3.", impact = "Higher values hold it in reach longer.")
    int[] anchorTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Blocks an anchored enderman may move before it is pulled back.", impact = "Higher values let it walk farther.")
    double driftAllowed = 4D;
  }
}
