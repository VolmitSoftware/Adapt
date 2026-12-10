package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterStrength;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Hunter, third ability: hits taken while braced are stored and spent on your next mace smash. */
public final class CoiledFrame extends PairAbility<CoiledFrame.Config> {
  private static final Id CUE_UNWIND = Id.adapt("kinetics/coil_unwind");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id LAYER_COILS = LayerLook.declare(Id.adapt("kinetics/coiled_frame"), LayerLook.item(LayerLook.Anchor.HAND).withCount());
  private static final long RELEASE_MILLIS = 1000L;
  private final Map<UUID, Integer> stored = playerState();
  private final Map<UUID, Release> releases = playerState();

  public CoiledFrame(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lever"));
    requires(HunterStrength.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().storedHitsByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().damagePerHit, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.entity() instanceof PlayerRef p)) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0 || !KineticsKit.braced(p) || KineticsKit.learned(HunterStrength.ID, p) <= 0) {
      return;
    }
    int coils = stored.merge(p.uuid(), 1, (Integer a, Integer b) -> Math.min(byLevel(getConfig().storedHitsByLevel, level), a + b));
    if (LayerPort.current().available()) {
      LayerPort.current().show(p, LayerSpec.of(LAYER_COILS).value(coils).item(p.inventory().mainHand()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0 && stored.getOrDefault(p.uuid(), 0) > 0) {
      fire(p, e.target(), p.location(), false);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !ItemKinds.isMace(p.inventory().mainHand())) {
      return;
    }
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      if (!e.isCancelled() && e.damage() > 0D && MACE_SMASH.equals(e.damageType()) && e.entity() instanceof LivingRef target
          && getActiveLevel(p) > 0 && stored.getOrDefault(p.uuid(), 0) > 0) {
        fire(p, target, p.location(), false, e);
      }
      return;
    }
    Release release = releases.get(p.uuid());
    if (release != null && release.target().equals(e.entity().uuid()) && releases.remove(p.uuid(), release)
        && !e.isCancelled() && System.currentTimeMillis() - release.at() <= RELEASE_MILLIS) {
      e.setDamage(e.damage() + release.bonus());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Integer hits = stored.remove(p.uuid());
    LayerPort.current().hide(p, LAYER_COILS);
    if (hits == null || hits <= 0 || use.target() == null) {
      return Outcome.MISSED;
    }
    double bonus = hits * getConfig().damagePerHit;
    EntityDamageByEntityEvent damage = context(EntityDamageByEntityEvent.class);
    if (damage != null) {
      damage.setDamage(damage.damage() + bonus);
    } else {
      releases.put(p.uuid(), new Release(use.target().uuid(), bonus, System.currentTimeMillis()));
    }
    cue(use.target().location().add(0, 1, 0), new FxCue(CUE_UNWIND, KineticsKit.args(this).integer("coils", hits).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.particle(Particles.CRIT, 8, 0, 0, 0, 0.3D, 0.05D));
    return Outcome.INSTANT;
  }

  private record Release(UUID target, double bonus, long at) {
  }

  @ConfigDescription("Hits you take while braced in Heavy Frame are stored and spent on your next mace smash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most hits stored at levels 1, 2 and 3.", impact = "Higher values let a long brace pay back more.")
    int[] storedHitsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Damage each stored hit adds to the smash.", impact = "Higher values make the released smash hit harder.")
    double damagePerHit = 2D;
  }
}
