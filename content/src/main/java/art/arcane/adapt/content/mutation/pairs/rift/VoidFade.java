package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blink from a crouch or escape with Voidborn to vanish from sight and evade mob targeting. Strike to break the
 * veil.
 */
public final class VoidFade extends PairAbility<VoidFade.Config> {
  private static final Id CUE = Id.adapt("rift/void_fade");
  private static final Id REVEAL = Id.adapt("rift/void_fade_reveal");

  private final Map<UUID, Long> fadedUntil = new ConcurrentHashMap<>();

  public VoidFade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(fadeTicks(level) * 50L, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && (RiftMoves.isVoidSave(e)
        || (RiftBlinkShifts.blinked(e) && player.isSneaking()))) {
      fire(player, null, e.to(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = fadeTicks(use.level());
    long now = System.currentTimeMillis();
    StealthVeil.apply(player, ticks, 0);
    fadedUntil.put(player.uuid(), now + (ticks * 50L));
    HudStatus.duration(player.uuid(), this, now, ticks * 50L);
    Fx.now(this, player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).only(player)
        .sound(Sounds.BLOCK_WOOL_PLACE, 0.4F, 0.7F);
    cue(use.center(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.SMOKE, 1, 0.1D)
        .particle(Particles.SMOKE, 2, 0D, 0.1D, 0D, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player && faded(player)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Long until = fadedUntil.remove(player.uuid());
    if (until == null || until <= System.currentTimeMillis()) {
      return;
    }
    StealthVeil.endTimed(player, fadeTicks(3));
    HudStatus.clear(player.uuid(), this, HudGlyph.DURATION);
    cue(player.location(), FxCue.of(REVEAL), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.SMOKE, 3, 0.25D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.5F, 1.0F));
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    fadedUntil.remove(e.player().uuid());
  }

  private boolean faded(PlayerRef player) {
    Long until = fadedUntil.get(player.uuid());
    if (until == null) {
      return false;
    }
    if (System.currentTimeMillis() < until) {
      return true;
    }
    fadedUntil.remove(player.uuid(), until);
    return false;
  }

  private int fadeTicks(int level) {
    return Math.max(1, byLevel(getConfig().fadeTicksByLevel, level));
  }

  @ConfigDescription("Blink from a crouch or escape with Voidborn to vanish from sight and evade mob targeting. Strike to break the veil.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you stay melded after a save, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep you hidden longer.")
    int[] fadeTicksByLevel = {40, 60, 80};
  }
}
