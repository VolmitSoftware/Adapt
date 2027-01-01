package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Agility, second ability: while you sprint, a melee blow passes through you and you flicker a step ahead
 * along your run, with the sprint and Slipstream bonus kept.
 */
public final class SlipThrough extends PairAbility<SlipThrough.Config> {
  private static final Id CUE = Id.adapt("rift/slip_through");
  private static final Id NO_DAMAGE_SWING = Id.minecraft("entity.player.attack.nodamage");

  private final Map<UUID, Long> mobPhases = playerState();
  private final Map<UUID, Long> playerPhases = playerState();

  public SlipThrough(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crying_obsidian"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().mobCooldownMillisByLevel, level), 1), 1);
    statLore(v, Format.duration(getConfig().playerCooldownMillis, 1), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    DamageCause cause = e.cause();
    if ((cause != DamageCause.ENTITY_ATTACK && cause != DamageCause.ENTITY_SWEEP_ATTACK)
        || !(e.entity() instanceof PlayerRef player) || !player.isSprinting() || getActiveLevel(player) <= 0
        || e.damager().uuid().equals(player.uuid())) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    boolean byPlayer = e.damager() instanceof PlayerRef;
    Map<UUID, Long> phases = byPlayer ? playerPhases : mobPhases;
    long recharge = byPlayer ? getConfig().playerCooldownMillis : byLevel(getConfig().mobCooldownMillisByLevel, use.level());
    long now = AdaptApi.clock().millis();
    Long last = phases.get(player.uuid());
    if (last != null && now - last < recharge) {
      return Outcome.MISSED;
    }
    Loc origin = player.location();
    Vec3 heading = heading(player);
    Loc spot = ahead(player, origin, heading);
    Vec3 kept = player.velocity();
    if (spot == null || !SafeTeleport.moveEntity(this, player, player, spot)) {
      return Outcome.MISSED;
    }
    phases.put(player.uuid(), now);
    e.setCancelled(true);
    AdaptApi.scheduler().runEntity(player, () -> resume(player, kept), 1L);
    HudStatus.cooldown(player, this, recharge);
    cue(origin.add(0D, 0.1D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
            .burst(Particles.REVERSE_PORTAL, 10, 0.4D)
            .dustBurst(SkillMaterial.RIFT_PINPRICK, 6, 0.3D, 0.8F)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.25F, 1.9F)
            .sound(NO_DAMAGE_SWING, 0.4F, 1F));
    return Outcome.QUIET;
  }

  /** The level direction of the run: where the player moves, else where they look. */
  private static Vec3 heading(PlayerRef player) {
    Vec3 moving = player.velocity().withY(0D);
    if (moving.lengthSquared() > 1.0E-4D) {
      return moving.normalize();
    }
    Vec3 look = player.eyeLocation().direction().withY(0D);
    return look.lengthSquared() > 1.0E-4D ? look.normalize() : new Vec3(0D, 0D, 1D);
  }

  private @Nullable Loc ahead(PlayerRef player, Loc origin, Vec3 heading) {
    Loc spot = origin.add(heading.multiply(Math.max(0.5D, getConfig().shiftBlocks)));
    double eye = player.eyeLocation().y() - origin.y();
    boolean clear = RiftBlinkPath.isSafeDestination(spot, player.height())
        && RiftBlinkPath.hasClearSight(player.eyeLocation(), spot.add(0D, eye, 0D));
    return clear ? spot : null;
  }

  /** Puts the run back one tick after the step: the sprint and the speed the hit would have met. */
  private static void resume(PlayerRef player, Vec3 velocity) {
    if (!player.isOnline() || player.isDead()) {
      return;
    }
    player.setSprinting(true);
    player.setVelocity(new Vec3(velocity.x(), player.velocity().y(), velocity.z()));
  }

  @ConfigDescription("While you sprint, a melee blow passes through you and you flicker a step ahead along your run.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between phases against mobs, in milliseconds, at levels 1, 2 and 3.", impact = "Lower values let more blows from mobs pass through.")
    long[] mobCooldownMillisByLevel = {4_000L, 3_000L, 2_000L};
    @ConfigDoc(value = "Time between phases against players, in milliseconds, at every level.", impact = "Lower values let more blows from players pass through.")
    long playerCooldownMillis = 6_000L;
    @ConfigDoc(value = "How far the flicker moves you along your run, in blocks.", impact = "Higher values carry you farther past the attacker.")
    double shiftBlocks = 1.5D;
  }
}
