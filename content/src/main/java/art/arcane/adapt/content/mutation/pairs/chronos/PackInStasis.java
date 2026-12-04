package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.UUID;

/**
 * Chronos leading Taming, second ability: your pets bite mobs pinned in your field harder. The field already leaves
 * the caster's own pets free to move.
 */
public final class PackInStasis extends PairAbility<PackInStasis.Config> {
  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, null);

  public PackInStasis(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cookie"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().biteDamageByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!fields.any() || e.damager() instanceof PlayerRef || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    UUID ownerId = e.damager().tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null || getActiveLevel(owner) <= 0 || fields.pinning(ownerId, target) == null) {
      return;
    }
    fire(owner, target, target.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(getConfig().biteDamageByLevel, use.level()));
    cue(e.entity().location().add(0D, 1D, 0D), new FxCue(ChronosCues.FREEZE, FxArgs.builder().number("radius", 0.4D).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        use.player(), (FxEmitter cueFx) -> cueFx.particle(Particles.CRIT, 6, 0D, 0.3D, 0D, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your pets bite mobs pinned in your stasis field harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage added to a pet's bite on a pinned mob at levels 1, 2 and 3.", impact = "Higher values make the pack hit harder.")
    double[] biteDamageByLevel = {2D, 3D, 4D};
  }
}
