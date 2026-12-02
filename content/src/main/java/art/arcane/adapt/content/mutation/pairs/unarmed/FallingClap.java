package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedShockwave;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Kinetics, first ability: a Shockwave Clap during a long fall slams down as a Windburst around you
 * and cuts the fall damage.
 */
public final class FallingClap extends ClapAbility<FallingClap.Config> {
  private static final int LANDING_TICKS = 60;
  private final UnarmedShockwave burst = new UnarmedShockwave(this, (PlayerRef player, List<LivingRef> hits) -> {
  });
  private final Map<UUID, Cushion> cushions = new ConcurrentHashMap<>();

  public FallingClap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().fallCutByLevel, level), 0), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (player.isOnGround() || player.fallDistance() < getConfig().minFall) {
      return Outcome.MISSED;
    }
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    cushions.put(player.uuid(), new Cushion(System.currentTimeMillis() + getConfig().cushionMillis,
        byLevel(getConfig().fallCutByLevel, use.level())));
    if (MotionLedger.port().available()) {
      land(player, radius, LANDING_TICKS);
    } else {
      push(player, radius);
    }
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (e.isSneaking() && !player.isOnGround() && MotionLedger.port().available() && getActiveLevel(player) > 0) {
      MotionLedger.port().grant(player, UnarmedDeclarations.SLAM, MotionTuning.ofLevel(getActiveLevel(player)));
    }
  }

  private void land(PlayerRef player, double radius, int ticksLeft) {
    if (player.isOnGround() || ticksLeft <= 0) {
      push(player, radius);
      UnarmedFx.shock(player.location(), radius, getConfig().force, player);
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> land(player, radius, ticksLeft - 1), 1L);
  }

  private void push(PlayerRef player, double radius) {
    int candidates = UnarmedShockwave.candidateLimit(UnarmedKit.MAX_CREATURES);
    burst.release(new UnarmedShockwave.Wave(player, player.location(), Vec3.ZERO, radius, getConfig().force,
        getConfig().upwardForce, 0D, UnarmedShockwave.FULL_CIRCLE, candidates,
        UnarmedShockwave.affectedLimit(getConfig().maxPushed, candidates), UnarmedShockwave.targetFxLimit(8),
        Set.of(player.uuid())));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Cushion cushion = cushions.remove(player.uuid());
    if (cushion == null || System.currentTimeMillis() > cushion.until()) {
      return;
    }
    if (cushion.cut() >= 1D) {
      e.setCancelled(true);
    } else {
      e.setDamage(e.damage() * (1D - cushion.cut()));
    }
  }

  private record Cushion(long until, double cut) {
  }

  @ConfigDescription("A Shockwave Clap during a long fall slams down as a Windburst and cuts the fall damage.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Radius of the slam around you at levels 1, 2 and 3.", impact = "Higher values throw more creatures.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Share of the fall damage cut at levels 1, 2 and 3.", impact = "Higher values land softer; 1 cancels it.")
    double[] fallCutByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks you must have fallen before the clap slams.", impact = "Lower values slam from shorter drops.")
    double minFall = 4D;
    @ConfigDoc(value = "Time after the clap the fall cut waits for the landing, in milliseconds.", impact = "Higher values cover longer drops.")
    long cushionMillis = 4000L;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
