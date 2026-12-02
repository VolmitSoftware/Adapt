package art.arcane.adapt.content.mutation.pairs.blocking;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Seaborne, first ability: while you are wet, tridents your shield stops fly back, Drowned throws
 * included, and hits you block add a Tidal Ward of absorption.
 */
public final class Breakwater extends ShieldAbility<Breakwater.Config> {
  private static final Id TRIDENT = Id.minecraft("trident");
  private final BlockingMirror mirror = new BlockingMirror(this, "breakwater-damage-factor",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> BlockingMirrorBlock.mirrorFlash(this, defender));
  private final Map<UUID, Double> warded = playerState();

  public Breakwater(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"), Hook.BLOCK);
  }

  @Override
  protected void onRuntimeActivated() {
    mirror.activate();
  }

  @Override
  public void unregister() {
    mirror.close();
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().mostWardByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void trident(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef shot) {
      mirror.applyReflectedDamage(e, shot);
    }
    if (e.damager() instanceof ProjectileRef shot && TRIDENT.equals(shot.type()) && !BlockingMirror.reflected(shot)
        && e.entity() instanceof PlayerRef p && BlockingShields.blocker(this, e) != null && SeaborneWet.isWet(p)
        && getActiveLevel(p) > 0 && mirror.accepting()
        && mirror.reflect(p, shot, new BlockingMirror.Shot(1D, 1D, 0L, 0.08D, 1.5D))) {
      e.setCancelled(true);
    }
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (SeaborneWet.isWet(defender)) {
      fire(defender, attacker, null, Mutations.farmed(defender, attacker));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    double most = byLevel(getConfig().mostWardByLevel, use.level());
    double gained = warded.getOrDefault(p.uuid(), 0D);
    if (p.absorption() <= 0D) {
      gained = 0D;
    }
    if (gained >= most) {
      return Outcome.MISSED;
    }
    double step = Math.min(getConfig().wardPerBlock, most - gained);
    warded.put(p.uuid(), gained + step);
    PairAbsorption.set(this, p, p.absorption() + step);
    GuardFx.layer(p, LayerSpec.of(BlockingDeclarations.LAYER_WATER_FILM).value((int) Math.round((gained + step) * 10D)));
    cue(p.location().add(0, 1D, 0), new FxCue(BlockingDeclarations.CUE_TIDAL_WARD, FxArgs.builder().vector("direction", p.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback.particle(Particles.BUBBLE, 8, 0, 0.3D, 0.5D, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("While wet, blocked tridents fly back and blocked hits add absorption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Absorption each blocked hit adds while wet.", impact = "Higher values ward faster.")
    double wardPerBlock = 1D;
    @ConfigDoc(value = "Most absorption gathered this way at levels 1, 2 and 3; it resets once your absorption is gone.", impact = "Higher values let the ward grow larger.")
    double[] mostWardByLevel = {4D, 6D, 8D};
  }
}
