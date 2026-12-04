package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsImpalePin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Kinetics leading Ranged, second ability: an Impale Pin hit drives your arrows stuck in the target deeper. */
public final class DrivenShafts extends PairAbility<DrivenShafts.Config> {
  private static final Id CUE_DRIVE = Id.adapt("kinetics/driven_shafts");
  private static final Id LAYER_SHAFTS = LayerLook.declare(Id.adapt("kinetics/driven_shafts"), LayerLook.pips(0xC8C8C8));
  private static final int SHORTEN_TICKS = 10;
  private static final int MAX_TRACKED = 128;
  private final Map<UUID, Shafts> shafts = new ConcurrentHashMap<>();

  public DrivenShafts(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
    requires(KineticsImpalePin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerArrowByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().maxArrows, 0), 2);
  }

  @Override
  public void unregister() {
    shafts.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    ProjectileRef arrow = e.projectile();
    if (!(arrow.shooter() instanceof PlayerRef p) || !(e.hitEntity() instanceof LivingRef target)
        || !Id.minecraft("arrow").equals(arrow.type()) || getActiveLevel(p) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    shafts.values().removeIf((Shafts stuck) -> stuck.until() < now);
    Shafts stuck = shafts.get(target.uuid());
    int count = stuck == null || !stuck.player().equals(p.uuid()) ? 0 : stuck.count();
    if (stuck != null || shafts.size() < MAX_TRACKED) {
      shafts.put(target.uuid(), new Shafts(p.uuid(), Math.min(getConfig().maxArrows, count + 1), now + getConfig().stuckMillis));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || shafts.isEmpty()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null) {
      return;
    }
    Shafts stuck = shafts.get(combat.target().uuid());
    if (stuck != null && stuck.player().equals(combat.attacker().uuid()) && stuck.until() >= System.currentTimeMillis()
        && KineticsKit.pins(combat.attacker(), combat.target())) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    Shafts stuck = target == null ? null : shafts.remove(target.uuid());
    if (e == null || stuck == null || stuck.count() <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + (stuck.count() * byLevel(getConfig().damagePerArrowByLevel, use.level())));
    if (LayerPort.current().available()) {
      LayerPort.current().show(target, LayerSpec.of(LAYER_SHAFTS).value(stuck.count()).forTicks(SHORTEN_TICKS));
    }
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE_DRIVE, KineticsKit.args(this).integer("arrows", stuck.count()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 4 + stuck.count(), 0.3D));
    return Outcome.INSTANT;
  }

  private record Shafts(UUID player, int count, long until) {
  }

  @ConfigDescription("A spear hit that pins with Impale Pin drives your arrows stuck in that creature deeper.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage each stuck arrow adds at levels 1, 2 and 3.", impact = "Higher values make the pin hurt more.")
    double[] damagePerArrowByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most stuck arrows that count.", impact = "Higher values reward longer volleys.")
    int maxArrows = 5;
    @ConfigDoc(value = "Time a hit arrow still counts as stuck, in milliseconds.", impact = "Higher values leave longer to close in with the spear.")
    long stuckMillis = 30_000L;
  }
}
