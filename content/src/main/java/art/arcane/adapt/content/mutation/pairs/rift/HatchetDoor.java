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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Axes, third ability: swap hands soon after a thrown axe hits and you Phase Step to where it struck, and
 * your next axe swing is a full Sundering Cleave arc with extra damage.
 */
public final class HatchetDoor extends PairAbility<HatchetDoor.Config> {
  static final Id CUE = Id.adapt("rift/hatchet_door");
  private static final double SEAM_HEIGHT = 2.0D;
  private static final double SEAM_WIDTH = 0.8D;
  private static final int SEAM_TICKS = 10;

  private final Map<UUID, Hit> hits = playerState();
  private final Map<UUID, Long> primed = playerState();

  public HatchetDoor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_door"));
    requires(Worldsplitter.ID, SunderingCleave.ID, PhaseStep.ID);
    AxesKit.onImpact(Id.adapt("rift/pair/hatchet_door"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef p = impact.thrower();
    if ((impact.hitEntity() == null && impact.hitBlock() == null) || getActiveLevel(p) <= 0) {
      return;
    }
    LivingRef struck = impact.hitEntity() instanceof LivingRef living && !living.uuid().equals(p.uuid()) ? living : null;
    hits.put(p.uuid(), new Hit(impact.at(), struck, AdaptApi.clock().millis()));
  }

  /** The swap only stays cancelled when the door opens. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef p = e.player();
    Hit hit = hits.get(p.uuid());
    if (hit == null || getActiveLevel(p) <= 0) {
      return;
    }
    if (AdaptApi.clock().millis() - hit.at() > getConfig().windowMillis) {
      hits.remove(p.uuid());
      return;
    }
    if (readyToFire(p) && fire(p, null, hit.point(), false, hit)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    PlayerRef p = use.player();
    PhaseStep phase = PairAbility.owned(PhaseStep.ID, PhaseStep.class);
    if (hit == null || phase == null || !hit.point().sameWorld(p.location())) {
      return Outcome.MISSED;
    }
    LivingRef struck = hit.struck();
    boolean alive = struck != null && struck.isValid() && !struck.isDead() && struck.location().sameWorld(p.location());
    Loc spot = alive ? RiftAxeSteps.beside(p, struck) : RiftAxeSteps.standAt(p, hit.point());
    Loc origin = p.location();
    if (spot == null || !phase.blinkTo(p, spot, true)) {
      return Outcome.MISSED;
    }
    hits.remove(p.uuid());
    primed.put(p.uuid(), AdaptApi.clock().millis() + getConfig().cleaveWindowMillis);
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    show(p, origin, spot);
    return Outcome.QUIET;
  }

  /** The arrival swing: the bonus on the hit and a full Sundering Cleave arc round the target. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef p)) {
      return;
    }
    Long until = primed.remove(p.uuid());
    int level = until == null ? 0 : getActiveLevel(p);
    if (level <= 0 || AdaptApi.clock().millis() > until || !(e.entity() instanceof LivingRef target)
        || !AxesKit.countsAsAxe(p, p.inventory().mainHand())) {
      return;
    }
    e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, level)));
    SunderingCleave cleave = AxesKit.sunderingCleave(p);
    if (cleave != null) {
      cleave.suppressArc(p);
      cleave.sweep(p, target, e.damage(), cleave.getRadius(), getConfig().arcHalfDegrees,
          cleave.getDamageShare(cleave.getActiveLevel(p)), (LivingRef struck) -> 1);
    }
  }

  /** A seam of void opens where you arrive, facing the way you came, and bark splinters fall out of it. */
  private void show(PlayerRef p, Loc origin, Loc spot) {
    Vec3 facing = spot.position().subtract(origin.position()).withY(0D);
    Vec3 look = facing.lengthSquared() < 1.0E-4D ? spot.direction().withY(0D) : facing;
    Loc center = spot.add(0D, SEAM_HEIGHT * 0.5D, 0D);
    FxArgs args = FxArgs.builder().vector("direction", look).build();
    cue(spot, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
      fallback.dustBurst(SkillMaterial.AXES_BARK, 6, 0.35D, 0.8F)
          .dustBurst(SkillMaterial.RIFT_VIOLET, 4, 0.3D, 0.7F)
          .chord(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 0.9F, Sounds.ITEM_AXE_STRIP, 0.4F, 1.1F);
      RiftCues.tearRig(this, center, look, p, SEAM_HEIGHT, SEAM_WIDTH, SEAM_TICKS);
    });
  }

  /** Where one of the player's thrown axes struck, what it struck and when. */
  private record Hit(Loc point, @Nullable LivingRef struck, long at) {
  }

  @ConfigDescription("Swap hands after a thrown axe hits to blink where it struck; your next axe swing is a full cleave.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time after the axe hits in which swap-hands still opens the door, in milliseconds.", impact = "Higher values give more time to follow the axe.")
    long windowMillis = 2_000L;
    @ConfigDoc(value = "Time after arriving in which the next axe swing is the cleave, in milliseconds.", impact = "Higher values give more time to land the arrival swing.")
    long cleaveWindowMillis = 1_000L;
    @ConfigDoc(value = "Extra damage on the arrival swing at levels 1, 2 and 3, as a share of the hit.", impact = "Higher values make the arrival cleave hit harder.")
    double[] bonusByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Half the angle of the arrival cleave, in degrees; 180 strikes all round you.", impact = "Higher values catch more of the creatures around the target.")
    double arcHalfDegrees = 180D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 5_000L};
    }
  }
}
