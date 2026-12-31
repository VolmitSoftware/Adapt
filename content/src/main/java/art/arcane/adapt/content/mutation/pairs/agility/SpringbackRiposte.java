package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.swords.SwordsKit;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Swords, third ability: after a melee hit lands on you, a recovery jump toward the attacker arms a
 * riposte on it with no shield needed, and your first sword hit on it before you land is the riposte.
 */
public final class SpringbackRiposte extends PairAbility<SpringbackRiposte.Config> {
  private static final Id CUE_RISE = Id.adapt("agility/springback_rise");
  private static final Id CUE_RIPOSTE = Id.adapt("agility/springback_riposte");
  private static final Id LAYER_GLINT = LayerLook.declare(Id.adapt("agility/riposte_glint"), LayerLook.item(LayerLook.Anchor.HAND));
  private static final int GLINT_TICKS = 30;
  private final AgilityMoves.KipSpotter kips = new AgilityMoves.KipSpotter(this, this::watchesKip, this::onKip);
  private final Map<UUID, EntityRef> attackers = playerState();
  private final Map<UUID, UUID> armed = playerState();

  public SpringbackRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusShareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void struck(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damager() instanceof LivingRef attacker
        && !(e.damager() instanceof PlayerRef) && getActiveLevel(player) > 0) {
      attackers.put(player.uuid(), attacker);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerMoveEvent e) {
    if (!armed.isEmpty() && e.player().isOnGround()) {
      armed.remove(e.player().uuid());
    }
    kips.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerMoveEvent e) {
    kips.after(e);
  }

  private boolean watchesKip(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onKip(PlayerRef player) {
    EntityRef attacker = attackers.remove(player.uuid());
    Vec3 jump = AgilityMoves.thrown(player).withY(0D);
    if (attacker == null || !attacker.isValid() || !player.location().sameWorld(attacker.location()) || jump.lengthSquared() <= 1.0E-4D) {
      return;
    }
    Vec3 toward = attacker.location().position().subtract(player.location().position()).withY(0D);
    if (toward.lengthSquared() <= getConfig().maxRange * getConfig().maxRange
        && toward.lengthSquared() > 1.0E-4D && toward.normalize().dot(jump.normalize()) >= getConfig().aimCos) {
      armed.put(player.uuid(), attacker.uuid());
      if (LayerPort.current().available()) {
        LayerPort.current().show(player, LayerSpec.of(LAYER_GLINT).item(player.inventory().mainHand()).forTicks(GLINT_TICKS));
      }
      MotionPush.velocity(player, toward.normalize().multiply(getConfig().lungeSpeed)
          .withY(Math.max(player.velocity().y(), getConfig().lungeLift)));
      TempestFlow flow = SwordsKit.tempestFlow(player);
      if (flow != null) {
        flow.protect(player.uuid(), System.currentTimeMillis() + getConfig().protectMillis);
      }
      cue(player, AgilityMoves.cue(CUE_RISE, this), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> { });
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (armed.isEmpty() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef creature) || !TargetRules.harmable(this, player, creature)) {
      return;
    }
    UUID target = armed.get(player.uuid());
    if (target != null && target.equals(e.entity().uuid()) && !player.isOnGround()
        && ItemKinds.isSword(player.inventory().mainHand()) && getActiveLevel(player) > 0) {
      armed.remove(player.uuid());
      fire(player, e.entity(), e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    SwordsRiposteWindow counter = SwordsKit.riposteWindow();
    if (counter != null && use.target() != null) {
      counter.counter(use.player(), use.target());
    }
    HudStatus.cooldown(use.player(), this, cooldownMillis(use.level()));
    e.setDamage(e.damage() + (getConfig().riposteDamage * byLevel(getConfig().bonusShareByLevel, use.level())));
    cue(e.entity().location(), AgilityMoves.cue(CUE_RIPOSTE, this), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 12, 0.4D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.8F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A recovery jump toward the attacker arms a riposte your next airborne sword hit delivers.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed of the rising lunge toward the attacker, in blocks per tick.", impact = "Higher values close the gap faster.")
    double lungeSpeed = 0.6D;
    @ConfigDoc(value = "Flow protection after the jump, in milliseconds.", impact = "Higher values give longer to counter.")
    long protectMillis = 1_000L;
    @ConfigDoc(value = "Least upward speed of the rising lunge, in blocks per tick.", impact = "Higher values rise higher into the riposte.")
    double lungeLift = 0.42D;
    @ConfigDoc(value = "Share of the riposte bonus dealt at levels 1, 2 and 3.", impact = "Higher values riposte harder.")
    double[] bonusShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Full riposte bonus damage.", impact = "Higher values riposte harder at every level.")
    double riposteDamage = 6D;
    @ConfigDoc(value = "Farthest the attacker can be for the jump to count as toward it, in blocks.", impact = "Higher values arm from farther away.")
    double maxRange = 8D;
    @ConfigDoc(value = "Cosine of the widest angle between the jump and the attacker.", impact = "Lower values accept looser jumps.")
    double aimCos = 0.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
