package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Kinetics leading Tragoul, first ability: smashed mobs can drop a bone globe, and a high smash sets off a wider
 * corpse blast for each mob it kills.
 */
public final class GraveSmash extends PairAbility<GraveSmash.Config> {
  private static final int MAX_TRACKED = 64;
  private static final long KILL_WINDOW_MILLIS = 1000L;
  private final Map<UUID, UUID> globes = new ConcurrentHashMap<>();
  private final Map<UUID, Smash> smashes = new ConcurrentHashMap<>();

  public GraveSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().globeChanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().blastScaleByLevel, level), 2), 2);
  }

  @Override
  public void unregister() {
    globes.clear();
    smashes.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), p.location(), Mutations.farmed(p, e.target()), (double) p.fallDistance());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef p = e.killer();
    Smash smash = smashes.remove(e.entity().uuid());
    if (p == null || smash == null || !smash.player().equals(p.uuid())
        || System.currentTimeMillis() - smash.at() > KILL_WINDOW_MILLIS
        || KineticsKit.learned(TragoulCorpseExplosion.ID, p) <= 0) {
      return;
    }
    blast(p, e.entity(), smash.level());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityPickupItemEvent e) {
    UUID owner = globes.isEmpty() ? null : globes.get(e.item().uuid());
    if (owner == null) {
      return;
    }
    e.setCancelled(true);
    if (!(e.entity() instanceof PlayerRef p) || !p.uuid().equals(owner)) {
      return;
    }
    globes.remove(e.item().uuid());
    e.item().remove();
    TragoulBoneHarvest harvest = PairAbility.owned(TragoulBoneHarvest.ID, TragoulBoneHarvest.class);
    int level = KineticsKit.learned(TragoulBoneHarvest.ID, p);
    if (harvest != null && level > 0) {
      harvest.applyBuff(p, false, level);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    Double fall = context(Double.class);
    if (target == null || fall == null) {
      return Outcome.MISSED;
    }
    boolean landed = false;
    if (fall >= getConfig().blastFallDistance && smashes.size() < MAX_TRACKED) {
      smashes.put(target.uuid(), new Smash(p.uuid(), use.level(), System.currentTimeMillis()));
      landed = KineticsKit.learned(TragoulCorpseExplosion.ID, p) > 0;
    }
    if (KineticsKit.learned(TragoulBoneHarvest.ID, p) > 0 && globes.size() < MAX_TRACKED
        && ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().globeChanceByLevel, use.level())) {
      dropGlobe(p, target.location());
      landed = true;
    }
    return landed ? Outcome.INSTANT : Outcome.MISSED;
  }

  private void dropGlobe(PlayerRef p, Loc at) {
    ItemEntityRef globe = at.world().dropItemNaturally(at.add(0D, 0.35D, 0D).position(), TragoulBoneHarvest.globe(false));
    globe.setPickupDelay(10);
    globe.setOwner(p.uuid());
    globe.setCanMobPickup(false);
    UUID id = globe.uuid();
    globes.put(id, p.uuid());
    AdaptApi.scheduler().runEntity(globe, () -> {
      if (globes.remove(id) != null && globe.isValid()) {
        globe.remove();
      }
    }, getConfig().globeLifeTicks);
  }

  private void blast(PlayerRef p, LivingRef victim, int level) {
    Loc at = victim.location();
    double radius = getConfig().blastRadius * byLevel(getConfig().blastScaleByLevel, level);
    for (LivingRef foe : KineticsKit.foes(this, p, at, radius, KineticsKit.MAX_CREATURES)) {
      if (!foe.uuid().equals(victim.uuid()) && foe.has(EntityTrait.MONSTER)) {
        foe.damage(getConfig().blastDamage, p);
      }
    }
    fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, p).ring(Particles.DAMAGE_INDICATOR, radius * 0.7D, 16, 0.5D);
  }

  private record Smash(UUID player, int level, long at) {
  }

  @ConfigDescription("Smashed mobs can drop a bone globe, and a high smash sets off a wider corpse blast for each mob it kills.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a smashed mob drops a bone globe at levels 1, 2 and 3.", impact = "Higher values give more globes.")
    double[] globeChanceByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "How many times as wide the corpse blast is at levels 1, 2 and 3.", impact = "Higher values blast a wider area.")
    double[] blastScaleByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Least fall distance for a smash kill to blast, in blocks.", impact = "Higher values need a higher drop.")
    double blastFallDistance = 8D;
    @ConfigDoc(value = "Corpse blast reach before scaling, in blocks.", impact = "Higher values blast a wider area.")
    double blastRadius = 3D;
    @ConfigDoc(value = "Damage the corpse blast deals to each hostile mob.", impact = "Higher values make the blast deadlier.")
    double blastDamage = 4D;
    @ConfigDoc(value = "Ticks a dropped globe lasts.", impact = "Higher values leave longer to pick it up.")
    int globeLifeTicks = 200;
  }
}
