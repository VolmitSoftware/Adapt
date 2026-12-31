package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulDrain;
import art.arcane.adapt.content.adaptation.tragoul.TragoulHealing;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Rift, third ability: a rift teleport ties the nearest hostile mob you left behind to you for a while,
 * and when Will of Pain drains an attacker that mob is drained too, wherever it is within range.
 */
public final class RiftDrained extends PairAbility<RiftDrained.Config> {
  private static final long TIE_TICKS = 12L;
  private static final double RIFT_SIDE = 0.9D;

  private final Map<UUID, Mark> marks = playerState();

  private final OverflowHealWindow window = new OverflowHealWindow();
  private final TragoulDrain drain = new TragoulDrain(this, (PlayerRef player, double healed) -> {
  });

  public RiftDrained(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("popped_chorus_fruit"));
    requires(TragoulHealing.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !RiftTeleports.byRift(e)) {
      return;
    }
    Loc departure = RiftTeleports.departure(e);
    double radius = getConfig().markRadius;
    LivingRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef entity : departure.world().nearbyEntities(departure.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && !(living instanceof PlayerRef) && living.has(EntityTrait.ENEMY)
          && living.isValid() && !living.isDead() && TragoulSkeletalServant.getServantOwnerId(living) == null) {
        double distance = living.location().distanceSquared(departure);
        if (distance <= radius * radius && distance < best) {
          best = distance;
          nearest = living;
        }
      }
    }
    if (nearest == null) {
      marks.remove(player.uuid());
      return;
    }
    marks.put(player.uuid(), new Mark(nearest.uuid(), System.currentTimeMillis() + getConfig().markMillis));
    tieFx(player, nearest);
  }

  /** Shows the owner alone which mob the rift tied: a small violet fold at its chest. */
  private void tieFx(PlayerRef player, LivingRef mob) {
    if (DisplayRig.drawsCues(player)) {
      FxAttach tie = Fx.attachOwn(this, player, new FxCue(TragOulDeclarations.CUE_RIFT_TIE,
          FxArgs.builder().entity("mob", mob.uuid()).number("h", mob.height()).build()), FxKind.AESTHETIC);
      AdaptApi.scheduler().runEntity(player, tie::end, TIE_TICKS, tie::end);
      return;
    }
    fx(mob.location().add(0D, mob.height() * 0.6D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
        .burst(Particles.REVERSE_PORTAL, 4, 0.2D)
        .particle(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 1F), 1, 0D, 0D, 0D, 0D, 0D);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || OverflowHeal.drain(player) <= 0D) {
      return;
    }
    LivingRef attacker = OverflowHeal.attacker(e, player);
    LivingRef tagged = attacker == null ? null : marked(player, getActiveLevel(player));
    if (tagged == null || tagged.uuid().equals(attacker.uuid())) {
      return;
    }
    boolean farmed = Mutations.farmed(player, tagged);
    if (window.open(player.uuid())) {
      if (!farmed) {
        drain.drain(player, tagged, OverflowHeal.drain(player));
      }
      return;
    }
    fire(player, tagged, tagged.location(), farmed);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef tagged = use.target();
    if (tagged == null || !drain.drain(player, tagged, OverflowHeal.drain(player))) {
      return Outcome.MISSED;
    }
    Loc body = tagged.location().add(0D, tagged.height() / 2D, 0D);
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction();
    Loc rift = player.location().add(-look.z() * RIFT_SIDE, 1.2D, look.x() * RIFT_SIDE);
    TragoulCues.play(this, body, TragOulDeclarations.CUE_RIFT_DRAIN, TragoulCues.toward(body, rift).build(),
        FxPriority.TRANSITION, player, (FxEmitter fx) -> fx.burst(Particles.REVERSE_PORTAL, 10, 0.4D));
    window.start(player.uuid(), getConfig().quietTicks);
    return Outcome.lasting(player, getConfig().quietTicks);
  }

  @Override
  public void unregister() {
    drain.stop();
    window.clear();
    super.unregister();
  }

  /** The mob the player's last rift teleport left tied, while the tie lasts and the mob is in range. */
  private @Nullable LivingRef marked(PlayerRef player, int level) {
    Mark mark = marks.get(player.uuid());
    if (mark == null) {
      return null;
    }
    if (mark.until() <= System.currentTimeMillis()) {
      marks.remove(player.uuid(), mark);
      return null;
    }
    double range = byLevel(getConfig().rangeByLevel, level);
    EntityRef entity = AdaptApi.platform().host().entity(mark.mob());
    if (entity instanceof LivingRef living && living.isValid() && !living.isDead()
        && living.world().equals(player.world()) && living.location().distanceSquared(player.location()) <= range * range) {
      return living;
    }
    return null;
  }

  private record Mark(UUID mob, long until) {
  }

  @ConfigDescription("Will of Pain also drains the mob you last blinked or pearled away from, out to a range.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks away the tied mob can be and still be drained, at levels 1, 2 and 3.", impact = "Higher values drain it from farther off.")
    double[] rangeByLevel = {24D, 36D, 48D};
    @ConfigDoc(value = "Ticks after a drain in which further drains play no new cue.", impact = "Higher values keep a long fight quieter.")
    int quietTicks = 60;
    @ConfigDoc(value = "Blocks around where a rift teleport starts searched for the mob to tie.", impact = "Higher values tie mobs from further off.")
    double markRadius = 6D;
    @ConfigDoc(value = "How long a mob stays tied after the teleport, in milliseconds.", impact = "Higher values keep it drained for longer.")
    long markMillis = 10_000L;
  }
}
