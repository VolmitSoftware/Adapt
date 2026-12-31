package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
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

/**
 * Excavation leading Swords, third ability: breaking mud or clay with a shovel coats your sword, and the next few
 * sword hits poison what they strike, as Poisoned Blade does.
 */
public final class MudCoatedEdge extends PairAbility<MudCoatedEdge.Config> {
  private static final Id POISON = Id.minecraft("poison");
  private final Map<UUID, Integer> coats = new ConcurrentHashMap<>();

  public MudCoatedEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mud"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().poisonTicksByLevel, level) * 50D, 1), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    int level = getActiveLevel(e.player());
    if (level > 0 && Digging.shovelDig(e) && Digging.is(e.block().type(), "mud", "clay", "muddy_mangrove_roots")) {
      int hits = byLevel(getConfig().hitsByLevel, level);
      coats.put(e.player().uuid(), hits);
      SwordCoats.mud(e.player(), hits);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef owner = Marks.meleeAttacker(e);
    if (owner == null || !ItemKinds.isSword(owner.inventory().mainHand()) || !(e.entity() instanceof LivingRef target)
        || coats.getOrDefault(owner.uuid(), 0) <= 0 || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, target, target.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    coats.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    coats.computeIfPresent(player.uuid(), (UUID id, Integer left) -> left > 1 ? left - 1 : null);
    target.addEffect(EffectInstance.of(POISON, byLevel(getConfig().poisonTicksByLevel, use.level()), 0));
    SwordCoats.wearMud(player);
    ExcavationFidelity.cue(this, target.location().add(0D, 1D, 0D), "mud_coat", FxArgs.EMPTY, FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.ITEM_SLIME, 6, 0, 0.3D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Digging mud or clay coats your sword so its next hits poison.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sword hits one coat lasts at levels 1, 2 and 3.", impact = "Higher values poison more hits.")
    int[] hitsByLevel = {5, 8, 12};
    @ConfigDoc(value = "Poison per coated hit at levels 1, 2 and 3, in ticks.", impact = "Higher values poison longer.")
    int[] poisonTicksByLevel = {60, 90, 120};
  }
}
