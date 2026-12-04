package art.arcane.adapt.content.mutation.pairs.swords;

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
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Ranged, second ability: blocking a shot with your shield arms a riposte for your bow, and your next
 * arrow hit takes Riposte Window's bonus.
 */
public final class ArrowRiposte extends PairAbility<ArrowRiposte.Config> {
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));

  private final Map<UUID, Long> armedUntil = new ConcurrentHashMap<>();

  public ArrowRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender && e.damager() instanceof ProjectileRef && getActiveLevel(defender) > 0
        && Ripostes.riposteLevel(defender) > 0 && Ripostes.shieldUp(defender)) {
      long window = byLevel(getConfig().windowMillisByLevel, getActiveLevel(defender));
      armedUntil.put(defender.uuid(), System.currentTimeMillis() + window);
      FidelityKit.layer(defender, SwordsDeclarations.LAYER_SHIELD_ARROW, null, 0, (int) (window / 50L));
      ItemVariants.flashShield(defender, ItemVariants.ARROW_RIPOSTE, (int) (window / 50L));
      return;
    }
    if (!(e.damager() instanceof ProjectileRef arrow) || !ARROWS.contains(arrow.type())
        || !(arrow.shooter() instanceof PlayerRef shooter) || !(e.entity() instanceof LivingRef target)
        || armedUntil.getOrDefault(shooter.uuid(), 0L) < System.currentTimeMillis() || getActiveLevel(shooter) <= 0
        || !canDamageTarget(shooter, target)) {
      return;
    }
    fire(shooter, target, target.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    armedUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    SwordsRiposteWindow riposte = SwordsKit.riposteWindow();
    int riposteLevel = Ripostes.riposteLevel(player);
    if (e == null || riposte == null || riposteLevel <= 0 || armedUntil.remove(player.uuid()) == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + riposte.getDamageBonus(riposteLevel)));
    LivingRef target = use.target();
    if (target != null) {
      cue(target.location().add(0, target.height() * 0.5D, 0), new FxCue(SwordsPairCues.ARROW_RIPOSTE,
              FxArgs.builder().vector("direction", e.damager().velocity()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
          player, (FxEmitter emitter) -> emitter.particle(Particles.CRIT, 10, 0.2D, 0.3D, 0.2D, 0.3D, 0D));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Blocking a shot with your shield arms a riposte for your next arrow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the bow riposte stays armed at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to shoot back.")
    long[] windowMillisByLevel = {2_000L, 3_000L, 4_000L};
  }
}
