package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Ranged, third ability: experience from your bow kills flies straight to you, and every orb of
 * it adds damage to your next shot.
 */
public final class OrbChargedDraw extends PairAbility<OrbChargedDraw.Config> {
  private static final DataKey<Double> BONUS = DataKey.adapt("enchanting-orb-draw", DataCodecs.DOUBLE);

  private final Map<UUID, Integer> charged = new ConcurrentHashMap<>();

  public OrbChargedDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maximumOrbsByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || e.droppedExp() <= 0 || getActiveLevel(killer) <= 0
        || !(e.directDamager() instanceof ProjectileRef arrow) || !killer.uuid().equals(arrow.shooterId())) {
      return;
    }
    fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null || e.droppedExp() <= 0) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int experience = e.droppedExp();
    int orbs = Math.max(1, (int) Math.ceil(experience / Math.max(1D, getConfig().experiencePerOrb)));
    int cap = byLevel(getConfig().maximumOrbsByLevel, use.level());
    charged.merge(player.uuid(), Math.min(cap, orbs), (Integer old, Integer added) -> Math.min(cap, old + added));
    e.setDroppedExp(0);
    player.giveExp(experience);
    fx(player.eyeLocation(), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
        .particle(Particles.ENCHANT, 6, 0, 0, 0, 0.3D, 0.03D);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || e.projectile() == null) {
      return;
    }
    Integer orbs = charged.remove(player.uuid());
    if (orbs != null && orbs > 0) {
      e.projectile().data().set(BONUS, orbs * getConfig().damagePerOrb);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef arrow) {
      double bonus = arrow.data().getOrDefault(BONUS, 0D);
      if (bonus > 0D) {
        e.setDamage(e.damage() + bonus);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    charged.remove(e.player().uuid());
  }

  @ConfigDescription("Experience from your bow kills comes straight to you and charges your next shot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience counted as one orb.", impact = "Lower values charge the next shot faster.")
    double experiencePerOrb = 3D;
    @ConfigDoc(value = "Damage each stored orb adds to the next shot.", impact = "Higher values make charged shots hit harder.")
    double damagePerOrb = 1D;
    @ConfigDoc(value = "Most orbs stored for the next shot at levels 1, 2 and 3.", impact = "Higher values allow bigger charged shots.")
    int[] maximumOrbsByLevel = {3, 4, 5};
  }
}
