package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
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
 * Agility leading Golemancy, second ability: the recovery jump after a hit carries you toward your nearest Guardian
 * golem instead of where you steered, and the golem takes the mob that hit you as its target.
 */
public final class FallBack extends PairAbility<FallBack.Config> {
  private final AgilityMoves.KipSpotter kips = new AgilityMoves.KipSpotter();
  private final Map<UUID, EntityRef> attackers = playerState();

  public FallBack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void struck(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damager() instanceof LivingRef attacker && getActiveLevel(player) > 0) {
      attackers.put(player.uuid(), attacker);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerMoveEvent e) {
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
    MobRef guardian = OwnedGolems.nearest(player, byLevel(getConfig().golemBlocksByLevel, getActiveLevel(player)),
        GolemCoreType.GUARDIAN);
    if (guardian != null) {
      fire(player, guardian, guardian.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof MobRef guardian)) {
      return Outcome.MISSED;
    }
    Vec3 toward = guardian.location().position().subtract(player.location().position()).withY(0D);
    if (toward.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    double speed = Math.max(getConfig().minSpeed, player.velocity().withY(0D).length());
    Vec3 push = toward.normalize().multiply(speed);
    player.setVelocity(new Vec3(push.x(), player.velocity().y(), push.z()));
    EntityRef attacker = attackers.remove(player.uuid());
    if (attacker instanceof LivingRef living && living.isValid() && !living.uuid().equals(guardian.uuid())) {
      guardian.setTarget(living);
    }
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .trail(Particles.CLOUD, push.x(), 0.05D, push.z(), 1D, 5)
        .sound(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.6F, 1.3F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("The recovery jump after a hit carries you to your Guardian golem, which takes your attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a Guardian golem can be at levels 1, 2 and 3, in blocks.", impact = "Higher values reach golems further away.")
    double[] golemBlocksByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Least speed of the jump toward the golem, in blocks per tick.", impact = "Higher values carry you there faster.")
    double minSpeed = 0.6D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
