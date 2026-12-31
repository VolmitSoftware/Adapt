package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.stealth.StealthArmorLayer;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Chronos, third ability: when a hit breaks your Ghost's Armor, Deja Vu takes that kind of damage as
 * already felt, and the next few hits of the same kind are reduced.
 */
public final class FeltBefore extends PairAbility<FeltBefore.Config> {
  private final Set<Long> armored = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Felt> felt = new ConcurrentHashMap<>();

  public FeltBefore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
    requires(UmbralForm.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsByLevel, level), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void armed(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && e.damage() > 0D
        && StealthKit.ghostArmor(player) > 0.1D && !StealthArmorLayer.bypassesArmor(e)) {
      armored.add(e.dispatchId());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void reduce(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Felt known = felt.get(player.uuid());
    if (known == null || !known.type().equals(e.damageType()) || known.left() <= 0) {
      return;
    }
    e.setDamage(e.damage() * (1D - getConfig().reduction));
    if (known.left() <= 1) {
      felt.remove(player.uuid(), known);
    } else {
      felt.put(player.uuid(), new Felt(known.type(), known.left() - 1, known.total()));
    }
    showPips(player, known.left() - 1, known.total());
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void broken(EntityDamageEvent e) {
    boolean wasArmored = armored.remove(e.dispatchId());
    if (!wasArmored || e.isCancelled() || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Id type = e.damageType();
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && StealthKit.ghostArmor(player) <= 0.1D) {
        fire(player, null, player.location(), false, type);
      }
    }, 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    felt.remove(e.player().uuid());
    HudStatus.clear(e.player().uuid(), this, HudGlyph.CHARGES);
  }

  @Override
  public Outcome run(BlockUse use) {
    Id type = context(Id.class);
    if (type == null) {
      return Outcome.MISSED;
    }
    int hits = byLevel(getConfig().hitsByLevel, use.level());
    felt.put(use.player().uuid(), new Felt(type, hits, hits));
    showPips(use.player(), hits, hits);
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    armored.clear();
    felt.keySet().forEach(id -> HudStatus.clear(id, this, HudGlyph.CHARGES));
    felt.clear();
    super.unregister();
  }

  /** Remaining protection belongs on the wearer's HUD. */
  private void showPips(PlayerRef player, int left, int total) {
    if (left > 0) {
      HudStatus.charges(player.uuid(), this, left, total);
    } else {
      HudStatus.clear(player.uuid(), this, HudGlyph.CHARGES);
    }
  }

  private record Felt(Id type, int left, int total) {
  }

  @ConfigDescription("When your Ghost's Armor breaks, the next hits of that kind are reduced.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hits of the same kind reduced after the break at levels 1, 2 and 3.", impact = "Higher values cover longer fights.")
    int[] hitsByLevel = {3, 4, 6};
    @ConfigDoc(value = "Share of each felt hit taken away, as Deja Vu reduces.", impact = "Higher values make felt hits hurt less.")
    double reduction = 0.3D;
  }
}
