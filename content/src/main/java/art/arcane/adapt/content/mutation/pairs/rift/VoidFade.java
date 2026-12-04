package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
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
 * Rift leading Stealth, third ability: a Void Skin save lands you in Shadowmeld, invisible and untargeted, until it
 * runs out or you strike.
 */
public final class VoidFade extends PairAbility<VoidFade.Config> {
  private static final Id CUE = Id.adapt("rift/void_fade");

  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private final Map<UUID, Long> fadedUntil = new ConcurrentHashMap<>();

  public VoidFade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
    requires(RiftVoidSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(fadeTicks(level) * 50L, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && RiftMoves.isVoidSave(e)) {
      fire(player, null, e.to(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = fadeTicks(use.level());
    if (!RiftFidelity.layer(player, RiftFidelity.FADE_LAYER, 0, RiftFidelity.RIFT, ticks)) {
      player.addEffect(EffectInstance.of(INVISIBILITY, ticks, 0).withParticles(false).withIcon(false));
    }
    fadedUntil.put(player.uuid(), System.currentTimeMillis() + (ticks * 50L));
    cue(use.center(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
      cueFx.burst(Particles.SMOKE, 6, 0.3D);
      RiftCues.tearRig(this, player.location().add(0D, 1D, 0D), player.eyeLocation().direction(), player, 2D, 0.9D, 14);
    });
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
    if (e.damager() instanceof PlayerRef player && fadedUntil.remove(player.uuid()) != null) {
      if (LayerPort.current().showing(player, RiftFidelity.FADE_LAYER)) {
        RiftFidelity.hideLayer(player, RiftFidelity.FADE_LAYER);
        RiftFidelity.tear(this, player.location().add(0D, 1D, 0D), player);
      }
      EffectInstance current = player.effect(INVISIBILITY);
      if (current != null && current.amplifier() == 0 && current.durationTicks() <= fadeTicks(3)) {
        player.removeEffect(INVISIBILITY);
      }
    }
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

  @ConfigDescription("A Void Skin save lands you in Shadowmeld, invisible and untargeted for a few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you stay melded after a save, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep you hidden longer.")
    int[] fadeTicksByLevel = {40, 60, 80};
  }
}
