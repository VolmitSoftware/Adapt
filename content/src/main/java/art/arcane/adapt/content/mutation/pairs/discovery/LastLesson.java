package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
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
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;

/**
 * Discovery leading Swords, second ability: when Experimental Resistance spends your levels to keep you alive, your
 * next sword hit within a few seconds heals you for part of its damage.
 */
public final class LastLesson extends PairAbility<LastLesson.Config> {
  private static final Rgb LIFE_GOLD = new Rgb(255, 200, 60);
  private final StatWatch saves = new StatWatch();
  private final Map<UUID, Long> ready = playerState();

  public LastLesson(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(heal(level), 0), 1);
    statLore(v, Format.duration(getConfig().windowMillis, 1), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      saves.before(player.uuid(), statOf(player, StatWatch.RESIST_SAVES));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && saves.rose(player.uuid(), statOf(player, StatWatch.RESIST_SAVES))) {
      ready.put(player.uuid(), System.currentTimeMillis() + getConfig().windowMillis);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || ready.isEmpty() || !ItemKinds.isSword(player.inventory().mainHand())) {
      return;
    }
    Long until = ready.remove(player.uuid());
    if (until != null && until >= System.currentTimeMillis() && getActiveLevel(player) > 0) {
      fire(player, victim, null, Mutations.farmed(player, victim), e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    saves.forget(e.player().uuid());
    ready.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    double amount = hit == null ? 0D : hit.damage() * heal(use.level());
    if (amount <= 0D) {
      return Outcome.MISSED;
    }
    player.heal(amount);
    int hearts = Math.max(1, (int) Math.round(amount / 2D));
    DrawnLines.draw(this, hit.entity(), player, LIFE_GOLD, player, (FxEmitter emitter) -> emitter.burst(Particles.HEART, hearts, 0.4D));
    return Outcome.INSTANT;
  }

  double heal(int level) {
    return Math.max(0D, byLevel(getConfig().healByLevel, level));
  }

  @ConfigDescription("After Experimental Resistance saves you, your next sword hit heals you for part of its damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the hit's damage healed at levels 1, 2 and 3.", impact = "Higher values heal more.")
    double[] healByLevel = {0.4D, 0.55D, 0.7D};
    @ConfigDoc(value = "How long after the save the healing hit may land, in milliseconds.", impact = "Higher values give more time to strike back.")
    long windowMillis = 4000L;
  }
}
