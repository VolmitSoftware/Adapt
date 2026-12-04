package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCurseOfFrailty;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Chronos, third ability: Curse of Frailty drags on an attacker's swings. An attacker with an attack
 * speed swings slower; a mob without one has that share of its hits fall short while the curse lasts.
 */
public final class DraggingCurse extends PairAbility<DraggingCurse.Config> {
  private static final String SLOT = "drag";
  private static final int MAX_DRAGGED = 512;
  private final Map<UUID, Drag> dragged = new ConcurrentHashMap<>();

  public DraggingCurse(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
    requires(TragoulCurseOfFrailty.ID);
    needs(PlatformNeed.attribute(Attributes.ATTACK_SPEED));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().slowByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().dragTicks * 50D, 1), 2);
  }

  @Override
  public void unregister() {
    dragged.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.LOW)
  public void swing(EntityDamageByEntityEvent e) {
    if (dragged.isEmpty() || !(e.damager() instanceof LivingRef attacker)) {
      return;
    }
    Drag drag = dragged.get(attacker.uuid());
    if (drag == null) {
      return;
    }
    if (drag.until < System.currentTimeMillis()) {
      dragged.remove(attacker.uuid(), drag);
      return;
    }
    if (drag.slowsBySpeed) {
      return;
    }
    synchronized (drag) {
      drag.debt += drag.slow;
      if (drag.debt >= 1D - 1.0E-9D) {
        drag.debt -= 1D;
        e.setCancelled(true);
        TragoulCues.play(this, attacker, TragOulDeclarations.CUE_WHIFF, FxArgs.EMPTY, FxPriority.COMBAT, null,
            (FxEmitter ignored) -> {
            });
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker == null) {
      return;
    }
    Drag drag = dragged.get(attacker.uuid());
    if ((drag != null && drag.until >= System.currentTimeMillis())
        || ThornsHits.level(player, TragoulCurseOfFrailty.ID) <= 0) {
      return;
    }
    fire(player, attacker, null, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef player = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !canDamageTarget(player, attacker)
        || dragged.size() >= MAX_DRAGGED) {
      return Outcome.MISSED;
    }
    double slow = byLevel(getConfig().slowByLevel, use.level());
    int ticks = getConfig().dragTicks;
    boolean bySpeed = attacker.hasAttribute(Attributes.ATTACK_SPEED);
    if (bySpeed) {
      AdaptAttributeService.get().applyTimed(attacker, getId().toString(), SLOT, Attributes.ATTACK_SPEED, -slow,
          AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    }
    dragged.put(attacker.uuid(), new Drag(System.currentTimeMillis() + (ticks * 50L), slow, bySpeed));
    double pace = Math.max(0.1D, 1D - slow);
    if (attacker instanceof PlayerRef cursed) {
      ClientStatePort clients = ClientStatePort.current();
      if (clients.renders(cursed)) {
        clients.swingSpeed(cursed, pace, ticks);
      }
    }
    AccentPort.current().swingSpeed(attacker, pace, ticks);
    TragoulCues.play(this, attacker.location().add(0, attacker.height() * 0.6D, 0), TragOulDeclarations.CUE_DRAG_CURSE,
        FxArgs.builder().number("height", attacker.height()).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.burst(Particles.SMOKE, 6, 0.3D));
    return Outcome.lasting(attacker, ticks);
  }

  private static final class Drag {
    private final long until;
    private final double slow;
    private final boolean slowsBySpeed;
    private double debt;

    private Drag(long until, double slow, boolean slowsBySpeed) {
      this.until = until;
      this.slow = slow;
      this.slowsBySpeed = slowsBySpeed;
    }
  }

  @ConfigDescription("Curse of Frailty slows an attacker's swings as well as its steps.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much slower a cursed attacker swings, at levels 1, 2 and 3.", impact = "Higher values cut more of its attacks.")
    double[] slowByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "How long the drag lasts, in ticks.", impact = "Higher values keep attackers slow for longer.")
    int dragTicks = 60;
  }
}
