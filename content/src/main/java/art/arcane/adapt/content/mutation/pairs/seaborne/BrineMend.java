package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneBrineSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Seaborne leading Enchanting, third ability: Brine Skin's healing in water also mends your Mending gear. */
public final class BrineMend extends PairAbility<BrineMend.Config> {
  private static final Id MENDING = Id.minecraft("mending");
  private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD,
      EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

  private final Map<UUID, Double> healed = playerState();

  public BrineMend(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(SeaborneBrineSkin.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().durabilityPerHeartByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityRegainHealthEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !player.isInWater() || e.amount() <= 0D
        || (e.reason() != EntityRegainHealthEvent.Reason.MAGIC_REGEN && e.reason() != EntityRegainHealthEvent.Reason.REGEN)
        || getActiveLevel(player) <= 0 || SeaborneKit.level(player, SeaborneBrineSkin.ID) <= 0) {
      return;
    }
    double total = healed.merge(player.uuid(), e.amount(), Double::sum);
    if (total >= 2D) {
      healed.put(player.uuid(), total - 2D);
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    for (EquipmentSlot slot : SLOTS) {
      ItemRef item = player.equipment(slot);
      if (item != null && !item.isEmpty() && item.enchantmentLevel(MENDING) > 0 && item.damage() > 0) {
        ItemRef mended = item.copy();
        mended.setDamage(Math.max(0, item.damage() - byLevel(getConfig().durabilityPerHeartByLevel, use.level())));
        player.setEquipment(slot, mended);
        AxeFidelity.cue(this, player, SeaborneDeclarations.Cues.BRINE_DROPS, FxArgs.EMPTY, FxPriority.AMBIENT,
            FxKind.AESTHETIC, player,
            () -> fx(player.location().add(0D, 1D, 0D), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
            .particle(Particles.HAPPY_VILLAGER, 3, 0D, 0.3D, 0D, 0.3D, 0D));
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  @ConfigDescription("Brine Skin's healing in water also mends your gear with Mending, a little durability for each heart it gives back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability mended per heart healed at levels 1, 2 and 3.", impact = "Higher values mend gear faster.")
    int[] durabilityPerHeartByLevel = {1, 2, 3};
  }
}
