package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Pickaxes leading Unarmed, first ability: stone you mine stores fist damage that your next bare-hand punch spends. */
public final class QuarryKnuckles extends PairAbility<QuarryKnuckles.Config> {
  private final Map<UUID, Stored> stored = new ConcurrentHashMap<>();

  public QuarryKnuckles(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxStoredByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !PickaxeSignals.boreStone(e.block().type()) || Mutations.farmed(e.block())
        || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    long now = System.currentTimeMillis();
    int cap = byLevel(getConfig().maxStoredByLevel, level);
    stored.compute(player.uuid(), (UUID id, Stored old) -> new Stored(
        Math.min(cap, (old == null || old.expiresAt() < now ? 0D : old.damage()) + getConfig().damagePerBlock),
        now + getConfig().storeMillis));
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !player.inventory().mainHand().isEmpty()
        || getActiveLevel(player) <= 0) {
      return;
    }
    Stored charge = stored.get(player.uuid());
    if (charge == null || charge.expiresAt() < System.currentTimeMillis()) {
      return;
    }
    fire(player, e.entity(), e.entity().location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stored.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    Stored charge = stored.remove(use.player().uuid());
    if (e == null || charge == null || charge.damage() <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + charge.damage());
    cue(e.entity().location().add(0, 1, 0),
        new FxCue(PickaxesDeclarations.CUE_KNUCKLE_BURST,
        FxArgs.builder().vector("direction", use.player().location().direction()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.CRIT, 8, 0, 0.3D, 0, 0.3D, 0.1D));
    return Outcome.INSTANT;
  }

  record Stored(double damage, long expiresAt) {
  }

  @ConfigDescription("Stone you mine stores fist damage that your next bare-hand punch spends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fist damage stored per stone block mined.", impact = "Higher values charge faster.")
    double damagePerBlock = 1D;
    @ConfigDoc(value = "Most fist damage stored at levels 1, 2 and 3.", impact = "Higher values let one punch hit harder.")
    int[] maxStoredByLevel = {2, 4, 6};
    @ConfigDoc(value = "Milliseconds stored damage lasts after the last stone block.", impact = "Higher values give more time to switch hands.")
    long storeMillis = 10_000L;
  }
}
