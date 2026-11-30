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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Trag'Oul, first ability: an air dash through creatures drains health from each and heals you for it,
 * and a dash that drained enough of them gives the charge straight back.
 */
public final class BloodlineDash extends PairAbility<BloodlineDash.Config> {
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter();
  private final Map<UUID, Long> refilledAt = playerState();

  public BloodlineDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().creaturesByLevel, level)), 2);
    statLore(v, Format.f(byLevel(getConfig().refillAfterByLevel, level)), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      dashes.before(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (dashes.dashed(e)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    double drain = byLevel(getConfig().drainByLevel, level);
    int[] drained = {0};
    PathSweep.follow(player, getConfig().sweepTicks, getConfig().reach, byLevel(getConfig().creaturesByLevel, level),
        () -> !player.isOnGround(), (LivingRef target) -> {
          if (getActiveDamageLevel(player, target) <= 0) {
            return false;
          }
          target.damage(drain, player);
          if (!Mutations.farmed(player, target)) {
            player.heal(drain);
          }
          fx(target.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
              .line(Particles.DAMAGE_INDICATOR, player.location().x() - target.location().x(),
                  1D, player.location().z() - target.location().z(), 5)
              .sound(Sounds.ENTITY_WITHER_HURT, 0.3F, 1.6F);
          if (++drained[0] == byLevel(getConfig().refillAfterByLevel, level)) {
            refill(player, level);
          }
          return true;
        });
    return Outcome.INSTANT;
  }

  private void refill(PlayerRef player, int level) {
    long now = AgilityMoves.now();
    if (now - refilledAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) >= byLevel(getConfig().refillTicksByLevel, level)
        && AgilityMoves.refundAirCharges(player, 1)) {
      refilledAt.put(player.uuid(), now);
    }
  }

  @ConfigDescription("An air dash through creatures drains them to heal you, and a big drain gives the charge back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained from each creature at levels 1, 2 and 3.", impact = "Higher values heal more per dash.")
    double[] drainByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Creatures one dash drains at levels 1, 2 and 3.", impact = "Higher values drain more of a crowd.")
    int[] creaturesByLevel = {3, 4, 5};
    @ConfigDoc(value = "Creatures drained in one dash that give the charge back at levels 1, 2 and 3.", impact = "Lower values refill more easily.")
    int[] refillAfterByLevel = {4, 3, 3};
    @ConfigDoc(value = "Least ticks between two refills at levels 1, 2 and 3.", impact = "Lower values refill more often.")
    long[] refillTicksByLevel = {200L, 160L, 120L};
    @ConfigDoc(value = "Ticks after the dash it still drains creatures.", impact = "Higher values reach further along the dash.")
    int sweepTicks = 10;
    @ConfigDoc(value = "How close a creature must come to be drained, in blocks.", impact = "Higher values drain wider.")
    double reach = 1.4D;
  }
}
