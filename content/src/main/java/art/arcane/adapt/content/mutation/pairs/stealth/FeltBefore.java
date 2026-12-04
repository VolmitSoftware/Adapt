package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.stealth.StealthArmorLayer;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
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
  private final Map<UUID, FxAttach> pips = new ConcurrentHashMap<>();

  public FeltBefore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
    requires(UmbralForm.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsByLevel, level), 1);
  }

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
    cue(player.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("echo_shard")), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> {
        });
    if (known.left() <= 1) {
      felt.remove(player.uuid(), known);
    } else {
      felt.put(player.uuid(), new Felt(known.type(), known.left() - 1));
    }
    showPips(player, known.left() - 1);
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
    showPips(e.player(), 0);
  }

  @Override
  public Outcome run(BlockUse use) {
    Id type = context(Id.class);
    if (type == null) {
      return Outcome.MISSED;
    }
    int hits = byLevel(getConfig().hitsByLevel, use.level());
    felt.put(use.player().uuid(), new Felt(type, hits));
    showPips(use.player(), hits);
    cue(use.player().location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("felt_echo")), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx.burst(Particles.END_ROD, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    armored.clear();
    felt.clear();
    for (FxAttach shown : pips.values()) {
      shown.end();
    }
    pips.clear();
    super.unregister();
  }

  /** The hits still cut, as pips over the player's head; none ends them. */
  private void showPips(PlayerRef player, int left) {
    FxAttach shown = pips.get(player.uuid());
    if (left <= 0) {
      if (shown != null) {
        shown.end();
        pips.remove(player.uuid());
      }
      return;
    }
    FxArgs args = FxArgs.builder().integer("left", left).build();
    if (shown != null && shown.active()) {
      shown.update(args);
      return;
    }
    FxAttach started = Fx.attach(this, player, new FxCue(StealthDeclarations.cue("felt_pips"), args), FxKind.FUNCTIONAL,
        player);
    if (started.active()) {
      pips.put(player.uuid(), started);
    }
  }

  private record Felt(Id type, int left) {
  }

  @ConfigDescription("When your Ghost's Armor breaks, the next hits of that kind are reduced.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hits of the same kind reduced after the break at levels 1, 2 and 3.", impact = "Higher values cover longer fights.")
    int[] hitsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of each felt hit taken away, as Deja Vu reduces.", impact = "Higher values make felt hits hurt less.")
    double reduction = 0.3D;
  }
}
