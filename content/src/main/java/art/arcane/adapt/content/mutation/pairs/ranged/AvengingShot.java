package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Golemancy, third ability: when a mob hits one of your golems, your next arrow into that mob strikes
 * with Force Shot doubled. The doubled push lands as damage, since the arrow is already in flight when it is known.
 */
public final class AvengingShot extends PairAbility<AvengingShot.Config> {
  private static final int GRUDGE_LIMIT = 256;
  private final Map<Grudge, Long> grudges = new ConcurrentHashMap<>();

  public AvengingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowTicksByLevel, level) * 50D, 1), 1);
    statLore(v, Format.pc(getConfig().doubledForce, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void struck(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Optional<UUID> owner = OwnedGolems.ownerOf(e.entity());
    LivingRef attacker = attacker(e.damager());
    if (owner.isEmpty() || attacker == null || attacker.uuid().equals(owner.get())) {
      return;
    }
    long now = AdaptApi.clock().tick();
    if (grudges.size() > GRUDGE_LIMIT) {
      grudges.values().removeIf((Long at) -> now - at > 400L);
    }
    grudges.put(new Grudge(owner.get(), attacker.uuid()), now);
    PlayerRef avenger = AdaptApi.platform().host().player(owner.get());
    if (avenger != null && getActiveLevel(avenger) > 0) {
      RangedFidelity.outline(avenger, "avenging-" + attacker.uuid(), attacker, new Rgb(200, 200, 210),
          byLevel(getConfig().windowTicksByLevel, getActiveLevel(avenger)));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void avenge(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !grudges.containsKey(new Grudge(player.uuid(), e.entity().uuid())) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, e.entity(), e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    Long at = use.target() == null ? null : grudges.remove(new Grudge(use.player().uuid(), use.target().uuid()));
    if (e == null || at == null || AdaptApi.clock().tick() - at > byLevel(getConfig().windowTicksByLevel, use.level())) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + getConfig().doubledForce));
    cue(use.target(), FxCue.of(RangedPairCues.AVENGING_SHOT), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 10, 0.4D));
    return Outcome.INSTANT;
  }

  private static LivingRef attacker(EntityRef damager) {
    if (damager instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof LivingRef shooter ? shooter : null;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  private record Grudge(UUID owner, UUID attacker) {
  }

  @ConfigDescription("Your next arrow into a mob that hit one of your golems strikes with Force Shot doubled.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks after the golem is hit in which the arrow avenges it, at levels 1, 2 and 3.", impact = "Higher values give more time to answer.")
    int[] windowTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Extra damage of the avenging arrow, Force Shot's push doubled.", impact = "Higher values make the avenging arrow hit harder.")
    double doubledForce = 0.5D;
  }
}
