package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.fx.MotionRigs;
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
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Kinetics leading Tragoul, first ability: smashed mobs can drop a bone globe, and a high smash carries the corpse
 * blast of each mob it kills past the edge of its own nova. Paper posts the smash attempt after the hit lands, so a
 * kill's death comes first there; either order pairs up.
 */
public final class GraveSmash extends PairAbility<GraveSmash.Config> {
  private static final Id CUE_BLAST = Id.adapt("kinetics/bone_blast");
  private static final int MAX_TRACKED = 64;
  private static final long KILL_WINDOW_MILLIS = 1000L;
  private final Map<UUID, UUID> globes = new ConcurrentHashMap<>();
  private final Map<UUID, Smash> smashes = new ConcurrentHashMap<>();
  private final Map<UUID, Kill> kills = new ConcurrentHashMap<>();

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
    kills.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && e.target() != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), p.location(), Mutations.farmed(p, e.target()), new Hit(e.target(), p.fallDistance()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef p = e.killer();
    Smash smash = smashes.remove(e.entity().uuid());
    if (p == null || KineticsKit.learned(TragoulCorpseExplosion.ID, p) <= 0) {
      return;
    }
    if (smash == null) {
      if (getActiveLevel(p) > 0 && kills.size() < MAX_TRACKED) {
        kills.put(e.entity().uuid(), new Kill(p.uuid(), System.currentTimeMillis()));
      }
    } else if (smash.player().equals(p.uuid()) && fresh(smash.at())) {
      blast(p, e.entity(), smash.level());
    }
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
    Hit hit = context(Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    LivingRef target = hit.target();
    boolean landed = false;
    if (hit.fall() >= getConfig().blastFallDistance) {
      Kill kill = kills.remove(target.uuid());
      if (kill != null) {
        if (kill.player().equals(p.uuid()) && fresh(kill.at())) {
          blast(p, target, use.level());
          landed = true;
        }
      } else if (smashes.size() < MAX_TRACKED) {
        smashes.put(target.uuid(), new Smash(p.uuid(), use.level(), System.currentTimeMillis()));
        landed = KineticsKit.learned(TragoulCorpseExplosion.ID, p) > 0;
      }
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

  /** Blasts the hostile mobs past the reach of the kill's own nova, out to that reach times the level's scale. */
  private void blast(PlayerRef p, LivingRef victim, int level) {
    double covered = novaReach(p);
    if (covered <= 0D) {
      return;
    }
    Loc at = victim.location();
    double radius = covered * byLevel(getConfig().blastScaleByLevel, level);
    int hit = 0;
    for (LivingRef foe : KineticsKit.foes(this, p, at, radius, Integer.MAX_VALUE)) {
      if (hit >= KineticsKit.MAX_CREATURES) {
        break;
      }
      if (!foe.uuid().equals(victim.uuid()) && foe.has(EntityTrait.MONSTER) && !insideNova(at, foe.location(), covered)) {
        foe.damage(getConfig().blastDamage, p);
        hit++;
      }
    }
    ShockPort.current().shock(at, new ShockSpec(radius, 0.6D, 6, p));
    cue(at, new FxCue(CUE_BLAST, KineticsKit.args(this).number("radius", radius).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          MotionRigs.gust(this, at, 0.4D, radius, 10, Rgb.of(0x8A2A2A), FxKind.AESTHETIC, p);
          MotionRigs.crack(this, at, Math.min(1.6D, radius * 0.5D), 18, FxKind.AESTHETIC, p);
        });
  }

  /** The widest nova the player's own Corpse Explosion or Plague Nova sets off on a kill; 0 when neither is held. */
  private static double novaReach(PlayerRef p) {
    double reach = 0D;
    TragoulCorpseExplosion explosion = PairAbility.owned(TragoulCorpseExplosion.ID, TragoulCorpseExplosion.class);
    int explosionLevel = explosion == null || !explosion.isEnabled() ? 0 : explosion.getActiveLevel(p);
    if (explosionLevel > 0) {
      reach = explosion.getRadius(explosionLevel);
    }
    PlagueNova nova = PairAbility.owned(PlagueNova.ID, PlagueNova.class);
    int novaLevel = nova == null || !nova.isEnabled() ? 0 : nova.getActiveLevel(p);
    if (novaLevel > 0) {
      reach = Math.max(reach, nova.getNovaRadius(novaLevel));
    }
    return reach;
  }

  /** A nova takes every mob in the box of half-width {@code reach} around the corpse, not just a sphere. */
  private static boolean insideNova(Loc corpse, Loc mob, double reach) {
    return Math.abs(mob.x() - corpse.x()) <= reach && Math.abs(mob.y() - corpse.y()) <= reach
        && Math.abs(mob.z() - corpse.z()) <= reach;
  }

  private static boolean fresh(long at) {
    return System.currentTimeMillis() - at <= KILL_WINDOW_MILLIS;
  }

  private record Hit(LivingRef target, double fall) {
  }

  private record Smash(UUID player, int level, long at) {
  }

  private record Kill(UUID player, long at) {
  }

  @ConfigDescription("Smashed mobs can drop a bone globe, and a high smash widens the corpse blast of each mob it kills.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a smashed mob drops a bone globe at levels 1, 2 and 3.", impact = "Higher values give more globes.")
    double[] globeChanceByLevel = {0.3D, 0.5D, 0.7D};
    @ConfigDoc(value = "How many times as wide as your corpse blast or nova the blast reaches at levels 1, 2 and 3.", impact = "Higher values blast a wider area.")
    double[] blastScaleByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Least fall distance for a smash kill to blast, in blocks.", impact = "Higher values need a higher drop.")
    double blastFallDistance = 8D;
    @ConfigDoc(value = "Damage the blast deals to each hostile mob past the edge of your corpse blast or nova.", impact = "Higher values make the blast deadlier.")
    double blastDamage = 4D;
    @ConfigDoc(value = "Ticks a dropped globe lasts.", impact = "Higher values leave longer to pick it up.")
    int globeLifeTicks = 200;
  }
}
