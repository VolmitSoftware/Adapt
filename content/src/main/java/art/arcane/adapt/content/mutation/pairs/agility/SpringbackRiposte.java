package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Swords, third ability: after a melee hit lands on you, a recovery jump toward the attacker arms a
 * riposte on it with no shield needed, and your first sword hit on it before you land is the riposte.
 */
public final class SpringbackRiposte extends PairAbility<SpringbackRiposte.Config> {
  private final AgilityMoves.KipSpotter kips = new AgilityMoves.KipSpotter();
  private final Map<UUID, EntityRef> attackers = playerState();
  private final Map<UUID, UUID> armed = playerState();

  public SpringbackRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void struck(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damager() instanceof LivingRef attacker
        && !(e.damager() instanceof PlayerRef) && getActiveLevel(player) > 0) {
      attackers.put(player.uuid(), attacker);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerMoveEvent e) {
    if (!armed.isEmpty() && e.player().isOnGround()) {
      armed.remove(e.player().uuid());
    }
    if (getActiveLevel(e.player()) > 0) {
      kips.before(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!kips.kipped(e)) {
      return;
    }
    EntityRef attacker = attackers.remove(player.uuid());
    Vec3 jump = player.velocity().withY(0D);
    if (attacker == null || !attacker.isValid() || jump.lengthSquared() <= 1.0E-4D) {
      return;
    }
    Vec3 toward = attacker.location().position().subtract(player.location().position()).withY(0D);
    if (toward.lengthSquared() <= getConfig().maxRange * getConfig().maxRange
        && toward.lengthSquared() > 1.0E-4D && toward.normalize().dot(jump.normalize()) >= getConfig().aimCos) {
      armed.put(player.uuid(), attacker.uuid());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (armed.isEmpty() || !(e.damager() instanceof PlayerRef player)) {
      return;
    }
    UUID target = armed.get(player.uuid());
    if (target != null && target.equals(e.entity().uuid()) && !player.isOnGround()
        && ItemKinds.isSword(player.inventory().mainHand()) && getActiveLevel(player) > 0) {
      armed.remove(player.uuid());
      fire(player, e.entity(), e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + (getConfig().riposteDamage * byLevel(getConfig().bonusShareByLevel, use.level())));
    fx(e.entity().location(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
        .burst(Particles.CRIT, 12, 0.4D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.8F, 1.3F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A recovery jump toward the attacker arms a riposte your next airborne sword hit delivers.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the riposte bonus dealt at levels 1, 2 and 3.", impact = "Higher values riposte harder.")
    double[] bonusShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Full riposte bonus damage.", impact = "Higher values riposte harder at every level.")
    double riposteDamage = 6D;
    @ConfigDoc(value = "Farthest the attacker can be for the jump to count as toward it, in blocks.", impact = "Higher values arm from farther away.")
    double maxRange = 8D;
    @ConfigDoc(value = "Cosine of the widest angle between the jump and the attacker.", impact = "Lower values accept looser jumps.")
    double aimCos = 0.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
