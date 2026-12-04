package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.world.LightningStrikeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Seaborne leading Trag'oul, third ability: a mob killed by your Storm Strike lightning bursts in a Corpse Explosion. */
public final class ThunderPyre extends PairAbility<ThunderPyre.Config> {
  private static final long KILL_WINDOW_MILLIS = 1_000L;

  private final StormWatch storms = new StormWatch();
  private final Map<UUID, StormWatch.Hit> struck = new ConcurrentHashMap<>();

  public ThunderPyre(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
    requires(SeaborneStormStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().radiusMultiplierByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    storms.hit(e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(LightningStrikeEvent e) {
    StormWatch.Hit hit = storms.struck(e);
    if (hit != null && getActiveLevel(hit.attacker()) > 0) {
      struck.values().removeIf((StormWatch.Hit old) -> System.currentTimeMillis() - old.at() > KILL_WINDOW_MILLIS);
      struck.put(hit.target().uuid(), hit);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    StormWatch.Hit hit = struck.remove(e.entity().uuid());
    if (hit != null && System.currentTimeMillis() - hit.at() <= KILL_WINDOW_MILLIS && hit.attacker().isOnline()
        && !(e.entity() instanceof PlayerRef)) {
      fire(hit.attacker(), null, e.entity().location(), false, e.entity());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef corpse = context(LivingRef.class);
    Loc at = use.at();
    if (corpse == null || at == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double radius = getConfig().radius * byLevel(getConfig().radiusMultiplierByLevel, use.level());
    double damage = Math.max(getConfig().minimumDamage, corpse.maxHealth() * getConfig().damageShareOfMaxHealth);
    int hit = 0;
    for (LivingRef nearby : SeaborneKit.around(player, at, radius)) {
      if (hit >= getConfig().maxTargets) {
        break;
      }
      if (nearby.uuid().equals(corpse.uuid()) || nearby instanceof PlayerRef || !canDamageTarget(player, nearby)) {
        continue;
      }
      AdaptApi.scheduler().runEntity(nearby, () -> AbilityDamage.deal(nearby, damage, player));
      hit++;
    }
    if (SeaborneKit.shock(at, radius, 0.5D, player)) {
      return Outcome.INSTANT;
    }
    fx(at.add(0D, 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .particle(Particles.EXPLOSION, 1, 0D, 0D, 0D, 0D, 0D)
        .burst(Particles.ELECTRIC_SPARK, 20, radius * 0.5D)
        .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.7F, 1.3F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A mob killed by your Storm Strike lightning bursts in a Corpse Explosion with a bigger blast.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blast radius before the multiplier, in blocks, as Corpse Explosion's.", impact = "Higher values reach farther.")
    double radius = 3D;
    @ConfigDoc(value = "Times the blast radius at levels 1, 2 and 3.", impact = "Higher values reach farther.")
    double[] radiusMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Blast damage as a share of the dead mob's max health.", impact = "Higher values hit harder.")
    double damageShareOfMaxHealth = 0.25D;
    @ConfigDoc(value = "Least blast damage.", impact = "Higher values make small corpses hit harder.")
    double minimumDamage = 3D;
    @ConfigDoc(value = "Most mobs one blast hits.", impact = "Higher values hit more of a crowd.")
    int maxTargets = 8;
  }
}
