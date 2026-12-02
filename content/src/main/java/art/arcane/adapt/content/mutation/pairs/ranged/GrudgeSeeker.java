package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Blocking, third ability: an arrow loosed soon after something struck your raised shield seeks that
 * attacker, as Heartseeker does, without looking at it, while it stays in range.
 */
public final class GrudgeSeeker extends PairAbility<GrudgeSeeker.Config> {
  private final Map<UUID, Grudge> grudges = playerState();
  private final SeekingArrows seekers = new SeekingArrows();

  public GrudgeSeeker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone_torch"));
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().memoryTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  public boolean hasTickDemand() {
    return !seekers.isEmpty();
  }

  @Override
  public void onTick() {
    seekers.steer();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !player.isBlocking() || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef attacker = attacker(e.damager());
    if (attacker != null && !attacker.uuid().equals(player.uuid())) {
      grudges.put(player.uuid(), new Grudge(attacker, AdaptApi.clock().tick()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || !grudges.containsKey(player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, grudges.get(player.uuid()).attacker(), player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    PlayerRef player = use.player();
    Grudge grudge = grudges.get(player.uuid());
    if (shot == null || grudge == null || !grudge.attacker().isValid() || grudge.attacker().isDead()) {
      grudges.remove(player.uuid());
      return Outcome.MISSED;
    }
    if (AdaptApi.clock().tick() - grudge.tick() > byLevel(getConfig().memoryTicksByLevel, use.level())) {
      grudges.remove(player.uuid());
      return Outcome.MISSED;
    }
    LivingRef attacker = grudge.attacker();
    double range = getConfig().range;
    if (!attacker.world().uid().equals(player.world().uid())
        || attacker.location().distanceSquared(player.location()) > range * range || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    seekers.track(ArrowShots.arrow(shot), attacker, Math.toRadians(getConfig().turnDegreesPerTick), getConfig().seekTicks, range, this);
    if (!RangedFidelity.outline(player, "grudge", attacker, new Rgb(220, 80, 60), getConfig().seekTicks)) {
      fx(attacker, FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player).burst(Particles.ANGRY_VILLAGER, 3, 0.3D);
    }
    return Outcome.INSTANT;
  }

  private static LivingRef attacker(EntityRef damager) {
    if (damager instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof LivingRef shooter ? shooter : null;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  private record Grudge(LivingRef attacker, long tick) {
  }

  @ConfigDescription("An arrow loosed soon after something struck your raised shield seeks that attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks a shield attacker is remembered at levels 1, 2 and 3.", impact = "Higher values leave more time to answer with the bow.")
    int[] memoryTicksByLevel = {100, 160, 200};
    @ConfigDoc(value = "Blocks within which the arrow keeps seeking the attacker.", impact = "Higher values seek farther targets.")
    double range = 32D;
    @ConfigDoc(value = "Largest turn of the arrow per tick, in degrees.", impact = "Higher values make tighter turns.")
    double turnDegreesPerTick = 12D;
    @ConfigDoc(value = "Ticks the arrow keeps seeking after it leaves the bow.", impact = "Higher values seek for longer flights.")
    int seekTicks = 60;
  }
}
